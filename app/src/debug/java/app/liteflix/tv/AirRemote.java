package app.liteflix.tv;

/** Deterministic channel navigation, independent of the VOD controls. */
final class AirRemote {
    enum Action { NONE, SELECT, REFRESH, PAUSE, RESUME, EXIT, OTHER }
    int channel,focus;
    boolean menu,failed,paused;
    static boolean handles(int key) {
        switch(key){
            case 4:case 19:case 20:case 21:case 22:case 23:case 66:case 82:case 85:case 87:
            case 88:case 111:case 126:case 127:case 160:case 166:case 167:return true;
            default:return false;
        }
    }
    Action input(int key,int repeat){
        if(!handles(key))return Action.OTHER;
        if(repeat!=0)return Action.NONE;
        if(key==4 || key==111) {
            if(!menu)return Action.EXIT;
            menu=false;focus=channel;
            return Action.NONE;
        }
        boolean ok=key==23||key==66||key==160;
        if(menu) {
            if(key==19 || key==21)focus=0;
            else if(key==20 || key==22)focus=1;
            else if(ok || key==82) {
                menu=false;
                if(ok && channel!=focus){
                    channel=focus;failed=paused=false;return Action.SELECT;
                }
                focus=channel;
            }
            return Action.NONE;
        }
        if(key==82 || key==21) {menu=true;focus=channel;return Action.NONE;}
        if(key==19 || key==20 || key==22 || key==166 || key==167 || key==87 || key==88) {
            channel=focus=1-channel;failed=paused=false;
            return Action.SELECT;
        }
        if((ok || key==126 || key==85) && failed) {
            failed=paused=false;
            return Action.REFRESH;
        }
        if(key==126 || ((ok || key==85) && paused)) {
            if(!paused)return Action.NONE;
            paused=false;return Action.RESUME;
        }
        if(key==127 || key==85) {
            if(failed || paused)return Action.NONE;
            paused=true;return Action.PAUSE;
        }
        if(ok){menu=true;focus=channel;return Action.NONE;}
        return Action.OTHER;
    }
}
