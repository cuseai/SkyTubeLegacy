/*
 * SkyTube
 * Copyright (C) 2018  Ramon Mifsud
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

package free.rm.skytube.businessobjects.YouTube.POJOs;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;

import org.schabi.newpipe.extractor.stream.StreamInfo;

import java.io.Serializable;
import java.time.Duration;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.util.Locale;

import free.rm.skytube.R;
import free.rm.skytube.app.SkyTubeApp;
import free.rm.skytube.businessobjects.YouTube.newpipe.ChannelId;
import free.rm.skytube.businessobjects.YouTube.newpipe.NewPipeUtils;
import free.rm.skytube.businessobjects.YouTube.newpipe.VideoId;

import static free.rm.skytube.app.SkyTubeApp.getStr;

/**
 * Represents a YouTube video (VOD-only decoupled POJO).
 */
public class YouTubeVideo extends CardData implements Serializable {

	private YouTubeChannel channel;
	private Long likeCountNumber;
	private Long dislikeCountNumber;
	private int thumbsUpPercentage;
	private String duration;
	private int durationInSeconds = -1;
	private Long viewsCountInt;
	private transient ZonedDateTime publishDate;
	private String thumbnailMaxResUrl;
	private String language;
	private boolean isLiveStream;
	private Integer categoryId;

	public YouTubeVideo() {
	}

	public YouTubeVideo(String id, String title, String description, long durationInSeconds,
						YouTubeChannel channel, long viewCount, Instant publishDate,
						boolean publishDateExact, String thumbnailUrl) {
		this.id = id;
		this.title = title;
		this.description = description;
		setDurationInSeconds((int) durationInSeconds);
		if (viewCount >= 0) {
			setViewCount(viewCount);
		}
		if (publishDate != null) {
			setPublishTimestamp(publishDate.toEpochMilli());
		}
		setPublishTimestampExact(publishDateExact);
		this.thumbnailMaxResUrl = thumbnailUrl;
		this.thumbnailUrl = thumbnailUrl;
		this.channel = channel;
		this.thumbsUpPercentage = -1;
	}

	public void setCategoryId(Integer categoryId) {
		this.categoryId = categoryId;
	}

	public Integer getCategoryId() {
		return categoryId;
	}

	public void setViewCount(Long viewsCountInt) {
		this.viewsCountInt = viewsCountInt;
	}

	public void setThumbnailMaxResUrl(String thumbnailMaxResUrl) {
		this.thumbnailMaxResUrl = thumbnailMaxResUrl;
	}

	public void setLanguage(String language) {
		this.language = language;
	}

	public void setLiveStream(boolean liveStream) {
		this.isLiveStream = liveStream;
	}

	public void setThumbsUpPercentage(int thumbsUpPercentage) {
		this.thumbsUpPercentage = thumbsUpPercentage;
	}

	public VideoId getVideoId() {
		return new VideoId(id, getVideoUrl(), null);
	}

	public void setLikeDislikeCount(Long likedCountInt, Long dislikedCountInt) {
		this.thumbsUpPercentage = -1;

		final Long likes = filterNegative(likedCountInt);
		final Long dislikes = filterNegative(dislikedCountInt);

		if (likes != null && dislikes != null) {
			long totalVoteCount = likes + dislikes;
			if (totalVoteCount != 0) {
				this.thumbsUpPercentage = (int) Math.round((double) likes * 100 / totalVoteCount);
			}
		}
		this.likeCountNumber = likes;
		this.dislikeCountNumber = dislikes;
	}

	private static Long filterNegative(Long value) {
		if (value != null && value < 0) {
			return null;
		}
		return value;
	}

	public YouTubeChannel getChannel() {
		return channel;
	}

	public void setChannel(YouTubeChannel channel) {
		this.channel = channel;
	}

	public String getSafeChannelId() {
		return channel != null ? channel.getChannelId().getRawId() : null;
	}

	public String getSafeChannelName() {
		return channel != null ? channel.getTitle() : null;
	}

	public ChannelId getChannelId() {
		return channel != null ? channel.getChannelId() : null;
	}

	public String getChannelName() {
		return channel != null ? channel.getTitle() : "";
	}

	public boolean isThumbsUpPercentageSet() {
		return (thumbsUpPercentage >= 0);
	}

	public int getThumbsUpPercentage() {
		return thumbsUpPercentage;
	}

	public String getThumbsUpPercentageStr() {
		return thumbsUpPercentage >= 0 ? thumbsUpPercentage + "%" : null;
	}

	public String getLikeCount() {
		if (likeCountNumber != null) {
			return String.format(Locale.getDefault(), "%,d", likeCountNumber);
		}
		return null;
	}

	public Long getLikeCountNumber() {
		return likeCountNumber;
	}

	public String getDislikeCount() {
		if (dislikeCountNumber != null) {
			return String.format(Locale.getDefault(), "%,d", dislikeCountNumber);
		}
		return null;
	}

	public Long getDislikeCountNumber() {
		return dislikeCountNumber;
	}

	public String getDuration() {
		return duration;
	}

	public int getDurationInSeconds() {
		return durationInSeconds;
	}

	public String getViewsCount() {
		return viewsCountInt != null ? String.format(getStr(R.string.views), viewsCountInt) : null;
	}

	public Long getViewsCountInt() {
		return viewsCountInt;
	}

	public void setDurationInSeconds(String durationInSeconds) {
		this.durationInSeconds = (int) Duration.parse(durationInSeconds).toMillis() / 1000;
	}

	public void setDurationInSeconds(int durationInSeconds) {
		this.durationInSeconds = durationInSeconds;
		if (durationInSeconds == 0) {
			this.isLiveStream = true;
			this.duration = getStr(R.string.LIVE);
		} else {
			this.isLiveStream = false;
			this.duration = VideoDuration.toHumanReadableString(durationInSeconds);
		}
	}

	public YouTubeVideo updatePublishTimestampFromDate() {
		if (this.publishTimestamp == null && this.publishDate != null) {
			setPublishTimestamp(this.publishDate.toInstant().toEpochMilli());
		}
		return this;
	}

	public String getThumbnailMaxResUrl() {
		return thumbnailMaxResUrl;
	}

	public String getVideoUrl() {
		return String.format("https://youtu.be/%s", id);
	}

	public String getLanguage() {
		return language;
	}

	public boolean isLiveStream() {
		return isLiveStream;
	}

	public void shareVideo(Context context) {
		SkyTubeApp.shareUrl(context, getVideoUrl());
	}

	public void copyUrl(Context context) {
		SkyTubeApp.copyUrl(context, "Video URL", getVideoUrl());
	}

	public void updateFromStreamInfo(StreamInfo streamInfo) {
		if (streamInfo == null) {
			return;
		}
		final Long like = filterNegative(streamInfo.getLikeCount());
		final Long dislike = filterNegative(streamInfo.getDislikeCount());
		this.setLikeDislikeCount(like != null ? like : likeCountNumber, dislike != null ? dislike : dislikeCountNumber);

		final Long views = filterNegative(streamInfo.getViewCount());
		if (views != null) {
			this.setViewCount(views);
		}
		this.setDescription(NewPipeUtils.filterHtml(streamInfo.getDescription()));
	}

	/**
	 * Play the video URL in an external app/browser.
	 */
	public void playVideoExternally(Context context) {
		Intent browserIntent = new Intent(Intent.ACTION_VIEW, Uri.parse(getVideoUrl()));
		context.startActivity(browserIntent);
	}
}
