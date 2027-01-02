package app.liteflix.tv;

import java.util.HashSet;
import java.util.Set;
import java.util.regex.Pattern;

/** Scoped to one VOD selection. Never persist signed media URLs. */
final class VodRecovery {
    private static final Pattern PREVIEW = Pattern.compile("预告|试看|预览|片花|花絮|trailer|preview|teaser", Pattern.CASE_INSENSITIVE);
    private final Set<String> used = new HashSet<>();
    private int switches;
    private boolean pinned;
    private long expected, transfer;

    void reset(boolean manual) {
        used.clear();
        switches = 0;
        expected = transfer = 0;
        pinned = manual;
    }

    int startupMs() { return switches == 0 ? 2500 : 6000; }
    int rebufferMs() { return switches == 0 ? 5000 : 10000; }

    boolean matches(long duration) {
        if (transfer > 0 && duration <= transfer + 1000) return false;
        if (expected <= 0) return true;
        long tolerance = Math.min(8000, Math.max(2000, expected / 50));
        return duration > 0 && Math.abs(duration - expected) <= tolerance;
    }

    int next(PlaybackRoute[] routes, int current, long position, long duration) {
        if (pinned || switches >= 2 || current < 0 || current >= routes.length) return -1;
        transfer = position;
        PlaybackRoute from = routes[current];
        used.add(from.url);
        if (expected <= 0) expected = duration > 0 ? duration : from.durationMs;
        if (position > 0 && expected <= 0) return -1;
        for (int step = 1; step < routes.length; step++) {
            int index = (current + step) % routes.length;
            PlaybackRoute to = routes[index];
            if (!from.compatible(to) || used.contains(to.url)
                    || PREVIEW.matcher(to.title + " " + to.label + " " + to.line).find()) continue;
            if (to.durationMs > 0 && (!matches(to.durationMs) || position >= to.durationMs)) continue;
            switches++;
            used.add(to.url);
            return index;
        }
        return -1;
    }
}
