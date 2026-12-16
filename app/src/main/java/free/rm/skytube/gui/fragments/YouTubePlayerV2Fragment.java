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

package free.rm.skytube.gui.fragments;

import static free.rm.skytube.gui.activities.YouTubePlayerActivity.YOUTUBE_VIDEO_OBJ;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Rect;
import android.media.AudioManager;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuInflater;
import android.view.MenuItem;
import android.view.SubMenu;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;
import androidx.appcompat.app.ActionBar;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.widget.Toolbar;
import androidx.core.content.ContextCompat;
import androidx.media.AudioManagerCompat;

import com.google.android.exoplayer2.ExoPlaybackException;
import com.google.android.exoplayer2.Player;
import com.google.android.exoplayer2.SimpleExoPlayer;
import com.google.android.exoplayer2.ui.AspectRatioFrameLayout;

import org.schabi.newpipe.extractor.StreamingService;
import org.schabi.newpipe.extractor.stream.StreamInfo;

import java.util.Collections;
import java.util.List;
import java.util.Locale;

import free.rm.skytube.R;
import free.rm.skytube.app.Settings;
import free.rm.skytube.app.SkyTubeApp;
import free.rm.skytube.app.Utils;
import free.rm.skytube.app.enums.Policy;
import free.rm.skytube.businessobjects.Logger;
import free.rm.skytube.businessobjects.YouTube.POJOs.YouTubeVideo;
import free.rm.skytube.businessobjects.YouTube.VideoStream.VideoQuality;
import free.rm.skytube.businessobjects.YouTube.VideoStream.VideoResolution;
import free.rm.skytube.businessobjects.YouTube.YouTubeTasks;
import free.rm.skytube.businessobjects.YouTube.newpipe.ContentId;
import free.rm.skytube.businessobjects.interfaces.PlaybackStateListener;
import free.rm.skytube.businessobjects.interfaces.YouTubePlayerActivityListener;
import free.rm.skytube.businessobjects.interfaces.YouTubePlayerFragmentInterface;
import free.rm.skytube.databinding.FragmentYoutubePlayerV2Binding;
import free.rm.skytube.databinding.VideoDescriptionBinding;
import free.rm.skytube.engine.api.EngineResult;
import free.rm.skytube.engine.api.UnifiedStreamInfo;
import free.rm.skytube.engine.manager.VideoEngineManager;
import free.rm.skytube.engine.policy.CappedStreamSelector;
import free.rm.skytube.gui.businessobjects.MobileNetworkWarningDialog;
import free.rm.skytube.gui.businessobjects.PlaybackSpeedController;
import free.rm.skytube.gui.businessobjects.PlayerViewGestureDetector;
import free.rm.skytube.gui.businessobjects.fragments.ImmersiveModeFragment;
import free.rm.skytube.gui.businessobjects.views.Linker;
import free.rm.skytube.player.PlaybackManager;
import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers;
import io.reactivex.rxjava3.core.Single;
import io.reactivex.rxjava3.disposables.CompositeDisposable;
import io.reactivex.rxjava3.schedulers.Schedulers;

/**
 * Standalone ExoPlayer fragment wired to {@link PlaybackManager}, {@link VideoEngineManager},
 * and {@link CappedStreamSelector} enforcing the hard 480p playback ceiling.
 */
@RequiresApi(api = 14)
public class YouTubePlayerV2Fragment extends ImmersiveModeFragment implements YouTubePlayerFragmentInterface, Linker.CurrentActivity {
    private static final int QUALITY_GROUP_ID = 1000;

    private YouTubeVideo youTubeVideo = null;

    private FragmentYoutubePlayerV2Binding fragmentBinding;
    private VideoDescriptionBinding videoDescriptionBinding;

    private SimpleExoPlayer player;
    private long resumePositionMs = 0;

    private UnifiedStreamInfo currentUnifiedStreamInfo;
    private int currentHeight = 0;
    private List<Integer> availableHeights = Collections.emptyList();

    private Menu menu = null;
    private YouTubePlayerActivityListener listener = null;
    private PlayerViewGestureHandler playerViewGestureHandler;
    private PlaybackSpeedController playbackSpeedController;

    private final CompositeDisposable compositeDisposable = new CompositeDisposable();
    private boolean videoIsPlaying;
    private PlaybackStateListener playbackStateListener = null;

    private final Player.EventListener playerEventListener = new Player.EventListener() {
        @Override
        public void onPlayerStateChanged(boolean playWhenReady, int playbackState) {
            Logger.i(YouTubePlayerV2Fragment.this, "onPlayerStateChanged playWhenReady=%s state=%d", playWhenReady, playbackState);
            videoIsPlaying = playbackState == Player.STATE_READY && playWhenReady;

            if (fragmentBinding != null) {
                fragmentBinding.loadingVideoView.setVisibility(
                        playbackState == Player.STATE_BUFFERING ? View.VISIBLE : View.GONE);
            }

            if (videoIsPlaying) {
                preventDeviceSleeping(true);
                if (playbackSpeedController != null) {
                    playbackSpeedController.updateMenu();
                }
            } else {
                preventDeviceSleeping(false);
            }

            if (playbackStateListener != null) {
                boolean videoIsPaused = playbackState == Player.STATE_READY && !playWhenReady;
                if (videoIsPlaying) {
                    playbackStateListener.started();
                } else if (videoIsPaused) {
                    playbackStateListener.paused();
                } else {
                    playbackStateListener.ended();
                }
            }
        }

        @Override
        public void onPlayerError(ExoPlaybackException error) {
            Logger.e(YouTubePlayerV2Fragment.this, "onPlayerError: " + error.getMessage(), error);
            if (playbackStateListener != null) {
                playbackStateListener.ended();
            }
            String causeMsg = error.getCause() != null ? error.getCause().getMessage() : error.getMessage();
            showFatalPlaybackError(getString(R.string.error_video_parse_error, causeMsg != null ? causeMsg : ""));
        }
    };

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        hideNavigationBar();

        playerViewGestureHandler = new PlayerViewGestureHandler(SkyTubeApp.getSettings());
        fragmentBinding = FragmentYoutubePlayerV2Binding.inflate(inflater, container, false);
        videoDescriptionBinding = fragmentBinding.desContent;

        setHasOptionsMenu(true);

        if (youTubeVideo == null) {
            initViews();

            Intent intent = requireActivity().getIntent();
            Bundle bundle = intent.getExtras();
            if (bundle != null && bundle.getSerializable(YOUTUBE_VIDEO_OBJ) != null) {
                setYouTubeVideo((YouTubeVideo) bundle.getSerializable(YOUTUBE_VIDEO_OBJ));
                setUpHUDAndPlayVideo();
                fetchVideoInformation();
            } else {
                final ContentId contentId = SkyTubeApp.getUrlFromIntent(requireContext(), intent);
                if (contentId != null) {
                    openVideo(contentId);
                } else {
                    closeActivity();
                }
            }
        }

        return fragmentBinding.getRoot();
    }

    private TextView getPlaybackSpeedTextView() {
        return fragmentBinding.getRoot().findViewById(R.id.playbackSpeed);
    }

    private void openVideo(@NonNull ContentId contentId) {
        Utils.isTrue(contentId.getType() == StreamingService.LinkType.STREAM, "Content is a video:" + contentId);
        compositeDisposable.add(YouTubeTasks.getVideoDetails(requireContext(), contentId)
                .subscribe(video -> {
                    if (video == null) {
                        String err = String.format(getString(R.string.error_invalid_url), contentId.getCanonicalUrl());
                        Toast.makeText(getActivity(), err, Toast.LENGTH_LONG).show();
                        Logger.e(this, err);
                        closeActivity();
                    } else {
                        setYouTubeVideo(video);
                        setUpHUDAndPlayVideo();
                        fetchVideoInformation();
                    }
                }, err -> {
                    Logger.e(this, "Error opening video: " + err.getMessage(), err);
                    closeActivity();
                }));
    }

    protected void setYouTubeVideo(YouTubeVideo video) {
        this.youTubeVideo = video;
    }

    @Override
    public void onAttach(@NonNull Context context) {
        super.onAttach(context);
        try {
            Activity activity = (Activity) context;
            listener = (YouTubePlayerActivityListener) activity;
        } catch (ClassCastException e) {
            throw new ClassCastException("YouTubePlayerV2Fragment host must implement YouTubePlayerActivityListener");
        }
    }

    private void initViews() {
        Toolbar toolbar = fragmentBinding.getRoot().findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);
        ActionBar actionBar = getSupportActionBar();
        if (actionBar != null) {
            actionBar.setDisplayHomeAsUpEnabled(true);
            actionBar.setDisplayShowHomeEnabled(true);
        }

        playerViewGestureHandler.initView();
        fragmentBinding.playerView.setOnTouchListener(playerViewGestureHandler);
        fragmentBinding.playerView.requestFocus();
        fragmentBinding.playerView.setResizeMode(AspectRatioFrameLayout.RESIZE_MODE_FIT);

        setupPlayer();

        this.playbackSpeedController = new PlaybackSpeedController(getContext(),
                getPlaybackSpeedTextView(), player);
        float playbackSpeed = SkyTubeApp.getSettings().getDefaultPlaybackSpeed();
        playbackSpeedController.setPlaybackSpeed(playbackSpeed);

        Linker.configure(videoDescriptionBinding.videoDescDescription, this);
    }

    private synchronized void setupPlayer() {
        if (player == null) {
            player = PlaybackManager.getInstance().acquirePlayer(requireContext());
            player.addListener(playerEventListener);
        }
        fragmentBinding.playerView.setPlayer(player);
    }

    private void setUpHUDAndPlayVideo() {
        setupInfoDisplay(youTubeVideo);
        resumePositionMs = 0;
        loadVideo();
    }

    private void setupInfoDisplay(YouTubeVideo video) {
        ActionBar actionBar = getSupportActionBar();
        if (actionBar != null) {
            actionBar.setTitle(video.getTitle());
        }
        videoDescriptionBinding.videoDescTitle.setText(video.getTitle());
        videoDescriptionBinding.videoDescChannel.setText(video.getChannelName());
        videoDescriptionBinding.videoDescViews.setText(video.getViewsCount());
        videoDescriptionBinding.videoDescPublishDate.setText(video.getPublishDatePretty());

        if (video.getDescription() != null) {
            Linker.setTextAndLinkify(videoDescriptionBinding.videoDescDescription, video.getDescription());
        }

        setupLikeCounters(video);
    }

    private void setupLikeCounters(YouTubeVideo video) {
        final boolean hasLikes = video.getLikeCountNumber() != null;
        setTextAndVisibility(videoDescriptionBinding.videoDescLikes, hasLikes, video.getLikeCount());
        final boolean hasDislikes = video.getDislikeCountNumber() != null;
        setTextAndVisibility(videoDescriptionBinding.videoDescDislikes, hasDislikes, video.getDislikeCount());
        setValueAndVisibility(videoDescriptionBinding.videoDescLikesBar, video.isThumbsUpPercentageSet(), video.getThumbsUpPercentage());
        setVisibility(videoDescriptionBinding.videoDescRatingsDisabled, !hasLikes && !hasDislikes);
    }

    private void fetchVideoInformation() {
        if (youTubeVideo == null) {
            return;
        }
        compositeDisposable.add(YouTubeTasks.getVideoDescription(youTubeVideo)
                .subscribe(description -> {
                    if (videoDescriptionBinding != null && description != null) {
                        Linker.setTextAndLinkify(videoDescriptionBinding.videoDescDescription, description);
                        setupLikeCounters(youTubeVideo);
                    }
                }, err -> Logger.e(this, "Error fetching video description: " + err.getMessage(), err)));
    }

    private void loadVideo() {
        loadVideo(true);
    }

    private void loadVideo(boolean checkMeteredNetwork) {
        if (youTubeVideo == null || getContext() == null) {
            return;
        }
        if (checkMeteredNetwork) {
            Policy policy = new MobileNetworkWarningDialog(requireContext())
                    .onPositive(() -> loadVideo(false))
                    .onNegativeOrCancel(dialog -> closeActivity())
                    .showAndGetStatus(MobileNetworkWarningDialog.ActionType.STREAM_VIDEO);
            if (policy != Policy.ALLOW) {
                return;
            }
        }

        if (fragmentBinding != null) {
            fragmentBinding.loadingVideoView.setVisibility(View.VISIBLE);
        }

        final Settings settings = SkyTubeApp.getSettings();
        final boolean metered = SkyTubeApp.isActiveNetworkMetered();
        final int maxHeight = settings.getMaximumVideoResolution(metered).getVerticalPixels();
        final int minHeight = settings.getMinimumVideoResolution(metered).getVerticalPixels();
        final VideoQuality quality = settings.getVideoQuality(metered);
        final boolean allowVideoOnly = settings.isUseNewFormats();

        compositeDisposable.add(
                Single.fromCallable(() -> VideoEngineManager.getDefault().resolvePlayableStream(
                                youTubeVideo.getId(),
                                maxHeight > 0 ? maxHeight : CappedStreamSelector.MAX_VIDEO_HEIGHT,
                                minHeight > 0 ? minHeight : 144,
                                quality,
                                allowVideoOnly))
                        .subscribeOn(Schedulers.io())
                        .observeOn(AndroidSchedulers.mainThread())
                        .subscribe(this::onStreamResolved, err -> {
                            Logger.e(this, "Unexpected error loading stream: " + err.getMessage(), err);
                            showFatalPlaybackError(err.getMessage() != null ? err.getMessage() : getString(R.string.error_video_play));
                        })
        );
    }

    private void onStreamResolved(@NonNull EngineResult<CappedStreamSelector.SelectedPlayback> result) {
        if (fragmentBinding == null || !isAdded()) {
            return;
        }

        if (!result.isSuccess() || result.getData() == null) {
            fragmentBinding.loadingVideoView.setVisibility(View.GONE);
            String msg = result.getErrorMessage() != null
                    ? result.getErrorMessage()
                    : getString(R.string.video_stream_not_found_with_request_resolution, "144p", "480p");
            showFatalPlaybackError(msg);
            return;
        }

        CappedStreamSelector.SelectedPlayback playback = result.getData();
        currentUnifiedStreamInfo = playback.getStreamInfo();
        Object rawInfo = currentUnifiedStreamInfo.getRawPlatformInfo();
        if (rawInfo instanceof StreamInfo) {
            youTubeVideo.updateFromStreamInfo((StreamInfo) rawInfo);
            setupInfoDisplay(youTubeVideo);
        }

        availableHeights = CappedStreamSelector.getAvailableHeights(
                currentUnifiedStreamInfo,
                SkyTubeApp.getSettings().isUseNewFormats());

        playSelectedStream(playback, resumePositionMs);
    }

    private void playSelectedStream(@NonNull CappedStreamSelector.SelectedPlayback playback, long seekPositionMs) {
        if (player == null) {
            setupPlayer();
        }
        currentHeight = playback.getResolvedHeight();
        PlaybackManager.getInstance().prepare(playback);
        if (seekPositionMs > 0) {
            player.seekTo(seekPositionMs);
        }
        player.setPlayWhenReady(true);
        updateQualityMenu();
    }

    private void switchToHeight(int targetHeight) {
        if (currentUnifiedStreamInfo == null || targetHeight <= 0 || targetHeight > CappedStreamSelector.MAX_VIDEO_HEIGHT) {
            return;
        }
        long currentPos = player != null ? player.getCurrentPosition() : 0;
        EngineResult<CappedStreamSelector.SelectedPlayback> result = CappedStreamSelector.selectBestStream(
                currentUnifiedStreamInfo,
                targetHeight,
                targetHeight,
                SkyTubeApp.getSettings().getVideoQuality(SkyTubeApp.isActiveNetworkMetered()),
                SkyTubeApp.getSettings().isUseNewFormats());

        if (result.isSuccess() && result.getData() != null) {
            playSelectedStream(result.getData(), currentPos);
            Toast.makeText(getContext(), targetHeight + "p", Toast.LENGTH_SHORT).show();
        } else {
            Toast.makeText(getContext(),
                    getString(R.string.video_stream_not_found_with_request_resolution, targetHeight + "p", "480p"),
                    Toast.LENGTH_LONG).show();
        }
    }

    private void showFatalPlaybackError(@NonNull String message) {
        Context ctx = getContext();
        if (ctx == null) {
            closeActivity();
            return;
        }
        new AlertDialog.Builder(ctx)
                .setTitle(R.string.error_video_play)
                .setMessage(message)
                .setCancelable(false)
                .setPositiveButton(R.string.close, (dialog, which) -> closeActivity())
                .show();
    }

    @Override
    public void onCreateOptionsMenu(@NonNull Menu menu, @NonNull MenuInflater inflater) {
        inflater.inflate(R.menu.menu_youtube_player, menu);
        this.menu = menu;
        if (listener != null) {
            listener.onOptionsMenuCreated(menu);
        }
        MenuItem disableGestures = menu.findItem(R.id.disable_gestures);
        if (disableGestures != null) {
            disableGestures.setChecked(SkyTubeApp.getSettings().isDisableGestures());
        }
        updateQualityMenu();
    }

    private void updateQualityMenu() {
        if (menu == null) {
            return;
        }
        MenuItem qualityItem = menu.findItem(R.id.video_quality);
        if (qualityItem == null) {
            return;
        }
        SubMenu subMenu = qualityItem.getSubMenu();
        if (subMenu == null) {
            return;
        }
        subMenu.removeGroup(QUALITY_GROUP_ID);
        if (availableHeights == null || availableHeights.isEmpty()) {
            qualityItem.setVisible(false);
            return;
        }
        qualityItem.setVisible(true);
        for (int height : availableHeights) {
            if (height > CappedStreamSelector.MAX_VIDEO_HEIGHT) {
                continue;
            }
            MenuItem item = subMenu.add(QUALITY_GROUP_ID, height, Menu.NONE, height + "p");
            item.setCheckable(true);
            item.setChecked(height == currentHeight);
        }
        subMenu.setGroupCheckable(QUALITY_GROUP_ID, true, true);
    }

    @Override
    public boolean onOptionsItemSelected(@NonNull MenuItem item) {
        if (item.getGroupId() == QUALITY_GROUP_ID) {
            switchToHeight(item.getItemId());
            return true;
        }
        int id = item.getItemId();
        if (id == R.id.menu_reload_video) {
            resumePositionMs = player != null ? player.getCurrentPosition() : 0;
            loadVideo(false);
            return true;
        } else if (id == R.id.menu_open_video_with) {
            if (youTubeVideo != null && getContext() != null) {
                pause();
                youTubeVideo.playVideoExternally(requireContext());
            }
            return true;
        } else if (id == R.id.share) {
            if (youTubeVideo != null && getContext() != null) {
                youTubeVideo.shareVideo(requireContext());
            }
            return true;
        } else if (id == R.id.copyurl) {
            if (youTubeVideo != null && getContext() != null) {
                youTubeVideo.copyUrl(requireContext());
            }
            return true;
        } else if (id == R.id.video_repeat_toggle) {
            boolean nextRepeat = !item.isChecked();
            item.setChecked(nextRepeat);
            if (player != null) {
                player.setRepeatMode(nextRepeat ? Player.REPEAT_MODE_ONE : Player.REPEAT_MODE_OFF);
            }
            return true;
        } else if (id == R.id.disable_gestures) {
            boolean disabled = !item.isChecked();
            item.setChecked(disabled);
            if (playerViewGestureHandler != null) {
                playerViewGestureHandler.setDisableGestures(disabled);
            }
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    public void onMenuClosed() {
        hideNavigationBar();
    }

    @Override
    public boolean canNavigateTo(ContentId contentId) {
        if (contentId != null && contentId.getType() == StreamingService.LinkType.STREAM) {
            if (youTubeVideo != null && contentId.getId().equals(youTubeVideo.getId())) {
                return true;
            }
            openVideo(contentId);
            return true;
        }
        return false;
    }

    @Override
    public void onPause() {
        super.onPause();
        if (player != null) {
            resumePositionMs = player.getCurrentPosition();
            player.setPlayWhenReady(false);
        }
        preventDeviceSleeping(false);
    }

    @Override
    public void onDestroyView() {
        compositeDisposable.clear();
        if (fragmentBinding != null) {
            fragmentBinding.playerView.setPlayer(null);
        }
        if (player != null) {
            player.removeListener(playerEventListener);
            PlaybackManager.getInstance().releaseIfCurrent(player);
            player = null;
        }
        preventDeviceSleeping(false);
        videoDescriptionBinding = null;
        fragmentBinding = null;
        super.onDestroyView();
    }

    @Override
    public void videoPlaybackStopped() {
        if (player != null) {
            player.stop();
        }
    }

    @Override
    protected void closeActivity() {
        Activity activity = getActivity();
        if (activity != null && !activity.isFinishing()) {
            activity.finish();
        }
    }

    private void preventDeviceSleeping(boolean keepScreenOn) {
        Activity activity = getActivity();
        if (activity != null && activity.getWindow() != null) {
            if (keepScreenOn) {
                activity.getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            } else {
                activity.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            }
        }
    }

    private static void setTextAndVisibility(TextView view, boolean visible, String text) {
        view.setVisibility(visible ? View.VISIBLE : View.GONE);
        if (visible) {
            view.setText(text);
        }
    }

    private static void setValueAndVisibility(ProgressBar view, boolean visible, int progress) {
        view.setVisibility(visible ? View.VISIBLE : View.GONE);
        if (visible) {
            view.setProgress(progress);
        }
    }

    private static void setVisibility(View view, boolean visible) {
        view.setVisibility(visible ? View.VISIBLE : View.GONE);
    }

    ////////////////////////////////////////////////////////////////////////////////////////////////

    private class PlayerViewGestureHandler extends PlayerViewGestureDetector {
        private boolean isControllerVisible = true;
        private VideoBrightness videoBrightness;
        private float startVolumePercent = -1.0f;
        private long startVideoTime = -1;
        private boolean disableGestures;

        private static final int MAX_VIDEO_STEP_TIME = 60 * 1000;

        PlayerViewGestureHandler(Settings settings) {
            super(getActivity(), settings);
            this.disableGestures = settings.isDisableGestures();
            this.videoBrightness = new VideoBrightness(getActivity(), disableGestures);
        }

        void initView() {
            fragmentBinding.playerView.setControllerVisibilityListener(visibility -> {
                isControllerVisible = (visibility == View.VISIBLE);
                if (isControllerVisible) {
                    showNavigationBar();
                } else {
                    hideNavigationBar();
                }
            });
        }

        @Override
        public void onVideoDescriptionGesture() {
            if (fragmentBinding != null) {
                fragmentBinding.desDrawer.animateOpen();
            }
        }

        @Override
        public void onDoubleTap() {
            if (player == null) {
                return;
            }
            if (player.getPlayWhenReady()) {
                boolean controllerAutoshow = fragmentBinding.playerView.getControllerAutoShow();
                fragmentBinding.playerView.setControllerAutoShow(false);
                pause();
                fragmentBinding.playerView.setControllerAutoShow(controllerAutoshow);
            } else {
                player.setPlayWhenReady(true);
                if (isControllerVisible) {
                    fragmentBinding.playerView.showController();
                }
            }
        }

        @Override
        public boolean onSingleTap() {
            return showOrHideHud();
        }

        private boolean showOrHideHud() {
            if (fragmentBinding == null) {
                return false;
            }
            if (fragmentBinding.desDrawer.isOpened()) {
                fragmentBinding.desDrawer.animateClose();
                return !isControllerVisible;
            }
            if (isControllerVisible) {
                fragmentBinding.playerView.hideController();
            } else {
                fragmentBinding.playerView.showController();
            }
            return false;
        }

        @Override
        public void onGestureDone() {
            videoBrightness.onGestureDone();
            startVolumePercent = -1.0f;
            startVideoTime = -1;
            hideIndicator();
        }

        @Override
        public void adjustBrightness(double adjustPercent) {
            if (disableGestures || getActivity() == null || fragmentBinding == null) {
                return;
            }
            videoBrightness.setVideoBrightness(adjustPercent, getActivity());
            fragmentBinding.indicatorImageView.setImageResource(R.drawable.ic_brightness);
            fragmentBinding.indicatorTextView.setText(videoBrightness.getBrightnessString());
            showIndicator();
        }

        @Override
        public void adjustVolumeLevel(double adjustPercent) {
            if (disableGestures || getContext() == null || fragmentBinding == null) {
                return;
            }
            adjustPercent = Math.max(-1.0, Math.min(1.0, adjustPercent));

            AudioManager audioManager = ContextCompat.getSystemService(requireContext(), AudioManager.class);
            if (audioManager == null) {
                return;
            }
            final int stream = AudioManager.STREAM_MUSIC;
            int maxVolume = AudioManagerCompat.getStreamMaxVolume(audioManager, stream);
            if (maxVolume == 0) {
                return;
            }

            if (startVolumePercent < 0) {
                int curVolume = audioManager.getStreamVolume(stream);
                startVolumePercent = curVolume * 1.0f / maxVolume;
            }
            double targetPercent = Math.max(0.0, Math.min(1.0, startVolumePercent + adjustPercent));
            int index = Math.max(0, Math.min(maxVolume, (int) (maxVolume * targetPercent)));
            audioManager.setStreamVolume(stream, index, 0);

            fragmentBinding.indicatorImageView.setImageResource(R.drawable.ic_volume);
            fragmentBinding.indicatorTextView.setText((index * 100 / maxVolume) + "%");
            showIndicator();
        }

        @Override
        public void adjustVideoPosition(double adjustPercent, boolean forwardDirection) {
            if (disableGestures || player == null || fragmentBinding == null) {
                return;
            }
            long totalTime = player.getDuration();
            if (totalTime <= 0) {
                return;
            }
            adjustPercent = Math.max(-1.0, Math.min(1.0, adjustPercent));
            if (startVideoTime < 0) {
                startVideoTime = player.getCurrentPosition();
            }
            double positiveAdjustPercent = Math.abs(adjustPercent);
            long targetTime = startVideoTime + (long) (MAX_VIDEO_STEP_TIME * adjustPercent * (positiveAdjustPercent / 0.1));
            targetTime = Math.max(0, Math.min(totalTime, targetTime));

            fragmentBinding.indicatorImageView.setImageResource(forwardDirection ? R.drawable.ic_forward : R.drawable.ic_rewind);
            fragmentBinding.indicatorTextView.setText(formatDuration(targetTime / 1000));
            showIndicator();
            player.seekTo(targetTime);
        }

        @Override
        public Rect getPlayerViewRect() {
            if (fragmentBinding == null) {
                return new Rect();
            }
            return new Rect(fragmentBinding.playerView.getLeft(), fragmentBinding.playerView.getTop(),
                    fragmentBinding.playerView.getRight(), fragmentBinding.playerView.getBottom());
        }

        private void showIndicator() {
            if (fragmentBinding != null) {
                fragmentBinding.indicatorView.setVisibility(View.VISIBLE);
            }
        }

        private void hideIndicator() {
            if (fragmentBinding != null) {
                fragmentBinding.indicatorView.setVisibility(View.GONE);
            }
        }

        private String formatDuration(long duration) {
            long h = duration / 3600;
            long m = (duration - h * 3600) / 60;
            long s = duration - (h * 3600 + m * 60);
            if (h == 0) {
                return String.format(Locale.getDefault(), "%1$02d:%2$02d", m, s);
            }
            return String.format(Locale.getDefault(), "%1$d:%2$02d:%3$02d", h, m, s);
        }

        void setDisableGestures(boolean disableGestures) {
            this.disableGestures = disableGestures;
            this.videoBrightness.setDisableGestures(disableGestures);
        }
    }

    private static class VideoBrightness {
        private float brightness;
        private float initialBrightness;
        private boolean disableGestures;
        private static final String BRIGHTNESS_LEVEL_PREF = SkyTubeApp.getStr(R.string.pref_key_brightness_level);

        VideoBrightness(final Activity activity, final boolean disableGestures) {
            loadBrightnessFromPreference();
            initialBrightness = brightness;
            this.disableGestures = disableGestures;
            if (activity != null) {
                setVideoBrightness(0, activity);
            }
        }

        void setDisableGestures(boolean disableGestures) {
            this.disableGestures = disableGestures;
        }

        void setVideoBrightness(double adjustPercent, final Activity activity) {
            if (disableGestures || activity == null) {
                return;
            }
            adjustPercent = Math.max(-1.0, Math.min(1.0, adjustPercent));
            setBrightness(initialBrightness + (float) adjustPercent);
            WindowManager.LayoutParams lp = activity.getWindow().getAttributes();
            lp.screenBrightness = brightness;
            activity.getWindow().setAttributes(lp);

            SharedPreferences.Editor editor = SkyTubeApp.getPreferenceManager().edit();
            editor.putFloat(BRIGHTNESS_LEVEL_PREF, brightness);
            editor.apply();
        }

        private void loadBrightnessFromPreference() {
            final float brightnessPref = SkyTubeApp.getPreferenceManager().getFloat(BRIGHTNESS_LEVEL_PREF, 1);
            setBrightness(brightnessPref);
        }

        private void setBrightness(float value) {
            this.brightness = Math.max(0f, Math.min(1f, value));
        }

        String getBrightnessString() {
            return ((int) (brightness * 100)) + "%";
        }

        void onGestureDone() {
            initialBrightness = brightness;
        }
    }

    @Override
    public YouTubeVideo getYouTubeVideo() {
        return youTubeVideo;
    }

    @Override
    public int getCurrentVideoPosition() {
        return player != null ? (int) player.getCurrentPosition() : 0;
    }

    @Override
    public boolean isPlaying() {
        return videoIsPlaying;
    }

    @Override
    public void pause() {
        if (player != null) {
            player.setPlayWhenReady(false);
        }
    }

    @Override
    public void play() {
        if (player != null) {
            player.setPlayWhenReady(true);
        }
    }

    @Override
    public void setPlaybackStateListener(final PlaybackStateListener listener) {
        playbackStateListener = listener;
    }
}
