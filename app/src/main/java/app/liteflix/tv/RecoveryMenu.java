package app.liteflix.tv;

/** Deterministic D-pad model for the WebView-independent recovery surface. */
final class RecoveryMenu {
    enum Kind { SAMPLE, RETRY, CACHE, EXIT }
    static final class Sample {
        final String id,episode,label;
        Sample(String id,String episode,String label) {
            if(!Policy.id(id) || !Policy.episode(episode) || label==null || label.trim().isEmpty())
                throw new IllegalArgumentException("Invalid local sample");
            this.id=id;this.episode=episode;this.label=label;
        }
    }
    private final Sample[] samples;
    private int index,press=-1;
    /** Open on a matching key-up only. Never hand the orphan remote UP to a cold activity. */
    boolean confirm(int action,int repeats,int key,boolean cancelled) {
        if(cancelled){press=-1;return false;}
        if(action==0){if(repeats==0)press=key;return false;}
        boolean accepted=action==1 && press==key;
        press=-1;
        return accepted;
    }
    void cancel(){press=-1;}
    RecoveryMenu(Sample[] samples) {
        if(samples==null || samples.length>2) throw new IllegalArgumentException("only bundled samples");
        this.samples=samples.clone();
        for(Sample s:this.samples) if(s==null)throw new IllegalArgumentException("missing sample");
    }
    int size(){return samples.length+3;}
    int selection(){return index;}
    boolean move(String action) {
        cancel();
        int prev=index;
        if("up".equals(action)) index=Math.max(0,index-1);
        if("down".equals(action)) index=Math.min(size()-1,index+1);
        return prev!=index;
    }
    Sample sample(int n){return n>=0 && n<samples.length ? samples[n] : null;}
    Kind kind(int n) {
        if(n<0||n>=size())throw new IndexOutOfBoundsException("not a recovery option");
        return n<samples.length ? Kind.SAMPLE : n==samples.length ? Kind.RETRY : n==samples.length+1 ? Kind.CACHE : Kind.EXIT;
    }
}
