package app.liteflix.tv;

final class KeyMap {
    static String action(int key) {
        switch (key) {
            case 19: return "up";
            case 20: return "down";
            case 21: return "left";
            case 22: return "right";
            case 84: return "search";
            case 85: return "media";
            case 4: case 111: return "back";
            case 23: case 66: case 160: return "activate";
            default: return null;
        }
    }
    static boolean shouldSend(int action,int repeats,String key) {
        return action==0 && key!=null && (repeats==0 ||
                (!"search".equals(key) && !"activate".equals(key) && !"media".equals(key) && !"back".equals(key)));
    }
}
