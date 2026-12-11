package org.aurelex.pocket.dictionary;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;

/**
 * Dictionary Client: where imported dictionaries ("staged/") and their engine
 * indexes ("index/") physically live.
 *
 * The engine always sees the same paths, files/staged and files/index, because
 * dictionary ids are an MD5 of their file paths and groups/favorites/FTS state
 * are keyed on those ids. Relocating therefore never changes a path the engine
 * knows: the data is moved to the chosen root and files/staged + files/index
 * become symlinks to it. Ids stay stable, so existing indexes keep working; if
 * the index copy fails it is simply dropped and the engine rebuilds it.
 *
 * A move is requested from the UI (requestMove) and executed at the next start,
 * before the engine opens anything (applyPendingMove, called from main.cpp), so
 * nothing is copied while the engine has files open or an index build runs.
 */
public final class StorageLocation {
    private static final String TAG = "DictClientStorage";
    private static final String PREFS = "storage.json";
    static final int REQUEST_PICK_STORAGE_FOLDER = 2002;
    // 0.0.6: one folder ("data") holds everything the app writes: indexes,
    // OCR language packs, history/favorites/settings, the dictionary-folder list.
    private static final String[] MOVED = { "data" };
    /** Files that stay in files/ itself (start-up markers and this file's prefs). */
    private static final java.util.Set<String> KEEP_IN_FILES = new java.util.HashSet<>(java.util.Arrays.asList(
            "data", "storage.json", "launch-pending", "last-crash.txt", "exit-seen"));

    /** The app data folder (files/data, possibly a symlink to the chosen place). */
    public static File dataDir(Context c) {
        return new File(c.getFilesDir(), "data");
    }

    /**
     * 0.0.5 and older kept everything directly in files/. Move it into
     * files/data once (a rename on the same volume, so instant).
     */
    static void migrateLegacyLayout(Context c) {
        final File data = dataDir(c);
        if (data.exists()) return;
        if (!data.mkdirs()) return;
        final File[] kids = c.getFilesDir().listFiles();
        if (kids == null) return;
        for (File k : kids) {
            if (KEEP_IN_FILES.contains(k.getName())) continue;
            if (!k.renameTo(new File(data, k.getName())))
                android.util.Log.w(TAG, "migrate: could not move " + k.getName());
        }
    }

    private static volatile String sPickedPath = null;
    private static volatile String sStatus = "";

    private StorageLocation() {}

    private static Context ctx() {
        final Activity a = AurelexActivity.currentActivity();
        return a != null ? a.getApplicationContext() : null;
    }

    private static File prefsFile(Context c) { return new File(c.getFilesDir(), PREFS); }

    private static JSONObject readPrefs(Context c) {
        try (InputStream in = new FileInputStream(prefsFile(c))) {
            final byte[] b = new byte[(int) prefsFile(c).length()];
            int off = 0, n;
            while (off < b.length && (n = in.read(b, off, b.length - off)) > 0) off += n;
            return new JSONObject(new String(b, "UTF-8"));
        } catch (Exception e) {
            return new JSONObject();
        }
    }

    private static void writePrefs(Context c, JSONObject o) {
        try (OutputStream out = new FileOutputStream(prefsFile(c))) {
            out.write(o.toString().getBytes("UTF-8"));
        } catch (Exception e) {
            android.util.Log.w(TAG, "writePrefs: " + e);
        }
    }

    /** Current physical root ("" = internal app storage). */
    public static String currentRoot() {
        final Context c = ctx();
        return c == null ? "" : readPrefs(c).optString("root", "");
    }

    /** Pending (not yet applied) root, or null. */
    public static String pendingRoot() {
        final Context c = ctx();
        if (c == null) return null;
        final JSONObject p = readPrefs(c);
        return p.has("pending") ? p.optString("pending", "") : null;
    }

    private static long free(File f) {
        try { return f.getUsableSpace(); } catch (Exception e) { return -1; }
    }

    /** JSON array of selectable locations: {id,label,path,free,current}. */
    public static String options() {
        final JSONArray arr = new JSONArray();
        final Context c = ctx();
        if (c == null) return arr.toString();
        final String cur = currentRoot();
        try {
            JSONObject o = new JSONObject();
            o.put("id", "internal");
            o.put("label", "Internal app storage");
            o.put("path", "");
            o.put("free", free(c.getFilesDir()));
            o.put("current", cur.isEmpty());
            arr.put(o);
            final File[] ext = c.getExternalFilesDirs(null);
            for (int i = 0; ext != null && i < ext.length; i++) {
                final File d = ext[i];
                if (d == null) continue;
                if (!Environment.MEDIA_MOUNTED.equals(Environment.getExternalStorageState(d))) continue;
                final boolean removable = Environment.isExternalStorageRemovable(d);
                o = new JSONObject();
                o.put("id", "ext" + i);
                o.put("label", removable ? "SD card (app folder)" : "Shared storage (app folder)");
                o.put("path", d.getAbsolutePath());
                o.put("free", free(d));
                o.put("current", d.getAbsolutePath().equals(cur));
                arr.put(o);
            }
            boolean curListed = cur.isEmpty();
            for (int i = 0; i < arr.length(); i++)
                if (arr.getJSONObject(i).optString("path").equals(cur)) curListed = true;
            if (!curListed) {
                o = new JSONObject();
                o.put("id", "custom");
                o.put("label", "Custom folder");
                o.put("path", cur);
                o.put("free", free(new File(cur)));
                o.put("current", true);
                arr.put(o);
            }
        } catch (Exception e) {
            android.util.Log.w(TAG, "options: " + e);
        }
        return arr.toString();
    }

    /** True when the app may write real file paths anywhere on shared storage. */
    public static boolean hasAllFilesAccess() {
        final Context c = ctx();
        if (c == null) return false;
        if (Build.VERSION.SDK_INT >= 30) return Environment.isExternalStorageManager();
        return c.checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE)
                == android.content.pm.PackageManager.PERMISSION_GRANTED;
    }

    /** Opens the system screen/prompt that grants all-files access. */
    public static void requestAllFilesAccess() {
        final Activity a = AurelexActivity.currentActivity();
        if (a == null) return;
        a.runOnUiThread(() -> {
            try {
                if (Build.VERSION.SDK_INT >= 30) {
                    Intent i = new Intent(android.provider.Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                            Uri.parse("package:" + a.getPackageName()));
                    try {
                        a.startActivity(i);
                    } catch (Exception e) {
                        a.startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION));
                    }
                } else {
                    a.requestPermissions(new String[] {
                            android.Manifest.permission.READ_EXTERNAL_STORAGE,
                            android.Manifest.permission.WRITE_EXTERNAL_STORAGE }, 3001);
                }
            } catch (Exception e) {
                android.util.Log.w(TAG, "requestAllFilesAccess: " + e);
            }
        });
    }

    /** Opens the folder picker; the result lands in pickedPath(). */
    public static void pickCustomFolder() {
        final Activity a = AurelexActivity.currentActivity();
        if (a == null) return;
        sPickedPath = null;
        a.runOnUiThread(() -> {
            try {
                Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
                a.startActivityForResult(i, REQUEST_PICK_STORAGE_FOLDER);
            } catch (Exception e) {
                android.util.Log.w(TAG, "pickCustomFolder: " + e);
            }
        });
    }

    /** Called by the activity's onActivityResult. */
    static void onFolderPicked(Uri treeUri) {
        sPickedPath = treeUri == null ? "" : treeUriToPath(treeUri);
    }

    /** The real path of the last picked folder ("" = cancelled/unmappable, null = none yet). */
    public static String pickedPath() {
        final String p = sPickedPath;
        if (p != null) sPickedPath = null;
        return p;
    }

    /** Maps an ExternalStorage tree uri ("primary:Dicts", "1A2B-3C4D:Dicts") to a path. */
    static String treeUriToPath(Uri treeUri) {
        try {
            if (!"com.android.externalstorage.documents".equals(treeUri.getAuthority())) return "";
            final String docId = android.provider.DocumentsContract.getTreeDocumentId(treeUri);
            final int colon = docId.indexOf(':');
            final String vol = colon >= 0 ? docId.substring(0, colon) : docId;
            final String rel = colon >= 0 ? docId.substring(colon + 1) : "";
            final String base = "primary".equalsIgnoreCase(vol)
                    ? Environment.getExternalStorageDirectory().getAbsolutePath()
                    : "/storage/" + vol;
            return rel.isEmpty() ? base : base + "/" + rel;
        } catch (Exception e) {
            return "";
        }
    }

    /**
     * Records the move; it runs at the next start. A custom folder gets a
     * "DictionaryClient" subfolder so a move never mixes with user files.
     * Returns "" on success or an error message.
     */
    public static String requestMove(String root, boolean custom) {
        final Context c = ctx();
        if (c == null) return "no context";
        String target = root == null ? "" : root;
        if (custom && !target.isEmpty()) target = new File(target, "DictionaryClient").getAbsolutePath();
        if (!target.isEmpty()) {
            final File t = new File(target);
            if (!t.exists() && !t.mkdirs()) return "Cannot create " + target;
            if (!t.canWrite()) return "Cannot write to " + target;
        }
        if (target.equals(currentRoot())) return "";
        final JSONObject p = readPrefs(c);
        try {
            p.put("pending", target);
        } catch (Exception ignored) {
        }
        writePrefs(c, p);
        return "";
    }

    /** Kills and relaunches the app so the pending move runs before the engine starts. */
    public static void restartApp() {
        final Activity a = AurelexActivity.currentActivity();
        if (a == null) return;
        try {
            final Intent i = a.getPackageManager().getLaunchIntentForPackage(a.getPackageName());
            final android.app.PendingIntent pi = android.app.PendingIntent.getActivity(
                    a, 0, i, android.app.PendingIntent.FLAG_CANCEL_CURRENT | android.app.PendingIntent.FLAG_IMMUTABLE);
            final android.app.AlarmManager am =
                    (android.app.AlarmManager) a.getSystemService(Context.ALARM_SERVICE);
            am.set(android.app.AlarmManager.RTC, System.currentTimeMillis() + 600, pi);
        } catch (Exception e) {
            android.util.Log.w(TAG, "restart schedule failed: " + e);
        }
        a.finishAffinity();
        Runtime.getRuntime().exit(0);
    }

    public static String status() { return sStatus; }

    public static void cancelPending() {
        final Context c = ctx();
        if (c == null) return;
        final JSONObject p = readPrefs(c);
        p.remove("pending");
        writePrefs(c, p);
    }

    // ---------------------------------------------------------------- move

    /** Physical directory behind files/<name> (follows the symlink). */
    private static File physical(Context c, String name) {
        final File link = new File(c.getFilesDir(), name);
        try {
            return link.getCanonicalFile();
        } catch (Exception e) {
            return link;
        }
    }

    private static boolean copyTree(File src, File dst) {
        if (src.isDirectory()) {
            if (!dst.exists() && !dst.mkdirs()) return false;
            final File[] kids = src.listFiles();
            if (kids == null) return true;
            for (File k : kids)
                if (!copyTree(k, new File(dst, k.getName()))) return false;
            return true;
        }
        try (InputStream in = new FileInputStream(src); OutputStream out = new FileOutputStream(dst)) {
            final byte[] buf = new byte[256 * 1024];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            dst.setLastModified(src.lastModified());
            return true;
        } catch (Exception e) {
            android.util.Log.w(TAG, "copy " + src + " -> " + dst + ": " + e);
            return false;
        }
    }

    private static void deleteTree(File f) {
        if (f == null) return;
        // Never follow a symlink when deleting: remove the link itself.
        try {
            if (android.system.Os.lstat(f.getAbsolutePath()) != null
                    && android.system.OsConstants.S_ISLNK(android.system.Os.lstat(f.getAbsolutePath()).st_mode)) {
                f.delete();
                return;
            }
        } catch (Exception ignored) {
        }
        final File[] kids = f.listFiles();
        if (kids != null) for (File k : kids) deleteTree(k);
        f.delete();
    }

    /**
     * Executes a pending move. Called once at startup from native main()
     * before the engine initializes. Returns a short status line ("" = nothing).
     */
    public static String applyPendingMove(Context c) {
        if (c == null) return "";
        try {
            migrateLegacyLayout(c);
        } catch (Exception e) {
            android.util.Log.w(TAG, "migrateLegacyLayout: " + e);
        }
        final JSONObject p = readPrefs(c);
        if (!p.has("pending")) return "";
        final String target = p.optString("pending", "");
        final File filesDir = c.getFilesDir();
        final File targetRoot = target.isEmpty() ? null : new File(target);
        boolean ok = true;
        String msg = "";
        for (String name : MOVED) {
            final File link = new File(filesDir, name);
            final File from = physical(c, name);
            final File to = targetRoot == null ? new File(filesDir, name + ".moving") : new File(targetRoot, name);
            try {
                if (from.getCanonicalPath().equals(to.getCanonicalPath())) continue;
            } catch (Exception ignored) {
            }
            deleteTree(to);
            boolean copied = !from.exists() || copyTree(from, to);
            if (!copied) {
                deleteTree(to);
                if ("index".equals(name)) {
                    // Indexes are a cache: drop them, the engine rebuilds.
                    to.mkdirs();
                    msg = "Indexes will be rebuilt.";
                } else {
                    ok = false;
                    msg = "Could not copy dictionaries to " + target + "; nothing was moved.";
                    break;
                }
            }
        }
        if (ok) {
            for (String name : MOVED) {
                final File link = new File(filesDir, name);
                final File old = physical(c, name);
                final boolean oldInternal = old.getAbsolutePath().startsWith(filesDir.getAbsolutePath());
                deleteTree(link); // removes the symlink, or the internal tree
                if (!oldInternal) deleteTree(old);
                try {
                    if (targetRoot == null) {
                        new File(filesDir, name + ".moving").renameTo(link);
                    } else {
                        android.system.Os.symlink(new File(targetRoot, name).getAbsolutePath(),
                                link.getAbsolutePath());
                    }
                } catch (Exception e) {
                    android.util.Log.e(TAG, "relink " + name + ": " + e);
                    msg = "Storage switch failed: " + e.getMessage();
                }
            }
            try {
                p.put("root", target);
            } catch (Exception ignored) {
            }
            if (msg.isEmpty()) msg = "Dictionaries moved.";
        } else {
            // Roll back: leave everything where it was.
            for (String name : MOVED) {
                if (targetRoot == null) deleteTree(new File(filesDir, name + ".moving"));
            }
        }
        p.remove("pending");
        writePrefs(c, p);
        sStatus = msg;
        android.util.Log.i(TAG, "applyPendingMove -> " + target + ": " + msg);
        return msg;
    }
}
