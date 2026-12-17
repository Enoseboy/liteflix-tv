package app.liteflix.tv;

/** Tracks actual first frame + progress on the debug-only screen, without trusting a seek. */
final class TvQaEvidence {
    private long wall = -1;
    private long position = -1;
    private int rendered;
    private long advanced;
    private int frames;
    private boolean passed;

    void resetWindow() {
        if (!passed) {
            wall = -1;
            position = -1;
            advanced = 0;
            frames = 0;
        }
    }

    boolean sample(long elapsedMs, long mediaMs, int renderedFrames, boolean eligible) {
        if (passed) return true;
        if (!eligible || mediaMs < 0 || renderedFrames <= 0) {
            resetWindow();
            return false;
        }
        if (wall < 0 || mediaMs < position || renderedFrames < rendered
                || mediaMs - position > elapsedMs - wall + 250) {
            resetWindow();
            wall = elapsedMs;
            position = mediaMs;
            rendered = renderedFrames;
            return false;
        }
        advanced = mediaMs - position;
        frames = renderedFrames - rendered;
        passed = elapsedMs - wall >= 1200 && advanced >= 1500 && frames >= 12;
        return passed;
    }

    String status(boolean failed) {
        return failed ? "FAIL" : passed ? "PASS" : "INCOMPLETE";
    }
    long advancedMs() { return advanced; }
    int frameDelta() { return frames; }
}
