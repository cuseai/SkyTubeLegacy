/*
 * SkyTube
 * Copyright (C) 2016  Ramon Mifsud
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

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ActivityInfo;
import android.media.AudioManager;
import android.os.Build;
import android.os.Bundle;
import android.view.KeyEvent;
import android.view.Menu;
import android.view.MenuItem;

import androidx.fragment.app.FragmentManager;
import androidx.fragment.app.FragmentTransaction;

import free.rm.skytube.R;
import free.rm.skytube.app.SkyTubeApp;
import free.rm.skytube.businessobjects.interfaces.YouTubePlayerActivityListener;
import free.rm.skytube.businessobjects.interfaces.YouTubePlayerFragmentInterface;
import free.rm.skytube.gui.businessobjects.YoutubePlayerMediaSession;
import free.rm.skytube.gui.businessobjects.fragments.FragmentEx;
import free.rm.skytube.gui.fragments.YouTubePlayerV2Fragment;

/**
 * Activity hosting {@link YouTubePlayerV2Fragment} (ExoPlayer) for video playback.
 */
public class YouTubePlayerActivity extends BaseActivity implements YouTubePlayerActivityListener {
	public static final String YOUTUBE_VIDEO_OBJ = "YouTubePlayerActivity.video_object";

	private FragmentEx videoPlayerFragment;
	private YouTubePlayerFragmentInterface fragmentListener;
	private YoutubePlayerMediaSession mediaSession = null;

	private boolean receiverRegistered = false;
	private final BroadcastReceiver playbackPauseReceiver = new BroadcastReceiver() {
		@Override
		public void onReceive(Context context, Intent intent) {
			if (fragmentListener != null && fragmentListener.isPlaying()) {
				fragmentListener.pause();
			}
		}
	};

	@Override
	protected void onCreate(Bundle savedInstanceState) {
		if (Build.VERSION.SDK_INT >= 21) {
			mediaSession = new YoutubePlayerMediaSession(this);
		}

		setTheme(R.style.NoActionBarActivityTheme);

		super.onCreate(savedInstanceState);
		setContentView(binding.getRoot());

		if (savedInstanceState == null) {
			installNewVideoPlayerFragment();
		} else {
			androidx.fragment.app.Fragment existing = getSupportFragmentManager().findFragmentById(R.id.fragment_container);
			if (existing instanceof FragmentEx && existing instanceof YouTubePlayerFragmentInterface) {
				videoPlayerFragment = (FragmentEx) existing;
				fragmentListener = (YouTubePlayerFragmentInterface) existing;
				if (mediaSession != null) {
					mediaSession.bindToPlayer(fragmentListener);
				}
			} else {
				installNewVideoPlayerFragment();
			}
		}

		registerPlaybackPauseReceiver(true);
	}

	private synchronized void registerPlaybackPauseReceiver(boolean register) {
		if (register != receiverRegistered) {
			if (register) {
				IntentFilter filter = new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY);
				registerReceiver(playbackPauseReceiver, filter);
			} else {
				unregisterReceiver(playbackPauseReceiver);
			}
			this.receiverRegistered = register;
		}
	}

	@Override
	public boolean onOptionsItemSelected(MenuItem item) {
		if (item.getItemId() == android.R.id.home) {
			if (fragmentListener != null) {
				fragmentListener.videoPlaybackStopped();
			}
			finish();
			return true;
		}
		return super.onOptionsItemSelected(item);
	}

	@Override
	public boolean onKeyDown(int keyCode, KeyEvent event) {
		if (Build.VERSION.SDK_INT < 21 && handleMediaKeyDown(keyCode)) {
			return true;
		}
		return super.onKeyDown(keyCode, event);
	}

	public boolean handleMediaKeyDown(int keyCode) {
		if (fragmentListener == null) {
			return false;
		}
		switch (keyCode) {
			case KeyEvent.KEYCODE_MEDIA_PLAY:
				fragmentListener.play();
				return true;
			case KeyEvent.KEYCODE_MEDIA_STOP:
			case KeyEvent.KEYCODE_MEDIA_PAUSE:
				fragmentListener.pause();
				return true;
			case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE:
				if (fragmentListener.isPlaying()) {
					fragmentListener.pause();
				} else {
					fragmentListener.play();
				}
				return true;
			default:
				return false;
		}
	}

	private void installNewVideoPlayerFragment() {
		videoPlayerFragment = new YouTubePlayerV2Fragment();
		fragmentListener = (YouTubePlayerFragmentInterface) videoPlayerFragment;

		if (mediaSession != null) {
			mediaSession.bindToPlayer(fragmentListener);
		}
		FragmentManager fragmentManager = getSupportFragmentManager();
		FragmentTransaction fragmentTransaction = fragmentManager.beginTransaction();
		fragmentTransaction.replace(R.id.fragment_container, videoPlayerFragment);
		fragmentTransaction.commit();
	}

	@Override
	protected void onStart() {
		if (mediaSession != null) {
			mediaSession.setActive(true);
		}
		super.onStart();

		String str = SkyTubeApp.getPreferenceManager().getString(
				getString(R.string.pref_key_screen_orientation),
				getString(R.string.pref_screen_landscape_value));
		int orientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE;

		if (str.equals(getString(R.string.pref_screen_landscape_value))) {
			orientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE;
		} else if (str.equals(getString(R.string.pref_screen_portrait_value))) {
			orientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT;
		} else if (str.equals(getString(R.string.pref_screen_sensor_value))) {
			orientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR;
		} else if (str.equals(getString(R.string.pref_screen_auto_value))) {
			orientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED;
		}

		setRequestedOrientation(orientation);
	}

	@Override
	protected void onStop() {
		if (mediaSession != null) {
			mediaSession.setActive(false);
		}
		super.onStop();
		setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED);
	}

	@Override
	public void onPanelClosed(int featureId, Menu menu) {
		super.onPanelClosed(featureId, menu);
		if (videoPlayerFragment instanceof YouTubePlayerV2Fragment) {
			((YouTubePlayerV2Fragment) videoPlayerFragment).onMenuClosed();
		}
	}

	@Override
	public void onBackPressed() {
		if (fragmentListener != null) {
			fragmentListener.videoPlaybackStopped();
		}
		super.onBackPressed();
	}



	@Override
	public void finish() {
		if (mediaSession != null) {
			mediaSession.release();
		}
		registerPlaybackPauseReceiver(false);
		super.finish();
	}
}
