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

package free.rm.skytube.gui.businessobjects;

import android.content.Context;
import android.net.Uri;

import androidx.annotation.Nullable;

import com.google.android.exoplayer2.C;
import com.google.android.exoplayer2.ExoPlayer;
import com.google.android.exoplayer2.Format;
import com.google.android.exoplayer2.source.ExtractorMediaSource;
import com.google.android.exoplayer2.source.MediaSource;
import com.google.android.exoplayer2.source.MergingMediaSource;
import com.google.android.exoplayer2.source.SingleSampleMediaSource;
import com.google.android.exoplayer2.upstream.DefaultBandwidthMeter;
import com.google.android.exoplayer2.upstream.DefaultDataSourceFactory;
import com.google.android.exoplayer2.upstream.DefaultHttpDataSource;
import com.google.android.exoplayer2.upstream.DefaultHttpDataSourceFactory;
import com.google.android.exoplayer2.upstream.DefaultLoadErrorHandlingPolicy;

import org.schabi.newpipe.extractor.MediaFormat;
import org.schabi.newpipe.extractor.stream.StreamInfo;
import org.schabi.newpipe.extractor.stream.SubtitlesStream;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

import free.rm.skytube.businessobjects.Logger;

/**
 * Builds ExoPlayer MediaSource graphs supporting progressive streams, separated video+audio
 * {@link MergingMediaSource}, subtitles, and custom HTTP request headers for dual-engine playback.
 */
public class DatasourceBuilder {
    private static final String DEFAULT_USER_AGENT = "ST. Agent";
    private static final int MINIMUM_LOADABLE_RETRY_COUNT = 6;

    private final Context context;
    private final ExoPlayer player;
    private final DefaultBandwidthMeter bandwidthMeter = new DefaultBandwidthMeter();

    public DatasourceBuilder(Context context, ExoPlayer player) {
        this.context = context.getApplicationContext();
        this.player = player;
    }

    public void play(Uri videoUri, @Nullable Uri audioUri) {
        play(videoUri, audioUri, null, null);
    }

    public void play(Uri videoUri, @Nullable Uri audioUri, @Nullable StreamInfo streamInfo) {
        play(videoUri, audioUri, streamInfo, null);
    }

    public void play(Uri videoUri,
                     @Nullable Uri audioUri,
                     @Nullable StreamInfo streamInfo,
                     @Nullable Map<String, String> headers) {
        DefaultDataSourceFactory dataSourceFactory = createDataSourceFactory(headers);
        SingleSampleMediaSource.Factory singleSampleFactory = new SingleSampleMediaSource.Factory(dataSourceFactory);
        ExtractorMediaSource.Factory extFactory = new ExtractorMediaSource.Factory(dataSourceFactory)
                .setLoadErrorHandlingPolicy(new DefaultLoadErrorHandlingPolicy(MINIMUM_LOADABLE_RETRY_COUNT));

        List<MediaSource> subtitles = null;
        if (streamInfo != null && streamInfo.getSubtitles() != null) {
            subtitles = streamInfo.getSubtitles().stream()
                    .filter(s -> s != null && s.getUrl() != null && s.getFormat() != null && s.getLocale() != null)
                    .map(s -> convertSubtitle(singleSampleFactory, s))
                    .collect(Collectors.toList());
        }
        List<MediaSource> sources = createSources(extFactory, videoUri, audioUri, subtitles);
        preparePlayer(sources);
    }

    private DefaultDataSourceFactory createDataSourceFactory(@Nullable Map<String, String> headers) {
        String userAgent = DEFAULT_USER_AGENT;
        if (headers != null) {
            for (Map.Entry<String, String> entry : headers.entrySet()) {
                if ("User-Agent".equalsIgnoreCase(entry.getKey()) && entry.getValue() != null && !entry.getValue().isEmpty()) {
                    userAgent = entry.getValue();
                    break;
                }
            }
        }
        DefaultHttpDataSourceFactory httpFactory = new DefaultHttpDataSourceFactory(
                userAgent,
                bandwidthMeter,
                DefaultHttpDataSource.DEFAULT_CONNECT_TIMEOUT_MILLIS,
                DefaultHttpDataSource.DEFAULT_READ_TIMEOUT_MILLIS,
                true
        );
        if (headers != null && !headers.isEmpty()) {
            for (Map.Entry<String, String> entry : headers.entrySet()) {
                if (entry.getKey() != null && entry.getValue() != null && !"User-Agent".equalsIgnoreCase(entry.getKey())) {
                    httpFactory.getDefaultRequestProperties().set(entry.getKey(), entry.getValue());
                }
            }
        }
        return new DefaultDataSourceFactory(context, bandwidthMeter, httpFactory);
    }

    private MediaSource convertSubtitle(SingleSampleMediaSource.Factory factory, SubtitlesStream subtitlesStream) {
        MediaFormat format = subtitlesStream.getFormat();
        String language = subtitlesStream.getLocale().getLanguage();
        Format exoFormat = Format.createTextSampleFormat(null, format.getMimeType(), C.SELECTION_FLAG_AUTOSELECT, language);
        return factory.createMediaSource(Uri.parse(subtitlesStream.getUrl()), exoFormat, C.TIME_UNSET);
    }

    private List<MediaSource> createSources(ExtractorMediaSource.Factory extFactory,
                                            Uri videoUri,
                                            @Nullable Uri audioUri,
                                            @Nullable List<MediaSource> subtitles) {
        Objects.requireNonNull(videoUri, "videoUri is required");
        Logger.i(this, "Create datasources for video=%s audio=%s", videoUri, audioUri);
        List<MediaSource> sources = new ArrayList<>();
        sources.add(extFactory.createMediaSource(videoUri));
        if (audioUri != null) {
            sources.add(extFactory.createMediaSource(audioUri));
        }
        if (subtitles != null && !subtitles.isEmpty()) {
            sources.addAll(subtitles);
        }
        return sources;
    }

    private void preparePlayer(List<MediaSource> sources) {
        Objects.requireNonNull(sources, "sources");
        if (sources.isEmpty()) {
            return;
        }
        if (sources.size() == 1) {
            player.prepare(sources.get(0));
        } else {
            MergingMediaSource merged = new MergingMediaSource(sources.toArray(new MediaSource[0]));
            player.prepare(merged);
        }
    }
}
