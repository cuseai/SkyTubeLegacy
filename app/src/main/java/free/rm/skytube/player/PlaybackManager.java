package free.rm.skytube.player;

import android.content.Context;
import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.exoplayer2.C;
import com.google.android.exoplayer2.DefaultLoadControl;
import com.google.android.exoplayer2.DefaultRenderersFactory;
import com.google.android.exoplayer2.ExoPlayerFactory;
import com.google.android.exoplayer2.SimpleExoPlayer;
import com.google.android.exoplayer2.trackselection.AdaptiveTrackSelection;
import com.google.android.exoplayer2.trackselection.DefaultTrackSelector;
import com.google.android.exoplayer2.trackselection.TrackSelection;
import com.google.android.exoplayer2.upstream.DefaultBandwidthMeter;

import org.schabi.newpipe.extractor.stream.StreamInfo;

import java.util.Map;

import free.rm.skytube.businessobjects.Logger;
import free.rm.skytube.engine.policy.CappedStreamSelector;
import free.rm.skytube.gui.businessobjects.DatasourceBuilder;

/**
 * Exclusive lifecycle owner of the single active SimpleExoPlayer instance.
 *
 * Guarantees:
 * - Only one SimpleExoPlayer instance is alive at a time (prevents duplicate hardware MediaCodec
 *   allocation and Surface contention on Android 4.4.2 devices).
 * - DefaultTrackSelector is hard-locked to 854x480 (16:9 480p ceiling) with
 *   setExceedVideoConstraintsIfNecessary(false) as defense-in-depth alongside CappedStreamSelector.
 * - Cleanly supports progressive streams and separated video+audio MergingMediaSource with custom headers.
 */
public class PlaybackManager {

    public static final int MAX_TRACK_WIDTH = 854;
    public static final int MAX_TRACK_HEIGHT = CappedStreamSelector.MAX_VIDEO_HEIGHT; // 480

    private static volatile PlaybackManager instance;

    private SimpleExoPlayer activePlayer;
    private DatasourceBuilder datasourceBuilder;

    private PlaybackManager() {
    }

    @NonNull
    public static PlaybackManager getInstance() {
        if (instance == null) {
            synchronized (PlaybackManager.class) {
                if (instance == null) {
                    instance = new PlaybackManager();
                }
            }
        }
        return instance;
    }

    /**
     * Acquires the single SimpleExoPlayer instance, releasing any stale instance first to
     * prevent duplicate decoders on low-memory Android 4.4.2 hardware.
     */
    @NonNull
    public synchronized SimpleExoPlayer acquirePlayer(@NonNull Context context) {
        if (activePlayer != null) {
            Logger.i(this, "Releasing previous SimpleExoPlayer before acquiring a new instance");
            releaseInternal();
        }
        Context appContext = context.getApplicationContext();

        DefaultBandwidthMeter bandwidthMeter = new DefaultBandwidthMeter();
        TrackSelection.Factory videoTrackSelectionFactory = new AdaptiveTrackSelection.Factory();
        DefaultTrackSelector trackSelector = new DefaultTrackSelector(videoTrackSelectionFactory);
        trackSelector.setParameters(
                trackSelector.buildUponParameters()
                        .setMaxVideoSize(MAX_TRACK_WIDTH, MAX_TRACK_HEIGHT)
                        .setExceedVideoConstraintsIfNecessary(false)
        );

        DefaultRenderersFactory renderersFactory = new DefaultRenderersFactory(appContext);
        activePlayer = ExoPlayerFactory.newSimpleInstance(
                appContext,
                renderersFactory,
                trackSelector,
                new DefaultLoadControl(),
                null,
                bandwidthMeter);
        activePlayer.setPlayWhenReady(true);
        activePlayer.setVideoScalingMode(C.VIDEO_SCALING_MODE_SCALE_TO_FIT_WITH_CROPPING);

        datasourceBuilder = new DatasourceBuilder(appContext, activePlayer);
        return activePlayer;
    }

    @Nullable
    public synchronized SimpleExoPlayer getActivePlayer() {
        return activePlayer;
    }

    /**
     * Prepares playback for a strictly 480p-capped SelectedPlayback (progressive or merged A/V).
     */
    public synchronized void prepare(@NonNull CappedStreamSelector.SelectedPlayback selectedPlayback) {
        if (activePlayer == null || datasourceBuilder == null) {
            throw new IllegalStateException("acquirePlayer() must be called before prepare()");
        }
        if (selectedPlayback.getResolvedHeight() <= 0 || selectedPlayback.getResolvedHeight() > MAX_TRACK_HEIGHT) {
            throw new IllegalArgumentException("Refusing to play stream exceeding 480p cap: "
                    + selectedPlayback.getResolvedHeight());
        }

        Uri videoUri = Uri.parse(selectedPlayback.getVideoSource().getUrl());
        String audioUrl = selectedPlayback.getEffectiveAudioUrl();
        Uri audioUri = (audioUrl != null && !audioUrl.trim().isEmpty()) ? Uri.parse(audioUrl) : null;

        Object rawInfo = selectedPlayback.getStreamInfo().getRawPlatformInfo();
        StreamInfo newPipeStreamInfo = (rawInfo instanceof StreamInfo) ? (StreamInfo) rawInfo : null;
        Map<String, String> headers = selectedPlayback.getMergedHeaders();

        Logger.i(this, "Preparing playback: height=%dp, mergedAudio=%s, headers=%d",
                selectedPlayback.getResolvedHeight(), audioUri != null, headers.size());
        datasourceBuilder.play(videoUri, audioUri, newPipeStreamInfo, headers);
    }

    /**
     * Releases the active player if it matches the caller's reference.
     */
    public synchronized void releaseIfCurrent(@Nullable SimpleExoPlayer callerPlayer) {
        if (callerPlayer != null && callerPlayer == activePlayer) {
            releaseInternal();
        }
    }

    /**
     * Unconditionally releases the active ExoPlayer instance and clears references.
     */
    public synchronized void release() {
        releaseInternal();
    }

    private void releaseInternal() {
        if (activePlayer != null) {
            try {
                activePlayer.stop();
                activePlayer.release();
            } catch (Exception e) {
                Logger.e(this, "Error releasing SimpleExoPlayer: " + e.getMessage(), e);
            }
            activePlayer = null;
        }
        datasourceBuilder = null;
    }
}
