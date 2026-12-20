package app.liteflix.tv.data;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.cert.Certificate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import javax.net.ssl.HttpsURLConnection;

import static org.junit.Assert.*;

public final class CmsHttpClientTest {
    @Rule public TemporaryFolder tmp = new TemporaryFolder();

    private static final class FakeConnection extends HttpsURLConnection {
        final int code;
        final byte[] body;
        final String encoding;
        boolean closed, read;
        String requestedAccept, requestedEncoding, requestedUa;
        boolean followRedirects;
        boolean useCaches;
        int connectTimeout, readTimeout;

        FakeConnection(String url, int code, byte[] body, String encoding) throws IOException {
            super(new URL(url));
            this.code = code; this.body = body; this.encoding = encoding;
        }
        @Override public void connect() {}
        @Override public void disconnect() { closed = true; }
        @Override public boolean usingProxy() { return false; }
        @Override public int getResponseCode() { return code; }
        @Override public int getContentLength() { return body.length; }
        @Override public String getContentEncoding() { return encoding; }
        @Override public String getCipherSuite() { return ""; }
        @Override public Certificate[] getLocalCertificates() { return new Certificate[0]; }
        @Override public Certificate[] getServerCertificates() { return new Certificate[0]; }
        @Override public void setInstanceFollowRedirects(boolean value) { followRedirects = value; }
        @Override public void setUseCaches(boolean value) { useCaches = value; }
        @Override public void setConnectTimeout(int timeout) { connectTimeout = timeout; }
        @Override public void setReadTimeout(int timeout) { readTimeout = timeout; }
        @Override public void setRequestProperty(String key, String value) {
            super.setRequestProperty(key, value);
            if ("Accept".equals(key)) requestedAccept = value;
            if ("Accept-Encoding".equals(key)) requestedEncoding = value;
            if ("User-Agent".equals(key)) requestedUa = value;
        }
        @Override public InputStream getInputStream() { read = true; return new ByteArrayInputStream(body); }
    }

    @Test public void requestUrlIsFixedHttpsPathAndEncodesQuery() throws Exception {
        assertEquals("https://a.example/api.php/provide/vod/?ac=detail&wd=%E6%B5%8B%E8%AF%95%20a",
                CmsHttpClient.requestUrl("https://a.example", "detail", "测试 a"));
        for (String bad : new String[]{"http://a.example", "https://a.example/prefix", "https://a.example?x=1",
                "https://u:p@a.example"}) {
            assertThrows(bad, IllegalArgumentException.class, () -> new CmsHttpClient(bad));
        }
    }

    @Test public void searchRetriesAlternateActionAndUsesSafeRequestDefaults() throws Exception {
        byte[] body = "{\"list\":[]}".getBytes(StandardCharsets.UTF_8);
        List<FakeConnection> calls = new ArrayList<>();
        CmsHttpClient client = new CmsHttpClient("https://a.example/", url -> {
            FakeConnection c = new FakeConnection(url.toString(), url.toString().contains("ac=detail") ? 500 : 200, body, null);
            calls.add(c);
            return c;
        });
        assertArrayEquals(body, client.search("测试", 1500));
        assertEquals(2, calls.size());
        assertTrue(calls.get(0).getURL().toString().contains("ac=detail"));
        assertTrue(calls.get(1).getURL().toString().contains("ac=videolist"));
        for (FakeConnection c : calls) {
            assertFalse(c.followRedirects);
            assertFalse(c.useCaches);
            assertTrue(c.closed);
            assertTrue(c.requestedAccept.contains("application/json"));
            assertEquals("identity", c.requestedEncoding);
            assertEquals("LiteFlixTV/1.0", c.requestedUa);
            assertNull(c.getRequestProperty("Authorization"));
            assertNull(c.getRequestProperty("Cookie"));
        }
        assertTrue(calls.get(1).read);
    }

    @Test public void rejectsWrongOriginEncodingLengthAndPartialBodies() throws Exception {
        byte[] body = "{\"list\":[]}".getBytes(StandardCharsets.UTF_8);
        List<FakeConnection> calls = new ArrayList<>();
        CmsHttpClient wrongUrl = new CmsHttpClient("https://a.example", url -> {
            FakeConnection c = new FakeConnection("https://evil.example/api.php/provide/vod/?ac=detail&wd=x", 200, body, null);
            calls.add(c);
            return c;
        });
        assertThrows(IOException.class, () -> wrongUrl.search("x", 800));
        assertTrue(calls.get(0).closed);
        for (FakeConnection bad : new FakeConnection[]{
                new FakeConnection("https://a.example/api.php/provide/vod/?ac=detail&wd=x", 200, body, "gzip"),
                new FakeConnection("https://a.example/api.php/provide/vod/?ac=detail&wd=x", 403, body, null)}) {
            CmsHttpClient client = new CmsHttpClient("https://a.example", url -> bad);
            assertThrows(IOException.class, () -> client.search("x", 800));
            assertTrue(bad.closed);
        }
    }
}
