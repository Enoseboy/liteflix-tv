package app.liteflix.tv;

import android.net.Uri;
import androidx.media3.common.C;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.datasource.BaseDataSource;
import androidx.media3.datasource.DataSpec;
import java.io.IOException;

/** Media3 sees only the exact publisher MP4. No redirects or fallback URLs. */
@UnstableApi
final class SintelHttpsSource extends BaseDataSource {
    private SintelTransport.Window window;
    private boolean opened;

    SintelHttpsSource() { super(true); }

    @Override public long open(DataSpec data) throws IOException {
        if (window != null || data.httpMethod != DataSpec.HTTP_METHOD_GET || data.httpBody != null) {
            throw new IOException("B23_REQUEST_REJECTED");
        }
        SintelRange range = SintelRange.request(data.uri.toString(), data.position, data.length);
        transferInitializing(data);
        try {
            // ProgressiveMediaPeriod adds ICY headers even to an MP4. None of its
            // request headers or identity fields cross into the fixed transport.
            window = SintelTransport.open(range);
            opened = true;
            transferStarted(data);
            return range.length();
        } catch (IOException | RuntimeException problem) {
            try { close(); } catch (IOException ignored) { }
            throw problem;
        }
    }

    @Override public int read(byte[] buffer, int offset, int length) throws IOException {
        if (!opened || window == null) throw new IOException("B23_NO_OPEN_RANGE");
        int n = window.read(buffer, offset, length);
        if (n == -1) return C.RESULT_END_OF_INPUT;
        if (n > 0) bytesTransferred(n);
        return n;
    }

    @Override public Uri getUri() { return opened ? Uri.parse(SintelRange.URL) : null; }

    @Override public void close() throws IOException {
        try {
            if (window != null) window.close();
        } finally {
            window = null;
            if (opened) {
                opened = false;
                transferEnded();
            }
        }
    }
}
