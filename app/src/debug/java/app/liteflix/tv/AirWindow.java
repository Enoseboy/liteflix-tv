package app.liteflix.tv;

import java.nio.charset.StandardCharsets;

/**
 * Local TV developer experiment only. One monotonic clock, two disjoint sets
 * of six independently decodable 4 s TS segments. No HTTP source, key URI,
 * CMS item, production channel ID, wall-clock skew or progress storage.
 */
final class AirWindow {
    static final String LAB="tv:lf-broadcast-lab";
    static final int CHANNELS=2, WINDOW=5, PARTS=6, INTERVAL_MS=4000;
    private static final String PREFIX="asset:///airlab/";
    private final char code;

    AirWindow(int index) {
        if(index<0 || index>=CHANNELS)throw new IllegalArgumentException("channel");
        code=index==0?'a':'b';
    }
    String manifest(){return PREFIX+code+"-live.m3u8";}
    String part(int index){
        if(index<0 || index>=PARTS)throw new IllegalArgumentException("segment");
        return code+"0"+index+".ts";
    }
    boolean isPart(String value) {
        for(int i=0;i<PARTS;i++)if((PREFIX+part(i)).equals(value))return true;
        return false;
    }
    byte[] playlist(long uptimeMs) {
        if(uptimeMs<0)throw new IllegalArgumentException("elapsed");
        long first=uptimeMs/INTERVAL_MS;
        StringBuilder s=new StringBuilder("#EXTM3U\n#EXT-X-VERSION:6\n#EXT-X-INDEPENDENT-SEGMENTS\n")
            .append("#EXT-X-TARGETDURATION:4\n#EXT-X-MEDIA-SEQUENCE:").append(first)
            .append("\n#EXT-X-DISCONTINUITY-SEQUENCE:").append(first/PARTS).append('\n');
        for(int i=0;i<WINDOW;i++) {
            int n=(int)((first+i)%PARTS);
            if(i>0 && n==0)s.append("#EXT-X-DISCONTINUITY\n");
            s.append("#EXTINF:4.000000,\n").append(part(n)).append('\n');
        }
        return s.toString().getBytes(StandardCharsets.US_ASCII);
    }
}
