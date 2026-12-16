package app.liteflix.tv.probe;

/** Host-JVM contract probe. This gate does NOT write any production history. */
final class Media3FrameGate {
    private boolean rendered, running, released, failed;
    private long previousMs=-1, candidateMs=-1;
    void firstFrame() { if (!released && !failed) rendered=true; }
    void transport(boolean playing) {
        if(released || failed) return;
        running=playing;
        if(!playing) previousMs=-1;
    }
    void discontinuity() { previousMs=-1; rendered=false; }
    void failure() { failed=true; running=false; previousMs=-1; }
    void release() { released=true; running=false; previousMs=-1; }
    long observe(long positionMs, long lengthMs) {
        if(released || failed || !rendered || !running || positionMs<0 || lengthMs!=24000 || positionMs>lengthMs) {
            previousMs=-1;
            return candidateMs;
        }
        long delta=positionMs-previousMs;
        if(previousMs>=0 && delta>0 && delta<=1000)candidateMs=positionMs;
        previousMs=positionMs;
        return candidateMs;
    }
}
