package free.rm.skytube.engine.api;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Engine-bound pagination token. Pagination requests with a PageToken must be routed
 * to the originating engine to keep continuation state valid.
 */
public final class PageToken {
    private final EngineType engineType;
    private final String token;
    private final Object opaqueHandle;

    public PageToken(@NonNull EngineType engineType, @Nullable String token, @Nullable Object opaqueHandle) {
        this.engineType = engineType;
        this.token = token;
        this.opaqueHandle = opaqueHandle;
    }

    public PageToken(@NonNull EngineType engineType, @Nullable String token) {
        this(engineType, token, null);
    }

    @NonNull
    public EngineType getEngineType() {
        return engineType;
    }

    @Nullable
    public String getToken() {
        return token;
    }

    @Nullable
    public Object getOpaqueHandle() {
        return opaqueHandle;
    }
}
