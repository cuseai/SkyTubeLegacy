package free.rm.skytube.engine.policy;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import free.rm.skytube.businessobjects.YouTube.VideoStream.VideoQuality;
import free.rm.skytube.engine.api.AudioTrackInfo;
import free.rm.skytube.engine.api.EngineResult;
import free.rm.skytube.engine.api.EngineType;
import free.rm.skytube.engine.api.PlaybackSource;
import free.rm.skytube.engine.api.StreamDeliveryType;
import free.rm.skytube.engine.api.UnifiedStreamInfo;

public class CappedStreamSelectorTest {

    @Test
    void testSelects480pCapWhenHigherResolutionsExist() {
        UnifiedStreamInfo info = streamInfo(
                Arrays.asList(
                        progressive("https://v/240", 426, 240, "avc1.4d4015", "MPEG_4"),
                        progressive("https://v/360", 640, 360, "avc1.4d401e", "MPEG_4"),
                        progressive("https://v/480", 854, 480, "avc1.4d401f", "MPEG_4"),
                        progressive("https://v/720", 1280, 720, "avc1.64001f", "MPEG_4"),
                        progressive("https://v/1080", 1920, 1080, "avc1.640028", "MPEG_4")),
                Collections.emptyList());

        EngineResult<CappedStreamSelector.SelectedPlayback> res =
                CappedStreamSelector.selectBestStream(info, 1080, 144, VideoQuality.BEST_QUALITY, true);

        Assertions.assertTrue(res.isSuccess());
        Assertions.assertEquals(480, res.getData().getResolvedHeight());
        Assertions.assertEquals("https://v/480", res.getData().getVideoSource().getUrl());
    }

    @Test
    void testFallsBackToLowerResolutionWhen480pAbsent() {
        UnifiedStreamInfo only360And720 = streamInfo(
                Arrays.asList(
                        progressive("https://v/144", 256, 144, "avc1", "MPEG_4"),
                        progressive("https://v/360", 640, 360, "avc1", "MPEG_4"),
                        progressive("https://v/720", 1280, 720, "avc1", "MPEG_4")),
                Collections.emptyList());

        EngineResult<CappedStreamSelector.SelectedPlayback> res360 =
                CappedStreamSelector.selectBestStream(only360And720, 480, 480, VideoQuality.BEST_QUALITY, true);
        Assertions.assertTrue(res360.isSuccess());
        Assertions.assertEquals(360, res360.getData().getResolvedHeight());

        UnifiedStreamInfo only240And1080 = streamInfo(
                Arrays.asList(
                        progressive("https://v/240", 426, 240, "avc1", "MPEG_4"),
                        progressive("https://v/1080", 1920, 1080, "avc1", "MPEG_4")),
                Collections.emptyList());

        EngineResult<CappedStreamSelector.SelectedPlayback> res240 =
                CappedStreamSelector.selectBestStream(only240And1080);
        Assertions.assertTrue(res240.isSuccess());
        Assertions.assertEquals(240, res240.getData().getResolvedHeight());
    }

    @Test
    void testExplicitlyFailsWhenNoCompliantStreamExistsNeverFallsBackTo720pPlus() {
        UnifiedStreamInfo onlyHd = streamInfo(
                Arrays.asList(
                        progressive("https://v/720", 1280, 720, "avc1", "MPEG_4"),
                        progressive("https://v/1080", 1920, 1080, "avc1", "MPEG_4"),
                        progressive("https://v/1440", 2560, 1440, "vp9", "WEBM")),
                Collections.singletonList(aacAudio("https://a/128", 128000)));

        EngineResult<CappedStreamSelector.SelectedPlayback> res =
                CappedStreamSelector.selectBestStream(onlyHd);

        Assertions.assertFalse(res.isSuccess());
        Assertions.assertEquals(EngineResult.Status.UNSUPPORTED, res.getStatus());
        Assertions.assertNull(res.getData());
    }

    @Test
    void testRejectsForged480pLabelWhenActualHeightExceeds480() {
        PlaybackSource forged = new PlaybackSource(
                "https://v/forged",
                null,
                1280,
                720, // real height exceeds 480!
                30,
                1500000,
                "avc1",
                "MPEG_4",
                StreamDeliveryType.PROGRESSIVE,
                false,
                Collections.emptyMap(),
                "480p"); // forged label!

        UnifiedStreamInfo info = streamInfo(Collections.singletonList(forged), Collections.emptyList());
        EngineResult<CappedStreamSelector.SelectedPlayback> res = CappedStreamSelector.selectBestStream(info);

        Assertions.assertFalse(res.isSuccess());
        Assertions.assertEquals(EngineResult.Status.UNSUPPORTED, res.getStatus());
    }

    @Test
    void testSeparatedVideoOnlyAndAudioMergingAt480p() {
        UnifiedStreamInfo info = streamInfo(
                Arrays.asList(
                        progressive("https://v/360", 640, 360, "avc1", "MPEG_4"),
                        separated("https://v/480-vo", 854, 480, "avc1.4d401f", "MPEG_4"),
                        separated("https://v/720-vo", 1280, 720, "avc1.64001f", "MPEG_4")),
                Arrays.asList(
                        new AudioTrackInfo("https://a/opus", "audio/webm", "opus", 160000, "en", true, Collections.emptyMap()),
                        aacAudio("https://a/m4a", 128000)));

        EngineResult<CappedStreamSelector.SelectedPlayback> res =
                CappedStreamSelector.selectBestStream(info, 480, 144, VideoQuality.BEST_QUALITY, true);

        Assertions.assertTrue(res.isSuccess());
        Assertions.assertEquals(480, res.getData().getResolvedHeight());
        Assertions.assertTrue(res.getData().requiresAudioMerge());
        Assertions.assertEquals("https://v/480-vo", res.getData().getVideoSource().getUrl());
        // Prefers AAC/M4A hardware-decoded audio over Opus/WebM on Android 4.4.2
        Assertions.assertEquals("https://a/m4a", res.getData().getEffectiveAudioUrl());
    }

    @Test
    void testSeparatedVideoOnlyWithoutAudioFallsBackToCompliantProgressiveOrFails() {
        UnifiedStreamInfo withProgressiveFallback = streamInfo(
                Arrays.asList(
                        progressive("https://v/360", 640, 360, "avc1", "MPEG_4"),
                        separated("https://v/480-vo", 854, 480, "avc1", "MPEG_4")),
                Collections.emptyList());

        EngineResult<CappedStreamSelector.SelectedPlayback> res =
                CappedStreamSelector.selectBestStream(withProgressiveFallback);
        Assertions.assertTrue(res.isSuccess());
        Assertions.assertEquals(360, res.getData().getResolvedHeight());
        Assertions.assertFalse(res.getData().requiresAudioMerge());

        UnifiedStreamInfo onlySeparatedNoAudio = streamInfo(
                Collections.singletonList(separated("https://v/480-vo", 854, 480, "avc1", "MPEG_4")),
                Collections.emptyList());

        EngineResult<CappedStreamSelector.SelectedPlayback> failRes =
                CappedStreamSelector.selectBestStream(onlySeparatedNoAudio);
        Assertions.assertFalse(failRes.isSuccess());
        Assertions.assertEquals(EngineResult.Status.UNSUPPORTED, failRes.getStatus());
    }

    @Test
    void testPrioritizesH264Mp4OverVp9WebmAndMuxedOverSeparatedAtEqualResolution() {
        UnifiedStreamInfo info = streamInfo(
                Arrays.asList(
                        progressive("https://v/480-vp9", 854, 480, "vp09.00.21", "WEBM"),
                        separated("https://v/480-h264-sep", 854, 480, "avc1.4d401f", "MPEG_4"),
                        progressive("https://v/480-h264-muxed", 854, 480, "avc1.4d401f", "MPEG_4")),
                Collections.singletonList(aacAudio("https://a/m4a", 128000)));

        EngineResult<CappedStreamSelector.SelectedPlayback> res = CappedStreamSelector.selectBestStream(info);
        Assertions.assertTrue(res.isSuccess());
        Assertions.assertEquals("https://v/480-h264-muxed", res.getData().getVideoSource().getUrl());
    }

    @Test
    void testGetAvailableHeightsStrictlyCappedAndSortedDescending() {
        UnifiedStreamInfo info = streamInfo(
                Arrays.asList(
                        progressive("https://v/144", 256, 144, "avc1", "MPEG_4"),
                        progressive("https://v/360", 640, 360, "avc1", "MPEG_4"),
                        separated("https://v/480", 854, 480, "avc1", "MPEG_4"),
                        progressive("https://v/720", 1280, 720, "avc1", "MPEG_4"),
                        progressive("https://v/1080", 1920, 1080, "avc1", "MPEG_4")),
                Collections.singletonList(aacAudio("https://a/m4a", 128000)));

        List<Integer> heights = CappedStreamSelector.getAvailableHeights(info, true);
        Assertions.assertEquals(Arrays.asList(480, 360, 144), heights);
    }

    private static UnifiedStreamInfo streamInfo(List<PlaybackSource> videos, List<AudioTrackInfo> audios) {
        return new UnifiedStreamInfo(
                "vid123", "Sample", 120, false,
                videos, audios, null, Collections.emptyMap(), EngineType.NEWPIPE, null);
    }

    private static PlaybackSource progressive(String url, int width, int height, String codec, String container) {
        return new PlaybackSource(
                url, null, width, height, 30, 500000, codec, container,
                StreamDeliveryType.PROGRESSIVE, false, Collections.emptyMap(), height + "p");
    }

    private static PlaybackSource separated(String url, int width, int height, String codec, String container) {
        return new PlaybackSource(
                url, null, width, height, 30, 500000, codec, container,
                StreamDeliveryType.SEPARATED_AV, true, Collections.emptyMap(), height + "p");
    }

    private static AudioTrackInfo aacAudio(String url, int bitrate) {
        return new AudioTrackInfo(url, "audio/mp4", "mp4a.40.2", bitrate, "en", true, Collections.emptyMap());
    }
}
