package app.liteflix.tv.data;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

import app.liteflix.tv.PlaybackRoute;
import app.liteflix.tv.data.CatalogRepository.Snapshot;

/** Resolves approved live channels from the pinned live.json snapshot. */
public final class LiveResolver {
    public static final int MAX_LIVE_CHANNELS = 500;
    private final Snapshot snapshot;

    public LiveResolver(Snapshot snapshot) {
        Wire.check(snapshot != null);
        this.snapshot = snapshot;
    }

    public List<PlaybackRoute> resolve(String channelId) {
        PlaybackRoute route = route(channelId);
        return route == null ? Collections.emptyList() : Collections.singletonList(route);
    }

    /** Ordered direct channels for the live player's channel switch list. */
    public List<PlaybackRoute> all() {
        List<PlaybackRoute> result = new ArrayList<>();
        for (String id : snapshot.liveChannelIds()) {
            PlaybackRoute route = route(id);
            if (route != null) result.add(route);
            if (result.size() >= MAX_LIVE_CHANNELS) break;
        }
        return Collections.unmodifiableList(result);
    }

    private PlaybackRoute route(String channelId) {
        if (channelId == null || !channelId.startsWith("live:")) return null;
        String id;
        try { id = Wire.id(channelId); } catch (RuntimeException invalid) { return null; }
        CatalogData.Item item = snapshot.playbackItem(id);
        if (item == null || !"live".equals(item.type) || !"DIRECT".equals(item.kind)) return null;
        String url = item.runtimeUrl != null && !item.runtimeUrl.isEmpty() ? item.runtimeUrl
                : (!item.restricted ? item.candidate : "");
        if (url == null || url.isEmpty()) return null;
        try {
            return new PlaybackRoute(id, "s1:e1", "live",
                    item.genre == null || item.genre.isEmpty() ? "直播" : item.genre,
                    item.title, "直连", item.title, format(url), url, 0);
        } catch (IllegalArgumentException rejected) {
            return null;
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
