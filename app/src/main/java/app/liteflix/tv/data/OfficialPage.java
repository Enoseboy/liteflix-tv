package app.liteflix.tv.data;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/**
 * A channel web page, never a player URL. Empty by default: this allowlist is a fence,
 * not a source. The exact live.json page and channel name must also be in a pinned
 * validated snapshot. Missing entries, changing URLs and any credentials fail closed.
 */
public final class OfficialPage {
    private static final Map<String,String> PAGES=new HashMap<>();
    static {
        // Reviewed PAGE fields from the shared snapshot fbfc405. No direct feeds.
        PAGES.put("CCTV-1 综合","https://tv.cctv.com/live/cctv1/");
        PAGES.put("CCTV-2 财经","https://tv.cctv.com/live/cctv2/");
        PAGES.put("CCTV-3 综艺","https://tv.cctv.com/live/cctv3/");
        PAGES.put("CCTV-4 中文国际","https://tv.cctv.com/live/cctv4/");
        PAGES.put("CCTV-5 体育","https://tv.cctv.com/live/cctv5/");
        PAGES.put("CCTV-5+ 体育赛事","https://tv.cctv.com/live/cctv5plus/");
        PAGES.put("CCTV-6 电影","https://tv.cctv.com/live/cctv6/");
        PAGES.put("CCTV-13 新闻","https://tv.cctv.com/live/cctv13/");
        PAGES.put("湖南卫视","https://www.mgtv.com/live/");
        PAGES.put("浙江卫视","https://www.cztv.com/live");
        PAGES.put("江苏卫视","https://live.jstv.com/");
        PAGES.put("东方卫视","https://live.kankanews.com/");
        PAGES.put("深圳卫视","https://www.szmg.com.cn/");
        PAGES.put("凤凰中文","https://v.ifeng.com/live/");
        PAGES.put("凤凰资讯","https://v.ifeng.com/live/");
        PAGES.put("CGTN 官网","https://www.cgtn.com/live");
    }
    private final String address,host,title,id;

    private OfficialPage(CatalogData.Item item) {
        address=item.candidate;
        host=URI.create(address).getHost();
        title=item.title;
        id=item.id;
    }

    static OfficialPage resolve(CatalogData.Item item) {
        if(item==null || !"live".equals(item.type) || item.restricted || !"PAGE".equals(item.kind)
                || item.candidate==null || !item.candidate.equals(PAGES.get(item.title)))return null;
        String id="live:"+CatalogStore.hash(Wire.normalize(item.title).getBytes(StandardCharsets.UTF_8)).substring(0,24);
        return id.equals(item.id) ? new OfficialPage(item) : null;
    }

    public String channel() { return id; }
    public String label() { return title; }
    public String host() { return host; }
    public String address() { return address; }

    /** Exact GET of the approved document. No redirects, forms, arbitrary links or URL inputs. */
    public boolean acceptsDocument(String method,String url) {
        return "GET".equals(method) && address.equals(url);
    }

    /** Only passive, same-origin page assets. Not an HLS/MP4 loader or a CMS proxy. */
    public boolean acceptsResource(String method,String url) {
        if(!"GET".equals(method))return false;
        URI u=Wire.https(url);
        if(u==null || !host.equals(u.getRawAuthority()))return false;
        String path=u.getRawPath();
        if(path==null || !path.startsWith("/") || path.contains("//") || path.contains("%")
                || path.contains(";") || path.indexOf('\\')>=0)return false;
        String query=u.getRawQuery();
        if(query!=null && !query.matches("[A-Za-z0-9._-]{1,80}|(?:v|ver|version|t)=[A-Za-z0-9._-]{1,72}"))return false;
        return path.matches("(?i)/[a-z0-9_./-]+\\.(css|png|jpe?g|webp|gif|avif|ico|woff2?|ttf)");
    }
}
