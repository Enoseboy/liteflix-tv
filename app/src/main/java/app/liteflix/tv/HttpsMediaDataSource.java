package app.liteflix.tv;

import android.net.Uri;

import androidx.media3.common.util.UnstableApi;
import androidx.media3.datasource.DataSource;
import androidx.media3.datasource.DataSpec;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.datasource.TransferListener;

import java.io.IOException;

import app.liteflix.tv.data.MediaUrlPolicy;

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
        if (uri == null || !MediaUrlPolicy.allowed(uri.toString())) throw new IOException("blocked");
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
