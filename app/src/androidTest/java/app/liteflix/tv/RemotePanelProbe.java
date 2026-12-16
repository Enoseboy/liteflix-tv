package app.liteflix.tv;

import android.app.Activity;
import android.app.Instrumentation;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import static app.liteflix.tv.SmokeRunner.key;
import static app.liteflix.tv.SmokeRunner.visibleLabel;

/** androidTest only. Run against real Activity controls on separate main-loop turns.
 * No player access, no synthetic playback timestamps, no system-wide key events. */
final class RemotePanelProbe {
    private final Instrumentation instrumentation;
    private final Activity player;
    private final Bundle result;
    private interface Step {void run(View content);}
    RemotePanelProbe(Instrumentation instrumentation, Activity player, Bundle result) {
        this.instrumentation=instrumentation;this.player=player;this.result=result;
    }
    private static final class PanelMismatch extends RuntimeException {
        PanelMismatch(String code){super(code);}
    }
    private static void checkUi(boolean condition,String label) {
        if(!condition)throw new PanelMismatch(label);
    }
    private static String badge(View v,String a,String b,String c) {
        for(String s:new String[]{a,b,c})if(!visibleLabel(v,s).isEmpty())return s;
        return "";
    }

    private void onPanel(Step step) {
        AtomicReference<String> failure=new AtomicReference<>();
        instrumentation.runOnMainSync(()->{
            try {
                checkUi(!player.isFinishing() && player.hasWindowFocus(),"lost-player-focus");
                step.run(player.getWindow().getDecorView());
            } catch(PanelMismatch e) {failure.set(e.getMessage());}
              catch(RuntimeException e) {failure.set("panel-"+e.getClass().getSimpleName());}
        });
        if(failure.get()!=null)throw new IllegalStateException(failure.get());
    }
    void run() throws InterruptedException {
        long end=SystemClock.elapsedRealtime()+125000L;
        AtomicBoolean ready=new AtomicBoolean();
        do {
            instrumentation.runOnMainSync(()->{
                if(player.isFinishing()||!player.hasWindowFocus())return;
                key(player,KeyEvent.KEYCODE_DPAD_UP);
                View v=player.getWindow().getDecorView();
                if(visibleLabel(v,"潮汐信号").contains("第 2 集")) {
                    key(player,KeyEvent.KEYCODE_MEDIA_PAUSE);
                    ready.set(true);
                }
            });
            if(ready.get())break;
            Thread.sleep(320L);
        } while(SystemClock.elapsedRealtime()<end);
        if(!ready.get())throw new IllegalStateException("panel-not-interactive");
        onPanel(this::previousWithRouteOpen);
        onPanel(this::checkFirstEpisode);
        onPanel(this::exerciseBadges);
        onPanel(this::nextWithRouteOpen);
        onPanel(this::checkSecondAndBack);
    }
    private void previousWithRouteOpen(View v) {
        checkUi(!visibleLabel(v,"已暂停").isEmpty(),"panel-pause-not-visible");
        key(player,KeyEvent.KEYCODE_DPAD_DOWN);
        for(int i=0;i<3;i++)key(player,KeyEvent.KEYCODE_DPAD_RIGHT);
        key(player,KeyEvent.KEYCODE_DPAD_CENTER);
        checkUi(visibleLabel(v,"切换线路").contains("▶   720p MP4"),"second-episode-route");
        key(player,KeyEvent.KEYCODE_DPAD_DOWN);
        checkUi(visibleLabel(v,"切换线路").contains("▶   360p MP4"),"pending-route-not-visible");
        // Leave the old route unconfirmed, then switch using a physical-style media button.
        key(player,KeyEvent.KEYCODE_MEDIA_PREVIOUS);
        key(player,KeyEvent.KEYCODE_MEDIA_PAUSE);
    }
    private void checkFirstEpisode(View v) {
        checkUi(visibleLabel(v,"切换线路").isEmpty(),"stale-second-episode-dialog");
        checkUi(visibleLabel(v,"潮汐信号").contains("第 1 集"),"previous-episode-missing");
        key(player,KeyEvent.KEYCODE_DPAD_CENTER);
        String first=visibleLabel(v,"切换线路");
        checkUi(first.contains("▶   1080p HLS")&&!first.contains("720p MP4"),"new-route-not-rebuilt");
        result.putBoolean("crossEpisodePrevious",true);
        key(player,KeyEvent.KEYCODE_BACK);
        checkUi(visibleLabel(v,"切换线路").isEmpty()&&!visibleLabel(v,"线路").isEmpty(),
            "route-parent-hidden");
        key(player,KeyEvent.KEYCODE_DPAD_CENTER);
        checkUi(visibleLabel(v,"切换线路").contains("▶   1080p HLS"),"lost-route-focus");
        key(player,KeyEvent.KEYCODE_BACK);
    }
    private void exerciseBadges(View v) {
        key(player,KeyEvent.KEYCODE_DPAD_RIGHT);
        String sub=badge(v,"字幕 开","字幕 关","无字幕");
        checkUi(sub.startsWith("字幕 "),"no-subtitle-toggle");
        key(player,KeyEvent.KEYCODE_DPAD_CENTER);
        checkUi(!visibleLabel(v,sub.endsWith("开")?"字幕 关":"字幕 开").isEmpty(),"subtitles-unchanged");
        key(player,KeyEvent.KEYCODE_DPAD_RIGHT);
        String aspect=badge(v,"原比例","裁边","拉伸");
        key(player,KeyEvent.KEYCODE_DPAD_CENTER);
        String secondAspect=badge(v,"原比例","裁边","拉伸");
        checkUi(!aspect.isEmpty()&&!secondAspect.isEmpty()&&!aspect.equals(secondAspect),"aspect-unchanged");
        key(player,KeyEvent.KEYCODE_DPAD_RIGHT);
        String speed=visibleSpeed(v);
        key(player,KeyEvent.KEYCODE_DPAD_CENTER);
        checkUi(!speed.isEmpty()&&!visibleSpeed(v).isEmpty()&&!speed.equals(visibleSpeed(v)),"speed-unchanged");
        result.putBoolean("settingsBadgesChanged",true);
    }
    private void nextWithRouteOpen(View v) {
        for(int i=0;i<3;i++)key(player,KeyEvent.KEYCODE_DPAD_LEFT);
        key(player,KeyEvent.KEYCODE_DPAD_CENTER);
        checkUi(visibleLabel(v,"切换线路").contains("▶   1080p HLS"),"first-episode-route");
        key(player,KeyEvent.KEYCODE_DPAD_DOWN);
        key(player,KeyEvent.KEYCODE_MEDIA_NEXT);
        key(player,KeyEvent.KEYCODE_MEDIA_PAUSE);
    }
    private void checkSecondAndBack(View v) {
        checkUi(visibleLabel(v,"切换线路").isEmpty(),"stale-first-episode-dialog");
        checkUi(visibleLabel(v,"潮汐信号").contains("第 2 集"),"next-episode-missing");
        key(player,KeyEvent.KEYCODE_DPAD_CENTER);
        checkUi(visibleLabel(v,"切换线路").contains("▶   720p MP4"),"lost-episode-two-line");
        result.putBoolean("crossEpisodeNext",true);
        key(player,KeyEvent.KEYCODE_BACK);
        key(player,KeyEvent.KEYCODE_DPAD_LEFT);
        key(player,KeyEvent.KEYCODE_DPAD_CENTER);
        checkUi(visibleLabel(v,"选择剧集").contains("▶   第 2 集"),"lost-episode-picker");
        key(player,KeyEvent.KEYCODE_DPAD_UP);
        key(player,KeyEvent.KEYCODE_BACK);
        key(player,KeyEvent.KEYCODE_DPAD_CENTER);
        checkUi(visibleLabel(v,"选择剧集").contains("▶   第 2 集"),"back-committed-choice");
        key(player,KeyEvent.KEYCODE_BACK);
        checkUi(!visibleLabel(v,"线路").isEmpty(),"dismissed-bar-too-soon");
        key(player,KeyEvent.KEYCODE_BACK);
        checkUi(!player.isFinishing() && visibleLabel(v,"线路").isEmpty(),"back-not-hidden");
        key(player,KeyEvent.KEYCODE_BACK);
        checkUi(player.isFinishing(),"back-not-exit");
        result.putBoolean("focusAndBack",true);
        result.putBoolean("playbackTested",false);
    }
    private static String visibleSpeed(View v) {
        if(!v.isShown())return "";
        if(v instanceof TextView){
            String s=((TextView)v).getText().toString();
            return s.endsWith(" ×")?s:"";
        }
        if(v instanceof ViewGroup) {
            ViewGroup g=(ViewGroup)v;
            for(int i=0;i<g.getChildCount();i++){
                String s=visibleSpeed(g.getChildAt(i));
                if(!s.isEmpty())return s;
            }
        }
        return "";
    }
}
