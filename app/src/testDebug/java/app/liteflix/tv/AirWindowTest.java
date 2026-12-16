package app.liteflix.tv;

import static org.junit.Assert.*;
import java.nio.charset.StandardCharsets;
import org.junit.Test;

public final class AirWindowTest {
    private String text(AirWindow w,long now){return new String(w.playlist(now),StandardCharsets.US_ASCII);}
    @Test public void rollingWindowsStayConsistentAtEveryCutAndNeverEnd(){
        for(int c=0;c<2;c++){
            AirWindow w=new AirWindow(c);
            for(int first=0;first<180;first++){
                String list=text(w,first*4000L);
                assertEquals(list,text(w,first*4000L+3999));
                assertTrue(list.startsWith("#EXTM3U\n"));
                assertTrue(list.contains("#EXT-X-MEDIA-SEQUENCE:"+first+"\n"));
                assertTrue(list.contains("#EXT-X-DISCONTINUITY-SEQUENCE:"+first/6+"\n"));
                assertFalse(list.contains("ENDLIST"));
                assertFalse(list.contains("URI="));
                assertFalse(list.contains("://"));
                int n=first,disc=first/6;
                for(String line:list.split("\n")){
                    if(line.equals("#EXT-X-DISCONTINUITY")){disc++;continue;}
                    if(!line.startsWith("#")){
                        assertEquals(w.part(n%6),line);
                        assertEquals(n/6,disc);
                        n++;
                    }
                }
                assertEquals(first+5,n);
            }
        }
    }
    @Test public void exactAssetsAreScopedToOneChannel(){
        AirWindow a=new AirWindow(0),b=new AirWindow(1);
        assertNotEquals(a.manifest(),b.manifest());
        for(int part=0;part<6;part++) {
            String uri="asset:///airlab/"+a.part(part);
            assertTrue(a.isPart(uri));assertFalse(b.isPart(uri));
            assertFalse(a.isPart(uri+"?a"));assertFalse(a.isPart(uri+"#a"));
        }
        for(String nope:new String[]{null,"",a.manifest(),"asset:///airlab/b01.ts","asset:///airlab/a06.ts",
                "asset:///airlab/../signal/part00.ts","asset:///airlab/%61%30%31.ts",
                "file:///airlab/a00.ts","https://invalid.invalid/airlab/a00.ts"})assertFalse(a.isPart(nope));
    }
    @Test public void uptimeDoesNotDependOnDeviceCalendar(){
        AirWindow a=new AirWindow(0);
        long t=Long.MAX_VALUE;
        assertTrue(text(a,t).contains("#EXT-X-MEDIA-SEQUENCE:"+t/4000+"\n"));
    }
    @Test(expected=IllegalArgumentException.class) public void rejectsUnknownChannel(){new AirWindow(2);}
}
