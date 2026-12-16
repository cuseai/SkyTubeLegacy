package free.rm.skytube.engine.manager;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

import free.rm.skytube.businessobjects.YouTube.VideoStream.VideoQuality;
import free.rm.skytube.engine.api.EngineResult;
import free.rm.skytube.engine.api.EngineType;
import free.rm.skytube.engine.api.PageToken;
import free.rm.skytube.engine.api.PagedVideos;
import free.rm.skytube.engine.api.PlaybackSource;
import free.rm.skytube.engine.api.StreamDeliveryType;
import free.rm.skytube.engine.api.UnifiedStreamInfo;
import free.rm.skytube.engine.api.VideoDetails;
import free.rm.skytube.engine.api.VideoEngine;
import free.rm.skytube.engine.api.VideoInfo;
import free.rm.skytube.engine.policy.CappedStreamSelector;

public class VideoEngineManagerTest {

    @Test
    void testPrimarySuccessDoesNotInvokeFallback() {
        FakeEngine primary = new FakeEngine(EngineType.NEWPIPE, true);
        primary.streamResult = EngineResult.success(streamWithHeight(480, EngineType.NEWPIPE), EngineType.NEWPIPE);

        FakeEngine fallback = new FakeEngine(EngineType.SMARTTUBE, true);
        fallback.streamResult = EngineResult.success(streamWithHeight(360, EngineType.SMARTTUBE), EngineType.SMARTTUBE);

        VideoEngineManager manager = new VideoEngineManager(Arrays.asList(primary, fallback));
        EngineResult<UnifiedStreamInfo> result = manager.getStreamInfo("abc");

        Assertions.assertTrue(result.isSuccess());
        Assertions.assertEquals(EngineType.NEWPIPE, result.getSourceEngine());
        Assertions.assertEquals(1, primary.streamCalls);
        Assertions.assertEquals(0, fallback.streamCalls);
    }

    @Test
    void testFailoverTriggersOnNetworkParseRestrictedAndUnsupportedErrors() {
        EngineResult.Status[] recoverableStatuses = {
                EngineResult.Status.NETWORK_ERROR,
                EngineResult.Status.PARSE_ERROR,
                EngineResult.Status.RESTRICTED,
                EngineResult.Status.UNSUPPORTED
        };

        for (EngineResult.Status status : recoverableStatuses) {
            FakeEngine primary = new FakeEngine(EngineType.NEWPIPE, true);
            primary.streamResult = EngineResult.failure(status, "primary failed: " + status, null, EngineType.NEWPIPE);

            FakeEngine fallback = new FakeEngine(EngineType.SMARTTUBE, true);
            fallback.streamResult = EngineResult.success(streamWithHeight(360, EngineType.SMARTTUBE), EngineType.SMARTTUBE);

            VideoEngineManager manager = new VideoEngineManager(Arrays.asList(primary, fallback));
            EngineResult<UnifiedStreamInfo> result = manager.getStreamInfo("abc");

            Assertions.assertTrue(result.isSuccess(), "Expected failover on " + status);
            Assertions.assertEquals(EngineType.SMARTTUBE, result.getSourceEngine());
            Assertions.assertEquals(1, primary.streamCalls);
            Assertions.assertEquals(1, fallback.streamCalls);
        }
    }

    @Test
    void testNoBlindFailoverOnNotFound() {
        FakeEngine primary = new FakeEngine(EngineType.NEWPIPE, true);
        primary.streamResult = EngineResult.notFound("Video deleted", null, EngineType.NEWPIPE);

        FakeEngine fallback = new FakeEngine(EngineType.SMARTTUBE, true);
        fallback.streamResult = EngineResult.success(streamWithHeight(480, EngineType.SMARTTUBE), EngineType.SMARTTUBE);

        VideoEngineManager manager = new VideoEngineManager(Arrays.asList(primary, fallback));
        EngineResult<UnifiedStreamInfo> result = manager.getStreamInfo("deleted_vid");

        Assertions.assertFalse(result.isSuccess());
        Assertions.assertEquals(EngineResult.Status.NOT_FOUND, result.getStatus());
        Assertions.assertEquals(1, primary.streamCalls);
        Assertions.assertEquals(0, fallback.streamCalls);
    }

    @Test
    void testCircuitBreakerTripsAfterThresholdAndRecoversAfterCooldown() {
        AtomicLong nowMs = new AtomicLong(1000L);
        FakeEngine primary = new FakeEngine(EngineType.NEWPIPE, true);
        primary.streamResult = EngineResult.parseError("extractor broken", null, EngineType.NEWPIPE);

        FakeEngine fallback = new FakeEngine(EngineType.SMARTTUBE, true);
        fallback.streamResult = EngineResult.success(streamWithHeight(480, EngineType.SMARTTUBE), EngineType.SMARTTUBE);

        VideoEngineManager manager = new VideoEngineManager(
                Arrays.asList(primary, fallback),
                2,       // threshold = 2 consecutive PARSE_ERRORs
                60_000L, // cooldown = 60s
                nowMs::get);

        // First two calls hit primary and fail over to fallback
        Assertions.assertTrue(manager.getStreamInfo("v1").isSuccess());
        Assertions.assertFalse(manager.isCircuitOpen(EngineType.NEWPIPE));
        Assertions.assertTrue(manager.getStreamInfo("v2").isSuccess());
        Assertions.assertTrue(manager.isCircuitOpen(EngineType.NEWPIPE));
        Assertions.assertEquals(2, primary.streamCalls);

        // Third call while circuit is open skips primary completely
        Assertions.assertTrue(manager.getStreamInfo("v3").isSuccess());
        Assertions.assertEquals(2, primary.streamCalls);
        Assertions.assertEquals(3, fallback.streamCalls);

        // Advance clock past cooldown and restore primary
        nowMs.addAndGet(61_000L);
        primary.streamResult = EngineResult.success(streamWithHeight(480, EngineType.NEWPIPE), EngineType.NEWPIPE);

        Assertions.assertFalse(manager.isCircuitOpen(EngineType.NEWPIPE));
        EngineResult<UnifiedStreamInfo> recovered = manager.getStreamInfo("v4");
        Assertions.assertTrue(recovered.isSuccess());
        Assertions.assertEquals(EngineType.NEWPIPE, recovered.getSourceEngine());
        Assertions.assertEquals(3, primary.streamCalls);
    }

    @Test
    void testPageTokenRoutesStrictlyToOriginatingEngine() {
        FakeEngine primary = new FakeEngine(EngineType.NEWPIPE, true);
        FakeEngine fallback = new FakeEngine(EngineType.SMARTTUBE, true);

        PagedVideos smartPage2 = new PagedVideos(
                Collections.singletonList(new VideoInfo("id2", "Title2", "Ch", "c1", 60, 10, null, false, null, false, EngineType.SMARTTUBE)),
                null, false, EngineType.SMARTTUBE);
        fallback.searchResult = EngineResult.success(smartPage2, EngineType.SMARTTUBE);

        VideoEngineManager manager = new VideoEngineManager(Arrays.asList(primary, fallback));
        PageToken smartToken = new PageToken(EngineType.SMARTTUBE, "next_cursor_2");

        EngineResult<PagedVideos> res = manager.searchVideos("karaoke", smartToken);
        Assertions.assertTrue(res.isSuccess());
        Assertions.assertEquals(EngineType.SMARTTUBE, res.getSourceEngine());
        Assertions.assertEquals(0, primary.searchCalls);
        Assertions.assertEquals(1, fallback.searchCalls);
    }

    @Test
    void testResolvePlayableStreamFailsOverWhenPrimaryOnlyHas720pAndEnforces480pCap() {
        FakeEngine primary = new FakeEngine(EngineType.NEWPIPE, true);
        primary.streamResult = EngineResult.success(streamWithHeight(720, EngineType.NEWPIPE), EngineType.NEWPIPE);

        FakeEngine fallback = new FakeEngine(EngineType.SMARTTUBE, true);
        fallback.streamResult = EngineResult.success(streamWithHeight(360, EngineType.SMARTTUBE), EngineType.SMARTTUBE);

        VideoEngineManager manager = new VideoEngineManager(Arrays.asList(primary, fallback));
        EngineResult<CappedStreamSelector.SelectedPlayback> res =
                manager.resolvePlayableStream("v_hd", 480, 144, VideoQuality.BEST_QUALITY, true);

        Assertions.assertTrue(res.isSuccess());
        Assertions.assertEquals(360, res.getData().getResolvedHeight());
        Assertions.assertEquals(EngineType.SMARTTUBE, res.getSourceEngine());

        // If fallback also only has 1080p, must fail explicitly with UNSUPPORTED (never return >= 720p)
        fallback.streamResult = EngineResult.success(streamWithHeight(1080, EngineType.SMARTTUBE), EngineType.SMARTTUBE);
        EngineResult<CappedStreamSelector.SelectedPlayback> bothHd =
                manager.resolvePlayableStream("v_hd_only", 480, 144, VideoQuality.BEST_QUALITY, true);
        Assertions.assertFalse(bothHd.isSuccess());
        Assertions.assertEquals(EngineResult.Status.UNSUPPORTED, bothHd.getStatus());
    }

    private static UnifiedStreamInfo streamWithHeight(int height, EngineType engine) {
        PlaybackSource src = new PlaybackSource(
                "https://v/" + engine.name() + "/" + height,
                null,
                height * 16 / 9,
                height,
                30,
                500000,
                "avc1",
                "MPEG_4",
                StreamDeliveryType.PROGRESSIVE,
                false,
                Collections.emptyMap(),
                height + "p");
        return new UnifiedStreamInfo(
                "vid", "title", 120, false,
                Collections.singletonList(src),
                Collections.emptyList(),
                null,
                Collections.emptyMap(),
                engine,
                null);
    }

    private static final class FakeEngine implements VideoEngine {
        private final EngineType type;
        private final boolean available;
        int searchCalls = 0;
        int streamCalls = 0;
        EngineResult<PagedVideos> searchResult;
        EngineResult<UnifiedStreamInfo> streamResult;

        FakeEngine(EngineType type, boolean available) {
            this.type = type;
            this.available = available;
        }

        @NonNull
        @Override
        public EngineType getEngineType() {
            return type;
        }

        @Override
        public boolean isAvailable() {
            return available;
        }

        @NonNull
        @Override
        public EngineResult<PagedVideos> searchVideos(@NonNull String query, @Nullable PageToken pageToken) {
            searchCalls++;
            return searchResult != null ? searchResult : EngineResult.unsupported("unset", type);
        }

        @NonNull
        @Override
        public EngineResult<PagedVideos> getTrending(@Nullable PageToken pageToken) {
            return EngineResult.unsupported("unset", type);
        }

        @NonNull
        @Override
        public EngineResult<VideoDetails> getVideoDetails(@NonNull String videoId) {
            return EngineResult.unsupported("unset", type);
        }

        @NonNull
        @Override
        public EngineResult<UnifiedStreamInfo> getStreamInfo(@NonNull String videoId) {
            streamCalls++;
            return streamResult != null ? streamResult : EngineResult.unsupported("unset", type);
        }

        @NonNull
        @Override
        public List<Integer> getSupportedResolutions(@NonNull UnifiedStreamInfo streamInfo) {
            return CappedStreamSelector.getAvailableHeights(streamInfo, true);
        }
    }
}
