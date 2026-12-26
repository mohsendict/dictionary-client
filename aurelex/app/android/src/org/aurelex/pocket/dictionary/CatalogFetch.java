package org.aurelex.pocket.dictionary;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/**
 * 0.0.13: online dictionary catalog fetch over Android's own HTTPS stack.
 * The Qt build ships no TLS backend, so QNetworkAccessManager could not load
 * the https:// catalog on a device. EngineController starts one fetch with
 * start() and polls state() (same pattern as OcrPacks):
 *   "idle" | "run" | "ok:<status>" (body via body()) | "304" | "big" | "err:<message>".
 * A finished state is returned once, then the job is forgotten.
 */
public final class CatalogFetch {
    private static final Object LOCK = new Object();
    private static volatile String sState = "idle";
    private static volatile String sBody = null;
    private static volatile boolean sRunning = false;

    private CatalogFetch() {}

    /**
     * @param ifModifiedSince RFC 2822/1123 date for a conditional GET, or empty.
     * @param maxBytes        body cap; a larger document reports "big".
     * @param timeoutMs       connect + read timeout.
     */
    public static void start(final String url, final String ifModifiedSince,
                             final long maxBytes, final int timeoutMs) {
        synchronized (LOCK) {
            if (sRunning) return;
            sRunning = true;
            sState = "run";
            sBody = null;
        }
        new Thread(() -> run(url, ifModifiedSince, maxBytes, timeoutMs), "catalog-fetch").start();
    }

    public static String state() {
        synchronized (LOCK) {
            final String s = sState;
            if (!"run".equals(s) && !"idle".equals(s) && !s.startsWith("ok:")) sState = "idle";
            return s;
        }
    }

    /** The body of an "ok:" result; clears the job. */
    public static String body() {
        synchronized (LOCK) {
            final String b = sBody;
            sBody = null;
            sState = "idle";
            return b == null ? "" : b;
        }
    }

    private static void finish(String state, String body) {
        synchronized (LOCK) {
            sBody = body;
            sState = state;
            sRunning = false;
        }
    }

    private static void run(String url, String ims, long maxBytes, int timeoutMs) {
        HttpURLConnection c = null;
        try {
            int status = -1;
            for (int hop = 0; hop < 5; hop++) {
                if (!url.startsWith("https://")) throw new IOException("insecure URL");
                c = (HttpURLConnection) new URL(url).openConnection();
                c.setInstanceFollowRedirects(false);
                c.setConnectTimeout(timeoutMs);
                c.setReadTimeout(timeoutMs);
                c.setRequestProperty("User-Agent", "DictionaryClient");
                if (ims != null && !ims.isEmpty()) c.setRequestProperty("If-Modified-Since", ims);
                status = c.getResponseCode();
                if (status >= 300 && status < 400 && status != 304) {
                    final String loc = c.getHeaderField("Location");
                    c.disconnect();
                    c = null;
                    if (loc == null) throw new IOException("bad redirect");
                    url = new URL(new URL(url), loc).toString();
                    continue;
                }
                break;
            }
            if (c == null) throw new IOException("too many redirects");
            if (status == 304) { finish("304", null); return; }
            if (status < 200 || status >= 300) { finish("err:HTTP " + status, null); return; }
            final ByteArrayOutputStream buf = new ByteArrayOutputStream();
            try (InputStream in = c.getInputStream()) {
                final byte[] b = new byte[16384];
                int n;
                while ((n = in.read(b)) > 0) {
                    buf.write(b, 0, n);
                    if (buf.size() > maxBytes) { finish("big", null); return; }
                }
            }
            finish("ok:" + status, new String(buf.toByteArray(), StandardCharsets.UTF_8));
        } catch (Exception e) {
            final String m = e.getMessage();
            finish("err:" + (m == null ? e.getClass().getSimpleName() : m), null);
        } finally {
            if (c != null) c.disconnect();
        }
    }
}
