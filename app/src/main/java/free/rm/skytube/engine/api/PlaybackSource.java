package free.rm.skytube.engine.api;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

/**
 * Playable video stream descriptor carrying real pixel height, codec, container, delivery type,
 * and required HTTP headers.
 */
public final class PlaybackSource {
    private final String url;
    private final String audioUrl;
    private final int width;
    private final int height;
    private final int fps;
    private final int bitrateBps;
    private final String codec;
    private final String containerFormat;
    private final StreamDeliveryType deliveryType;
    private final boolean videoOnly;
    private final Map<String, String> headers;
    private final String resolutionLabel;

    public PlaybackSource(
            @NonNull String url,
            @Nullable String audioUrl,
            int width,
            int height,
            int fps,
            int bitrateBps,
            @Nullable String codec,
            @Nullable String containerFormat,
            @NonNull StreamDeliveryType deliveryType,
            boolean videoOnly,
            @Nullable Map<String, String> headers,
            @Nullable String resolutionLabel) {
        this.url = url;
        this.audioUrl = audioUrl;
        this.width = width;
        this.height = height;
        this.fps = fps;
        this.bitrateBps = bitrateBps;
        this.codec = codec;
        this.containerFormat = containerFormat;
        this.deliveryType = deliveryType;
        this.videoOnly = videoOnly;
        this.headers = headers != null
                ? Collections.unmodifiableMap(new HashMap<>(headers))
                : Collections.emptyMap();
        this.resolutionLabel = resolutionLabel;
    }

    @NonNull
    public String getUrl() {
        return url;
    }

    @Nullable
    public String getAudioUrl() {
        return audioUrl;
    }

    public int getWidth() {
        return width;
    }

    /**
     * Real pixel height of the video track (must be inspected directly for 480p enforcement).
     */
    public int getHeight() {
        return height;
    }

    public int getFps() {
        return fps;
    }

    public int getBitrateBps() {
        return bitrateBps;
    }

    @Nullable
    public String getCodec() {
        return codec;
    }

    @Nullable
    public String getContainerFormat() {
        return containerFormat;
    }

    @NonNull
    public StreamDeliveryType getDeliveryType() {
        return deliveryType;
    }

    public boolean isVideoOnly() {
        return videoOnly;
    }

    @NonNull
    public Map<String, String> getHeaders() {
        return headers;
    }

    @Nullable
    public String getResolutionLabel() {
        return resolutionLabel;
    }

    public boolean isH264OrMp4() {
        String c = codec != null ? codec.toLowerCase() : "";
        String fmt = containerFormat != null ? containerFormat.toLowerCase() : "";
        if (c.contains("avc") || c.contains("h264") || c.contains("h.264")) {
            return true;
        }
        return (fmt.contains("mp4") || fmt.contains("mpeg_4"))
                && !c.contains("vp9") && !c.contains("vp09") && !c.contains("av01");
    }

    public boolean is3gp() {
        String fmt = containerFormat != null ? containerFormat.toLowerCase() : "";
        return fmt.contains("3gp") || fmt.contains("3gpp");
    }

    public boolean isWebmOrVp9() {
        String c = codec != null ? codec.toLowerCase() : "";
        String fmt = containerFormat != null ? containerFormat.toLowerCase() : "";
        return fmt.contains("webm") || c.contains("vp8") || c.contains("vp9") || c.contains("vp09");
    }
}
