package free.rm.skytube.engine.api;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Paginated list of unified video items returned by a VideoEngine.
 */
public final class PagedVideos {
    private final List<VideoInfo> videos;
    private final PageToken nextPage;
    private final boolean hasNextPage;
    private final EngineType sourceEngine;

    public PagedVideos(
            @NonNull List<VideoInfo> videos,
            @Nullable PageToken nextPage,
            boolean hasNextPage,
            @NonNull EngineType sourceEngine) {
        this.videos = Collections.unmodifiableList(new ArrayList<>(videos));
        this.nextPage = nextPage;
        this.hasNextPage = hasNextPage && nextPage != null;
        this.sourceEngine = sourceEngine;
    }

    @NonNull
    public List<VideoInfo> getVideos() {
        return videos;
    }

    @Nullable
    public PageToken getNextPage() {
        return nextPage;
    }

    public boolean hasNextPage() {
        return hasNextPage;
    }

    @NonNull
    public EngineType getSourceEngine() {
        return sourceEngine;
    }
}
