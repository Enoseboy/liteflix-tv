package app.liteflix.tv.data;

import org.json.JSONException;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.SocketTimeoutException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.cert.Certificate;
import java.util.concurrent.TimeUnit;

import javax.net.ssl.HttpsURLConnection;

import static app.liteflix.tv.data.CatalogRepository.Document;
import static org.junit.Assert.*;

public final class CatalogStoreTest {
    @Rule public TemporaryFolder tmp = new TemporaryFolder();
    private static final byte[] BODY = "{}".getBytes(StandardCharsets.UTF_8);

    private static final class FakeConnection extends HttpsURLConnection {
        final int code;
        boolean closed, read;
        FakeConnection(String url, int code) throws IOException { super(new URL(url)); this.code = code; }
        @Override public void connect() {}
        @Override public void disconnect() { closed = true; }
        @Override public boolean usingProxy() { return false; }
        @Override public int getResponseCode() { return code; }
        @Override public int getContentLength() { return BODY.length; }
        @Override public String getContentEncoding() { return null; }
        @Override public String getCipherSuite() { return ""; }
        @Override public Certificate[] getLocalCertificates() { return new Certificate[0]; }
        @Override public Certificate[] getServerCertificates() { return new Certificate[0]; }
        @Override public InputStream getInputStream() { read = true; return new ByteArrayInputStream(BODY); }
    }

    @Test public void readsOnlyExactKnownEndpointWithRedirectsDisabled() throws Exception {
        Document d = Document.SOURCES;
        FakeConnection c = new FakeConnection(d.endpoint(),200);
        assertArrayEquals(BODY,CatalogStore.download(d,c));
        assertFalse(c.getUseCaches());
        assertFalse(c.getInstanceFollowRedirects());
        assertNull(c.getRequestProperty("Authorization"));
        assertNull(c.getRequestProperty("Cookie"));
        assertTrue(c.closed);
        assertTrue(c.read);
        for (String url : new String[]{d.endpoint()+"?x=y", d.endpoint()+"/more",
                d.endpoint().replace("raw.githubusercontent.com","mirror.example"),Document.LIVE.endpoint()}) {
            FakeConnection wrong = new FakeConnection(url,200);
            assertThrows(IOException.class,()->CatalogStore.download(d,wrong));
            assertFalse(wrong.read);
        }
        for (String url : CatalogStore.candidates(d)) {
            if (url.equals(d.endpoint())) continue;
            FakeConnection mirror = new FakeConnection(url,200);
            assertArrayEquals(BODY,CatalogStore.download(d,mirror));
            assertTrue(mirror.read); assertTrue(mirror.closed);
            for (String wrongUrl : new String[]{url+"?x=y",url+"/more",
                    url.replace(".json",".txt"),Document.LIVE.endpoint()}) {
                FakeConnection wrong = new FakeConnection(wrongUrl,200);
                assertThrows(IOException.class,()->CatalogStore.download(d,wrong));
                assertFalse(wrong.read);
            }
        }
        for (int code : new int[]{204,206,301,302,304,403,404,500}) {
            FakeConnection denied = new FakeConnection(d.endpoint(),code);
            assertThrows(IOException.class,()->CatalogStore.download(d,denied));
            assertTrue(denied.closed);
            assertFalse(denied.read);
        }
    }

    @Test public void fallsBackThroughFixedMirrorsOnlyWhenNeeded() throws Exception {
        Document d=Document.SOURCES;
        java.util.List<String> tried=new java.util.ArrayList<>();
        byte[] got=CatalogStore.download(d,url->{
            tried.add(url);
            if(tried.size()==1)throw new SocketTimeoutException("primary");
            return new FakeConnection(url,200);
        });
        assertArrayEquals(BODY,got);
        assertEquals(CatalogStore.candidates(d).subList(0,2),tried);
        java.util.List<String> all=new java.util.ArrayList<>();
        IOException last=assertThrows(IOException.class,()->CatalogStore.download(d,url->{
            all.add(url);
            throw new IOException("fail-"+all.size());
        }));
        assertEquals(CatalogStore.candidates(d),all);
        assertEquals("fail-"+CatalogStore.candidates(d).size(),last.getMessage());
    }

    @Test public void chunkedReadLengthCapAndTimeoutAreEnforced() throws Exception {
        assertArrayEquals(BODY,CatalogStore.boundedRead(new ByteArrayInputStream(BODY),-1,2,System.nanoTime()));
        for (int size : new int[]{1,3})
            assertThrows(IOException.class,()->CatalogStore.boundedRead(new ByteArrayInputStream(BODY),size,8,System.nanoTime()));
        assertThrows(IOException.class,()->CatalogStore.boundedRead(new ByteArrayInputStream(BODY),-1,1,System.nanoTime()));
        assertThrows(SocketTimeoutException.class,()->CatalogStore.boundedRead(new ByteArrayInputStream(BODY),-1,8,
                System.nanoTime()- TimeUnit.SECONDS.toNanos(20)));
    }

    @Test public void diskFailureOrPendingLeftoversCannotWipePreviousCopy() throws Exception {
        File dir = tmp.newFolder("store");
        CatalogStore store = new CatalogStore(dir);
        store.write(Document.LIVE,500,BODY);
        File pending = new File(dir, "live.v1.pending");
        assertTrue(pending.mkdir());
        assertThrows(IOException.class,()->store.write(Document.LIVE,800,new byte[]{9,9}));
        assertArrayEquals(BODY,store.read(Document.LIVE).bytes);
        assertEquals(500,store.read(Document.LIVE).savedAt);
        assertTrue(pending.delete());
        Files.write(pending.toPath(),new byte[]{1,2,3});
        assertArrayEquals(BODY,store.read(Document.LIVE).bytes);
        store.write(Document.LIVE,900,new byte[]{8});
        assertFalse(pending.exists());
        assertArrayEquals(new byte[]{8},store.read(Document.LIVE).bytes);
    }

    @Test public void rejectsWrongDocumentAsWellAsCorruptionAndUntrustedSizes() throws Exception {
        File dir = tmp.newFolder("corrupt");
        CatalogStore store = new CatalogStore(dir);
        store.write(Document.SOURCES,500,BODY);
        File copy = new File(dir,"catalog.v1.cache");
        File actual = new File(dir,"sources.v1.cache");
        Files.copy(actual.toPath(),copy.toPath());
        assertThrows(IOException.class,()->store.read(Document.CATALOG));
        byte[] bytes = Files.readAllBytes(actual.toPath());
        bytes[16]=127;
        Files.write(actual.toPath(),bytes);
        assertThrows(IOException.class,()->store.read(Document.SOURCES));
        Files.write(actual.toPath(),new byte[5]);
        assertThrows(IOException.class,()->store.read(Document.SOURCES));
    }

    @Test public void strictWireSyntaxIsSameOnLegacyAndroidAndDesktopJvm() throws Exception {
        for (String text : new String[]{"{\"a\":1,}","{\"a\":[1,]}","{\"a\":00}","{\"a\":1,\"a\":2}",
                "{\"a\":1,\"\\u0061\":2}","{\"a\":-01.2}","{\"a\":null} junk","{'a':1}",
                "{\"a\":\"\\q\"}","{\"a\":\"raw\nbreak\"}","{\"a\":0x10}","{\"a\":[,1]}"}) {
            try {
                Wire.object(text.getBytes(StandardCharsets.UTF_8),4096);
                fail("accepted non-JSON/ambiguous input: "+text);
            } catch (IllegalArgumentException | JSONException rejected) {
                // Different JSON implementations must both fail closed.
            }
        }
        assertThrows(JSONException.class,()->Wire.object(new byte[]{'{','"',(byte)0xc3,'"',':','0','}'},16));
        assertEquals(-0.012,Wire.object("{\"n\":-1.2e-2}".getBytes(StandardCharsets.UTF_8),128).getDouble("n"),1e-9);
    }
}
