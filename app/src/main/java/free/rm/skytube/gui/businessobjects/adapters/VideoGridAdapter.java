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

import android.view.LayoutInflater;
import android.view.ViewGroup;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import java.io.IOException;

import free.rm.skytube.R;
import free.rm.skytube.businessobjects.Logger;
import free.rm.skytube.businessobjects.VideoCategory;
import free.rm.skytube.businessobjects.YouTube.GetYouTubeVideos;
import free.rm.skytube.businessobjects.YouTube.POJOs.CardData;
import free.rm.skytube.businessobjects.YouTube.YouTubeTasks;
import free.rm.skytube.databinding.VideoCellBinding;
import free.rm.skytube.gui.businessobjects.MainActivityListener;
import io.reactivex.rxjava3.disposables.CompositeDisposable;

/**
 * Adapter displaying YouTube videos in a 1280x720 grid with serialized pagination (max 1 in-flight request).
 */
public class VideoGridAdapter extends RecyclerViewAdapterEx<CardData, GridViewHolder> {

	public interface Callback {
		void onVideoGridUpdated(boolean hasItems);
	}

	private GetYouTubeVideos getYouTubeVideos;
	private VideoCategory currentVideoCategory = null;
	protected MainActivityListener listener;
	private SwipeRefreshLayout swipeRefreshLayout = null;

	private boolean initialized = false;
	private boolean refreshHappens = false;

	private VideoGridAdapter.Callback videoGridUpdated;
	private final CompositeDisposable compositeDisposable = new CompositeDisposable();

	public VideoGridAdapter() {
		super();
		this.getYouTubeVideos = null;
	}

	public void onDestroy() {
		compositeDisposable.clear();
		this.listener = null;
		this.swipeRefreshLayout = null;
		this.videoGridUpdated = null;
	}

	public void setListener(MainActivityListener listener) {
		this.listener = listener;
	}

	public void setVideoCategory(VideoCategory videoCategory) {
		setVideoCategory(videoCategory, null);
	}

	public void setVideoCategory(VideoCategory videoCategory, String searchQuery) {
		if (videoCategory == currentVideoCategory) {
			return;
		}

		try {
			Logger.d(this, "setVideoCategory:" + videoCategory.toString());

			this.getYouTubeVideos = videoCategory.createGetYouTubeVideos();
			this.getYouTubeVideos.init();

			if (searchQuery != null) {
				getYouTubeVideos.setQuery(searchQuery);
			}

			this.currentVideoCategory = videoCategory;
		} catch (IOException e) {
			Logger.e(this, "Could not init " + videoCategory, e);
			if (getContext() != null) {
				Toast.makeText(getContext(),
						String.format(getContext().getString(R.string.could_not_get_videos), videoCategory.toString()),
						Toast.LENGTH_LONG).show();
			}
			this.currentVideoCategory = null;
		}
	}

	@NonNull
	@Override
	public GridViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
		setContext(parent.getContext());
		final VideoCellBinding binding = VideoCellBinding.inflate(LayoutInflater.from(getContext()),
				parent, false);
		return new GridViewHolder(binding, listener);
	}

	public void initializeList() {
		if (!initialized && getYouTubeVideos != null) {
			initialized = true;
			refresh(true);
		}
	}

	public void refresh() {
		refresh(false);
	}

	public final synchronized void refresh(boolean clearVideosList) {
		if (getYouTubeVideos != null && !refreshHappens) {
			refreshHappens = true;
			if (clearVideosList) {
				getYouTubeVideos.reset();
			}
			initialized = true;

			compositeDisposable.add(YouTubeTasks.getYouTubeVideos(getYouTubeVideos, this,
					swipeRefreshLayout, clearVideosList)
					.subscribe(
							videos -> {},
							error -> {
								Logger.e(this, error, "Error refreshing videos");
								notifyVideoGridUpdated();
							}));
		}
	}

	@Override
	public void onBindViewHolder(@NonNull GridViewHolder viewHolder, int position) {
		viewHolder.updateInfo(get(position), getContext(), listener);

		// Serialized pagination: at most 1 concurrent page load in flight
		if (position >= getItemCount() - 1) {
			loadNextPageIfIdle();
		}
	}

	private synchronized void loadNextPageIfIdle() {
		if (getYouTubeVideos != null && !refreshHappens && !getYouTubeVideos.noMoreVideoPages()) {
			Logger.d(this, "Loading next video page");
			refreshHappens = true;
			compositeDisposable.add(YouTubeTasks.getYouTubeVideos(getYouTubeVideos, this,
					swipeRefreshLayout, false)
					.subscribe(
							videos -> {},
							error -> {
								Logger.e(this, error, "Error loading more videos");
								notifyVideoGridUpdated();
							}));
		}
	}

	public synchronized void notifyVideoGridUpdated() {
		refreshHappens = false;
		if (videoGridUpdated != null) {
			int itemCount = getItemCount();
			videoGridUpdated.onVideoGridUpdated(itemCount > 0);
		}
	}

	@Override
	public void onViewRecycled(@NonNull GridViewHolder holder) {
		holder.clearBackgroundTasks();
	}

	public void setSwipeRefreshLayout(SwipeRefreshLayout swipeRefreshLayout) {
		this.swipeRefreshLayout = swipeRefreshLayout;
	}

	public void setVideoGridUpdated(Callback videoGridUpdated) {
		this.videoGridUpdated = videoGridUpdated;
	}

	public VideoCategory getCurrentVideoCategory() {
		return currentVideoCategory;
	}
}
