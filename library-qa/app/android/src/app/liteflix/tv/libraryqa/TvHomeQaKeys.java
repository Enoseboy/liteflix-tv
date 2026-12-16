package app.liteflix.tv.libraryqa;

/** Mappings from Android documented KeyEvent constants to the isolated web adapter. */
final class TvHomeQaKeys {
    private TvHomeQaKeys() {}

    static String action(int keyCode) {
        switch (keyCode) {
            case 19: return "up";       // KEYCODE_DPAD_UP
            case 20: return "down";     // KEYCODE_DPAD_DOWN
            case 21: return "left";     // KEYCODE_DPAD_LEFT
            case 22: return "right";    // KEYCODE_DPAD_RIGHT
            case 85: return "media";    // KEYCODE_MEDIA_PLAY_PAUSE
            case 23:
            case 66:
            case 160: return "activate"; // DPAD_CENTER / ENTER / NUMPAD_ENTER
            default: return null;
        }
    }

    static boolean shouldSend(int action, int repeats, String key) {
        return action == 0 && key != null && (repeats == 0 || (!"activate".equals(key) && !"media".equals(key)));
    }
}
