package com.bloxa.android.platform;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import javax.net.ssl.HttpsURLConnection;

/**
 * Minimal platform transport called FROM C++ (JniHttpTransport). It only moves bytes over TLS using the
 * Android system trust store; it does not interpret responses. All HTTP semantics live in the C++ core.
 */
public final class PlatformHttp {
    private PlatformHttp() {}

    /** Field names/types are read by JNI — keep in sync with bloxa_jni.cpp. */
    public static final class HttpResult {
        public int status;
        public boolean transportError;
        public String[] headers;   // [name0, value0, name1, value1, ...], names lower-case
        public byte[] body;
    }

    public static HttpResult send(String method, String url, String[] headerPairs, byte[] body) {
        HttpResult r = new HttpResult();
        HttpURLConnection c = null;
        try {
            URL u = new URL(url);
            if (!"https".equals(u.getProtocol())) throw new IOException("https required");
            c = (HttpsURLConnection) u.openConnection();
            c.setConnectTimeout(10_000);
            c.setReadTimeout(15_000);
            c.setInstanceFollowRedirects(false);
            c.setUseCaches(false);
            c.setRequestMethod(method); // Android's OkHttp-backed HttpURLConnection supports PATCH and DELETE
            for (int i = 0; i + 1 < headerPairs.length; i += 2) c.setRequestProperty(headerPairs[i], headerPairs[i + 1]);
            if (body != null) {
                c.setDoOutput(true);
                c.setFixedLengthStreamingMode(body.length);
                try (OutputStream os = c.getOutputStream()) { os.write(body); }
            }
            r.status = c.getResponseCode();
            List<String> hs = new ArrayList<>();
            for (Map.Entry<String, List<String>> e : c.getHeaderFields().entrySet()) {
                if (e.getKey() == null || e.getValue().isEmpty()) continue;
                hs.add(e.getKey().toLowerCase(Locale.ROOT));
                hs.add(e.getValue().get(0));
            }
            r.headers = hs.toArray(new String[0]);
            InputStream in = r.status >= 400 ? c.getErrorStream() : c.getInputStream();
            r.body = in == null ? null : readAll(in);
        } catch (IOException | ClassCastException e) {
            r.transportError = true;
        } finally {
            if (c != null) c.disconnect();
        }
        return r;
    }

    private static byte[] readAll(InputStream in) throws IOException {
        try (InputStream is = in; ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buf = new byte[16 * 1024];
            int n;
            long total = 0;
            while ((n = is.read(buf)) > 0) {
                total += n;
                if (total > 8L * 1024 * 1024) throw new IOException("response too large");
                out.write(buf, 0, n);
            }
            return out.toByteArray();
        }
    }
}
