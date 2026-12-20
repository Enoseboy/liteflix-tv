package app.liteflix.tv.data;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import app.liteflix.tv.PlaybackRoute;
import app.liteflix.tv.data.CatalogRepository.Site;
import app.liteflix.tv.data.CatalogRepository.Snapshot;
import app.liteflix.tv.data.CmsMatcher.Choice;
import app.liteflix.tv.data.CmsMatcher.Hit;
import app.liteflix.tv.data.CmsMatcher.Result;

/**
 * Native resolver for a catalog item/episode. It only searches sources already
 * approved in the pinned snapshot and returns opaque native route candidates.
 */
public final class PlaybackResolver implements AutoCloseable {
    public static final int MAX_ROUTES = 24;
    public static final int MAX_PLAN_EPISODES = 200;
    private static final Pattern PUNCTUATION = Pattern.compile("[\\p{P}\\p{S}]+");
    private static final Pattern LABEL_NUMBER = Pattern.compile("(?:第\\s*)?0*([0-9]{1,4})(?:\\s*[集话話]|\\b)|\\bEP?\\s*0*([0-9]{1,4})\\b");

    public interface AdapterFactory { CmsMatcher.Adapter create(Site site); }

    private final Snapshot snapshot;
    private final CmsMatcher matcher;
    private final Map<String, String> siteNames = new HashMap<>();
    private final SourceHealth health;
    private final SourceHealth.Clock clock;

    public PlaybackResolver(Snapshot snapshot) {
        this(snapshot, site -> new CmsHttpClient(site.origin), new SourceHealth(), () -> System.currentTimeMillis());
    }

    public PlaybackResolver(Snapshot snapshot, SourceHealth health) {
        this(snapshot, site -> new CmsHttpClient(site.origin), health, () -> System.currentTimeMillis());
    }

    PlaybackResolver(Snapshot snapshot, AdapterFactory factory) {
        this(snapshot, factory, new SourceHealth(), () -> System.currentTimeMillis());
    }

    PlaybackResolver(Snapshot snapshot, AdapterFactory factory, SourceHealth health, SourceHealth.Clock clock) {
        Wire.check(snapshot != null && factory != null && health != null && clock != null);
        this.snapshot = snapshot;
        this.health = health;
        this.clock = clock;
        List<CmsMatcher.Binding> bindings = new ArrayList<>();
        long now = clock.millis();
        for (Site site : snapshot.sites()) {
            if (!health.available(site.id, now)) continue;
            CmsMatcher.Adapter adapter = factory.create(site);
            if (adapter == null) continue;
            bindings.add(new CmsMatcher.Binding(site.id, site.origin, adapter));
            siteNames.put(site.id, site.name);
        }
        matcher = new CmsMatcher(bindings);
    }

    public List<PlaybackRoute> resolve(String itemId, String episodeId, int budgetMs)
            throws InterruptedException {
        if (itemId == null || episodeId == null || !validId(itemId) || !validEpisode(episodeId))
            return Collections.emptyList();
        CatalogData.Item item = snapshot.playbackItem(itemId);
        if (item == null || item.type.equals("live") || !item.hasEpisode(episodeId))
            return Collections.emptyList();
        return plan(itemId, episodeId, budgetMs).routes(episodeId);
    }

    /** One CMS search yields routes for the requested episode and its sibling catalog episodes. */
    public PlaybackPlan plan(String itemId, String episodeId, int budgetMs)
            throws InterruptedException {
        if (itemId == null || episodeId == null || !validId(itemId) || !validEpisode(episodeId))
            throw new IllegalArgumentException("Invalid playback request");
        CatalogData.Item item = snapshot.playbackItem(itemId);
        if (item == null || item.type.equals("live") || !item.hasEpisode(episodeId))
            throw new IllegalArgumentException("Unknown playback item");
        List<String> allEpisodes = new ArrayList<>(item.episodes());
        List<String> episodeIds = new ArrayList<>();
        for (int i = 0; i < allEpisodes.size() && episodeIds.size() < MAX_PLAN_EPISODES; i++)
            episodeIds.add(allEpisodes.get(i));
        if (!episodeIds.contains(episodeId)) episodeIds.add(episodeId);

        Map<String, List<PlaybackRoute>> byEpisode = new LinkedHashMap<>();
        for (String episode : episodeIds) byEpisode.put(episode, new ArrayList<>());
        Map<String, Set<String>> seenByEpisode = new HashMap<>();

        String query = item.title;
        if (query.codePointCount(0, query.length()) > 96)
            query = query.substring(0, query.offsetByCodePoints(0, 96));
        int budget = Math.max(100, Math.min(budgetMs, 12000));
        Result result = matcher.search(snapshot, query, budget);
        long finishedAt = clock.millis();
        for (CmsMatcher.SiteOutcome outcome : result.outcomes) {
            if ("completed".equals(outcome.state)) health.success(outcome.siteId, outcome.ms, finishedAt);
            else if ("failed".equals(outcome.state) || "timed_out".equals(outcome.state))
                health.failure(outcome.siteId, finishedAt);
        }
        String year = item.date != null && item.date.length() >= 4 ? item.date.substring(0, 4) : "";

        List<Hit> ordered = new ArrayList<>(result.hits);
        Collections.sort(ordered, (left, right) -> Integer.compare(
                relevance(item.title, right.title), relevance(item.title, left.title)));
        for (Hit hit : ordered) {
            if (relevance(item.title, hit.title) < 0) continue;
            if (!year.isEmpty() && !hit.year.isEmpty() && !year.equals(hit.year)) continue;
            Map<String, List<Choice>> byLine = new LinkedHashMap<>();
            for (Choice choice : hit.choices) {
                String key = choice.siteId + "\n" + choice.line;
                List<Choice> list = byLine.get(key);
                if (list == null) { list = new ArrayList<>(); byLine.put(key, list); }
                list.add(choice);
            }
            for (List<Choice> choices : byLine.values()) {
                for (int i = 0; i < episodeIds.size(); i++) {
                    String episode = episodeIds.get(i);
                    List<PlaybackRoute> routes = byEpisode.get(episode);
                    if (routes.size() >= MAX_ROUTES) continue;
                    Choice choice = choose(choices, i, episodeNumber(episode));
                    if (choice == null || choice.candidate == null) continue;
                    String url = choice.candidate.toASCIIString();
                    Set<String> seen = seenByEpisode.get(episode);
                    if (seen == null) { seen = new HashSet<>(); seenByEpisode.put(episode, seen); }
                    if (!seen.add(url)) continue;
                    try {
                        routes.add(new PlaybackRoute(itemId, episode, choice.siteId,
                                siteNames.containsKey(choice.siteId) ? siteNames.get(choice.siteId) : choice.siteId,
                                item.title, choice.line, choice.label, choice.format, url, 0));
                    } catch (IllegalArgumentException rejected) {
                        // Unsafe/invalid candidate URL stays out of the route list.
                    }
                }
            }
        }
        return new PlaybackPlan(itemId, episodeId, episodeIds, byEpisode);
    }

    private static boolean validId(String id) {
        try { return id.equals(Wire.id(id)); } catch (RuntimeException invalid) { return false; }
    }

    private static boolean validEpisode(String episode) {
        return episode != null && episode.matches("s[1-9][0-9]{0,3}:e[1-9][0-9]{0,4}");
    }

    private static String episodeNumber(String episode) {
        Matcher match = Pattern.compile("^s([1-9][0-9]*):e([1-9][0-9]*)$").matcher(episode);
        return match.matches() ? match.group(2) : "";
    }

    private static Choice choose(List<Choice> choices, int index, String episodeNumber) {
        if (choices.isEmpty()) return null;
        if (index >= 0 && index < choices.size()) return choices.get(index);
        for (Choice choice : choices) {
            String label = choice.label == null ? "" : choice.label;
            Matcher match = LABEL_NUMBER.matcher(label);
            while (match.find()) {
                String number = match.group(1) != null ? match.group(1) : match.group(2);
                if (number != null && number.equals(episodeNumber)) return choice;
            }
        }
        return null;
    }

    private static String normalize(String title) {
        String folded = Wire.normalize(title == null ? "" : title);
        return PUNCTUATION.matcher(folded).replaceAll("");
    }

    /** Exact match first, then prefix/suffix/contains; reject attached sequel digits. */
    private static int relevance(String target, String hit) {
        String wanted = normalize(target), candidate = normalize(hit);
        if (wanted.isEmpty() || candidate.isEmpty()) return -1;
        if (wanted.equals(candidate)) return 100;
        if (wanted.length() < 2) return -1;
        int at = candidate.indexOf(wanted);
        if (at < 0) return -1;
        int after = at + wanted.length();
        if (after < candidate.length() && Character.isDigit(candidate.charAt(after))
                && !Character.isDigit(wanted.charAt(wanted.length() - 1))) return -1;
        if (at == 0) return 80;
        if (after == candidate.length()) return 75;
        return 60;
    }

    @Override public void close() { matcher.close(); }
}
