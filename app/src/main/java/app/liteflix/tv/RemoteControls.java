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

    void choose(Action mode, int selection, int max) {
        if (max < 1) return;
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
                return Action.NONE;
            default: break;
        }
        boolean ok=key==23||key==66||key==160;
        if(layer==Layer.CHOOSER) {
            if(key==19||key==21) choice=Math.max(0,choice-1);
            if(key==20||key==22) choice=Math.min(count-1,choice+1);
            if(ok) { layer=Layer.BAR; return Action.CONFIRM; }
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
