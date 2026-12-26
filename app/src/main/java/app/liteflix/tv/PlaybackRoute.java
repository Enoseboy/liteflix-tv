package app.liteflix.tv;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * Native-only playback route resolved from an approved source snapshot.
 * The media URL stays in native memory: it is never serialized, persisted or
 * included in toString(), and the JS bridge only exchanges opaque session tokens.
 */
public final class PlaybackRoute {
    private static final Pattern HOST = Pattern.compile("(?i)(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\\.)+[a-z]{2,63}");

    public final String itemId, episodeId, siteId, siteName, title, line, label, format, url;
    public final long durationMs;

    public PlaybackRoute(String itemId, String episodeId, String siteId, String siteName,
                         String line, String label, String format, String url, long durationMs) {
        this(itemId, episodeId, siteId, siteName, label, line, label, format, url, durationMs);
    }

    public PlaybackRoute(String itemId, String episodeId, String siteId, String siteName,
                         String title, String line, String label, String format, String url, long durationMs) {
        if (!Policy.id(itemId) || !Policy.episode(episodeId) || !Policy.id(siteId)
                || siteName == null || siteName.trim().isEmpty() || siteName.length() > 96
                || title == null || title.length() > 256
                || line == null || line.length() > 96 || label == null || label.length() > 128
                || !("HLS".equals(format) || "MP4".equals(format) || "FLV".equals(format) || "WEBM".equals(format))
                || durationMs < 0 || durationMs > 24L * 3600_000L || !validMediaUrl(url)) {
            throw new IllegalArgumentException("Invalid playback route");
        }
        this.itemId = itemId;
        this.episodeId = episodeId;
        this.siteId = siteId;
        this.siteName = siteName.trim();
        this.title = title.trim().isEmpty() ? label.trim() : title.trim();
        this.line = line.trim().isEmpty() ? "默认线路" : line.trim();
        this.label = label.trim();
        this.format = format;
        this.url = url;
        this.durationMs = durationMs;
    }

    private static boolean validMediaUrl(String raw) {
        if (raw == null || raw.length() > 4096) return false;
        try {
            URI uri = new URI(raw);
            String host = uri.getHost();
            if (!"https".equals(uri.getScheme()) || host == null || host.length() > 253
                    || !HOST.matcher(host).matches() || host.toLowerCase().endsWith(".local")
                    || uri.getRawUserInfo() != null || uri.getFragment() != null
                    || uri.getPort() == 0 || uri.getPort() > 65535
                    || !uri.normalize().equals(uri)) return false;
            // Query strings are allowed only as ephemeral runtime media signatures.
            return true;
        } catch (URISyntaxException invalid) {
            return false;
        }
    }

    public String identity() { return itemId + "|" + episodeId; }

    public boolean compatible(PlaybackRoute other) {
        return other != null && Objects.equals(itemId, other.itemId)
                && Objects.equals(episodeId, other.episodeId);
    }

    @Override public String toString() {
        // Never include url: this object may be logged accidentally by callers.
        return "PlaybackRoute{" + itemId + "/" + episodeId + "/" + siteId + "/" + line + "/" + format + "}";
    }
}
