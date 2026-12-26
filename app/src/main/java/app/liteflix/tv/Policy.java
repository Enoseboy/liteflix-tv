package app.liteflix.tv;

import java.util.regex.Pattern;

/** No proxy, remote navigation, external frames, script inputs or filename fallback. */
final class Policy {
    static final String PREFIX = "https://appassets.androidplatform.net/assets/";
    static final String START = PREFIX + "index.html";
    private static final Pattern ID = Pattern.compile("[A-Za-z0-9][-A-Za-z0-9._:]{0,95}");
    private static final Pattern EPISODE = Pattern.compile("s[1-9][0-9]{0,3}:e[1-9][0-9]{0,4}");

    static boolean id(String s) { return s != null && s.length() <= 96 && ID.matcher(s).matches(); }
    static boolean episode(String s) { return s != null && s.length() <= 12 && EPISODE.matcher(s).matches(); }
    static String asset(String method, String url, boolean main) {
        if (!"GET".equals(method) || url == null || !url.startsWith(PREFIX)) return null;
        String leaf = url.substring(PREFIX.length());
        if (main) return "index.html".equals(leaf) ? leaf : null;
        switch (leaf) {
            case "tv-home.css":
            case "tv-home.js":
            case "tv-nav.js":
            case "tv-model.js":
            case "art/nasa-earth-concert.jpg":
            case "art/nasa-south-pole.jpg":
                return leaf;
            default: return null;
        }
    }
    private Policy() {}
}
