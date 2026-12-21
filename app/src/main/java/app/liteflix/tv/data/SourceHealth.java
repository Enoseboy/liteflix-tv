package app.liteflix.tv.data;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * In-process source health with LibreTV-style stepped cooldown:
 * 2 consecutive failures pause a source for 30 minutes, then 24 hours,
 * then permanently until the process restarts; each success lowers one level.
 */
public final class SourceHealth {
    public interface Clock { long millis(); }
    public static final int FAIL_THRESHOLD = 2;
    public static final int PERMANENT_LEVEL = 3;
    public static final long FIRST_PAUSE_MS = 30L * 60 * 1000;
    public static final long SECOND_PAUSE_MS = 24L * 60 * 60 * 1000;
    public static final long STALE_MS = 7L * 24 * 60 * 60 * 1000;

    public static final class Status {
        public final String siteId;
        public final int failStreak, disableCount;
        public final boolean permanent;
        public final long disabledUntil, lastSeen, lastSuccessMs, lastLatencyMs;

        Status(String siteId, State s) {
            this.siteId = siteId;
            this.failStreak = s.failStreak;
            this.disableCount = s.disableCount;
            this.permanent = s.permanent;
            this.disabledUntil = s.disabledUntil;
            this.lastSeen = s.lastSeen;
            this.lastSuccessMs = s.lastSuccessMs;
            this.lastLatencyMs = s.lastLatencyMs;
        }
    }

    private static final class State {
        int failStreak, disableCount;
        boolean permanent;
        long disabledUntil, lastSeen, lastSuccessMs, lastLatencyMs;
        void reset() {
            failStreak = disableCount = 0;
            permanent = false;
            disabledUntil = lastSeen = lastSuccessMs = lastLatencyMs = 0;
        }
    }

    private final Map<String, State> states = new HashMap<>();

    private State current(String siteId, long now) {
        State s = states.get(siteId);
        if (s != null && (now < s.lastSeen || now - s.lastSeen >= STALE_MS)) {
            states.remove(siteId);
            s = null;
        }
        if (s == null) { s = new State(); states.put(siteId, s); }
        return s;
    }

    public synchronized boolean available(String siteId, long now) {
        if (siteId == null) return false;
        State s = states.get(siteId);
        if (s == null) return true;
        if (now < s.lastSeen || now - s.lastSeen >= STALE_MS) {
            states.remove(siteId);
            return true;
        }
        if (s.permanent) return false;
        return s.disabledUntil <= now;
    }

    public synchronized void success(String siteId, long latencyMs, long now) {
        if (siteId == null) return;
        State s = current(siteId, now);
        s.failStreak = 0;
        if (s.disableCount > 0) s.disableCount--;
        s.permanent = false;
        s.disabledUntil = 0;
        s.lastSeen = now;
        s.lastSuccessMs = now;
        s.lastLatencyMs = Math.max(0, latencyMs);
    }

    public synchronized void failure(String siteId, long now) {
        if (siteId == null) return;
        State s = current(siteId, now);
        s.lastSeen = now;
        s.failStreak++;
        if (s.failStreak < FAIL_THRESHOLD) return;
        s.failStreak = 0;
        s.disableCount++;
        if (s.disableCount >= PERMANENT_LEVEL) {
            s.permanent = true;
            s.disabledUntil = 0;
        } else {
            s.disabledUntil = now + (s.disableCount == 1 ? FIRST_PAUSE_MS : SECOND_PAUSE_MS);
        }
    }

    public synchronized Status status(String siteId, long now) {
        if (siteId == null) return null;
        State s = states.get(siteId);
        if (s != null && (now < s.lastSeen || now - s.lastSeen >= STALE_MS)) {
            states.remove(siteId);
            s = null;
        }
        return s == null ? new Status(siteId, new State()) : new Status(siteId, s);
    }

    public synchronized void clear() { states.clear(); }

    public synchronized List<Status> statuses(long now) {
        List<Status> result = new ArrayList<>();
        Iterator<Map.Entry<String, State>> it = states.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<String, State> entry = it.next();
            State s = entry.getValue();
            if (now < s.lastSeen || now - s.lastSeen >= STALE_MS) {
                it.remove();
                continue;
            }
            result.add(new Status(entry.getKey(), s));
        }
        return Collections.unmodifiableList(result);
    }

    public synchronized int tracked() {
        return states.size();
    }
}
