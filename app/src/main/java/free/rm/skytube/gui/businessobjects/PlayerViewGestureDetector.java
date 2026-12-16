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

package free.rm.skytube.gui.businessobjects;

import android.content.Context;
import android.graphics.Rect;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.View;

import androidx.core.view.GestureDetectorCompat;

import free.rm.skytube.app.Settings;

/**
 * Gesture detector for PlayerView: detects single tap, double tap, seek, brightness, volume,
 * and video description drawer swipe.
 */
public abstract class PlayerViewGestureDetector implements View.OnTouchListener {

	private final GestureDetectorCompat     gestureDetector;
	private final PlayerViewGestureListener playerViewGestureListener;
	private final Settings 					settings;

	public PlayerViewGestureDetector(Context context, Settings settings) {
		this.settings = settings;
		playerViewGestureListener = new PlayerViewGestureListener();
		gestureDetector = new GestureDetectorCompat(context, playerViewGestureListener);
	}

	@Override
	public boolean onTouch(View v, MotionEvent event) {
		gestureDetector.onTouchEvent(event);

		if (event.getAction() == MotionEvent.ACTION_UP) {
			playerViewGestureListener.onSwipeGestureDone();
			onGestureDone();
		}

		return true;
	}

	public abstract boolean onSingleTap();

	public abstract void onDoubleTap();

	public abstract void onVideoDescriptionGesture();

	public abstract void onGestureDone();

	public abstract void adjustBrightness(double adjustPercent);

	public abstract void adjustVolumeLevel(double adjustPercent);

	public abstract void adjustVideoPosition(double adjustPercent, boolean forwardDirection);

	public abstract Rect getPlayerViewRect();

	private enum SwipeGestureType {
		NONE,
		BRIGHTNESS,
		VOLUME,
		SEEK,
		DESCRIPTION
	}

	private class PlayerViewGestureListener extends GestureDetector.SimpleOnGestureListener {

		SwipeGestureType currentGestureEvent = SwipeGestureType.NONE;

		private static final int SWIPE_THRESHOLD = 50;

		@Override
		public boolean onSingleTapConfirmed(MotionEvent e) {
			return onSingleTap();
		}

		@Override
		public boolean onDoubleTap(MotionEvent e) {
			PlayerViewGestureDetector.this.onDoubleTap();
			return false;
		}

		@Override
		public boolean onScroll(MotionEvent startEvent, MotionEvent endEvent, float distanceX, float distanceY) {
			currentGestureEvent = getSwipeGestureType(startEvent, endEvent);

			if (currentGestureEvent != SwipeGestureType.NONE) {
				double  yDistance = endEvent.getY() - startEvent.getY();
				double  xDistance = endEvent.getX() - startEvent.getX();
				Rect    playerViewRect = getPlayerViewRect();

				if (currentGestureEvent == SwipeGestureType.DESCRIPTION) {
					onVideoDescriptionGesture();
				} else if (currentGestureEvent == SwipeGestureType.BRIGHTNESS) {
					double percent = yDistance / (getBrightnessRect(playerViewRect).height() / 2f) * -1f;
					adjustBrightness(percent);
				} else if (currentGestureEvent == SwipeGestureType.VOLUME) {
					double percent = yDistance / (getVolumeRect(playerViewRect).height() / 2f) * -1f;
					adjustVolumeLevel(percent);
				} else if (currentGestureEvent == SwipeGestureType.SEEK) {
					double percent = xDistance / getPlayerViewRect().width();
					adjustVideoPosition(percent, distanceX < 0);
				}
			}

			return false;
		}

		void onSwipeGestureDone() {
			currentGestureEvent = SwipeGestureType.NONE;
		}

		private SwipeGestureType getSwipeGestureType(MotionEvent startEvent, MotionEvent currentEvent) {
			if (currentGestureEvent != SwipeGestureType.NONE) {
				return currentGestureEvent;
			}

			final float startX = startEvent.getX();
			final float startY = startEvent.getY();
			final float currentX = currentEvent.getX();
			final float currentY = currentEvent.getY();
			final float diffY = startY - currentY;
			final Rect  playerViewRect = getPlayerViewRect();

			if (Math.abs(currentX - startX) >= SWIPE_THRESHOLD && Math.abs(currentX - startX) > Math.abs(currentY - startY)) {
				return SwipeGestureType.SEEK;
			} else if (Math.abs(currentY - startY) >= SWIPE_THRESHOLD) {
				if (getDescriptionRect(playerViewRect).contains((int) startX, (int) startY) && diffY > 0) {
					return SwipeGestureType.DESCRIPTION;
				} else if (getBrightnessRect(playerViewRect).contains((int) startX, (int) startY)) {
					return settings.isSwitchVolumeAndBrightness() ? SwipeGestureType.VOLUME : SwipeGestureType.BRIGHTNESS;
				} else if (getVolumeRect(playerViewRect).contains((int) startX, (int) startY)) {
					return settings.isSwitchVolumeAndBrightness() ? SwipeGestureType.BRIGHTNESS : SwipeGestureType.VOLUME;
				}
			}

			return SwipeGestureType.NONE;
		}

		private Rect getBrightnessRect(final Rect playerViewRect) {
			return new Rect(playerViewRect.right / 2, (int)(playerViewRect.bottom * 0.2),
					playerViewRect.right, playerViewRect.bottom);
		}

		private Rect getVolumeRect(final Rect playerViewRect) {
			return new Rect(0, (int)(playerViewRect.bottom * 0.2),
					playerViewRect.right / 2, playerViewRect.bottom);
		}

		private Rect getDescriptionRect(final Rect playerViewRect) {
			return new Rect(0, (int) (playerViewRect.bottom - (playerViewRect.bottom * 0.2)),
					playerViewRect.right, playerViewRect.bottom);
		}
	}
}
