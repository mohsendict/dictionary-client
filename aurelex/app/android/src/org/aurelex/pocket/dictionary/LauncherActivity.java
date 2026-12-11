package org.aurelex.pocket.dictionary;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;

/**
 * Dictionary Client: launcher entry and crash guard. Contains no Qt code, so it
 * always opens. On a normal launch it hands straight over to AurelexActivity.
 * If the previous launch never got as far as a running UI (the process died
 * during start-up), it shows that run's log instead, with Share/Copy buttons,
 * so a start-up crash can be diagnosed without a computer or adb.
 */
public class LauncherActivity extends Activity {
    static final String MARKER = "launch-pending";
    static final String JAVA_CRASH = "last-crash.txt";

    /** Called by AurelexActivity before Qt starts. */
    static void markLaunchStarted(Context c) {
        try (FileOutputStream o = new FileOutputStream(new File(c.getFilesDir(), MARKER))) {
            o.write(String.valueOf(System.currentTimeMillis()).getBytes("UTF-8"));
        } catch (Exception ignored) {
        }
    }

    /** Called once the app has stayed up for a while: start-up succeeded. */
    static void markLaunchSucceeded(Context c) {
        new File(c.getFilesDir(), MARKER).delete();
        new File(c.getFilesDir(), JAVA_CRASH).delete();
    }

    /** Uncaught Java exceptions on any thread: keep the stack trace for the report. */
    static void installJavaCrashHandler(final Context c) {
        final Thread.UncaughtExceptionHandler prev = Thread.getDefaultUncaughtExceptionHandler();
        if (prev instanceof CrashHandler) return;
        final Context app = c.getApplicationContext();
        Thread.setDefaultUncaughtExceptionHandler(new CrashHandler(app != null ? app : c, prev));
    }

    private static final class CrashHandler implements Thread.UncaughtExceptionHandler {
        private final Context ctx;
        private final Thread.UncaughtExceptionHandler prev;
        CrashHandler(Context c, Thread.UncaughtExceptionHandler p) { ctx = c; prev = p; }
        @Override public void uncaughtException(Thread t, Throwable e) {
            try (FileOutputStream o = new FileOutputStream(new File(ctx.getFilesDir(), JAVA_CRASH))) {
                final java.io.StringWriter sw = new java.io.StringWriter();
                e.printStackTrace(new java.io.PrintWriter(sw));
                o.write(("Thread: " + t.getName() + "\n" + sw).getBytes("UTF-8"));
            } catch (Exception ignored) {
            }
            if (prev != null) prev.uncaughtException(t, e);
        }
    }

    /** CrashLogActivity overrides this: always show the report. */
    protected boolean forceReport() { return false; }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (forceReport()) {
            showReport();
            return;
        }
        final boolean marker = new File(getFilesDir(), MARKER).exists();
        final boolean javaCrash = new File(getFilesDir(), JAVA_CRASH).exists();
        if (!marker && !javaCrash && !newCrashSinceLastLook()) {
            startMain();
            return;
        }
        showReport();
    }

    private static final String SEEN = "exit-seen";

    /** API 30+: did the main process die from a crash we have not shown yet? */
    private boolean newCrashSinceLastLook() {
        if (Build.VERSION.SDK_INT < 30) return false;
        try {
            final long seen = parseLong(readFile(new File(getFilesDir(), SEEN)).trim());
            final android.app.ActivityManager am = (android.app.ActivityManager) getSystemService(ACTIVITY_SERVICE);
            for (android.app.ApplicationExitInfo e : am.getHistoricalProcessExitReasons(getPackageName(), 0, 5)) {
                final int r = e.getReason();
                if (e.getTimestamp() > seen && (r == android.app.ApplicationExitInfo.REASON_CRASH
                        || r == android.app.ApplicationExitInfo.REASON_CRASH_NATIVE
                        || r == android.app.ApplicationExitInfo.REASON_INITIALIZATION_FAILURE))
                    return true;
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    private static long parseLong(String v) {
        try { return Long.parseLong(v); } catch (Exception e) { return 0L; }
    }

    private void markExitsSeen() {
        try (FileOutputStream o = new FileOutputStream(new File(getFilesDir(), SEEN))) {
            o.write(String.valueOf(System.currentTimeMillis()).getBytes("UTF-8"));
        } catch (Exception ignored) {
        }
    }

    private String exitInfo() {
        if (Build.VERSION.SDK_INT < 30) return "(exit reasons need Android 11+)\n";
        final StringBuilder sb = new StringBuilder();
        try {
            final android.app.ActivityManager am = (android.app.ActivityManager) getSystemService(ACTIVITY_SERVICE);
            final java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.US);
            for (android.app.ApplicationExitInfo e : am.getHistoricalProcessExitReasons(getPackageName(), 0, 6)) {
                sb.append(f.format(new java.util.Date(e.getTimestamp()))).append("  ")
                  .append(e.getProcessName()).append("  reason=").append(e.getReason())
                  .append(" status=").append(e.getStatus())
                  .append("  ").append(e.getDescription()).append('\n');
                if (Build.VERSION.SDK_INT >= 31 && e.getReason() == android.app.ApplicationExitInfo.REASON_CRASH_NATIVE) {
                    try (java.io.InputStream in = e.getTraceInputStream()) {
                        if (in != null) sb.append(printableTombstone(in)).append('\n');
                    } catch (Throwable ignored) {
                    }
                }
            }
        } catch (Throwable t) {
            sb.append("(exit reasons unavailable: ").append(t).append(")\n");
        }
        return sb.toString();
    }

    /** The native-crash trace is a protobuf; keep its readable strings (frames, signal, abort message). */
    private static String printableTombstone(java.io.InputStream in) throws java.io.IOException {
        final java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
        final byte[] buf = new byte[16384];
        int n, total = 0;
        while ((n = in.read(buf)) > 0 && total < 2_000_000) { bo.write(buf, 0, n); total += n; }
        final byte[] b = bo.toByteArray();
        final StringBuilder sb = new StringBuilder("-- native crash trace --\n");
        final StringBuilder run = new StringBuilder();
        int lines = 0;
        for (byte x : b) {
            final int c = x & 0xff;
            if (c >= 0x20 && c < 0x7f) {
                run.append((char) c);
            } else {
                if (run.length() >= 6 && lines < 400) { sb.append(run).append('\n'); lines++; }
                run.setLength(0);
            }
        }
        if (run.length() >= 6) sb.append(run).append('\n');
        return sb.toString();
    }

    private void startMain() {
        // Written here, before any Qt class is touched, so a crash in the
        // main activity's constructor still leaves the marker behind.
        markLaunchStarted(this);
        final Intent i = new Intent(this, AurelexActivity.class);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        startActivity(i);
        finish();
        overridePendingTransition(0, 0);
    }

    private String collectReport() {
        final StringBuilder sb = new StringBuilder();
        sb.append("Dictionary Client start-up report\n");
        try {
            final android.content.pm.PackageInfo pi = getPackageManager().getPackageInfo(getPackageName(), 0);
            sb.append("App ").append(pi.versionName).append(" (").append(pi.versionCode).append(")\n");
        } catch (Exception ignored) {
        }
        sb.append("Device ").append(Build.MANUFACTURER).append(' ').append(Build.MODEL)
          .append(", Android ").append(Build.VERSION.RELEASE).append(" (API ").append(Build.VERSION.SDK_INT)
          .append("), ABIs ").append(java.util.Arrays.toString(Build.SUPPORTED_ABIS)).append("\n\n");
        sb.append("== recent exits ==\n").append(exitInfo()).append('\n');
        final File jc = new File(getFilesDir(), JAVA_CRASH);
        if (jc.exists()) {
            sb.append("== Java exception ==\n").append(readFile(jc)).append("\n");
        }
        sb.append("== log ==\n");
        try {
            final Process p = Runtime.getRuntime().exec(new String[] {
                    "logcat", "-d", "-v", "threadtime", "-t", "1500" });
            try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream(), "UTF-8"))) {
                String line;
                while ((line = r.readLine()) != null) sb.append(line).append('\n');
            }
        } catch (Exception e) {
            sb.append("(could not read log: ").append(e).append(")\n");
        }
        return sb.toString();
    }

    private static String readFile(File f) {
        try (FileInputStream in = new FileInputStream(f)) {
            final byte[] b = new byte[(int) Math.min(f.length(), 256 * 1024)];
            int off = 0, n;
            while (off < b.length && (n = in.read(b, off, b.length - off)) > 0) off += n;
            return new String(b, 0, off, "UTF-8");
        } catch (Exception e) {
            return "(unreadable: " + e + ")";
        }
    }

    private void showReport() {
        final String report = collectReport();
        try (FileOutputStream o = new FileOutputStream(new File(getCacheDir(), "startup-report.txt"))) {
            o.write(report.getBytes("UTF-8"));
        } catch (Exception ignored) {
        }

        final int pad = (int) (16 * getResources().getDisplayMetrics().density);
        final LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, pad, pad, pad);
        // 0.0.12: Android 15+ draws this activity edge-to-edge (targetSdk 36);
        // keep the report clear of the status/nav bars and cutout. API 28-34
        // keep the system-fitted window, so nothing changes there.
        if (android.os.Build.VERSION.SDK_INT >= 35) {
            root.setOnApplyWindowInsetsListener((v, wi) -> {
                final int[] b = InsetsApi30.barsAndIme(wi);
                v.setPadding(pad + b[0], pad + b[1], pad + b[2], pad + b[3]);
                return wi;
            });
        }

        final TextView title = new TextView(this);
        title.setText("Dictionary Client stopped while starting last time.\n"
                + "Tap Share (or Copy) and send this report so the problem can be fixed.");
        title.setTextSize(16);
        root.addView(title);

        final LinearLayout buttons = new LinearLayout(this);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        final Button share = new Button(this);
        share.setText("Share");
        share.setOnClickListener(v -> {
            final Intent s = new Intent(Intent.ACTION_SEND);
            s.setType("text/plain");
            s.putExtra(Intent.EXTRA_SUBJECT, "Dictionary Client start-up report");
            // Large text can exceed the binder limit; keep the tail, which holds the crash.
            final String body = report.length() > 90000 ? report.substring(report.length() - 90000) : report;
            s.putExtra(Intent.EXTRA_TEXT, body);
            startActivity(Intent.createChooser(s, "Share report"));
        });
        final Button copy = new Button(this);
        copy.setText("Copy");
        copy.setOnClickListener(v -> {
            final ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            final String body = report.length() > 90000 ? report.substring(report.length() - 90000) : report;
            cm.setPrimaryClip(ClipData.newPlainText("Dictionary Client report", body));
            Toast.makeText(this, "Report copied", Toast.LENGTH_SHORT).show();
        });
        final Button retry = new Button(this);
        retry.setText("Try again");
        retry.setOnClickListener(v -> {
            new File(getFilesDir(), MARKER).delete();
            new File(getFilesDir(), JAVA_CRASH).delete();
            markExitsSeen();
            if (forceReport()) {
                final Intent i = new Intent(this, LauncherActivity.class);
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(i);
                finish();
            } else {
                startMain();
            }
        });
        buttons.addView(share);
        buttons.addView(copy);
        buttons.addView(retry);
        root.addView(buttons);

        final ScrollView sv = new ScrollView(this);
        final TextView body = new TextView(this);
        body.setTypeface(Typeface.MONOSPACE);
        body.setTextSize(10);
        body.setTextIsSelectable(true);
        body.setText(report.length() > 60000 ? "…" + report.substring(report.length() - 60000) : report);
        sv.addView(body);
        root.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);
        sv.post(() -> sv.fullScroll(ScrollView.FOCUS_DOWN));
    }
}
