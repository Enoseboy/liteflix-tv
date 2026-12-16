package app.liteflix.tv;

import java.util.Objects;

/** Native-only match. A directory hit is never a playback permit. */
final class LocalRoute {
    final String title, id, episode, cut, label, path, captions;
    final long durationMs;
    final boolean hls;

    LocalRoute(String title, String id, String episode, String cut, long durationMs, String label,
               String path, String captions) {
        if (!Policy.id(id) || !Policy.episode(episode) || !Policy.id(cut)
                || durationMs < 1000 || durationMs > 24L*3600_000L
                || !validPath(path) || (captions != null && !validPath(captions))) {
            throw new IllegalArgumentException("Invalid native fixture");
        }
        this.title = title;
        this.id = id;
        this.episode = episode;
        this.cut = cut;
        this.durationMs = durationMs;
        this.label = label;
        this.path = path;
        this.captions = captions;
        this.hls = path.endsWith(".m3u8");
    }

    private static boolean validPath(String s) {
        return s != null && s.matches("[a-z0-9_-]+(/[a-z0-9_-]+)*\\.(mp4|m3u8|vtt)");
    }
    String identity() { return id + "/" + episode + "/" + cut; }
    boolean compatible(LocalRoute other) {
        return other != null && Objects.equals(identity(), other.identity())
                && Math.abs(durationMs - other.durationMs) <= 500;
    }
    boolean durationMatches(long d) { return d > 0 && Math.abs(d - durationMs) <= 500; }
}
