package app.liteflix.tv;

/** Only a rendered first frame and successive advancing video timestamps can earn position. */
final class PlaybackEvidence {
    private final LocalRoute route;
    private boolean rendered, running, ended, terminal;
    private long previousUs = -1, earnedMs = -1, targetMs;

    PlaybackEvidence(LocalRoute route, long resumeMs) {
        this.route = route;
        targetMs = clamp(resumeMs);
    }
    private long clamp(long ms) { return Math.max(0, Math.min(ms,route.durationMs - 1)); }
    void rendered() { if (!terminal) rendered = true; }
    void playing(boolean now) {
        running = now && !terminal;
        if (!running) previousUs = -1;
    }
    void seek(long positionMs) {
        if (terminal) return;
        previousUs = -1;
        targetMs = clamp(positionMs);
    }
    void frame(long ptsUs, long clockMs, long durationMs) {
        if (terminal || !running || !rendered || !route.durationMatches(durationMs)
                || ptsUs < 0 || ptsUs > (durationMs+100L)*1000L || clockMs < 0
                || clockMs > durationMs || Math.abs(ptsUs/1000L-clockMs) > 950L) {
            previousUs = -1;
            return;
        }
        if (previousUs < 0 && Math.abs(clockMs-targetMs)>2000) {
            // Missing samples after a stall can resynchronise only by the next moving frame.
            targetMs = clamp(clockMs);
            return;
        }
        long deltaUs = ptsUs-previousUs;
        if (previousUs >= 0 && deltaUs > 0 && deltaUs <= 1000000L) {
            earnedMs = clamp(Math.min(ptsUs/1000L,clockMs));
            targetMs = earnedMs;
        }
        previousUs = ptsUs;
    }
    void endNormally() {
        if (!terminal && earnedMs >= route.durationMs - 1200L) ended = true;
        release();
    }
    void release() { terminal = true; running=false; }
    boolean matches(LocalRoute other) { return route.compatible(other); }
    long earned() { return earnedMs; }
    boolean complete() { return ended; }
}
