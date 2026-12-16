package free.rm.skytube.engine.newpipe;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.schabi.newpipe.extractor.MediaFormat;
import org.schabi.newpipe.extractor.exceptions.AgeRestrictedContentException;
import org.schabi.newpipe.extractor.exceptions.ContentNotAvailableException;
import org.schabi.newpipe.extractor.exceptions.ExtractionException;
import org.schabi.newpipe.extractor.exceptions.GeographicRestrictionException;
import org.schabi.newpipe.extractor.exceptions.ParsingException;
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException;
import org.schabi.newpipe.extractor.stream.AudioStream;
import org.schabi.newpipe.extractor.stream.AudioTrackType;
import org.schabi.newpipe.extractor.stream.StreamInfo;
import org.schabi.newpipe.extractor.stream.StreamType;
import org.schabi.newpipe.extractor.stream.VideoStream;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import free.rm.skytube.businessobjects.YouTube.POJOs.CardData;
import free.rm.skytube.businessobjects.YouTube.POJOs.YouTubeVideo;
import free.rm.skytube.businessobjects.YouTube.VideoStream.VideoResolution;
import free.rm.skytube.businessobjects.YouTube.newpipe.NewPipeException;
import free.rm.skytube.businessobjects.YouTube.newpipe.NewPipeService;
import free.rm.skytube.businessobjects.YouTube.newpipe.VideoPager;
import free.rm.skytube.engine.api.AudioTrackInfo;
import free.rm.skytube.engine.api.EngineResult;
import free.rm.skytube.engine.api.EngineType;
import free.rm.skytube.engine.api.ManifestInfo;
import free.rm.skytube.engine.api.PageToken;
import free.rm.skytube.engine.api.PagedVideos;
import free.rm.skytube.engine.api.PlaybackSource;
import free.rm.skytube.engine.api.StreamDeliveryType;
import free.rm.skytube.engine.api.UnifiedStreamInfo;
import free.rm.skytube.engine.api.VideoDetails;
import free.rm.skytube.engine.api.VideoEngine;
import free.rm.skytube.engine.api.VideoInfo;
import free.rm.skytube.engine.policy.CappedStreamSelector;

/**
 * Primary VideoEngine adapter backed by SkyTubeLegacy's NewPipeExtractor service.
 */
public class NewPipeEngineAdapter implements VideoEngine {

    @NonNull
    @Override
    public EngineType getEngineType() {
        return EngineType.NEWPIPE;
    }

    @Override
    public boolean isAvailable() {
        return true;
    }

    @NonNull
    @Override
    public EngineResult<PagedVideos> searchVideos(@NonNull String query, @Nullable PageToken pageToken) {
        try {
            VideoPager pager;
            if (pageToken != null && pageToken.getOpaqueHandle() instanceof VideoPager) {
                pager = (VideoPager) pageToken.getOpaqueHandle();
            } else {
                pager = NewPipeService.get().getSearchResult(query);
            }
            return readNextPage(pager);
        } catch (Throwable t) {
            return mapException(t);
        }
    }

    @NonNull
    @Override
    public EngineResult<PagedVideos> getTrending(@Nullable PageToken pageToken) {
        try {
            VideoPager pager;
            if (pageToken != null && pageToken.getOpaqueHandle() instanceof VideoPager) {
                pager = (VideoPager) pageToken.getOpaqueHandle();
            } else {
                pager = NewPipeService.get().getTrending();
            }
            return readNextPage(pager);
        } catch (Throwable t) {
            return mapException(t);
        }
    }

    @NonNull
    @Override
    public EngineResult<VideoDetails> getVideoDetails(@NonNull String videoId) {
        try {
            YouTubeVideo video = NewPipeService.get().getDetails(videoId);
            if (video == null) {
                return EngineResult.notFound("Video not found: " + videoId, null, EngineType.NEWPIPE);
            }
            VideoInfo info = toVideoInfo(video);
            VideoDetails details = new VideoDetails(
                    info,
                    video.getDescription(),
                    video.getLikeCountNumber(),
                    video.getDislikeCountNumber());
            return EngineResult.success(details, EngineType.NEWPIPE);
        } catch (Throwable t) {
            return mapException(t);
        }
    }

    @NonNull
    @Override
    public EngineResult<UnifiedStreamInfo> getStreamInfo(@NonNull String videoId) {
        try {
            StreamInfo streamInfo = NewPipeService.get().getStreamInfoByVideoId(videoId);
            if (streamInfo == null) {
                return EngineResult.notFound("No stream info for video: " + videoId, null, EngineType.NEWPIPE);
            }
            return EngineResult.success(toUnifiedStreamInfo(streamInfo), EngineType.NEWPIPE);
        } catch (Throwable t) {
            return mapException(t);
        }
    }

    @NonNull
    @Override
    public List<Integer> getSupportedResolutions(@NonNull UnifiedStreamInfo streamInfo) {
        return CappedStreamSelector.getAvailableHeights(streamInfo, true);
    }

    private EngineResult<PagedVideos> readNextPage(@NonNull VideoPager pager) throws NewPipeException {
        List<YouTubeVideo> rawVideos = pager.getNextPageAsVideos();
        List<VideoInfo> videos = new ArrayList<>();
        if (rawVideos != null) {
            for (YouTubeVideo video : rawVideos) {
                if (video != null) {
                    videos.add(toVideoInfo(video));
                }
            }
        }
        boolean hasNext = pager.isHasNextPage();
        PageToken nextToken = hasNext ? new PageToken(EngineType.NEWPIPE, null, pager) : null;
        return EngineResult.success(
                new PagedVideos(videos, nextToken, hasNext, EngineType.NEWPIPE),
                EngineType.NEWPIPE);
    }

    @NonNull
    public static VideoInfo toVideoInfo(@NonNull YouTubeVideo video) {
        Long publishedMs = video.getPublishTimestamp();
        return new VideoInfo(
                video.getId(),
                video.getTitle() != null ? video.getTitle() : "",
                video.getChannelName(),
                video.getChannelId() != null ? video.getChannelId().getRawId() : null,
                video.getDurationInSeconds(),
                video.getViewsCountInt() != null ? video.getViewsCountInt().longValue() : 0L,
                publishedMs,
                Boolean.TRUE.equals(video.getPublishTimestampExact()),
                video.getThumbnailUrl(),
                video.isLiveStream(),
                EngineType.NEWPIPE);
    }

    @NonNull
    public static UnifiedStreamInfo toUnifiedStreamInfo(@NonNull StreamInfo info) {
        List<PlaybackSource> videoSources = new ArrayList<>();
        addVideoStreams(info.getVideoStreams(), false, videoSources);
        addVideoStreams(info.getVideoOnlyStreams(), true, videoSources);

        List<AudioTrackInfo> audioTracks = new ArrayList<>();
        List<AudioStream> rawAudio = info.getAudioStreams();
        if (rawAudio != null) {
            for (AudioStream audio : rawAudio) {
                if (audio == null || !audio.isUrl()) {
                    continue;
                }
                String url = audio.getContent();
                if (url == null || url.trim().isEmpty()) {
                    continue;
                }
                MediaFormat fmt = audio.getFormat();
                String mime = fmt != null ? fmt.mimeType : null;
                AudioTrackType trackType = audio.getAudioTrackType();
                boolean original = trackType == null || trackType == AudioTrackType.ORIGINAL;
                String lang = audio.getAudioLocale() != null ? audio.getAudioLocale().getLanguage() : null;
                audioTracks.add(new AudioTrackInfo(
                        url,
                        mime,
                        audio.getCodec(),
                        audio.getAverageBitrate(),
                        lang,
                        original,
                        Collections.emptyMap()));
            }
        }

        ManifestInfo manifestInfo = new ManifestInfo(
                info.getDashMpdUrl(),
                info.getHlsUrl(),
                Collections.emptyMap());

        boolean isLive = info.getStreamType() == StreamType.LIVE_STREAM
                || info.getStreamType() == StreamType.AUDIO_LIVE_STREAM;

        return new UnifiedStreamInfo(
                info.getId(),
                info.getName(),
                info.getDuration(),
                isLive,
                videoSources,
                audioTracks,
                manifestInfo,
                Collections.emptyMap(),
                EngineType.NEWPIPE,
                info);
    }

    private static void addVideoStreams(
            @Nullable List<VideoStream> rawStreams,
            boolean forceVideoOnly,
            @NonNull List<PlaybackSource> target) {
        if (rawStreams == null) {
            return;
        }
        for (VideoStream stream : rawStreams) {
            if (stream == null || !stream.isUrl()) {
                continue;
            }
            String url = stream.getContent();
            if (url == null || url.trim().isEmpty()) {
                continue;
            }
            int height = resolveRealHeight(stream);
            boolean videoOnly = forceVideoOnly || stream.isVideoOnly();
            MediaFormat fmt = stream.getFormat();
            String container = fmt != null ? fmt.name() : null;
            target.add(new PlaybackSource(
                    url,
                    null,
                    stream.getWidth(),
                    height,
                    stream.getFps(),
                    stream.getBitrate(),
                    stream.getCodec(),
                    container,
                    videoOnly ? StreamDeliveryType.SEPARATED_AV : StreamDeliveryType.PROGRESSIVE,
                    videoOnly,
                    Collections.emptyMap(),
                    stream.getResolution()));
        }
    }

    private static int resolveRealHeight(@NonNull VideoStream stream) {
        int explicitHeight = stream.getHeight();
        if (explicitHeight > 0) {
            return explicitHeight;
        }
        VideoResolution parsed = VideoResolution.resolutionToVideoResolution(stream.getResolution());
        return parsed.getVerticalPixels();
    }

    @NonNull
    private static <T> EngineResult<T> mapException(@NonNull Throwable t) {
        Throwable root = (t instanceof NewPipeException && t.getCause() != null) ? t.getCause() : t;
        String msg = root.getMessage() != null ? root.getMessage() : root.getClass().getSimpleName();

        if (root instanceof ContentNotAvailableException) {
            return EngineResult.notFound(msg, root, EngineType.NEWPIPE);
        }
        if (root instanceof ReCaptchaException
                || root instanceof AgeRestrictedContentException
                || root instanceof GeographicRestrictionException) {
            return EngineResult.restricted(msg, root, EngineType.NEWPIPE);
        }
        if (root instanceof IOException) {
            return EngineResult.networkError(msg, root, EngineType.NEWPIPE);
        }
        if (root instanceof ParsingException || root instanceof ExtractionException) {
            return EngineResult.parseError(msg, root, EngineType.NEWPIPE);
        }
        return EngineResult.parseError(msg, root, EngineType.NEWPIPE);
    }
}
