package app.liteflix.tv;

import java.io.Closeable;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import javax.net.ssl.HttpsURLConnection;

/** Standalone Java transport shared by the debug Media3 adapter and the desktop verifier. */
final class SintelTransport {
    private SintelTransport() {}

    static Window open(SintelRange range) throws IOException {
        HttpsURLConnection client = (HttpsURLConnection) new URL(SintelRange.URL).openConnection();
        try {
            // Do not modify global certificate, proxy, or redirect policy. A redirect at the
            // approved URL (even to the same origin) is a failed attempt, not a new request.
            client.setInstanceFollowRedirects(false);
            client.setUseCaches(false);
            client.setConnectTimeout(8000);
            client.setReadTimeout(8000);
            client.setRequestMethod("GET");
            client.setRequestProperty("Range", range.header());
            client.setRequestProperty("Accept-Encoding", "identity");
            range.requireResponse(client.getResponseCode(),
                    client.getHeaderField("Content-Type"),
                    client.getHeaderField("Content-Encoding"),
                    client.getHeaderField("Content-Range"),
                    client.getHeaderField("Content-Length"));
            return new Window(client, client.getInputStream(), range.length());
        } catch (IOException | RuntimeException problem) {
            client.disconnect();
            throw problem;
        }
    }

    static final class Window implements Closeable {
        private final HttpsURLConnection client;
        private final InputStream input;
        private long remaining;
        private boolean closed;

        private Window(HttpsURLConnection client, InputStream input, long remaining) {
            this.client = client;
            this.input = input;
            this.remaining = remaining;
        }

        int read(byte[] buffer, int offset, int length) throws IOException {
            if (closed) throw new IOException("B24_CLOSED_RANGE");
            if (length == 0) return 0;
            if (remaining == 0) return -1;
            int count = input.read(buffer, offset, (int) Math.min(remaining, length));
            if (count < 0) throw new EOFException("B23_TRUNCATED_RANGE");
            remaining -= count;
            return count;
        }

        String cipher() { return client.getCipherSuite(); }

        @Override public void close() throws IOException {
            if (closed) return;
            closed = true;
            try { input.close(); }
            finally { client.disconnect(); }
        }
    }
}
