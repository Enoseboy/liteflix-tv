package app.liteflix.tv;

import org.junit.Test;
import static org.junit.Assert.*;

public class PlaybackDefaultsTest {
    @Test public void clampsInvalidValuesAndRejectsOtherKeys() throws Exception {
        PlaybackDefaults p=new PlaybackDefaults(300,-1,4,-19);
        for(String key:new String[]{"aspect","speed","caption","size"})assertEquals(0,p.json().getInt(key));
        assertNull(p.changed(null));assertNull(p.changed("clear"));assertNull(p.changed("speed/2"));
        assertEquals(1f,PlaybackDefaults.rate(777),0f);assertTrue(p.subtitles());
    }
    @Test public void preferenceCyclesDoNotOverlap() {
        PlaybackDefaults p=new PlaybackDefaults(0,0,0,0);
        assertFalse(p.changed("caption").subtitles());
        assertTrue(p.changed("caption").changed("caption").subtitles());
        assertTrue(p.changed("size").fontFraction()>p.fontFraction());
        assertTrue(p.changed("size").changed("size").fontFraction()<p.fontFraction());
        assertEquals(0,p.changed("aspect").changed("aspect").changed("aspect").aspect);
        assertEquals(0,p.speed);
        for(float rate:new float[]{1f,1.25f,1.5f,2f,.75f}){
            assertEquals(rate,PlaybackDefaults.rate(p.speed),0f);p=p.changed("speed");
            assertTrue(p.subtitles());assertEquals(0,p.aspect);assertEquals(0,p.size);
        }
        assertEquals(0,p.speed);
    }
}
