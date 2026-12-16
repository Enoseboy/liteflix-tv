package app.liteflix.tv;

/**
 * Per-route monotonic clock. Buffering or READY events cannot repeatedly reset the
 * first-frame budget. A deliberate pause or platform playback suppression freezes it.
 * The public deadline is always taken from StartPolicy, never from device speed.
 */
final class PlaybackWatch {
    private final long limit;
    private long prepared=-1, checkpoint=-1, frozen=-1, held=0;
    private boolean seenMotion, seekGrace;

    PlaybackWatch(long limit) {
        if(limit<=0)throw new IllegalArgumentException("deadline");
        this.limit=limit;
    }
    void begin(long now,boolean paused) {
        prepared=checkpoint=now;
        held=0;
        seenMotion=seekGrace=false;
        frozen=paused?now:-1;
    }
    void pause(long now,boolean suspend) {
        if(prepared<0)return;
        if(suspend) {
            if(frozen<0)frozen=now;
        } else if(frozen>=0) {
            long delta=Math.max(0,now-frozen);
            checkpoint+=delta;
            held+=delta;
            frozen=-1;
        }
    }
    long elapsed(long now) {
        return prepared<0 ? 0 : Math.max(0,(frozen<0?now:frozen)-prepared-held);
    }
    boolean due(long now) {
        return prepared>=0 && frozen<0 && now-checkpoint>=limit;
    }
    boolean accept(long now) {
        if(prepared<0 || frozen>=0 || due(now))return false;
        seenMotion=seekGrace=true;
        checkpoint=now;
        return true;
    }
    void seek(long now) {
        // A stream of seek repeats does not constitute motion. Grant one fresh
        // budget after a real moving frame, never to a paused but expired route.
        long edge=frozen<0?now:frozen;
        if(!seekGrace || edge<checkpoint || edge-checkpoint>=limit)return;
        checkpoint=edge;
        seekGrace=false;
    }
    boolean started(){return seenMotion;}
}
