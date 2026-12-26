package app.liteflix.tv;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Locale;

/** Native, explicit-intent intro assistance. Never bound by a loose title match. */
final class IntroPrompt {
    static final long NONE=-1;
    static final class Cue {
        final String item,episode,site,line,urlSha,provenance;
        final long duration,start,end;
        Cue(JSONObject x) throws JSONException {
            item=x.getString("itemId");episode=x.getString("episodeId");site=x.getString("siteId");
            line=x.getString("line");urlSha=x.getString("urlSha256");provenance=x.getString("provenance");
            start=exact(x,"startMs");end=exact(x,"endMs");duration=exact(x,"durationMs");
            java.net.URI p;
            try{p=java.net.URI.create(provenance);}catch(IllegalArgumentException invalid){throw new JSONException("provenance");}
            if(!Policy.id(item)||item.startsWith("live:")||item.startsWith("qa:")||
                !Policy.episode(episode)||!Policy.id(site)||line.trim().isEmpty()||line.length()>96||
                !urlSha.matches("[0-9a-f]{64}")||!"https".equals(p.getScheme())||p.getHost()==null||
                p.getRawUserInfo()!=null||p.getRawQuery()!=null||p.getFragment()!=null||
                start<0||start>180000||end-start<1000||end>300000||duration<10000||duration>86400000||
                end>duration-1000||!"publisher-chapter".equals(x.getString("evidence"))||
                !Boolean.TRUE.equals(x.get("reviewed")))
                throw new JSONException("cue");
        }
        private static long exact(JSONObject x,String key) throws JSONException {
            Object value=x.get(key);
            if(!(value instanceof Number))throw new JSONException("number");
            try{return new java.math.BigDecimal(value.toString()).longValueExact();}
            catch(ArithmeticException|NumberFormatException invalid){throw new JSONException("integer");}
        }
        boolean matches(PlaybackRoute r) {
            return r!=null&&item.equals(r.itemId)&&episode.equals(r.episodeId)&&site.equals(r.siteId)
                &&line.equals(r.line)&&urlSha.equals(hash(r.url))
                &&(r.durationMs==0||Math.abs(r.durationMs-duration)<=500);
        }
    }
    private Cue cue;
    private long epoch=-1,offeredAt=NONE;
    private boolean dismissed,visible;

    static Cue resolve(byte[] trusted,PlaybackRoute r) {
        if(trusted==null||trusted.length>128*1024||r==null)return null;
        try {
            JSONObject root=new JSONObject(new String(trusted,StandardCharsets.UTF_8));
            if(root.getInt("schema")!=1)return null;
            JSONArray rows=root.getJSONArray("cues");
            if(rows.length()>256)return null;
            Cue found=null;
            for(int i=0;i<rows.length();i++){
                Cue candidate=new Cue(rows.getJSONObject(i));
                if(candidate.matches(r)){
                    if(found!=null)return null; // ambiguous duplicate cue
                    found=candidate;
                }
            }
            return found;
        }catch(JSONException|IllegalArgumentException invalid){return null;}
    }
    static String hash(String s) {
        try {
            byte[] bytes=MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8));
            StringBuilder result=new StringBuilder(64);
            for(byte b:bytes)result.append(String.format(Locale.ROOT,"%02x",b&255));
            return result.toString();
        }catch(java.security.NoSuchAlgorithmException e){throw new AssertionError(e);}
    }
    void bind(long generation,Cue next) {
        epoch=generation;cue=next;offeredAt=NONE;dismissed=false;visible=false;
    }
    boolean update(long generation,long duration,long position,long now,boolean canPrompt) {
        visible=false;
        if(generation!=epoch||cue==null||dismissed||!canPrompt||
                duration<=0||Math.abs(duration-cue.duration)>500||position<cue.start||position>=cue.end)return false;
        if(offeredAt==NONE)offeredAt=now;
        if(now<offeredAt||now-offeredAt>=8000){dismissed=true;return false;}
        return visible=true;
    }
    // Consume only explicit, first keypress while the same generation is still in cue range.
    long select(long generation,long duration,long position,long now,boolean canPrompt,int repeats){
        if(repeats!=0||!visible||!update(generation,duration,position,now,canPrompt))return NONE;
        dismissed=true;visible=false;return cue.end;
    }
    boolean dismiss(int repeats) {
        if(repeats!=0||!visible)return false;
        dismissed=true;visible=false;return true;
    }
}
