package app.liteflix.tv;

import android.net.Uri;
import androidx.media3.common.C;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.datasource.BaseDataSource;
import androidx.media3.datasource.DataSpec;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import javax.net.ssl.HttpsURLConnection;

/** Media3 sees only the exact publisher MP4. No redirects or fallback URLs. */
@UnstableApi
final class SintelHttpsSource extends BaseDataSource {
    private HttpsURLConnection connection;
    private InputStream input;
    private long remaining;
    private boolean opened;

    SintelHttpsSource() { super(true); }

    @Override public long open(DataSpec data) throws IOException {
        if (connection != null || data.httpMethod != DataSpec.HTTP_METHOD_GET
                || data.httpBody != null) {
            throw new IOException("B23_REQUEST_REJECTED");
        }
        SintelRange range = SintelRange.request(data.uri.toString(), data.position, data.length);
        transferInitializing(data);
        try {
            connection = (HttpsURLConnection) new URL(SintelRange.URL).openConnection();
            connection.setInstanceFollowRedirects(false);
            connection.setUseCaches(false);
            connection.setConnectTimeout(8000);
            connection.setReadTimeout(8000);
            // ProgressiveMediaPeriod adds ICY headers even to an MP4. Do not
            // forward any DataSpec headers (cookies, identity or media metadata).
            connection.setRequestMethod("GET");
            connection.setRequestProperty("Range", range.header());
            connection.setRequestProperty("Accept-Encoding", "identity");
            range.requireResponse(connection.getResponseCode(),
                    connection.getHeaderField("Content-Type"),
                    connection.getHeaderField("Content-Encoding"),
                    connection.getHeaderField("Content-Range"),
                    connection.getHeaderField("Content-Length"));
            input = connection.getInputStream();
            remaining = range.length();
            opened = true;
            transferStarted(data);
            return remaining;
        } catch (IOException | RuntimeException problem) {
            try { close(); } catch (IOException ignored) { }
            throw problem;
        }
    }

    @Override public int read(byte[] buffer, int offset, int length) throws IOException {
        if (!opened || input == null) throw new IOException("B23_NO_OPEN_RANGE");
        if (length == 0) return 0;
        if (remaining == 0) return C.RESULT_END_OF_INPUT;
        int count = input.read(buffer, offset, (int) Math.min(remaining, length));
        if (count < 0) throw new EOFException("B23_TRUNCATED_RANGE");
        remaining -= count;
        if (count > 0) bytesTransferred(count);
        return count;
    }

    @Override public Uri getUri() { return opened ? Uri.parse(SintelRange.URL) : null; }

    @Override public void close() throws IOException {
        try {
            if (input != null) input.close();
        } finally {
            input = null;
            if (connection != null) connection.disconnect();
            connection = null;
            remaining = 0;
            if (opened) {
                opened = false;
                transferEnded();
            }
        }
    }
}
