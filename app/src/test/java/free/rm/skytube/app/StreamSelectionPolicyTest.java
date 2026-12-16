package free.rm.skytube.app;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.schabi.newpipe.extractor.MediaFormat;
import org.schabi.newpipe.extractor.stream.AudioStream;
import org.schabi.newpipe.extractor.stream.DeliveryMethod;
import org.schabi.newpipe.extractor.stream.StreamInfo;
import org.schabi.newpipe.extractor.stream.StreamType;
import org.schabi.newpipe.extractor.stream.VideoStream;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import free.rm.skytube.businessobjects.YouTube.VideoStream.VideoQuality;
import free.rm.skytube.businessobjects.YouTube.VideoStream.VideoResolution;

public class StreamSelectionPolicyTest {

    @Test
    void testHard480pCeilingCapsBestQualitySelection() {
        StreamSelectionPolicy policy = new StreamSelectionPolicy(false, VideoResolution.RES_1080P, VideoResolution.RES_144P, VideoQuality.BEST_QUALITY);
        test(policy, "480P", "144P", "240P", "360P", "480P", "720P", "1080P", "1440P");
        test(policy, "360P", "144P", "240P", "360P", "720P", "1080P");
        test(policy, "240P", "144P", "240P", "720P");
        test(policy, "144P", "144P", "1080P");
    }

    @Test
    void testRejectsAllStreamsWhenOnly720pAndAboveExist() {
        StreamSelectionPolicy policy = new StreamSelectionPolicy(false, VideoResolution.RES_480P, VideoResolution.RES_144P, VideoQuality.BEST_QUALITY);
        test(policy, null, "720P", "1080P", "1440P", "2160P");

        StreamSelectionPolicy requested720p = policy.withResolution(VideoResolution.RES_720P);
        test(requested720p, null, "360P", "480P", "720P", "1080P");
    }

    @Test
    void testLeastNetworkUsageSelectionWithin480pCap() {
        StreamSelectionPolicy policy = new StreamSelectionPolicy(false, VideoResolution.RES_1080P, VideoResolution.RES_240P, VideoQuality.LEAST_BANDWIDTH);
        test(policy, "240P", "144P", "240P", "360P", "480P", "720P", "1080P");
        test(policy, "360P", "360P", "480P", "720P");
        test(policy, "480P", "480P", "720P", "1080P");
        test(policy, null, "720P", "1080P");
    }

    @Test
    void testHardwareFriendlyFormatPriorityPrefersMpeg4Over3gpAndWebm() {
        StreamSelectionPolicy bestPolicy = new StreamSelectionPolicy(false, VideoResolution.RES_480P, VideoResolution.RES_144P, VideoQuality.BEST_QUALITY);
        test(bestPolicy, MediaFormat.MPEG_4, MediaFormat.v3GPP, MediaFormat.MPEG_4);
        test(bestPolicy, MediaFormat.MPEG_4, MediaFormat.v3GPP, MediaFormat.WEBM, MediaFormat.MPEG_4);
        test(bestPolicy, MediaFormat.v3GPP, MediaFormat.WEBM, MediaFormat.v3GPP);
        test(bestPolicy, MediaFormat.MPEG_4, MediaFormat.VTT, MediaFormat.MPEG_4);

        StreamSelectionPolicy leastPolicy = new StreamSelectionPolicy(false, VideoResolution.RES_480P, VideoResolution.RES_144P, VideoQuality.LEAST_BANDWIDTH);
        test(leastPolicy, MediaFormat.MPEG_4, MediaFormat.v3GPP, MediaFormat.WEBM, MediaFormat.MPEG_4);
    }

    @Test
    void testVideoOnlyMergingWithAudioRespects480pCap() {
        StreamSelectionPolicy policy = new StreamSelectionPolicy(true, VideoResolution.RES_480P, VideoResolution.RES_144P, VideoQuality.BEST_QUALITY);
        StreamInfo info = streamInfo(
                Collections.singletonList(videoStream("360P", MediaFormat.MPEG_4, true, false)),
                Arrays.asList(
                        videoStream("480P", MediaFormat.MPEG_4, true, true),
                        videoStream("720P", MediaFormat.MPEG_4, true, true)
                ),
                Collections.singletonList(audioStream("audio-m4a", MediaFormat.M4A, 128)));

        StreamSelectionPolicy.StreamSelection selection = policy.select(info);
        Assertions.assertNotNull(selection);
        Assertions.assertEquals(VideoResolution.RES_480P, selection.getResolution());
        Assertions.assertTrue(selection.getVideoStream().isVideoOnly());
        Assertions.assertNotNull(selection.getAudioStream());
    }

    @Test
    void testVideoOnlyFallsBackToCompliantProgressiveWhenAudioMissing() {
        StreamSelectionPolicy policy = new StreamSelectionPolicy(true, VideoResolution.RES_480P, VideoResolution.RES_144P, VideoQuality.BEST_QUALITY);
        StreamInfo info = streamInfo(
                Collections.singletonList(videoStream("360P", MediaFormat.MPEG_4, true, false)),
                Collections.singletonList(videoStream("480P", MediaFormat.MPEG_4, true, true)),
                Collections.emptyList());

        StreamSelectionPolicy.StreamSelection selection = policy.select(info);
        Assertions.assertNotNull(selection);
        Assertions.assertEquals(VideoResolution.RES_360P, selection.getResolution());
        Assertions.assertFalse(selection.getVideoStream().isVideoOnly());
        Assertions.assertNull(selection.getAudioStream());
    }

    @Test
    void testGetAvailableResolutionsFiltersAbove480pAndSortsDescending() {
        StreamSelectionPolicy policy = policy(false);
        StreamInfo streamInfo = streamInfo(
                videoStream("720P", MediaFormat.WEBM, true),
                videoStream("1080P", MediaFormat.WEBM, true),
                videoStream("480P", MediaFormat.MPEG_4, true),
                videoStream("240P", MediaFormat.MPEG_4, true),
                videoStream("360P", MediaFormat.MPEG_4, true),
                videoStream("360P", MediaFormat.WEBM, true));

        Assertions.assertEquals(
                Arrays.asList(VideoResolution.RES_480P, VideoResolution.RES_360P, VideoResolution.RES_240P),
                policy.getAvailableResolutions(streamInfo));
    }

    @Test
    void testGetAvailableResolutionsSkipsUnsupportedAndNonUrlAndUnknown() {
        StreamSelectionPolicy policy = policy(false);
        StreamInfo streamInfo = streamInfo(
                videoStream("480P", MediaFormat.MPEG_4, true),
                videoStream("360P", MediaFormat.VTT, true),
                videoStream("240P", MediaFormat.MPEG_4, false),
                videoStream("999P", MediaFormat.MPEG_4, true));

        Assertions.assertEquals(
                Collections.singletonList(VideoResolution.RES_480P),
                policy.getAvailableResolutions(streamInfo));
    }

    @Test
    void testGetAvailableResolutionsHandlesVideoOnlyWithAudio() {
        StreamSelectionPolicy disallowVideoOnly = policy(false);
        StreamSelectionPolicy allowVideoOnly = policy(true);

        StreamInfo info = streamInfo(
                Collections.singletonList(videoStream("360P", MediaFormat.MPEG_4, true, false)),
                Arrays.asList(
                        videoStream("480P", MediaFormat.MPEG_4, true, true),
                        videoStream("1080P", MediaFormat.MPEG_4, true, true)),
                Collections.singletonList(audioStream("audio-1", MediaFormat.M4A, 128)));

        Assertions.assertEquals(
                Collections.singletonList(VideoResolution.RES_360P),
                disallowVideoOnly.getAvailableResolutions(info));
        Assertions.assertEquals(
                Arrays.asList(VideoResolution.RES_480P, VideoResolution.RES_360P),
                allowVideoOnly.getAvailableResolutions(info));
    }

    @Test
    void testGetAvailableResolutionsOfEmptyStreamInfo() {
        StreamSelectionPolicy policy = policy(false);
        Assertions.assertTrue(policy.getAvailableResolutions(streamInfo()).isEmpty());
    }

    private void test(StreamSelectionPolicy policy, String expectedResolution, String... resolutions) {
        StreamInfo streamInfo = createStreams(resolutions);
        StreamSelectionPolicy.StreamSelection selection = policy.select(streamInfo);
        if (expectedResolution != null) {
            Assertions.assertNotNull(selection, "Expected " + expectedResolution + " for " + Arrays.asList(resolutions));
            Assertions.assertEquals(expectedResolution, selection.getVideoStream().resolution,
                    "Expecting " + policy + ", available resolutions: " + Arrays.asList(resolutions));
        } else {
            Assertions.assertNull(selection, "Nothing should match");
        }
    }

    private void test(StreamSelectionPolicy policy, MediaFormat expectedFormat, MediaFormat... mediaFormats) {
        StreamInfo streamInfo = createStreams(mediaFormats);
        StreamSelectionPolicy.StreamSelection selection = policy.select(streamInfo);
        if (expectedFormat != null) {
            Assertions.assertNotNull(selection);
            Assertions.assertEquals(expectedFormat, selection.getVideoStream().getFormat(),
                    "Expecting " + policy + ", available formats: " + Arrays.asList(mediaFormats));
        } else {
            Assertions.assertNull(selection, "Nothing should match");
        }
    }

    private StreamInfo createStreams(MediaFormat... mediaFormats) {
        List<VideoStream> streams = new ArrayList<>();
        for (MediaFormat mediaFormat : mediaFormats) {
            streams.add(
                new VideoStream.Builder()
                    .setId("id-" + mediaFormat.hashCode())
                    .setContent("https://example.com/url/" + mediaFormat, true)
                    .setMediaFormat(mediaFormat)
                    .setResolution("480P")
                    .setDeliveryMethod(DeliveryMethod.PROGRESSIVE_HTTP)
                    .setIsVideoOnly(false)
                    .build());
        }
        return createStreams(streams);
    }

    private StreamInfo createStreams(String... resolutions) {
        List<VideoStream> streams = new ArrayList<>();
        for (String resolution : resolutions) {
            streams.add(
                new VideoStream.Builder()
                    .setId("id-" + resolution.hashCode())
                    .setContent("https://example.com/url/" + resolution, true)
                    .setMediaFormat(MediaFormat.MPEG_4)
                    .setResolution(resolution)
                    .setIsVideoOnly(false)
                    .setDeliveryMethod(DeliveryMethod.PROGRESSIVE_HTTP)
                    .build());
        }
        return createStreams(streams);
    }

    private StreamInfo createStreams(List<VideoStream> streams) {
        StreamInfo si = createStreamInfo();
        si.setVideoStreams(streams);
        return si;
    }

    private StreamInfo createStreamInfo() {
        return new StreamInfo(0, "url", "originalUrl", StreamType.VIDEO_STREAM, "id", "name", -1);
    }

    private static StreamSelectionPolicy policy(boolean allowVideoOnly) {
        return new StreamSelectionPolicy(allowVideoOnly, VideoResolution.RES_UNKNOWN, VideoResolution.RES_UNKNOWN, VideoQuality.BEST_QUALITY);
    }

    private StreamInfo streamInfo(VideoStream... videoStreams) {
        return streamInfo(Arrays.asList(videoStreams), Collections.emptyList(), Collections.emptyList());
    }

    private StreamInfo streamInfo(
            List<VideoStream> videoStreams,
            List<VideoStream> videoOnlyStreams,
            List<AudioStream> audioStreams) {
        StreamInfo streamInfo = createStreamInfo();
        streamInfo.setVideoStreams(videoStreams);
        streamInfo.setVideoOnlyStreams(videoOnlyStreams);
        streamInfo.setAudioStreams(audioStreams);
        return streamInfo;
    }

    private static VideoStream videoStream(String resolution, MediaFormat format, boolean isUrl) {
        return videoStream(resolution, format, isUrl, false);
    }

    private static VideoStream videoStream(String resolution, MediaFormat format, boolean isUrl, boolean videoOnly) {
        return new VideoStream.Builder()
                .setId("id-" + resolution + "-" + format + "-" + isUrl + "-" + videoOnly)
                .setContent("https://example.com/url/" + resolution, isUrl)
                .setMediaFormat(format)
                .setResolution(resolution)
                .setDeliveryMethod(DeliveryMethod.DASH)
                .setIsVideoOnly(videoOnly)
                .build();
    }

    private static AudioStream audioStream(String id, MediaFormat format, int bitrate) {
        return new AudioStream.Builder()
                .setId(id)
                .setContent("https://example.com/audio/" + id, true)
                .setMediaFormat(format)
                .setAverageBitrate(bitrate)
                .setDeliveryMethod(DeliveryMethod.DASH)
                .build();
    }
}
