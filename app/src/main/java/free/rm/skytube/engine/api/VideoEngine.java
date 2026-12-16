package free.rm.skytube.engine.api;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.List;

/**
 * Unified abstraction interface for YouTube extraction engines (NewPipeExtractor, SmartTube, etc.).
 */
public interface VideoEngine {

    @NonNull
    EngineType getEngineType();

    /**
     * @return true if this engine is compiled in and ready to serve requests.
     */
    boolean isAvailable();

    @NonNull
    EngineResult<PagedVideos> searchVideos(@NonNull String query, @Nullable PageToken pageToken);

    @NonNull
    EngineResult<PagedVideos> getTrending(@Nullable PageToken pageToken);

    @NonNull
    EngineResult<VideoDetails> getVideoDetails(@NonNull String videoId);

    @NonNull
    EngineResult<UnifiedStreamInfo> getStreamInfo(@NonNull String videoId);

    /**
     * Returns available video heights (in pixels) for the given stream bundle,
     * filtered to the global hard 480p ceiling.
     */
    @NonNull
    List<Integer> getSupportedResolutions(@NonNull UnifiedStreamInfo streamInfo);
}
