package app.liteflix.tv;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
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
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import androidx.media3.common.AudioAttributes;
import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.datasource.AssetDataSource;
import androidx.media3.datasource.DataSource;
import androidx.media3.exoplayer.DefaultLoadControl;
import androidx.media3.exoplayer.DefaultRenderersFactory;
import androidx.media3.exoplayer.analytics.AnalyticsListener;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.ui.AspectRatioFrameLayout;
import androidx.media3.ui.PlayerView;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

import static app.liteflix.tv.RemoteControls.Action;
import static app.liteflix.tv.RemoteControls.Layer;

@UnstableApi
public final class PlayerActivity extends Activity {
    private static final int[] MODES={AspectRatioFrameLayout.RESIZE_MODE_FIT,
            AspectRatioFrameLayout.RESIZE_MODE_ZOOM,AspectRatioFrameLayout.RESIZE_MODE_FILL};
    private static final String[] MODE_NAMES={"原比例","裁边","拉伸"};
    private PlaybackDefaults defaults;
    private LocalSignalSession local;
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final RemoteControls remote=new RemoteControls();
    private PlayerView surface;
    private TextView notice, info, clock, options;
    private ProgressBar progress;
    private LinearLayout bar;
    private final TextView[] controls=new TextView[8];
    private Library library;
    private ExoPlayer player;
    private PlaybackEvidence proof;
    private String id,requestedEpisode;
    private List<String> episodes;
    private int episodeIndex,routeIndex,mode,speed;
    private long generation,lastHintUntil,lastSeekAt;
    private HistoryWritePolicy historyWrites=new HistoryWritePolicy();
    private PlaybackWatch clockWatch;
    private final ResumeGate gate=new ResumeGate();
    private long lastObserved,playOrigin;
    private int debugSamples,debugSkipped,debugSkew;
    private long debugLastPts;
    private boolean stopped,started,paused,failed,completed,incompleteEnd,subtitles=true;
    private LocalRoute[] routes;
    private LocalRoute route;
    private int attempts;
    private float scale;
    private boolean pendingStart,foreground;
    private long timeoutMs;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        id=getIntent().getStringExtra("id");
        requestedEpisode=getIntent().getStringExtra("episode");
        if (!Policy.id(id)||!Policy.episode(requestedEpisode)) { finish(); return; }
        // Leave the previous window's focus event free to complete. Do not touch
        // preferences, build the Media3 UI or initialize codecs during onCreate.
        View stage=new View(this);
        stage.setBackgroundColor(0xff0d1119);
        stage.setContentDescription(getString(R.string.player_starting));
        setContentView(stage);
        timeoutMs=StartPolicy.timeoutMs(BuildConfig.DEBUG, BuildConfig.TV_SOFTWARE_DIAGNOSTICS,
                android.os.Build.DEVICE,android.os.Build.MODEL);
    }

    private boolean resolveOnce() {
        if (routes != null) return routes.length != 0;
        episodes=BundledSamples.episodes(id);
        episodeIndex=episodes.indexOf(requestedEpisode);
        routes=BundledSamples.resolve(id,requestedEpisode);
        if(episodeIndex<0 || routes.length==0) return false;
        library=new Library(this);
        defaults=PlaybackDefaults.read(this);
        mode=defaults.aspect;
        speed=defaults.speed;
        subtitles=defaults.subtitles();
        scale=getResources().getDisplayMetrics().widthPixels/1920f;
        return true;
    }

    private int px(int dp) { return Math.max(1,Math.round(dp*scale)); }
    private TextView label(int size) {
        TextView v=new TextView(this);
        v.setTextSize(TypedValue.COMPLEX_UNIT_PX,px(size));
        v.setTextColor(Color.WHITE);
        v.setGravity(Gravity.CENTER);
        v.setIncludeFontPadding(false);
        v.setPadding(px(14),px(12),px(14),px(12));
        return v;
    }
    private FrameLayout.LayoutParams edge(int gravity) {
        FrameLayout.LayoutParams p=new FrameLayout.LayoutParams(-2,-2,gravity);
        p.setMargins(px(78),px(53),px(78),px(53));
        return p;
    }
    private GradientDrawable rounded(int color,int radius) {
        GradientDrawable shape=new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(px(radius));
        return shape;
    }
    private void buildUi() {
        FrameLayout root=new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        surface=new PlayerView(this);
        surface.setUseController(false);
        surface.setResizeMode(MODES[mode]);
        surface.setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING);
        if(surface.getSubtitleView()!=null) {
            surface.getSubtitleView().setBottomPaddingFraction(.2f);
            surface.getSubtitleView().setFixedTextSize(TypedValue.COMPLEX_UNIT_PX,px(Math.round(1080*defaults.fontFraction())));
        }
        root.addView(surface,new FrameLayout.LayoutParams(-1,-1));
        info=label(32);
        info.setBackground(rounded(0xcc1c1c1e,18));
        root.addView(info,edge(Gravity.TOP|Gravity.START));
        notice=label(30);
        notice.setBackground(rounded(0xcc1c1c1e,18));
        root.addView(notice,edge(Gravity.CENTER));
        bar=new LinearLayout(this);
        bar.setOrientation(LinearLayout.VERTICAL);
        bar.setBackground(rounded(0xcc141416,22));
        bar.setPadding(px(28),px(16),px(28),px(24));
        clock=label(24);
        clock.setGravity(Gravity.START);
        bar.addView(clock);
        progress=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);
        progress.setMax(10000);
        bar.addView(progress,new LinearLayout.LayoutParams(-1,px(14)));
        LinearLayout row=new LinearLayout(this);
        row.setPadding(0,px(14),0,0);
        for(int i=0;i<controls.length;i++) {
            controls[i]=label(26);
            controls[i].setSingleLine(true);
            row.addView(controls[i],new LinearLayout.LayoutParams(0,px(72),1));
        }
        bar.addView(row);
        FrameLayout.LayoutParams bottom=edge(Gravity.BOTTOM);
        bottom.width=-1;
        root.addView(bar,bottom);
        options=label(30);
        options.setBackground(rounded(0xcc1c1c1e,22));
        options.setPadding(px(46),px(27),px(46),px(27));
        root.addView(options,edge(Gravity.CENTER));
        setContentView(root);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN|
                View.SYSTEM_UI_FLAG_HIDE_NAVIGATION|View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
    }
    @Override protected void onStart() {
        super.onStart();
        if (isFinishing()) return;
        stopped=false;
        if(started) paused=true;
        started=true;
        pendingStart=true;
    }
    @Override protected void onResume() {
        super.onResume();
        foreground=true;
        if(hasWindowFocus())scheduleStart();
    }
    @Override public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if(focused)scheduleStart();
    }
    private void scheduleStart(){
        if(!pendingStart || stopped || !foreground || isFinishing())return;
        ui.removeCallbacks(startAfterFocus);
        ui.post(startAfterFocus);
    }
    private final Runnable startAfterFocus=() -> {
        if(!pendingStart || stopped || !foreground || isFinishing() || !hasWindowFocus())return;
        pendingStart=false;
        debug("player-window-ready graceMs="+timeoutMs);
        if(BundledSamples.lab(id,requestedEpisode)){
            if(local==null)local=BundledSamples.openLab(this);
            local.start();
            return;
        }
        if(!resolveOnce()){finish();return;}
        if(surface==null)buildUi();
        gate.fresh();attempts=0;
        load(routeIndex,library.resume(routes[routeIndex]));
        ui.removeCallbacks(this.timer);
        ui.post(this.timer);
    };
    @Override protected void onPause() {
        foreground=false;
        if(local!=null)local.pause();
        if(gate.pending())paused=true;
        if (player!=null) {
            paused=true;
            clockWatch.pause(SystemClock.elapsedRealtime(),true);
            player.pause();
            save();
            screen(false);
        }
        super.onPause();
    }
    @Override protected void onStop() {
        stopped=true;
        pendingStart=false;
        ui.removeCallbacksAndMessages(null);
        if(local!=null)local.stop();
        dispose();
        super.onStop();
    }
    private void screen(boolean on) {
        if(on) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }
    private void debug(String message) { if(BuildConfig.DEBUG) Log.i("LiteFlixTV",message); }
    private void hint(String text,int ms) {
        notice.setText(text);
        lastHintUntil=SystemClock.elapsedRealtime()+ms;
        notice.setVisibility(View.VISIBLE);
    }
    private void save() { save(true); }
    private void save(boolean boundary) {
        if(proof==null)return;
        long ms=proof.checkpoint();
        boolean done=proof.complete();
        if(!historyWrites.due(ms,done,boundary))return;
        if(library.confirm(route,proof))historyWrites.staged(ms,done);
    }
    private void dispose() {
        gate.discard();
        ++generation;
        remote.sourceChanged(generation,SystemClock.elapsedRealtime());
        if (proof!=null) {
            save();
            proof.release();
            proof=null;
        }
        if(player!=null) {
            screen(false);
            surface.setPlayer(null);
            player.release();
            player=null;
        }
    }
    private void load(int line,long offset) { load(line,offset,false); }
    private void load(int line,long offset,boolean manualEndRetry) {
        if(stopped || line<0 || line>=routes.length) return;
        LocalRoute next=routes[line];
        long saved=offset>=0 && offset<next.durationMs ? offset:0;
        final PlaybackEvidence segment=manualEndRetry && incompleteEnd
                ? PlaybackEvidence.manualRetry(next,saved,proof) : new PlaybackEvidence(next,saved);
        dispose();
        final long token=generation;
        route=routes[line];
        routeIndex=line;
        attempts++;
        long resume=segment.startMs();
        if(BuildConfig.DEBUG) {
            debugSamples=debugSkipped=debugSkew=0;
            debugLastPts=-1;
            if(manualEndRetry)debug("tail-retry saved="+saved+" start="+resume+" line="+line);
        }
        historyWrites=new HistoryWritePolicy(); lastObserved=-1; playOrigin=resume; completed=false; failed=false; incompleteEnd=false;
        proof=segment;
        final PlaybackWatch attempt=new PlaybackWatch(timeoutMs);
        clockWatch=attempt;
        final long requested=SystemClock.elapsedRealtime();
        hint("正在准备  ·  "+route.label,1800);
        try {
            // Default is asset-only. The development build may substitute one exact publisher transport.
            DataSource.Factory source=() -> new AssetDataSource(getApplicationContext());
            if(BuildConfig.DEBUG)source=BundledSamples.guard(route,source);
            // The only progressive fixture is AVC MP4. Avoid constructing sniffers
            // for unrelated formats on low-power cold starts. HLS retains Media3's
            // normal playlist/segment extractors; the only data source is assets.
            DefaultMediaSourceFactory mediaSources=route.hls ? new DefaultMediaSourceFactory(source)
                    : new DefaultMediaSourceFactory(source, () -> new androidx.media3.extractor.Extractor[]{
                            new androidx.media3.extractor.mp4.Mp4Extractor()});
            // Do not trim network/stream buffers. Only these trusted local assets use the
            // smaller startup reservoir and bounded read-ahead on memory-constrained TVs.
            DefaultLoadControl localBuffer=new DefaultLoadControl.Builder()
                    .setBufferDurationsMsForLocalPlayback(1000,5500,350,700)
                    .build();
            DefaultRenderersFactory renderers=new DefaultRenderersFactory(this)
                    .setEnableDecoderFallback(true);
            player=new ExoPlayer.Builder(this,renderers).setMediaSourceFactory(mediaSources)
                    .setLoadControl(localBuffer).build();
            final ExoPlayer active=player;
            active.setAudioAttributes(AudioAttributes.DEFAULT,true);
            surface.setPlayer(active);
            if(BuildConfig.DEBUG)active.addAnalyticsListener(new AnalyticsListener(){
                @Override public void onVideoDecoderInitialized(AnalyticsListener.EventTime event,String name,
                                                                 long initializedMs,long tookMs){
                    if(stopped||generation!=token||player!=active)return;
                    debug("video-decoder-ready line="+line+" elapsedMs="+attempt.elapsed(SystemClock.elapsedRealtime())
                            +" initMs="+tookMs);
                }
            });
            active.addListener(new Player.Listener() {
                private boolean seenFirstFrame;
                private boolean current() { return !stopped && generation==token && player==active; }
                @Override public void onIsPlayingChanged(boolean playing) {
                    if (!current()) return;
                    proof.playing(playing);
                    if(!playing) save();
                    screen(playing);
                    trackPause(active,attempt);
                    paint();
                }
                @Override public void onPlaybackSuppressionReasonChanged(int reason) {
                    if(current())trackPause(active,attempt);
                }
                @Override public void onPlayWhenReadyChanged(boolean ready,int reason) {
                    if(current())trackPause(active,attempt);
                }
                @Override public void onRenderedFirstFrame() {
                    if (!current()) return;
                    proof.rendered();
                    lastHintUntil=0;
                    if(!seenFirstFrame) {
                        seenFirstFrame=true;
                        debug("first-frame line="+line+" episode="+(episodeIndex+1)+" start="+resume
                                +" elapsedMs="+attempt.elapsed(SystemClock.elapsedRealtime()));
                    }
                }
                @Override public void onPositionDiscontinuity(Player.PositionInfo oldPos, Player.PositionInfo newPos,int reason) {
                    if (current()) proof.seek(newPos.positionMs);
                }
                @Override public void onPlaybackStateChanged(int state) {
                    if(!current()) return;
                    if (state==Player.STATE_READY && !route.durationMatches(active.getDuration())) {
                        ui.post(() -> { if(current()) fail("时长不匹配",token); });
                    } else if(state==Player.STATE_ENDED) {
                        proof.endNormally();
                        completed=proof.complete();
                        screen(false);
                        save();
                        if(completed) hint("播放结束  ·  确定重播  /  返回详情",60000);
                        else {
                            // STATE_ENDED is not evidence that the last requested segment played.
                            // Keep the proven checkpoint and offer a viewer-controlled retry.
                            incompleteEnd=failed=true;
                        }
                        debug("ended confirmed="+completed+" last="+proof.earned());
                    }
                    paint();
                }
                @Override public void onPlayerError(PlaybackException e) {
                    if(!current()) return;
                    debug("player-error "+e.getErrorCodeName());
                    DeliveryLoss loss=DeliveryLoss.from(e);
                    ui.post(() -> {
                        if(!current())return;
                        if(loss!=null)holdForSignal(loss,token);
                        else fail("线路不可用",token);
                    });
                }
            });
            active.setVideoFrameMetadataListener((ptsUs,releaseNs,format,mediaFormat) -> {
                final long serial=segment.stamp();
                ui.post(() -> {
                    if(stopped || generation!=token || player!=active)return;
                    if(serial!=segment.stamp() || !active.isPlaying() || paused) {
                        if(BuildConfig.DEBUG)debugSkipped++;
                        return;
                    }
                    long now=SystemClock.elapsedRealtime();
                    if(attempt.due(now))return;
                    long clock=active.getCurrentPosition();
                    if(BuildConfig.DEBUG) {
                        debugSamples++;
                        debugLastPts=ptsUs/1000L;
                        if(Math.abs(debugLastPts-clock)>950L)debugSkew++;
                    }
                    segment.posted(serial,ptsUs,clock,active.getDuration());
                    long earned=proof.earned();
                    if(earned>=0 && earned!=lastObserved && attempt.accept(now)) {
                        gate.proved();
                        if(lastObserved<0) {
                            debug("motion-confirmed ms="+earned+" "+format.width+"x"+format.height+" elapsedMs="+attempt.elapsed(now));
                        }
                        lastObserved=earned;
                        save(false);
                    }
                });
            });
            MediaItem.Builder item=new MediaItem.Builder().setMediaId(route.identity())
                    .setUri(BundledSamples.mediaUri(route)).setMimeType(route.hls?MimeTypes.APPLICATION_M3U8:MimeTypes.VIDEO_MP4);
            if(route.captions!=null) {
                item.setSubtitleConfigurations(Collections.singletonList(
                        new MediaItem.SubtitleConfiguration.Builder(android.net.Uri.parse("asset:///"+route.captions))
                                .setMimeType(MimeTypes.TEXT_VTT).setLanguage("zh")
                                .setSelectionFlags(C.SELECTION_FLAG_DEFAULT).build()));
            }
            active.setMediaItem(item.build(),resume);
            active.setPlaybackSpeed(PlaybackDefaults.rate(speed));
            applySubtitles();
            active.setPlayWhenReady(!paused);
            long now=SystemClock.elapsedRealtime();
            // A route's deadline starts at prepare, not at Activity creation.
            attempt.begin(now,paused);
            active.prepare();
            remote.afterSetup(token,SystemClock.elapsedRealtime());
            trackPause(active,attempt);
            debug("prepared line="+line+" episode="+(episodeIndex+1)+" setupMs="+(now-requested));
        } catch (RuntimeException e) {
            debug("setup-failed "+e.getClass().getSimpleName());
            fail("播放器初始化失败",token);
        }
        paint();
    }
    private void trackPause(ExoPlayer active,PlaybackWatch watch) {
        watch.pause(SystemClock.elapsedRealtime(),paused || !active.getPlayWhenReady()
                || active.getPlaybackSuppressionReason()!=Player.PLAYBACK_SUPPRESSION_REASON_NONE);
    }
    private void holdForSignal(DeliveryLoss loss,long token) {
        if(stopped || token!=generation || failed || gate.pending())return;
        long earned=proof==null?-1:proof.transferMs();
        dispose();
        if(!gate.hold(generation,route,loss,earned,playOrigin)) {
            // Repeated interruption before confirmed progress: prompt for an
            // explicit retry, do not spin or change line on a connectivity event.
            failed=true;
            debug("source-retry-exhausted");
        } else {
            debug("source-wait line="+routeIndex+" from="+gate.offset(route));
        }
        paint();
    }
    private void fail(String reason,long token) {
        if(token!=generation||stopped||failed) return;
        if(attempts<routes.length) {
            int next=(routeIndex+1)%routes.length;
            debug("fallback cause="+reason+" from="+routeIndex+" to="+next);
            switchLine(next);
            hint(reason+"，已切至备用线路",2200);
        } else {
            dispose();
            failed=true;
            hint(reason+"  ·  确定重试  /  返回详情",60000);
            paint();
        }
    }
    private void switchLine(int target) {
        if(target<0 || target>=routes.length || route==null) return;
        long resume=gate.pending()?gate.offset(route):failed?library.resume(route):
                proof!=null ? proof.transferMs() : playOrigin;
        load(target,route.compatible(routes[target])?resume:0);
    }
    private void episode(int target) {
        if(target<0||target>=episodes.size()||target==episodeIndex) return;
        LocalRoute[] next=BundledSamples.resolve(id,episodes.get(target));
        if(next.length==0) {hint("该集尚未接入线路",1800);return;}
        episodeIndex=target; routes=next;
        gate.fresh();attempts=0;paused=false;
        load(0,library.resume(next[0]));
    }
    private void applySubtitles() {
        if(player==null) return;
        player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT,!subtitles).build());
    }
    private void seek(long delta) {
        if(player==null || failed || completed) return;
        long p=Math.max(0,Math.min(route.durationMs-900,player.getCurrentPosition()+delta));
        proof.userSeek(p);
        player.seekTo(p);
        clockWatch.seek(SystemClock.elapsedRealtime());
        hint((delta>0?"快进":"快退")+" 10 秒   "+time(p),1000);
        if(BuildConfig.DEBUG)debug("seek target="+p+" earned="+proof.earned()+" staged="+historyWrites.stagedMs());
    }
    private void toggle(boolean play) {
        if(gate.pending()) {paused=!play;return;}
        if(failed||completed) {
            if(!play) return;
            gate.fresh();attempts=0;paused=false;
            load(routeIndex,completed?0:library.resume(route),incompleteEnd);
            return;
        }
        if(player==null)return;
        paused=!play;
        if(play)player.play();
        else { player.pause(); save(); }
        trackPause(player,clockWatch);
        hint(play?"继续播放":"已暂停",1000);
        debug(play?"play":"pause");
        if(BuildConfig.DEBUG && !play && proof!=null) {
            debug("pause-sample clock="+player.getCurrentPosition()+" earned="+proof.earned()
                    +" staged="+historyWrites.stagedMs()+" pts="+debugLastPts
                    +" samples="+debugSamples+" skipped="+debugSkipped+" skew="+debugSkew);
        }
    }
    @Override public boolean dispatchKeyEvent(KeyEvent event) {
        if(local!=null && !stopped)return local.key(event)||super.dispatchKeyEvent(event);
        int key=event.getKeyCode();
        if(stopped||!RemoteControls.handles(key) ||
                (event.getAction()!=KeyEvent.ACTION_DOWN && event.getAction()!=KeyEvent.ACTION_UP)) return super.dispatchKeyEvent(event);
        if(event.getAction()!=KeyEvent.ACTION_DOWN) return true;
        if(pendingStart || routes==null || route==null || surface==null) {
            if(key==KeyEvent.KEYCODE_BACK || key==KeyEvent.KEYCODE_ESCAPE)finish();
            return true;
        }
        long now=SystemClock.elapsedRealtime();
        if((key==21||key==22||key==89||key==90)&&event.getRepeatCount()>0&&now-lastSeekAt<180) return true;
        lastSeekAt=now;
        remote.validate(generation,episodes.size(),routes.length,now);
        Action a=remote.input(key,event.getRepeatCount(),now);
        switch(a) {
            case PLAY: toggle(true); break;
            case PAUSE: toggle(false); break;
            case TOGGLE: toggle(gate.pending()?paused:paused||failed||completed||player==null||!player.getPlayWhenReady()); break;
            case REWIND: seek(-10000); break;
            case FORWARD: seek(10000); break;
            case PREVIOUS: episode(episodeIndex-1); break;
            case NEXT: episode(episodeIndex+1); break;
            case CHOOSE_EPISODE:
                if(episodes.size()==1)hint("当前只有一集",1800);
                else remote.choose(a,episodeIndex,episodes.size());
                break;
            case CHOOSE_ROUTE:
                if(routes.length==1)hint("当前线路："+route.label+" · 暂无备用",2000);
                else remote.choose(a,routeIndex,routes.length);
                break;
            case CONFIRM:
                RemoteControls.Selection selection=remote.take(generation,episodes.size(),routes.length);
                if(selection==null)break;
                if(selection.kind==Action.CHOOSE_EPISODE) episode(selection.index);
                else if(selection.index!=routeIndex) {
                    long saved=gate.pending()?gate.offset(routes[selection.index]):-1;
                    gate.fresh();attempts=0;
                    if(saved>=0)load(selection.index,saved);
                    else switchLine(selection.index);
                }
                break;
            case SUBTITLES:
                if(route.captions==null) hint("暂无字幕",1200);
                else {subtitles=!subtitles; applySubtitles();} break;
            case ASPECT:mode=(mode+1)%MODES.length;surface.setResizeMode(MODES[mode]);break;
            case SPEED: speed=PlaybackDefaults.nextSpeed(speed); if(player!=null)player.setPlaybackSpeed(PlaybackDefaults.rate(speed));break;
            case EXIT: finish();return true;
            default:break;
        }
        paint();
        return true;
    }
    private final Runnable timer=new Runnable() {
        @Override public void run() {
            if(stopped)return;
            long now=SystemClock.elapsedRealtime();
            remote.expire(now);
            if(gate.pending()) {
                long resume=gate.take(generation,route,now,foreground && hasWindowFocus() && !isFinishing(),paused);
                if(resume>=0) {
                    debug("source-retry line="+routeIndex+" from="+resume);
                    // Reconnect to this line. A readiness signal does not visit
                    // unrelated CDNs or consume the next automatic fallback.
                    attempts=Math.max(0,attempts-1);
                    load(routeIndex,resume);
                }
            } else if(player!=null&&!completed&&!failed) {
                trackPause(player,clockWatch);
                if(clockWatch.due(now)) {
                    debug("timeout phase="+(clockWatch.started()?"motion":"start")+" line="+routeIndex
                            +" elapsedMs="+clockWatch.elapsed(now));
                    fail("长时间没有画面",generation);
                }
            }
            paint();
            ui.postDelayed(this,350);
        }
    };
    private String time(long ms) { return String.format(Locale.US,"%02d:%02d",ms/60000,(ms/1000)%60); }
    private void paint() {
        if(stopped||route==null) return;
        long now=SystemClock.elapsedRealtime();
        remote.validate(generation,episodes.size(),routes.length,now);
        boolean panel=remote.layer==Layer.BAR, chooser=remote.layer==Layer.CHOOSER;
        boolean waiting=gate.pending();
        if(waiting)notice.setText(gate.connected()?(paused?"信号已恢复  ·  按播放继续":"信号已恢复  ·  准备重试"):
                paused?"读取中断  ·  已暂停":"读取中断  ·  正在等候信号");
        else if (incompleteEnd) notice.setText("未确认播完  ·  确定重试  /  返回详情");
        else if (failed) notice.setText("播放失败  ·  确定重试  /  返回详情");
        else if (completed) notice.setText("播放结束  ·  确定重播  /  返回详情");
        else if (paused && now>=lastHintUntil) notice.setText("已暂停");
        else if (!paused && now>=lastHintUntil && player!=null &&
                player.getPlaybackState()==Player.STATE_BUFFERING) notice.setText("正在缓冲");
        boolean buffering=player!=null&&player.getPlaybackState()==Player.STATE_BUFFERING;
        notice.setVisibility(!chooser&&(waiting||paused||failed||completed||buffering||now<lastHintUntil)?View.VISIBLE:View.GONE);
        info.setVisibility(remote.layer==Layer.INFO?View.VISIBLE:View.GONE);
        if(remote.layer==Layer.INFO) info.setText(getString(R.string.player_info,route.title,episodeIndex+1,route.label));
        bar.setVisibility(panel?View.VISIBLE:View.GONE);
        options.setVisibility(chooser?View.VISIBLE:View.GONE);
        if(chooser) {
            StringBuilder msg=new StringBuilder(remote.chooserKind==Action.CHOOSE_EPISODE?"选择剧集":"切换线路");
            int first=Math.max(0,Math.min(remote.choice-3,remote.count-7));
            for(int i=first; i<Math.min(remote.count,first+7);i++) {
                msg.append("\n\n").append(remote.choice==i?"▶   ":"     ");
                msg.append(remote.chooserKind==Action.CHOOSE_EPISODE?"第 "+(i+1)+" 集":routes[i].label);
            }
            options.setText(msg);
        }
        if(!panel)return;
        long pos=waiting?gate.offset(route):player==null?0:Math.max(0,player.getCurrentPosition());
        clock.setText(getString(R.string.player_clock,route.title,episodeIndex+1,time(pos),time(route.durationMs),route.label));
        progress.setProgress((int)Math.min(10000L,10000L*pos/route.durationMs));
        String[] labels={"退 10 秒",failed?"重试":completed?"重播":paused?"继续":"暂停","进 10 秒",
                episodes.size()==1?"单集":"选集",routes.length==1?"单线路":"线路",
                route.captions==null?"无字幕":subtitles?"字幕 开":"字幕 关",MODE_NAMES[mode],PlaybackDefaults.rate(speed)+" ×"};
        for(int i=0;i<controls.length;i++) {
            boolean selected=remote.focus==i;
            controls[i].setText(labels[i]);
            controls[i].setTextColor(selected?0xffffffff:0xfff5f5f7);
            controls[i].setBackground(rounded(selected?0xff0a84ff:0x00000000,12));
        }
    }
}
