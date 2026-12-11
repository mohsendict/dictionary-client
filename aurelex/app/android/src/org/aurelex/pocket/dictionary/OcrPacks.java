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
import java.util.concurrent.ConcurrentHashMap;

/**
 * 0.0.12: OCR language pack downloads for the "OCR languages" page.
 * Uses Android's own HTTPS stack (the Qt build ships no TLS backend).
 * The Qt side polls state(code): "idle", "run:<received>:<total>", "done",
 * "cancel", "offline", or "fail:<message>".
 */
public final class OcrPacks {
    private static final String PACK_URL = "https://github.com/tesseract-ocr/tessdata_fast/raw/main/";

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
        job.total = expected;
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

    private static void run(Job job, String dir, String code) {
        final File d = new File(dir);
        d.mkdirs();
        final File dst = new File(d, code + ".traineddata");
        final File tmp = new File(d, code + ".traineddata.part");
        HttpURLConnection c = null;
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
                    url = c.getHeaderField("Location");
                    c.disconnect();
                    c = null;
                    if (url == null) throw new IOException("bad redirect");
                    continue;
                }
                if (status != 200) throw new IOException("HTTP " + status);
                break;
            }
            if (c == null) throw new IOException("too many redirects");
            final long len = c.getContentLengthLong();
            if (len > 0) job.total = len;
            try (InputStream in = c.getInputStream(); FileOutputStream out = new FileOutputStream(tmp)) {
                final byte[] b = new byte[65536];
                int n;
                while ((n = in.read(b)) > 0) {
                    if (job.cancelled) break;
                    out.write(b, 0, n);
                    job.received += n;
                }
            }
            if (job.cancelled) {
                tmp.delete();
                job.result = "cancel";
                return;
            }
            if (tmp.length() < 1024) throw new IOException("file too small");
            dst.delete();
            if (!tmp.renameTo(dst)) throw new IOException("cannot save the language data");
            job.result = "done";
        } catch (UnknownHostException | ConnectException | SocketTimeoutException e) {
            tmp.delete();
            job.result = job.cancelled ? "cancel" : "offline";
        } catch (Exception e) {
            tmp.delete();
            final String m = e.getMessage();
            job.result = job.cancelled ? "cancel" : "fail:" + (m == null ? e.getClass().getSimpleName() : m);
        } finally {
            if (c != null) c.disconnect();
        }
    }
}
