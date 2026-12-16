/*
 * SkyTube
 * Copyright (C) 2020  Zsombor Gegesy
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation (version 3 of the License).
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */

package free.rm.skytube.app;

import android.content.Context;
import android.net.Uri;

import org.schabi.newpipe.extractor.MediaFormat;
import org.schabi.newpipe.extractor.stream.AudioStream;
import org.schabi.newpipe.extractor.stream.AudioTrackType;
import org.schabi.newpipe.extractor.stream.StreamInfo;
import org.schabi.newpipe.extractor.stream.VideoStream;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import free.rm.skytube.BuildConfig;
import free.rm.skytube.R;
import free.rm.skytube.businessobjects.Logger;
import free.rm.skytube.businessobjects.YouTube.VideoStream.VideoQuality;
import free.rm.skytube.businessobjects.YouTube.VideoStream.VideoResolution;

/**
 * Stream selection policy enforcing:
 * 1. Hard 480p vertical resolution ceiling (144p/240p/360p/480p only; 720p+ forbidden).
 * 2. H.264/MPEG-4 hardware-decode priority over 3GP and WEBM/VP9 for Android 4.4.2 ARM devices.
 * 3. Muxed stream preference over video-only when resolution and container format are equal.
 * 4. Explicit failure (null selection) when no <=480p stream exists (never falls back to >=720p).
 */
public class StreamSelectionPolicy {
    /** Hard resolution cap enforced at the core selection layer. */
    public static final int HARD_MAX_HEIGHT = VideoResolution.MAX_ALLOWED_HEIGHT;
    public static final VideoResolution HARD_MAX_RESOLUTION = VideoResolution.MAX_ALLOWED_RESOLUTION;

    /** Prefer H.264/MPEG-4 for Android 4.4.2 ARM hardware decoding, then 3GPP, then WEBM. */
    private static final List<MediaFormat> VIDEO_FORMAT_QUALITY = Arrays.asList(
            MediaFormat.MPEG_4,
            MediaFormat.v3GPP,
            MediaFormat.WEBM
    );

    private final boolean allowVideoOnly;
    private final VideoResolution maxResolution;
    private final VideoResolution minResolution;
    private final VideoQuality videoQuality;
    private final boolean impossiblePolicy;

    public StreamSelectionPolicy(boolean allowVideoOnly, VideoResolution maxResolution, VideoResolution minResolution, VideoQuality videoQuality) {
        this.allowVideoOnly = allowVideoOnly;
        this.videoQuality = videoQuality != null ? videoQuality : VideoQuality.BEST_QUALITY;

        VideoResolution effectiveMax = (maxResolution == null || maxResolution == VideoResolution.RES_UNKNOWN)
                ? HARD_MAX_RESOLUTION
                : VideoResolution.clampToMaxAllowed(maxResolution);
        this.maxResolution = effectiveMax;

        if (minResolution != null && minResolution != VideoResolution.RES_UNKNOWN) {
            if (minResolution.getVerticalPixels() > HARD_MAX_HEIGHT) {
                this.minResolution = minResolution;
                this.impossiblePolicy = true;
            } else {
                this.minResolution = minResolution;
                this.impossiblePolicy = minResolution.isBetterQualityThan(effectiveMax);
            }
        } else {
            this.minResolution = null;
            this.impossiblePolicy = false;
        }
    }

    public StreamSelectionPolicy withAllowVideoOnly(boolean newValue) {
        return new StreamSelectionPolicy(newValue, maxResolution, minResolution, videoQuality);
    }

    /**
     * Forces selection of the exact resolution. If {@code res} exceeds 480p, selection will fail cleanly.
     */
    public StreamSelectionPolicy withResolution(VideoResolution res) {
        if (res == null || res == VideoResolution.RES_UNKNOWN || !res.isAllowedWithinCap()) {
            // Setting minResolution > HARD_MAX_RESOLUTION makes policy impossible so 720p+ is strictly rejected
            return new StreamSelectionPolicy(allowVideoOnly, HARD_MAX_RESOLUTION, VideoResolution.RES_720P, videoQuality);
        }
        return new StreamSelectionPolicy(allowVideoOnly, res, res, videoQuality);
    }

    public StreamSelection select(StreamInfo streamInfo) {
        if (streamInfo == null || impossiblePolicy) {
            return null;
        }
        VideoStreamWithResolution videoStreamWithResolution = pickVideo(streamInfo);
        if (videoStreamWithResolution != null) {
            if (videoStreamWithResolution.videoStream.isVideoOnly()) {
                AudioStream audioStream = pickAudio(streamInfo);
                if (audioStream != null) {
                    return new StreamSelection(videoStreamWithResolution.videoStream, videoStreamWithResolution.resolution, audioStream);
                }
                // Try progressive-only fallback within <=480p if no usable audio track exists
                VideoStreamWithResolution muxedFallback = pick(streamInfo.getVideoStreams());
                if (muxedFallback != null && !muxedFallback.videoStream.isVideoOnly()) {
                    return new StreamSelection(muxedFallback.videoStream, muxedFallback.resolution, null);
                }
            } else {
                return new StreamSelection(videoStreamWithResolution.videoStream, videoStreamWithResolution.resolution, null);
            }
        }
        return null;
    }

    @Override
    public String toString() {
        final StringBuilder sb = new StringBuilder("StreamSelectionPolicy{");
        sb.append("allowVideoOnly=").append(allowVideoOnly);
        if (maxResolution != null) {
            sb.append(", maxResolution=").append(maxResolution);
        }
        if (minResolution != null) {
            sb.append(", minResolution=").append(minResolution);
        }
        sb.append(", videoQuality=").append(videoQuality);
        sb.append('}');
        return sb.toString();
    }

    public String getErrorMessage(Context context) {
        String min = minResolution != null ? minResolution.toString() : "144p";
        String max = maxResolution != null ? maxResolution.toString() : HARD_MAX_RESOLUTION.toString();
        return context.getString(R.string.video_stream_not_found_with_request_resolution, min, max);
    }

    private AudioStream pickAudio(StreamInfo streamInfo) {
        List<AudioStream> audioStreams = streamInfo.getAudioStreams();
        if (audioStreams == null || audioStreams.isEmpty()) {
            return null;
        }
        AudioStream best = null;
        for (AudioStream audioStream : audioStreams) {
            if (audioStream != null && audioStream.isUrl() && isOriginalAudio(audioStream) && isBetterAudio(best, audioStream)) {
                best = audioStream;
            }
        }
        return best;
    }

    private static boolean isOriginalAudio(AudioStream audioStream) {
        AudioTrackType trackType = audioStream.getAudioTrackType();
        return trackType == null || trackType == AudioTrackType.ORIGINAL;
    }

    private boolean isBetterAudio(AudioStream best, AudioStream other) {
        if (best == null) {
            return true;
        }
        // Prefer M4A/AAC on Android 4.4.2 hardware decoders when bitrate policy allows
        boolean bestIsM4a = best.getFormat() == MediaFormat.M4A;
        boolean otherIsM4a = other.getFormat() == MediaFormat.M4A;
        if (otherIsM4a != bestIsM4a) {
            return otherIsM4a;
        }
        switch (videoQuality) {
            case LEAST_BANDWIDTH:
                return other.getAverageBitrate() < best.getAverageBitrate();
            case BEST_QUALITY:
                return best.getAverageBitrate() < other.getAverageBitrate();
        }
        return false;
    }

    private static int getFormatRank(VideoStream stream) {
        int rank = VIDEO_FORMAT_QUALITY.indexOf(stream.getFormat());
        return rank >= 0 ? rank : Integer.MAX_VALUE;
    }

    private static boolean isSecondBetterFormatOrContainer(VideoStream current, VideoStream candidate) {
        int currentRank = getFormatRank(current);
        int candidateRank = getFormatRank(candidate);
        if (candidateRank != currentRank) {
            return candidateRank < currentRank;
        }
        // Prefer H.264 (avc1) codec explicitly inside MPEG-4/containers
        boolean currentAvc = isH264Codec(current);
        boolean candidateAvc = isH264Codec(candidate);
        if (candidateAvc != currentAvc) {
            return candidateAvc;
        }
        // Prefer muxed progressive over video-only at identical resolution & format (lower overhead)
        if (current.isVideoOnly() != candidate.isVideoOnly()) {
            return !candidate.isVideoOnly();
        }
        return false;
    }

    private static boolean isH264Codec(VideoStream stream) {
        String codec = stream.getCodec();
        if (codec == null) {
            return stream.getFormat() == MediaFormat.MPEG_4;
        }
        String lower = codec.toLowerCase();
        return lower.startsWith("avc") || lower.contains("h264") || lower.contains("mp4v");
    }

    private VideoStreamWithResolution pickVideo(StreamInfo streamInfo) {
        List<VideoStream> streams = collectVideoStreams(streamInfo);
        return pick(streams);
    }

    private List<VideoStream> collectVideoStreams(StreamInfo streamInfo) {
        List<VideoStream> muxed = streamInfo.getVideoStreams() != null ? streamInfo.getVideoStreams() : Collections.emptyList();
        if (!allowVideoOnly) {
            return muxed;
        }
        List<VideoStream> videoOnly = streamInfo.getVideoOnlyStreams() != null ? streamInfo.getVideoOnlyStreams() : Collections.emptyList();
        List<VideoStream> streams = new ArrayList<>(muxed.size() + videoOnly.size());
        streams.addAll(muxed);
        streams.addAll(videoOnly);
        return streams;
    }

    /**
     * Returns all valid video resolutions within the 480p ceiling offered by the given {@link StreamInfo},
     * sorted highest-to-lowest (at most 480p).
     */
    public List<VideoResolution> getAvailableResolutions(StreamInfo streamInfo) {
        if (streamInfo == null) {
            return Collections.emptyList();
        }
        boolean hasAudio = pickAudio(streamInfo) != null;
        Set<VideoResolution> found = EnumSet.noneOf(VideoResolution.class);
        for (VideoStream stream : collectVideoStreams(streamInfo)) {
            if (!isUsable(stream)) {
                continue;
            }
            if (stream.isVideoOnly() && !hasAudio) {
                continue;
            }
            VideoResolution resolution = resolveActualResolution(stream);
            if (resolution.isAllowedWithinCap()) {
                found.add(resolution);
            }
        }
        List<VideoResolution> resolutions = new ArrayList<>(found);
        Collections.sort(resolutions, Collections.reverseOrder());
        return resolutions;
    }

    private boolean isUsable(VideoStream stream) {
        return stream != null && stream.isUrl() && isAllowedVideoFormat(stream.getFormat());
    }

    private VideoStreamWithResolution pick(Collection<VideoStream> streams) {
        if (streams == null || streams.isEmpty() || impossiblePolicy) {
            return null;
        }
        VideoStreamWithResolution best = null;
        for (VideoStream stream : streams) {
            if (!isUsable(stream)) {
                continue;
            }
            VideoResolution actualRes = resolveActualResolution(stream);
            if (!isAllowed(actualRes, stream)) {
                continue;
            }
            VideoStreamWithResolution candidate = new VideoStreamWithResolution(stream, actualRes);
            switch (videoQuality) {
                case BEST_QUALITY:
                    if (candidate.isBetterQualityThan(best)) {
                        best = candidate;
                    }
                    break;
                case LEAST_BANDWIDTH:
                    if (candidate.isLessNetworkUsageThan(best)) {
                        best = candidate;
                    }
                    break;
            }
        }
        if (BuildConfig.DEBUG) {
            Logger.d(this, "best -> %s", VideoStreamWithResolution.toHumanReadable(best));
        }
        return best;
    }

    /**
     * Resolves actual vertical resolution, checking explicit pixel height before falling back to string label.
     * Prevents forged resolution labels from bypassing the 480p ceiling.
     */
    static VideoResolution resolveActualResolution(VideoStream stream) {
        if (stream == null) {
            return VideoResolution.RES_UNKNOWN;
        }
        int height = stream.getHeight();
        if (height > 0) {
            return VideoResolution.fromHeight(height);
        }
        return VideoResolution.resolutionToVideoResolution(stream.getResolution());
    }

    private boolean isAllowed(VideoResolution resolution, VideoStream stream) {
        if (resolution == null || !resolution.isAllowedWithinCap()) {
            return false;
        }
        int explicitHeight = stream.getHeight();
        if (explicitHeight > HARD_MAX_HEIGHT) {
            return false;
        }
        if (minResolution != null && minResolution.isBetterQualityThan(resolution)) {
            return false;
        }
        if (maxResolution != null && resolution.isBetterQualityThan(maxResolution)) {
            return false;
        }
        return true;
    }

    private boolean isAllowedVideoFormat(MediaFormat format) {
        return VIDEO_FORMAT_QUALITY.contains(format);
    }

    private static class VideoStreamWithResolution {
        final VideoStream videoStream;
        final VideoResolution resolution;

        VideoStreamWithResolution(VideoStream videoStream, VideoResolution resolution) {
            this.videoStream = videoStream;
            this.resolution = resolution;
        }

        boolean isBetterQualityThan(VideoStreamWithResolution other) {
            return other == null
                    || resolution.isBetterQualityThan(other.resolution)
                    || (resolution == other.resolution && isSecondBetterFormatOrContainer(other.videoStream, videoStream));
        }

        boolean isLessNetworkUsageThan(VideoStreamWithResolution other) {
            return other == null
                    || resolution.isLessNetworkUsageThan(other.resolution)
                    || (resolution == other.resolution && isSecondBetterFormatOrContainer(other.videoStream, videoStream));
        }

        private String toHumanReadable() {
            return "VideoStream(" + resolution.name() +
                    ", height=" + videoStream.getHeight() +
                    ", format=" + videoStream.getFormat() +
                    ", codec=" + videoStream.getCodec() +
                    ", videoOnly=" + videoStream.isVideoOnly() +
                    ", isUrl=" + videoStream.isUrl() + ")";
        }

        private static String toHumanReadable(VideoStreamWithResolution v) {
            return v != null ? v.toHumanReadable() : "NULL";
        }
    }

    public static class StreamSelection {
        final VideoStream videoStream;
        final VideoResolution resolution;
        final AudioStream audioStream;

        StreamSelection(VideoStream videoStream, VideoResolution resolution, AudioStream audioStream) {
            this.videoStream = videoStream;
            this.resolution = resolution;
            this.audioStream = audioStream;
        }

        public VideoStream getVideoStream() {
            return videoStream;
        }

        public Uri getVideoStreamUri() {
            return videoStream.isUrl() ? Uri.parse(videoStream.getContent()) : null;
        }

        public Uri getAudioStreamUri() {
            return audioStream != null && audioStream.isUrl() ? Uri.parse(audioStream.getContent()) : null;
        }

        public VideoResolution getResolution() {
            return resolution;
        }

        public AudioStream getAudioStream() {
            return audioStream;
        }
    }
}
