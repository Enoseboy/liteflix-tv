package app.liteflix.tv.data;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorCompletionService;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Pattern;

import app.liteflix.tv.data.CatalogRepository.Site;
import app.liteflix.tv.data.CatalogRepository.Snapshot;

/**
 * Aggregation core over explicitly approved site bindings. Production HTTP lives
 * in CmsHttpClient; resolved media URLs never cross the WebView bridge.
 */
public final class CmsMatcher implements AutoCloseable {
    private static final int PARALLEL = 4, MAX_RESPONSE = 1024 * 1024;
    private static final Pattern YEAR = Pattern.compile("[0-9]{4}");

    public interface Adapter {
        /** Obey the supplied timeout and cancellation; never derive an origin from the query. */
        byte[] search(String query, int timeoutMs) throws IOException, InterruptedException;
    }

    public static final class Binding {
        private final String siteId, origin;
        private final Adapter adapter;
        public Binding(String siteId, String approvedOrigin, Adapter adapter) {
            URI trusted = Wire.https(approvedOrigin);
            Wire.check(trusted != null && trusted.getRawQuery() == null &&
                    trusted.getRawPath().isEmpty() && adapter != null);
            this.siteId = Wire.id(siteId);
            this.origin = approvedOrigin;
            this.adapter = adapter;
        }
    }

    public static final class Choice {
        public final String id, siteId, label, line, format;
        // Candidate only. Selection, content rights, redirect policy and actual verification
        // belong to a later native resolver, not to discovery or a string suffix.
        final URI candidate;
        private Choice(String site, String line, String label, URI uri, String format) {
            this.siteId = site; this.line = line; this.label = label;
            this.format = format; this.candidate = uri;
            this.id = key("choice",site + "\n" + line + "\n" + label + "\n" + uri.toASCIIString());
        }
    }

    public static final class Hit {
        public final String id, title, year, category;
        public final List<Choice> choices;
        private Hit(String id, String title, String year, String category, List<Choice> choices) {
            this.id = id; this.title = title; this.year = year; this.category = category;
            this.choices = Collections.unmodifiableList(choices);
        }
    }

    public static final class Result {
        public final int skipped, failed, timedOut, completed;
        public final List<Hit> hits;
        public final List<SiteOutcome> outcomes;
        private Result(int skipped, int failed, int timedOut, int completed, List<Hit> hits,
                       List<SiteOutcome> outcomes) {
            this.skipped = skipped; this.failed = failed; this.timedOut = timedOut;
            this.completed = completed; this.hits = Collections.unmodifiableList(hits);
            this.outcomes = Collections.unmodifiableList(outcomes);
        }
    }

    public static final class SiteOutcome {
        public final String siteId, state;
        public final long ms;
        SiteOutcome(String siteId, String state, long ms) {
            this.siteId = siteId; this.state = state; this.ms = Math.max(0, ms);
        }
    }

    private final Map<String, Binding> grants = new LinkedHashMap<>();
    private final AtomicBoolean busy = new AtomicBoolean();
    private final ThreadPoolExecutor workers = new ThreadPoolExecutor(PARALLEL,PARALLEL,10,
            TimeUnit.SECONDS,new ArrayBlockingQueue<>(12),r -> {
                Thread t = new Thread(r,"TV-metadata-search");
                t.setDaemon(true);
                return t;
            });

    public CmsMatcher(List<Binding> approved) {
        Wire.check(approved != null && approved.size() <= 12);
        for (Binding binding : approved)
            Wire.check(binding != null && grants.put(binding.siteId,binding) == null);
        workers.allowCoreThreadTimeOut(true);
    }

    /** Worker-thread operation. Slow adapters cannot hold up returns beyond the shared budget. */
    public Result search(Snapshot snapshot, String rawQuery, int budgetMs) throws InterruptedException {
        String q = Wire.text(rawQuery,96,false);
        Wire.check(snapshot != null && budgetMs >= 50 && budgetMs <= 12000);
        if (workers.isShutdown() || !busy.compareAndSet(false,true)) throw new IllegalStateException("unavailable");
        List<Future<Batch>> running = new ArrayList<>();
        try {
            long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(budgetMs);
            ExecutorCompletionService<Batch> queue = new ExecutorCompletionService<>(workers);
            List<Site> sites = snapshot.sites();
            Batch[] ordered = new Batch[sites.size()];
            Map<Future<Batch>, String> owners = new LinkedHashMap<>();
            Map<String, SiteOutcome> outcomes = new LinkedHashMap<>();
            int skipped = 0, failed = 0, timedOut = 0, completed = 0;
            for (int i=0; i<sites.size(); ++i) {
                Site site = sites.get(i);
                Binding binding = grants.get(site.id);
                if (binding == null || !binding.origin.equals(site.origin)) {
                    ++skipped;
                    continue;
                }
                final int index = i;
                try {
                    Future<Batch> task = queue.submit(() -> {
                        long started = System.nanoTime();
                        long ms = TimeUnit.NANOSECONDS.toMillis(deadline - started);
                        if (ms <= 0) throw new SocketTimeoutException();
                        byte[] bytes = binding.adapter.search(q, (int)Math.min(ms,5000L));
                        return new Batch(index,site.id,parse(site.id,bytes),
                                TimeUnit.NANOSECONDS.toMillis(System.nanoTime()-started));
                    });
                    running.add(task);
                    owners.put(task, site.id);
                } catch (RejectedExecutionException saturated) {
                    ++failed;
                    outcomes.put(site.id, new SiteOutcome(site.id, "failed", 0));
                }
            }
            for (int pending = running.size(); pending > 0; --pending) {
                long remaining = deadline - System.nanoTime();
                Future<Batch> next = queue.poll(Math.max(remaining,0L), TimeUnit.NANOSECONDS);
                if (next == null) { timedOut += pending; break; }
                String siteId = owners.get(next);
                try {
                    Batch batch = next.get();
                    ordered[batch.index] = batch; ++completed;
                    outcomes.put(batch.siteId, new SiteOutcome(batch.siteId, "completed", batch.ms));
                } catch (ExecutionException ex) {
                    if (ex.getCause() instanceof SocketTimeoutException) {
                        ++timedOut;
                        outcomes.put(siteId, new SiteOutcome(siteId, "timed_out", 0));
                    } else {
                        ++failed; // Do not return transport exception text or signed addresses.
                        outcomes.put(siteId, new SiteOutcome(siteId, "failed", 0));
                    }
                }
            }
            for (Map.Entry<Future<Batch>, String> entry : owners.entrySet()) {
                if (!outcomes.containsKey(entry.getValue()))
                    outcomes.put(entry.getValue(), new SiteOutcome(entry.getValue(), "timed_out", 0));
            }
            return new Result(skipped,failed,timedOut,completed,merge(ordered),new ArrayList<>(outcomes.values()));
        } finally {
            for (Future<Batch> task : running) if (!task.isDone()) task.cancel(true);
            busy.set(false);
        }
    }

    @Override public void close() { workers.shutdownNow(); }

    private static final class Batch {
        final int index;
        final String siteId;
        final List<Hit> hits;
        final long ms;
        Batch(int index, String siteId, List<Hit> hits, long ms) {
            this.index = index; this.siteId = siteId; this.hits = hits; this.ms = ms;
        }
    }

    private static String key(String prefix, String value) {
        return prefix + ":" + CatalogStore.hash(value.getBytes(StandardCharsets.UTF_8)).substring(0,24);
    }

    private static List<Hit> parse(String site, byte[] bytes) throws JSONException, InterruptedException {
        JSONObject root = Wire.object(bytes,MAX_RESPONSE);
        JSONArray list = root.optJSONArray("list");
        if (list == null) {
            // Several real CMS sites return {code:1,list:null} when the query has no matches.
            if (root.has("list") && root.isNull("list")) return Collections.emptyList();
            throw new JSONException("list");
        }
        Wire.check(list.length() <= 128);
        List<Hit> results = new ArrayList<>();
        int choicesSoFar = 0;
        for (int i=0; i<list.length(); ++i) {
            if (Thread.interrupted()) throw new InterruptedException();
            JSONObject row = list.getJSONObject(i);
            String title = Wire.text(row.get("vod_name"),180,false);
            String year = row.optString("vod_year","");
            if (!YEAR.matcher(year).matches()) year = "";
            String type = Wire.text(row.optString("type_name",""),64,true);
            String local = Wire.id(row.optString("vod_id",Integer.toString(i)));
            // Coalesce likely display matches only. A shared title/year is NEVER proof
            // that the episodes/timelines match or that failover is safe.
            String display = Wire.normalize(title) + "\n" + year + "\n" + Wire.normalize(type);
            if (year.isEmpty() || type.isEmpty()) display += "\n" + site + "\n" + local;
            String source = row.optString("vod_play_from",""), raw = row.optString("vod_play_url","");
            Wire.check(source.length() <= 2048 && raw.length() <= 256*1024);
            String[] lines = raw.split("\\$\\$\\$",17);
            String[] names = source.split("\\$\\$\\$",17);
            Wire.check(lines.length <= 16 && names.length <= 16);
            List<Choice> choices = new ArrayList<>();
            for (int j=0; j<lines.length; j++) {
                String line = j < names.length ? Wire.text(names[j],96,true) : "";
                String[] entries = lines[j].split("#",513);
                Wire.check(entries.length <= 512);
                for (String entry : entries) {
                    if (Thread.interrupted()) throw new InterruptedException();
                    int sep = entry.indexOf('$');
                    String label = sep < 0 ? "" : Wire.text(entry.substring(0,sep),96,true);
                    URI uri = Wire.https(entry.substring(sep+1).trim());
                    if (uri == null) continue;
                    String path = uri.getRawPath().toLowerCase(Locale.ROOT);
                    String kind = path.endsWith(".m3u8") ? "HLS" : path.endsWith(".mp4") ? "MP4" : "";
                    if (kind.isEmpty()) continue;
                    Wire.check(++choicesSoFar <= 1024);
                    choices.add(new Choice(site,line,label,uri,kind));
                }
            }
            if (!choices.isEmpty()) results.add(new Hit(key("cms",display),title,year,type,choices));
        }
        return results;
    }

    private static List<Hit> merge(Batch[] ordered) {
        Map<String,Hit> first = new LinkedHashMap<>();
        Map<String,List<Choice>> choices = new LinkedHashMap<>();
        Set<String> seen = new HashSet<>();
        for (Batch batch : ordered) {
            if (batch == null) continue;
            for (Hit hit : batch.hits) {
                if (!first.containsKey(hit.id)) {
                    first.put(hit.id,hit);
                    choices.put(hit.id,new ArrayList<>());
                }
                for (Choice choice : hit.choices) {
                    if (seen.add(hit.id + "\n" + choice.candidate.toASCIIString()))
                        choices.get(hit.id).add(choice);
                }
            }
        }
        List<Hit> result = new ArrayList<>();
        for (Hit h : first.values()) result.add(new Hit(h.id,h.title,h.year,h.category,choices.get(h.id)));
        return result;
    }
}
