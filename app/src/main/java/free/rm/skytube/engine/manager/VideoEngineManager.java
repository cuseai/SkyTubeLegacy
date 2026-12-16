package free.rm.skytube.engine.manager;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import free.rm.skytube.businessobjects.YouTube.VideoStream.VideoQuality;
import free.rm.skytube.engine.api.EngineResult;
import free.rm.skytube.engine.api.EngineType;
import free.rm.skytube.engine.api.PageToken;
import free.rm.skytube.engine.api.PagedVideos;
import free.rm.skytube.engine.api.UnifiedStreamInfo;
import free.rm.skytube.engine.api.VideoDetails;
import free.rm.skytube.engine.api.VideoEngine;
import free.rm.skytube.engine.newpipe.NewPipeEngineAdapter;
import free.rm.skytube.engine.policy.CappedStreamSelector;
import free.rm.skytube.engine.smarttube.SmartTubeEngineAdapter;

/**
 * Coordinates primary and fallback VideoEngine implementations with:
 * - PageToken engine affinity (never mixes pagination tokens across engines)
 * - Error-aware failover (fails over on NETWORK_ERROR/PARSE_ERROR/RESTRICTED/UNSUPPORTED;
 *   never blindly fails over on NOT_FOUND or REQUIRES_AUTHENTICATION)
 * - Per-engine circuit breaker with cooldown window
 * - Unified 480p-capped stream resolution via {@link CappedStreamSelector}
 */
public class VideoEngineManager {

    public interface Clock {
        long currentTimeMillis();
    }

    public static final int DEFAULT_CIRCUIT_BREAKER_THRESHOLD = 3;
    public static final long DEFAULT_CIRCUIT_BREAKER_COOLDOWN_MS = 5 * 60 * 1000L;

    private static volatile VideoEngineManager defaultInstance;

    private final List<VideoEngine> orderedEngines;
    private final Map<EngineType, VideoEngine> engineByType = new EnumMap<>(EngineType.class);
    private final Map<EngineType, CircuitState> circuitStates = new EnumMap<>(EngineType.class);
    private final int circuitBreakerThreshold;
    private final long circuitBreakerCooldownMs;
    private final Clock clock;

    private static final class CircuitState {
        int consecutiveFailures = 0;
        long openUntilMs = 0L;
    }

    public VideoEngineManager(@NonNull List<VideoEngine> engines) {
        this(engines, DEFAULT_CIRCUIT_BREAKER_THRESHOLD, DEFAULT_CIRCUIT_BREAKER_COOLDOWN_MS, System::currentTimeMillis);
    }

    public VideoEngineManager(
            @NonNull List<VideoEngine> engines,
            int circuitBreakerThreshold,
            long circuitBreakerCooldownMs,
            @NonNull Clock clock) {
        this.orderedEngines = Collections.unmodifiableList(new ArrayList<>(engines));
        this.circuitBreakerThreshold = Math.max(1, circuitBreakerThreshold);
        this.circuitBreakerCooldownMs = Math.max(0L, circuitBreakerCooldownMs);
        this.clock = clock;

        for (VideoEngine engine : this.orderedEngines) {
            engineByType.put(engine.getEngineType(), engine);
            circuitStates.put(engine.getEngineType(), new CircuitState());
        }
    }

    @NonNull
    public static VideoEngineManager getDefault() {
        if (defaultInstance == null) {
            synchronized (VideoEngineManager.class) {
                if (defaultInstance == null) {
                    defaultInstance = new VideoEngineManager(Arrays.asList(
                            new NewPipeEngineAdapter(),
                            new SmartTubeEngineAdapter()
                    ));
                }
            }
        }
        return defaultInstance;
    }

    @NonNull
    public List<VideoEngine> getRegisteredEngines() {
        return orderedEngines;
    }

    public synchronized boolean isCircuitOpen(@NonNull EngineType engineType) {
        CircuitState state = circuitStates.get(engineType);
        if (state == null || state.openUntilMs <= 0L) {
            return false;
        }
        long now = clock.currentTimeMillis();
        if (now >= state.openUntilMs) {
            state.openUntilMs = 0L;
            state.consecutiveFailures = 0;
            return false;
        }
        return true;
    }

    public synchronized void resetCircuit(@NonNull EngineType engineType) {
        CircuitState state = circuitStates.get(engineType);
        if (state != null) {
            state.consecutiveFailures = 0;
            state.openUntilMs = 0L;
        }
    }

    private synchronized void recordOutcome(@NonNull EngineType engineType, @NonNull EngineResult<?> result) {
        CircuitState state = circuitStates.get(engineType);
        if (state == null) {
            return;
        }
        if (result.isSuccess()) {
            state.consecutiveFailures = 0;
            state.openUntilMs = 0L;
        } else if (result.countsTowardCircuitBreaker()) {
            state.consecutiveFailures++;
            if (state.consecutiveFailures >= circuitBreakerThreshold) {
                state.openUntilMs = clock.currentTimeMillis() + circuitBreakerCooldownMs;
            }
        }
    }

    @NonNull
    public EngineResult<PagedVideos> searchVideos(@NonNull String query, @Nullable PageToken pageToken) {
        if (pageToken != null) {
            return executeWithTokenAffinity(pageToken, engine -> engine.searchVideos(query, pageToken));
        }
        return executeWithFailover(engine -> engine.searchVideos(query, null));
    }

    @NonNull
    public EngineResult<PagedVideos> getTrending(@Nullable PageToken pageToken) {
        if (pageToken != null) {
            return executeWithTokenAffinity(pageToken, engine -> engine.getTrending(pageToken));
        }
        return executeWithFailover(engine -> engine.getTrending(null));
    }

    @NonNull
    public EngineResult<VideoDetails> getVideoDetails(@NonNull String videoId) {
        return executeWithFailover(engine -> engine.getVideoDetails(videoId));
    }

    @NonNull
    public EngineResult<UnifiedStreamInfo> getStreamInfo(@NonNull String videoId) {
        return executeWithFailover(engine -> engine.getStreamInfo(videoId));
    }

    /**
     * Fetches stream metadata and selects a strictly <= 480p playable stream,
     * failing over to secondary engines if primary fails recoverably or has no <= 480p stream.
     */
    @NonNull
    public EngineResult<CappedStreamSelector.SelectedPlayback> resolvePlayableStream(
            @NonNull String videoId,
            int preferredMaxHeight,
            int preferredMinHeight,
            @NonNull VideoQuality quality,
            boolean allowVideoOnly) {
        return executeWithFailover(engine -> {
            EngineResult<UnifiedStreamInfo> streamResult = engine.getStreamInfo(videoId);
            if (!streamResult.isSuccess()) {
                return EngineResult.failure(
                        streamResult.getStatus(),
                        streamResult.getErrorMessage(),
                        streamResult.getCause(),
                        engine.getEngineType());
            }
            return CappedStreamSelector.selectBestStream(
                    streamResult.getData(),
                    preferredMaxHeight,
                    preferredMinHeight,
                    quality,
                    allowVideoOnly);
        });
    }

    private interface EngineOperation<T> {
        @NonNull
        EngineResult<T> run(@NonNull VideoEngine engine);
    }

    @NonNull
    private <T> EngineResult<T> executeWithTokenAffinity(
            @NonNull PageToken pageToken,
            @NonNull EngineOperation<T> operation) {
        EngineType targetType = pageToken.getEngineType();
        VideoEngine engine = engineByType.get(targetType);
        if (engine == null || !engine.isAvailable()) {
            return EngineResult.unsupported(
                    "Engine " + targetType + " for PageToken is unavailable",
                    targetType);
        }
        EngineResult<T> result = operation.run(engine);
        recordOutcome(targetType, result);
        return result;
    }

    @NonNull
    private <T> EngineResult<T> executeWithFailover(@NonNull EngineOperation<T> operation) {
        List<VideoEngine> available = new ArrayList<>();
        List<VideoEngine> openCircuitFallback = new ArrayList<>();

        for (VideoEngine engine : orderedEngines) {
            if (!engine.isAvailable()) {
                continue;
            }
            if (isCircuitOpen(engine.getEngineType())) {
                openCircuitFallback.add(engine);
            } else {
                available.add(engine);
            }
        }

        // If every available engine's circuit is open, allow a probe on the ordered list rather than deadlocking
        if (available.isEmpty()) {
            available.addAll(openCircuitFallback);
        }

        if (available.isEmpty()) {
            return EngineResult.unsupported("No available video engines registered", null);
        }

        EngineResult<T> lastFailure = null;
        for (VideoEngine engine : available) {
            EngineResult<T> result = operation.run(engine);
            recordOutcome(engine.getEngineType(), result);

            if (result.isSuccess()) {
                return result;
            }

            lastFailure = result;
            if (!result.isRecoverableForFailover()) {
                // e.g. NOT_FOUND or REQUIRES_AUTHENTICATION: stop immediately, do NOT blindly fail over
                return result;
            }
        }

        return lastFailure != null
                ? lastFailure
                : EngineResult.unsupported("All engines failed without result", null);
    }
}
