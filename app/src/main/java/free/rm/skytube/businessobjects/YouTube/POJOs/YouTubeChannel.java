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

import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

import free.rm.skytube.businessobjects.YouTube.newpipe.ChannelId;

/**
 * Lightweight YouTube Channel metadata POJO attached to video items.
 */
public class YouTubeChannel extends CardData implements Serializable {
	private String bannerUrl;
	private long subscriberCount;
	private final List<String> tags;

	public YouTubeChannel() {
		this.tags = new ArrayList<>();
	}

	public YouTubeChannel(String id, String title) {
		this();
		this.id = id;
		this.title = title;
	}

	public YouTubeChannel(String id, String title, String description, String thumbnailUrl,
						  String bannerUrl, long subscriberCount, List<String> tags) {
		this.id = id;
		this.title = title;
		this.description = description;
		this.thumbnailUrl = thumbnailUrl;
		this.bannerUrl = bannerUrl;
		this.subscriberCount = subscriberCount;
		this.tags = tags != null ? tags : new ArrayList<>();
	}

	public ChannelId getChannelId() {
		return new ChannelId(id);
	}

	public String getBannerUrl() {
		return bannerUrl;
	}

	public long getSubscriberCount() {
		return subscriberCount;
	}

	public List<String> getTags() {
		return tags;
	}

	public String getChannelUrl() {
		return getChannelId().toURL();
	}
}
