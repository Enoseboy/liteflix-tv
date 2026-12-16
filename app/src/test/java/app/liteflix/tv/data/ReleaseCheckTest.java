package app.liteflix.tv.data;

import org.json.JSONObject;
import org.junit.Test;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.cert.Certificate;
import javax.net.ssl.HttpsURLConnection;
import static org.junit.Assert.*;

public final class ReleaseCheckTest {
    private static JSONObject valid() throws Exception {
        return new JSONObject().put("version","1.1.2").put("versionCode",10102)
                .put("size",7102713).put("branch","v1.1.2").put("notes","修复播放进度")
                .put("url",ReleaseCheck.ORIGIN+"apk/LiteFlix-TV-v1.1.2.apk");
    }
    private static final class Conn extends HttpsURLConnection {
        final int code;
        final byte[] body;
        boolean disconnected,read;
        int declared;
        Conn(int http,String content,String path)throws Exception {
            super(new URL(path)); code=http;
            body=content.getBytes(StandardCharsets.UTF_8);declared=body.length;
        }
        @Override public void connect() {}
        @Override public void disconnect() {disconnected=true;}
        @Override public boolean usingProxy(){return false;}
        @Override public int getResponseCode(){return code;}
        @Override public String getCipherSuite(){return "TLS";}
        @Override public Certificate[] getLocalCertificates(){return null;}
        @Override public Certificate[] getServerCertificates(){return null;}
        @Override public int getContentLength(){return declared;}
        @Override public InputStream getInputStream(){read=true;return new ByteArrayInputStream(body);}
    }

    @Test public void malformedUtf8DuplicatePropertiesAndTrailingDataRejected() throws Exception {
        byte[] malformed={(byte)0xC4,0x20};
        assertThrows(org.json.JSONException.class,()->ReleaseCheck.parseBytes(malformed,1));
        for(String text:new String[]{valid()+"{}", "{\"version\":\"1.1.2\","+valid().toString().substring(1)}) {
            try { ReleaseCheck.parse(text,1); fail("invalid metadata accepted"); }
            catch(IllegalArgumentException | org.json.JSONException expected) { /* expected */ }
        }
    }
    @Test public void versionComesFromCanonicalTVReleaseOnly() throws Exception {
        String body=valid().toString();
        assertEquals("new",ReleaseCheck.parse(body,10000).getString("state"));
        assertEquals("same",ReleaseCheck.parse(body,10102).getString("state"));
        assertEquals("older",ReleaseCheck.parse(body,10301).getString("state"));
    }
    @Test public void noMismatchedOrQueryUrls() throws Exception {
        for(String url:new String[]{"https://example.invalid/a.apk",valid().getString("url")+"?t=abc",
                ReleaseCheck.ORIGIN+"apk/LiteFlix-TV-v1.1.3.apk",ReleaseCheck.ORIGIN+"../mobile.apk"}) {
            assertThrows(IllegalArgumentException.class,()->ReleaseCheck.parse(valid().put("url",url).toString(),10000));
        }
    }
    @Test public void rejectForgedSizesCodesAndVersionNames() throws Exception {
        for(Object[] pair:new Object[][]{{"size",0},{"size",536870913L},{"size","300"},{"versionCode",10101},
                {"versionCode","10102"},{"version","1.01.2"},{"version","1.100.2"},{"branch","main"}}) {
            assertThrows(IllegalArgumentException.class,()->ReleaseCheck.parse(valid()
                    .put((String)pair[0],pair[1]).toString(),10000));
        }
    }
    @Test public void noRemoteLinksOrControlCharactersFromNotes() throws Exception {
        String body=valid().put("notes","OK\u202e\nhttps://example.invalid/file").toString();
        String notes=ReleaseCheck.parse(body,1).getString("notes");
        assertTrue(notes.startsWith("OK")); assertFalse(notes.contains("https")); assertFalse(notes.contains("\u202e"));
    }
    @Test public void neverFollowRedirectsOrDownloadAPKs() throws Exception {
        Conn ok=new Conn(200,valid().toString(),ReleaseCheck.MANIFEST);
        assertEquals("new",ReleaseCheck.read(ok,1).getString("state"));
        assertFalse(ok.getInstanceFollowRedirects());assertTrue(ok.read && ok.disconnected);
        Conn empty=new Conn(404,"",ReleaseCheck.MANIFEST);
        assertEquals("absent",ReleaseCheck.read(empty,1).getString("state"));
        assertFalse(empty.read);
        for(Conn c:new Conn[]{new Conn(301,"",ReleaseCheck.MANIFEST),new Conn(200,"",ReleaseCheck.ORIGIN+"test")}) {
            assertThrows(IOException.class,()->ReleaseCheck.read(c,1));assertTrue(c.disconnected);assertFalse(c.read);
        }
    }
    @Test public void refusesOversizedAndTruncatedManifest() throws Exception {
        Conn partial=new Conn(200,valid().toString(),ReleaseCheck.MANIFEST);partial.declared++;
        assertThrows(IOException.class,()->ReleaseCheck.read(partial,1));
        Conn huge=new Conn(200,valid().toString(),ReleaseCheck.MANIFEST);huge.declared=32769;
        assertThrows(IOException.class,()->ReleaseCheck.read(huge,1));assertFalse(huge.read);
    }
}
