package app.liteflix.tv;

import android.net.Uri;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.datasource.DataSource;
import androidx.media3.datasource.DataSpec;
import androidx.media3.datasource.TransferListener;
import java.io.IOException;
import org.junit.Test;
import static org.junit.Assert.*;

@UnstableApi
public final class ControlledAssetReadTest {
    private static final LocalRoute EP2=BundledSamples.resolve(BundledSamples.ID,"s1:e2")[0];
    private static final LocalRoute EP1=BundledSamples.resolve(BundledSamples.ID,"s1:e1")[0];
    private static final class Memory implements DataSource {
        int opened,closed,read;
        public void addTransferListener(TransferListener listener){}
        public Uri getUri(){return null;}
        public long open(DataSpec spec){opened++;return 1L;}
        public int read(byte[] data,int offset,int length){read++;data[offset]=97;return 1;}
        public void close(){closed++;}
    }

    @Test public void unarmedOrDifferentSampleCannotBeIntercepted() {
        DataSource.Factory source=Memory::new;
        assertSame(source,BundledSamples.guard(EP2,source));
        ControlledAssetRead gate=ControlledAssetRead.begin();
        try {
            assertSame(source,BundledSamples.guard(EP1,source));
            assertNotSame(source,BundledSamples.guard(EP2,source));
            LocalRoute other=new LocalRoute("x",EP2.id,EP2.episode,EP2.cut,EP2.durationMs,"x","other.mp4",null);
            assertSame(source,BundledSamples.guard(other,source));
            assertThrows(IllegalStateException.class,ControlledAssetRead::begin);
        } finally {gate.close();}
        assertSame(source,BundledSamples.guard(EP2,source));
    }
    @Test public void failedOpenAndMidReadLossNeverProduceASingleSyntheticByte() throws IOException {
        Memory memory=new Memory();byte[] data={0};
        ControlledAssetRead gate=ControlledAssetRead.begin();
        try {
            DataSource source=BundledSamples.guard(EP2,()->memory).createDataSource();
            DeliveryLoss first=assertThrows(DeliveryLoss.class,()->source.open(null));
            assertSame(gate,first.signal);assertFalse(first.signal.available());
            assertEquals(0,memory.opened);
            source.close();gate.restore();assertTrue(first.signal.available());
            assertEquals(1,source.open(null));assertEquals(1,source.read(data,0,1));
            assertEquals(97,data[0]);data[0]=0;
            gate.interrupt();
            assertThrows(DeliveryLoss.class,()->source.read(data,0,1));
            assertEquals(1,memory.read);assertEquals(0,data[0]);
            source.close();assertEquals(2,memory.closed);
            assertEquals(2,gate.rejected());assertEquals(1,gate.delivered());
        } finally {gate.close();}
    }
}
