package free.rm.skytube.engine.smarttube;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Collections;
import java.util.List;

import free.rm.skytube.engine.api.EngineResult;
import free.rm.skytube.engine.api.EngineType;
import free.rm.skytube.engine.api.PageToken;
import free.rm.skytube.engine.api.PagedVideos;
import free.rm.skytube.engine.api.UnifiedStreamInfo;
import free.rm.skytube.engine.api.VideoDetails;
import free.rm.skytube.engine.api.VideoEngine;
import free.rm.skytube.engine.policy.CappedStreamSelector;

/**
 * Step 1 placeholder adapter for the future SmartTube extraction module.
 * Zero SmartTube source code or dependencies are bundled in Step 1.
 */
public class SmartTubeEngineAdapter implements VideoEngine {

    private static final String NOT_INTEGRATED_MSG =
            "SmartTube engine module is not yet integrated (Step 1 stub)";

    @NonNull
    @Override
    public EngineType getEngineType() {
        return EngineType.SMARTTUBE;
    }

    @Override
    public boolean isAvailable() {
        return false;
    }

    @NonNull
    @Override
    public EngineResult<PagedVideos> searchVideos(@NonNull String query, @Nullable PageToken pageToken) {
        return EngineResult.unsupported(NOT_INTEGRATED_MSG, EngineType.SMARTTUBE);
    }

    @NonNull
    @Override
    public EngineResult<PagedVideos> getTrending(@Nullable PageToken pageToken) {
        return EngineResult.unsupported(NOT_INTEGRATED_MSG, EngineType.SMARTTUBE);
    }

    @NonNull
    @Override
    public EngineResult<VideoDetails> getVideoDetails(@NonNull String videoId) {
        return EngineResult.unsupported(NOT_INTEGRATED_MSG, EngineType.SMARTTUBE);
    }

    @NonNull
    @Override
    public EngineResult<UnifiedStreamInfo> getStreamInfo(@NonNull String videoId) {
        return EngineResult.unsupported(NOT_INTEGRATED_MSG, EngineType.SMARTTUBE);
    }

    @NonNull
    @Override
    public List<Integer> getSupportedResolutions(@NonNull UnifiedStreamInfo streamInfo) {
        return CappedStreamSelector.getAvailableHeights(streamInfo, true);
    }
}
