package app.liteflix.tv;

import android.app.Instrumentation;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.KeyEvent;
import androidx.media3.common.util.UnstableApi;

/** Measures rendered counters and position from the separate instrumentation APK. */
@UnstableApi
final class SintelProbe {
    private final Instrumentation runner;
    private final SintelDiagnosticActivity view;
    private final Bundle result;

    SintelProbe(Instrumentation runner, SintelDiagnosticActivity view, Bundle result) {
        this.runner = runner;
        this.view = view;
        this.result = result;
    }

    private void press(int code) {
        view.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, code));
        view.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, code));
    }

    void exercise() throws InterruptedException {
        final boolean[] confirmed = {false};
        for (int i = 0; i < 40 && !confirmed[0]; i++) {
            runner.runOnMainSync(() -> {
                if (view.hasWindowFocus()) {
                    press(KeyEvent.KEYCODE_DPAD_CENTER);
                    confirmed[0] = true;
                }
            });
            if (!confirmed[0]) Thread.sleep(250);
        }
        if (!confirmed[0]) throw new IllegalStateException("B23-window-did-not-focus");
        result.putBoolean("dpadConfirm", true);
        final long[] metrics = new long[4];
        metrics[0] = -1;
        long deadline = SystemClock.elapsedRealtime() + 49000;
        while (SystemClock.elapsedRealtime() < deadline) {
            runner.runOnMainSync(() -> {
                if (view.failure != null) result.putString("transportOrPlayer", view.failure);
                long now = view.position();
                int frames = view.frames();
                if (view.firstFrame && now >= 0) {
                    result.putLong("renderedFirstFrameMs", view.firstFrameDelayMs);
                    if (metrics[0] < 0) { metrics[0] = now; metrics[1] = frames; }
                    metrics[2] = now;
                    metrics[3] = frames;
                }
                result.putLong("durationMs", view.duration());
                result.putString("dimensions", view.videoSize());
                result.putBoolean("seekableMetadata", view.seekable());
            });
            if (result.containsKey("transportOrPlayer")) break;
            if (metrics[0] >= 0 && metrics[2]-metrics[0] >= 1500 && metrics[3]-metrics[1] >= 12) break;
            Thread.sleep(300);
        }
        result.putLong("fromMediaMs", metrics[0]);
        result.putLong("toMediaMs", metrics[2]);
        result.putLong("renderedFramesDelta", metrics[3]-metrics[1]);
        if (metrics[0] < 0 || metrics[2]-metrics[0] < 1500 || metrics[3]-metrics[1] < 12
                || result.containsKey("transportOrPlayer")) {
            throw new IllegalStateException("B23-no-verified-motion");
        }
        final boolean[] returned = {false};
        runner.runOnMainSync(() -> {
            press(KeyEvent.KEYCODE_BACK);
            returned[0] = view.isFinishing();
        });
        if (!returned[0]) throw new IllegalStateException("B23-back-did-not-stop");
        result.putBoolean("back", true);
        result.putBoolean("completeFilm", false);
    }
}
