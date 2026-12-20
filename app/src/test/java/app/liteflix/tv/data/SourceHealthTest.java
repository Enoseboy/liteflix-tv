package app.liteflix.tv.data;

import org.junit.Test;

import static org.junit.Assert.*;

public final class SourceHealthTest {
    @Test public void twoFailuresPauseThenLadderAndPermanent() {
        SourceHealth health = new SourceHealth();
        long t = 1000;
        assertTrue(health.available("a", t));
        health.failure("a", t);
        assertTrue(health.available("a", t));
        assertEquals(1, health.status("a", t).failStreak);
        health.failure("a", t);
        assertFalse(health.available("a", t));
        SourceHealth.Status first = health.status("a", t);
        assertEquals(1, first.disableCount);
        assertEquals(t + SourceHealth.FIRST_PAUSE_MS, first.disabledUntil);
        assertTrue(health.available("a", t + SourceHealth.FIRST_PAUSE_MS));
        health.failure("a", t + 1);
        health.failure("a", t + 2);
        SourceHealth.Status second = health.status("a", t + 2);
        assertEquals(2, second.disableCount);
        assertEquals(t + 2 + SourceHealth.SECOND_PAUSE_MS, second.disabledUntil);
        assertTrue(health.available("a", t + 2 + SourceHealth.SECOND_PAUSE_MS));
        health.failure("a", t + 3);
        health.failure("a", t + 4);
        SourceHealth.Status third = health.status("a", t + 4);
        assertTrue(third.permanent);
        assertFalse(health.available("a", t + 4));
        assertFalse(health.available("a", t + 4 + SourceHealth.STALE_MS - 1));
        assertTrue(health.available("a", t + 4 + SourceHealth.STALE_MS));
        assertEquals(0, health.status("a", t + 4 + SourceHealth.STALE_MS).disableCount);
    }

    @Test public void successLowersOneLevelAndStaleEntriesExpire() {
        SourceHealth health = new SourceHealth();
        long t = 1000;
        health.failure("a", t);
        health.failure("a", t);
        health.failure("a", t + 1);
        health.failure("a", t + 2);
        assertEquals(2, health.status("a", t + 2).disableCount);
        health.success("a", 120, t + 3);
        SourceHealth.Status after = health.status("a", t + 3);
        assertEquals(1, after.disableCount);
        assertEquals(0, after.failStreak);
        assertFalse(after.permanent);
        assertEquals(t + 3, after.lastSuccessMs);
        assertEquals(120, after.lastLatencyMs);
        health.success("a", 80, t + 4);
        assertEquals(0, health.status("a", t + 4).disableCount);
        assertTrue(health.available("a", t + SourceHealth.STALE_MS + 5));
        assertEquals(0, health.status("a", t + SourceHealth.STALE_MS + 5).failStreak);
        assertEquals(0, health.tracked());
    }
}
