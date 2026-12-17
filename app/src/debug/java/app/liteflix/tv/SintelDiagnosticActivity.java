package app.liteflix.tv;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.VideoSize;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.DecoderCounters;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.source.ProgressiveMediaSource;
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy;
import androidx.media3.ui.PlayerView;

/** Deliberate, private QA entry. It does not use home, WebView, sources or library history. */
@UnstableApi
public final class SintelDiagnosticActivity extends Activity {
    private final Handler ui = new Handler(Looper.getMainLooper());
    private Button start;
    private TextView status;
    private PlayerView video;
    private ExoPlayer player;
    boolean firstFrame;
    long firstFrameDelayMs;
    String failure;
    boolean ended;
    private boolean editionAccepted;
    private long began;
    private final TvQaEvidence evidence = new TvQaEvidence();
    private final Runnable observe = new Runnable() {
        @Override public void run() {
            if (player == null || failure != null || ended) return;
            boolean pass = evidence.sample(SystemClock.elapsedRealtime(), position(), frames(),
                    editionAccepted && firstFrame && player.isPlaying());
            if (pass) status.setText(R.string.tv_qa_motion_pass);
            publish();
            if (!pass) ui.postDelayed(this, 250);
        }
    };

    private void publish() {
        String frame = firstFrame ? getString(R.string.tv_qa_frame, firstFrameDelayMs)
                : getString(R.string.tv_qa_no_frame);
        String event = failure != null ? failure : ended ? "ended" : began == 0 ? "not_started" : "short_play";
        setResult(RESULT_OK, new Intent().putExtra("qa.report",
                getString(R.string.tv_qa_summary, evidence.status(failure != null), frame,
                        evidence.advancedMs(), evidence.frameDelta(), event)));
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (!BuildConfig.DEBUG) { finish(); return; }
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        video = new PlayerView(this);
        video.setUseController(true);
        video.setShowNextButton(false);
        video.setShowPreviousButton(false);
        video.setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING);
        root.addView(video, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout banner = new LinearLayout(this);
        banner.setGravity(Gravity.CENTER);
        banner.setOrientation(LinearLayout.VERTICAL);
        banner.setBackgroundColor(0xc9141924);
        banner.setPadding(24, 16, 24, 16);
        TextView title = new TextView(this);
        title.setText(R.string.sintel_title);
        title.setTextColor(Color.WHITE);
        banner.addView(title);
        status = new TextView(this);
        status.setTextColor(Color.WHITE);
        banner.addView(status);
        start = new Button(this);
        start.setText(R.string.sintel_start);
        start.setOnClickListener(v -> play());
        banner.addView(start);
        FrameLayout.LayoutParams placement =
                new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        root.addView(banner, placement);
        setContentView(root);
        start.requestFocus();
        publish();
    }

    private void play() {
        if (player != null || !start.isShown() || !hasWindowFocus()) return;
        start.setVisibility(View.GONE);
        status.setText(R.string.sintel_checking);
        video.requestFocus();
        began = SystemClock.elapsedRealtime();
        firstFrame = false;
        ended = false;
        editionAccepted = false;
        failure = null;
        ExoPlayer current = new ExoPlayer.Builder(this).build();
        player = current;
        current.setAudioAttributes(androidx.media3.common.AudioAttributes.DEFAULT, true);
        video.setPlayer(current);
        current.addListener(new Player.Listener() {
            private boolean ready;

            private void maybeStart() {
                if (player != current || ready || current.getPlaybackState() != Player.STATE_READY) return;
                VideoSize size = current.getVideoSize();
                long duration = current.getDuration();
                if (duration == C.TIME_UNSET || size.width <= 0 || size.height <= 0) return;
                if (!SintelRange.sameEdition(duration, size.width, size.height)) {
                    fail("edition");
                    return;
                }
                ready = true;
                editionAccepted = true;
                status.setText(R.string.tv_qa_motion_wait);
                current.play();
            }
            @Override public void onVideoSizeChanged(VideoSize size) { maybeStart(); }
            @Override public void onPlaybackStateChanged(int state) {
                if (player != current) return;
                if (state == Player.STATE_READY) maybeStart();
                if (state == Player.STATE_ENDED) {
                    ended = true;
                    status.setText(R.string.sintel_ended);
                    Log.i("LiteFlixB23", "natural-end");
                    publish();
                }
            }
            @Override public void onRenderedFirstFrame() {
                if (player != current || firstFrame) return;
                firstFrame = true;
                firstFrameDelayMs = SystemClock.elapsedRealtime() - began;
                Log.i("LiteFlixB23", "rendered-first-frame-ms=" + firstFrameDelayMs);
                publish();
            }
            @Override public void onPositionDiscontinuity(Player.PositionInfo oldPosition,
                    Player.PositionInfo newPosition, int reason) {
                if (player == current && reason == Player.DISCONTINUITY_REASON_SEEK) {
                    evidence.resetWindow();
                    publish();
                }
            }
            @Override public void onPlayerError(PlaybackException error) {
                if (player != current) return;
                Throwable cause = error.getCause();
                String reason = cause == null ? "" : cause.getMessage();
                fail(error.getErrorCodeName() +
                        (reason != null && reason.matches("B23_[A-Z0-9_]+") ? "/" + reason : ""));
            }
        });
        MediaItem film = new MediaItem.Builder().setUri(SintelRange.URL)
                .setMimeType(MimeTypes.VIDEO_MP4).build();
        current.setMediaSource(new ProgressiveMediaSource.Factory(SintelHttpsSource::new)
                .setLoadErrorHandlingPolicy(new DefaultLoadErrorHandlingPolicy(0))
                .createMediaSource(film));
        current.prepare();
        ui.post(observe);
        // Does not change the normal player's cold start budget, even in this debug build.
        ui.postDelayed(() -> {
            if (player == current && (!firstFrame || !editionAccepted)) fail("start-timeout");
        }, 35000);
        ui.postDelayed(() -> {
            if (player == current && !ended && "INCOMPLETE".equals(evidence.status(false))) {
                fail("motion-timeout");
            }
        }, 48000);
    }

    private void fail(String reason) {
        if (failure != null) return;
        failure = reason;
        Log.i("LiteFlixB23", "failure=" + reason);
        status.setText(R.string.sintel_rejected);
        publish();
        ui.post(this::release);
    }

    private void release() {
        ui.removeCallbacksAndMessages(null);
        ExoPlayer previous = player;
        player = null;
        video.setPlayer(null);
        if (previous != null) previous.release();
    }

    // Read-only observations for the separate instrumentation APK. Main thread only.
    long position() { return player == null ? -1 : player.getCurrentPosition(); }
    boolean seekable() { return player != null && player.isCurrentMediaItemSeekable(); }
    long duration() { return player == null ? C.TIME_UNSET : player.getDuration(); }
    String videoSize() {
        VideoSize s = player == null ? VideoSize.UNKNOWN : player.getVideoSize();
        return s.width + "x" + s.height;
    }
    int frames() {
        DecoderCounters c = player == null ? null : player.getVideoDecoderCounters();
        if (c == null) return 0;
        c.ensureUpdated();
        return c.renderedOutputBufferCount;
    }

    @Override protected void onStop() {
        if (video != null) release();
        if (!isFinishing()) finish();
        super.onStop();
    }
}
