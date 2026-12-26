package app.liteflix.tv.data;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Read-only evidence projection; intentionally cannot construct a PlaybackRoute. */
public final class EmbeddedEvidence {
    private EmbeddedEvidence() {}
    private static final class WebArt {
        static boolean valid(JSONObject x,String file) {
            boolean earth=file.equals("art/nasa-earth-concert.jpg");
            return x.optInt("width")== (earth?3840:1920) && x.optInt("height")== (earth?2160:1080)
                && (earth?"728ee33b52979ce53d5c4b7e4963158e2200b98b234bcbe85d5ffdbb4578fe27":
                    "03cfeadcc5270d44dd8a94a5c04f25b55c9e8125e5961de484519e81cc5ad8ee").equals(x.optString("sha256"));
        }
    }
    /** Explicit debug-only capability for three known silent NASA titles. No arbitrary request URL. */
    public static java.util.List<app.liteflix.tv.PlaybackRoute> debugRoutes(boolean debug,byte[] bytes,String id) throws JSONException {
        if (!debug || id==null || !(id.equals("nasa-svs-14319-concert")||id.equals("nasa-svs-4893-shadow")||id.equals("nasa-svs-14320-concert")))
            return java.util.Collections.emptyList();
        summaries(bytes);
        JSONArray entries=new JSONObject(new String(bytes,java.nio.charset.StandardCharsets.UTF_8)).getJSONArray("entries");
        for(int i=0;i<entries.length();i++){
            JSONObject e=entries.getJSONObject(i);
            if(!id.equals(e.getString("id")))continue;
            JSONArray routes=e.getJSONArray("routes");
            String[] allowed=id.equals("nasa-svs-14319-concert")?new String[]{
              "https://assets.science.nasa.gov/content/dam/science/cds/svs/a010000/a014300/a014319/Cosmic_Cycles-Earth_as_Art_Concert_1080.webm",
              "https://upload.wikimedia.org/wikipedia/commons/a/a7/Cosmic_Cycles_3-_Earth_as_Art_%28SVS14319_-_Cosmic_Cycles-Earth_as_Art_Concert_1080%29.webm"}:
              id.equals("nasa-svs-14320-concert")?new String[]{"https://assets.science.nasa.gov/content/dam/science/cds/svs/a010000/a014300/a014320/MoonCosmicCycles_NoAudioH264.webm"}:
              new String[]{"https://assets.science.nasa.gov/content/dam/science/cds/svs/a000000/a004800/a004893/moon_spzoom_1080p30.mp4"};
            java.util.List<app.liteflix.tv.PlaybackRoute> result=new java.util.ArrayList<>();
            for(String expected:allowed){
                for(int j=0;j<routes.length();j++){
                    JSONObject r=routes.getJSONObject(j);
                    if(!expected.equals(r.getString("url")))continue;
                    String service=r.getString("service");
                    result.add(new app.liteflix.tv.PlaybackRoute("qa:"+id,"s1:e1","qa:"+service,service,
                        e.getString("title"),service,"QA 无声 · 1080p",expected.endsWith(".webm")?"WEBM":"MP4",
                        expected,e.getInt("durationMs")));
                    break;
                }
            }
            if(result.size()!=allowed.length)return java.util.Collections.emptyList();
            return java.util.Collections.unmodifiableList(result);
        }
        return java.util.Collections.emptyList();
    }
    public static JSONArray summaries(byte[] bytes) throws JSONException {
        JSONObject root=Wire.object(bytes,128*1024);
        Wire.check(root.getInt("schema")==1 && root.getString("status").equals("qa_only"));
        JSONArray entries=root.getJSONArray("entries"), result=new JSONArray();
        Wire.check(entries.length()<=64);
        java.util.Set<String> ids=new java.util.HashSet<>();
        for(int i=0;i<entries.length();i++){
            JSONObject e=entries.getJSONObject(i);
            String id=Wire.text(e.get("id"),80,false);
            Wire.check(ids.add(id) && e.getString("status").equals("qa_only")
                && !e.getBoolean("deviceAccepted") && e.getBoolean("silent") && e.getBoolean("verifiedFullDecode"));
            String sha=e.getString("sha256");
            Wire.check(sha.matches("[a-f0-9]{64}"));
            Wire.check(Wire.https(e.getString("provenance"))!=null);
            JSONArray routes=e.getJSONArray("routes");
            java.util.Set<String> services=new java.util.HashSet<>();
            Wire.check(routes.length()>0 && routes.length()<=4);
            for(int j=0;j<routes.length();j++){
                JSONObject r=routes.getJSONObject(j);
                java.net.URI url=Wire.https(r.getString("url"));
                Wire.check(url!=null && url.getRawQuery()==null && services.add(Wire.text(r.get("service"),32,false)));
                Wire.check("assets.science.nasa.gov".equals(url.getHost())||"upload.wikimedia.org".equals(url.getHost()));
            }
            JSONObject summary=new JSONObject().put("id",id).put("title",Wire.text(e.get("title"),256,false))
                .put("width",Wire.integer(e.get("width"),1,7680)).put("height",Wire.integer(e.get("height"),1,4320))
                .put("durationMs",Wire.integer(e.get("durationMs"),1,86400000))
                 .put("services",services.size()).put("deviceAccepted",false).put("silent",true);
            JSONObject art=e.optJSONObject("artwork");
            if(art!=null) {
                String expected=id.equals("nasa-svs-14319-concert")?"art/nasa-earth-concert.jpg":
                    id.equals("nasa-svs-4893-shadow")?"art/nasa-south-pole.jpg":"";
                if(!expected.isEmpty()&&expected.equals(art.optString("file"))&&
                    "NASA-SVS-public-domain-unless-noted".equals(art.optString("permission"))&&
                    WebArt.valid(art,expected)){
                    summary.put("artwork",new JSONObject().put("file",expected)
                        .put("width",art.getInt("width")).put("height",art.getInt("height"))
                        .put("credit",Wire.text(art.get("credit"),256,false)));
                }
            }
            result.put(summary);
        }
        return result;
    }
}
