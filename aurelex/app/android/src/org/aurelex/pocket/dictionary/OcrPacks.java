package org.aurelex.pocket.dictionary;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.UnknownHostException;
import java.net.SocketTimeoutException;
import java.net.ConnectException;
import java.security.MessageDigest;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 0.0.12: OCR language pack downloads for the "OCR languages" page.
 * Uses Android's own HTTPS stack (the Qt build ships no TLS backend).
 * The Qt side polls state(code): "idle", "run:<received>:<total>", "done",
 * "cancel", "offline", or "fail:<message>".
 *
 * 0.0.13: packs come from one pinned tessdata_fast commit, and every download
 * is checked against the size and SHA-256 recorded below before the .part file
 * is renamed. A mismatch deletes the .part file and reports a failure. The same
 * code serves the OCR screen's on-demand download (download()).
 */
public final class OcrPacks {
    /** tessdata_fast commit 8741641 ("Mention Tesseract 5 too", 2024-08-01). */
    static final String TESSDATA_COMMIT = "87416418657359cb625c412a48b6e1d6d41c29bd";
    static final String PACK_URL =
            "https://github.com/tesseract-ocr/tessdata_fast/raw/" + TESSDATA_COMMIT + "/";

    /** { code, size in bytes, SHA-256 } at TESSDATA_COMMIT (git blob ids cross-checked). */
    private static final String[][] PACKS = {
        { "eng", "4113088", "7d4322bd2a7749724879683fc3912cb542f19906c83bcc1a52132556427170b2" },
        { "deu", "1525436", "19d219bbb6672c869d20a9636c6816a81eb9a71796cb93ebe0cb1530e2cdb22d" },
        { "ita", "2701314", "b8f89e1e785118dac4d51ae042c029a64edb5c3ee42ef73027a6d412748d8827" },
        { "fra", "1130365", "ced037562e8c80c13122dece28dd477d399af80911a28791a66a63ac1e3445ca" },
        { "fas", "431500",  "db1c0a91208aff00d3cf1ed2c1d23f76419afd5f024688b4f71adc3f2ce4a505" },
    };

    static String[] pinned(String code) {
        for (String[] p : PACKS) if (p[0].equals(code)) return p;
        return null;
    }

    /** Progress + cancellation hooks for download(). */
    interface Progress {
        void onBytes(long received, long total);
        boolean cancelled();
    }

    /** Thrown when the user cancelled; the .part file is already deleted. */
    static final class CancelledException extends IOException {
        CancelledException() { super("cancelled"); }
    }

    private static final class Job {
        volatile long received;
        volatile long total;
        volatile String result; // null while running
        volatile boolean cancelled;
    }

    private static final ConcurrentHashMap<String, Job> sJobs = new ConcurrentHashMap<>();

    private OcrPacks() {}

    public static void start(final String tessdataDir, final String code, final long expected) {
        final Job old = sJobs.get(code);
        if (old != null && old.result == null) return;
        final Job job = new Job();
        final String[] pin = pinned(code);
        job.total = pin != null ? Long.parseLong(pin[1]) : expected;
        sJobs.put(code, job);
        new Thread(() -> run(job, tessdataDir, code), "ocr-pack-" + code).start();
    }

    public static void cancel(String code) {
        final Job j = sJobs.get(code);
        if (j != null) j.cancelled = true;
    }

    /** Reads a job's state; a finished job's state is returned once, then forgotten. */
    public static String state(String code) {
        final Job j = sJobs.get(code);
        if (j == null) return "idle";
        final String r = j.result;
        if (r == null) return "run:" + j.received + ":" + j.total;
        sJobs.remove(code, j);
        return r;
    }

    private static void run(final Job job, String dir, String code) {
        try {
            download(new File(dir), code, new Progress() {
                @Override public void onBytes(long received, long total) {
                    job.received = received;
                    if (total > 0) job.total = total;
                }
                @Override public boolean cancelled() { return job.cancelled; }
            });
            job.result = "done";
        } catch (CancelledException e) {
            job.result = "cancel";
        } catch (UnknownHostException | ConnectException | SocketTimeoutException e) {
            job.result = job.cancelled ? "cancel" : "offline";
        } catch (Exception e) {
            final String m = e.getMessage();
            job.result = job.cancelled ? "cancel" : "fail:" + (m == null ? e.getClass().getSimpleName() : m);
        }
    }

    /**
     * Downloads code.traineddata from the pinned commit into dir, verifying size
     * and SHA-256 before renaming code.traineddata.part. Blocking; call off the UI
     * thread. On any failure the .part file is deleted and an exception thrown.
     */
    static void download(File d, String code, Progress progress) throws IOException {
        final String[] pin = pinned(code);
        if (pin == null) throw new IOException("unknown language pack " + code);
        final long wantSize = Long.parseLong(pin[1]);
        final String wantSha = pin[2];
        d.mkdirs();
        final File dst = new File(d, code + ".traineddata");
        final File tmp = new File(d, code + ".traineddata.part");
        HttpURLConnection c = null;
        boolean ok = false;
        try {
            String url = PACK_URL + code + ".traineddata";
            for (int hop = 0; hop < 5; hop++) {
                c = (HttpURLConnection) new URL(url).openConnection();
                c.setInstanceFollowRedirects(false);
                c.setConnectTimeout(15000);
                c.setReadTimeout(30000);
                c.setRequestProperty("User-Agent", "DictionaryClient");
                final int status = c.getResponseCode();
                if (status >= 300 && status < 400) {
                    final String loc = c.getHeaderField("Location");
                    c.disconnect();
                    c = null;
                    if (loc == null) throw new IOException("bad redirect");
                    url = new URL(new URL(url), loc).toString();
                    if (!url.startsWith("https://")) throw new IOException("insecure redirect");
                    continue;
                }
                if (status != 200) throw new IOException("HTTP " + status);
                break;
            }
            if (c == null) throw new IOException("too many redirects");
            final MessageDigest md;
            try {
                md = MessageDigest.getInstance("SHA-256");
            } catch (java.security.NoSuchAlgorithmException e) {
                throw new IOException("SHA-256 unavailable");
            }
            long received = 0;
            try (InputStream in = c.getInputStream(); FileOutputStream out = new FileOutputStream(tmp)) {
                final byte[] b = new byte[65536];
                int n;
                while ((n = in.read(b)) > 0) {
                    if (progress != null && progress.cancelled()) throw new CancelledException();
                    out.write(b, 0, n);
                    md.update(b, 0, n);
                    received += n;
                    if (received > wantSize) throw new IOException("download larger than expected");
                    if (progress != null) progress.onBytes(received, wantSize);
                }
            }
            if (received != wantSize || tmp.length() != wantSize)
                throw new IOException("size mismatch (" + received + " of " + wantSize + " bytes)");
            final String gotSha = hex(md.digest());
            if (!gotSha.equals(wantSha)) throw new IOException("checksum mismatch");
            dst.delete();
            if (!tmp.renameTo(dst)) throw new IOException("cannot save the language data");
            ok = true;
        } finally {
            if (c != null) c.disconnect();
            if (!ok) tmp.delete();
        }
    }

    private static String hex(byte[] b) {
        final StringBuilder sb = new StringBuilder(b.length * 2);
        for (byte x : b) sb.append(String.format("%02x", x & 0xff));
        return sb.toString();
    }
}
