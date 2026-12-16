package app.liteflix.tv;

/**
 * Main-thread only, one gate per playback attempt. Calls from media-pause,
 * isPlaying=false, Activity.onPause and disposal can carry the very same
 * proof. Rewriting an identical row mints a later timestamp and needlessly
 * supersedes an outstanding asynchronous write. This policy only coalesces
 * already accepted in-process checkpoints; it never claims a disk flush.
 */
final class HistoryWritePolicy {
    private static final long SAMPLE_MS=2_000L;
    private long positionMs=-1;
    private boolean completed;

    long stagedMs() { return positionMs; }

    boolean due(long earnedMs, boolean complete, boolean boundary) {
        if(earnedMs<=0)return false;
        if(positionMs<0 || complete!=completed)return true;
        if(earnedMs==positionMs)return false;
        return boundary || Math.abs(earnedMs-positionMs)>=SAMPLE_MS;
    }

    void staged(long earnedMs, boolean complete) {
        if(earnedMs<=0)throw new IllegalArgumentException("positive earned progress only");
        positionMs=earnedMs;
        completed=complete;
    }
}
