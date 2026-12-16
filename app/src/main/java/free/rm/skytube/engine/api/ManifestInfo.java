package free.rm.skytube.engine.api;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

/**
 * Manifest endpoints (DASH/HLS) when available from an extraction engine.
 */
public final class ManifestInfo {
    private final String dashUrl;
    private final String hlsUrl;
    private final Map<String, String> headers;

    public ManifestInfo(
            @Nullable String dashUrl,
            @Nullable String hlsUrl,
            @Nullable Map<String, String> headers) {
        this.dashUrl = dashUrl;
        this.hlsUrl = hlsUrl;
        this.headers = headers != null
                ? Collections.unmodifiableMap(new HashMap<>(headers))
                : Collections.emptyMap();
    }

    @Nullable
    public String getDashUrl() {
        return dashUrl;
    }

    @Nullable
    public String getHlsUrl() {
        return hlsUrl;
    }

    @NonNull
    public Map<String, String> getHeaders() {
        return headers;
    }
}
