package app.liteflix.tv;

import android.app.Activity;
import android.app.Instrumentation;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import androidx.media3.common.C;
import androidx.media3.common.Player;
import androidx.media3.common.Tracks;
import androidx.media3.common.text.Cue;
import androidx.media3.ui.AspectRatioFrameLayout;
import androidx.media3.ui.PlayerView;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import static app.liteflix.tv.SmokeRunner.key;
import static app.liteflix.tv.SmokeRunner.visibleLabel;

/**
 * Companion only. Observe the public Media3 instance bound to the visible
 * PlayerView. All state changes are sent via Activity keys, never player
 * setters. No extension to the player's normal startup/motion deadline.
 */
final class PresentationProbe {
    private static final int PAUSE=KeyEvent.KEYCODE_MEDIA_PAUSE,PLAY=KeyEvent.KEYCODE_MEDIA_PLAY;
    private static final int DOWN=KeyEvent.KEYCODE_DPAD_DOWN,RIGHT=KeyEvent.KEYCODE_DPAD_RIGHT;
    private static final int OK=KeyEvent.KEYCODE_DPAD_CENTER;
    private final Instrumentation owner;
    private final Activity activity;
    private final Bundle result;
    private Player bound;
    private long frozen;

    PresentationProbe(Instrumentation owner,Activity activity,Bundle result) {
        this.owner=owner;
        this.activity=activity;
        this.result=result;
    }
    private interface Step { boolean inspect(View root,PlayerView surface,Player player); }
    private static void require(boolean ok,String reason) {
        if(!ok)throw new IllegalStateException(reason);
    }
    private static PlayerView find(View v) {
        if(!v.isShown())return null;
        if(v instanceof PlayerView)return (PlayerView)v;
        if(v instanceof ViewGroup) {
            ViewGroup group=(ViewGroup)v;
            for(int i=0;i<group.getChildCount();i++) {
                PlayerView found=find(group.getChildAt(i));
                if(found!=null)return found;
            }
        }
        return null;
    }
    private void observe(long ms,String why,Step step) throws InterruptedException {
        long end=SystemClock.elapsedRealtime()+ms;
        do {
            AtomicBoolean ready=new AtomicBoolean();
            AtomicReference<String> error=new AtomicReference<>();
            owner.runOnMainSync(()->{
                try {
                    require(!activity.isFinishing() && activity.hasWindowFocus(),"lost-presentation-focus");
                    View root=activity.getWindow().getDecorView();
                    PlayerView surface=find(root);
                    require(surface!=null && surface.getPlayer()!=null,"no-player-view");
                    Player player=surface.getPlayer();
                    if(bound==null)bound=player;
                    require(bound==player,"route-changed-during-presentation");
                    ready.set(step.inspect(root,surface,player));
                } catch (IllegalStateException e) {
                    String reason=e.getMessage();
                    error.set(reason!=null&&reason.matches("[a-z-]{1,56}")?reason:"player-not-ready");
                } catch (RuntimeException e) {
                    error.set("presentation-"+e.getClass().getSimpleName());
                }
            });
            if(error.get()!=null)throw new IllegalStateException(error.get());
            if(ready.get())return;
            Thread.sleep(175);
        } while(SystemClock.elapsedRealtime()<end);
        throw new IllegalStateException(why);
    }
    private static boolean zhSelected(Player p) {
        for(Tracks.Group group:p.getCurrentTracks().getGroups()) {
            if(group.getType()!=C.TRACK_TYPE_TEXT)continue;
            for(int i=0;i<group.length;i++) {
                if(group.isTrackSelected(i) && "zh".equals(group.getTrackFormat(i).language))return true;
            }
        }
        return false;
    }
    // The private local fixture has 12 cues (3.9 s each, 0.1 s gaps).
    // A non-empty title/OSD, a text track alone, or the wrong cue is not evidence.
    private static int visibleCueNumber(PlayerView view,Player p,long position) {
        if(position<0 || position>=48000 || position%4000>=3900 ||
                !zhSelected(p) || p.getTrackSelectionParameters().disabledTrackTypes.contains(C.TRACK_TYPE_TEXT) ||
                view.getSubtitleView()==null || !view.getSubtitleView().isShown() ||
                view.getSubtitleView().getWidth()<=0 || view.getSubtitleView().getHeight()<=0)return 0;
        int index=1+(int)(position/4000);
        String expected=String.format(Locale.US,"信号 %02d / LITEFLIX TV",index);
        for(Cue cue:p.getCurrentCues().cues) {
            if(cue.text!=null && expected.equals(cue.text.toString().trim().replaceAll("\\s+"," ")))return index;
        }
        return 0;
    }
    private void press(int code) { key(activity,code); }
    private static int rate(Player player) {
        return Math.round(player.getPlaybackParameters().speed*100);
    }
    private boolean initial(View root,PlayerView view,Player p) {
        if(!p.isPlaying())return false;
        long at=p.getCurrentPosition();
        int n=visibleCueNumber(view,p,at);
        if(n==0)return false;
        require(rate(p)==100 && view.getResizeMode()==AspectRatioFrameLayout.RESIZE_MODE_FIT,
                "non-default-presentation");
        result.putBoolean("selectedZh",true);
        result.putBoolean("subtitleViewLaidOut",true);
        result.putInt("cueBefore",n);
        result.putLong("cueBeforeMs",at);
        press(PAUSE);
        require(!p.getPlayWhenReady(),"pause-refused");
        frozen=p.getCurrentPosition();
        result.putLong("presentationPauseMs",frozen);
        press(DOWN);
        require(visibleLabel(root,"潮汐信号").contains("第 1 集"),"wrong-caption-episode");
        require(!visibleLabel(root,"字幕 开").isEmpty(),"not-default-caption-state");
        for(int i=0;i<4;i++)press(RIGHT);
        press(OK);
        require(!visibleLabel(root,"字幕 关").isEmpty(),"missing-off-state");
        press(DOWN);
        return true;
    }
    private boolean disabled(View root,PlayerView view,Player p) {
        require(!p.getPlayWhenReady() && !p.isPlaying(),"pause-lost");
        if(!p.getTrackSelectionParameters().disabledTrackTypes.contains(C.TRACK_TYPE_TEXT) ||
             p.getCurrentTracks().isTypeSelected(C.TRACK_TYPE_TEXT) || !p.getCurrentCues().cues.isEmpty())return false;
        result.putBoolean("trackUnselected",true);
        result.putBoolean("cuesCleared",true);
        // The bar may auto-hide, so reopen explicitly. Focus must stay on subtitles.
        press(DOWN);
        press(OK);
        require(!visibleLabel(root,"字幕 开").isEmpty(),"reselect-refused");
        press(RIGHT);
        for(int target:new int[]{AspectRatioFrameLayout.RESIZE_MODE_ZOOM,
                AspectRatioFrameLayout.RESIZE_MODE_FILL,AspectRatioFrameLayout.RESIZE_MODE_FIT}) {
            press(OK);
            require(view.getResizeMode()==target,"incorrect-resize-mode");
        }
        result.putString("resizeTrace","fit-zoom-fill-fit");
        press(RIGHT);
        press(OK);
        require(rate(p)==125,"rate-not-accepted");
        press(DOWN);
        press(PLAY);
        return true;
    }
    private boolean reselected(View root,PlayerView view,Player p) {
        if(!p.isPlaying())return false;
        long at=p.getCurrentPosition();
        if(at<frozen+300)return false;
        int n=visibleCueNumber(view,p,at);
        if(n==0)return false;
        require(rate(p)==125,"rate-not-retained");
        result.putInt("cueAfter",n);
        result.putLong("cueAfterMs",at);
        result.putBoolean("reselectedZh",true);
        result.putInt("playingRatePercent",rate(p));
        press(PAUSE);
        press(DOWN);
        for(int target:new int[]{150,200,75,100}) {
            press(OK);
            require(rate(p)==target,"speed-cycle-failed");
        }
        result.putString("rateTrace","100-125-150-200-75-100");
        require(view.getResizeMode()==AspectRatioFrameLayout.RESIZE_MODE_FIT &&
                rate(p)==100 && !p.getPlayWhenReady(),"defaults-not-restored");
        press(DOWN);
        result.putBoolean("samePresentationPlayer",true);
        result.putBoolean("presentationObserved",true);
        return true;
    }
    void exercise() throws InterruptedException {
        result.putBoolean("pixelsCompared",false);
        result.putBoolean("speedRatioTimed",false);
        observe(35_000,"missing-zh-cue",this::initial);
        observe(25_000,"captions-not-cleared",this::disabled);
        observe(35_000,"missing-resumed-cue",this::reselected);
    }
}
