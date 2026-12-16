package app.liteflix.tv;

/** Monotonic frame pairs, never player position or a changing live edge. */
final class AirProgress {
    enum Evidence { NONE, ADVANCING, CONFIRMED }
    private static final long REQUIRED_US=1_000_000, MAX_STEP_US=500_000;
    private long prior=-1,durationUs;
    private final PlaybackWatch watch;
    AirProgress(PlaybackWatch watch) {this.watch=watch;}
    void interrupt(){prior=-1;durationUs=0;}
    boolean confirmed(){return durationUs>=REQUIRED_US;}
    long durationUs(){return durationUs;}
    Evidence frame(long now,long pts,boolean visible,boolean playing,boolean live){
        if(!visible || !playing || !live || pts<0) {interrupt();return Evidence.NONE;}
        long previous=prior;
        prior=pts;
        if(previous<0 || pts<=previous || pts-previous>MAX_STEP_US || !watch.accept(now)) {
            durationUs=0;
            return Evidence.NONE;
        }
        if(!confirmed()) {
            durationUs+=pts-previous;
            if(confirmed())return Evidence.CONFIRMED;
        }
        return Evidence.ADVANCING;
    }
}
