package free.rm.skytube.engine.api;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Engine-agnostic video card metadata model.
 */
public final class VideoInfo {
    private final String id;
    private final String title;
    private final String channelName;
    private final String channelId;
    private final long durationSeconds;
    private final long viewCount;
    private final Long publishedTimestampMs;
    private final boolean publishDateExact;
    private final String thumbnailUrl;
    private final boolean live;
    private final EngineType sourceEngine;

    public VideoInfo(
            @NonNull String id,
            @NonNull String title,
            @Nullable String channelName,
            @Nullable String channelId,
            long durationSeconds,
            long viewCount,
            @Nullable Long publishedTimestampMs,
            boolean publishDateExact,
            @Nullable String thumbnailUrl,
            boolean live,
            @NonNull EngineType sourceEngine) {
        this.id = id;
        this.title = title;
        this.channelName = channelName;
        this.channelId = channelId;
        this.durationSeconds = durationSeconds;
        this.viewCount = viewCount;
        this.publishedTimestampMs = publishedTimestampMs;
        this.publishDateExact = publishDateExact;
        this.thumbnailUrl = thumbnailUrl;
        this.live = live;
        this.sourceEngine = sourceEngine;
    }

    @NonNull
    public String getId() {
        return id;
    }

    @NonNull
    public String getTitle() {
        return title;
    }

    @Nullable
    public String getChannelName() {
        return channelName;
    }

    @Nullable
    public String getChannelId() {
        return channelId;
    }

    public long getDurationSeconds() {
        return durationSeconds;
    }

    public long getViewCount() {
        return viewCount;
    }

    @Nullable
    public Long getPublishedTimestampMs() {
        return publishedTimestampMs;
    }

    public boolean isPublishDateExact() {
        return publishDateExact;
    }

    @Nullable
    public String getThumbnailUrl() {
        return thumbnailUrl;
    }

    public boolean isLive() {
        return live;
    }

    @NonNull
    public EngineType getSourceEngine() {
        return sourceEngine;
    }
}
