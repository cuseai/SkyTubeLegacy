package free.rm.skytube.gui.fragments.preferences;

import androidx.preference.ListPreference;

import free.rm.skytube.R;
import free.rm.skytube.businessobjects.YouTube.VideoStream.VideoQuality;
import free.rm.skytube.businessobjects.YouTube.VideoStream.VideoResolution;

/**
 * Preference fragment for streaming quality (hard-capped at 480p) and mobile network policy.
 */
public class NetworkPreferenceFragment extends BasePreferenceFragment {
    @Override
    public void onSharedPreferenceChanged(android.content.SharedPreferences sharedPreferences, String key) {
        // No-op
    }

    @Override
    protected void showPreferencesInternal(String rootKey) {
        addPreferencesFromResource(R.xml.preference_downloads);

        setupResolutionPref(R.string.pref_key_maximum_res);
        setupResolutionPref(R.string.pref_key_minimum_res);
        setupResolutionPref(R.string.pref_key_maximum_res_mobile);
        setupResolutionPref(R.string.pref_key_minimum_res_mobile);

        setupQualityPref(R.string.pref_key_video_quality);
        setupQualityPref(R.string.pref_key_video_quality_on_mobile);
    }

    private void setupResolutionPref(int keyResId) {
        ListPreference pref = findPreference(getString(keyResId));
        if (pref != null) {
            VideoResolution.setupListPreferences(pref);
        }
    }

    private void setupQualityPref(int keyResId) {
        ListPreference pref = findPreference(getString(keyResId));
        if (pref != null) {
            VideoQuality.setupListPreferences(pref);
        }
    }
}
