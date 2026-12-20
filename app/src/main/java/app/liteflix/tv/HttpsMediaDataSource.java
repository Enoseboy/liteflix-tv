package app.liteflix.tv;

import android.net.Uri;

import androidx.media3.common.util.UnstableApi;
import androidx.media3.datasource.DataSource;
import androidx.media3.datasource.DataSpec;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.datasource.TransferListener;

import java.io.IOException;

/** HTTPS-only media DataSource factory for resolved runtime routes. */
@UnstableApi
public final class HttpsMediaDataSource implements DataSource {
    public static final class Factory implements DataSource.Factory {
        private final DefaultHttpDataSource.Factory delegate = new DefaultHttpDataSource.Factory()
                .setAllowCrossProtocolRedirects(false)
                .setConnectTimeoutMs(8000)
                .setReadTimeoutMs(8000)
                .setUserAgent("LiteFlixTV/1.0");

        @Override public DataSource createDataSource() {
            return new HttpsMediaDataSource(delegate.createDataSource());
        }
    }

    private final DataSource delegate;

    private HttpsMediaDataSource(DataSource delegate) {
        this.delegate = delegate;
    }

    private static void requireAllowed(Uri uri) throws IOException {
        if (uri == null || !"https".equalsIgnoreCase(uri.getScheme())) throw new IOException("blocked");
        String host = uri.getHost();
        if (host == null || uri.getUserInfo() != null) throw new IOException("blocked");
        String lower = host.toLowerCase();
        if (lower.equals("localhost") || lower.endsWith(".local") || lower.equals("::1")
                || lower.startsWith("127.") || lower.startsWith("10.") || lower.startsWith("169.254.")
                || lower.startsWith("0.") || lower.startsWith("[::1]")) throw new IOException("blocked");
        if (lower.startsWith("192.168.") || isPrivate172(lower)) throw new IOException("blocked");
    }

    private static boolean isPrivate172(String host) {
        if (!host.startsWith("172.")) return false;
        int dot = host.indexOf('.', 4);
        if (dot < 0) return false;
        int second = host.indexOf('.', dot + 1);
        try {
            int value = Integer.parseInt(second < 0 ? host.substring(4) : host.substring(4, second));
            return value >= 16 && value <= 31;
        } catch (NumberFormatException ignored) { return false; }
    }

    @Override public void addTransferListener(TransferListener transferListener) {
        delegate.addTransferListener(transferListener);
    }

    @Override public long open(DataSpec dataSpec) throws IOException {
        requireAllowed(dataSpec.uri);
        return delegate.open(dataSpec);
    }

    @Override public int read(byte[] buffer, int offset, int length) throws IOException {
        return delegate.read(buffer, offset, length);
    }

    @Override public Uri getUri() { return delegate.getUri(); }

    @Override public void close() throws IOException { delegate.close(); }
}
