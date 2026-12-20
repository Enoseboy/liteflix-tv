package app.liteflix.tv.data;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;

import javax.net.ssl.HttpsURLConnection;

/** Production Apple-CMS HTTP adapter bound to one approved HTTPS source origin. */
public final class CmsHttpClient implements CmsMatcher.Adapter {
    static final int MAX_RESPONSE = 1024 * 1024;
    private static final String PATH = "/api.php/provide/vod/";
    private static final String[] ACTIONS = { "detail", "videolist" };

    interface ConnectionFactory { HttpsURLConnection open(URL url) throws IOException; }

    private final String origin;
    private final ConnectionFactory connections;

    public CmsHttpClient(String origin) {
        this(origin, url -> (HttpsURLConnection) url.openConnection());
    }

    CmsHttpClient(String origin, ConnectionFactory connections) {
        URI trusted = Wire.https(origin);
        Wire.check(trusted != null && trusted.getRawQuery() == null &&
                (trusted.getRawPath().isEmpty() || trusted.getRawPath().equals("/")) &&
                connections != null);
        this.origin = "https://" + trusted.getRawAuthority();
        this.connections = connections;
    }

    static String requestUrl(String origin, String action, String query) throws IOException {
        return origin + PATH + "?ac=" + action + "&wd=" +
                URLEncoder.encode(query, StandardCharsets.UTF_8.name()).replace("+", "%20");
    }

    @Override public byte[] search(String query, int timeoutMs) throws IOException, InterruptedException {
        String q = Wire.text(query, 96, false);
        if (timeoutMs < 100) throw new SocketTimeoutException("budget");
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(Math.min(timeoutMs, 12000));
        IOException failure = null;
        for (String action : ACTIONS) {
            long remaining = TimeUnit.NANOSECONDS.toMillis(deadline - System.nanoTime());
            if (remaining <= 0) throw new SocketTimeoutException("budget");
            try {
                return fetch(action, q, remaining, deadline);
            } catch (IOException failed) {
                if (Thread.currentThread().isInterrupted()) throw new InterruptedException();
                failure = failed;
            }
        }
        throw failure != null ? failure : new IOException("network");
    }

    private byte[] fetch(String action, String query, long remainingMs, long deadline)
            throws IOException, InterruptedException {
        URL url = new URL(requestUrl(origin, action, query));
        HttpsURLConnection connection = null;
        try {
            connection = connections.open(url);
            if (connection == null || !url.toExternalForm().equals(connection.getURL().toExternalForm())) {
                throw new IOException("origin");
            }
            connection.setUseCaches(false);
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout((int) Math.max(200, Math.min(remainingMs, 5000)));
            connection.setReadTimeout((int) Math.max(200, Math.min(remainingMs, 7000)));
            connection.setRequestProperty("Accept", "application/json, text/plain");
            connection.setRequestProperty("Accept-Encoding", "identity");
            connection.setRequestProperty("User-Agent", "LiteFlixTV/1.0");
            if (connection.getResponseCode() != 200) throw new IOException("http");
            int declared = connection.getContentLength();
            if (declared == 0 || declared > MAX_RESPONSE) throw new IOException("length");
            String encoding = connection.getContentEncoding();
            if (encoding != null && !"identity".equalsIgnoreCase(encoding)) throw new IOException("encoding");
            try (InputStream in = connection.getInputStream()) {
                ByteArrayOutputStream out = new ByteArrayOutputStream(8192);
                byte[] chunk = new byte[8192];
                int n;
                while ((n = in.read(chunk)) != -1) {
                    if (Thread.currentThread().isInterrupted()) throw new InterruptedException();
                    if (System.nanoTime() - deadline > 0) throw new SocketTimeoutException("budget");
                    if (n > MAX_RESPONSE - out.size()) throw new IOException("size");
                    out.write(chunk, 0, n);
                }
                byte[] body = out.toByteArray();
                if (body.length == 0 || (declared >= 0 && body.length != declared)) throw new IOException("partial");
                return body;
            }
        } finally {
            if (connection != null) connection.disconnect();
        }
    }
}
