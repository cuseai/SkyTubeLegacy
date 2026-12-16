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

package free.rm.skytube.gui.activities;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.os.Bundle;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.widget.SearchView;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import androidx.fragment.app.FragmentTransaction;

import free.rm.skytube.BuildConfig;
import free.rm.skytube.R;
import free.rm.skytube.app.EventBus;
import free.rm.skytube.app.SkyTubeApp;
import free.rm.skytube.businessobjects.Logger;
import free.rm.skytube.databinding.DialogEnterVideoUrlBinding;
import free.rm.skytube.gui.businessobjects.fragments.FragmentEx;
import free.rm.skytube.gui.fragments.MainFragment;
import free.rm.skytube.gui.fragments.SearchVideoGridFragment;

/**
 * Main launcher activity holding {@link MainFragment} and {@link SearchVideoGridFragment}.
 */
public class MainActivity extends BaseActivity {

	private static final String MAIN_FRAGMENT = "MainActivity.MainFragment";
	private static final String SEARCH_FRAGMENT = "MainActivity.SearchFragment";

	private static final String MAIN_FRAGMENT_TAG = MAIN_FRAGMENT + ".Tag";
	private static final String SEARCH_FRAGMENT_TAG = SEARCH_FRAGMENT + ".Tag";
	private static final String[] FRAGMENTS = {MAIN_FRAGMENT, SEARCH_FRAGMENT};

	@Override
	protected void onCreate(Bundle savedInstanceState) {
		super.onCreate(savedInstanceState);
		Logger.i(this, "AppID: %s - flavor: %s buildType: %s version: %s (%s)",
				BuildConfig.APPLICATION_ID, BuildConfig.FLAVOR, BuildConfig.BUILD_TYPE,
				BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE);

		setContentView(binding.getRoot());
		onLayoutSet();

		if (binding.fragmentContainer != null) {
			initMainFragment();
		}
	}

	@Override
	protected void onNewIntent(Intent intent) {
		super.onNewIntent(intent);
		setIntent(intent);
		initMainFragment();
	}

	private void initMainFragment() {
		MainFragment mainFragment = getMainFragment();
		if (mainFragment == null) {
			mainFragment = new MainFragment();
			getSupportFragmentManager().beginTransaction()
					.add(R.id.fragment_container, mainFragment, MAIN_FRAGMENT_TAG)
					.commit();
		}
	}

	@Override
	protected void onSaveInstanceState(@NonNull Bundle outState) {
		super.onSaveInstanceState(outState);

		final FragmentManager supportFragmentManager = getSupportFragmentManager();
		for (String fragmentName : FRAGMENTS) {
			Fragment fragment = supportFragmentManager.findFragmentByTag(fragmentName + ".Tag");
			if (fragment != null && fragment.isVisible()) {
				putFragment(supportFragmentManager, outState, fragmentName, fragment);
			}
		}
	}

	private void putFragment(FragmentManager fragmentManager, Bundle bundle, @NonNull String key,
							 @NonNull Fragment fragment) {
		if (fragment.getParentFragmentManager() != fragmentManager) {
			Logger.e(MainActivity.this, "Unexpected FragmentManager for key=" + key);
		} else {
			fragmentManager.putFragment(bundle, key, fragment);
		}
	}

	private MainFragment getMainFragment() {
		Fragment fragment = getSupportFragmentManager().findFragmentByTag(MAIN_FRAGMENT_TAG);
		if (fragment instanceof MainFragment) {
			return (MainFragment) fragment;
		}
		return null;
	}

	@Override
	public boolean onCreateOptionsMenu(final Menu menu) {
		super.onCreateOptionsMenu(menu);
		getMenuInflater().inflate(R.menu.main_activity_menu, menu);

		onOptionsMenuCreated(menu);

		final MenuItem searchItem = menu.findItem(R.id.menu_search);
		final SearchView searchView = (SearchView) searchItem.getActionView();
		if (searchView != null) {
			searchView.setQueryHint(getString(R.string.search_videos));
			searchView.setOnQueryTextListener(new SearchView.OnQueryTextListener() {
				@Override
				public boolean onQueryTextChange(final String newText) {
					return newText != null;
				}

				@Override
				public boolean onQueryTextSubmit(String query) {
					if (query != null && !query.trim().isEmpty()) {
						displaySearchResults(query.trim(), searchView);
					}
					return true;
				}
			});
		}

		return true;
	}

	@Override
	public boolean onOptionsItemSelected(MenuItem item) {
		int itemId = item.getItemId();
		if (itemId == R.id.menu_preferences) {
			Intent i = new Intent(this, PreferencesActivity.class);
			startActivity(i);
			return true;
		} else if (itemId == R.id.menu_enter_video_url) {
			displayEnterVideoUrlDialog();
			return true;
		} else if (itemId == android.R.id.home) {
			Fragment mainFragment = getMainFragment();
			if (mainFragment == null || !mainFragment.isVisible()) {
				onBackPressed();
				return true;
			}
		}

		return super.onOptionsItemSelected(item);
	}

	private void displayEnterVideoUrlDialog() {
		final DialogEnterVideoUrlBinding dialogBinding = DialogEnterVideoUrlBinding.inflate(getLayoutInflater());

		new AlertDialog.Builder(this)
				.setView(dialogBinding.getRoot())
				.setTitle(R.string.enter_video_url)
				.setPositiveButton(R.string.play, (dialog, which) -> {
					final String videoUrl = dialogBinding.dialogUrlEdittext.getText().toString();
					SkyTubeApp.openUrl(MainActivity.this, videoUrl, true);
				})
				.setNegativeButton(R.string.cancel, null)
				.show();

		dialogBinding.dialogUrlEdittext.setText(getNonEmptyClipboardText());
		dialogBinding.dialogUrlClearButton.setOnClickListener(v ->
				dialogBinding.dialogUrlEdittext.setText(""));
	}

	private String getNonEmptyClipboardText() {
		CharSequence charSequence = getClipboardItem();
		if (charSequence != null) {
			String trimmed = charSequence.toString().trim();
			if (!trimmed.isEmpty()) {
				return trimmed;
			}
		}
		return "https://youtu.be/";
	}

	private CharSequence getClipboardItem() {
		CharSequence clipboardText = null;
		ClipboardManager clipboardManager = ContextCompat.getSystemService(this, ClipboardManager.class);
		if (clipboardManager != null && clipboardManager.hasPrimaryClip()) {
			ClipData primaryClip = clipboardManager.getPrimaryClip();
			if (primaryClip != null && primaryClip.getItemCount() > 0) {
				clipboardText = primaryClip.getItemAt(0).coerceToText(this);
			}
		}
		return clipboardText;
	}

	@Override
	public void onBackPressed() {
		if (shouldMinimizeOnBack()) {
			MainFragment mainFragment = getMainFragment();
			if (mainFragment != null && mainFragment.isVisible()) {
				Intent startMain = new Intent(Intent.ACTION_MAIN);
				startMain.addCategory(Intent.CATEGORY_HOME);
				startMain.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
				startActivity(startMain);
			} else {
				super.onBackPressed();
			}
		}
	}

	private void switchToFragment(FragmentEx fragment, boolean addToBackStack, String tag) {
		FragmentManager manager = getSupportFragmentManager();
		if (manager.isDestroyed()) {
			Logger.e(this, "FragmentManager is destroyed, unable to add " + fragment);
			return;
		}
		FragmentTransaction transaction = manager.beginTransaction();
		transaction.replace(R.id.fragment_container, fragment, tag);
		if (addToBackStack) {
			transaction.addToBackStack(null);
		}
		transaction.commit();
	}

	private void displaySearchResults(String query, @NonNull final View searchView) {
		searchView.clearFocus();

		SearchVideoGridFragment searchVideoGridFragment = new SearchVideoGridFragment();
		Bundle bundle = new Bundle();
		bundle.putString(SearchVideoGridFragment.QUERY, query);
		searchVideoGridFragment.setArguments(bundle);
		switchToFragment(searchVideoGridFragment, true, SEARCH_FRAGMENT_TAG);
	}
}
