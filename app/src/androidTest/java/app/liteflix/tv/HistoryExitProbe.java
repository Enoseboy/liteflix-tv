package app.liteflix.tv;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.KeyEvent;
import java.util.concurrent.atomic.AtomicBoolean;
import org.json.JSONException;
import org.json.JSONObject;
import static app.liteflix.tv.SmokeRunner.key;
import static app.liteflix.tv.SmokeRunner.row;
import static app.liteflix.tv.SmokeRunner.visibleLabel;

/** Observe only in-process rows. A later, separate 'home' invocation must compare
 * these positions and revisions after process exit. No write, flush or fsync here. */
final class HistoryExitProbe {
    private final Instrumentation owner;
    private final Activity player;
    private final SharedPreferences db;
    private final String episode;
    private final Bundle result;

    HistoryExitProbe(Instrumentation owner,Activity player,SharedPreferences db,String episode,Bundle result){
        this.owner=owner;this.player=player;this.db=db;this.episode=episode;this.result=result;
    }

    private void checkpoint(String label) throws JSONException {
        JSONObject saved=row(db,episode);
        long pos=saved.optLong("positionMs",-1);
        if(pos<=0)throw new IllegalStateException("no-history-in-process");
        result.putString("exitPolicy",label);
        result.putLong("finalPositionMs",pos);
        result.putLong("finalRevisionMs",saved.optLong("updatedAtMs",-1));
        result.putBoolean("exitComplete",saved.optBoolean("completed"));
        result.putBoolean("diskReadBack",false);
    }

    void whileRunning() throws JSONException {
        // Same termination style as B08. This is not Back and not a manual force-stop.
        checkpoint("instrumentation-finish");
    }

    void pauseCheckpoint() throws JSONException {
        AtomicBoolean displayed=new AtomicBoolean();
        owner.runOnMainSync(()->{
            if(player.isFinishing()||!player.hasWindowFocus())return;
            key(player,KeyEvent.KEYCODE_MEDIA_PAUSE);
            displayed.set(!visibleLabel(player.getWindow().getDecorView(),"已暂停").isEmpty());
        });
        if(!displayed.get())throw new IllegalStateException("missing-pause-label");
        result.putBoolean("pausedAtExit",true);
        checkpoint("remote-pause-then-instrumentation-finish");
    }

    void remoteBack() throws InterruptedException,JSONException {
        AtomicBoolean accepted=new AtomicBoolean();
        owner.runOnMainSync(()->{
            if(player.isFinishing()||!player.hasWindowFocus())return;
            // testChangeLine may still have the top information overlay.
            key(player,KeyEvent.KEYCODE_BACK);
            if(!player.isFinishing())key(player,KeyEvent.KEYCODE_BACK);
            accepted.set(player.isFinishing());
        });
        if(!accepted.get())throw new IllegalStateException("back-did-not-close");
        long end=SystemClock.elapsedRealtime()+45_000;
        AtomicBoolean destroyed=new AtomicBoolean();
        while(SystemClock.elapsedRealtime()<end) {
            owner.runOnMainSync(()->destroyed.set(player.isDestroyed()));
            if(destroyed.get())break;
            Thread.sleep(200);
        }
        if(!destroyed.get())throw new IllegalStateException("activity-did-not-finish");
        result.putBoolean("activityDestroyed",true);
        checkpoint("remote-back-destroyed");
    }
}
