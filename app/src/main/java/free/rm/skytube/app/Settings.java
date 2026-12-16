/*
 * SkyTube
 * Copyright (C) 2019 Zsombor Gegesy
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

package free.rm.skytube.app;

import android.content.SharedPreferences;
import android.os.Build;

import androidx.annotation.StringRes;
import androidx.preference.PreferenceManager;

import java.util.Locale;

import free.rm.skytube.R;
import free.rm.skytube.app.enums.Policy;
import free.rm.skytube.businessobjects.Logger;
import free.rm.skytube.businessobjects.YouTube.VideoStream.VideoQuality;
import free.rm.skytube.businessobjects.YouTube.VideoStream.VideoResolution;

/**
 * Type safe wrapper to access VOD playback and network preferences.
 */
public class Settings {
    private final SkyTubeApp app;

    Settings(SkyTubeApp app) {
        this.app = app;
    }

    void migrate() {
        SharedPreferences sharedPreferences = getSharedPreferences();
        migrate(sharedPreferences, "pref_preferred_resolution", R.string.pref_key_maximum_res);
        migrate(sharedPreferences, "pref_preferred_resolution_mobile", R.string.pref_key_maximum_res_mobile);
        setDefault(sharedPreferences, R.string.pref_key_video_quality, VideoQuality.BEST_QUALITY.name());
        setDefault(sharedPreferences, R.string.pref_key_video_quality_on_mobile, VideoQuality.LEAST_BANDWIDTH.name());
        setDefault(sharedPreferences, R.string.pref_key_use_newer_formats, Build.VERSION.SDK_INT >= 16);
        setDefault(sharedPreferences, R.string.pref_key_playback_speed, "1.0");
        clampResolutionPreference(sharedPreferences, R.string.pref_key_maximum_res);
        clampResolutionPreference(sharedPreferences, R.string.pref_key_minimum_res);
        clampResolutionPreference(sharedPreferences, R.string.pref_key_maximum_res_mobile);
        clampResolutionPreference(sharedPreferences, R.string.pref_key_minimum_res_mobile);
    }

    private void clampResolutionPreference(SharedPreferences sharedPreferences, @StringRes int key) {
        String keyStr = app.getString(key);
        String val = sharedPreferences.getString(keyStr, null);
        if (val != null) {
            VideoResolution res = VideoResolution.videoResIdToVideoResolution(val);
            VideoResolution clamped = VideoResolution.clampToMaxAllowed(res);
            if (clamped != res) {
                sharedPreferences.edit().putString(keyStr, Integer.toString(clamped.getId())).apply();
            }
        }
    }

    private void migrate(SharedPreferences sharedPreferences, String oldKey, @StringRes int newKey) {
        String oldValue = sharedPreferences.getString(oldKey, null);
        if (oldValue != null) {
            String newKeyStr = app.getString(newKey);
            Logger.i(this, "Migrate %s : %s into %s", oldKey, oldValue, newKeyStr);
            final SharedPreferences.Editor editor = sharedPreferences.edit();
            editor.putString(newKeyStr, oldValue);
            editor.remove(oldKey);
            editor.commit();
        }
    }

    private void setDefault(SharedPreferences sharedPreferences, @StringRes int key, Object defaultValue) {
        String keyStr = app.getString(key);
        if (!sharedPreferences.contains(keyStr)) {
            final SharedPreferences.Editor editor = sharedPreferences.edit();
            Logger.i(this, "Set default %s to %s", keyStr, defaultValue);
            if (defaultValue instanceof String) {
                editor.putString(keyStr, (String) defaultValue);
            } else if (defaultValue instanceof Boolean) {
                editor.putBoolean(keyStr, (Boolean) defaultValue);
            } else {
                throw new IllegalArgumentException("Default value is " + defaultValue + " for " + keyStr);
            }
            editor.commit();
        }
    }

    public String getStr(int stringResId) {
        return app.getString(stringResId);
    }

    public Policy getWarningMeteredPolicy() {
        String currentValue = getSharedPreferences().getString(getStr(R.string.pref_key_mobile_network_usage_policy),
                getStr(R.string.pref_metered_network_usage_value_ask));
        try {
            return Policy.valueOf(currentValue.toUpperCase(Locale.US));
        } catch (IllegalArgumentException e) {
            return Policy.ASK;
        }
    }

    public String getPreferredContentCountry() {
        String defaultCountryCode = Locale.getDefault().getCountry();
        String code = getPreference(R.string.pref_key_default_content_country, "");
        return (code != null && !code.isEmpty()) ? code : defaultCountryCode;
    }

    public VideoResolution getMaximumVideoResolution(boolean onMetered) {
        SharedPreferences prefs = getSharedPreferences();
        String maxResIdValue = prefs.getString(getStr(R.string.pref_key_maximum_res),
                Integer.toString(VideoResolution.DEFAULT_VIDEO_RES_ID));
        if (onMetered) {
            maxResIdValue = prefs.getString(getStr(R.string.pref_key_maximum_res_mobile), maxResIdValue);
        }
        return VideoResolution.clampToMaxAllowed(VideoResolution.videoResIdToVideoResolution(maxResIdValue));
    }

    public VideoResolution getMinimumVideoResolution(boolean onMetered) {
        SharedPreferences prefs = getSharedPreferences();
        String minResIdValue = prefs.getString(getStr(R.string.pref_key_minimum_res), null);
        if (onMetered) {
            minResIdValue = prefs.getString(getStr(R.string.pref_key_minimum_res_mobile), minResIdValue);
        }
        return VideoResolution.clampToMaxAllowed(VideoResolution.videoResIdToVideoResolution(minResIdValue));
    }

    public VideoQuality getVideoQuality(boolean onMetered) {
        SharedPreferences prefs = getSharedPreferences();
        String qualityValue = prefs.getString(getStr(R.string.pref_key_video_quality), VideoQuality.BEST_QUALITY.name());
        if (onMetered) {
            qualityValue = prefs.getString(getStr(R.string.pref_key_video_quality_on_mobile), qualityValue);
        }
        if ("LEAST_BANDWITH".equals(qualityValue)) {
            return VideoQuality.LEAST_BANDWIDTH;
        }
        if (qualityValue != null) {
            try {
                return VideoQuality.valueOf(qualityValue);
            } catch (IllegalArgumentException ignored) {
            }
        }
        return VideoQuality.BEST_QUALITY;
    }

    public boolean isUseNewFormats() {
        return getSharedPreferences().getBoolean(getStr(R.string.pref_key_use_newer_formats), true);
    }

    /**
     * Gets the policy which defines the desired video resolution by the user in the app preferences.
     * Always enforces the global 480p maximum resolution ceiling.
     */
    public StreamSelectionPolicy getDesiredVideoResolution(boolean onMetered) {
        return new StreamSelectionPolicy(
                isUseNewFormats(),
                getMaximumVideoResolution(onMetered),
                getMinimumVideoResolution(onMetered),
                getVideoQuality(onMetered));
    }

    public StreamSelectionPolicy getDesiredVideoResolution() {
        return getDesiredVideoResolution(SkyTubeApp.isActiveNetworkMetered());
    }

    public void setWarningMobilePolicy(Policy warnPolicy) {
        setPreference(R.string.pref_key_mobile_network_usage_policy, warnPolicy.name().toLowerCase(Locale.US));
    }

    public boolean isDisableGestures() {
        return getPreference(R.string.pref_key_disable_screen_gestures, false);
    }

    public void setDisableGestures(boolean disableGestures) {
        setPreference(R.string.pref_key_disable_screen_gestures, disableGestures);
    }

    public boolean isSwitchVolumeAndBrightness() {
        return getPreference(R.string.pref_key_switch_volume_and_brightness, false);
    }

    public float getDefaultPlaybackSpeed() {
        try {
            return Float.parseFloat(getPreference(R.string.pref_key_playback_speed, "1.0"));
        } catch (NumberFormatException nfe) {
            return 1.0F;
        }
    }

    private void setPreference(@StringRes int resId, boolean value) {
        setPreference(getStr(resId), value);
    }

    private void setPreference(String key, boolean value) {
        getSharedPreferences().edit().putBoolean(key, value).apply();
    }

    private void setPreference(String preferenceName, String value) {
        getSharedPreferences().edit().putString(preferenceName, value).apply();
    }

    private void setPreference(@StringRes int resId, String value) {
        setPreference(getStr(resId), value);
    }

    private String getPreference(@StringRes int resId, String defaultValue) {
        return getSharedPreferences().getString(SkyTubeApp.getStr(resId), defaultValue);
    }

    private boolean getPreference(@StringRes int resId, boolean defaultValue) {
        return getSharedPreferences().getBoolean(SkyTubeApp.getStr(resId), defaultValue);
    }

    private SharedPreferences getSharedPreferences() {
        return PreferenceManager.getDefaultSharedPreferences(app);
    }
}
