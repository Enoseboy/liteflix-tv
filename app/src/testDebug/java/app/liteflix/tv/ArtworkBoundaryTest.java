package app.liteflix.tv;

import org.json.JSONObject;
import org.json.JSONArray;
import org.junit.Test;
import static org.junit.Assert.*;

public final class ArtworkBoundaryTest {
    private static final String ROOT=Policy.PREFIX+"art/";
    private static String asset(String url){return BundledSamples.artworkAsset("GET",url,false);}
    @Test public void onlyThreeExactGetSubresources() {
        for(String size:new String[]{"wide","uhd","cover"}) {
            String file="tide-v1-"+size+".webp";
            assertEquals("art/"+file,asset(ROOT+file));
            assertNull(Policy.asset("GET",ROOT+file,false));
            assertNull(BundledSamples.artworkAsset("GET",ROOT+file,true));
            assertNull(BundledSamples.artworkAsset("POST",ROOT+file,false));
            assertNull(BundledSamples.artworkAsset("HEAD",ROOT+file,false));
        }
    }
    @Test public void malformedOrOffOriginPathsAreDenied() {
        for(String item:new String[]{null,"",ROOT,ROOT+"tide-v1-wide.webp?size=1", ROOT+"tide-v1-wide.webp#x",
                "art/tide-v1-wide.webp","https://example.invalid/assets/art/tide-v1-wide.webp",
                ROOT+"tide-v1-uhd.png",ROOT+"tide-v2-uhd.webp",ROOT+"Tide-v1-wide.webp",
                ROOT+"%74ide-v1-uhd.webp",ROOT+"a/../tide-v1-cover.webp",ROOT+"tide-v1-cover.webp/",
                ROOT+"tide-v1-cover.webp\n",ROOT+"tide-v1-1080.webp",ROOT+"tide-v1-cover.webp.html"})
            assertNull(asset(item));
    }
    @Test public void artworkMetadataIsOnlyOnTheBoundSample() throws Exception {
        JSONObject doc=new JSONObject().put("items",new JSONArray().put(new JSONObject()
                .put("id","movie:unrelated").put("type","movies").put("title","潮汐信号")))
                .put("featured",new JSONArray().put("movie:unrelated")).put("rails",new JSONArray());
        BundledSamples.augment(doc);
        assertEquals(2,doc.getJSONArray("featured").length());
        assertEquals("movie:lf-official-sintel",doc.getJSONArray("featured").getString(0));
        assertEquals("movie:unrelated",doc.getJSONArray("featured").getString(1));
        assertFalse(doc.getJSONArray("items").getJSONObject(3).has("originalArtwork"));
        JSONArray rows=doc.getJSONArray("items");
        assertFalse(rows.getJSONObject(0).has("originalArtwork"));
        assertFalse(rows.getJSONObject(2).has("originalArtwork"));
        JSONObject sample=rows.getJSONObject(1),art=sample.getJSONObject("originalArtwork");
        assertTrue(sample.getBoolean("sample"));
        assertEquals(sample.getString("id"),art.getString("item"));
        assertEquals(1,art.getInt("schema"));
        assertEquals("tide-v1",art.getString("stem"));
        assertFalse(art.toString().contains("://"));
        assertFalse(art.toString().contains(".webp"));
    }
}
