package app.liteflix.tv.data;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Locale;

/** Pure URL policy shared by the Media3 HTTPS data source and unit tests. */
public final class MediaUrlPolicy {
    private MediaUrlPolicy() {}

    public static boolean allowed(String raw) {
        if (raw == null || raw.length() > 4096) return false;
        try {
            URI uri = new URI(raw);
            if (!"https".equalsIgnoreCase(uri.getScheme())) return false;
            String host = uri.getHost();
            if (host == null || uri.getRawUserInfo() != null) return false;
            String lower = host.toLowerCase(Locale.ROOT);
            if (lower.equals("localhost") || lower.endsWith(".local") || lower.equals("::1")
                    || lower.startsWith("[::1]") || lower.startsWith("127.") || lower.startsWith("10.")
                    || lower.startsWith("169.254.") || lower.startsWith("0.")
                    || lower.startsWith("192.168.") || isPrivate172(lower)) return false;
            return true;
        } catch (URISyntaxException invalid) {
            return false;
        }
    }

    private static boolean isPrivate172(String host) {
        if (!host.startsWith("172.")) return false;
        int first = host.indexOf('.', 4);
        if (first < 0) return false;
        try {
            int value = Integer.parseInt(host.substring(4, first));
            return value >= 16 && value <= 31;
        } catch (NumberFormatException ignored) {
            return false;
        }
    }
}
