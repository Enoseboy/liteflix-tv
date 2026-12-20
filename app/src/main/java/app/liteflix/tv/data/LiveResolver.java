package app.liteflix.tv.data;

import java.util.Collections;
import java.util.List;
import java.util.Locale;

import app.liteflix.tv.PlaybackRoute;
import app.liteflix.tv.data.CatalogRepository.Snapshot;

/** Resolves an approved live channel from the pinned live.json snapshot. */
public final class LiveResolver {
    private final Snapshot snapshot;

    public LiveResolver(Snapshot snapshot) {
        Wire.check(snapshot != null);
        this.snapshot = snapshot;
    }

    public List<PlaybackRoute> resolve(String channelId) {
        if (channelId == null || !channelId.startsWith("live:")) return Collections.emptyList();
        String id;
        try { id = Wire.id(channelId); } catch (RuntimeException invalid) { return Collections.emptyList(); }
        CatalogData.Item item = snapshot.playbackItem(id);
        if (item == null || !"live".equals(item.type) || !"DIRECT".equals(item.kind)
                || item.restricted || item.candidate == null || item.candidate.isEmpty()) {
            return Collections.emptyList();
        }
        try {
            PlaybackRoute route = new PlaybackRoute(id, "s1:e1", "live",
                    item.genre == null || item.genre.isEmpty() ? "直播" : item.genre,
                    item.title, "直连", item.title, format(item.candidate), item.candidate, 0);
            return Collections.singletonList(route);
        } catch (IllegalArgumentException rejected) {
            return Collections.emptyList();
        }
    }

    public boolean officialPage(String channelId) {
        if (channelId == null || !channelId.startsWith("live:")) return false;
        String id;
        try { id = Wire.id(channelId); } catch (RuntimeException invalid) { return false; }
        CatalogData.Item item = snapshot.playbackItem(id);
        return item != null && "live".equals(item.type) && "PAGE".equals(item.kind)
                && !item.restricted && OfficialPage.resolve(item) != null;
    }

    private static String format(String url) {
        String path = url;
        int cut = path.indexOf('?');
        if (cut >= 0) path = path.substring(0, cut);
        path = path.toLowerCase(Locale.ROOT);
        if (path.endsWith(".flv")) return "FLV";
        if (path.endsWith(".mp4")) return "MP4";
        return "HLS";
    }
}
