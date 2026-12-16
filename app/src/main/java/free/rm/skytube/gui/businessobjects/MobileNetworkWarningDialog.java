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
import android.content.DialogInterface;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;

import free.rm.skytube.R;
import free.rm.skytube.app.SkyTubeApp;
import free.rm.skytube.app.enums.Policy;

/**
 * Dialog that warns the user if the device is connected to a metered mobile network before streaming.
 * Uses standard AndroidX AlertDialog without third-party material-dialogs dependency.
 */
public class MobileNetworkWarningDialog {

	private final Context context;
	private Runnable positiveCallback;
	private DialogInterface.OnCancelListener cancelListener;

	public MobileNetworkWarningDialog(@NonNull Context context) {
		this.context = context;
	}

	/**
	 * Display the dialog if on a metered network and policy is ASK.
	 *
	 * @param actionType Action Type (video streaming).
	 * @return Policy which needs to be followed: BLOCK, ALLOW, or ASK (dialog displayed).
	 */
	public Policy showAndGetStatus(ActionType actionType) {
		final Policy displayWarning = SkyTubeApp.getSettings().getWarningMeteredPolicy();

		if (SkyTubeApp.isActiveNetworkMetered()) {
			switch (displayWarning) {
				case BLOCK:
					Toast.makeText(context, R.string.metered_network_blocked_by_policy, Toast.LENGTH_LONG).show();
					if (cancelListener != null) {
						cancelListener.onCancel(null);
					}
					return Policy.BLOCK;
				case ALLOW:
					return Policy.ALLOW;
				case ASK:
					showDialog();
					return Policy.ASK;
			}
		}

		return Policy.ALLOW;
	}

	private void showDialog() {
		final CheckBox checkBox = new CheckBox(context);
		checkBox.setText(R.string.warning_metered_network_disable);

		int padPx = (int) (16 * context.getResources().getDisplayMetrics().density);
		LinearLayout container = new LinearLayout(context);
		container.setOrientation(LinearLayout.VERTICAL);
		container.setPadding(padPx, padPx / 2, padPx, 0);
		container.addView(checkBox);

		new AlertDialog.Builder(context)
				.setTitle(R.string.metered_network)
				.setMessage(R.string.warning_metered_network_play)
				.setView(container)
				.setPositiveButton(R.string.play_video, (dialog, which) -> {
					if (checkBox.isChecked()) {
						SkyTubeApp.getSettings().setWarningMobilePolicy(Policy.ALLOW);
					}
					if (positiveCallback != null) {
						positiveCallback.run();
					}
				})
				.setNegativeButton(R.string.cancel, (dialog, which) -> {
					if (checkBox.isChecked()) {
						SkyTubeApp.getSettings().setWarningMobilePolicy(Policy.BLOCK);
					}
					if (cancelListener != null) {
						cancelListener.onCancel(dialog);
					}
				})
				.setOnCancelListener(dialog -> {
					if (cancelListener != null) {
						cancelListener.onCancel(dialog);
					}
				})
				.show();
	}

	public MobileNetworkWarningDialog onPositive(@NonNull Runnable callback) {
		this.positiveCallback = callback;
		return this;
	}

	public MobileNetworkWarningDialog onNegativeOrCancel(@NonNull DialogInterface.OnCancelListener callback) {
		this.cancelListener = callback;
		return this;
	}

	public enum ActionType {
		/** User wants to stream/play video. */
		STREAM_VIDEO
	}
}
