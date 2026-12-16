package app.liteflix.tv.data;

import org.json.JSONException;
import org.json.JSONObject;
import org.json.JSONTokener;

import java.net.URI;
import java.net.URISyntaxException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.Locale;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Pattern;

/** Conservative, shared limits for untrusted input. Validation failures never echo payloads. */
final class Wire {
    private Wire() {}
    private static final Pattern BAD_TEXT = Pattern.compile(
            "(?i)(?:(?:https?|javascript|data|file|content|intent|rtsp|blob)\\s*:|//|[\\x00-\\x08\\x0b\\x0c\\x0e-\\x1f])");
    private static final Pattern ID = Pattern.compile("[A-Za-z0-9][-A-Za-z0-9._:]{0,95}");
    private static final Pattern VERSION = Pattern.compile("[0-9]{1,9}(?:[.-][0-9]{1,9}){0,7}");
    private static final Pattern DATE = Pattern.compile("[0-9]{4}-[0-9]{2}-[0-9]{2}");
    private static final Pattern SYNC = Pattern.compile("[0-9]{4}-[0-9]{2}-[0-9]{2} [0-2][0-9]:[0-5][0-9] UTC");
    private static final Pattern PICTURE = Pattern.compile("/[A-Za-z0-9_-]{1,120}\\.(?:jpg|jpeg|png|webp)");
    private static final Pattern HOST = Pattern.compile("(?i)(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\\.)+[a-z]{2,63}");
    private static final Pattern SPACES = Pattern.compile("[\\p{Z}\\s]+");

    static void check(boolean condition) {
        if (!condition) throw new IllegalArgumentException("invalid field");
    }

    static JSONObject object(byte[] bytes, int maxBytes) throws JSONException {
        check(bytes != null && bytes.length > 0 && bytes.length <= maxBytes);
        final String text;
        try {
            text = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
        } catch (CharacterCodingException e) {
            throw new JSONException("utf8");
        }
        new Shape(text).validate();
        JSONTokener tokens = new JSONTokener(text);
        Object value = tokens.nextValue();
        check(value instanceof JSONObject && tokens.nextClean() == 0);
        return (JSONObject) value;
    }

    /**
     * JSONTokener is deliberately permissive, and Android silently accepts duplicate
     * names. Guard its syntax, duplicate keys and recursion depth before allocating
     * the object tree. Never pass input text into an error or a bridge message.
     */
    private static final class Shape {
        private final String text;
        private int at, values;
        Shape(String text) { this.text = text; }
        void validate() throws JSONException {
            spaces();
            check(peek() == '{');
            value(0);
            spaces();
            check(at == text.length());
        }
        private char peek() { return at < text.length() ? text.charAt(at) : 0; }
        private boolean take(char c) {
            if (peek() != c) return false;
            ++at;
            return true;
        }
        private void spaces() {
            while (at < text.length() && " \n\r\t".indexOf(peek()) >= 0) ++at;
        }
        private void value(int depth) throws JSONException {
            check(depth <= 16 && ++values <= 170000);
            spaces();
            if (take('{')) {
                spaces();
                if (take('}')) return;
                Set<String> keys = new HashSet<>();
                do {
                    spaces();
                    int start = at;
                    string();
                    check(at-start <= 258);
                    String key = text.substring(start+1,at-1);
                    if (key.indexOf('\\') >= 0)
                        key = (String)new JSONTokener(text.substring(start,at)).nextValue();
                    check(keys.add(key));
                    spaces();
                    check(take(':'));
                    value(depth+1);
                    spaces();
                } while (take(','));
                check(take('}'));
            } else if (take('[')) {
                spaces();
                if (take(']')) return;
                do {
                    value(depth+1);
                    spaces();
                } while (take(','));
                check(take(']'));
            } else if (peek() == '"') string();
            else if (text.startsWith("true",at) || text.startsWith("null",at)) at += 4;
            else if (text.startsWith("false",at)) at += 5;
            else number();
        }
        private void string() {
            check(take('"'));
            while (!take('"')) {
                check(peek() >= 32);
                if (!take('\\')) { ++at; continue; }
                if (take('u')) {
                    for (int i=0; i<4; i++) {
                        check("0123456789abcdefABCDEF".indexOf(peek()) >= 0);
                        ++at;
                    }
                } else {
                    check("\"\\/bfnrt".indexOf(peek()) >= 0);
                    ++at;
                }
            }
        }
        private void digits() {
            int start = at;
            while (peek()>='0' && peek()<='9') ++at;
            check(start < at);
        }
        private void number() {
            int start = at;
            take('-');
            if (!take('0')) digits();
            if (take('.')) digits();
            if (take('e') || take('E')) {
                if (!take('-')) take('+');
                int exponent = at;
                digits();
                check(at-exponent <= 3);
            }
            check(at-start <= 48);
        }
    }

    static String text(Object value, int max, boolean optional) {
        check(value instanceof String);
        String s = ((String) value).trim();
        check(s.length() <= max && (optional || !s.isEmpty()) && !BAD_TEXT.matcher(s).find());
        return s;
    }

    static int integer(Object value, int low, int high) {
        check(value instanceof Number);
        Number n = (Number) value;
        int v = n.intValue();
        check(v == n.doubleValue() && v >= low && v <= high);
        return v;
    }

    static String version(Object value) {
        String v = text(value, 80, false);
        check(VERSION.matcher(v).matches());
        return v;
    }

    static int compareVersions(String left, String right) {
        String[] a = left.split("[.-]"), b = right.split("[.-]");
        for (int i=0; i<Math.max(a.length,b.length); i++) {
            int x = i < a.length ? Integer.parseInt(a[i]) : 0;
            int y = i < b.length ? Integer.parseInt(b[i]) : 0;
            if (x != y) return Integer.compare(x,y);
        }
        return 0;
    }

    static String date(Object value, boolean optional) {
        String v = text(value,10,optional);
        if (v.isEmpty()) return v;
        check(DATE.matcher(v).matches());
        int year = Integer.parseInt(v.substring(0,4)), month = Integer.parseInt(v.substring(5,7));
        int day = Integer.parseInt(v.substring(8));
        check(month > 0 && month <= 12 && year > 0 && day > 0);
        boolean leap = year%4 == 0 && (year%100 != 0 || year%400 == 0);
        int max = month == 2 ? (leap ? 29 : 28)
                : month == 4 || month == 6 || month == 9 || month == 11 ? 30 : 31;
        check(day <= max);
        return v;
    }

    static String checked(Object value) {
        String s = text(value, 20, false);
        check(SYNC.matcher(s).matches() && Integer.parseInt(s.substring(11,13)) <= 23);
        date(s.substring(0,10), false);
        return s;
    }

    static String picture(Object value) {
        check(value instanceof String);
        String p = (String) value;
        return PICTURE.matcher(p).matches() ? p : "";
    }

    static String id(Object value) {
        String s = text(value,96,false);
        check(ID.matcher(s).matches());
        return s;
    }

    static String normalize(String name) {
        return SPACES.matcher(Normalizer.normalize(name, Normalizer.Form.NFKC))
                .replaceAll("").toLowerCase(Locale.ROOT);
    }

    /** Syntax/shape only. In particular this must NOT be used as a network authorization test. */
    static URI https(String raw) {
        if (raw == null || raw.length() > 2048) return null;
        try {
            URI uri = new URI(raw);
            String host = uri.getHost();
            if (!"https".equals(uri.getScheme()) || host == null || !HOST.matcher(host).matches()
                    || host.length() > 253 || host.toLowerCase(Locale.ROOT).endsWith(".local")
                    || uri.getRawUserInfo() != null || uri.getFragment() != null
                    || uri.getPort() == 0 || uri.getPort() > 65535 || !uri.normalize().equals(uri))
                return null;
            return uri;
        } catch (URISyntaxException invalid) {
            return null;
        }
    }
}
