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
import androidx.media3.common.Tracks;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.DefaultRenderersFactory;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.DefaultLoadControl;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.ui.AspectRatioFrameLayout;
import androidx.media3.ui.PlayerView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static app.liteflix.tv.RemoteControls.Action;
import static app.liteflix.tv.RemoteControls.Layer;

/** Native Media3 player for resolved VOD/live routes. The URL never crosses the WebView bridge. */
@UnstableApi
public final class NetworkPlayerActivity extends Activity {
    private static final int[] MODES = { AspectRatioFrameLayout.RESIZE_MODE_FIT,
            AspectRatioFrameLayout.RESIZE_MODE_ZOOM, AspectRatioFrameLayout.RESIZE_MODE_FILL };
    private static final String[] MODE_NAMES = { "原比例", "裁边", "拉伸" };

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final RemoteControls remote = new RemoteControls();
    private final IntroPrompt introPrompt=new IntroPrompt();
    private final TextView[] controls = new TextView[8];
    private PlaybackDefaults defaults;
    private Library library;
    private ExoPlayer player;
    private PlayerView surface;
    private TextView notice, info, clock, options, intro;
    private ProgressBar progress;
    private LinearLayout bar;
    private PlaybackEvidence proof;
    private PlaybackWatch watch;
    private HistoryWritePolicy historyWrites = new HistoryWritePolicy();
    private final VodRecovery recovery = new VodRecovery();
    private PlaybackRoute[] routes;
    private PlaybackRoute route;
    private PlaybackSessionStore.Session session;
    private PlaybackSessionStore.LiveSession liveSession;
    private List<String> episodeIds = Collections.emptyList();
    private Map<String, List<PlaybackRoute>> episodeRoutes = Collections.emptyMap();
    private int episodeIndex, routeIndex, mode, speed, attempts, liveFocus;
    private boolean live, liveMenu, hasTextTracks, stopped, started, paused, failed, completed, incompleteEnd, subtitles = true;
    private boolean pendingStart, foreground;
    private long generation, lastHintUntil, lastSeekAt, lastObserved, timeoutMs;
    private float scale;

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        String token = getIntent().getStringExtra("sessionToken");
        boolean requestedLive = getIntent().getBooleanExtra("live", false);
        int requestedIndex = getIntent().getIntExtra("routeIndex", 0);
        if (requestedLive) {
            liveSession = PlaybackSessionStore.SHARED.getLive(token);
            if (liveSession != null && !liveSession.channels.isEmpty()) {
                live = true;
                routes = liveSession.channels.toArray(new PlaybackRoute[0]);
                routeIndex = Math.max(0, Math.min(liveSession.selected, routes.length - 1));
                episodeIds = Collections.singletonList(routes[routeIndex].episodeId);
                episodeRoutes = Collections.singletonMap(episodeIds.get(0),
                        Collections.singletonList(routes[routeIndex]));
                episodeIndex = 0;
                liveFocus = routeIndex;
            }
        }
        if (routes == null) {
            session = PlaybackSessionStore.SHARED.get(token);
            if (session == null) { finish(); return; }
            live = requestedLive || session.itemId.startsWith("live:");
            routes = session.routes.toArray(new PlaybackRoute[0]);
            routeIndex = Math.max(0, Math.min(requestedIndex, routes.length - 1));
            episodeIds = session.episodeIds;
            Map<String, List<PlaybackRoute>> copy = new LinkedHashMap<>();
            for (String episode : episodeIds) copy.put(episode, session.routes(episode));
            episodeRoutes = Collections.unmodifiableMap(copy);
            episodeIndex = Math.max(0, episodeIds.indexOf(session.episodeId));
            liveFocus = routeIndex;
        }
        if (routes.length == 0) { finish(); return; }
        timeoutMs = StartPolicy.timeoutMs(BuildConfig.DEBUG, BuildConfig.TV_SOFTWARE_DIAGNOSTICS,
                android.os.Build.DEVICE, android.os.Build.MODEL);
        View stage = new View(this);
        stage.setBackgroundColor(0xff0d1119);
        setContentView(stage);
    }

    private void resolveLocalState() {
        if (defaults != null) return;
        library = new Library(this);
        defaults = PlaybackDefaults.read(this);
        mode = defaults.aspect;
        speed = defaults.speed;
        subtitles = defaults.subtitles();
        scale = getResources().getDisplayMetrics().widthPixels / 1920f;
    }

    private int px(int dp) { return Math.max(1, Math.round(dp * scale)); }

    private TextView label(int size) {
        TextView v = new TextView(this);
        v.setTextSize(TypedValue.COMPLEX_UNIT_PX, px(size));
        v.setTextColor(Color.WHITE);
        v.setGravity(Gravity.CENTER);
        v.setIncludeFontPadding(false);
        v.setPadding(px(14), px(12), px(14), px(12));
        return v;
    }

    private FrameLayout.LayoutParams edge(int gravity) {
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(-2, -2, gravity);
        p.setMargins(px(78), px(53), px(78), px(53));
        return p;
    }

    private GradientDrawable rounded(int color, int radius) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(px(radius));
        return shape;
    }

    private void buildUi() {
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        surface = new PlayerView(this);
        surface.setUseController(false);
        surface.setResizeMode(MODES[mode]);
        surface.setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING);
        if (surface.getSubtitleView() != null) {
            surface.getSubtitleView().setBottomPaddingFraction(.2f);
            surface.getSubtitleView().setFixedTextSize(TypedValue.COMPLEX_UNIT_PX, px(Math.round(1080 * defaults.fontFraction())));
        }
        root.addView(surface, new FrameLayout.LayoutParams(-1, -1));
        info = label(32);
        info.setBackground(rounded(0xcc1c1c1e, 18));
        root.addView(info, edge(Gravity.TOP | Gravity.START));
        notice = label(30);
        notice.setBackground(rounded(0xcc1c1c1e, 18));
        root.addView(notice, edge(Gravity.CENTER));
        bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.VERTICAL);
        bar.setBackground(rounded(0xcc141416, 22));
        bar.setPadding(px(28), px(16), px(28), px(24));
        clock = label(24);
        clock.setGravity(Gravity.START);
        bar.addView(clock);
        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setMax(10000);
        bar.addView(progress, new LinearLayout.LayoutParams(-1, px(14)));
        LinearLayout row = new LinearLayout(this);
        row.setPadding(0, px(14), 0, 0);
        for (int i = 0; i < controls.length; i++) {
            controls[i] = label(26);
            controls[i].setSingleLine(true);
            row.addView(controls[i], new LinearLayout.LayoutParams(0, px(72), 1));
        }
        bar.addView(row);
        FrameLayout.LayoutParams bottom = edge(Gravity.BOTTOM);
        bottom.width = -1;
        root.addView(bar, bottom);
        options = label(30);
        options.setBackground(rounded(0xcc1c1c1e, 22));
        options.setPadding(px(46), px(27), px(46), px(27));
        root.addView(options, edge(Gravity.CENTER));
        intro=label(28);
        intro.setText("确定 · 跳过片头　 / 　返回 · 关闭");
        intro.setBackground(rounded(0xff0a84ff,24));
        intro.setVisibility(View.GONE);
        root.addView(intro,edge(Gravity.TOP|Gravity.END));
        setContentView(root);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN |
                View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
    }

    @Override protected void onStart() {
        super.onStart();
        if (isFinishing()) return;
        stopped = false;
        if (started) paused = true;
        started = true;
        pendingStart = true;
    }

    @Override protected void onResume() {
        super.onResume();
        foreground = true;
        if (hasWindowFocus()) scheduleStart();
    }

    @Override public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if (focused) scheduleStart();
    }

    private void scheduleStart() {
        if (!pendingStart || stopped || !foreground || isFinishing()) return;
        ui.removeCallbacks(startAfterFocus);
        ui.post(startAfterFocus);
    }

    private final Runnable startAfterFocus = () -> {
        if (!pendingStart || stopped || !foreground || isFinishing() || !hasWindowFocus()) return;
        pendingStart = false;
        resolveLocalState();
        if (surface == null) buildUi();
        attempts = 0;
        recovery.reset(false);
        PlaybackRoute first = routes[routeIndex];
        long resume = live ? 0 : library.resume(first);
        load(routeIndex, resume);
        ui.removeCallbacks(this.timer);
        ui.post(this.timer);
    };

    @Override protected void onPause() {
        foreground = false;
        if (player != null) {
            paused = true;
            if (watch != null) watch.pause(SystemClock.elapsedRealtime(), true);
            player.pause();
            save();
            screen(false);
        }
        super.onPause();
    }

    @Override protected void onStop() {
        stopped = true;
        pendingStart = false;
        ui.removeCallbacksAndMessages(null);
        dispose();
        super.onStop();
    }

    private void screen(boolean on) {
        if (on) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }

    private void debug(String message) { if (BuildConfig.DEBUG) Log.i("LiteFlixTV", message); }

    private void hint(String text, int ms) {
        notice.setText(text);
        lastHintUntil = SystemClock.elapsedRealtime() + ms;
        notice.setVisibility(View.VISIBLE);
    }

    private void save() { save(true); }

    private void save(boolean boundary) {
        if (proof == null || live || route == null || library == null) return;
        long ms = proof.checkpoint();
        boolean done = proof.complete();
        if (!historyWrites.due(ms, done, boundary)) return;
        if (library.confirm(route, proof)) historyWrites.staged(ms, done);
    }

    private void dispose() {
        ++generation;
        watch = null;
        if (proof != null) {
            save();
            proof.release();
            proof = null;
        }
        if (player != null) {
            screen(false);
            if (surface != null) surface.setPlayer(null);
            player.release();
            player = null;
        }
    }

    private IntroPrompt.Cue loadIntroCue(PlaybackRoute next) {
        // This asset is maintained with title-specific publisher evidence; never remote arbitrary cue data.
        try(java.io.InputStream in=getAssets().open("embedded/intro-cues.json");
            java.io.ByteArrayOutputStream out=new java.io.ByteArrayOutputStream()){
            byte[] buf=new byte[4096];int n;
            while((n=in.read(buf))!=-1){if(out.size()+n>128*1024)return null;out.write(buf,0,n);}
            return IntroPrompt.resolve(out.toByteArray(),next);
        }catch(java.io.IOException invalid){return null;}
    }
    private boolean canIntroPrompt() {
        return foreground && !live && !failed && !completed && !paused && player!=null &&
                player.isPlaying() && remote.layer==Layer.HIDDEN && !liveMenu;
    }
    private void applySubtitles(ExoPlayer active) {
        if (active == null) return;
        active.setTrackSelectionParameters(active.getTrackSelectionParameters().buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, !subtitles).build());
    }

    private void load(int line, long offset) {
        if (stopped || line < 0 || line >= routes.length) return;
        PlaybackRoute next = routes[line];
        long saved = offset >= 0 && (next.durationMs <= 0 || offset < next.durationMs) ? offset : 0;
        dispose();
        final long token = generation;
        route = next;
        introPrompt.bind(token,live?null:loadIntroCue(next));
        routeIndex = line;
        liveFocus = line;
        attempts++;
        historyWrites = new HistoryWritePolicy();
        lastObserved = -1;
        failed = false;
        completed = false;
        incompleteEnd = false;
        paused = false;
        hasTextTracks = false;
        proof = live ? null : new PlaybackEvidence(next, saved);
        final PlaybackWatch attempt = new PlaybackWatch(timeoutMs);
        watch = attempt;
        hint("正在准备  ·  " + route.siteName + " · " + route.line, 1800);
        try {
            DefaultMediaSourceFactory mediaSources = new DefaultMediaSourceFactory(new HttpsMediaDataSource.Factory());
            DefaultRenderersFactory renderers = new DefaultRenderersFactory(this)
                    .setEnableDecoderFallback(true);
            ExoPlayer.Builder builder = new ExoPlayer.Builder(this, renderers).setMediaSourceFactory(mediaSources);
            if (!live) {
                builder.setLoadControl(new DefaultLoadControl.Builder()
                        .setBufferDurationsMsForStreaming(50000, 50000,
                                recovery.startupMs(), recovery.rebufferMs()).build());
            }
            player = builder.build();
            final ExoPlayer active = player;
            active.setAudioAttributes(AudioAttributes.DEFAULT, true);
            surface.setPlayer(active);
            active.addListener(new Player.Listener() {
                private boolean current() { return !stopped && generation == token && player == active; }
                @Override public void onTracksChanged(Tracks tracks) {
                    if (!current()) return;
                    boolean found = false;
                    for (Tracks.Group group : tracks.getGroups()) {
                        if (group.getType() == C.TRACK_TYPE_TEXT && group.length > 0) {
                            found = true;
                            break;
                        }
                    }
                    if (found != hasTextTracks) {
                        hasTextTracks = found;
                        if (found) applySubtitles(active);
                        paint();
                    }
                }
                @Override public void onIsPlayingChanged(boolean playing) {
                    if (!current()) return;
                    if (proof != null) proof.playing(playing);
                    if (!playing) save();
                    screen(playing);
                    trackPause(active, attempt);
                    paint();
                }
                @Override public void onPlaybackSuppressionReasonChanged(int reason) {
                    if (current()) trackPause(active, attempt);
                }
                @Override public void onPlayWhenReadyChanged(boolean ready, int reason) {
                    if (current()) trackPause(active, attempt);
                }
                @Override public void onRenderedFirstFrame() {
                    if (!current()) return;
                    if (proof != null) proof.rendered();
                    if (live) attempts = 0;
                    lastHintUntil = 0;
                    debug("network-first-frame line=" + line + " live=" + live);
                    paint();
                }
                @Override public void onPositionDiscontinuity(Player.PositionInfo oldPos, Player.PositionInfo newPos, int reason) {
                    if (current() && proof != null) proof.seek(newPos.positionMs);
                }
                @Override public void onPlaybackStateChanged(int state) {
                    if (!current()) return;
                    if (state == Player.STATE_READY) {
                        if (!live && !recovery.matches(active.getDuration())) {
                            active.pause();
                            ui.post(() -> { if (current()) fail("备用线路片长不符", token); });
                            return;
                        }
                        if (proof != null) proof.learnDuration(active.getDuration());
                    } else if (state == Player.STATE_ENDED) {
                        if (live) {
                            ui.post(() -> { if (current()) fail("直播结束", token); });
                        } else if (proof != null) {
                            proof.endNormally();
                            completed = proof.complete();
                            screen(false);
                            save();
                            if (completed) hint("播放结束  ·  确定重播  /  返回详情", 60000);
                            else { incompleteEnd = failed = true; }
                        }
                    }
                    paint();
                }
                @Override public void onPlayerError(PlaybackException e) {
                    if (!current()) return;
                    debug("network-player-error " + e.getErrorCodeName());
                    ui.post(() -> { if (current()) fail("线路不可用", token); });
                }
            });
            active.setVideoFrameMetadataListener((ptsUs, releaseNs, format, mediaFormat) -> {
                if (live || proof == null) return;
                final long serial = proof.stamp();
                ui.post(() -> {
                    if (stopped || generation != token || player != active || proof == null) return;
                    if (serial != proof.stamp() || !active.isPlaying() || paused) return;
                    long now = SystemClock.elapsedRealtime();
                    if (attempt.due(now)) return;
                    long position = active.getCurrentPosition();
                    long duration = active.getDuration();
                    proof.posted(serial, ptsUs, position, duration);
                    long earned = proof.earned();
                    if (earned >= 0 && earned != lastObserved && attempt.accept(now)) {
                        lastObserved = earned;
                        save(false);
                    }
                });
            });
            MediaItem.Builder item = new MediaItem.Builder()
                    .setMediaId(route.itemId + "/" + route.episodeId).setUri(route.url);
            if ("HLS".equals(route.format)) item.setMimeType(MimeTypes.APPLICATION_M3U8);
            else if ("MP4".equals(route.format)) item.setMimeType(MimeTypes.VIDEO_MP4);
            else if ("FLV".equals(route.format)) item.setMimeType(MimeTypes.VIDEO_FLV);
            else if ("WEBM".equals(route.format)) item.setMimeType(MimeTypes.VIDEO_WEBM);
            active.setMediaItem(item.build(), saved);
            active.setPlaybackSpeed(PlaybackDefaults.rate(speed));
            applySubtitles(active);
            active.setPlayWhenReady(true);
            long now = SystemClock.elapsedRealtime();
            attempt.begin(now, false);
            active.prepare();
            trackPause(active, attempt);
        } catch (RuntimeException e) {
            debug("network-setup-failed " + e.getClass().getSimpleName());
            fail("播放器初始化失败", token);
        }
        paint();
    }

    private void trackPause(ExoPlayer active, PlaybackWatch attempt) {
        if (attempt == null) return;
        attempt.pause(SystemClock.elapsedRealtime(), paused || !active.getPlayWhenReady()
                || active.getPlaybackSuppressionReason() != Player.PLAYBACK_SUPPRESSION_REASON_NONE);
    }

    private void fail(String reason, long token) {
        if (token != generation || stopped || failed) return;
        if (live) {
            if (attempts < 3) {
                dispose();
                failed = false;
                final long waitGeneration = generation;
                hint(reason + "，正在重连", 1500);
                ui.postDelayed(() -> {
                    if (!stopped && !isFinishing() && generation == waitGeneration) load(routeIndex, 0);
                }, 1500);
            } else {
                dispose();
                failed = true;
                hint(reason + "  ·  确定重试  /  返回详情", 60000);
            }
        } else {
            long resume = proof != null ? proof.transferMs() : 0;
            int next = !foreground || paused ? -1 : recovery.next(routes, routeIndex, resume,
                    proof != null ? proof.durationMs() : 0);
            if (next >= 0) {
                load(next, resume);
                if (!failed && routeIndex == next) hint(reason + "，正在尝试备用线路", 2200);
                return;
            }
            dispose();
            failed = true;
            hint(reason + "  ·  确定重试  /  返回详情", 60000);
        }
        paint();
    }

    private void switchLive(int target) {
        if (!live || target < 0 || target >= routes.length) return;
        liveMenu = false;
        if (target == routeIndex && player != null) { paint(); return; }
        liveFocus = target;
        attempts = 0;
        failed = false;
        completed = false;
        incompleteEnd = false;
        paused = false;
        load(target, 0);
        hint("正在切换 · " + routes[target].title, 1800);
    }

    private void switchEpisode(int target) {
        if (live || target < 0 || target >= episodeIds.size() || target == episodeIndex) return;
        String episode = episodeIds.get(target);
        List<PlaybackRoute> next = episodeRoutes.get(episode);
        if (next == null || next.isEmpty()) {
            hint("该集暂无可播放线路", 1800);
            return;
        }
        episodeIndex = target;
        routes = next.toArray(new PlaybackRoute[0]);
        routeIndex = 0;
        attempts = 0;
        failed = false;
        completed = false;
        incompleteEnd = false;
        paused = false;
        recovery.reset(false);
        load(0, library.resume(routes[0]));
        hint("正在播放 · 第 " + (episodeIndex + 1) + " 集", 1800);
    }

    private void seek(long delta) {
        if (player == null || live || failed || completed) return;
        long duration = player.getDuration();
        if (duration <= 0) duration = route != null ? route.durationMs : 0;
        if (duration <= 0) return;
        long p = Math.max(0, Math.min(duration - 900, player.getCurrentPosition() + delta));
        if (proof != null) proof.userSeek(p);
        player.seekTo(p);
        if (watch != null) watch.seek(SystemClock.elapsedRealtime());
        hint((delta > 0 ? "快进" : "快退") + " 10 秒   " + time(p), 1000);
    }

    private void toggle(boolean play) {
        if (failed || completed) {
            if (!play) return;
            attempts = 0;
            paused = false;
            long offset = live || route == null ? 0 : library.resume(route);
            recovery.reset(false);
            load(routeIndex, offset);
            return;
        }
        if (player == null) return;
        paused = !play;
        if (play) player.play();
        else { player.pause(); save(); }
        trackPause(player, watch);
        hint(play ? "继续播放" : "已暂停", 1000);
        debug(play ? "network-play" : "network-pause");
    }

    @Override public boolean dispatchKeyEvent(KeyEvent event) {
        int key = event.getKeyCode();
        if (stopped) return super.dispatchKeyEvent(event);
        if (liveMenu) {
            if (event.getAction() != KeyEvent.ACTION_DOWN) return true;
            if (key == KeyEvent.KEYCODE_DPAD_UP || key == KeyEvent.KEYCODE_CHANNEL_UP) {
                liveFocus = Math.max(0, liveFocus - 1);
                paint();
            } else if (key == KeyEvent.KEYCODE_DPAD_DOWN || key == KeyEvent.KEYCODE_CHANNEL_DOWN) {
                liveFocus = Math.min(routes.length - 1, liveFocus + 1);
                paint();
            } else if (key == KeyEvent.KEYCODE_DPAD_CENTER || key == KeyEvent.KEYCODE_ENTER
                    || key == KeyEvent.KEYCODE_NUMPAD_ENTER) {
                liveMenu = false;
                switchLive(liveFocus);
            } else if (key == KeyEvent.KEYCODE_BACK || key == KeyEvent.KEYCODE_ESCAPE
                    || key == KeyEvent.KEYCODE_MENU) {
                liveMenu = false;
                paint();
            }
            return true;
        }
        if (live && event.getAction() == KeyEvent.ACTION_DOWN) {
            if (key == KeyEvent.KEYCODE_CHANNEL_UP) {
                switchLive((routeIndex - 1 + routes.length) % routes.length);
                return true;
            }
            if (key == KeyEvent.KEYCODE_CHANNEL_DOWN) {
                switchLive((routeIndex + 1) % routes.length);
                return true;
            }
            if (key == KeyEvent.KEYCODE_MENU
                    || (key == KeyEvent.KEYCODE_DPAD_UP && remote.layer == Layer.HIDDEN)) {
                liveMenu = true;
                liveFocus = routeIndex;
                paint();
                return true;
            }
        }
        if (!RemoteControls.handles(key) ||
                (event.getAction() != KeyEvent.ACTION_DOWN && event.getAction() != KeyEvent.ACTION_UP))
            return super.dispatchKeyEvent(event);
        if (event.getAction() != KeyEvent.ACTION_DOWN) return true;
        if (pendingStart || route == null || surface == null) {
            if (key == KeyEvent.KEYCODE_BACK || key == KeyEvent.KEYCODE_ESCAPE) finish();
            return true;
        }
        long now = SystemClock.elapsedRealtime();
        if ((key == 21 || key == 22 || key == 89 || key == 90) && event.getRepeatCount() > 0 && now - lastSeekAt < 180) return true;
        lastSeekAt = now;
        if (intro!=null && intro.getVisibility()==View.VISIBLE && event.getRepeatCount()==0) {
            if (key==KeyEvent.KEYCODE_BACK || key==KeyEvent.KEYCODE_ESCAPE) {
                if(introPrompt.dismiss(0)){paint();return true;}
            }
            if (key==KeyEvent.KEYCODE_DPAD_CENTER || key==KeyEvent.KEYCODE_ENTER || key==KeyEvent.KEYCODE_NUMPAD_ENTER) {
                long target=introPrompt.select(generation,player==null?0:player.getDuration(),
                    player==null?0:player.getCurrentPosition(),now,canIntroPrompt(),0);
                if(target!=IntroPrompt.NONE){
                    if(proof!=null)proof.userSeek(target);
                    player.seekTo(target);
                    if(watch!=null)watch.seek(now);
                    hint("已跳过已核实片头",1200);
                    paint();return true;
                }
                // Expired or stale offer cannot become a seek.
                paint();return true;
            }
        }
        remote.validate(generation, episodeIds.size(), routes.length, now);
        Action a = remote.input(key, event.getRepeatCount(), now);
        switch (a) {
            case PLAY: toggle(true); break;
            case PAUSE: toggle(false); break;
            case TOGGLE: toggle(paused || failed || completed || player == null || !player.getPlayWhenReady()); break;
            case REWIND: seek(-10000); break;
            case FORWARD: seek(10000); break;
            case PREVIOUS:
                if (live) switchLive((routeIndex - 1 + routes.length) % routes.length);
                else switchEpisode(episodeIndex - 1);
                break;
            case NEXT:
                if (live) switchLive((routeIndex + 1) % routes.length);
                else switchEpisode(episodeIndex + 1);
                break;
            case CHOOSE_EPISODE:
                if (live) { liveMenu = true; liveFocus = routeIndex; break; }
                if (episodeIds.size() == 1) hint("当前只有一集", 1800);
                else remote.choose(a, episodeIndex, episodeIds.size());
                break;
            case CHOOSE_ROUTE:
                if (live) { liveMenu = true; liveFocus = routeIndex; break; }
                if (routes.length == 1) hint("当前线路：" + route.line + " · 暂无备用", 2000);
                else remote.choose(a, routeIndex, routes.length);
                break;
            case CONFIRM: {
                RemoteControls.Selection selection = remote.take(generation, episodeIds.size(), routes.length);
                if (selection == null) break;
                if (selection.kind == Action.CHOOSE_EPISODE) {
                    switchEpisode(selection.index);
                } else if (selection.kind == Action.CHOOSE_ROUTE && selection.index != routeIndex) {
                    long resume = proof != null ? proof.transferMs() : 0;
                    boolean compatible = routes[selection.index].compatible(route);
                    attempts = 0;
                    recovery.reset(true);
                    load(selection.index, compatible ? resume : 0);
                }
                break;
            }
            case SUBTITLES:
                if (!hasTextTracks) hint("当前线路暂无字幕", 1200);
                else {
                    subtitles = !subtitles;
                    applySubtitles(player);
                    hint(subtitles ? "字幕已开启" : "字幕已关闭", 1000);
                }
                break;
            case ASPECT:
                mode = (mode + 1) % MODES.length;
                surface.setResizeMode(MODES[mode]);
                break;
            case SPEED:
                speed = PlaybackDefaults.nextSpeed(speed);
                if (player != null) player.setPlaybackSpeed(PlaybackDefaults.rate(speed));
                break;
            case EXIT:
                finish();
                return true;
            default: break;
        }
        paint();
        return true;
    }

    private final Runnable timer = new Runnable() {
        @Override public void run() {
            if (stopped) return;
            long now = SystemClock.elapsedRealtime();
            remote.expire(now);
            if (player != null && !failed && !completed) {
                trackPause(player, watch);
                if (watch != null && watch.due(now)) {
                    debug("network-timeout line=" + routeIndex + " elapsedMs=" + watch.elapsed(now));
                    fail(live ? "直播长时间无画面" : "长时间没有画面", generation);
                }
            }
            paint();
            ui.postDelayed(this, 350);
        }
    };

    private String time(long ms) { return String.format(Locale.US, "%02d:%02d", ms / 60000, (ms / 1000) % 60); }

    private String episodeLabel(String episode) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("^s([1-9][0-9]*):e([1-9][0-9]*)$").matcher(episode);
        return m.matches() ? "第 " + m.group(1) + " 季 · 第 " + m.group(2) + " 集" : episode;
    }

    private String liveListText() {
        StringBuilder msg = new StringBuilder("直播频道");
        int first = Math.max(0, Math.min(liveFocus - 3, routes.length - 7));
        for (int i = first; i < Math.min(routes.length, first + 7); i++) {
            msg.append("\n\n").append(liveFocus == i ? "▶   " : "     ");
            msg.append(routes[i].title).append("  ·  ").append(routes[i].siteName);
            if (i == routeIndex) msg.append("   当前");
        }
        return msg.append("\n\n上下选择  ·  确定切换  ·  返回关闭").toString();
    }

    private void paint() {
        if (stopped || route == null || notice == null) return;
        long now = SystemClock.elapsedRealtime();
        remote.validate(generation, episodeIds.size(), routes.length, now);
        boolean panel = remote.layer == Layer.BAR;
        boolean chooser = remote.layer == Layer.CHOOSER && !liveMenu;
        boolean overlay = liveMenu || chooser;
        boolean buffering = player != null && player.getPlaybackState() == Player.STATE_BUFFERING;
        if (incompleteEnd) notice.setText("未确认播完  ·  确定重试  /  返回详情");
        else if (failed) notice.setText("播放失败  ·  确定重试  /  返回详情");
        else if (completed) notice.setText("播放结束  ·  确定重播  /  返回详情");
        else if (paused && now >= lastHintUntil) notice.setText("已暂停");
        else if (!paused && now >= lastHintUntil && buffering) notice.setText("正在缓冲");
        notice.setVisibility(!overlay && (paused || failed || completed || buffering || now < lastHintUntil) ? View.VISIBLE : View.GONE);
        info.setVisibility(remote.layer == Layer.INFO && !overlay ? View.VISIBLE : View.GONE);
        if (remote.layer == Layer.INFO && !overlay)
            info.setText(live ? getString(R.string.player_info, route.title, 1, route.siteName + " · " + route.line)
                    : getString(R.string.player_info, route.title, episodeIndex + 1, route.siteName + " · " + route.line));
        bar.setVisibility(panel && !overlay ? View.VISIBLE : View.GONE);
        options.setVisibility(overlay ? View.VISIBLE : View.GONE);
        if (liveMenu) {
            options.setText(liveListText());
        } else if (chooser) {
            StringBuilder msg = new StringBuilder(remote.chooserKind == Action.CHOOSE_EPISODE ? "选择剧集" : "切换线路");
            int first = Math.max(0, Math.min(remote.choice - 3, remote.count - 7));
            for (int i = first; i < Math.min(remote.count, first + 7); i++) {
                msg.append("\n\n").append(remote.choice == i ? "▶   " : "     ");
                if (remote.chooserKind == Action.CHOOSE_EPISODE)
                    msg.append(episodeLabel(episodeIds.get(i)));
                else
                    msg.append(routes[i].siteName).append(" · ").append(routes[i].line);
            }
            options.setText(msg);
        }
        if(intro!=null){
            boolean shown=introPrompt.update(generation,player==null?0:player.getDuration(),
                player==null?0:player.getCurrentPosition(),now,canIntroPrompt());
            intro.setVisibility(shown?View.VISIBLE:View.GONE);
        }
        if (!panel || overlay) return;
        long pos = player == null ? 0 : Math.max(0, player.getCurrentPosition());
        long duration = live ? 0 : (proof != null && proof.durationMs() > 0 ? proof.durationMs()
                : player != null ? player.getDuration() : route.durationMs);
        if (live) {
            clock.setText(route.title + "  ·  直播  " + route.siteName + " · " + route.line);
            progress.setProgress(0);
        } else {
            clock.setText(getString(R.string.player_clock, route.title, episodeIndex + 1, time(pos),
                    time(duration > 0 ? duration : route.durationMs), route.siteName + " · " + route.line));
            progress.setProgress(duration > 0 ? (int) Math.min(10000L, 10000L * pos / duration) : 0);
        }
        String[] labels = { "退 10 秒", failed ? "重试" : completed ? "重播" : paused ? "继续" : "暂停", "进 10 秒",
                live ? "频道" : (episodeIds.size() == 1 ? "单集" : "选集"),
                routes.length == 1 ? "单线路" : "线路",
                !hasTextTracks ? "无字幕" : subtitles ? "字幕 开" : "字幕 关",
                MODE_NAMES[mode], PlaybackDefaults.rate(speed) + " ×" };
        for (int i = 0; i < controls.length; i++) {
            boolean selected = remote.focus == i;
            controls[i].setText(labels[i]);
            controls[i].setTextColor(selected ? 0xffffffff : 0xfff5f5f7);
            controls[i].setBackground(rounded(selected ? 0xff0a84ff : 0x00000000, 12));
        }
    }
}
