/*
 * SkyTube
 * Copyright (C) 2015  Ramon Mifsud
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

package free.rm.skytube.businessobjects;

import free.rm.skytube.businessobjects.YouTube.GetYouTubeVideos;
import free.rm.skytube.businessobjects.YouTube.NewPipeVideoBySearch;
import free.rm.skytube.businessobjects.YouTube.newpipe.NewPipeTrendingItems;

/**
 * Represents a VOD video category/group (Trending or Search).
 */
public enum VideoCategory {
	/** Most popular / trending videos */
	MOST_POPULAR,
	/** Videos matching a search query */
	SEARCH_QUERY;

	public GetYouTubeVideos createGetYouTubeVideos() {
		switch (this) {
			case MOST_POPULAR:
				return new NewPipeTrendingItems();
			case SEARCH_QUERY:
				return new NewPipeVideoBySearch();
		}
		throw new UnsupportedOperationException("Unsupported VideoCategory: " + this);
	}
}
