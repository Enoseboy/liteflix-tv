package app.liteflix.tv.data;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Instant;
import java.util.TimeZone;

/** Isolated fixture probe, never bundled in Android. stdout is DTO only, caller controls destination. */
public final class CatalogDiscoveryProbe {
    private CatalogDiscoveryProbe() {}
    public static void main(String[] args) throws Exception {
        if (args.length!=2) throw new IllegalArgumentException("catalog.json and local YYYY-MM-DD required");
        File tmp=Files.createTempDirectory("tv-discovery-fixtures-").toFile();
        File input=new File(args[0]);
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
            long at=Instant.parse(args[1]+"T12:00:00Z").toEpochMilli();
            CatalogRepository repo=new CatalogRepository(tmp,d->{
                if (d!=CatalogRepository.Document.CATALOG) throw new IOException("fixture");
                return Files.readAllBytes(input.toPath());
            },()->at);
            CatalogRepository.Snapshot snapshot=repo.refresh(false);
            JSONObject dto=snapshot.toCompactJson();
            if (snapshot.status().getJSONObject("catalog").getBoolean("stale"))
                throw new AssertionError("real fixture did not parse");
            JSONObject menu=dto.getJSONObject("discovery");
            JSONArray years=menu.getJSONArray("yearChoices"), views=new JSONArray();
            views.put(snapshot.discoveryCalendar("soon"));
            for (int i=0;i<years.length();i++) views.put(snapshot.discoveryCalendar(years.getString(i)));
            // Validate only IDs, counts and dates. No titles, images or upstream links in the probe output.
            JSONArray topics=new JSONArray(), rails=menu.getJSONArray("topics");
            for (int i=0;i<rails.length();i++) {
                JSONObject rail=rails.getJSONObject(i);
                topics.put(new JSONObject().put("id",rail.getString("id")).put("ids",rail.getJSONArray("ids")));
            }
            JSONArray rankings=new JSONArray(), lists=dto.getJSONArray("rankings");
            for (int i=0;i<lists.length();i++) {
                JSONObject rail=lists.getJSONObject(i);
                rankings.put(new JSONObject().put("id",rail.getString("id")).put("ids",rail.getJSONArray("ids")));
            }
            System.out.print(new JSONObject().put("today",menu.getString("today")).put("years",years)
                    .put("datedCount",menu.getInt("datedCount")).put("topics",topics).put("rankings",rankings)
                    .put("metadata",menu.getJSONObject("metadata")).put("views",views).put("sections",dto.getJSONObject("sections")));
        } finally {
            File[] files=tmp.listFiles();
            if (files!=null) for(File f:files) Files.deleteIfExists(f.toPath());
            Files.deleteIfExists(tmp.toPath());
        }
    }
}
