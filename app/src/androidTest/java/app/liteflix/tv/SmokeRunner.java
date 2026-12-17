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
 * events, no caller-supplied URLs, no fake progress, no changes to Android settings.
 * Synthetic modes retain their original progress behavior; Sintel mode writes no history.
 */
@androidx.media3.common.util.UnstableApi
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
    static JSONObject row(SharedPreferences prefs,String ep) throws JSONException {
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
    static String visibleLabel(View view,String prefix) {
        if(!view.isShown())return "";
        if(view instanceof TextView) {
            String s=((TextView)view).getText().toString();
            if(s.startsWith(prefix))return s;
        }
        if(view instanceof ViewGroup) {
            ViewGroup g=(ViewGroup)view;
            for(int n=0;n<g.getChildCount();n++){
                String s=visibleLabel(g.getChildAt(n),prefix);
                if(!s.isEmpty())return s;
            }
        }
        return "";
    }
    /** Use only visible controls and normal history, never modify a route or a timestamp. */
    private void testChangeLine() throws InterruptedException {
        AtomicLong pausedAt=new AtomicLong(-1);
        AtomicBoolean targetBackup=new AtomicBoolean();
        runOnMainSync(()->{
            if(player==null || player.isFinishing() || !player.hasWindowFocus())return;
            View v=player.getWindow().getDecorView();
            key(player,KeyEvent.KEYCODE_MEDIA_PAUSE);
            if(visibleLabel(v,"已暂停").isEmpty())return;
            key(player,KeyEvent.KEYCODE_DPAD_DOWN);
            for(int i=0;i<3;i++)key(player,KeyEvent.KEYCODE_DPAD_RIGHT);
            key(player,KeyEvent.KEYCODE_DPAD_CENTER);
            String selected=visibleLabel(v,"切换线路");
            boolean fromPrimary=selected.contains("▶   720p MP4");
            if(!fromPrimary&&!selected.contains("▶   360p MP4"))return;
            targetBackup.set(fromPrimary);
            key(player,fromPrimary ? KeyEvent.KEYCODE_DPAD_DOWN : KeyEvent.KEYCODE_DPAD_UP);
            String next=visibleLabel(v,"切换线路");
            if(!next.contains(fromPrimary?"▶   360p MP4":"▶   720p MP4"))return;
            key(player,KeyEvent.KEYCODE_DPAD_CENTER);
            key(player,KeyEvent.KEYCODE_BACK);
            pausedAt.set(lastMs.get());
        });
        long origin=pausedAt.get();
        if(origin<0)throw new IllegalStateException("no-visible-line-choice");
        result.putLong("switchFromPositionMs",origin);
        if(origin<500||origin>=20000)throw new IllegalStateException("insufficient-remaining-duration");
        Thread.sleep(650);
        if(lastMs.get()!=origin)throw new IllegalStateException("progress-while-paused");
        runOnMainSync(()->key(player,KeyEvent.KEYCODE_MEDIA_PLAY));
        long until=SystemClock.elapsedRealtime()+55000;
        while(SystemClock.elapsedRealtime()<until && lastMs.get()==origin)Thread.sleep(200);
        long after=lastMs.get();
        result.putLong("switchFirstEarnedMs",after);
        if(after<=origin||after-origin>5200)throw new IllegalStateException("same-episode-seek-not-verified");
        AtomicBoolean reached=new AtomicBoolean();
        runOnMainSync(()->{
            if(player==null||player.isFinishing()||!player.hasWindowFocus())return;
            key(player,KeyEvent.KEYCODE_DPAD_UP);
            String s=visibleLabel(player.getWindow().getDecorView(),"潮汐信号");
            reached.set(s.contains("第 2 集")&&s.contains(targetBackup.get()?"360p MP4":"720p MP4"));
        });
        if(!reached.get())throw new IllegalStateException("target-line-not-visible");
        result.putBoolean("switchConfirmed",true);
        result.putBoolean("switchedToBackup",targetBackup.get());
        note("confirmed-target-line paused-at="+origin+" next-earned="+after);
    }
    private static boolean embedsWebView(View view) {
        if(view instanceof android.webkit.WebView)return true;
        if(view instanceof ViewGroup) {
            ViewGroup g=(ViewGroup)view;
            for(int i=0;i<g.getChildCount();i++)if(embedsWebView(g.getChildAt(i)))return true;
        }
        return false;
    }
    static void key(Activity target,int code) {
        target.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,code));
        target.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP,code));
    }
    /** Prove rejection from the actual unexported Activity without loading any website.
     * No valid tickets are issued here; this is not a positive page-render test.
     */
    private void rejectedPages(Context target) {
        SharedPreferences db=target.getSharedPreferences("tv_library",Context.MODE_PRIVATE);
        String history=db.getString("history","[]");
        for(int i=0;i<2;i++) {
            Intent page=new Intent(target,OfficialPageActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            if(i==1)page.putExtra("channel-ticket","no-such-active-ticket");
            home=startActivitySync(page);
            if(!(home instanceof OfficialPageActivity))throw new IllegalStateException("missing-native-page");
            AtomicBoolean blocked=new AtomicBoolean();
            runOnMainSync(()->{
                View v=home.getWindow().getDecorView();
                if(!label(v,"官网会话已结束")||embedsWebView(v))return;
                key(home,KeyEvent.KEYCODE_DPAD_CENTER);
                if(!label(v,"官网会话已结束")||embedsWebView(v))return;
                key(home,KeyEvent.KEYCODE_BACK);
                blocked.set(home.isFinishing());
            });
            if(!blocked.get())throw new IllegalStateException("invalid-ticket-not-rejected");
            waitForIdleSync();
            home=null;
            note("denied-page-attempt="+(i+1));
        }
        if(!history.equals(db.getString("history","[]")))throw new IllegalStateException("history-changed");
        result.putInt("rejectedTickets",2);
        result.putBoolean("noWebViewCreated",true);
        result.putBoolean("unchangedHistory",true);
    }
    private void remotePanel(Context target)throws InterruptedException {
        player=startActivitySync(new Intent(target,PlayerActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtra("id",SAMPLE).putExtra("episode","s1:e2"));
        new RemotePanelProbe(this,player,result).run();
    }
    // Observe only the lab's visible TV badges and the lack of VOD-history writes.
    private void requireAir(String channel,String state,long waitMs) throws InterruptedException {
        long end=SystemClock.elapsedRealtime()+waitMs;
        while(SystemClock.elapsedRealtime()<end) {
            AtomicBoolean resultOk=new AtomicBoolean();
            AtomicBoolean unavailable=new AtomicBoolean();
            runOnMainSync(()->{
                if(player==null || player.isFinishing() || !player.hasWindowFocus())return;
                View layout=player.getWindow().getDecorView();
                String message=visibleLabel(layout,"本地双台实验");
                if(!message.contains("非在线直播")||!message.contains(channel))return;
                if(message.contains("未起播"))unavailable.set(true);
                if(message.contains(state))resultOk.set(true);
            });
            if(unavailable.get())throw new IllegalStateException("local-live-no-motion");
            if(resultOk.get())return;
            Thread.sleep(350L);
        }
        throw new IllegalStateException("local-live-timeout");
    }
    private void localBroadcast(Context target)throws InterruptedException {
        SharedPreferences db=target.getSharedPreferences("tv_library",Context.MODE_PRIVATE);
        String history=db.getString("history","[]");
        player=startActivitySync(new Intent(target,PlayerActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtra("id","tv:lf-broadcast-lab")
                .putExtra("episode","s1:e1"));
        requireAir("01   潮汐信号","画面推进中",125000L);
        result.putBoolean("A",true);
        note("A advancing; down to B");
        runOnMainSync(()->key(player,KeyEvent.KEYCODE_DPAD_DOWN));
        requireAir("02   海岛信号","画面推进中",60000L);
        result.putBoolean("B",true);
        note("B advancing; pause and select A");
        runOnMainSync(()->key(player,KeyEvent.KEYCODE_MEDIA_PAUSE));
        requireAir("02   海岛信号","已暂停",7000L);
        runOnMainSync(()->{
            key(player,KeyEvent.KEYCODE_DPAD_LEFT);
            key(player,KeyEvent.KEYCODE_DPAD_UP);
            key(player,KeyEvent.KEYCODE_DPAD_CENTER);
        });
        requireAir("01   潮汐信号","画面推进中",60000L);
        result.putBoolean("returnA",true);
        AtomicBoolean back=new AtomicBoolean();
        runOnMainSync(()->{
            key(player,KeyEvent.KEYCODE_BACK);
            back.set(player.isFinishing());
        });
        if(!back.get())throw new IllegalStateException("local-live-back");
        waitForIdleSync();
        if(!history.equals(db.getString("history","[]")))throw new IllegalStateException("local-live-history");
        result.putBoolean("unchangedHistory",true);
        result.putBoolean("networkChannel",false);
        note("local A-B-A / no VOD history");
    }
    @Override public void onStart() {
        began=SystemClock.elapsedRealtime();
        int code=Activity.RESULT_CANCELED;
        Context target=getTargetContext();
        final String ep=("player1".equals(mode)||"presentation".equals(mode))?"s1:e1":"s1:e2";
        SharedPreferences db=null;
        ControlledAssetRead interrupted=null;
        SharedPreferences.OnSharedPreferenceChangeListener observer=(prefs,key)-> {
            if("history".equals(key))sample(prefs,ep);
        };
        try {
            if(!"app.liteflix.tv.debug".equals(target.getPackageName()))throw new IllegalArgumentException("wrong-target");
            if(mode.equals("home")){
                // Cold-process inspection of these two synthetic rows only. Do
                // not launch a screen, resolve an endpoint or edit preferences.
                SharedPreferences prior=target.getSharedPreferences("tv_library",Context.MODE_PRIVATE);
                result.putString("mode",mode);
                for(int i=1;i<=2;i++){
                    JSONObject saved=row(prior,"s1:e"+i);
                    if(saved.length()!=0&& !(i==1?"signalA":"signalB").equals(saved.optString("cut")))
                        throw new IllegalStateException("unexpected-cut");
                    result.putLong("episode"+i+"Ms",saved.optLong("positionMs",-1));
                    result.putBoolean("episode"+i+"Complete",saved.optBoolean("completed"));
                    result.putLong("episode"+i+"RevisionMs",saved.optLong("updatedAtMs",-1));
                }
                result.putBoolean("readOnly",true);
                code=Activity.RESULT_OK;
                return;
            }
            if(mode.equals("gestures")){
                result.putString("mode",mode);
                remotePanel(target);
                code=Activity.RESULT_OK;
                return;
            }
            if(mode.equals("live")){
                result.putString("mode",mode);
                localBroadcast(target);
                code=Activity.RESULT_OK;
                return;
            }
            if(mode.equals("sintel-menu")){
                result.putString("mode",mode);
                home=startActivitySync(new Intent(Intent.ACTION_MAIN)
                        .addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER)
                        .setClass(target,TvQaLauncherActivity.class)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                ActivityMonitor observation=addMonitor(SintelDiagnosticActivity.class.getName(),null,false);
                try {
                    waitForIdleSync();
                    runOnMainSync(() -> key(home,KeyEvent.KEYCODE_DPAD_CENTER));
                    player=observation.waitForActivityWithTimeout(15000);
                    if(!(player instanceof SintelDiagnosticActivity)) {
                        throw new IllegalStateException("sintel-menu-not-entered");
                    }
                    waitForIdleSync();
                    runOnMainSync(() -> key(player,KeyEvent.KEYCODE_BACK));
                    waitForIdleSync();
                    AtomicBoolean returned=new AtomicBoolean();
                    runOnMainSync(() -> returned.set(label(home.getWindow().getDecorView(),
                            "B25 · Sintel · INCOMPLETE") && home.getCurrentFocus() instanceof android.widget.Button));
                    if(!returned.get())throw new IllegalStateException("sintel-menu-back-result");
                    result.putBoolean("menuReturn",true);
                    result.putBoolean("networkRequested",false);
                    code=Activity.RESULT_OK;
                    return;
                } finally {
                    removeMonitor(observation);
                }
            }
            if(mode.equals("sintel")){
                result.putString("mode",mode);
                player=startActivitySync(new Intent(target,SintelDiagnosticActivity.class)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                new SintelProbe(this,(SintelDiagnosticActivity)player,result).exercise();
                code=Activity.RESULT_OK;
                return;
            }
            if(mode.equals("pages")){
                result.putString("mode",mode);
                rejectedPages(target);
                code=Activity.RESULT_OK;
                return;
            }
            if(!(mode.equals("player1")||mode.equals("player2")||mode.equals("fallback")||mode.equals("recovery")||mode.equals("seek")||mode.equals("hold")||mode.equals("presentation")||mode.equals("switch")))
                throw new IllegalArgumentException("debug-fixtures-only");
            db=target.getSharedPreferences("tv_library",Context.MODE_PRIVATE);
            JSONObject before=row(db,ep);
            latestStamp.set(before.optLong("updatedAtMs"));
            result.putString("mode",mode);
            result.putLong("previousMs",before.optLong("positionMs",-1));
            db.registerOnSharedPreferenceChangeListener(observer);
            note("starting prior="+result.getLong("previousMs"));
            if(mode.equals("recovery"))interrupted=ControlledAssetRead.begin();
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
            if(interrupted!=null) {
                new InterruptionProbe(this,player,result,interrupted).exercise(db,before,
                    firstMs,lastMs,moved);
                new HistoryExitProbe(this,player,db,ep,result).pauseCheckpoint();
                code=Activity.RESULT_OK;
                return;
            }
            int retries=awaitMotion();
            note("earned-motion="+firstMs.get()+"->"+lastMs.get());
            result.putBoolean("motionAfterRetry",retries>0);
            if(retries>0)result.putString("failure","initial-playback-failed");
            // A late manual retry is still a failed first play. If motion was
            // actually earned, retain an independent checkpoint without converting
            // the canceled result into a successful run.
            {
                HistoryExitProbe checkpoint=new HistoryExitProbe(this,player,db,ep,result);
                if(mode.equals("switch")){
                    testChangeLine();
                    checkpoint.remoteBack();
                } else if(mode.equals("seek")){
                    new SeekProbe(this,player,result,db).exercise();
                    checkpoint.pauseCheckpoint();
                } else if(mode.equals("presentation")){
                    new PresentationProbe(this,player,result).exercise();
                    checkpoint.pauseCheckpoint();
                } else if(mode.equals("hold"))checkpoint.awaitExternalStop(firstMs.get(),lastMs.get());
                else if(mode.equals("player1"))checkpoint.pauseCheckpoint();
                else if(mode.equals("player2"))checkpoint.whileRunning();
                if(result.containsKey("exitPolicy"))result.putBoolean("rowObservedAfterRetry",retries>0);
                if(retries==0)code=Activity.RESULT_OK;
            }
        } catch(Exception e) {
            note("failed "+e.getClass().getSimpleName());
            result.putString("failure",e instanceof IllegalStateException?e.getMessage():e.getClass().getSimpleName());
        } finally {
            if(db!=null)db.unregisterOnSharedPreferenceChangeListener(observer);
            if(interrupted!=null)interrupted.close();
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
