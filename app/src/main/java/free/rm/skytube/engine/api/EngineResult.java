package free.rm.skytube.engine.api;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Typed result wrapper classifying engine outcomes for deterministic error handling and failover.
 */
public final class EngineResult<T> {

    public enum Status {
        SUCCESS,
        UNSUPPORTED,
        NETWORK_ERROR,
        PARSE_ERROR,
        RESTRICTED,
        NOT_FOUND,
        REQUIRES_AUTHENTICATION
    }

    private final Status status;
    private final T data;
    private final String errorMessage;
    private final Throwable cause;
    private final EngineType sourceEngine;

    private EngineResult(
            @NonNull Status status,
            @Nullable T data,
            @Nullable String errorMessage,
            @Nullable Throwable cause,
            @Nullable EngineType sourceEngine) {
        this.status = status;
        this.data = data;
        this.errorMessage = errorMessage;
        this.cause = cause;
        this.sourceEngine = sourceEngine;
    }

    public static <T> EngineResult<T> success(@NonNull T data, @Nullable EngineType sourceEngine) {
        return new EngineResult<>(Status.SUCCESS, data, null, null, sourceEngine);
    }

    public static <T> EngineResult<T> unsupported(@NonNull String message, @Nullable EngineType sourceEngine) {
        return new EngineResult<>(Status.UNSUPPORTED, null, message, null, sourceEngine);
    }

    public static <T> EngineResult<T> networkError(@NonNull String message, @Nullable Throwable cause, @Nullable EngineType sourceEngine) {
        return new EngineResult<>(Status.NETWORK_ERROR, null, message, cause, sourceEngine);
    }

    public static <T> EngineResult<T> parseError(@NonNull String message, @Nullable Throwable cause, @Nullable EngineType sourceEngine) {
        return new EngineResult<>(Status.PARSE_ERROR, null, message, cause, sourceEngine);
    }

    public static <T> EngineResult<T> restricted(@NonNull String message, @Nullable Throwable cause, @Nullable EngineType sourceEngine) {
        return new EngineResult<>(Status.RESTRICTED, null, message, cause, sourceEngine);
    }

    public static <T> EngineResult<T> notFound(@NonNull String message, @Nullable Throwable cause, @Nullable EngineType sourceEngine) {
        return new EngineResult<>(Status.NOT_FOUND, null, message, cause, sourceEngine);
    }

    public static <T> EngineResult<T> requiresAuthentication(@NonNull String message, @Nullable Throwable cause, @Nullable EngineType sourceEngine) {
        return new EngineResult<>(Status.REQUIRES_AUTHENTICATION, null, message, cause, sourceEngine);
    }

    public static <T> EngineResult<T> failure(
            @NonNull Status status,
            @Nullable String message,
            @Nullable Throwable cause,
            @Nullable EngineType sourceEngine) {
        if (status == Status.SUCCESS) {
            throw new IllegalArgumentException("Use success() for Status.SUCCESS");
        }
        return new EngineResult<>(status, null, message, cause, sourceEngine);
    }

    @NonNull
    public Status getStatus() {
        return status;
    }

    public boolean isSuccess() {
        return status == Status.SUCCESS && data != null;
    }

    /**
     * Only transient/extraction/policy errors justify trying a fallback engine.
     * NOT_FOUND and REQUIRES_AUTHENTICATION must NOT trigger blind failover.
     */
    public boolean isRecoverableForFailover() {
        return status == Status.NETWORK_ERROR
                || status == Status.PARSE_ERROR
                || status == Status.RESTRICTED
                || status == Status.UNSUPPORTED;
    }

    /**
     * Failures indicating the engine's extractor is likely broken/throttled (feeds circuit breaker).
     */
    public boolean countsTowardCircuitBreaker() {
        return status == Status.PARSE_ERROR || status == Status.RESTRICTED;
    }

    @Nullable
    public T getData() {
        return data;
    }

    @Nullable
    public String getErrorMessage() {
        return errorMessage;
    }

    @Nullable
    public Throwable getCause() {
        return cause;
    }

    @Nullable
    public EngineType getSourceEngine() {
        return sourceEngine;
    }
}
