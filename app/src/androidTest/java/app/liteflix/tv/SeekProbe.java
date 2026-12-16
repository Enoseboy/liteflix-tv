package app.liteflix.tv;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.KeyEvent;
import android.view.View;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import org.json.JSONException;
import org.json.JSONObject;

import static app.liteflix.tv.SmokeRunner.key;
import static app.liteflix.tv.SmokeRunner.row;
import static app.liteflix.tv.SmokeRunner.visibleLabel;

/**
 * Only the second debug fixture is exercised. No private player fields, injected
 * timestamps or writes: collect the labels and native earned history as a viewer.
 */
final class SeekProbe {
    private static final String EPISODE="s1:e2";
    private final Instrumentation owner;
    private final Activity activity;
    private final Bundle result;
    private final SharedPreferences db;

    SeekProbe(Instrumentation owner,Activity activity,Bundle result,SharedPreferences db) {
        this.owner=owner;
        this.activity=activity;
        this.result=result;
        this.db=db;
    }

    private static void require(boolean check,String code) {
        if(!check)throw new IllegalStateException(code);
    }
    private static long seconds(String label) {
        // Both 24 s MP4 variants show a whole-second mm:ss in the D-pad hint.
        if(label.length()<5)return -1;
        String suffix=label.substring(label.length()-5);
        if(!suffix.matches("00:[0-2][0-9]"))return -1;
        long second=Long.parseLong(suffix.substring(3));
        return second<=23?second:-1;
    }
    private String line() {
        AtomicReference<String> read=new AtomicReference<>("");
        owner.runOnMainSync(()->{
            if(activity.isFinishing() || !activity.hasWindowFocus())return;
            key(activity,KeyEvent.KEYCODE_DPAD_UP);
            String label=visibleLabel(activity.getWindow().getDecorView(),"潮汐信号");
            if(label.contains("第 2 集")) {
                if(label.contains("720p MP4"))read.set("720p");
                else if(label.contains("360p MP4"))read.set("360p");
            }
            key(activity,KeyEvent.KEYCODE_BACK);
        });
        require(!read.get().isEmpty(),"seek-missing-route");
        return read.get();
    }
    private long step(boolean forward,long origin) throws JSONException,InterruptedException {
        AtomicLong displayed=new AtomicLong(-1);
        owner.runOnMainSync(()->{
            if(activity.isFinishing() || !activity.hasWindowFocus())return;
            View panel=activity.getWindow().getDecorView();
            key(activity,forward?KeyEvent.KEYCODE_DPAD_RIGHT:KeyEvent.KEYCODE_DPAD_LEFT);
            displayed.set(seconds(visibleLabel(panel,forward?"快进":"快退")));
        });
        require(displayed.get()>=0,"seek-time-not-shown");
        Thread.sleep(820);
        JSONObject saved=row(db,EPISODE);
        require(!saved.optBoolean("completed") && saved.optLong("positionMs",-1)==origin,
            "unplayed-target-in-history");
        return displayed.get();
    }

    void exercise() throws InterruptedException,JSONException {
        AtomicBoolean paused=new AtomicBoolean();
        owner.runOnMainSync(()->{
            if(activity.isFinishing() || !activity.hasWindowFocus())return;
            key(activity,KeyEvent.KEYCODE_MEDIA_PAUSE);
            paused.set(!visibleLabel(activity.getWindow().getDecorView(),"已暂停").isEmpty());
        });
        require(paused.get(),"seek-no-pause");
        String before=line();
        long origin=row(db,EPISODE).optLong("positionMs",-1);
        require(origin>0 && origin<23100,"seek-needs-active-sample");
        result.putLong("seekOriginMs",origin);
        result.putString("seekLine",before);
        boolean forward=origin<11000L;
        long away=step(forward,origin);
        long back=step(!forward,origin);
        long target=step(forward,origin);
        result.putLong("firstHintSec",away);
        result.putLong("returnHintSec",back);
        result.putLong("targetHintSec",target);
        require(away==target && away-back==(forward?10L:-10L)
            && Math.abs(back*1000-origin)<2000,"seek-distance-not-proved");
        result.putBoolean("pausedHistoryUnchanged",true);

        CountDownLatch moved=new CountDownLatch(1);
        AtomicLong first=new AtomicLong(-1),later=new AtomicLong(-1);
        AtomicBoolean invalid=new AtomicBoolean();
        SharedPreferences.OnSharedPreferenceChangeListener observer=(prefs,keyName)->{
            if(!"history".equals(keyName))return;
            try {
                JSONObject changed=row(prefs,EPISODE);
                long pos=changed.optLong("positionMs",-1);
                if(pos==origin)return;
                if(pos<=0 || changed.optBoolean("completed")
                        || !"signalB".equals(changed.optString("cut")))invalid.set(true);
                first.compareAndSet(-1,pos);
                later.set(pos);
                if(pos-first.get()>=1500L || invalid.get())moved.countDown();
            } catch(JSONException malformed){invalid.set(true);moved.countDown();}
        };
        db.registerOnSharedPreferenceChangeListener(observer);
        try {
            owner.runOnMainSync(()->key(activity,KeyEvent.KEYCODE_MEDIA_PLAY));
            require(moved.await(60,TimeUnit.SECONDS),"seek-no-recovered-motion");
        } finally {
            db.unregisterOnSharedPreferenceChangeListener(observer);
        }
        long from=first.get(),to=later.get();
        result.putLong("firstAfterSeekMs",from);
        result.putLong("laterAfterSeekMs",to);
        require(!invalid.get() && from>=target*1000-500 && from<=target*1000+3600
            && (forward?from>origin:from<origin) && to-from>=1500,"seek-jump-not-proved");
        require(before.equals(line()),"seek-line-changed");
        result.putBoolean("sameRoute",true);
        result.putBoolean("realMotionAfterSeek",true);
    }
}
