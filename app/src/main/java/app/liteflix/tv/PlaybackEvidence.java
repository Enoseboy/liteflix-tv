package app.liteflix.tv;

/** Only a rendered first frame and successive advancing video timestamps can earn position. */
final class PlaybackEvidence {
    static final long TAIL_MS=1_200L;
    private static final long REPLAY_MS=6_000L;
    private final LocalRoute route;
    private final long startMs;
    private long replayFloor=-1;
    private boolean naturalEnd,viewerSeek;
    private boolean rendered, running, ended, terminal;
    private long previousUs = -1, previousClock = -1, earnedMs = -1, targetMs;
    // Only the UI thread changes a segment. The playback callback captures the stamp
    // before posting to the UI so queued pre-seek samples cannot join a new run.
    private volatile long serial;
    private boolean segmentEarned;

    PlaybackEvidence(LocalRoute route, long resumeMs) {
        this.route = route;
        startMs = targetMs = clamp(resumeMs);
    }
    /**
     * Only for an explicit retry after STATE_ENDED. An isolated last frame
     * cannot prove completion, and resuming the identical tiny tail can loop.
     * Never rebase a seek, a different route, or a changed saved checkpoint.
     */
    static PlaybackEvidence manualRetry(LocalRoute route,long saved,PlaybackEvidence previous) {
        if(previous==null || previous.route!=route || !previous.naturalEnd || !previous.rendered
                || previous.viewerSeek || previous.ended || saved<=0 || saved>=route.durationMs
                || route.durationMs-saved>TAIL_MS) return new PlaybackEvidence(route,saved);
        final long start=Math.max(0,route.durationMs-REPLAY_MS);
        boolean shortTail=previous.startMs==saved && previous.earnedMs<0;
        // A proven tail can still end a few frames short of the protected row.
        // Another explicit OK may repeat the same window, never shift it back,
        // publish an earlier position or round this shortfall to completion.
        boolean protectedTail=previous.replayFloor==saved && previous.startMs==start
                && previous.segmentEarned && previous.earnedMs>=route.durationMs-TAIL_MS
                && previous.earnedMs<saved;
        if(!shortTail && !protectedTail) return new PlaybackEvidence(route,saved);
        PlaybackEvidence retry=new PlaybackEvidence(route,start);
        retry.replayFloor=saved;
        return retry;
    }
    long startMs() { return startMs; }
    // Replayed frames can prove motion for the watchdog, not erase a later
    // saved row. A deliberate seek wins only after a new verified frame pair.
    long checkpoint() { return replayFloor>=0 ? -1 : earnedMs; }
    long transferMs() { return replayFloor>=0 ? replayFloor : earnedMs>=0 ? earnedMs : startMs; }
    void userSeek(long at) { if(!terminal){viewerSeek=true;seek(at);} }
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
            if(viewerSeek || earnedMs>=replayFloor)replayFloor=-1;
            segmentEarned = true;
        }
        previousUs = ptsUs;
        previousClock = clockMs;
    }
    void endNormally() {
        if (!terminal) {
            naturalEnd=true;
            if (segmentEarned && checkpoint()>0 && earnedMs>=route.durationMs-TAIL_MS) ended=true;
        }
        release();
    }
    void release() { ++serial; terminal = true; running=false; resetPair(); }
    boolean matches(LocalRoute other) { return route.compatible(other); }
    long earned() { return earnedMs; }
    boolean complete() { return ended; }
}
