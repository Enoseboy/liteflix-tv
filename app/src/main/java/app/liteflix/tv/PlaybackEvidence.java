package app.liteflix.tv;

/** Only a rendered first frame and successive advancing video timestamps can earn position. */
final class PlaybackEvidence {
    private final LocalRoute route;
    private boolean rendered, running, ended, terminal;
    private long previousUs = -1, previousClock = -1, earnedMs = -1, targetMs;
    // Only the UI thread changes a segment. The playback callback captures the stamp
    // before posting to the UI so queued pre-seek samples cannot join a new run.
    private volatile long serial;
    private boolean segmentEarned;

    PlaybackEvidence(LocalRoute route, long resumeMs) {
        this.route = route;
        targetMs = clamp(resumeMs);
    }
    private long clamp(long ms) { return Math.max(0, Math.min(ms,route.durationMs - 1)); }
    long stamp() { return serial; }
    private void resetPair() { previousUs = -1; previousClock = -1; }
    void rendered() { if (!terminal) rendered = true; }
    void playing(boolean now) {
        running = now && !terminal;
        if (!running) {
            ++serial;
            resetPair();
        }
    }
    void seek(long positionMs) {
        if (terminal) return;
        ++serial;
        resetPair();
        segmentEarned = false;
        targetMs = clamp(positionMs);
    }
    void posted(long stamp, long ptsUs, long clockMs, long durationMs) {
        if (stamp == serial) frame(ptsUs,clockMs,durationMs);
    }
    void frame(long ptsUs, long clockMs, long durationMs) {
        if (terminal || !running || !rendered || !route.durationMatches(durationMs)
                || ptsUs < 0 || ptsUs > (durationMs+100L)*1000L || clockMs < 0
                || clockMs > durationMs || Math.abs(ptsUs/1000L-clockMs) > 950L) {
            resetPair();
            return;
        }
        long position = clamp(Math.min(ptsUs/1000L,clockMs));
        // Do not rebase a requested seek to unrelated frames; an explicit
        // discontinuity may move backwards but ordinary delayed frames cannot.
        if ((!segmentEarned && (Math.abs(clockMs-targetMs)>2000L
                || Math.abs(position-targetMs)>2000L)) || (segmentEarned && position<earnedMs)) {
            resetPair();
            return;
        }
        long deltaUs = ptsUs-previousUs;
        if (previousUs >= 0 && deltaUs > 0 && deltaUs <= 1000000L
                && clockMs>previousClock && clockMs-previousClock<=1500L
                && position>Math.min(previousUs/1000L,previousClock)) {
            earnedMs = position;
            segmentEarned = true;
        }
        previousUs = ptsUs;
        previousClock = clockMs;
    }
    void endNormally() {
        if (!terminal && segmentEarned && earnedMs > 0 && earnedMs >= route.durationMs - 1200L) ended = true;
        release();
    }
    void release() { ++serial; terminal = true; running=false; resetPair(); }
    boolean matches(LocalRoute other) { return route.compatible(other); }
    long earned() { return earnedMs; }
    boolean complete() { return ended; }
}
