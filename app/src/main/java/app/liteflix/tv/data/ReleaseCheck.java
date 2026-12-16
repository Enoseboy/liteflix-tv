package app.liteflix.tv.data;

import org.json.JSONException;
import org.json.JSONObject;
import java.io.IOException;
import java.io.InputStream;
import java.net.SocketTimeoutException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.net.ssl.HttpsURLConnection;

/** Metadata only. No arbitrary URL, browser, APK download, permission prompt or installer. */
public final class ReleaseCheck {
    static final String ORIGIN="https://raw.githubusercontent.com/Enoseboy/liteflix-tv/main/";
    static final String MANIFEST=ORIGIN+"latest.json";
    private static final int LIMIT=32768;
    private static final Pattern SEMVER=Pattern.compile("(0|[1-9][0-9]{0,3})\\.(0|[1-9][0-9]?)\\.(0|[1-9][0-9]?)");
    private ReleaseCheck() {}
    public static String query(int installed) {
        try {
            return read((HttpsURLConnection)new URL(MANIFEST).openConnection(),installed).toString();
        } catch (SocketTimeoutException timeout) { return "{\"state\":\"timeout\"}"; }
        catch (IOException | SecurityException unavailable) { return "{\"state\":\"network\"}"; }
        catch (JSONException | IllegalArgumentException malformed) { return "{\"state\":\"invalid\"}"; }
    }
    static JSONObject read(HttpsURLConnection c,int installed) throws IOException,JSONException {
        try {
            if(!MANIFEST.equals(c.getURL().toExternalForm()))throw new IOException("origin");
            c.setUseCaches(false);
            c.setInstanceFollowRedirects(false);
            c.setConnectTimeout(5000);
            c.setReadTimeout(6000);
            c.setRequestProperty("Accept-Encoding","identity");
            c.setRequestProperty("Accept","application/json, text/plain");
            long start=System.nanoTime();
            int code=c.getResponseCode();
            if(code==404)return new JSONObject().put("state","absent");
            if(code!=200)throw new IOException("http");
            int n=c.getContentLength();
            String encoding=c.getContentEncoding();
            if(n==0 || n>LIMIT || (encoding!=null && !"identity".equalsIgnoreCase(encoding)))
                throw new IOException("unexpected response");
            try (InputStream stream=c.getInputStream()) {
                return parseBytes(CatalogStore.boundedRead(stream,n,LIMIT,start),installed);
            }
        } finally { c.disconnect(); }
    }
    static JSONObject parse(String text,int installed) throws JSONException {
        if(text==null || text.length()>LIMIT)throw new IllegalArgumentException("format");
        return parseBytes(text.getBytes(StandardCharsets.UTF_8),installed);
    }
    static JSONObject parseBytes(byte[] payload,int installed) throws JSONException {
        JSONObject json=Wire.object(payload,LIMIT);
        Object raw=json.opt("version"), code=json.opt("versionCode"), size=json.opt("size"), notes=json.opt("notes");
        if(!(raw instanceof String)||!(code instanceof Integer)||!(size instanceof Integer||size instanceof Long)
                ||!(notes instanceof String))throw new IllegalArgumentException("types");
        Matcher match=SEMVER.matcher((String)raw);
        if(!match.matches())throw new IllegalArgumentException("version");
        int expected=Integer.parseInt(match.group(1))*10000+Integer.parseInt(match.group(2))*100+
                Integer.parseInt(match.group(3));
        long bytes=((Number)size).longValue();
        String branch="v"+raw, link=ORIGIN+"apk/LiteFlix-TV-"+branch+".apk";
        if(expected<=0 || expected!=(Integer)code || bytes<=0 || bytes>512L*1024*1024 ||
                !branch.equals(json.opt("branch")) || !link.equals(json.opt("url")))
            throw new IllegalArgumentException("metadata");
        // UI displays text only. Suppress control / bidi formatting and any links in notes.
        String clean=((String)notes).replaceAll("[\\p{Cc}\\p{Cf}]"," ")
                .replaceAll("(?i)\\b[a-z][a-z0-9+.-]*://\\S+","[链接已省略]").trim();
        if(clean.codePointCount(0,clean.length())>800)clean=clean.substring(0,clean.offsetByCodePoints(0,799))+"…";
        return new JSONObject().put("state",expected>installed?"new":expected==installed?"same":"older")
                .put("version",raw).put("versionCode",expected).put("size",bytes).put("notes",clean)
                .put("url",link);
    }
}
