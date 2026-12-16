package free.rm.skytube.engine.policy;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import free.rm.skytube.businessobjects.YouTube.VideoStream.VideoQuality;
import free.rm.skytube.businessobjects.YouTube.VideoStream.VideoResolution;
import free.rm.skytube.engine.api.AudioTrackInfo;
import free.rm.skytube.engine.api.EngineResult;
import free.rm.skytube.engine.api.PlaybackSource;
import free.rm.skytube.engine.api.StreamDeliveryType;
import free.rm.skytube.engine.api.UnifiedStreamInfo;

/**
 * Unified, engine-agnostic stream selector enforcing the mandatory 480p hard ceiling.
 *
 * Rules:
 * 1. Only video tracks with verified pixel height in (0, 480] are allowed (144p, 240p, 360p, 480p).
 * 2. Video tracks > 480p (720p, 1080p, 1440p, 2160p) or with unknown/invalid height (<= 0) are
 *    strictly rejected — even if a label claims "480p".
 * 3. Prioritizes H.264 / MPEG-4 for Android 4.4.2 ARM hardware decoding over 3GP and WEBM/VP9.
 * 4. Supports both progressive (muxed) and separated videoOnly + audio merging playback.
 * 5. Never falls back to > 480p: if no compliant stream exists, returns EngineResult.Status.UNSUPPORTED.
 */
public final class CappedStreamSelector {

    public static final int MAX_VIDEO_HEIGHT = VideoResolution.MAX_ALLOWED_HEIGHT; // 480

    private CappedStreamSelector() {
    }

    /**
     * Immutable result describing the selected compliant video stream and optional merged audio track.
     */
    public static final class SelectedPlayback {
        private final PlaybackSource videoSource;
        private final AudioTrackInfo audioTrack;
        private final int resolvedHeight;
        private final Map<String, String> mergedHeaders;
        private final UnifiedStreamInfo streamInfo;

        public SelectedPlayback(
                @NonNull PlaybackSource videoSource,
                @Nullable AudioTrackInfo audioTrack,
                int resolvedHeight,
                @NonNull Map<String, String> mergedHeaders,
                @NonNull UnifiedStreamInfo streamInfo) {
            this.videoSource = videoSource;
            this.audioTrack = audioTrack;
            this.resolvedHeight = resolvedHeight;
            this.mergedHeaders = Collections.unmodifiableMap(new HashMap<>(mergedHeaders));
            this.streamInfo = streamInfo;
        }

        @NonNull
        public PlaybackSource getVideoSource() {
            return videoSource;
        }

        @Nullable
        public AudioTrackInfo getAudioTrack() {
            return audioTrack;
        }

        @Nullable
        public String getEffectiveAudioUrl() {
            if (audioTrack != null) {
                return audioTrack.getUrl();
            }
            return videoSource.getAudioUrl();
        }

        public boolean requiresAudioMerge() {
            return (videoSource.isVideoOnly() || videoSource.getDeliveryType() == StreamDeliveryType.SEPARATED_AV)
                    && getEffectiveAudioUrl() != null;
        }

        public int getResolvedHeight() {
            return resolvedHeight;
        }

        @NonNull
        public Map<String, String> getMergedHeaders() {
            return mergedHeaders;
        }

        @NonNull
        public UnifiedStreamInfo getStreamInfo() {
            return streamInfo;
        }
    }

    /**
     * Selects the best compliant stream strictly <= 480p.
     */
    @NonNull
    public static EngineResult<SelectedPlayback> selectBestStream(
            @Nullable UnifiedStreamInfo streamInfo,
            int preferredMaxHeight,
            int preferredMinHeight,
            @Nullable VideoQuality quality,
            boolean allowVideoOnly) {
        if (streamInfo == null) {
            return EngineResult.unsupported("Stream info is null", null);
        }

        final VideoQuality effectiveQuality = quality != null ? quality : VideoQuality.BEST_QUALITY;
        final int effectiveMaxHeight = clampMaxHeight(preferredMaxHeight);
        final int effectiveMinHeight = clampMinHeight(preferredMinHeight, effectiveMaxHeight);

        final AudioTrackInfo bestAudio = selectBestAudioTrack(streamInfo.getAudioTracks(), effectiveQuality);

        List<PlaybackSource> allCompliant = new ArrayList<>();
        for (PlaybackSource source : streamInfo.getVideoSources()) {
            if (isCompliantPlayableSource(source, allowVideoOnly, bestAudio)) {
                allCompliant.add(source);
            }
        }

        if (allCompliant.isEmpty()) {
            return EngineResult.unsupported(
                    "No playable video stream <= " + MAX_VIDEO_HEIGHT + "p available",
                    streamInfo.getSourceEngine());
        }

        // First try streams within [effectiveMinHeight, effectiveMaxHeight]
        List<PlaybackSource> inBounds = new ArrayList<>();
        for (PlaybackSource source : allCompliant) {
            int h = source.getHeight();
            if (h >= effectiveMinHeight && h <= effectiveMaxHeight) {
                inBounds.add(source);
            }
        }

        // Fallback 1: any compliant stream <= effectiveMaxHeight (lower-resolution fallback, e.g., 360p/240p/144p)
        List<PlaybackSource> candidates = inBounds;
        if (candidates.isEmpty()) {
            candidates = new ArrayList<>();
            for (PlaybackSource source : allCompliant) {
                if (source.getHeight() <= effectiveMaxHeight) {
                    candidates.add(source);
                }
            }
        }

        // Fallback 2: any compliant stream <= MAX_VIDEO_HEIGHT (480p), e.g., user preferred 240p max but only 360p/480p exist
        if (candidates.isEmpty()) {
            candidates = new ArrayList<>(allCompliant);
        }

        final boolean preferLowestRes = (effectiveQuality == VideoQuality.LEAST_BANDWIDTH);
        Collections.sort(candidates, createSourceComparator(preferLowestRes));

        PlaybackSource chosen = candidates.get(0);
        // Final defense-in-depth invariant check
        if (chosen.getHeight() <= 0 || chosen.getHeight() > MAX_VIDEO_HEIGHT) {
            return EngineResult.unsupported(
                    "Selected stream violated hard " + MAX_VIDEO_HEIGHT + "p cap",
                    streamInfo.getSourceEngine());
        }

        AudioTrackInfo attachedAudio = null;
        if (chosen.isVideoOnly() || chosen.getDeliveryType() == StreamDeliveryType.SEPARATED_AV) {
            if (chosen.getAudioUrl() == null) {
                attachedAudio = bestAudio;
            }
        }

        Map<String, String> headers = new HashMap<>(streamInfo.getDefaultHeaders());
        headers.putAll(chosen.getHeaders());
        if (attachedAudio != null) {
            for (Map.Entry<String, String> entry : attachedAudio.getHeaders().entrySet()) {
                if (!headers.containsKey(entry.getKey())) {
                    headers.put(entry.getKey(), entry.getValue());
                }
            }
        }

        SelectedPlayback playback = new SelectedPlayback(
                chosen,
                attachedAudio,
                chosen.getHeight(),
                headers,
                streamInfo);
        return EngineResult.success(playback, streamInfo.getSourceEngine());
    }

    /**
     * Convenience overload selecting with default bounds [144p..480p] and hardware-friendly priority.
     */
    @NonNull
    public static EngineResult<SelectedPlayback> selectBestStream(@Nullable UnifiedStreamInfo streamInfo) {
        return selectBestStream(streamInfo, MAX_VIDEO_HEIGHT, 144, VideoQuality.BEST_QUALITY, true);
    }

    /**
     * Returns all distinct playable heights strictly <= 480p in descending order.
     */
    @NonNull
    public static List<Integer> getAvailableHeights(@Nullable UnifiedStreamInfo streamInfo, boolean allowVideoOnly) {
        if (streamInfo == null) {
            return Collections.emptyList();
        }
        AudioTrackInfo bestAudio = selectBestAudioTrack(streamInfo.getAudioTracks(), VideoQuality.BEST_QUALITY);
        Set<Integer> heights = new TreeSet<>(Collections.reverseOrder());
        for (PlaybackSource source : streamInfo.getVideoSources()) {
            if (isCompliantPlayableSource(source, allowVideoOnly, bestAudio)) {
                heights.add(source.getHeight());
            }
        }
        return new ArrayList<>(heights);
    }

    /**
     * Strictly validates a single PlaybackSource against the hard 480p ceiling and audio-merge requirements.
     */
    public static boolean isCompliantPlayableSource(
            @Nullable PlaybackSource source,
            boolean allowVideoOnly,
            @Nullable AudioTrackInfo availableAudio) {
        if (source == null || source.getUrl() == null || source.getUrl().trim().isEmpty()) {
            return false;
        }
        // Inspect real numeric pixel height ONLY — never trust forged resolutionLabel strings
        int realHeight = source.getHeight();
        if (realHeight <= 0 || realHeight > MAX_VIDEO_HEIGHT) {
            return false;
        }
        if (source.isVideoOnly() || source.getDeliveryType() == StreamDeliveryType.SEPARATED_AV) {
            if (!allowVideoOnly) {
                return false;
            }
            boolean hasInlineAudio = source.getAudioUrl() != null && !source.getAudioUrl().trim().isEmpty();
            boolean hasTrackAudio = availableAudio != null && availableAudio.getUrl() != null && !availableAudio.getUrl().trim().isEmpty();
            return hasInlineAudio || hasTrackAudio;
        }
        return true;
    }

    @Nullable
    public static AudioTrackInfo selectBestAudioTrack(
            @Nullable List<AudioTrackInfo> tracks,
            @NonNull VideoQuality quality) {
        if (tracks == null || tracks.isEmpty()) {
            return null;
        }
        List<AudioTrackInfo> valid = new ArrayList<>();
        for (AudioTrackInfo track : tracks) {
            if (track != null && track.getUrl() != null && !track.getUrl().trim().isEmpty()) {
                valid.add(track);
            }
        }
        if (valid.isEmpty()) {
            return null;
        }
        final boolean leastBandwidth = (quality == VideoQuality.LEAST_BANDWIDTH);
        Collections.sort(valid, (a, b) -> {
            // 1. Prefer original audio track
            if (a.isOriginal() != b.isOriginal()) {
                return a.isOriginal() ? -1 : 1;
            }
            // 2. Prefer AAC/M4A/MP4 audio for Android 4.4.2 hardware decoding
            if (a.isAacOrMp4Audio() != b.isAacOrMp4Audio()) {
                return a.isAacOrMp4Audio() ? -1 : 1;
            }
            // 3. Bitrate tiebreaker
            return leastBandwidth
                    ? Integer.compare(a.getBitrateBps(), b.getBitrateBps())
                    : Integer.compare(b.getBitrateBps(), a.getBitrateBps());
        });
        return valid.get(0);
    }

    private static Comparator<PlaybackSource> createSourceComparator(final boolean preferLowestRes) {
        return (a, b) -> {
            // 1. Resolution comparison (already strictly <= 480p)
            int resCmp = preferLowestRes
                    ? Integer.compare(a.getHeight(), b.getHeight())
                    : Integer.compare(b.getHeight(), a.getHeight());
            if (resCmp != 0) {
                return resCmp;
            }
            // 2. Hardware decode format tier: H.264/MP4 (0) > 3GP (1) > WEBM/VP9 (2) > other (3)
            int fmtCmp = Integer.compare(formatTier(a), formatTier(b));
            if (fmtCmp != 0) {
                return fmtCmp;
            }
            // 3. Prefer progressive (muxed) over separated AV at equal resolution + codec tier
            int deliveryCmp = Boolean.compare(a.isVideoOnly(), b.isVideoOnly());
            if (deliveryCmp != 0) {
                return deliveryCmp;
            }
            // 4. Prefer <= 30fps over 60fps for lower decode load on Android 4.4.2 ARM chips
            boolean aHighFps = a.getFps() > 35;
            boolean bHighFps = b.getFps() > 35;
            if (aHighFps != bHighFps) {
                return aHighFps ? 1 : -1;
            }
            // 5. Lower bitrate slightly preferred for network efficiency if > 0
            if (a.getBitrateBps() > 0 && b.getBitrateBps() > 0) {
                return Integer.compare(a.getBitrateBps(), b.getBitrateBps());
            }
            return 0;
        };
    }

    private static int formatTier(PlaybackSource source) {
        if (source.isH264OrMp4()) {
            return 0;
        }
        if (source.is3gp()) {
            return 1;
        }
        if (source.isWebmOrVp9()) {
            return 2;
        }
        return 3;
    }

    private static int clampMaxHeight(int requestedMax) {
        if (requestedMax <= 0 || requestedMax > MAX_VIDEO_HEIGHT) {
            return MAX_VIDEO_HEIGHT;
        }
        return requestedMax;
    }

    private static int clampMinHeight(int requestedMin, int effectiveMax) {
        if (requestedMin <= 0) {
            return 144;
        }
        int clamped = Math.min(requestedMin, MAX_VIDEO_HEIGHT);
        return Math.min(clamped, effectiveMax);
    }
}
