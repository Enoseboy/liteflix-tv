package app.liteflix.tv;

import org.junit.Test;
import static org.junit.Assert.*;

public final class TvQaEvidenceTest {
    @Test public void realMovementAndFramesAreBothRequired() {
        TvQaEvidence e = new TvQaEvidence();
        assertFalse(e.sample(0, 50, 1, true));
        assertFalse(e.sample(1500, 1549, 24, true));
        assertFalse(e.sample(1510, 1550, 12, true));
        assertTrue(e.sample(1600, 1600, 25, true));
        assertEquals("PASS", e.status(false));
        assertEquals("FAIL", e.status(true));
        assertEquals(24, e.frameDelta());
    }

    @Test public void seekCannotCreatePassingEvidence() {
        TvQaEvidence e = new TvQaEvidence();
        assertFalse(e.sample(0, 500, 2, true));
        assertFalse(e.sample(1800, 700000, 100, true));
        e.resetWindow();
        assertFalse(e.sample(1900, 700100, 102, true));
        assertFalse(e.sample(3400, 701600, 102, true)); // clock alone
        assertEquals("INCOMPLETE", e.status(false));
    }

    @Test public void noFirstFrameAndInterruptionNeverCount() {
        TvQaEvidence e = new TvQaEvidence();
        assertFalse(e.sample(0, 50, 1, true));
        assertFalse(e.sample(750, 750, 15, false)); // stale after disconnect
        assertEquals(0, e.advancedMs());
        assertFalse(e.sample(2000, 2000, 0, true));
        assertFalse(e.sample(2200, 2100, 40, false)); // not eligible
        assertEquals(0, e.frameDelta());
        assertEquals("FAIL", e.status(true));
    }
}
