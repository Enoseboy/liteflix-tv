package app.liteflix.tv;

/** Holds only a proven or previously trusted start, never the current seek target.
 * A recovery signal is not playback, and can request just one retry until a new
 * moving frame is proved or the viewer explicitly selects a new source. */
final class ResumeGate {
    static final long STABLE_MS=900;
    private DeliveryLoss.Signal signal;
    private LocalRoute bound;
    private long gen,offset,upSince=-1;
    private boolean retried;

    void discard() {signal=null;bound=null;upSince=-1;offset=0;}
    void fresh() {discard();retried=false;}
    boolean pending(){return signal!=null;}
    boolean connected(){return pending() && upSince>=0;}
    void proved(){if(!pending())retried=false;}

    boolean hold(long generation,LocalRoute route,DeliveryLoss loss,long earned,long origin) {
        if(loss==null || route==null || retried || pending())return false;
        signal=loss.signal;
        gen=generation;
        bound=route;
        offset=valid(route,earned)?earned:valid(route,origin)?origin:0;
        return true;
    }
    private static boolean valid(LocalRoute route,long p){return p>=0 && p<route.durationMs;}
    long offset(LocalRoute route) {return pending() && bound.compatible(route) && valid(route,offset)?offset:0;}
    long take(long generation,LocalRoute route,long now,boolean foreground,boolean paused) {
        if(!pending())return -1;
        // Even two CDN lines of the same cut cannot share an availability callback.
        if(generation<gen)return -1;
        if(gen!=generation || route!=bound) {discard();return -1;}
        if(!foreground || !signal.available()) {upSince=-1;return -1;}
        if(upSince<0 || now<upSince)upSince=now;
        if(paused || now-upSince<STABLE_MS)return -1;
        retried=true;
        long restart=offset;
        discard();
        return restart;
    }
}
