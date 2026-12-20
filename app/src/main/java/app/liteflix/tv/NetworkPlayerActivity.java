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
import androidx.media3.exoplayer.DefaultRenderersFactory;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.ui.AspectRatioFrameLayout;
import androidx.media3.ui.PlayerView;

import java.util.List;
import java.util.Locale;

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
    private final TextView[] controls = new TextView[8];
    private PlaybackDefaults defaults;
    private Library library;
    private ExoPlayer player;
    private PlayerView surface;
    private TextView notice, info, clock, options;
    private ProgressBar progress;
    private LinearLayout bar;
    private PlaybackEvidence proof;
    private PlaybackWatch watch;
    private HistoryWritePolicy historyWrites = new HistoryWritePolicy();
    private PlaybackRoute[] routes;
    private PlaybackRoute route;
    private PlaybackSessionStore.Session session;
    private int routeIndex, mode, speed, attempts;
    private boolean live, stopped, started, paused, failed, completed, incompleteEnd, subtitles = true;
    private boolean pendingStart, foreground;
    private long generation, lastHintUntil, lastSeekAt, lastObserved, timeoutMs;
    private float scale;

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        String token = getIntent().getStringExtra("sessionToken");
        session = PlaybackSessionStore.SHARED.get(token);
        if (session == null) { finish(); return; }
        int index = getIntent().getIntExtra("routeIndex", 0);
        if (index < 0 || index >= session.routes.size()) { finish(); return; }
        routes = session.routes.toArray(new PlaybackRoute[0]);
        routeIndex = index;
        live = getIntent().getBooleanExtra("live", session.itemId.startsWith("live:"));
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

    private void load(int line, long offset) {
        if (stopped || line < 0 || line >= routes.length) return;
        PlaybackRoute next = routes[line];
        long saved = offset >= 0 && (next.durationMs <= 0 || offset < next.durationMs) ? offset : 0;
        dispose();
        final long token = generation;
        route = next;
        routeIndex = line;
        attempts++;
        historyWrites = new HistoryWritePolicy();
        lastObserved = -1;
        failed = false;
        completed = false;
        incompleteEnd = false;
        paused = false;
        proof = live ? null : new PlaybackEvidence(next, saved);
        final PlaybackWatch attempt = new PlaybackWatch(timeoutMs);
        watch = attempt;
        hint("正在准备  ·  " + route.siteName + " · " + route.line, 1800);
        try {
            DefaultMediaSourceFactory mediaSources = new DefaultMediaSourceFactory(new HttpsMediaDataSource.Factory());
            DefaultRenderersFactory renderers = new DefaultRenderersFactory(this)
                    .setEnableDecoderFallback(true);
            player = new ExoPlayer.Builder(this, renderers).setMediaSourceFactory(mediaSources).build();
            final ExoPlayer active = player;
            active.setAudioAttributes(AudioAttributes.DEFAULT, true);
            surface.setPlayer(active);
            active.addListener(new Player.Listener() {
                private boolean current() { return !stopped && generation == token && player == active; }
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
            active.setMediaItem(item.build(), saved);
            active.setPlaybackSpeed(PlaybackDefaults.rate(speed));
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
        } else if (attempts < routes.length) {
            int next = (routeIndex + 1) % routes.length;
            long resume = proof != null ? proof.transferMs() : 0;
            boolean compatible = route != null && routes[next].compatible(route);
            dispose();
            hint(reason + "，已切至备用线路", 2200);
            load(next, compatible ? resume : 0);
        } else {
            dispose();
            failed = true;
            hint(reason + "  ·  确定重试  /  返回详情", 60000);
        }
        paint();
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
        if (stopped || !RemoteControls.handles(key) ||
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
        remote.validate(generation, 1, routes.length, now);
        Action a = remote.input(key, event.getRepeatCount(), now);
        switch (a) {
            case PLAY: toggle(true); break;
            case PAUSE: toggle(false); break;
            case TOGGLE: toggle(paused || failed || completed || player == null || !player.getPlayWhenReady()); break;
            case REWIND: seek(-10000); break;
            case FORWARD: seek(10000); break;
            case PREVIOUS: case NEXT: case CHOOSE_EPISODE:
                if (live) hint("直播模式：单频道播放", 1500);
                else hint("剧集选择请在详情页操作", 1500);
                break;
            case CHOOSE_ROUTE:
                if (routes.length == 1) hint("当前线路：" + route.line + " · 暂无备用", 2000);
                else remote.choose(a, routeIndex, routes.length);
                break;
            case CONFIRM: {
                RemoteControls.Selection selection = remote.take(generation, 1, routes.length);
                if (selection == null) break;
                if (selection.kind == Action.CHOOSE_ROUTE && selection.index != routeIndex) {
                    long resume = proof != null ? proof.transferMs() : 0;
                    boolean compatible = routes[selection.index].compatible(route);
                    attempts = 0;
                    load(selection.index, compatible ? resume : 0);
                }
                break;
            }
            case SUBTITLES:
                hint("当前线路暂无字幕", 1200);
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

    private int episodeNumber() {
        if (route == null) return 1;
        java.util.regex.Matcher m = java.util.regex.Pattern.compile(":e([1-9][0-9]*)$").matcher(route.episodeId);
        return m.find() ? Integer.parseInt(m.group(1)) : 1;
    }

    private void paint() {
        if (stopped || route == null || notice == null) return;
        long now = SystemClock.elapsedRealtime();
        remote.validate(generation, 1, routes.length, now);
        boolean panel = remote.layer == Layer.BAR, chooser = remote.layer == Layer.CHOOSER;
        boolean buffering = player != null && player.getPlaybackState() == Player.STATE_BUFFERING;
        if (incompleteEnd) notice.setText("未确认播完  ·  确定重试  /  返回详情");
        else if (failed) notice.setText("播放失败  ·  确定重试  /  返回详情");
        else if (completed) notice.setText("播放结束  ·  确定重播  /  返回详情");
        else if (paused && now >= lastHintUntil) notice.setText("已暂停");
        else if (!paused && now >= lastHintUntil && buffering) notice.setText("正在缓冲");
        notice.setVisibility(!chooser && (paused || failed || completed || buffering || now < lastHintUntil) ? View.VISIBLE : View.GONE);
        info.setVisibility(remote.layer == Layer.INFO ? View.VISIBLE : View.GONE);
        if (remote.layer == Layer.INFO)
            info.setText(getString(R.string.player_info, route.title, episodeNumber(), route.siteName + " · " + route.line));
        bar.setVisibility(panel ? View.VISIBLE : View.GONE);
        options.setVisibility(chooser ? View.VISIBLE : View.GONE);
        if (chooser) {
            StringBuilder msg = new StringBuilder(remote.chooserKind == Action.CHOOSE_EPISODE ? "选择剧集" : "切换线路");
            int first = Math.max(0, Math.min(remote.choice - 3, remote.count - 7));
            for (int i = first; i < Math.min(remote.count, first + 7); i++) {
                msg.append("\n\n").append(remote.choice == i ? "▶   " : "     ");
                msg.append(routes[i].siteName).append(" · ").append(routes[i].line);
            }
            options.setText(msg);
        }
        if (!panel) return;
        long pos = player == null ? 0 : Math.max(0, player.getCurrentPosition());
        long duration = live ? 0 : (proof != null && proof.durationMs() > 0 ? proof.durationMs()
                : player != null ? player.getDuration() : route.durationMs);
        if (live) {
            clock.setText(route.title + "  ·  直播  " + route.siteName + " · " + route.line);
            progress.setProgress(0);
        } else {
            clock.setText(getString(R.string.player_clock, route.title, episodeNumber(), time(pos),
                    time(duration > 0 ? duration : route.durationMs), route.siteName + " · " + route.line));
            progress.setProgress(duration > 0 ? (int) Math.min(10000L, 10000L * pos / duration) : 0);
        }
        String[] labels = { "退 10 秒", failed ? "重试" : completed ? "重播" : paused ? "继续" : "暂停", "进 10 秒",
                live ? "单频道" : "单集", routes.length == 1 ? "单线路" : "线路",
                "无字幕", MODE_NAMES[mode], PlaybackDefaults.rate(speed) + " ×" };
        for (int i = 0; i < controls.length; i++) {
            boolean selected = remote.focus == i;
            controls[i].setText(labels[i]);
            controls[i].setTextColor(selected ? 0xffffffff : 0xfff5f5f7);
            controls[i].setBackground(rounded(selected ? 0xff0a84ff : 0x00000000, 12));
        }
    }
}
