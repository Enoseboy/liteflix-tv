package app.liteflix.tv.data;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.TimeZone;

import static org.junit.Assert.*;

public final class CatalogDiscoveryTest {
    @Rule public TemporaryFolder tmp = new TemporaryFolder();
    private File dir;
    private JSONObject raw;
    private CatalogRepository repo;
    private boolean offline;
    private static final long DAY = Instant.parse("2026-12-16T03:00:00Z").toEpochMilli();

    private static JSONObject arc(String id,String title,String... ids) throws Exception {
        return new JSONObject().put("id",id).put("title",title).put("ids",new JSONArray(List.of(ids)));
    }
    private static JSONArray movie(int id,String title,String date) throws Exception {
        return new JSONArray().put("movie").put(id).put(title).put(date)
                .put("/kids_animation.jpg").put(7.1).put("English documentary for kids")
                .put("/doc_en.jpg").put("").put("");
    }
    private static JSONArray tv(int id,String title,String date) throws Exception {
        return new JSONArray().put("tv").put(id).put(title).put(date)
                .put("").put(7.1).put("英文少儿动画").put("").put("US").put("2,0,1");
    }
    private static JSONObject fields(JSONObject result,String key) throws Exception {
        return result.getJSONObject("sections").getJSONObject(key);
    }
    private static List<String> strings(JSONArray values) throws Exception {
        List<String> list = new ArrayList<>();
        for (int i=0; i<values.length(); i++) list.add(values.getString(i));
        return list;
    }
    private static List<String> ids(JSONObject result,String key) throws Exception {
        return strings(fields(result,key).getJSONArray("ids"));
    }

    @Before public void setup() throws Exception {
        dir = tmp.newFolder();
        JSONObject items = new JSONObject()
                .put("movie:10",movie(10,"英文儿童动画","2026-12-17"))
                .put("tv:10",tv(10,"English Documentary","2026-12-16"))
                .put("tv:11",tv(11,"Kids Story","2027-01-05"))
                .put("movie:12",movie(12,"English Cartoon","2026-12-17"))
                .put("tv:13",tv(13,"Cartoon","2026-04-19"))
                .put("movie:14",movie(14,"Calendar date missing",""))
                .put("movie:15",movie(15,"Today title","2026-12-16"));
        raw = new JSONObject().put("version","2026.12.16.1200").put("updated","2026-12-16")
                .put("source","synthetic").put("items",items)
                .put("calendar",new JSONArray(List.of("tv:11","movie:12","movie:10","tv:10","movie:15","tv:13","movie:14")))
                .put("rails",new JSONArray().put(arc("trending","本周热门","movie:10"))
                        .put(arc("week-anime","本周漫剧","tv:13","tv:10"))
                        .put(arc("global-new","全球新片","movie:12","tv:11")))
                .put("rankings",new JSONArray().put(arc("rank-high","口碑","tv:11","movie:10","tv:10")));
        repo = open();
    }
    private CatalogRepository open() {
        return new CatalogRepository(dir,d -> {
            if (offline || d != CatalogRepository.Document.CATALOG) throw new IOException("offline");
            return raw.toString().getBytes(StandardCharsets.UTF_8);
        }, () -> DAY);
    }
    private JSONObject row(String id) throws Exception {
        JSONObject records = raw.optJSONObject("classification");
        if (records == null) {
            records = new JSONObject().put("schema",1).put("catalogVersion",raw.getString("version"))
                    .put("items",new JSONObject());
            raw.put("classification",records);
        }
        JSONObject items = records.getJSONObject("items");
        JSONObject row = items.optJSONObject(id);
        if (row == null) { row = new JSONObject(); items.put(id,row); }
        return row;
    }
    private static JSONObject proof(String provider,String id) throws Exception {
        String issuer=provider.equals("publisher") ? "demo-publisher": "";
        JSONObject out=new JSONObject().put("provider",provider).put("itemId",id)
                .put("evidenceId",provider+":"+(issuer.isEmpty()?"":issuer+":")+id+".record-1")
                .put("asOf","2026-12-15");
        if (!issuer.isEmpty()) out.put("issuer",issuer);
        return out;
    }
    private void genre(String id,String... genre) throws Exception {
        row(id).put("genres",proof("tmdb",id).put("complete",true).put("values",new JSONArray(List.of(genre))));
    }
    private void language(String id,String code) throws Exception {
        row(id).put("originalLanguage",proof("tmdb",id).put("value",code));
    }
    private void audience(String id,String label) throws Exception {
        row(id).put("audience",proof("publisher",id).put("value",label)
                .put("policy","publisher-target-audience-v1").put("basis","explicit-target-audience"));
    }

    @Test public void legacyNeverGuessesFromTitleRailCountryPosterOrDescription() throws Exception {
        JSONObject dto = repo.refresh(false).toCompactJson();
        assertEquals(1,dto.getInt("schema"));
        assertEquals(List.of("movie:12","movie:10","movie:15","movie:14"),ids(dto,"movies"));
        assertEquals(List.of("tv:11","tv:10","tv:13"),ids(dto,"series"));
        for (String key : List.of("animation","documentary","englishAnimation","englishDocumentary","children","youth")) {
            assertEquals("unclassified",fields(dto,key).getString("state"));
            assertEquals(0,fields(dto,key).getInt("knownCount"));
            assertEquals(7,fields(dto,key).getInt("totalCount"));
            assertTrue(ids(dto,key).isEmpty());
        }
        assertEquals("missing",dto.getJSONObject("discovery").getJSONObject("metadata").getString("state"));
        assertEquals(7,dto.getJSONArray("items").length());
        assertEquals(3,dto.getJSONArray("rails").length());
    }

    @Test public void joinExplicitGenreOriginalLanguageAndDistinctEditorialAudience() throws Exception {
        genre("tv:10","documentary"); language("tv:10","en");
        genre("tv:11","animation"); language("tv:11","en"); audience("tv:11","children");
        genre("tv:13","animation"); language("tv:13","ja"); audience("tv:13","youth");
        genre("movie:10","animation","documentary"); audience("movie:10","youth");
        genre("movie:12","animation"); language("movie:12","en");
        language("movie:15","en");
        genre("movie:14","drama"); audience("movie:14","other");
        JSONObject dto = repo.refresh(false).toCompactJson();
        assertEquals(List.of("tv:11","movie:12","movie:10","tv:13"),ids(dto,"animation"));
        assertEquals(List.of("movie:10","tv:10"),ids(dto,"documentary"));
        assertEquals(List.of("tv:11","movie:12"),ids(dto,"englishAnimation"));
        assertEquals(List.of("tv:10"),ids(dto,"englishDocumentary"));
        assertEquals(List.of("tv:11"),ids(dto,"children"));
        assertEquals(List.of("movie:10","tv:13"),ids(dto,"youth"));
        assertEquals(5,fields(dto,"englishAnimation").getInt("knownCount"));
        assertEquals(4,fields(dto,"children").getInt("knownCount"));
        assertEquals("ready",fields(dto,"children").getString("state"));
        assertFalse(dto.toString().contains("record-1")); // provenance stays native
        assertFalse(dto.toString().contains("https:"));
        assertEquals("available",dto.getJSONObject("discovery").getJSONObject("metadata").getString("state"));
    }

    @Test public void preserveIndependentFieldsButRefuseWeakOrUnboundEvidence() throws Exception {
        genre("tv:10","documentary"); language("tv:10","en");
        row("tv:10").getJSONObject("originalLanguage").put("itemId","tv:11");
        genre("tv:11","animation"); language("tv:11","en-US"); audience("tv:11","children");
        row("tv:11").getJSONObject("audience").put("basis","general-viewing-rating");
        genre("tv:13","animation"); language("tv:13","en"); audience("tv:13","youth");
        row("tv:13").getJSONObject("genres").put("provider","fan-picks");
        row("tv:13").getJSONObject("audience").put("evidenceId","https://untrusted.example/ref");
        audience("movie:10","children"); row("movie:10").getJSONObject("audience").put("policy","unreviewed");
        genre("movie:99","documentary"); language("movie:99","en");
        row("movie:12").put("country","US").put("audioLanguage","en").put("genre","animation")
                .put("audience",new JSONArray(List.of("children","youth")));
        JSONObject dto = repo.refresh(false).toCompactJson();
        assertEquals(List.of("tv:11"),ids(dto,"animation"));
        assertEquals(List.of("tv:10"),ids(dto,"documentary"));
        for (String key : List.of("children","youth","englishAnimation","englishDocumentary"))
            assertTrue(ids(dto,key).isEmpty());
        assertEquals("partial",dto.getJSONObject("discovery").getJSONObject("metadata").getString("state"));
        assertTrue(dto.getJSONObject("discovery").getJSONObject("metadata").getInt("invalidCount")>0);
        assertEquals(7,dto.getJSONArray("items").length());
    }

    @Test public void definiteEmptyAndUnknownAreDifferent() throws Exception {
        for (String id : strings(raw.getJSONArray("calendar"))) {
            genre(id,"drama");
            audience(id,"other");
        }
        JSONObject dto = repo.refresh(false).toCompactJson();
        for (String key : List.of("animation","documentary","englishAnimation","englishDocumentary","children","youth")) {
            assertEquals("empty",fields(dto,key).getString("state"));
            assertEquals(7,fields(dto,key).getInt("knownCount"));
            assertTrue(ids(dto,key).isEmpty());
        }
        genre("movie:10","animation");
        dto = repo.refresh(true).toCompactJson();
        assertEquals("unclassified",fields(dto,"englishAnimation").getString("state"));
        assertEquals(6,fields(dto,"englishAnimation").getInt("knownCount"));
        language("movie:10","fr");
        assertEquals("empty",fields(repo.refresh(true).toCompactJson(),"englishAnimation").getString("state"));
    }

    @Test public void partialGenreProofAcceptsOnlyItsExplicitPositiveAndCachePreservesEvidenceFailures() throws Exception {
        genre("movie:10","animation");
        row("movie:10").getJSONObject("genres").put("complete",false);
        language("movie:10","en");
        JSONObject suspect = proof("tmdb","movie:12").put("value","xx");
        row("movie:12").put("originalLanguage",suspect).put("unexpected","https://untrusted.example/secret");
        JSONObject dto = repo.refresh(false).toCompactJson();
        assertEquals(List.of("movie:10"),ids(dto,"englishAnimation"));
        assertEquals(1,fields(dto,"animation").getInt("knownCount"));
        assertEquals(0,fields(dto,"documentary").getInt("knownCount"));
        assertEquals(1,dto.getJSONObject("discovery").getJSONObject("metadata").getInt("invalidCount"));
        assertFalse(dto.toString().contains("secret"));
        JSONObject reopened = open().snapshot().toCompactJson();
        assertEquals("partial",reopened.getJSONObject("discovery").getJSONObject("metadata").getString("state"));
        assertEquals(1,reopened.getJSONObject("discovery").getJSONObject("metadata").getInt("invalidCount"));
        assertEquals(List.of("movie:10"),ids(reopened,"englishAnimation"));
    }

    @Test public void liveNamesNeverBecomeOnDemandClassificationOrCalendarIds() throws Exception {
        byte[] live = """
          {"version":"2026.12.16","checked":"2026-12-16 08:54 UTC", "fail":{},
           "channels":[{"name":"英文纪录片","group":"儿童少儿","page":"https://official.example/channel"}]}
          """.getBytes(StandardCharsets.UTF_8);
        CatalogRepository r=new CatalogRepository(dir,d -> {
            if (d==CatalogRepository.Document.LIVE) return live;
            if (d!=CatalogRepository.Document.CATALOG) throw new IOException("offline");
            return raw.toString().getBytes(StandardCharsets.UTF_8);
        },()->DAY);
        CatalogRepository.Snapshot snap=r.refresh(false);
        JSONObject dto=snap.toCompactJson();
        assertEquals(8,dto.getJSONArray("items").length());
        assertEquals(7,fields(dto,"children").getInt("totalCount"));
        assertEquals(4,ids(dto,"movies").size());
        assertEquals(6,dto.getJSONObject("discovery").getInt("datedCount"));
        assertEquals(1,snap.status().getJSONObject("live").getInt("count"));
        assertTrue(ids(dto,"englishDocumentary").isEmpty());
    }

    @Test public void staleLastGoodDoesNotTurnIntoEmptyOrLeakUntrustedFields() throws Exception {
        genre("movie:10","animation"); language("movie:10","en"); audience("movie:10","children");
        CatalogRepository.Snapshot good = repo.refresh(false);
        String revision = good.revision();
        assertEquals(List.of("movie:10"),ids(good.toCompactJson(),"children"));
        offline = true;
        CatalogRepository.Snapshot failed = repo.refresh(true);
        assertEquals(revision,failed.revision());
        assertEquals(List.of("movie:10"),ids(failed.toCompactJson(),"children"));
        assertTrue(failed.status().getJSONObject("catalog").getBoolean("stale"));
        assertEquals("ready",failed.toCompactJson().getJSONObject("discovery").getString("state"));
        CatalogRepository.Snapshot reopened = open().snapshot();
        assertEquals(revision,reopened.revision());
        assertEquals(List.of("movie:10"),ids(reopened.toCompactJson(),"englishAnimation"));
        assertEquals(List.of("movie:10"),ids(reopened.toCompactJson(),"children"));
    }

    @Test public void incompatibleExtensionLeavesCurrentBaseUsableAndCannotReuseOldAttachment() throws Exception {
        CatalogRepository.Snapshot initial = repo.refresh(false);
        genre("movie:10","animation"); language("movie:10","en");
        CatalogRepository.Snapshot extended = repo.refresh(true);
        assertNotEquals(initial.revision(),extended.revision());
        assertEquals(List.of("movie:10"),ids(extended.toCompactJson(),"englishAnimation"));
        assertTrue(ids(initial.toCompactJson(),"englishAnimation").isEmpty());
        raw.getJSONObject("classification").put("catalogVersion","2026.12.16.1000");
        JSONObject projected = repo.refresh(true).toCompactJson();
        assertEquals("invalid",projected.getJSONObject("discovery").getJSONObject("metadata").getString("state"));
        assertTrue(ids(projected,"englishAnimation").isEmpty());
        assertEquals(7,projected.getJSONArray("items").length());
        assertEquals("invalid",open().snapshot().toCompactJson().getJSONObject("discovery").getJSONObject("metadata").getString("state"));
    }

    @Test public void historyAndDiscoveryCarryDistinctOrderAndDoNotUseLiveOrInventTopics() throws Exception {
        CatalogRepository.Snapshot snapshot = repo.refresh(false);
        JSONObject dto = snapshot.toCompactJson();
        JSONObject discovery = dto.getJSONObject("discovery");
        JSONArray topics = discovery.getJSONArray("topics");
        assertEquals(2,topics.length());
        assertEquals("week-anime",topics.getJSONObject(0).getString("id"));
        assertEquals(List.of("tv:13","tv:10"),strings(topics.getJSONObject(0).getJSONArray("ids")));
        assertEquals(List.of("tv:11","movie:10","tv:10"),
                strings(dto.getJSONArray("rankings").getJSONObject(0).getJSONArray("ids")));
        assertEquals(6,discovery.getInt("datedCount"));
        assertEquals(List.of("tv:11","movie:12","movie:10","tv:10","movie:15","tv:13","movie:14"),
                strings(dto.getJSONArray("calendar")));
        List<String> years = strings(discovery.getJSONArray("yearChoices"));
        assertEquals("2027",years.get(0));
        assertEquals("2015",years.get(years.size()-1));
    }

    @Test public void timeAxisIsWithinYearsAndPreservesTies() throws Exception {
        CatalogRepository.Snapshot data = repo.refresh(false);
        JSONObject soon = data.discoveryCalendar("soon","2026-12-16");
        assertEquals(3,soon.getInt("total"));
        JSONArray months = soon.getJSONArray("months");
        assertEquals(2,months.length());
        assertEquals("2026-12",months.getJSONObject(0).getString("key"));
        assertEquals("2027-01",months.getJSONObject(1).getString("key"));
        assertEquals(List.of("movie:12","movie:10"),strings(months.getJSONObject(0)
                .getJSONArray("days").getJSONObject(0).getJSONArray("ids")));
        JSONObject year = data.discoveryCalendar("2026","2026-12-16");
        assertEquals(5,year.getInt("total"));
        JSONArray december = year.getJSONArray("months").getJSONObject(0).getJSONArray("days");
        assertEquals("2026-12-17",december.getJSONObject(0).getString("date"));
        assertEquals("2026-12-16",december.getJSONObject(1).getString("date"));
        assertEquals(List.of("tv:10","movie:15"),strings(december.getJSONObject(1).getJSONArray("ids")));
        assertEquals(0,data.discoveryCalendar("2025","2026-12-16").getInt("total"));
        assertThrows(IllegalArgumentException.class,()->data.discoveryCalendar("2026-01","2026-12-16"));
        assertThrows(IllegalArgumentException.class,()->data.discoveryCalendar("soon","2026-02-29"));
    }

    @Test public void usesSystemLocalDayNotUtcAndPreservesNoCacheStates() throws Exception {
        TimeZone previous = TimeZone.getDefault();
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("America/Los_Angeles"));
            JSONObject cold = repo.snapshot().toCompactJson();
            assertEquals("loading",cold.getJSONObject("discovery").getString("state"));
            assertEquals("2026-12-15",cold.getJSONObject("discovery").getString("today"));
            assertEquals(5,repo.refresh(false).discoveryCalendar("soon").getInt("total"));
            offline = true;
            CatalogRepository empty = new CatalogRepository(tmp.newFolder(),d->{throw new IOException("offline");},()->DAY);
            JSONObject failed = empty.refresh(false).toCompactJson();
            assertEquals("error",fields(failed,"movies").getString("state"));
            assertEquals("error",failed.getJSONObject("discovery").getString("state"));
        } finally { TimeZone.setDefault(previous); }
    }
}
