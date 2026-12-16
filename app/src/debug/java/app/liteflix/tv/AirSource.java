package app.liteflix.tv;

import android.content.Context;
import android.net.Uri;
import android.os.SystemClock;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.datasource.AssetDataSource;
import androidx.media3.datasource.ByteArrayDataSource;
import androidx.media3.datasource.DataSource;
import androidx.media3.datasource.DataSpec;
import androidx.media3.datasource.TransferListener;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** Match the selected channel's exact in-memory manifest or its six asset paths only. */
@UnstableApi
final class AirSource implements DataSource {
    private final Context app;
    private final AirWindow stream;
    private final List<TransferListener> listeners=new ArrayList<>();
    private DataSource opened;

    AirSource(Context app,AirWindow stream) { this.app=app;this.stream=stream; }
    @Override public void addTransferListener(TransferListener listener) {
        if(!listeners.contains(listener))listeners.add(listener);
        if(opened!=null)opened.addTransferListener(listener);
    }
    @Override public long open(DataSpec spec) throws IOException {
        if(opened!=null || spec.httpMethod!=DataSpec.HTTP_METHOD_GET || spec.httpBody!=null)
            throw new IOException("local inputs only");
        String uri=spec.uri.toString();
        if(stream.manifest().equals(uri)) {
            opened=new ByteArrayDataSource(stream.playlist(SystemClock.elapsedRealtime()));
        } else if(stream.isPart(uri))opened=new AssetDataSource(app);
        else throw new IOException("channel path rejected");
        for(TransferListener l:listeners)opened.addTransferListener(l);
        try {return opened.open(spec);}
        catch(IOException|RuntimeException e) { close();throw e; }
    }
    @Override public int read(byte[] target,int offset,int length)throws IOException {
        if(opened==null)throw new IOException("not opened");
        return opened.read(target,offset,length);
    }
    @Override public Uri getUri(){return opened==null?null:opened.getUri();}
    @Override public void close() throws IOException {
        DataSource closing=opened;opened=null;
        if(closing!=null)closing.close();
    }
}
