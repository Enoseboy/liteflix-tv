package app.liteflix.tv;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.SystemClock;
import android.util.Log;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Standalone androidTest APK. Never present in the TV application's APK. No system-wide shell
 * events, no URLs, no fake progress, no replacement player, no changes to Android settings.
 * The only write is normal player-earned progress for the selected synthetic debug episode.
 */
public final class SmokeRunner extends Instrumentation {
    private static final String SAMPLE="tv:lf-local-signal";
    private String mode;
    private final Bundle result = new Bundle();
    private long began;
    private Activity home,player;
    private final AtomicLong latestStamp = new AtomicLong();
    private final AtomicLong firstMs = new AtomicLong(-1);
    private final AtomicLong lastMs = new AtomicLong(-1);
    private final CountDownLatch moved = new CountDownLatch(1);
    private void note(String message) {
        Log.i("LiteFlixSmoke",mode+" +"+(SystemClock.elapsedRealtime()-began)+"ms "+message);
    }
    @Override public void onCreate(Bundle arguments) {
        super.onCreate(arguments);
        mode=arguments==null ? "" : arguments.getString("mode","");
        start();
    }
    private static JSONObject row(SharedPreferences prefs,String ep) throws JSONException {
        JSONArray list=new JSONArray(prefs.getString("history","[]"));
        for(int i=0;i<list.length();i++){
            JSONObject r=list.optJSONObject(i);
            if(r!=null && SAMPLE.equals(r.optString("itemId")) && ep.equals(r.optString("episodeId"))) return r;
        }
        return new JSONObject();
    }
    private void sample(SharedPreferences db,String ep) {
        try {
            JSONObject r=row(db,ep);
            long stamp=r.optLong("updatedAtMs"), pos=r.optLong("positionMs",-1);
            if(pos<=0 || stamp<=latestStamp.get() || !r.optString("cut").equals(
                    "s1:e1".equals(ep)?"signalA":"signalB")) return;
            latestStamp.set(stamp);
            if(firstMs.compareAndSet(-1,pos)) note("first-earned="+pos);
            if(lastMs.getAndSet(pos)!=pos && pos-firstMs.get()>=1500){ moved.countDown(); }
        } catch (JSONException malformed) { note("invalid-history"); }
    }
    private static boolean label(View view,String prefix) {
        if(view instanceof TextView && ((TextView)view).getText().toString().startsWith(prefix)) return true;
        if(view instanceof ViewGroup) {
            ViewGroup g=(ViewGroup)view;
            for(int n=0;n<g.getChildCount();n++) if(label(g.getChildAt(n),prefix)) return true;
        }
        return false;
    }
    private void activateNative() throws InterruptedException {
        long until=SystemClock.elapsedRealtime()+165000;
        AtomicBoolean activated=new AtomicBoolean(false);
        do {
            runOnMainSync(() -> {
                if(!home.isFinishing() && home.hasWindowFocus()
                        && label(home.getWindow().getDecorView(),"本地样片 02")) {
                    home.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_CENTER));
                    home.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP,KeyEvent.KEYCODE_DPAD_CENTER));
                    activated.set(true);
                }
            });
            if(activated.get()){ note("native-recovery-activated"); return; }
            Thread.sleep(600);
        } while(SystemClock.elapsedRealtime()<until);
        throw new IllegalStateException("native-recovery-not-shown");
    }
    /** Also exercise the actual retry prompt, without counting a retry as first-pass success.
     * Only this test's foreground activity receives the event; never send global input.
     */
    private int awaitMotion() throws InterruptedException {
        long end=SystemClock.elapsedRealtime()+200000L;
        int retries=0;
        while(SystemClock.elapsedRealtime()<end) {
            if(moved.await(1100,TimeUnit.MILLISECONDS))return retries;
            AtomicBoolean tapped=new AtomicBoolean();
            runOnMainSync(() -> {
                if(player==null||player.isFinishing()||!player.hasWindowFocus())return;
                View decor=player.getWindow().getDecorView();
                if(!decor.isShown()||!label(decor,"播放失败  ·  确定重试"))return;
                // Retry only after both actual routes failed and the prompt is visible.
                if(!player.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_CENTER))) return;
                player.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP,KeyEvent.KEYCODE_DPAD_CENTER));
                tapped.set(true);
            });
            if(tapped.get()){
                result.putInt("manualRetries",++retries);
                note("dpad-retry="+retries);
                if(retries>=2)break;
            }
        }
        long left=end-SystemClock.elapsedRealtime();
        if(left<=0 || !moved.await(left,TimeUnit.MILLISECONDS))
            throw new IllegalStateException("no-earned-motion");
        return retries;
    }
    @Override public void onStart() {
        began=SystemClock.elapsedRealtime();
        int code=Activity.RESULT_CANCELED;
        Context target=getTargetContext();
        final String ep="player1".equals(mode)?"s1:e1":"s1:e2";
        SharedPreferences db=null;
        SharedPreferences.OnSharedPreferenceChangeListener observer=(prefs,key)-> {
            if("history".equals(key))sample(prefs,ep);
        };
        try {
            if(!"app.liteflix.tv.debug".equals(target.getPackageName()) ||
                    !(mode.equals("player1")||mode.equals("player2")||mode.equals("fallback")))
                throw new IllegalArgumentException("debug-fixtures-only");
            db=target.getSharedPreferences("tv_library",Context.MODE_PRIVATE);
            JSONObject before=row(db,ep);
            latestStamp.set(before.optLong("updatedAtMs"));
            result.putString("mode",mode);
            result.putLong("previousMs",before.optLong("positionMs",-1));
            db.registerOnSharedPreferenceChangeListener(observer);
            note("starting prior="+result.getLong("previousMs"));
            if(mode.equals("fallback")) {
                ActivityMonitor observe=addMonitor(PlayerActivity.class.getName(),null,false);
                home=startActivitySync(new Intent(target,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                activateNative();
                player=observe.waitForActivityWithTimeout(130000);
                removeMonitor(observe);
            } else {
                // Deliberately bypasses the home screen; this probe alone is not a D-pad flow.
                player=startActivitySync(new Intent(target,PlayerActivity.class)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtra("id",SAMPLE).putExtra("episode",ep));
            }
            if(!(player instanceof PlayerActivity)) throw new IllegalStateException("player-did-not-open");
            note("entered-player");
            int retries=awaitMotion();
            note("earned-motion="+firstMs.get()+"->"+lastMs.get());
            result.putBoolean("motionAfterRetry",retries>0);
            if(retries>0)result.putString("failure","initial-playback-failed");
            else code=Activity.RESULT_OK;
        } catch(Exception e) {
            note("failed "+e.getClass().getSimpleName());
            result.putString("failure",e instanceof IllegalStateException?e.getMessage():e.getClass().getSimpleName());
        } finally {
            if(db!=null)db.unregisterOnSharedPreferenceChangeListener(observer);
            result.putLong("firstMs",firstMs.get());
            result.putLong("laterMs",lastMs.get());
            result.putLong("wallMs",SystemClock.elapsedRealtime()-began);
            runOnMainSync(() -> {
                if(player!=null && !player.isFinishing())player.finish();
                if(home!=null && !home.isFinishing())home.finish();
            });
            finish(code,result);
        }
    }
}
