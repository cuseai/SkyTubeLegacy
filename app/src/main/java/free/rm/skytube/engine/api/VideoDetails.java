package free.rm.skytube.engine.api;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Detailed metadata for a single video item.
 */
public final class VideoDetails {
    private final VideoInfo videoInfo;
    private final String description;
    private final Long likeCount;
    private final Long dislikeCount;

    public VideoDetails(
            @NonNull VideoInfo videoInfo,
            @Nullable String description,
            @Nullable Long likeCount,
            @Nullable Long dislikeCount) {
        this.videoInfo = videoInfo;
        this.description = description;
        this.likeCount = likeCount;
        this.dislikeCount = dislikeCount;
    }

    @NonNull
    public VideoInfo getVideoInfo() {
        return videoInfo;
    }

    @Nullable
    public String getDescription() {
        return description;
    }

    @Nullable
    public Long getLikeCount() {
        return likeCount;
    }

    @Nullable
    public Long getDislikeCount() {
        return dislikeCount;
    }
}
