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

package free.rm.skytube.gui.businessobjects.adapters;

import android.content.Context;
import android.view.View;

import androidx.annotation.MenuRes;
import androidx.annotation.NonNull;
import androidx.appcompat.widget.PopupMenu;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.bumptech.glide.request.RequestOptions;

import java.io.Serializable;

import free.rm.skytube.R;
import free.rm.skytube.businessobjects.YouTube.POJOs.CardData;
import free.rm.skytube.businessobjects.YouTube.POJOs.YouTubeVideo;
import free.rm.skytube.databinding.VideoCellBinding;
import free.rm.skytube.gui.businessobjects.MainActivityListener;
import free.rm.skytube.gui.businessobjects.YouTubePlayer;

/**
 * ViewHolder for 1280x720 landscape video grid cards with 320x180 thumbnail sizing and focus support.
 */
public class GridViewHolder extends RecyclerView.ViewHolder implements Serializable {
	private static final int THUMB_WIDTH_PX = 320;
	private static final int THUMB_HEIGHT_PX = 180;

	private CardData currentCard = null;
	private Context context = null;
	private MainActivityListener mainActivityListener;

	private final transient VideoCellBinding binding;

	GridViewHolder(@NonNull VideoCellBinding binding, MainActivityListener listener) {
		super(binding.getRoot());

		this.binding = binding;
		this.mainActivityListener = listener;

		View.OnClickListener playClickListener = v -> {
			if (currentCard instanceof YouTubeVideo && context != null) {
				YouTubePlayer.launch((YouTubeVideo) currentCard, context);
			}
		};

		binding.getRoot().setOnClickListener(playClickListener);
		binding.thumbnailImageView.setOnClickListener(playClickListener);
		binding.optionsButton.setOnClickListener(this::onOptionsButtonClick);
	}

	void clearBackgroundTasks() {
		if (context != null) {
			Glide.with(context).clear(binding.thumbnailImageView);
		}
	}

	void updateInfo(@NonNull CardData currentCard, Context context, MainActivityListener listener) {
		this.currentCard = currentCard;
		this.context = context;
		this.mainActivityListener = listener;
		updateViewsData();
	}

	public void updateViewsData() {
		binding.titleTextView.setText(currentCard.getTitle());
		if (currentCard.getPublishTimestamp() != null) {
			binding.publishDateTextView.setVisibility(View.VISIBLE);
			binding.separatorTextView.setVisibility(View.VISIBLE);
			binding.publishDateTextView.setText(currentCard.getPublishDatePretty());
		} else {
			binding.publishDateTextView.setVisibility(View.GONE);
			binding.separatorTextView.setVisibility(View.GONE);
		}

		Glide.with(context)
				.load(currentCard.getThumbnailUrl())
				.apply(new RequestOptions()
						.override(THUMB_WIDTH_PX, THUMB_HEIGHT_PX)
						.centerCrop()
						.placeholder(R.drawable.thumbnail_default))
				.into(binding.thumbnailImageView);

		if (currentCard instanceof YouTubeVideo) {
			updateViewsData((YouTubeVideo) currentCard);
		}
	}

	private void updateViewsData(@NonNull YouTubeVideo youTubeVideo) {
		binding.channelTextView.setText(youTubeVideo.getChannelName());
		binding.videoDurationTextView.setText(youTubeVideo.getDuration());
		binding.viewsTextView.setText(youTubeVideo.getViewsCount());

		if (youTubeVideo.getThumbsUpPercentageStr() != null) {
			binding.thumbsUpTextView.setVisibility(View.VISIBLE);
			binding.thumbsUpTextView.setText(youTubeVideo.getThumbsUpPercentageStr());
		} else {
			binding.thumbsUpTextView.setVisibility(View.GONE);
		}
	}

	private void onOptionsButtonClick(final View view) {
		if (currentCard instanceof YouTubeVideo) {
			onOptionsButtonClick(view, (YouTubeVideo) currentCard);
		}
	}

	private void onOptionsButtonClick(final View view, YouTubeVideo youTubeVideo) {
		final PopupMenu popupMenu = createPopup(R.menu.video_options_menu, view);
		popupMenu.setOnMenuItemClickListener(item -> {
			int id = item.getItemId();
			if (id == R.id.menu_open_video_with) {
				youTubeVideo.playVideoExternally(context);
				return true;
			} else if (id == R.id.share) {
				youTubeVideo.shareVideo(view.getContext());
				return true;
			} else if (id == R.id.copyurl) {
				youTubeVideo.copyUrl(context);
				return true;
			}
			return false;
		});
		popupMenu.show();
	}

	private PopupMenu createPopup(@MenuRes int menuId, View view) {
		final PopupMenu popupMenu = new PopupMenu(view.getContext(), view);
		popupMenu.getMenuInflater().inflate(menuId, popupMenu.getMenu());
		return popupMenu;
	}
}
