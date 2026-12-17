package app.liteflix.tv;

import org.junit.Test;
import java.io.IOException;
import static org.junit.Assert.*;

public final class SintelRangeTest {
    @Test public void exactUrlAndRange() throws Exception {
        assertEquals("bytes=0-239096914", SintelRange.request(SintelRange.URL,0,-1).header());
        SintelRange range = SintelRange.request(SintelRange.URL,4,10);
        assertEquals("bytes=4-13", range.header());
        assertEquals(10, range.length());
        assertEquals("bytes=239096914-239096914",
                SintelRange.request(SintelRange.URL,SintelRange.SIZE-1,Long.MAX_VALUE).header());
    }
    @Test public void malformedInputsDoNotOpen() {
        for (String url : new String[] {null,"",SintelRange.URL+"?x=1",SintelRange.URL+"#x",
                SintelRange.URL.replace("https:", "http:"),
                SintelRange.URL.replace(".org/", ".org:443/"),
                SintelRange.URL.replace("-818.mp4", "-404.mp4")}) {
            assertThrows(IOException.class, () -> SintelRange.request(url,0,-1));
        }
        for (long position : new long[]{-1,SintelRange.SIZE,Long.MAX_VALUE})
            assertThrows(IOException.class, () -> SintelRange.request(SintelRange.URL,position,-1));
        for (long length : new long[]{-2,0})
            assertThrows(IOException.class, () -> SintelRange.request(SintelRange.URL,0,length));
    }
    @Test public void onlyIdentityVideoForExact206() throws Exception {
        SintelRange range = SintelRange.request(SintelRange.URL, 4, 10);
        String exact = "bytes 4-13/239096915";
        range.requireResponse(206,"video/mp4",null,exact,"10");
        range.requireResponse(206,"video/mp4","identity",exact,null);
        for (int code : new int[]{200,301,302,307,308,416})
            assertThrows(IOException.class, () -> range.requireResponse(code,"video/mp4",null,exact,"10"));
        for (String v : new String[]{null,"bytes 5-14/239096915","bytes 4-13/999","bytes 4-12/239096915"})
            assertThrows(IOException.class, () -> range.requireResponse(206,"video/mp4",null,v,"10"));
        assertThrows(IOException.class, () -> range.requireResponse(206,"text/html",null,exact,"10"));
        assertThrows(IOException.class, () -> range.requireResponse(206,"video/mp4","gzip",exact,"10"));
        assertThrows(IOException.class, () -> range.requireResponse(206,"video/mp4",null,exact,"9"));
    }
    @Test public void durationAndDimensionsIdentifyEdition() {
        assertTrue(SintelRange.sameEdition(888093,1920,818));
        assertFalse(SintelRange.sameEdition(888300,1920,818));
        assertFalse(SintelRange.sameEdition(888093,1920,1080));
        assertFalse(SintelRange.sameEdition(Long.MIN_VALUE,1920,818));
    }
}
