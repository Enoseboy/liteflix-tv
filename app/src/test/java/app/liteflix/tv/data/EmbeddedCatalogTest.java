package app.liteflix.tv.data;

import org.json.*;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import static org.junit.Assert.*;

public final class EmbeddedCatalogTest {
    @Rule public TemporaryFolder tmp=new TemporaryFolder();
    static byte[] read(String file) throws IOException {
        Path p=Paths.get("app/src/main/assets/embedded",file);
        if(!Files.exists(p)) p=Paths.get("src/main/assets/embedded",file);
        return Files.readAllBytes(p);
    }
    @Test public void coldOfflineAndRemoteNeverErasePackedEvidence() throws Exception {
        byte[] packed=read("catalog.json"), evidence=read("qa-sources.json");
        final int[] attempts={0};
        File dir=tmp.newFolder("offline");
        CatalogRepository r=new CatalogRepository(dir,d->{attempts[0]++;throw new IOException("offline");},()->1700000000000L,EmbeddedCatalogTest::read);
        CatalogRepository.Snapshot boot=r.snapshot();
        assertTrue(boot.toCompactJson().getJSONArray("items").length()>1000);
        assertTrue(boot.status().getJSONObject("catalog").getBoolean("bundled"));
        assertEquals(0,boot.sites().size());assertEquals(0,boot.liveChannelIds().size());assertEquals(0,attempts[0]);
        assertTrue(r.refresh(true).status().getJSONObject("catalog").getBoolean("bundled"));
        assertTrue(attempts[0]>0);
        assertEquals(boot.revision(),r.snapshot().revision());
        JSONObject updated=new JSONObject(new String(packed,java.nio.charset.StandardCharsets.UTF_8));
        updated.put("version","2026.12.27");
        byte[] next=updated.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8);
        CatalogRepository remote=new CatalogRepository(dir,d->{if(d==CatalogRepository.Document.CATALOG)return next;throw new IOException();},()->1700000000100L,EmbeddedCatalogTest::read);
        CatalogRepository.Snapshot sync=remote.refresh(true);
        assertFalse(sync.status().getJSONObject("catalog").getBoolean("bundled"));
        assertEquals("2026.12.27",sync.status().getJSONObject("catalog").getString("version"));
        assertArrayEquals(evidence,read("qa-sources.json"));
        assertEquals(4,EmbeddedEvidence.summaries(evidence).length());
        assertTrue(remote.clearDiskCache());
        CatalogRepository after=new CatalogRepository(dir,d->{throw new IOException();},()->1700000000200L,EmbeddedCatalogTest::read);
        assertTrue(after.snapshot().status().getJSONObject("catalog").getBoolean("bundled"));
    }
    @Test public void debugPlaybackIsExplicitAndNeverAdmitted() throws Exception {
        byte[] bytes=read("qa-sources.json");
        assertTrue(EmbeddedEvidence.debugRoutes(false,bytes,"nasa-svs-14319-concert").isEmpty());
        assertTrue(EmbeddedEvidence.debugRoutes(true,bytes,"https://invalid.example/a.webm").isEmpty());
        assertTrue(EmbeddedEvidence.debugRoutes(true,bytes,"nasa-svs-14313-concert").isEmpty());
        java.util.List<app.liteflix.tv.PlaybackRoute> earth=EmbeddedEvidence.debugRoutes(true,bytes,"nasa-svs-14319-concert");
        assertEquals(2,earth.size());assertEquals("WEBM",earth.get(0).format);
        assertEquals("qa:nasa-svs-14319-concert",earth.get(0).itemId);
        assertFalse(earth.get(0).toString().contains("https://"));
        assertEquals("MP4",EmbeddedEvidence.debugRoutes(true,bytes,"nasa-svs-4893-shadow").get(0).format);
        assertEquals("WEBM",EmbeddedEvidence.debugRoutes(true,bytes,"nasa-svs-14320-concert").get(0).format);
        JSONObject tampered=new JSONObject(new String(bytes,java.nio.charset.StandardCharsets.UTF_8));
        tampered.getJSONArray("entries").getJSONObject(0).getJSONArray("routes").getJSONObject(0)
            .put("url","https://assets.science.nasa.gov/unreviewed.webm");
        assertTrue(EmbeddedEvidence.debugRoutes(true,tampered.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8),"nasa-svs-14319-concert").isEmpty());
    }
    @Test public void summaryHasNoUrlsOrCapability() throws Exception {
        byte[] evidence=read("qa-sources.json");
        JSONArray summary=EmbeddedEvidence.summaries(evidence);
        assertEquals(4,summary.length());
        assertEquals(2,summary.getJSONObject(0).getInt("services"));
        assertEquals("art/nasa-earth-concert.jpg",summary.getJSONObject(0).getJSONObject("artwork").getString("file"));
        assertFalse(summary.getJSONObject(1).has("artwork"));
        assertEquals("art/nasa-south-pole.jpg",summary.getJSONObject(3).getJSONObject("artwork").getString("file"));
        assertFalse(summary.toString().contains("https:"));
        assertFalse(summary.toString().contains("boundRoutes"));
        for(int i=0;i<summary.length();i++){
            assertFalse(summary.getJSONObject(i).getBoolean("deviceAccepted"));
            assertTrue(summary.getJSONObject(i).getBoolean("silent"));
        }
        JSONObject corrupt=new JSONObject(new String(evidence,java.nio.charset.StandardCharsets.UTF_8));
        corrupt.getJSONArray("entries").getJSONObject(0).put("deviceAccepted",true);
        try{ EmbeddedEvidence.summaries(corrupt.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));fail("must reject"); }
        catch(IllegalArgumentException expected){}
    }
}
