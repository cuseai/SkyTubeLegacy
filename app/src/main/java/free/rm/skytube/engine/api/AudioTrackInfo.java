package free.rm.skytube.engine.api;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

/**
 * Independent audio track metadata used for separated audio+video merging playback.
 */
public final class AudioTrackInfo {
    private final String url;
    private final String mimeType;
    private final String codec;
    private final int bitrateBps;
    private final String language;
    private final boolean original;
    private final Map<String, String> headers;

    public AudioTrackInfo(
            @NonNull String url,
            @Nullable String mimeType,
            @Nullable String codec,
            int bitrateBps,
            @Nullable String language,
            boolean original,
            @Nullable Map<String, String> headers) {
        this.url = url;
        this.mimeType = mimeType;
        this.codec = codec;
        this.bitrateBps = bitrateBps;
        this.language = language;
        this.original = original;
        this.headers = headers != null
                ? Collections.unmodifiableMap(new HashMap<>(headers))
                : Collections.emptyMap();
    }

    @NonNull
    public String getUrl() {
        return url;
    }

    @Nullable
    public String getMimeType() {
        return mimeType;
    }

    @Nullable
    public String getCodec() {
        return codec;
    }

    public int getBitrateBps() {
        return bitrateBps;
    }

    @Nullable
    public String getLanguage() {
        return language;
    }

    public boolean isOriginal() {
        return original;
    }

    @NonNull
    public Map<String, String> getHeaders() {
        return headers;
    }

    public boolean isAacOrMp4Audio() {
        String mime = mimeType != null ? mimeType.toLowerCase() : "";
        String c = codec != null ? codec.toLowerCase() : "";
        return mime.contains("mp4") || mime.contains("m4a") || mime.contains("aac") || c.contains("mp4a");
    }
}
