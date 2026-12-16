package app.liteflix.tv;

/** TV remote state machine. Repeat events can navigate but never click, dismiss or switch episodes. */
final class RemoteControls {
    enum Layer { HIDDEN, INFO, BAR, CHOOSER }
    enum Action { NONE, TOGGLE, PLAY, PAUSE, REWIND, FORWARD, NEXT, PREVIOUS, CHOOSE_EPISODE,
        CHOOSE_ROUTE, SUBTITLES, ASPECT, SPEED, CONFIRM, EXIT }
    private static final Action[] ORDER={ Action.REWIND,Action.TOGGLE,Action.FORWARD,
            Action.CHOOSE_EPISODE,Action.CHOOSE_ROUTE,Action.SUBTITLES,Action.ASPECT,Action.SPEED };
    Layer layer=Layer.HIDDEN;
    int focus=1;
    int choice=0;
    int count=0;
    Action chooserKind;
    long hideAt;

    static final class Selection {
        final Action kind;
        final int index,size;
        final long generation;
        private Selection(Action kind,int index,int size,long generation){
            this.kind=kind;this.index=index;this.size=size;this.generation=generation;
        }
    }
    private long sourceGeneration;
    private Selection pending;

    static boolean handles(int key) {
        switch(key){
            case 4:case 19:case 20:case 21:case 22:case 23:case 66:case 85:case 87:case 88:
            case 89:case 90:case 111:case 126:case 127:case 160:return true;
            default:return false;
        }
    }
    // A player source can change even with no key event (automatic fallback,
    // renderer error, stop/recreate). Preserve only the valid parent button,
    // never the previous episode's list, count or deferred confirmation.
    void sourceChanged(long generation,long now) {
        if(generation<sourceGeneration)return;
        sourceGeneration=generation;
        pending=null;
        if(layer==Layer.CHOOSER)layer=Layer.BAR;
        if(layer==Layer.BAR)hideAt=now+4700;
        clearPicker();
    }
    void afterSetup(long generation,long now) {
        // Time blocked constructing the next player's UI is not reading time.
        if(generation==sourceGeneration && layer==Layer.BAR)hideAt=now+4700;
    }
    private void clearPicker() {
        chooserKind=null;
        count=0;
        choice=-1;
    }
    private int currentSize(Action kind,int episodes,int lines) {
        return kind==Action.CHOOSE_EPISODE?episodes:kind==Action.CHOOSE_ROUTE?lines:0;
    }
    void validate(long generation,int episodes,int lines,long now) {
        if(generation!=sourceGeneration ||
             (layer==Layer.CHOOSER && (count!=currentSize(chooserKind,episodes,lines) ||
                choice<0 || choice>=count)))sourceChanged(generation,now);
    }
    Selection take(long generation,int episodes,int lines) {
        if(generation!=sourceGeneration)return null;
        Selection value=pending;pending=null;
        if(value==null || value.generation!=generation ||
            value.size!=currentSize(value.kind,episodes,lines) || value.index<0 || value.index>=value.size)
            return null;
        return value;
    }
    void choose(Action mode, int selection, int max) {
        pending=null;
        if (max<1 || (mode!=Action.CHOOSE_EPISODE && mode!=Action.CHOOSE_ROUTE)) {
            if(layer==Layer.CHOOSER)layer=Layer.BAR;
            clearPicker();
            return;
        }
        for(int i=0;i<ORDER.length;i++)if(ORDER[i]==mode)focus=i;
        chooserKind=mode;
        layer=Layer.CHOOSER;
        choice=Math.max(0,Math.min(selection,max-1));
        count=max;
    }
    boolean expire(long now) {
        if((layer==Layer.BAR||layer==Layer.INFO)&&now>=hideAt) {
            layer=Layer.HIDDEN;
            return true;
        }
        return false;
    }
    Action input(int key, int repeats,long now) {
        if(!handles(key))return Action.NONE;
        pending=null;
        if (repeats>0 && !(key>=19&&key<=22 || key==89 || key==90)) return Action.NONE;
        hideAt=now+4700;
        switch(key) {
            case 85: return Action.TOGGLE;
            case 126: return Action.PLAY;
            case 127: return Action.PAUSE;
            case 87: return Action.NEXT;
            case 88: return Action.PREVIOUS;
            case 89: return Action.REWIND;
            case 90: return Action.FORWARD;
            case 4: case 111:
                if(layer==Layer.HIDDEN) return Action.EXIT;
                layer=layer==Layer.CHOOSER?Layer.BAR:Layer.HIDDEN;
                clearPicker();
                return Action.NONE;
            default: break;
        }
        boolean ok=key==23||key==66||key==160;
        if(layer==Layer.CHOOSER) {
            if(key==19||key==21) choice=Math.max(0,choice-1);
            if(key==20||key==22) choice=Math.min(count-1,choice+1);
            if(ok) {
                pending=new Selection(chooserKind,choice,count,sourceGeneration);
                layer=Layer.BAR;
                clearPicker();
                return Action.CONFIRM;
            }
            return Action.NONE;
        }
        if(layer==Layer.BAR) {
            if(key==21) focus=Math.max(0,focus-1);
            if(key==22) focus=Math.min(ORDER.length-1,focus+1);
            if(key==20) layer=Layer.HIDDEN;
            if(key==19) layer=Layer.INFO;
            return ok?ORDER[focus]:Action.NONE;
        }
        if(key==19) layer=Layer.INFO;
        if(key==20) layer=Layer.BAR;
        if(key==21) return Action.REWIND;
        if(key==22) return Action.FORWARD;
        return ok?Action.TOGGLE:Action.NONE;
    }
}
