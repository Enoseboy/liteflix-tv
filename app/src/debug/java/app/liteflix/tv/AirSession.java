package app.liteflix.tv;

import android.app.Activity;
import android.graphics.Color;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.TextView;
import androidx.media3.common.AudioAttributes;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.DefaultRenderersFactory;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.hls.HlsMediaSource;
import androidx.media3.ui.PlayerView;

/**
 * Debug-only native live laboratory. It is intentionally unrelated to live.json.
 * Neither a web URL nor an external intent selects a media source.
 */
@UnstableApi
final class AirSession implements LocalSignalSession {
    private static final String[] NAMES={"01   潮汐信号","02   海岛信号"};
    private final Activity owner;
    private final Handler main=new Handler(Looper.getMainLooper());
    private final AirRemote keys=new AirRemote();
    private PlayerView surface;
    private TextView status,drawer;
    private ExoPlayer player;
    private long generation;
    private AirProgress proof;
    private PlaybackWatch watch;
    private boolean shown,running,entered;
    private int size;
    AirSession(Activity a){owner=a;}
    private int px(int base){return Math.max(1,(int)(base*size/1920f));}
    private TextView badge(FrameLayout root,int gravity,int font){
        TextView v=new TextView(owner);
        v.setTextSize(TypedValue.COMPLEX_UNIT_PX,px(font));v.setTextColor(Color.WHITE);
        v.setBackgroundColor(0xee0a1823);v.setPadding(px(38),px(18),px(38),px(18));
        FrameLayout.LayoutParams p=new FrameLayout.LayoutParams(-2,-2,gravity);
        int gap=px(64);
        p.setMargins(gap,gap,gap,gap);
        root.addView(v,p);return v;
    }
    private void build(){
        size=owner.getResources().getDisplayMetrics().widthPixels;
        FrameLayout root=new FrameLayout(owner);
        root.setBackgroundColor(0xff09151b);
        surface=new PlayerView(owner);surface.setUseController(false);
        root.addView(surface,new FrameLayout.LayoutParams(-1,-1));
        status=badge(root,Gravity.BOTTOM|Gravity.START,29);
        drawer=badge(root,Gravity.CENTER_VERTICAL|Gravity.START,34);
        owner.setContentView(root);
        owner.getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN|
                View.SYSTEM_UI_FLAG_HIDE_NAVIGATION|View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
    }
    @Override public void start(){
        if(surface==null)build();
        running=true;
        if(entered)keys.paused=true;
        entered=true;
        if(!keys.paused)load();else paint();
    }
    @Override public void pause(){
        if(!keys.failed)keys.paused=true;
        if(player!=null)player.pause();
        screen(false);
        if(surface!=null)paint();
    }
    @Override public void stop(){
        running=false;
        dispose();
    }
    private void screen(boolean on) {
        if(on)owner.getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        else owner.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }
    private void dispose(){
        ++generation;
        shown=false;proof=null;
        main.removeCallbacksAndMessages(null);
        screen(false);
        if(player!=null) {
            ExoPlayer prior=player;
            player=null;
            surface.setPlayer(null);
            prior.release();
        }
    }
    private boolean current(long token){return running&&generation==token&&player!=null;}
    private void fail(long token){
        if(!running||token!=generation)return;
        dispose();keys.failed=true;keys.paused=false;
        paint();trace("unavailable");
    }
    private void trace(String event) {
        Log.i("LiteFlixTV","local-live channel="+(keys.channel+1)+" "+event);
    }
    private void load(){
        if(!running||surface==null)return;
        dispose();
        final long token=generation;
        final AirWindow stream=new AirWindow(keys.channel);
        final PlaybackWatch clock=new PlaybackWatch(18000L);
        watch=clock;
        proof=new AirProgress(clock);
        keys.failed=keys.paused=false;
        try{
            ExoPlayer active=new ExoPlayer.Builder(owner,new DefaultRenderersFactory(owner)
                .setEnableDecoderFallback(true)).build();
            player=active;
            surface.setPlayer(active);
            active.setAudioAttributes(AudioAttributes.DEFAULT,true);
            active.addListener(new Player.Listener(){
                @Override public void onRenderedFirstFrame() {
                    if(!current(token))return;
                    if(!shown)trace("first-frame ms="+clock.elapsed(SystemClock.elapsedRealtime()));
                    shown=true;
                }
                @Override public void onIsPlayingChanged(boolean playing) {
                    if(!current(token))return;
                    if(!playing)proof.interrupt();
                    screen(playing);paint();
                }
                @Override public void onPlayerError(PlaybackException e){
                    main.post(()->fail(token));
                }
                @Override public void onPlaybackStateChanged(int state){
                    if(!current(token))return;
                    if(state==Player.STATE_ENDED)main.post(()->fail(token));
                    paint();
                }
            });
            active.setVideoFrameMetadataListener((pts,release,format,mediaFormat)->main.post(()->{
                if(!current(token))return;
                long now=SystemClock.elapsedRealtime();
                boolean first=!clock.started(),before=proof.confirmed();
                AirProgress.Evidence evidence=proof.frame(now,pts,shown,!keys.paused && active.isPlaying(),
                    active.isCurrentMediaItemLive());
                if(first && clock.started())
                    trace("motion-confirmed ptsUs="+pts+" elapsedMs="+clock.elapsed(now));
                if(evidence==AirProgress.Evidence.CONFIRMED)
                    trace("verified-motion us="+proof.durationUs()+" elapsedMs="+clock.elapsed(now));
                if(before!=proof.confirmed())paint();
            }));
            MediaItem item=new MediaItem.Builder().setMediaId("local-air-"+keys.channel)
                .setUri(stream.manifest()).setMimeType(MimeTypes.APPLICATION_M3U8).build();
            // Explicit no-network factory for BOTH the sliding playlist and every fragment.
            active.setMediaSource(new HlsMediaSource.Factory(()->new AirSource(owner.getApplicationContext(),stream))
                .createMediaSource(item));
            active.setPlayWhenReady(true);
            clock.begin(SystemClock.elapsedRealtime(),false);
            active.prepare();trace("prepared");
            main.postDelayed(new Runnable(){
                @Override public void run(){
                    if(!current(token))return;
                    long now=SystemClock.elapsedRealtime();
                    clock.pause(now,keys.paused||!active.getPlayWhenReady()||
                            active.getPlaybackSuppressionReason()!=Player.PLAYBACK_SUPPRESSION_REASON_NONE);
                    if(clock.due(now)){fail(token);return;}
                    main.postDelayed(this,350);
                }
            },350);
            paint();
        } catch(RuntimeException e) {fail(token);}
    }
    private void paint(){
        if(status==null)return;
        String state=keys.failed?"未起播  ·  确定重试":keys.paused?"已暂停  ·  确定回到最新画面":
                player==null||watch==null||!watch.started()||proof==null||!proof.confirmed()?"等待有效画面":
                !player.isPlaying()?"缓冲中":"画面推进中";
        status.setText(owner.getString(R.string.air_local_status,NAMES[keys.channel],state));
        drawer.setVisibility(keys.menu?View.VISIBLE:View.GONE);
        if(keys.menu) {
            StringBuilder s=new StringBuilder("本地测试频道\n");
            for(int i=0;i<NAMES.length;i++)
                s.append("\n").append(keys.focus==i?"▶   ":"      ").append(NAMES[i])
                    .append(keys.channel==i?"   当前":"");
            drawer.setText(s.append("\n\n确定选择   ·   返回收起"));
        }
    }
    @Override public boolean key(KeyEvent e){
        if(!running || !AirRemote.handles(e.getKeyCode()))return false;
        if(e.getAction()!=KeyEvent.ACTION_DOWN)return e.getAction()==KeyEvent.ACTION_UP;
        switch(keys.input(e.getKeyCode(),e.getRepeatCount())){
            case EXIT:owner.finish();return true;
            case SELECT:case REFRESH:case RESUME:load();return true;
            case PAUSE:pause();return true;
            case OTHER:return false;
            default:paint();return true;
        }
    }
}
