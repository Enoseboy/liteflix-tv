package app.liteflix.tv.probe;

import android.content.Context;
import android.view.SurfaceView;
import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.exoplayer.ExoPlayer;

/**
 * Compilation-only experiment, not an APK class. Create one per selection on the main looper.
 * No external URL, WebView bridge, UI integration, storage, receiver or network configuration.
 */
public final class LocalRouteProbe implements Player.Listener, AutoCloseable {
    private final ExoPlayer player;
    private final SurfaceView surface;
    private final Media3FrameGate gate=new Media3FrameGate();
    private boolean closed;
    public LocalRouteProbe(Context context, SurfaceView target, boolean high, long checkpointMs) {
        surface=target;
        player=new ExoPlayer.Builder(context).build();
        player.addListener(this);
        player.setVideoSurfaceView(surface);
        String uri=high ? "asset:///fixture-island-e2-720.mp4" : "asset:///fixture-island-e2-360.mp4";
        MediaItem item=new MediaItem.Builder().setMediaId("tv:island/s1:e2").setUri(uri).build();
        long resume=(checkpointMs>0 && checkpointMs<23900) ? checkpointMs : 0;
        player.setMediaItem(item,resume);
        player.prepare();
    }
    public void playOnOk(){ if(!closed)player.play(); }
    public void pauseOnBackground(){ if(!closed){gate.transport(false);player.pause();} }
    @Override public void onRenderedFirstFrame(){gate.firstFrame();}
    @Override public void onIsPlayingChanged(boolean playing){gate.transport(playing);}
    @Override public void onPlayerError(PlaybackException failure){gate.failure();}
    @Override public void onPositionDiscontinuity(Player.PositionInfo oldInfo, Player.PositionInfo newInfo, int reason){
        gate.discontinuity();
    }
    /** Position + first frame is an experimental signal only; it is not a sustained decoder proof. */
    public long sampleForInspectionOnly(){
        if(closed)return -1;
        gate.transport(player.isPlaying());
        return gate.observe(player.getCurrentPosition(),player.getDuration());
    }
    @Override public void close(){
        if(closed)return;
        closed=true;
        gate.release();
        player.removeListener(this);
        player.clearVideoSurfaceView(surface);
        player.release();
    }
}
