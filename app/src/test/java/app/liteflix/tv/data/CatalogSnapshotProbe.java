package app.liteflix.tv.data;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/** Project-only metadata smoke; local fixtures by default. Prints metrics, never routes. */
public final class CatalogSnapshotProbe {
    private CatalogSnapshotProbe() {}
    public static void main(String[] args) throws Exception {
        File directory = Files.createTempDirectory("tv-p2-smoke-").toFile();
        if (args.length == 1 && "--check-public".equals(args[0])) {
            checkPublic(directory);
            return;
        }
        File input = new File(args[0]);
        CatalogRepository repo = new CatalogRepository(directory,
            d -> Files.readAllBytes(new File(input,d.name().toLowerCase(Locale.ROOT)+".json").toPath()),
            System::currentTimeMillis);
        CatalogRepository.Snapshot s = repo.refresh(true);
        JSONObject dto = s.toCompactJson(), metrics = s.status();
        for (String kind : new String[]{"catalog","live","sources"}) {
            JSONObject status = metrics.getJSONObject(kind);
            if (status.getBoolean("stale") || status.getInt("count") == 0)
                throw new AssertionError(kind + ": " + status.getString("error"));
        }
        JSONArray items = dto.getJSONArray("items");
        Set<String> ids = new HashSet<>();
        int films = 0, series = 0, episodes = 0, pages = 0, direct = 0;
        for (int i=0; i<items.length(); i++) {
            JSONObject item = items.getJSONObject(i);
            String id = item.getString("id");
            if (!ids.add(id)) throw new AssertionError("collision");
            if (id.startsWith("movie:")) films++;
            else if (id.startsWith("tv:")) { series++; episodes += s.episodeIds(id).size(); }
            else if ("PAGE".equals(item.getString("routeKind"))) pages++;
            else direct++;
            for (String ep : s.episodeIds(id)) if (!s.hasEpisode(id,ep)) throw new AssertionError("episode");
        }
        String compact = dto.toString();
        if (compact.contains("https:") || compact.contains("http:") || compact.contains("_upt=")
                || compact.contains("auth_key=")) throw new AssertionError("URL/credential leak");
        CatalogRepository.Snapshot offline = CatalogRepository.open(directory).snapshot();
        if (!s.revision().equals(offline.revision()) || !offline.toCompactJson().toString().equals(compact))
            throw new AssertionError("offline projection mismatch");
        if (args.length == 2) Files.write(new File(args[1]).toPath(),compact.getBytes(StandardCharsets.UTF_8));
        System.out.printf(Locale.ROOT,
            "Snapshot PASS movies=%d series=%d episodeIds=%d rails=%d rankings=%d calendar=%d featured=%d sites=%d liveDirect=%d livePage=%d restricted=%d compactBytes=%d%n",
            films,series,episodes,dto.getJSONArray("rails").length(),dto.getJSONArray("rankings").length(),
            dto.getJSONArray("calendar").length(), dto.getJSONArray("featured").length(),s.sites().size(),direct,pages,
            metrics.getJSONObject("live").getInt("restrictedCount"),compact.getBytes(StandardCharsets.UTF_8).length);
    }

    // Explicit opt-in only, not part of JUnit or normal builds. Endpoints are enum constants.
    private static void checkPublic(File directory) throws Exception {
        CatalogRepository repo = CatalogRepository.open(directory);
        for (int i=1; i<=3; ++i) {
            CatalogRepository.Snapshot s = repo.refresh(false);
            JSONObject status = s.status();
            boolean ready = true;
            for (String key : new String[]{"catalog","sources","live"}) {
                JSONObject feed = status.getJSONObject(key);
                ready &= !feed.getBoolean("stale");
                System.out.printf(Locale.ROOT,
                    "project raw attempt=%d feed=%s count=%d checked=%s stale=%s error=%s%n",
                    i,key,feed.getInt("count"),feed.getString("checked"),feed.getBoolean("stale"),
                    feed.getString("error"));
            }
            if (ready) {
                if (!s.revision().equals(CatalogRepository.open(directory).snapshot().revision()))
                    throw new AssertionError("cache reopen mismatch");
                System.out.println("Project raw + cache reopen: PASS");
                return;
            }
        }
        throw new AssertionError("not all project raw feeds available");
    }
}
