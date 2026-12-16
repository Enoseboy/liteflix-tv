package app.liteflix.tv;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.View;
import androidx.media3.common.util.UnstableApi;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import org.json.JSONObject;
import static app.liteflix.tv.SmokeRunner.key;
import static app.liteflix.tv.SmokeRunner.visibleLabel;

/** Holds back the first asset read. Only rendered media can earn the pass. */
@UnstableApi
final class InterruptionProbe {
    private final Instrumentation owner;
    private final Activity player;
    private final Bundle result;
    private final ControlledAssetRead input;

    InterruptionProbe(Instrumentation owner,Activity player,Bundle result,ControlledAssetRead input){
        this.owner=owner;this.player=player;this.result=result;this.input=input;
    }

    private static void require(boolean ok,String error) {
        if(!ok)throw new IllegalStateException(error);
    }

    private void visible(String prefix) throws InterruptedException {
        long end=SystemClock.elapsedRealtime()+100_000;
        while(SystemClock.elapsedRealtime()<end) {
            AtomicReference<String> observation=new AtomicReference<>("");
            owner.runOnMainSync(()->{
                if(player.isFinishing()){observation.set("exited");return;}
                if(!player.hasWindowFocus())return;
                View v=player.getWindow().getDecorView();
                if(!visibleLabel(v,prefix).isEmpty())observation.set("seen");
                else if(!visibleLabel(v,"播放失败").isEmpty())observation.set("failed");
            });
            if(observation.get().equals("seen"))return;
            require(observation.get().isEmpty(),"interruption-"+observation.get());
            Thread.sleep(300);
        }
        throw new IllegalStateException("missing-interruption-prompt");
    }

    private void checkRoute() {
        AtomicBoolean same=new AtomicBoolean();
        owner.runOnMainSync(()->{
            if(player.isFinishing() || !player.hasWindowFocus())return;
            key(player,KeyEvent.KEYCODE_DPAD_UP);
            String s=visibleLabel(player.getWindow().getDecorView(),"潮汐信号");
            same.set(s.contains("第 2 集")&&s.contains("720p MP4"));
            key(player,KeyEvent.KEYCODE_BACK);
        });
        require(same.get(),"interruption-moved-line");
    }

    void exercise(SharedPreferences db,JSONObject prior,AtomicLong first,AtomicLong last,CountDownLatch moved)
            throws InterruptedException {
        result.putBoolean("simulatedTransport",true);
        result.putBoolean("networkChannel",false);
        String before=db.getString("history","[]");
        long start=prior.optBoolean("completed")?0:Math.max(0,prior.optLong("positionMs",0));
        result.putLong("checkpointMs",start);
        visible("读取中断");
        require(input.rejected()>0 && input.delivered()==0,"no-asset-io-rejection");
        result.putInt("deliveryLoss",input.rejected());
        result.putBoolean("waitObserved",true);
        checkRoute();
        owner.runOnMainSync(()->key(player,KeyEvent.KEYCODE_MEDIA_PAUSE));
        visible("读取中断  ·  已暂停");
        input.restore();
        visible("信号已恢复  ·  按播放继续");
        Thread.sleep(1600L);
        require(input.delivered()==0 && first.get()==-1 &&
            before.equals(db.getString("history","[]")),"unexpected-progress-while-held");
        result.putBoolean("restoredWhilePaused",true);
        result.putBoolean("noProgressWhileLost",true);
        owner.runOnMainSync(()->key(player,KeyEvent.KEYCODE_MEDIA_PLAY));
        require(moved.await(65,TimeUnit.SECONDS),"no-earned-recovery-motion");
        long from=first.get(),to=last.get();
        result.putInt("assetReads",input.delivered());
        result.putLong("recoveredPositionMs",from);
        require(input.delivered()>0 && from>=start && from-start<=4000 &&
                to-from>=1500,"recovered-time-not-proved");
        checkRoute();
        result.putBoolean("sameActivity",true);
        result.putBoolean("sameRoute",true);
        result.putBoolean("sourceResumed",true);
    }
}
