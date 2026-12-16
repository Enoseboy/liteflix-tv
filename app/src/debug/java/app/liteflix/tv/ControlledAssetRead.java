package app.liteflix.tv;

import android.net.Uri;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.datasource.DataSource;
import androidx.media3.datasource.DataSpec;
import androidx.media3.datasource.TransferListener;
import java.io.IOException;
import java.util.concurrent.atomic.AtomicInteger;

/** Isolated debug-only source switch. No action, URL or Intent can arm it.
 * The paired in-process instrumentation may block reads of sample 02 only.
 * Every successful byte still comes from Media3's real local AssetDataSource. */
@UnstableApi
final class ControlledAssetRead implements DeliveryLoss.Signal {
    private static volatile ControlledAssetRead active;
    private volatile boolean open;
    private final AtomicInteger denied=new AtomicInteger(),accepted=new AtomicInteger();
    private ControlledAssetRead(){}
    static synchronized ControlledAssetRead begin() {
        if(active!=null)throw new IllegalStateException("existing-probe");
        active=new ControlledAssetRead();
        return active;
    }
    void restore(){open=true;}
    void interrupt(){open=false;}
    void close() {
        synchronized(ControlledAssetRead.class){
            open=true;
            if(active==this)active=null;
        }
    }
    int rejected(){return denied.get();}
    int delivered(){return accepted.get();}
    @Override public boolean available(){return open;}
    private void check() throws IOException {
        if(!open){denied.incrementAndGet();throw new DeliveryLoss(this);}
    }
    static DataSource.Factory guard(LocalRoute route,DataSource.Factory assetOnly){
        ControlledAssetRead gate=active;
        if(gate==null || !BundledSamples.ID.equals(route.id) || !"s1:e2".equals(route.episode)
                || !("fixture-island-e2-720.mp4".equals(route.path)
                || "fixture-island-e2-360.mp4".equals(route.path)))return assetOnly;
        return ()->new DataSource(){
            private final DataSource input=assetOnly.createDataSource();
            @Override public void addTransferListener(TransferListener listener) {input.addTransferListener(listener);}
            @Override public Uri getUri(){return input.getUri();}
            @Override public long open(DataSpec spec) throws IOException{
                gate.check();
                return input.open(spec);
            }
            @Override public int read(byte[] buffer,int offset,int length) throws IOException {
                gate.check();
                int n=input.read(buffer,offset,length);
                if(n>0)gate.accepted.incrementAndGet();
                return n;
            }
            @Override public void close() throws IOException {input.close();}
        };
    }
}
