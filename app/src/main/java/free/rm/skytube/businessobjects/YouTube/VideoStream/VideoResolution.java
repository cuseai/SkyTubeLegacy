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

package free.rm.skytube.businessobjects.YouTube.VideoStream;

import androidx.preference.ListPreference;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import free.rm.skytube.R;
import free.rm.skytube.app.SkyTubeApp;

/**
 * Video resolution (e.g. 480p).
 * Enforces a hard playback cap of 480p across UI options and stream selection.
 */
public enum VideoResolution {

	/** Unknown video resolution */
	RES_UNKNOWN	(-1, -1),
	RES_144P	(0, 144),
	RES_240P	(1, 240),
	RES_360P	(2, 360),
	RES_480P	(3, 480),
	/** 720p - HD (disallowed by 480p ceiling) */
	RES_720P	(4, 720),
	/** 1080p - HD (disallowed by 480p ceiling) */
	RES_1080P	(5, 1080),
	/** 1440p - QHD (disallowed by 480p ceiling) */
	RES_1440P	(6, 1440),
	/** 2160p - 4K (disallowed by 480p ceiling) */
	RES_2160P	(7, 2160);

	/** Hard maximum vertical pixel height allowed by the player. */
	public static final int MAX_ALLOWED_HEIGHT = 480;
	/** Hard maximum enum resolution allowed by the player. */
	public static final VideoResolution MAX_ALLOWED_RESOLUTION = RES_480P;
	/** Default video resolution ID (480p). */
	public static final int DEFAULT_VIDEO_RES_ID = RES_480P.id;

	private final int id;
	private final int verticalPixels;

	private static final Pattern NUMBERS = Pattern.compile("[0-9]+");

	VideoResolution(int id, int verticalPixels) {
		this.id = id;
		this.verticalPixels = verticalPixels;
	}

	public int getId() {
		return id;
	}

	public int getVerticalPixels() {
		return verticalPixels;
	}

	public boolean isAllowedWithinCap() {
		return verticalPixels > 0 && verticalPixels <= MAX_ALLOWED_HEIGHT;
	}

	public static VideoResolution clampToMaxAllowed(VideoResolution res) {
		if (res == null || res == RES_UNKNOWN) {
			return RES_UNKNOWN;
		}
		return res.verticalPixels > MAX_ALLOWED_HEIGHT ? MAX_ALLOWED_RESOLUTION : res;
	}

	@Override
	public String toString() {
		return verticalPixels + "p";
	}

	public VideoResolution getLowerVideoResolution() {
		if (this == RES_UNKNOWN) {
			return RES_UNKNOWN;
		}
		VideoResolution[] resList = VideoResolution.values();
		return resList[this.id];
	}

	public boolean isBetterQualityThan(VideoResolution other) {
		return this.ordinal() > other.ordinal();
	}

	public boolean isLessNetworkUsageThan(VideoResolution other) {
		return this != RES_UNKNOWN && this.ordinal() < other.ordinal();
	}

	public static VideoResolution fromHeight(int height) {
		if (height <= 0) {
			return RES_UNKNOWN;
		}
		for (VideoResolution res : VideoResolution.values()) {
			if (res.verticalPixels == height) {
				return res;
			}
		}
		// Map non-standard heights (e.g. 478p, 358p) conservatively to the exact bucket ceiling
		if (height <= 144) return RES_144P;
		if (height <= 240) return RES_240P;
		if (height <= 360) return RES_360P;
		if (height <= 480) return RES_480P;
		if (height <= 720) return RES_720P;
		if (height <= 1080) return RES_1080P;
		if (height <= 1440) return RES_1440P;
		return RES_2160P;
	}

	public static VideoResolution resolutionToVideoResolution(String resolution) {
		if (resolution == null || resolution.isEmpty()) {
			return RES_UNKNOWN;
		}
		VideoResolution[] resList = VideoResolution.values();

		Matcher matcher = NUMBERS.matcher(resolution);
		if (matcher.find()) {
			try {
				final int verticalPixel = Integer.parseInt(matcher.group());
				for (VideoResolution res : resList) {
					if (res.verticalPixels == verticalPixel) {
						return res;
					}
				}
				return fromHeight(verticalPixel);
			} catch (NumberFormatException ignored) {
				return RES_UNKNOWN;
			}
		}

		return RES_UNKNOWN;
	}

	public static VideoResolution videoResIdToVideoResolution(String resIdString) {
		if (resIdString == null || resIdString.isEmpty()) {
			return VideoResolution.RES_UNKNOWN;
		}
		try {
			int resId = Integer.parseInt(resIdString);
			for (VideoResolution res : VideoResolution.values()) {
				if (res.id == resId) {
					return res;
				}
			}
		} catch (NumberFormatException ignored) {
			return RES_UNKNOWN;
		}
		return RES_UNKNOWN;
	}

	private static List<VideoResolution> getAllowedResolutionsWithUnknown() {
		List<VideoResolution> allowed = new ArrayList<>();
		allowed.add(RES_UNKNOWN);
		for (VideoResolution res : VideoResolution.values()) {
			if (res.isAllowedWithinCap()) {
				allowed.add(res);
			}
		}
		return allowed;
	}

	/**
	 * Returns only resolutions allowed within the 480p ceiling (No preference, 144p..480p).
	 */
	public static String[] getAllVideoResolutionsNames() {
		List<VideoResolution> allowed = getAllowedResolutionsWithUnknown();
		String[] resStringList = new String[allowed.size()];
		resStringList[0] = SkyTubeApp.getStr(R.string.no_resolution_specified);
		for (int i = 1; i < allowed.size(); i++) {
			resStringList[i] = allowed.get(i).toString();
		}
		return resStringList;
	}

	/**
	 * Returns IDs for resolutions allowed within the 480p ceiling.
	 */
	public static String[] getAllVideoResolutionsIds() {
		List<VideoResolution> allowed = getAllowedResolutionsWithUnknown();
		String[] resStringList = new String[allowed.size()];
		for (int i = 0; i < allowed.size(); i++) {
			resStringList[i] = Integer.toString(allowed.get(i).id);
		}
		return resStringList;
	}

	public static void setupListPreferences(ListPreference preference) {
		if (preference != null) {
			preference.setEntries(VideoResolution.getAllVideoResolutionsNames());
			preference.setEntryValues(VideoResolution.getAllVideoResolutionsIds());
		}
	}
}
