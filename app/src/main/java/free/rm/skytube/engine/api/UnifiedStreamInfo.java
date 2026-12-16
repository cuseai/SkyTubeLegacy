package free.rm.skytube.engine.api;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Engine-agnostic stream bundle extracted for a single video.
 */
public final class UnifiedStreamInfo {
    private final String videoId;
    private final String title;
    private final long durationSeconds;
    private final boolean live;
    private final List<PlaybackSource> videoSources;
    private final List<AudioTrackInfo> audioTracks;
    private final ManifestInfo manifestInfo;
    private final Map<String, String> defaultHeaders;
    private final EngineType sourceEngine;
    private final Object rawPlatformInfo;

    public UnifiedStreamInfo(
            @NonNull String videoId,
            @Nullable String title,
            long durationSeconds,
            boolean live,
            @NonNull List<PlaybackSource> videoSources,
            @NonNull List<AudioTrackInfo> audioTracks,
            @Nullable ManifestInfo manifestInfo,
            @Nullable Map<String, String> defaultHeaders,
            @NonNull EngineType sourceEngine,
            @Nullable Object rawPlatformInfo) {
        this.videoId = videoId;
        this.title = title;
        this.durationSeconds = durationSeconds;
        this.live = live;
        this.videoSources = Collections.unmodifiableList(new ArrayList<>(videoSources));
        this.audioTracks = Collections.unmodifiableList(new ArrayList<>(audioTracks));
        this.manifestInfo = manifestInfo;
        this.defaultHeaders = defaultHeaders != null
                ? Collections.unmodifiableMap(new HashMap<>(defaultHeaders))
                : Collections.emptyMap();
        this.sourceEngine = sourceEngine;
        this.rawPlatformInfo = rawPlatformInfo;
    }

    @NonNull
    public String getVideoId() {
        return videoId;
    }

    @Nullable
    public String getTitle() {
        return title;
    }

    public long getDurationSeconds() {
        return durationSeconds;
    }

    public boolean isLive() {
        return live;
    }

    @NonNull
    public List<PlaybackSource> getVideoSources() {
        return videoSources;
    }

    @NonNull
    public List<AudioTrackInfo> getAudioTracks() {
        return audioTracks;
    }

    @Nullable
    public ManifestInfo getManifestInfo() {
        return manifestInfo;
    }

    @NonNull
    public Map<String, String> getDefaultHeaders() {
        return defaultHeaders;
    }

    @NonNull
    public EngineType getSourceEngine() {
        return sourceEngine;
    }

    @Nullable
    public Object getRawPlatformInfo() {
        return rawPlatformInfo;
    }
}
