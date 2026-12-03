package de.pixdel.coreoflight;

import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/**
 * HTTPS for the launcher's native side (src/android/android_jni.cpp HttpGet: GitHub's release API and downloads),
 * as CURL does on Linux: redirects followed by hand and only to HTTPS, 15 s to connect, 30 s without data ends it.
 */
public final class Http {
    private final HttpURLConnection connection;
    private final InputStream in;

    private Http(HttpURLConnection connection, InputStream in) {
        this.connection = connection;
        this.in = in;
    }

    /** A GET of `url` with "Name: value" headers; null unless the answer is 200. */
    public static Http open(String url, String[] headers) {
        try {
            for (int redirects = 0; redirects < 8; ++redirects) {
                URL u = new URL(url);
                if (!"https".equalsIgnoreCase(u.getProtocol())) return null;
                HttpURLConnection c = (HttpURLConnection) u.openConnection();
                c.setInstanceFollowRedirects(false);
                c.setConnectTimeout(15000);
                c.setReadTimeout(30000);
                c.setRequestProperty("User-Agent", "CoreOfLight-Android");
                if (headers != null) {
                    for (String h : headers) {
                        int colon = h.indexOf(':');
                        if (colon > 0) c.setRequestProperty(h.substring(0, colon).trim(), h.substring(colon + 1).trim());
                    }
                }
                int status = c.getResponseCode();
                if (status >= 300 && status < 400) {
                    String location = c.getHeaderField("Location");
                    c.disconnect();
                    if (location == null) return null;
                    url = new URL(u, location).toString();
                    continue;
                }
                if (status != 200) {
                    c.disconnect();
                    return null;
                }
                return new Http(c, c.getInputStream());
            }
        } catch (IOException | RuntimeException e) {
            android.util.Log.w("CoreOfLight", "http: " + e);
        }
        return null;
    }

    public long length() {
        return connection.getContentLengthLong();
    }

    /** Up to buffer.length bytes; -1 at the end. */
    public int read(byte[] buffer) throws IOException {
        return in.read(buffer);
    }

    public void close() {
        try {
            in.close();
        } catch (IOException ignored) {
        }
        connection.disconnect();
    }
}
