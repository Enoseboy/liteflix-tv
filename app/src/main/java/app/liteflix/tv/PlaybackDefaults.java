package app.liteflix.tv;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONException;
import org.json.JSONObject;

/** Only the TV's explicit, enumerated presentation preferences. No arbitrary key-value bridge. */
final class PlaybackDefaults {
    final int aspect,speed,caption,size;
    private static final float[] RATES={1f,1.25f,1.5f,2f,.75f};
    private static final float[] FONT={.0533f,.065f,.042f};

    PlaybackDefaults(int aspect,int speed,int caption,int size) {
        this.aspect=valid(aspect,3);
        this.speed=valid(speed,RATES.length);
        this.caption=valid(caption,2);
        this.size=valid(size,FONT.length);
    }
    private static int valid(int value,int count) { return value>=0&&value<count?value:0; }
    static float rate(int index){return RATES[valid(index,RATES.length)];}
    static int nextSpeed(int index){return (valid(index,RATES.length)+1)%RATES.length;}
    float fontFraction(){return FONT[size];}
    boolean subtitles(){return caption==0;}
    static SharedPreferences store(Context context) {
        return context.getApplicationContext().getSharedPreferences("tv_player_preferences",Context.MODE_PRIVATE);
    }
    static PlaybackDefaults read(Context context) {
        SharedPreferences db=store(context);
        try {
            return new PlaybackDefaults(db.getInt("aspect",0),db.getInt("speed",0),
                    db.getInt("caption",0),db.getInt("size",0));
        } catch (ClassCastException wrongType) { return new PlaybackDefaults(0,0,0,0); }
    }
    PlaybackDefaults changed(String name) {
        if(name==null)return null;
        switch(name) {
            case "speed":return new PlaybackDefaults(aspect,nextSpeed(speed),caption,size);
            case "aspect":return new PlaybackDefaults((aspect+1)%3,speed,caption,size);
            case "caption":return new PlaybackDefaults(aspect,speed,(caption+1)%2,size);
            case "size":return new PlaybackDefaults(aspect,speed,caption,(size+1)%FONT.length);
            default:return null;
        }
    }
    void write(Context context) {
        store(context).edit().putInt("aspect",aspect).putInt("speed",speed)
                .putInt("caption",caption).putInt("size",size).apply();
    }
    JSONObject json() throws JSONException {
        return new JSONObject().put("aspect",aspect).put("speed",speed).put("caption",caption).put("size",size);
    }
}
