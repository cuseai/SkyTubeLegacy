package free.rm.skytube.gui.fragments;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.ActionBar;
import androidx.fragment.app.Fragment;

import free.rm.skytube.R;
import free.rm.skytube.app.EventBus;
import free.rm.skytube.app.SkyTubeApp;
import free.rm.skytube.businessobjects.Logger;
import free.rm.skytube.databinding.FragmentMainBinding;
import free.rm.skytube.gui.businessobjects.fragments.FragmentEx;

/**
 * Primary 1280x720 landscape home screen fragment hosting the toolbar (search, URL, settings)
 * and the trending videos grid directly without DrawerLayout or multi-tab ViewPager overhead.
 */
public class MainFragment extends FragmentEx {
	public static final String MOST_POPULAR_VIDEOS_FRAGMENT = "MainFragment.mostPopularVideosFragment";

	private FragmentMainBinding fragmentBinding;
	private MostPopularVideosFragment mostPopularVideosFragment;

	@Nullable
	@Override
	public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
							 @Nullable Bundle savedInstanceState) {
		fragmentBinding = FragmentMainBinding.inflate(inflater, container, false);

		setSupportActionBar(fragmentBinding.toolbar);
		ActionBar actionBar = getSupportActionBar();
		if (actionBar != null) {
			actionBar.setDisplayHomeAsUpEnabled(false);
			actionBar.setTitle(SkyTubeApp.getFragmentNames().getName(MOST_POPULAR_VIDEOS_FRAGMENT));
		}

		setHasOptionsMenu(true);

		Fragment existing = getChildFragmentManager().findFragmentByTag(MOST_POPULAR_VIDEOS_FRAGMENT);
		if (existing instanceof MostPopularVideosFragment) {
			mostPopularVideosFragment = (MostPopularVideosFragment) existing;
		} else {
			mostPopularVideosFragment = new MostPopularVideosFragment();
			getChildFragmentManager().beginTransaction()
					.replace(R.id.trending_container, mostPopularVideosFragment, MOST_POPULAR_VIDEOS_FRAGMENT)
					.commit();
		}

		EventBus.getInstance().registerMainFragment(this);
		return fragmentBinding.getRoot();
	}

	@Override
	public void onResume() {
		super.onResume();
		if (mostPopularVideosFragment != null) {
			mostPopularVideosFragment.onFragmentSelected();
		}
	}

	@Override
	public void onDestroyView() {
		fragmentBinding = null;
		super.onDestroyView();
	}

	public void refreshContent(EventBus.SettingChange settingChange) {
		Logger.i(this, "refreshContent called: %s", settingChange);
		if (settingChange == EventBus.SettingChange.CONTENT_COUNTRY) {
			ActionBar actionBar = getSupportActionBar();
			if (actionBar != null) {
				actionBar.setTitle(SkyTubeApp.getFragmentNames().getName(MOST_POPULAR_VIDEOS_FRAGMENT));
			}
			if (mostPopularVideosFragment != null) {
				mostPopularVideosFragment.onRefresh();
			}
		}
	}
}