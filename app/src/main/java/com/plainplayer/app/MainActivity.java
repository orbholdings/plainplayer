package com.plainplayer.app;

import android.annotation.SuppressLint;
import android.app.AlertDialog;
import android.app.PictureInPictureParams;
import android.content.ComponentName;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.OpenableColumns;
import android.text.TextUtils;
import android.util.Rational;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.media3.cast.MediaRouteButtonFactory;
import androidx.media3.cast.MediaRouteButtonViewProvider;
import androidx.media3.common.C;
import androidx.media3.common.DeviceInfo;
import androidx.media3.common.Format;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MediaMetadata;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.TrackSelectionOverride;
import androidx.media3.common.Tracks;
import androidx.media3.common.VideoSize;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.session.MediaController;
import androidx.media3.session.SessionToken;
import androidx.media3.ui.CaptionStyleCompat;
import androidx.media3.ui.PlayerView;
import androidx.mediarouter.app.MediaRouteButton;

import com.google.common.util.concurrent.ListenableFuture;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

@UnstableApi
public final class MainActivity extends AppCompatActivity {
    private static final int REQUEST_OPEN_MEDIA = 1001;
    private static final int REQUEST_OPEN_SUBTITLE = 1002;
    private static final int GESTURE_SEEK_MILLIS = 10_000;
    private static final float MIN_VIDEO_ZOOM = 1f;
    private static final float MAX_VIDEO_ZOOM = 5f;

    static final String ACTION_OPEN_INTERNAL = "com.plainplayer.app.action.OPEN_INTERNAL_MEDIA";
    static final String ACTION_RESUME_LOCAL = "com.plainplayer.app.action.RESUME_LOCAL_MEDIA";
    static final String ACTION_OPEN_INTERNAL_PLAYLIST =
            "com.plainplayer.app.action.OPEN_INTERNAL_PLAYLIST";
    static final String EXTRA_INTERNAL_URI = "com.plainplayer.app.extra.MEDIA_URI";
    static final String EXTRA_INTERNAL_TITLE = "com.plainplayer.app.extra.MEDIA_TITLE";
    static final String EXTRA_INTERNAL_MIME = "com.plainplayer.app.extra.MEDIA_MIME";
    static final String EXTRA_INTERNAL_SOURCE = "com.plainplayer.app.extra.MEDIA_SOURCE";
    static final String EXTRA_INTERNAL_REMEMBER = "com.plainplayer.app.extra.MEDIA_REMEMBER";
    static final String EXTRA_INTERNAL_AUTOPLAY = "com.plainplayer.app.extra.MEDIA_AUTOPLAY";
    static final String EXTRA_INTERNAL_POSITION = "com.plainplayer.app.extra.MEDIA_POSITION";
    static final String EXTRA_PLAYLIST_URIS = "com.plainplayer.app.extra.PLAYLIST_URIS";
    static final String EXTRA_PLAYLIST_TITLES = "com.plainplayer.app.extra.PLAYLIST_TITLES";
    static final String EXTRA_PLAYLIST_MIMES = "com.plainplayer.app.extra.PLAYLIST_MIMES";
    static final String EXTRA_PLAYLIST_SOURCES = "com.plainplayer.app.extra.PLAYLIST_SOURCES";
    static final String EXTRA_PLAYLIST_REMEMBER = "com.plainplayer.app.extra.PLAYLIST_REMEMBER";
    static final String EXTRA_PLAYLIST_NAME = "com.plainplayer.app.extra.PLAYLIST_NAME";
    static final String EXTRA_PLAYLIST_RETURN_TO_LIBRARY =
            "com.plainplayer.app.extra.PLAYLIST_RETURN_TO_LIBRARY";
    static final String EXTRA_PLAYLIST_SERIES_IMDB_IDS =
            "com.plainplayer.app.extra.PLAYLIST_SERIES_IMDB_IDS";
    static final String EXTRA_PLAYLIST_SERIES_TITLES =
            "com.plainplayer.app.extra.PLAYLIST_SERIES_TITLES";
    static final String EXTRA_PLAYLIST_SERIES_SEASONS =
            "com.plainplayer.app.extra.PLAYLIST_SERIES_SEASONS";
    static final String EXTRA_PLAYLIST_SERIES_EPISODES =
            "com.plainplayer.app.extra.PLAYLIST_SERIES_EPISODES";

    private static final int COLOR_BACKGROUND = Color.rgb(11, 15, 18);
    private static final int COLOR_SURFACE = Color.rgb(21, 27, 32);
    private static final int COLOR_SURFACE_RAISED = Color.rgb(29, 37, 43);
    private static final int COLOR_ACCENT = Color.rgb(133, 242, 138);
    private static final int COLOR_TEXT = Color.WHITE;
    private static final int COLOR_MUTED = Color.rgb(154, 166, 173);

    private static final String PREFS = PlaybackService.PREFS;
    private static final String PREF_URI = PlaybackService.PREF_URI;
    private static final String PREF_MIME = PlaybackService.PREF_MIME;
    private static final String PREF_TITLE = PlaybackService.PREF_TITLE;
    private static final String PREF_POSITION = PlaybackService.PREF_POSITION;
    private static final String PREF_SOURCE = "last_source";
    private static final String PREF_VOLUME = "volume";
    private static final String PREF_SUBTITLES_ENABLED = "subtitles_enabled";
    private static final String PREF_SUBTITLE_LANGUAGE = "subtitle_language";
    private static final String STATE_MEDIA_INTENT_CONSUMED =
            "plainplayer.state.MEDIA_INTENT_CONSUMED";

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final float[] playbackSpeeds = {0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f};
    private final ExecutorService subtitleExecutor = Executors.newSingleThreadExecutor();
    private final AutoSubtitleClient autoSubtitleClient = new AutoSubtitleClient();
    private String subtitleMediaIdentity = "", subtitleAttemptedIdentity = "";
    private int subtitleRequestGeneration;
    private final OpenSubtitlesClient openSubtitlesClient = new OpenSubtitlesClient();

    private LinearLayout root;
    private LinearLayout headerLayout;
    private FrameLayout mediaFrame;
    private PlayerView playerView;
    private View headerSection;
    private View actionsSection;
    private View detailsSection;
    private View timesSection;
    private View controlsSection;
    private View bottomControlsSection;
    private LinearLayout placeholder;
    private TextView placeholderIcon;
    private TextView placeholderMessage;
    private ProgressBar loadingIndicator;
    private TextView gestureFeedback;
    private TextView titleText;
    private TextView subtitleText;
    private TextView elapsedText;
    private TextView durationText;
    private SeekBar timeline;
    private ImageButton playButton;
    private TextView previousButton;
    private TextView nextButton;
    private TextView speedButton;
    private ImageButton volumeButton;
    private SeekBar volumeSlider;
    private TextView audioTrackButton;
    private TextView subtitleTrackButton;
    private TextView backToLibraryButton;
    private TextView tvBackToLibraryButton;
    private View trackControlsSection;
    private MediaRouteButton castButton;

    private ListenableFuture<MediaController> controllerFuture;
    private MediaController controller;
    private Intent pendingViewIntent;
    private boolean mediaIntentConsumed;
    private Uri currentUri;
    private String currentMime;
    private String currentTitle;
    private String currentSource = "Device";
    private String currentPlaylistName;
    private boolean prepared;
    private boolean currentIsVideo;
    private boolean userSeeking;
    private boolean rememberCurrent;
    private boolean pendingOpenAfterConnection;
    private boolean autoPlayCurrent;
    private boolean landscapeFullscreen;
    private boolean openedFromTorBoxLibrary;
    private boolean openedFromPlaylist;
    private boolean remotePlayback;
    private String currentSeriesImdbId;
    private String currentSeriesTitle;
    private int currentSeriesSeason = -1;
    private int currentSeriesEpisode;
    private int pendingSeekPosition;
    private int currentDurationSnapshot;
    private int currentPositionSnapshot;
    private int speedIndex = 2;
    private float playerVolume = 1f;
    private float volumeBeforeMute = 1f;
    private float videoZoom = MIN_VIDEO_ZOOM;
    private float videoTranslationX;
    private float videoTranslationY;
    private float lastVideoTouchX;
    private float lastVideoTouchY;
    private boolean panningVideo;

    private SharedPreferences preferences;
    private WatchStateStore watchStateStore;
    private PlayerPreferences playerPreferences;
    private boolean inPictureInPicture;

    private final Runnable progressUpdater = new Runnable() {
        @Override
        public void run() {
            updateProgress();
            handler.postDelayed(this, 400L);
        }
    };

    private final Player.Listener playerListener = new Player.Listener() {
        @Override
        public void onPlaybackStateChanged(int playbackState) {
            prepared = playbackState == Player.STATE_READY;
            boolean loading = playbackState == Player.STATE_BUFFERING;
            loadingIndicator.setVisibility(loading ? View.VISIBLE : View.GONE);

            boolean hasItem = controller != null && controller.getCurrentMediaItem() != null;
            timeline.setEnabled(prepared && safeDuration() > 0);
            setPlaybackButtonsEnabled(hasItem && playbackState != Player.STATE_IDLE);
            if (prepared) {
                pendingSeekPosition = 0;
                updateMediaPresentation();
                handler.post(() -> maybeFindAutomaticSubtitles());
            }
            if (playbackState == Player.STATE_ENDED) {
                completeCurrentPlayback();
            }
            updateProgress();
        }

        @Override
        public void onIsPlayingChanged(boolean isPlaying) {
            updatePlayButton();
            if (!isPlaying) {
                savePlaybackState();
            }
        }

        @Override
        public void onMediaItemTransition(@Nullable MediaItem mediaItem, int reason) {
            if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) {
                completeCurrentPlayback();
            }
            resetVideoZoom();
            String identity=subtitleIdentity();
            if (!identity.equals(subtitleMediaIdentity)) {
                subtitleMediaIdentity=identity; subtitleAttemptedIdentity=""; subtitleRequestGeneration++;
            }
            syncCurrentMediaItem(mediaItem);
            updateQueueButtons();
        }

        @Override
        public void onVideoSizeChanged(VideoSize videoSize) {
            if (videoSize.width > 0 && videoSize.height > 0) {
                currentIsVideo = true;
                updateMediaPresentation();
                playerView.post(new Runnable() {
                    @Override
                    public void run() {
                        clampVideoTranslation();
                        applyVideoTransform();
                    }
                });
            }
        }

        @Override
        public void onTracksChanged(Tracks tracks) {
            updateAudioTrackButton(tracks);
            updateSubtitleTrackButton(tracks);
            handler.post(() -> maybeFindAutomaticSubtitles());
        }

        @Override
        public void onDeviceInfoChanged(DeviceInfo deviceInfo) {
            remotePlayback = deviceInfo.playbackType == DeviceInfo.PLAYBACK_TYPE_REMOTE;
            updateMediaPresentation();
            updateQueueButtons();
        }

        @Override
        public void onPlayerError(PlaybackException error) {
            showPlaybackError(remotePlayback
                    ? "The Cast device could not play this file's container or codecs."
                    : currentSource != null && currentSource.contains("TorBox")
                            ? "The TorBox stream could not continue. Check your connection and "
                                    + "try again."
                            : "This format or codec is not supported on this device.");
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setVolumeControlStream(AudioManager.STREAM_MUSIC);
        preferences = getSharedPreferences(PREFS, MODE_PRIVATE);
        watchStateStore = new WatchStateStore(this);
        playerPreferences = new PlayerPreferences(this);
        playerVolume = preferences.getFloat(PREF_VOLUME, 1f);
        if (playerVolume > 0f) {
            volumeBeforeMute = playerVolume;
        }

        configureWindow();
        buildInterface();
        handler.post(progressUpdater);
        handler.postDelayed(new Runnable() {
            @Override
            public void run() {
                initializeCastControls();
            }
        }, 750L);
        mediaIntentConsumed = savedInstanceState != null
                && savedInstanceState.getBoolean(STATE_MEDIA_INTENT_CONSUMED, false);
        pendingViewIntent = mediaIntentConsumed ? null : getIntent();
        connectController();
    }

    @Override
    protected void onResume() {
        super.onResume();
        playerPreferences = new PlayerPreferences(this);
        watchStateStore = new WatchStateStore(this);
        applyPlayerPreferences();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        mediaIntentConsumed = false;
        if (controller == null) {
            pendingViewIntent = intent;
        } else {
            if (handleViewIntent(intent)) {
                consumeMediaLaunchIntent(intent);
            }
        }
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        applyOrientationLayout();
    }

    @Override
    public void onPictureInPictureModeChanged(
            boolean isInPictureInPictureMode,
            Configuration newConfig) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig);
        inPictureInPicture = isInPictureInPictureMode;
        applyOrientationLayout();
    }

    @Override
    protected void onUserLeaveHint() {
        super.onUserLeaveHint();
        tryEnterPictureInPicture();
    }

    @Override
    public void onBackPressed() {
        if (hasPlaybackReturnDestination()) {
            returnToLibrary();
            return;
        }
        super.onBackPressed();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus && landscapeFullscreen) {
            setFullscreenSystemBars(true);
        }
    }

    @Override
    protected void onStop() {
        savePlaybackState();
        super.onStop();
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        outState.putBoolean(STATE_MEDIA_INTENT_CONSUMED, mediaIntentConsumed);
        super.onSaveInstanceState(outState);
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        subtitleExecutor.shutdownNow();
        savePlaybackState();
        if (playerView != null) {
            playerView.setPlayer(null);
        }
        if (controller != null) {
            controller.removeListener(playerListener);
            controller = null;
        }
        if (controllerFuture != null) {
            MediaController.releaseFuture(controllerFuture);
            controllerFuture = null;
        }
        super.onDestroy();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK || data == null) {
            return;
        }

        if (requestCode == REQUEST_OPEN_SUBTITLE) {
            attachExternalSubtitle(data);
            return;
        }
        if (requestCode != REQUEST_OPEN_MEDIA) {
            return;
        }

        Uri uri = data.getData();
        if (uri == null) {
            return;
        }

        boolean canRemember = false;
        if ((data.getFlags() & Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION) != 0) {
            try {
                getContentResolver().takePersistableUriPermission(
                        uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
                canRemember = true;
            } catch (SecurityException ignored) {
                // The selected provider can still grant access for this session.
            }
        }

        openMedia(uri, data.getType(), 0, canRemember);
    }

    private void configureWindow() {
        Window window = getWindow();
        window.setStatusBarColor(Color.TRANSPARENT);
        window.setNavigationBarColor(COLOR_BACKGROUND);

        if (Build.VERSION.SDK_INT >= 30) {
            window.setDecorFitsSystemWindows(false);
        } else {
            window.getDecorView().setSystemUiVisibility(
                    View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                            | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                            | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        }
        if (Build.VERSION.SDK_INT >= 29) {
            window.setNavigationBarContrastEnforced(false);
        }
    }

    private void applyOrientationLayout() {
        if (root == null || mediaFrame == null) {
            return;
        }
        if (inPictureInPicture) {
            headerSection.setVisibility(View.GONE);
            actionsSection.setVisibility(View.GONE);
            detailsSection.setVisibility(View.GONE);
            timeline.setVisibility(View.GONE);
            timesSection.setVisibility(View.GONE);
            controlsSection.setVisibility(View.GONE);
            bottomControlsSection.setVisibility(View.GONE);
            if (trackControlsSection != null) {
                trackControlsSection.setVisibility(View.GONE);
            }
            if (tvBackToLibraryButton != null) {
                tvBackToLibraryButton.setVisibility(View.GONE);
            }
            root.setPadding(0, 0, 0, 0);
            mediaFrame.setMinimumHeight(0);
            mediaFrame.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
            mediaFrame.setClipToOutline(false);
            playerView.setUseController(false);
            return;
        }
        boolean fullscreen = getResources().getConfiguration().orientation
                == Configuration.ORIENTATION_LANDSCAPE
                && currentIsVideo
                && !remotePlayback;
        landscapeFullscreen = fullscreen;
        int chromeVisibility = fullscreen ? View.GONE : View.VISIBLE;
        headerSection.setVisibility(chromeVisibility);
        actionsSection.setVisibility(chromeVisibility);
        detailsSection.setVisibility(chromeVisibility);
        timeline.setVisibility(chromeVisibility);
        timesSection.setVisibility(chromeVisibility);
        controlsSection.setVisibility(chromeVisibility);
        bottomControlsSection.setVisibility(chromeVisibility);
        if (trackControlsSection != null) {
            trackControlsSection.setVisibility(View.VISIBLE);
        }

        LinearLayout.LayoutParams mediaParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        if (!fullscreen) {
            mediaParams.topMargin = dp(7);
            mediaParams.bottomMargin = dp(12);
        }
        mediaFrame.setLayoutParams(mediaParams);
        mediaFrame.setMinimumHeight(fullscreen ? 0 : playerMinimumHeight());
        mediaFrame.setClipToOutline(!fullscreen);
        playerView.setUseController(fullscreen);
        if (fullscreen && controller != null && controller.getCurrentMediaItem() != null) {
            playerView.showController();
        }
        updateLibraryNavigation(fullscreen);

        setFullscreenSystemBars(fullscreen);
        root.requestApplyInsets();
        root.requestLayout();
        playerView.post(new Runnable() {
            @Override
            public void run() {
                clampVideoTranslation();
                applyVideoTransform();
            }
        });
    }

    private void tryEnterPictureInPicture() {
        if (Build.VERSION.SDK_INT < 26
                || inPictureInPicture
                || playerPreferences == null
                || !playerPreferences.pictureInPictureEnabled()
                || !currentIsVideo
                || remotePlayback
                || controller == null
                || controller.getCurrentMediaItem() == null
                || !controller.isPlaying()) {
            return;
        }
        try {
            VideoSize size = controller.getVideoSize();
            int width = size.width > 0 ? size.width : 16;
            int height = size.height > 0 ? size.height : 9;
            float ratio = width / (float) height;
            if (ratio < 0.45f || ratio > 2.35f) {
                width = 16;
                height = 9;
            }
            PictureInPictureParams.Builder builder = new PictureInPictureParams.Builder()
                    .setAspectRatio(new Rational(width, height));
            enterPictureInPictureMode(builder.build());
        } catch (RuntimeException ignored) {
            // Some media boxes advertise PiP but reject it at runtime.
        }
    }

    private void setFullscreenSystemBars(boolean fullscreen) {
        Window window = getWindow();
        if (Build.VERSION.SDK_INT >= 30) {
            WindowInsetsController insetsController = window.getInsetsController();
            if (insetsController != null) {
                int systemBars = WindowInsets.Type.statusBars()
                        | WindowInsets.Type.navigationBars();
                if (fullscreen) {
                    insetsController.hide(systemBars);
                    insetsController.setSystemBarsBehavior(
                            WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
                } else {
                    insetsController.show(systemBars);
                }
            }
            return;
        }

        int flags = View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION;
        if (fullscreen) {
            flags |= View.SYSTEM_UI_FLAG_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                    | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY;
        }
        window.getDecorView().setSystemUiVisibility(flags);
    }

    private void buildInterface() {
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(COLOR_BACKGROUND);
        root.setClipToPadding(false);
        final int sidePadding = dp(18);
        final int topPadding = dp(8);
        final int bottomPadding = dp(10);
        root.setPadding(sidePadding, topPadding, sidePadding, bottomPadding);
        root.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override
            public WindowInsets onApplyWindowInsets(View view, WindowInsets insets) {
                if (landscapeFullscreen) {
                    view.setPadding(0, 0, 0, 0);
                } else {
                    view.setPadding(
                            sidePadding,
                            topPadding + insets.getSystemWindowInsetTop(),
                            sidePadding,
                            bottomPadding + insets.getSystemWindowInsetBottom());
                }
                return insets;
            }
        });

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        headerLayout = header;
        headerSection = header;
        root.addView(header, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(58)));

        TextView logo = new TextView(this);
        logo.setText("▶");
        logo.setTextColor(COLOR_BACKGROUND);
        logo.setTextSize(18f);
        logo.setGravity(Gravity.CENTER);
        logo.setTypeface(Typeface.DEFAULT_BOLD);
        logo.setBackground(ripple(COLOR_ACCENT, dp(20), true));
        logo.setClickable(true);
        logo.setFocusable(true);
        logo.setContentDescription("Open PlainPlayer home");
        logo.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                startActivity(new Intent(MainActivity.this, HomeActivity.class));
            }
        });
        header.addView(logo, new LinearLayout.LayoutParams(dp(40), dp(40)));

        LinearLayout brand = new LinearLayout(this);
        brand.setOrientation(LinearLayout.VERTICAL);
        brand.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams brandParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        brandParams.leftMargin = dp(11);
        header.addView(brand, brandParams);

        TextView brandName = label("PlainPlayer", 19f, COLOR_TEXT, true);
        brand.addView(brandName);
        TextView offlineLabel = label("LOCAL FIRST  •  TORBOX OPTIONAL", 10f, COLOR_ACCENT, true);
        offlineLabel.setLetterSpacing(0.12f);
        brand.addView(offlineLabel);

        backToLibraryButton = pillButton("‹  LIBRARY", false);
        backToLibraryButton.setVisibility(View.GONE);
        backToLibraryButton.setContentDescription("Return to the TorBox library");
        backToLibraryButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                returnToLibrary();
            }
        });
        header.addView(backToLibraryButton, new LinearLayout.LayoutParams(dp(102), dp(38)));

        TextView settingsButton = roundTextButton("⚙", "PlainPlayer settings");
        settingsButton.setTextSize(20f);
        settingsButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                startActivity(new Intent(MainActivity.this, SettingsActivity.class));
            }
        });
        LinearLayout.LayoutParams settingsParams = new LinearLayout.LayoutParams(dp(40), dp(40));
        settingsParams.leftMargin = dp(6);
        header.addView(settingsButton, settingsParams);

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.CENTER_VERTICAL);
        actionsSection = actions;
        root.addView(actions, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48)));

        TextView openButton = pillButton("OPEN FILE", true);
        Drawable folder = getDrawable(R.drawable.ic_folder);
        openButton.setCompoundDrawablesWithIntrinsicBounds(folder, null, null, null);
        openButton.setCompoundDrawablePadding(dp(7));
        openButton.setContentDescription("Open an audio or video file");
        openButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                chooseFile();
            }
        });
        actions.addView(openButton, new LinearLayout.LayoutParams(0, dp(42), 1f));

        TextView playlistsButton = pillButton("PLAYLISTS", false);
        playlistsButton.setContentDescription("Open playlists");
        playlistsButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                startActivity(new Intent(MainActivity.this, PlaylistActivity.class));
            }
        });
        LinearLayout.LayoutParams playlistsParams = new LinearLayout.LayoutParams(
                0, dp(42), 0.9f);
        playlistsParams.leftMargin = dp(7);
        actions.addView(playlistsButton, playlistsParams);

        TextView torBoxButton = pillButton("TORBOX", false);
        torBoxButton.setContentDescription("Open optional TorBox library");
        torBoxButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                startActivity(new Intent(MainActivity.this, TorBoxActivity.class));
            }
        });
        LinearLayout.LayoutParams torBoxParams = new LinearLayout.LayoutParams(0, dp(42), 0.82f);
        torBoxParams.leftMargin = dp(7);
        actions.addView(torBoxButton, torBoxParams);

        mediaFrame = new FrameLayout(this);
        mediaFrame.setClipChildren(true);
        mediaFrame.setClipToOutline(true);
        mediaFrame.setBackground(rounded(COLOR_SURFACE, dp(18), false));
        mediaFrame.setMinimumHeight(playerMinimumHeight());
        LinearLayout.LayoutParams mediaParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        mediaParams.topMargin = dp(7);
        mediaParams.bottomMargin = dp(12);
        root.addView(mediaFrame, mediaParams);

        playerView = new PlayerView(this);
        playerView.setUseController(false);
        playerView.setControllerAutoShow(true);
        playerView.setVisibility(View.GONE);
        playerView.setBackgroundColor(COLOR_SURFACE);
        mediaFrame.addView(playerView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        configureVideoGestures();

        placeholder = new LinearLayout(this);
        placeholder.setOrientation(LinearLayout.VERTICAL);
        placeholder.setGravity(Gravity.CENTER);
        placeholder.setPadding(dp(24), dp(24), dp(24), dp(24));
        mediaFrame.addView(placeholder, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        placeholderIcon = label("♪", 62f, COLOR_ACCENT, true);
        placeholderIcon.setGravity(Gravity.CENTER);
        placeholder.addView(placeholderIcon, new LinearLayout.LayoutParams(dp(120), dp(94)));

        placeholderMessage = label("Choose an audio or video file", 14f, COLOR_MUTED, false);
        placeholderMessage.setGravity(Gravity.CENTER);
        placeholder.addView(placeholderMessage);

        loadingIndicator = new ProgressBar(this);
        loadingIndicator.setIndeterminateTintList(ColorStateList.valueOf(COLOR_ACCENT));
        loadingIndicator.setVisibility(View.GONE);
        FrameLayout.LayoutParams loadingParams = new FrameLayout.LayoutParams(dp(44), dp(44));
        loadingParams.gravity = Gravity.CENTER;
        mediaFrame.addView(loadingIndicator, loadingParams);

        gestureFeedback = label("", 18f, COLOR_TEXT, true);
        gestureFeedback.setGravity(Gravity.CENTER);
        gestureFeedback.setPadding(dp(18), dp(10), dp(18), dp(10));
        gestureFeedback.setBackground(rounded(Color.argb(210, 18, 24, 28), dp(24), false));
        gestureFeedback.setVisibility(View.GONE);
        FrameLayout.LayoutParams gestureFeedbackParams = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        gestureFeedbackParams.gravity = Gravity.CENTER;
        mediaFrame.addView(gestureFeedback, gestureFeedbackParams);

        LinearLayout trackControls = new LinearLayout(this);
        trackControls.setOrientation(LinearLayout.HORIZONTAL);
        trackControls.setGravity(Gravity.CENTER_VERTICAL);
        trackControlsSection = trackControls;

        subtitleTrackButton = pillButton("SUBS", false);
        subtitleTrackButton.setVisibility(View.GONE);
        subtitleTrackButton.setContentDescription("Choose subtitles");
        subtitleTrackButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                showSubtitleTrackPicker();
            }
        });
        trackControls.addView(subtitleTrackButton, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(38)));

        audioTrackButton = pillButton("AUDIO", false);
        audioTrackButton.setVisibility(View.GONE);
        audioTrackButton.setContentDescription("Choose audio track");
        audioTrackButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                showAudioTrackPicker();
            }
        });
        LinearLayout.LayoutParams audioTrackParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(38));
        audioTrackParams.leftMargin = dp(7);
        trackControls.addView(audioTrackButton, audioTrackParams);

        FrameLayout.LayoutParams trackControlParams = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(38));
        trackControlParams.gravity = Gravity.TOP | Gravity.END;
        trackControlParams.topMargin = dp(12);
        trackControlParams.rightMargin = dp(12);
        mediaFrame.addView(trackControls, trackControlParams);

        tvBackToLibraryButton = pillButton("‹  LIBRARY", false);
        tvBackToLibraryButton.setVisibility(View.GONE);
        tvBackToLibraryButton.setContentDescription("Return to the TorBox library");
        tvBackToLibraryButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                returnToLibrary();
            }
        });
        FrameLayout.LayoutParams tvLibraryParams = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(40));
        tvLibraryParams.gravity = Gravity.TOP | Gravity.START;
        tvLibraryParams.topMargin = dp(12);
        tvLibraryParams.leftMargin = dp(12);
        mediaFrame.addView(tvBackToLibraryButton, tvLibraryParams);

        mediaFrame.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                togglePlayback();
            }
        });

        LinearLayout details = new LinearLayout(this);
        details.setOrientation(LinearLayout.VERTICAL);
        detailsSection = details;
        root.addView(details, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        titleText = label("Nothing selected", 18f, COLOR_TEXT, true);
        titleText.setSingleLine(true);
        titleText.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        details.addView(titleText);

        subtitleText = label("Open a local file to begin", 12f, COLOR_MUTED, false);
        LinearLayout.LayoutParams subtitleParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        subtitleParams.topMargin = dp(2);
        details.addView(subtitleText, subtitleParams);

        timeline = new SeekBar(this);
        timeline.setMax(1000);
        timeline.setEnabled(false);
        timeline.setProgressTintList(ColorStateList.valueOf(COLOR_ACCENT));
        timeline.setProgressBackgroundTintList(ColorStateList.valueOf(COLOR_SURFACE_RAISED));
        timeline.setThumbTintList(ColorStateList.valueOf(COLOR_ACCENT));
        LinearLayout.LayoutParams timelineParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(38));
        timelineParams.topMargin = dp(5);
        root.addView(timeline, timelineParams);

        LinearLayout times = new LinearLayout(this);
        times.setOrientation(LinearLayout.HORIZONTAL);
        times.setGravity(Gravity.CENTER_VERTICAL);
        timesSection = times;
        root.addView(times, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(18)));

        elapsedText = label("0:00", 11f, COLOR_MUTED, false);
        times.addView(elapsedText, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        durationText = label("0:00", 11f, COLOR_MUTED, false);
        durationText.setGravity(Gravity.END);
        times.addView(durationText, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        timeline.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (fromUser && prepared) {
                    int duration = safeDuration();
                    elapsedText.setText(formatTime((long) duration * progress / 1000L));
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
                userSeeking = true;
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
                if (prepared) {
                    int duration = safeDuration();
                    seekTo((int) ((long) duration * seekBar.getProgress() / 1000L));
                }
                userSeeking = false;
            }
        });

        LinearLayout controls = new LinearLayout(this);
        controls.setOrientation(LinearLayout.HORIZONTAL);
        controls.setGravity(Gravity.CENTER);
        controlsSection = controls;
        LinearLayout.LayoutParams controlsParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(82));
        controlsParams.topMargin = dp(2);
        root.addView(controls, controlsParams);

        boolean compactControls = getResources().getConfiguration().screenWidthDp < 360;
        int edgeControlSize = compactControls ? 40 : 48;
        int seekControlSize = compactControls ? 44 : 52;
        int playControlSize = compactControls ? 62 : 72;
        int smallGap = compactControls ? 4 : 6;
        int playGap = compactControls ? 8 : 14;

        previousButton = roundTextButton("│◀", "Previous playlist item");
        previousButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                playPreviousItem();
            }
        });
        controls.addView(previousButton, new LinearLayout.LayoutParams(
                dp(edgeControlSize), dp(edgeControlSize)));

        TextView rewindButton = roundTextButton("−10", "Rewind 10 seconds");
        rewindButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                seekBy(-10_000);
            }
        });
        LinearLayout.LayoutParams rewindParams = new LinearLayout.LayoutParams(
                dp(seekControlSize), dp(seekControlSize));
        rewindParams.leftMargin = dp(smallGap);
        controls.addView(rewindButton, rewindParams);

        playButton = new ImageButton(this);
        playButton.setImageResource(R.drawable.ic_play);
        playButton.setScaleType(ImageButton.ScaleType.CENTER);
        playButton.setBackground(ripple(COLOR_ACCENT, dp(36), true));
        playButton.setContentDescription("Play");
        playButton.setEnabled(false);
        playButton.setAlpha(0.45f);
        playButton.setFocusable(true);
        DeviceUi.addRemoteFocusStyle(playButton);
        playButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                togglePlayback();
            }
        });
        LinearLayout.LayoutParams playParams = new LinearLayout.LayoutParams(
                dp(playControlSize), dp(playControlSize));
        playParams.leftMargin = dp(playGap);
        playParams.rightMargin = dp(playGap);
        controls.addView(playButton, playParams);

        TextView forwardButton = roundTextButton("+10", "Forward 10 seconds");
        forwardButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                seekBy(10_000);
            }
        });
        controls.addView(forwardButton, new LinearLayout.LayoutParams(
                dp(seekControlSize), dp(seekControlSize)));

        nextButton = roundTextButton("▶│", "Next playlist item");
        nextButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                playNextItem();
            }
        });
        LinearLayout.LayoutParams nextParams = new LinearLayout.LayoutParams(
                dp(edgeControlSize), dp(edgeControlSize));
        nextParams.leftMargin = dp(smallGap);
        controls.addView(nextButton, nextParams);
        updateQueueButtons();

        LinearLayout bottomControls = new LinearLayout(this);
        bottomControls.setOrientation(LinearLayout.HORIZONTAL);
        bottomControls.setGravity(Gravity.CENTER_VERTICAL);
        bottomControlsSection = bottomControls;
        root.addView(bottomControls, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48)));

        TextView speedLabel = label("SPEED", 10f, COLOR_MUTED, true);
        speedLabel.setLetterSpacing(0.08f);
        bottomControls.addView(speedLabel);

        speedButton = pillButton("1×", false);
        speedButton.setContentDescription("Playback speed, 1 times");
        speedButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                cyclePlaybackSpeed();
            }
        });
        LinearLayout.LayoutParams speedParams = new LinearLayout.LayoutParams(dp(66), dp(38));
        speedParams.leftMargin = dp(8);
        bottomControls.addView(speedButton, speedParams);

        View spacer = new View(this);
        bottomControls.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));

        volumeButton = new ImageButton(this);
        volumeButton.setImageResource(playerVolume == 0f
                ? R.drawable.ic_volume_off : R.drawable.ic_volume);
        volumeButton.setBackgroundColor(Color.TRANSPARENT);
        volumeButton.setContentDescription(playerVolume == 0f ? "Unmute" : "Mute");
        volumeButton.setFocusable(true);
        DeviceUi.addRemoteFocusStyle(volumeButton);
        volumeButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                toggleMute();
            }
        });
        bottomControls.addView(volumeButton, new LinearLayout.LayoutParams(dp(42), dp(42)));

        volumeSlider = new SeekBar(this);
        volumeSlider.setMax(100);
        volumeSlider.setProgress(Math.round(playerVolume * 100f));
        volumeSlider.setProgressTintList(ColorStateList.valueOf(COLOR_ACCENT));
        volumeSlider.setProgressBackgroundTintList(ColorStateList.valueOf(COLOR_SURFACE_RAISED));
        volumeSlider.setThumbTintList(ColorStateList.valueOf(COLOR_ACCENT));
        bottomControls.addView(volumeSlider, new LinearLayout.LayoutParams(dp(112), dp(38)));
        volumeSlider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                playerVolume = progress / 100f;
                if (playerVolume > 0f) {
                    volumeBeforeMute = playerVolume;
                }
                applyVolume(playerVolume);
                updateVolumeIcon();
                if (fromUser) {
                    preferences.edit().putFloat(PREF_VOLUME, playerVolume).apply();
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
                // No-op.
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
                // No-op.
            }
        });

        setContentView(root);
        applyOrientationLayout();
    }

    @SuppressLint("ClickableViewAccessibility")
    private void configureVideoGestures() {
        View contentFrame = playerView.findViewById(
                androidx.media3.ui.R.id.exo_content_frame);
        if (contentFrame instanceof ViewGroup) {
            ((ViewGroup) contentFrame).setClipChildren(false);
            ((ViewGroup) contentFrame).setClipToPadding(false);
        }
        final GestureDetector gestureDetector = new GestureDetector(
                this,
                new GestureDetector.SimpleOnGestureListener() {
                    @Override
                    public boolean onDown(MotionEvent event) {
                        return true;
                    }

                    @Override
                    public boolean onSingleTapConfirmed(MotionEvent event) {
                        playerView.performClick();
                        return true;
                    }

                    @Override
                    public boolean onDoubleTap(MotionEvent event) {
                        if (!currentIsVideo || remotePlayback || controller == null
                                || controller.getCurrentMediaItem() == null
                                || safeDuration() <= 0) {
                            return false;
                        }
                        boolean forward = event.getX() >= playerView.getWidth() / 2f;
                        seekBy(forward ? GESTURE_SEEK_MILLIS : -GESTURE_SEEK_MILLIS);
                        showGestureFeedback(
                                forward ? "+10 seconds" : "−10 seconds",
                                Gravity.CENTER_VERTICAL | (forward ? Gravity.END : Gravity.START));
                        return true;
                    }
                });

        final ScaleGestureDetector scaleDetector = new ScaleGestureDetector(
                this,
                new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                    @Override
                    public boolean onScaleBegin(ScaleGestureDetector detector) {
                        return currentIsVideo && !remotePlayback;
                    }

                    @Override
                    public boolean onScale(ScaleGestureDetector detector) {
                        float requestedZoom = videoZoom * detector.getScaleFactor();
                        videoZoom = Math.max(
                                MIN_VIDEO_ZOOM,
                                Math.min(MAX_VIDEO_ZOOM, requestedZoom));
                        clampVideoTranslation();
                        applyVideoTransform();
                        return true;
                    }

                    @Override
                    public void onScaleEnd(ScaleGestureDetector detector) {
                        if (videoZoom < 1.03f) {
                            videoZoom = MIN_VIDEO_ZOOM;
                            videoTranslationX = 0f;
                            videoTranslationY = 0f;
                            applyVideoTransform();
                        }
                        showGestureFeedback(
                                "Zoom " + Math.round(videoZoom * 100f) + "%"
                                        + (videoZoom > MIN_VIDEO_ZOOM ? "  •  drag to move" : ""),
                                Gravity.CENTER);
                    }
                });

        playerView.setContentDescription(
                "Video. Pinch to zoom. Double-tap left or right to seek 10 seconds.");
        playerView.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                if (landscapeFullscreen) {
                    if (playerView.isControllerFullyVisible()) {
                        playerView.hideController();
                    } else {
                        playerView.showController();
                    }
                } else {
                    mediaFrame.performClick();
                }
            }
        });
        playerView.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View view, MotionEvent event) {
                scaleDetector.onTouchEvent(event);
                gestureDetector.onTouchEvent(event);
                int action = event.getActionMasked();
                if (action == MotionEvent.ACTION_DOWN) {
                    lastVideoTouchX = event.getX();
                    lastVideoTouchY = event.getY();
                    panningVideo = false;
                } else if (action == MotionEvent.ACTION_MOVE
                        && event.getPointerCount() == 1
                        && !scaleDetector.isInProgress()
                        && videoZoom > MIN_VIDEO_ZOOM) {
                    float x = event.getX();
                    float y = event.getY();
                    float deltaX = x - lastVideoTouchX;
                    float deltaY = y - lastVideoTouchY;
                    if (Math.abs(deltaX) > 0.5f || Math.abs(deltaY) > 0.5f) {
                        panningVideo = true;
                        videoTranslationX += deltaX;
                        videoTranslationY += deltaY;
                        clampVideoTranslation();
                        applyVideoTransform();
                    }
                    lastVideoTouchX = x;
                    lastVideoTouchY = y;
                } else if (action == MotionEvent.ACTION_UP
                        || action == MotionEvent.ACTION_CANCEL) {
                    if (panningVideo) {
                        showGestureFeedback(
                                "Zoom " + Math.round(videoZoom * 100f) + "%",
                                Gravity.CENTER);
                    }
                    panningVideo = false;
                }
                return true;
            }
        });
    }

    private void applyVideoTransform() {
        if (playerView == null) {
            return;
        }
        View videoSurface = playerView.getVideoSurfaceView();
        if (videoSurface == null) {
            return;
        }
        videoSurface.setPivotX(videoSurface.getWidth() / 2f);
        videoSurface.setPivotY(videoSurface.getHeight() / 2f);
        videoSurface.setScaleX(videoZoom);
        videoSurface.setScaleY(videoZoom);
        videoSurface.setTranslationX(videoTranslationX);
        videoSurface.setTranslationY(videoTranslationY);
    }

    private void clampVideoTranslation() {
        if (playerView == null || videoZoom <= MIN_VIDEO_ZOOM) {
            videoTranslationX = 0f;
            videoTranslationY = 0f;
            return;
        }
        View videoSurface = playerView.getVideoSurfaceView();
        if (videoSurface == null) {
            return;
        }
        float scaledWidth = videoSurface.getWidth() * videoZoom;
        float scaledHeight = videoSurface.getHeight() * videoZoom;
        float maxX = Math.max(0f, (scaledWidth - playerView.getWidth()) / 2f);
        float maxY = Math.max(0f, (scaledHeight - playerView.getHeight()) / 2f);
        videoTranslationX = Math.max(-maxX, Math.min(maxX, videoTranslationX));
        videoTranslationY = Math.max(-maxY, Math.min(maxY, videoTranslationY));
    }

    private void resetVideoZoom() {
        videoZoom = MIN_VIDEO_ZOOM;
        videoTranslationX = 0f;
        videoTranslationY = 0f;
        applyVideoTransform();
    }

    private void showGestureFeedback(String message, int gravity) {
        if (gestureFeedback == null) {
            return;
        }
        gestureFeedback.animate().cancel();
        gestureFeedback.setAlpha(1f);
        gestureFeedback.setText(message);
        FrameLayout.LayoutParams params = (FrameLayout.LayoutParams)
                gestureFeedback.getLayoutParams();
        params.gravity = gravity;
        params.leftMargin = dp(32);
        params.rightMargin = dp(32);
        gestureFeedback.setLayoutParams(params);
        gestureFeedback.setVisibility(View.VISIBLE);
        gestureFeedback.animate()
                .alpha(0f)
                .setStartDelay(550L)
                .setDuration(220L)
                .withEndAction(new Runnable() {
                    @Override
                    public void run() {
                        gestureFeedback.setVisibility(View.GONE);
                    }
                })
                .start();
    }

    private void initializeCastControls() {
        if (castButton != null || headerLayout == null || isFinishing() || isDestroyed()) {
            return;
        }
        MediaRouteButton newCastButton = null;
        try {
            newCastButton = new MediaRouteButton(this);
            newCastButton.setContentDescription("Cast TorBox or other online media");
            newCastButton.setFocusable(true);
            DeviceUi.addRemoteFocusStyle(newCastButton);
            int insertionIndex = Math.min(2, headerLayout.getChildCount());
            headerLayout.addView(
                    newCastButton,
                    insertionIndex,
                    new LinearLayout.LayoutParams(dp(44), dp(44)));
            castButton = newCastButton;
            final ListenableFuture<Void> setupFuture =
                    MediaRouteButtonFactory.setUpMediaRouteButton(this, castButton);
            setupFuture.addListener(new Runnable() {
                @Override
                public void run() {
                    try {
                        setupFuture.get();
                        if (isFinishing() || isDestroyed()) {
                            return;
                        }
                        playerView.setMediaRouteButtonViewProvider(
                                new MediaRouteButtonViewProvider());
                    } catch (Exception | LinkageError castUnavailable) {
                        removeCastButton();
                    }
                }
            }, new Executor() {
                @Override
                public void execute(Runnable command) {
                    handler.post(command);
                }
            });
        } catch (RuntimeException | LinkageError castUnavailable) {
            // Some Android builds have absent or incompatible Cast services. The normal player
            // is already visible and remains fully usable when optional Cast setup fails.
            if (newCastButton != null && newCastButton.getParent() == headerLayout) {
                headerLayout.removeView(newCastButton);
            }
            castButton = null;
        }
    }

    private void removeCastButton() {
        if (castButton != null && castButton.getParent() == headerLayout) {
            headerLayout.removeView(castButton);
        }
        castButton = null;
    }

    private void connectController() {
        SessionToken token = new SessionToken(
                this, new ComponentName(this, PlaybackService.class));
        controllerFuture = new MediaController.Builder(this, token).buildAsync();
        Executor mainExecutor = new Executor() {
            @Override
            public void execute(Runnable command) {
                handler.post(command);
            }
        };
        controllerFuture.addListener(new Runnable() {
            @Override
            public void run() {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                try {
                    controller = controllerFuture.get();
                    controller.addListener(playerListener);
                    playerView.setPlayer(controller);
                    remotePlayback = controller.getDeviceInfo().playbackType
                            == DeviceInfo.PLAYBACK_TYPE_REMOTE;
                    applyVolume(playerVolume);
                    applyPlaybackSpeed();
                    applySubtitlePreference();
                    applyPlayerPreferences();
                    updateAudioTrackButton(controller.getCurrentTracks());
                    updateSubtitleTrackButton(controller.getCurrentTracks());

                    if (pendingOpenAfterConnection && currentUri != null) {
                        pendingOpenAfterConnection = false;
                        loadCurrentMediaIntoPlayer();
                    } else {
                        Intent launchIntent = pendingViewIntent;
                        boolean handledLaunchIntent = handleViewIntent(launchIntent);
                        if (handledLaunchIntent) {
                            consumeMediaLaunchIntent(launchIntent);
                        } else {
                            MediaItem currentItem = controller.getCurrentMediaItem();
                            if (currentItem != null) {
                                syncCurrentMediaItem(currentItem);
                                prepared = controller.getPlaybackState() == Player.STATE_READY;
                                updateMediaPresentation();
                                updateProgress();
                            } else {
                                restoreLastFile();
                            }
                        }
                    }
                    pendingViewIntent = null;
                } catch (Exception error) {
                    Toast.makeText(
                            MainActivity.this,
                            "PlainPlayer could not start its playback service.",
                            Toast.LENGTH_LONG).show();
                }
            }
        }, mainExecutor);
    }

    private void chooseFile() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        intent.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"audio/*", "video/*"});
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        try {
            startActivityForResult(Intent.createChooser(intent, "Choose audio or video"),
                    REQUEST_OPEN_MEDIA);
        } catch (Exception error) {
            Toast.makeText(this, "No file picker is available.", Toast.LENGTH_LONG).show();
        }
    }

    private boolean handleViewIntent(Intent intent) {
        if (intent != null && ACTION_OPEN_INTERNAL_PLAYLIST.equals(intent.getAction())) {
            return openInternalPlaylist(intent);
        }
        if (intent != null && ACTION_RESUME_LOCAL.equals(intent.getAction())) {
            String uriValue = intent.getStringExtra(EXTRA_INTERNAL_URI);
            if (uriValue == null || uriValue.trim().isEmpty()) {
                return false;
            }
            Uri uri = Uri.parse(uriValue);
            String scheme = uri.getScheme();
            if (!"content".equalsIgnoreCase(scheme) && !"file".equalsIgnoreCase(scheme)) {
                return false;
            }
            openMedia(
                    uri,
                    intent.getStringExtra(EXTRA_INTERNAL_MIME),
                    Math.max(0, intent.getIntExtra(EXTRA_INTERNAL_POSITION, 0)),
                    true,
                    intent.getStringExtra(EXTRA_INTERNAL_TITLE),
                    intent.getStringExtra(EXTRA_INTERNAL_SOURCE),
                    true,
                    intent.getStringExtra(SeriesAutoplay.EXTRA_IMDB_ID),
                    intent.getStringExtra(SeriesAutoplay.EXTRA_TITLE),
                    intent.getIntExtra(SeriesAutoplay.EXTRA_SEASON, -1),
                    intent.getIntExtra(SeriesAutoplay.EXTRA_EPISODE, 0));
            return true;
        }
        if (intent != null && ACTION_OPEN_INTERNAL.equals(intent.getAction())) {
            openedFromTorBoxLibrary = true;
            currentPlaylistName = null;
            String uriValue = intent.getStringExtra(EXTRA_INTERNAL_URI);
            if (uriValue == null || uriValue.trim().isEmpty()) {
                return false;
            }
            Uri uri = Uri.parse(uriValue);
            String scheme = uri.getScheme();
            boolean isSecureStream = "https".equalsIgnoreCase(scheme);
            boolean isOwnedDownload = "file".equalsIgnoreCase(scheme)
                    && TorBoxDownloads.isOwnedPath(this, uri.getPath());
            if (!isSecureStream && !isOwnedDownload) {
                Toast.makeText(this, "PlainPlayer rejected an unsafe media location.",
                        Toast.LENGTH_LONG).show();
                return false;
            }
            boolean remember = isOwnedDownload
                    && intent.getBooleanExtra(EXTRA_INTERNAL_REMEMBER, true);
            openMedia(
                    uri,
                    intent.getStringExtra(EXTRA_INTERNAL_MIME),
                    0,
                    remember,
                    intent.getStringExtra(EXTRA_INTERNAL_TITLE),
                    isSecureStream ? "TorBox stream" : "TorBox download",
                    intent.getBooleanExtra(EXTRA_INTERNAL_AUTOPLAY, true),
                    intent.getStringExtra(SeriesAutoplay.EXTRA_IMDB_ID),
                    intent.getStringExtra(SeriesAutoplay.EXTRA_TITLE),
                    intent.getIntExtra(SeriesAutoplay.EXTRA_SEASON, -1),
                    intent.getIntExtra(SeriesAutoplay.EXTRA_EPISODE, 0));
            return true;
        }
        if (intent == null || !Intent.ACTION_VIEW.equals(intent.getAction())
                || intent.getData() == null) {
            return false;
        }

        Uri uri = intent.getData();
        String scheme = uri.getScheme();
        if (scheme != null
                && !"content".equalsIgnoreCase(scheme)
                && !"file".equalsIgnoreCase(scheme)) {
            Toast.makeText(this, "Use the TorBox screen for online media.",
                    Toast.LENGTH_LONG).show();
            return false;
        }
        boolean canRemember = false;
        if ((intent.getFlags() & Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION) != 0) {
            try {
                getContentResolver().takePersistableUriPermission(
                        uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
                canRemember = true;
            } catch (SecurityException ignored) {
                // Most "Open with" grants only last while this activity is running.
            }
        }
        openMedia(uri, intent.getType(), 0, canRemember);
        return true;
    }

    /**
     * Media launch intents are commands, not durable activity state. Marking a successfully
     * handled command as consumed prevents an activity relaunch (including PiP window changes)
     * from loading the same stream again at position zero.
     */
    private void consumeMediaLaunchIntent(Intent intent) {
        mediaIntentConsumed = true;
        if (intent == null) {
            return;
        }
        intent.setAction(Intent.ACTION_MAIN);
        intent.setDataAndType(null, null);
        intent.replaceExtras((Bundle) null);
        setIntent(intent);
    }

    private boolean openInternalPlaylist(Intent intent) {
        ArrayList<String> uriValues = intent.getStringArrayListExtra(EXTRA_PLAYLIST_URIS);
        ArrayList<String> titles = intent.getStringArrayListExtra(EXTRA_PLAYLIST_TITLES);
        ArrayList<String> mimeTypes = intent.getStringArrayListExtra(EXTRA_PLAYLIST_MIMES);
        ArrayList<String> sources = intent.getStringArrayListExtra(EXTRA_PLAYLIST_SOURCES);
        boolean[] rememberValues = intent.getBooleanArrayExtra(EXTRA_PLAYLIST_REMEMBER);
        ArrayList<String> seriesImdbIds =
                intent.getStringArrayListExtra(EXTRA_PLAYLIST_SERIES_IMDB_IDS);
        ArrayList<String> seriesTitles =
                intent.getStringArrayListExtra(EXTRA_PLAYLIST_SERIES_TITLES);
        int[] seriesSeasons = intent.getIntArrayExtra(EXTRA_PLAYLIST_SERIES_SEASONS);
        int[] seriesEpisodes = intent.getIntArrayExtra(EXTRA_PLAYLIST_SERIES_EPISODES);
        if (uriValues == null || titles == null || mimeTypes == null
                || uriValues.size() != titles.size()
                || uriValues.size() != mimeTypes.size()) {
            Toast.makeText(this, "This playlist could not be opened.", Toast.LENGTH_LONG).show();
            return false;
        }

        String playlistName = intent.getStringExtra(EXTRA_PLAYLIST_NAME);
        if (TextUtils.isEmpty(playlistName)) {
            playlistName = "Playlist";
        }
        List<MediaItem> mediaItems = new ArrayList<>();
        int skippedPhoneOnlyItems = 0;
        for (int index = 0; index < uriValues.size(); index++) {
            Uri uri = Uri.parse(uriValues.get(index));
            String scheme = uri.getScheme();
            boolean secureStream = "https".equalsIgnoreCase(scheme);
            boolean localContent = "content".equalsIgnoreCase(scheme);
            boolean ownedDownload = "file".equalsIgnoreCase(scheme)
                    && TorBoxDownloads.isOwnedPath(this, uri.getPath());
            if (!secureStream && !localContent && !ownedDownload) {
                continue;
            }
            if (remotePlayback && !secureStream) {
                skippedPhoneOnlyItems++;
                continue;
            }

            String mime = normaliseMime(mimeTypes.get(index), uri);
            String title = TextUtils.isEmpty(titles.get(index))
                    ? "Playlist item " + (index + 1) : titles.get(index);
            String source = sources != null && index < sources.size()
                    && !TextUtils.isEmpty(sources.get(index))
                    ? sources.get(index)
                    : secureStream ? "Playlist • TorBox" : "Playlist • Device";
            boolean remember = !secureStream
                    && rememberValues != null
                    && index < rememberValues.length
                    && rememberValues[index];
            Bundle extras = new Bundle();
            extras.putBoolean(PlaybackService.EXTRA_REMEMBER, remember);
            extras.putString(PlaybackService.EXTRA_SOURCE, source);
            extras.putString(PlaybackService.EXTRA_PLAYLIST_NAME, playlistName);
            if (seriesImdbIds != null && seriesTitles != null
                    && seriesSeasons != null && seriesEpisodes != null
                    && index < seriesImdbIds.size() && index < seriesTitles.size()
                    && index < seriesSeasons.length && index < seriesEpisodes.length) {
                SeriesAutoplay.putMediaIdentity(
                        extras,
                        seriesImdbIds.get(index),
                        seriesTitles.get(index),
                        seriesSeasons[index],
                        seriesEpisodes[index]);
            }
            MediaMetadata metadata = new MediaMetadata.Builder()
                    .setTitle(title)
                    .setIsBrowsable(false)
                    .setIsPlayable(true)
                    .setMediaType(mime.startsWith("video/")
                            ? MediaMetadata.MEDIA_TYPE_VIDEO
                            : MediaMetadata.MEDIA_TYPE_MUSIC)
                    .setExtras(extras)
                    .build();
            mediaItems.add(new MediaItem.Builder()
                    .setMediaId(uri.toString())
                    .setUri(uri)
                    .setMimeType(mime)
                    .setMediaMetadata(metadata)
                    .build());
        }

        if (mediaItems.isEmpty() || controller == null) {
            Toast.makeText(this, remotePlayback
                            ? "This playlist has no online items that a Cast device can reach."
                            : "No playable playlist items were available.",
                    Toast.LENGTH_LONG).show();
            return false;
        }

        if (skippedPhoneOnlyItems > 0) {
            Toast.makeText(this,
                    skippedPhoneOnlyItems + (skippedPhoneOnlyItems == 1
                            ? " phone-only item was skipped while casting."
                            : " phone-only items were skipped while casting."),
                    Toast.LENGTH_LONG).show();
        }

        savePlaybackState();
        boolean returnToLibrary = intent.getBooleanExtra(
                EXTRA_PLAYLIST_RETURN_TO_LIBRARY, false);
        openedFromTorBoxLibrary = returnToLibrary;
        openedFromPlaylist = !returnToLibrary;
        currentPlaylistName = playlistName;
        prepared = false;
        loadingIndicator.setVisibility(View.VISIBLE);
        placeholder.setVisibility(View.GONE);
        audioTrackButton.setVisibility(View.GONE);
        subtitleTrackButton.setVisibility(View.GONE);
        timeline.setEnabled(false);
        timeline.setProgress(0);
        elapsedText.setText("0:00");
        durationText.setText("0:00");
        try {
            controller.setMediaItems(mediaItems, 0, 0L);
            syncCurrentMediaItem(mediaItems.get(0));
            applyVolume(playerVolume);
            applyPlaybackSpeed();
            controller.prepare();
            controller.play();
            updateQueueButtons();
            return true;
        } catch (Exception error) {
            showPlaybackError("This playlist could not be started.");
            return false;
        }
    }

    private void restoreLastFile() {
        String uriValue = preferences.getString(PREF_URI, null);
        if (uriValue == null || uriValue.trim().isEmpty()) {
            return;
        }
        currentTitle = preferences.getString(PREF_TITLE, null);
        int position = preferences.getInt(PREF_POSITION, 0);
        openMedia(
                Uri.parse(uriValue),
                preferences.getString(PREF_MIME, null),
                position,
                true,
                currentTitle,
                preferences.getString(PREF_SOURCE, "Device"));
    }

    private void openMedia(Uri uri, String suppliedMime, int resumePosition, boolean remember) {
        openMedia(uri, suppliedMime, resumePosition, remember, null, "Device");
    }

    private void openMedia(
            Uri uri,
            String suppliedMime,
            int resumePosition,
            boolean remember,
            String suppliedTitle,
            String suppliedSource) {
        openMedia(uri, suppliedMime, resumePosition, remember, suppliedTitle, suppliedSource,
                false);
    }

    private void openMedia(
            Uri uri,
            String suppliedMime,
            int resumePosition,
            boolean remember,
            String suppliedTitle,
            String suppliedSource,
            boolean autoPlay) {
        openMedia(
                uri,
                suppliedMime,
                resumePosition,
                remember,
                suppliedTitle,
                suppliedSource,
                autoPlay,
                null,
                null,
                -1,
                0);
    }

    private void openMedia(
            Uri uri,
            String suppliedMime,
            int resumePosition,
            boolean remember,
            String suppliedTitle,
            String suppliedSource,
            boolean autoPlay,
            String seriesImdbId,
            String seriesTitle,
            int seriesSeason,
            int seriesEpisode) {
        if (remotePlayback && !isCastUri(uri)) {
            Toast.makeText(this,
                    "Local and downloaded files stay on this device. Disconnect Cast first, "
                            + "or choose a TorBox stream.",
                    Toast.LENGTH_LONG).show();
            return;
        }
        savePlaybackState();
        openedFromPlaylist = false;
        if (!"TorBox stream".equals(suppliedSource)
                && !"TorBox download".equals(suppliedSource)) {
            openedFromTorBoxLibrary = false;
        }
        currentPlaylistName = null;
        currentUri = uri;
        currentMime = normaliseMime(suppliedMime, uri);
        currentTitle = suppliedTitle;
        if (currentTitle == null || currentTitle.trim().isEmpty()) {
            currentTitle = queryDisplayName(uri);
        }
        if (currentTitle == null || currentTitle.trim().isEmpty()) {
            currentTitle = uri.getLastPathSegment();
        }
        if (currentTitle == null || currentTitle.trim().isEmpty()) {
            currentTitle = "Local media";
        }
        currentSource = suppliedSource == null || suppliedSource.trim().isEmpty()
                ? "Device"
                : suppliedSource;
        rememberCurrent = remember;
        autoPlayCurrent = autoPlay;
        currentSeriesImdbId = seriesImdbId;
        currentSeriesTitle = seriesTitle;
        currentSeriesSeason = seriesSeason;
        currentSeriesEpisode = seriesEpisode;
        pendingSeekPosition = Math.max(0, resumePosition);
        currentPositionSnapshot = pendingSeekPosition;
        currentDurationSnapshot = 0;
        prepared = false;
        currentIsVideo = currentMime != null && currentMime.startsWith("video/");
        resetVideoZoom();

        titleText.setText(currentTitle);
        subtitleText.setText("TorBox stream".equals(currentSource)
                ? "PREPARING TORBOX STREAM…"
                : "LOADING OFFLINE FILE…");
        placeholder.setVisibility(View.GONE);
        playerView.setVisibility(currentIsVideo ? View.VISIBLE : View.GONE);
        audioTrackButton.setVisibility(View.GONE);
        subtitleTrackButton.setVisibility(View.GONE);
        loadingIndicator.setVisibility(View.VISIBLE);
        timeline.setEnabled(false);
        timeline.setProgress(0);
        elapsedText.setText("0:00");
        durationText.setText("0:00");
        setPlaybackButtonsEnabled(false);
        applyOrientationLayout();

        if (rememberCurrent) {
            preferences.edit()
                    .putString(PREF_URI, uri.toString())
                    .putString(PREF_MIME, currentMime)
                    .putString(PREF_TITLE, currentTitle)
                    .putString(PREF_SOURCE, currentSource)
                    .putInt(PREF_POSITION, pendingSeekPosition)
                    .apply();
        }

        if (controller == null) {
            pendingOpenAfterConnection = true;
            return;
        }
        loadCurrentMediaIntoPlayer();
    }

    private void loadCurrentMediaIntoPlayer() {
        if (controller == null || currentUri == null) {
            return;
        }
        if (remotePlayback && !isCastUri(currentUri)) {
            Toast.makeText(this,
                    "That file is stored only on this device and cannot be sent to Cast.",
                    Toast.LENGTH_LONG).show();
            return;
        }
        Bundle extras = new Bundle();
        extras.putBoolean(PlaybackService.EXTRA_REMEMBER, rememberCurrent);
        extras.putString(PlaybackService.EXTRA_SOURCE, currentSource);
        SeriesAutoplay.putMediaIdentity(
                extras,
                currentSeriesImdbId,
                currentSeriesTitle,
                currentSeriesSeason,
                currentSeriesEpisode);
        MediaMetadata metadata = new MediaMetadata.Builder()
                .setTitle(currentTitle)
                .setIsBrowsable(false)
                .setIsPlayable(true)
                .setMediaType(currentIsVideo
                        ? MediaMetadata.MEDIA_TYPE_VIDEO
                        : MediaMetadata.MEDIA_TYPE_MUSIC)
                .setExtras(extras)
                .build();
        MediaItem mediaItem = new MediaItem.Builder()
                .setMediaId(currentUri.toString())
                .setUri(currentUri)
                .setMimeType(currentMime)
                .setMediaMetadata(metadata)
                .build();
        try {
            controller.setMediaItem(mediaItem, pendingSeekPosition);
            applyVolume(playerVolume);
            applyPlaybackSpeed();
            controller.prepare();
            if (autoPlayCurrent) {
                controller.play();
            }
        } catch (Exception error) {
            showPlaybackError("This file could not be opened.");
        }
    }

    private static boolean isCastUri(Uri uri) {
        String scheme = uri == null ? null : uri.getScheme();
        return "https".equalsIgnoreCase(scheme) || "http".equalsIgnoreCase(scheme);
    }

    private void syncCurrentMediaItem(@Nullable MediaItem item) {
        if (item == null || item.localConfiguration == null) {
            return;
        }
        currentUri = item.localConfiguration.uri;
        currentMime = item.localConfiguration.mimeType;
        if (currentMime == null) {
            currentMime = normaliseMime(null, currentUri);
        }
        CharSequence metadataTitle = item.mediaMetadata.title;
        currentTitle = metadataTitle == null ? queryDisplayName(currentUri) : metadataTitle.toString();
        if (currentTitle == null || currentTitle.trim().isEmpty()) {
            currentTitle = "Local media";
        }
        Bundle extras = item.mediaMetadata.extras;
        rememberCurrent = extras == null
                || extras.getBoolean(PlaybackService.EXTRA_REMEMBER, true);
        currentSource = extras == null
                ? "Device"
                : extras.getString(PlaybackService.EXTRA_SOURCE, "Device");
        currentPlaylistName = extras == null
                ? null
                : extras.getString(PlaybackService.EXTRA_PLAYLIST_NAME, null);
        currentSeriesImdbId = extras == null
                ? null : extras.getString(SeriesAutoplay.EXTRA_IMDB_ID, null);
        currentSeriesTitle = extras == null
                ? null : extras.getString(SeriesAutoplay.EXTRA_TITLE, null);
        currentSeriesSeason = extras == null
                ? -1 : extras.getInt(SeriesAutoplay.EXTRA_SEASON, -1);
        currentSeriesEpisode = extras == null
                ? 0 : extras.getInt(SeriesAutoplay.EXTRA_EPISODE, 0);
        currentPositionSnapshot = 0;
        currentDurationSnapshot = 0;
        currentIsVideo = currentMime.startsWith("video/")
                || (controller != null && controller.getVideoSize().width > 0);
        titleText.setText(currentTitle);
        updateMediaPresentation();
        if (controller != null) {
            updateSubtitleTrackButton(controller.getCurrentTracks());
            maybeFindAutomaticSubtitles();
        }
        setPlaybackButtonsEnabled(true);
    }

    private void updateMediaPresentation() {
        boolean playlist = !TextUtils.isEmpty(currentPlaylistName);
        boolean torBoxStream = "TorBox stream".equals(currentSource)
                || (playlist && currentSource.contains("TorBox"));
        boolean torBoxDownload = "TorBox download".equals(currentSource);
        String queueLabel = playlist ? "  •  " + playlistPositionLabel() : "";
        if (remotePlayback) {
            boolean hasRemoteItem = controller != null
                    && controller.getCurrentMediaItem() != null;
            playerView.setVisibility(View.GONE);
            placeholder.setVisibility(View.VISIBLE);
            placeholderIcon.setText("▣");
            placeholderMessage.setText(hasRemoteItem
                    ? "Playing on your Cast device"
                    : "Connected — choose a TorBox stream");
            subtitleText.setText(hasRemoteItem
                    ? (currentIsVideo ? "VIDEO" : "AUDIO")
                            + "  •  CASTING  •  MEDIA3" + queueLabel
                    : "CAST CONNECTED  •  ONLINE MEDIA ONLY");
            applyOrientationLayout();
            return;
        }
        if (currentIsVideo) {
            placeholder.setVisibility(View.GONE);
            playerView.setVisibility(View.VISIBLE);
            subtitleText.setText(torBoxStream
                    ? "VIDEO  •  TORBOX STREAM  •  MEDIA3" + queueLabel
                    : torBoxDownload
                            ? "VIDEO  •  TORBOX DOWNLOAD  •  OFFLINE"
                            : playlist
                                    ? "VIDEO  •  PLAYLIST  •  MEDIA3" + queueLabel
                                    : "VIDEO  •  MEDIA3  •  OFFLINE");
        } else {
            playerView.setVisibility(View.GONE);
            placeholder.setVisibility(View.VISIBLE);
            placeholderIcon.setText("♫");
            placeholderMessage.setText(torBoxStream
                    ? "Streaming securely from TorBox"
                    : torBoxDownload
                            ? "Playing a saved TorBox file"
                            : "Playing from this device");
            subtitleText.setText(torBoxStream
                    ? "AUDIO  •  TORBOX STREAM  •  AUTO CONTROLS" + queueLabel
                    : torBoxDownload
                            ? "AUDIO  •  OFFLINE DOWNLOAD  •  AUTO READY"
                            : playlist
                                    ? "AUDIO  •  PLAYLIST  •  AUTO READY" + queueLabel
                                    : "AUDIO  •  OFFLINE  •  AUTO READY");
        }
        applyOrientationLayout();
    }

    private void updateLibraryNavigation(boolean fullscreen) {
        boolean torBoxMedia = "TorBox stream".equals(currentSource)
                || "TorBox download".equals(currentSource);
        boolean playlistMedia = !TextUtils.isEmpty(currentPlaylistName);
        boolean showNavigation = torBoxMedia || playlistMedia;
        boolean returnToPlaylists = playlistMedia && !openedFromTorBoxLibrary;
        boolean returnToSeries = currentSeriesSeason >= 0 && !TextUtils.isEmpty(currentSeriesImdbId)
                && !returnToPlaylists;
        String buttonText = returnToPlaylists
                ? "‹  PLAYLISTS"
                : returnToSeries ? "‹  SERIES" : "‹  LIBRARY";
        String description = returnToPlaylists
                ? "Return to playlists"
                : returnToSeries
                        ? "Return to the series page"
                        : "Return to the TorBox library";
        if (backToLibraryButton != null) {
            backToLibraryButton.setText(buttonText);
            backToLibraryButton.setContentDescription(description);
            backToLibraryButton.setVisibility(showNavigation ? View.VISIBLE : View.GONE);
        }
        if (tvBackToLibraryButton != null) {
            tvBackToLibraryButton.setText(buttonText);
            tvBackToLibraryButton.setContentDescription(description);
            tvBackToLibraryButton.setVisibility(
                    showNavigation && fullscreen
                            ? View.VISIBLE : View.GONE);
            if (tvBackToLibraryButton.getVisibility() == View.VISIBLE) {
                tvBackToLibraryButton.bringToFront();
            }
        }
    }

    private boolean hasPlaybackReturnDestination() {
        return openedFromPlaylist
                || openedFromTorBoxLibrary
                || !TextUtils.isEmpty(currentPlaylistName)
                || !TextUtils.isEmpty(currentSeriesImdbId)
                || "TorBox stream".equals(currentSource)
                || "TorBox download".equals(currentSource);
    }

    private void returnToLibrary() {
        boolean returnToPlaylists = !openedFromTorBoxLibrary
                && (openedFromPlaylist || !TextUtils.isEmpty(currentPlaylistName));
        Intent navigationIntent = new Intent(
                this,
                returnToPlaylists ? PlaylistActivity.class : TorBoxActivity.class);
        navigationIntent.addFlags(
                Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        startActivity(navigationIntent);
        finish();
    }

    private void updateAudioTrackButton(Tracks tracks) {
        if (audioTrackButton == null) {
            return;
        }
        int supportedTrackCount = 0;
        Format selectedFormat = null;
        for (Tracks.Group group : tracks.getGroups()) {
            if (group.getType() != C.TRACK_TYPE_AUDIO) {
                continue;
            }
            for (int index = 0; index < group.length; index++) {
                if (!group.isTrackSupported(index)) {
                    continue;
                }
                supportedTrackCount++;
                if (group.isTrackSelected(index)) {
                    selectedFormat = group.getTrackFormat(index);
                }
            }
        }

        if (supportedTrackCount < 2) {
            audioTrackButton.setVisibility(View.GONE);
            return;
        }

        String selectedLanguage = selectedFormat == null
                ? ""
                : displayAudioLanguage(selectedFormat.language);
        audioTrackButton.setText(selectedLanguage.isEmpty()
                || "Unknown language".equals(selectedLanguage)
                        ? "AUDIO"
                        : selectedLanguage.toUpperCase(Locale.getDefault()) + "  ▾");
        audioTrackButton.setContentDescription(selectedLanguage.isEmpty()
                ? "Choose audio track"
                : "Choose audio track. Current language " + selectedLanguage);
        audioTrackButton.setVisibility(View.VISIBLE);
        audioTrackButton.bringToFront();
    }

    private void showAudioTrackPicker() {
        if (controller == null || controller.getCurrentMediaItem() == null) {
            Toast.makeText(this, "Open a file before choosing audio.", Toast.LENGTH_SHORT).show();
            return;
        }

        final List<Tracks.Group> audioGroups = new ArrayList<>();
        final List<Integer> audioIndices = new ArrayList<>();
        final List<String> optionLabels = new ArrayList<>();
        optionLabels.add("Automatic (system/default)");
        int checkedIndex = 0;
        int trackNumber = 0;
        for (Tracks.Group group : controller.getCurrentTracks().getGroups()) {
            if (group.getType() != C.TRACK_TYPE_AUDIO) {
                continue;
            }
            for (int index = 0; index < group.length; index++) {
                if (!group.isTrackSupported(index)) {
                    continue;
                }
                trackNumber++;
                audioGroups.add(group);
                audioIndices.add(index);
                optionLabels.add(formatAudioTrackLabel(
                        group.getTrackFormat(index),
                        trackNumber));
                if (group.isTrackSelected(index)) {
                    checkedIndex = optionLabels.size() - 1;
                }
            }
        }

        if (audioGroups.isEmpty()) {
            Toast.makeText(this,
                    "No selectable audio tracks were found in this file.",
                    Toast.LENGTH_LONG).show();
            return;
        }

        CharSequence[] options = optionLabels.toArray(new CharSequence[0]);
        new AlertDialog.Builder(this)
                .setTitle("Audio track")
                .setSingleChoiceItems(options, checkedIndex,
                        new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface dialog, int which) {
                                if (controller == null) {
                                    dialog.dismiss();
                                    return;
                                }
                                try {
                                    if (which == 0) {
                                        controller.setTrackSelectionParameters(
                                                controller.getTrackSelectionParameters()
                                                        .buildUpon()
                                                        .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
                                                        .build());
                                        Toast.makeText(MainActivity.this,
                                                "Audio selection set to automatic.",
                                                Toast.LENGTH_SHORT).show();
                                    } else {
                                        int optionIndex = which - 1;
                                        Tracks.Group group = audioGroups.get(optionIndex);
                                        int trackIndex = audioIndices.get(optionIndex);
                                        controller.setTrackSelectionParameters(
                                                controller.getTrackSelectionParameters()
                                                        .buildUpon()
                                                        .setOverrideForType(
                                                                new TrackSelectionOverride(
                                                                        group.getMediaTrackGroup(),
                                                                        trackIndex))
                                                        .build());
                                        Toast.makeText(MainActivity.this,
                                                "Using " + optionLabels.get(which) + ".",
                                                Toast.LENGTH_SHORT).show();
                                    }
                                    updateAudioTrackButton(controller.getCurrentTracks());
                                } catch (Exception error) {
                                    Toast.makeText(MainActivity.this,
                                            "This audio track could not be selected.",
                                            Toast.LENGTH_LONG).show();
                                }
                                dialog.dismiss();
                            }
                        })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private String formatAudioTrackLabel(Format format, int trackNumber) {
        StringBuilder label = new StringBuilder(displayAudioLanguage(format.language));
        if (!TextUtils.isEmpty(format.label)
                && !format.label.equalsIgnoreCase(label.toString())) {
            label.append("  •  ").append(format.label.trim());
        }
        if (format.channelCount == 1) {
            label.append("  •  Mono");
        } else if (format.channelCount == 2) {
            label.append("  •  Stereo");
        } else if (format.channelCount == 6) {
            label.append("  •  5.1");
        } else if (format.channelCount == 8) {
            label.append("  •  7.1");
        } else if (format.channelCount > 0) {
            label.append("  •  ").append(format.channelCount).append(" channels");
        }
        if (format.bitrate > 0) {
            label.append("  •  ").append(Math.round(format.bitrate / 1000f)).append(" kbps");
        }
        label.append("  •  Track ").append(trackNumber);
        return label.toString();
    }

    private String displayAudioLanguage(@Nullable String languageTag) {
        if (TextUtils.isEmpty(languageTag) || "und".equalsIgnoreCase(languageTag)) {
            return "Unknown language";
        }
        Locale locale = Locale.forLanguageTag(languageTag.replace('_', '-'));
        String displayName = locale.getDisplayName(Locale.getDefault());
        if (TextUtils.isEmpty(displayName)) {
            return languageTag.toUpperCase(Locale.getDefault());
        }
        return displayName;
    }

    private void updateSubtitleTrackButton(Tracks tracks) {
        if (subtitleTrackButton == null) {
            return;
        }
        if (!currentIsVideo || controller == null || controller.getCurrentMediaItem() == null) {
            subtitleTrackButton.setVisibility(View.GONE);
            return;
        }

        Format selectedFormat = null;
        int supportedTrackCount = 0;
        for (Tracks.Group group : tracks.getGroups()) {
            if (group.getType() != C.TRACK_TYPE_TEXT) {
                continue;
            }
            for (int index = 0; index < group.length; index++) {
                if (!group.isTrackSupported(index)) {
                    continue;
                }
                supportedTrackCount++;
                if (group.isTrackSelected(index)) {
                    selectedFormat = group.getTrackFormat(index);
                }
            }
        }

        boolean enabled = playerPreferences != null
                ? !PlayerPreferences.SUBTITLES_OFF.equals(playerPreferences.subtitleMode())
                : preferences.getBoolean(PREF_SUBTITLES_ENABLED, false);
        if (!enabled) {
            subtitleTrackButton.setText("SUBS OFF  ▾");
            subtitleTrackButton.setContentDescription("Choose subtitles. Subtitles are off");
        } else if (selectedFormat != null) {
            String language = displayAudioLanguage(selectedFormat.language);
            subtitleTrackButton.setText("Unknown language".equals(language)
                    ? "SUBS  ▾"
                    : language.toUpperCase(Locale.getDefault()) + "  ▾");
            subtitleTrackButton.setContentDescription(
                    "Choose subtitles. Current language " + language);
        } else {
            subtitleTrackButton.setText(supportedTrackCount > 0 ? "SUBS AUTO  ▾" : "SUBS  ▾");
            subtitleTrackButton.setContentDescription("Choose subtitles");
        }
        subtitleTrackButton.setVisibility(View.VISIBLE);
    }

    private void showSubtitleTrackPicker() {
        if (controller == null || controller.getCurrentMediaItem() == null) {
            Toast.makeText(this, "Open a video before choosing subtitles.",
                    Toast.LENGTH_SHORT).show();
            return;
        }

        final List<Tracks.Group> textGroups = new ArrayList<>();
        final List<Integer> textIndices = new ArrayList<>();
        final List<String> optionLabels = new ArrayList<>();
        optionLabels.add("Off");
        optionLabels.add("Automatic");
        int checkedIndex = playerPreferences != null
                && !PlayerPreferences.SUBTITLES_OFF.equals(playerPreferences.subtitleMode())
                        ? 1 : 0;
        int trackNumber = 0;
        for (Tracks.Group group : controller.getCurrentTracks().getGroups()) {
            if (group.getType() != C.TRACK_TYPE_TEXT) {
                continue;
            }
            for (int index = 0; index < group.length; index++) {
                if (!group.isTrackSupported(index)) {
                    continue;
                }
                trackNumber++;
                textGroups.add(group);
                textIndices.add(index);
                optionLabels.add(formatSubtitleTrackLabel(
                        group.getTrackFormat(index), trackNumber));
                if (group.isTrackSelected(index)) {
                    checkedIndex = optionLabels.size() - 1;
                }
            }
        }
        final int onlineOption = optionLabels.size();
        optionLabels.add("Find online subtitles / try another…");
        final int legacyOnlineOption=optionLabels.size();
        optionLabels.add("OpenSubtitles with my API key…");
        final int externalFileOption = optionLabels.size();
        optionLabels.add("Choose subtitle file…");

        CharSequence[] options = optionLabels.toArray(new CharSequence[0]);
        new AlertDialog.Builder(this)
                .setTitle("Subtitles")
                .setSingleChoiceItems(options, checkedIndex,
                        new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface dialog, int which) {
                                subtitleRequestGeneration++;
                                subtitleAttemptedIdentity=subtitleIdentity();
                                if (which == onlineOption) {
                                    dialog.dismiss();
                                    findAutomaticSubtitles(false);
                                    return;
                                }
                                if (which == legacyOnlineOption) {
                                    dialog.dismiss(); searchOnlineSubtitles(); return;
                                }
                                if (which == externalFileOption) {
                                    dialog.dismiss();
                                    chooseExternalSubtitle();
                                    return;
                                }
                                if (controller == null) {
                                    dialog.dismiss();
                                    return;
                                }
                                try {
                                    if (which == 0) {
                                        playerPreferences.setSubtitleMode(
                                                PlayerPreferences.SUBTITLES_OFF);
                                        preferences.edit()
                                                .putBoolean(PREF_SUBTITLES_ENABLED, false)
                                                .remove(PREF_SUBTITLE_LANGUAGE)
                                                .apply();
                                        controller.setTrackSelectionParameters(
                                                controller.getTrackSelectionParameters()
                                                        .buildUpon()
                                                        .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                                                        .setTrackTypeDisabled(
                                                                C.TRACK_TYPE_TEXT, true)
                                                        .build());
                                        Toast.makeText(MainActivity.this,
                                                "Subtitles turned off.",
                                                Toast.LENGTH_SHORT).show();
                                    } else if (which == 1) {
                                        playerPreferences.setSubtitleMode(
                                                PlayerPreferences.SUBTITLES_ALWAYS);
                                        preferences.edit()
                                                .putBoolean(PREF_SUBTITLES_ENABLED, true)
                                                .remove(PREF_SUBTITLE_LANGUAGE)
                                                .apply();
                                        controller.setTrackSelectionParameters(
                                                controller.getTrackSelectionParameters()
                                                        .buildUpon()
                                                        .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                                                        .setPreferredTextLanguage(null)
                                                        .setTrackTypeDisabled(
                                                                C.TRACK_TYPE_TEXT, false)
                                                        .build());
                                        Toast.makeText(MainActivity.this,
                                                "Subtitle selection set to automatic.",
                                                Toast.LENGTH_SHORT).show();
                                    } else {
                                        playerPreferences.setSubtitleMode(
                                                PlayerPreferences.SUBTITLES_ALWAYS);
                                        int optionIndex = which - 2;
                                        Tracks.Group group = textGroups.get(optionIndex);
                                        int trackIndex = textIndices.get(optionIndex);
                                        Format format = group.getTrackFormat(trackIndex);
                                        SharedPreferences.Editor editor = preferences.edit()
                                                .putBoolean(PREF_SUBTITLES_ENABLED, true);
                                        if (TextUtils.isEmpty(format.language)
                                                || "und".equalsIgnoreCase(format.language)) {
                                            editor.remove(PREF_SUBTITLE_LANGUAGE);
                                        } else {
                                            editor.putString(
                                                    PREF_SUBTITLE_LANGUAGE, format.language);
                                        }
                                        editor.apply();
                                        controller.setTrackSelectionParameters(
                                                controller.getTrackSelectionParameters()
                                                        .buildUpon()
                                                        .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                                                        .setTrackTypeDisabled(
                                                                C.TRACK_TYPE_TEXT, false)
                                                        .setOverrideForType(
                                                                new TrackSelectionOverride(
                                                                        group.getMediaTrackGroup(),
                                                                        trackIndex))
                                                        .build());
                                        Toast.makeText(MainActivity.this,
                                                "Using " + optionLabels.get(which) + ".",
                                                Toast.LENGTH_SHORT).show();
                                    }
                                    if (which == 1) {
                                        applyPlayerPreferences(); subtitleAttemptedIdentity="";
                                        maybeFindAutomaticSubtitles();
                                    }
                                    updateSubtitleTrackButton(controller.getCurrentTracks());
                                } catch (Exception error) {
                                    Toast.makeText(MainActivity.this,
                                            "This subtitle track could not be selected.",
                                            Toast.LENGTH_LONG).show();
                                }
                                dialog.dismiss();
                            }
                        })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private String formatSubtitleTrackLabel(Format format, int trackNumber) {
        StringBuilder label = new StringBuilder(displayAudioLanguage(format.language));
        if (!TextUtils.isEmpty(format.label)
                && !format.label.equalsIgnoreCase(label.toString())) {
            label.append("  •  ").append(format.label.trim());
        }
        label.append("  •  Track ").append(trackNumber);
        return label.toString();
    }

    private void applySubtitlePreference() {
        if (controller == null) {
            return;
        }
        boolean enabled = preferences.getBoolean(PREF_SUBTITLES_ENABLED, false);
        String language = preferences.getString(PREF_SUBTITLE_LANGUAGE, null);
        try {
            androidx.media3.common.TrackSelectionParameters.Builder builder =
                    controller.getTrackSelectionParameters()
                            .buildUpon()
                            .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, !enabled);
            if (enabled && !TextUtils.isEmpty(language)) {
                builder.setPreferredTextLanguage(language);
            }
            controller.setTrackSelectionParameters(builder.build());
        } catch (Exception ignored) {
            // The current remote receiver may not expose local track selection.
        }
    }

    private void applyPlayerPreferences() {
        if (playerPreferences == null || playerView == null) {
            return;
        }
        if (playerView.getSubtitleView() != null) {
            playerView.getSubtitleView().setFractionalTextSize(
                    androidx.media3.ui.SubtitleView.DEFAULT_TEXT_SIZE_FRACTION
                            * playerPreferences.subtitleScale());
            playerView.getSubtitleView().setBottomPaddingFraction(
                    playerPreferences.subtitleBottomPadding());
            String style = playerPreferences.subtitleStyle();
            if (PlayerPreferences.SUBTITLE_STYLE_SYSTEM.equals(style)) {
                playerView.getSubtitleView().setApplyEmbeddedStyles(true);
                playerView.getSubtitleView().setUserDefaultStyle();
            } else {
                playerView.getSubtitleView().setApplyEmbeddedStyles(false);
                boolean contrast = PlayerPreferences.SUBTITLE_STYLE_HIGH_CONTRAST.equals(style);
                boolean yellow = PlayerPreferences.SUBTITLE_STYLE_YELLOW.equals(style);
                playerView.getSubtitleView().setStyle(new CaptionStyleCompat(
                        yellow ? Color.YELLOW : Color.WHITE,
                        contrast ? Color.BLACK : Color.TRANSPARENT,
                        Color.TRANSPARENT,
                        contrast ? CaptionStyleCompat.EDGE_TYPE_NONE
                                : CaptionStyleCompat.EDGE_TYPE_OUTLINE,
                        Color.BLACK,
                        Typeface.DEFAULT_BOLD));
            }
        }
        if (controller == null) {
            return;
        }
        try {
            List<String> audio = playerPreferences.preferredAudioLanguages();
            List<String> text = playerPreferences.preferredSubtitleLanguages();
            String subtitleMode = playerPreferences.subtitleMode();
            androidx.media3.common.TrackSelectionParameters.Builder builder =
                    controller.getTrackSelectionParameters().buildUpon()
                            .setPreferredAudioLanguages(audio.toArray(new String[0]))
                            .setPreferredTextLanguages(text.toArray(new String[0]));
            if (PlayerPreferences.SUBTITLES_OFF.equals(subtitleMode)) {
                builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true);
            } else if (PlayerPreferences.SUBTITLES_FORCED.equals(subtitleMode)) {
                builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                        .setSelectTextByDefault(false)
                        .setIgnoredTextSelectionFlags(C.SELECTION_FLAG_DEFAULT)
                        .setPreferredTextRoleFlags(0);
            } else {
                builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                        .setSelectTextByDefault(true)
                        .setIgnoredTextSelectionFlags(0)
                        .setPreferredTextRoleFlags(0);
            }
            controller.setTrackSelectionParameters(builder.build());
        } catch (Exception ignored) {
            // A Cast receiver may not expose local track-selection controls.
        }
    }

    private void chooseExternalSubtitle() {
        if (remotePlayback) {
            Toast.makeText(this,
                    "External subtitle files stay on this device. Disconnect Cast first.",
                    Toast.LENGTH_LONG).show();
            return;
        }
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        intent.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{
                MimeTypes.APPLICATION_SUBRIP,
                MimeTypes.TEXT_VTT,
                MimeTypes.TEXT_SSA,
                MimeTypes.APPLICATION_TTML,
                "text/plain"
        });
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        try {
            startActivityForResult(
                    Intent.createChooser(intent, "Choose subtitle file"),
                    REQUEST_OPEN_SUBTITLE);
        } catch (Exception error) {
            Toast.makeText(this, "No subtitle file picker is available.",
                    Toast.LENGTH_LONG).show();
        }
    }

    private void attachExternalSubtitle(Intent data) {
        Uri uri = data.getData();
        if (uri == null || controller == null || controller.getCurrentMediaItem() == null) {
            return;
        }
        if ((data.getFlags() & Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION) != 0) {
            try {
                getContentResolver().takePersistableUriPermission(
                        uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (SecurityException ignored) {
                // Session access is still sufficient for providers without persistent grants.
            }
        }

        String mimeType = subtitleMimeType(uri, data.getType());
        if (mimeType == null) {
            Toast.makeText(this,
                    "Choose an SRT, VTT, ASS/SSA, or TTML subtitle file.",
                    Toast.LENGTH_LONG).show();
            return;
        }
        String label = queryDisplayName(uri);
        attachSubtitleUri(uri, mimeType, label);
    }

    private void attachSubtitleUri(Uri uri, String mimeType, String label) {
        attachSubtitleUri(uri,mimeType,label,null,false);
    }

    private void attachSubtitleUri(Uri uri,String mimeType,String label,String language,boolean automatic) {
        if (uri == null || controller == null || controller.getCurrentMediaItem() == null) {
            return;
        }
        MediaItem.SubtitleConfiguration configuration =
                new MediaItem.SubtitleConfiguration.Builder(uri)
                        .setMimeType(mimeType)
                        .setLabel(TextUtils.isEmpty(label) ? "External subtitles" : label)
                        .setLanguage(language)
                        .setSelectionFlags(automatic && PlayerPreferences.SUBTITLES_FORCED.equals(playerPreferences.subtitleMode()) ? C.SELECTION_FLAG_FORCED : C.SELECTION_FLAG_DEFAULT)
                        .build();
        try {
            int index = controller.getCurrentMediaItemIndex();
            long position = Math.max(0L, controller.getCurrentPosition());
            boolean shouldPlay = controller.getPlayWhenReady();
            MediaItem updated = controller.getCurrentMediaItem()
                    .buildUpon()
                    .setSubtitleConfigurations(Collections.singletonList(configuration))
                    .build();
            if (!automatic) playerPreferences.setSubtitleMode(PlayerPreferences.SUBTITLES_ALWAYS);
            preferences.edit()
                    .putBoolean(PREF_SUBTITLES_ENABLED, true)
                    .remove(PREF_SUBTITLE_LANGUAGE)
                    .apply();
            controller.setTrackSelectionParameters(
                    controller.getTrackSelectionParameters()
                            .buildUpon()
                            .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT,false)
                            .setPreferredTextLanguage(language)
                            .setSelectTextByDefault(!automatic || !PlayerPreferences.SUBTITLES_FORCED.equals(playerPreferences.subtitleMode()))
                            .setIgnoredTextSelectionFlags(automatic && PlayerPreferences.SUBTITLES_FORCED.equals(playerPreferences.subtitleMode()) ? C.SELECTION_FLAG_DEFAULT : 0)
                            .build());
            controller.replaceMediaItem(index, updated);
            controller.seekTo(index, position);
            controller.prepare();
            if (shouldPlay) {
                controller.play();
            }
            Toast.makeText(this, "External subtitles attached.", Toast.LENGTH_SHORT).show();
        } catch (Exception error) {
            Toast.makeText(this, "That subtitle file could not be attached.",
                    Toast.LENGTH_LONG).show();
        }
    }

    private String subtitleIdentity() {
        if(controller==null || controller.getCurrentMediaItem()==null)return "";
        MediaItem item=controller.getCurrentMediaItem();
        return item.mediaId+"|"+(item.localConfiguration==null?"":item.localConfiguration.uri.toString());
    }
    private boolean hasPreferredEmbeddedSubtitles() {
        if(controller==null)return false;
        for(Tracks.Group group:controller.getCurrentTracks().getGroups()) {
            if(group.getType()!=C.TRACK_TYPE_TEXT)continue;
            for(int i=0;i<group.length;i++) {
                if(!group.isTrackSupported(i))continue;
                Format f=group.getTrackFormat(i);
                if(PlayerPreferences.SUBTITLES_FORCED.equals(playerPreferences.subtitleMode()) && (f.selectionFlags&C.SELECTION_FLAG_FORCED)==0)continue;
                for(String lang:playerPreferences.preferredSubtitleLanguages())if(AutoSubtitleClient.language(lang).equals(AutoSubtitleClient.language(f.language)))return true;
            }
        }
        return false;
    }
    private void maybeFindAutomaticSubtitles() {
        if(controller==null || playerPreferences==null || remotePlayback || !currentIsVideo
                || PlayerPreferences.SUBTITLES_OFF.equals(playerPreferences.subtitleMode())
                || controller.getPlaybackState()!=Player.STATE_READY || controller.getCurrentTracks().getGroups().isEmpty()
                || !playerPreferences.automaticOnlineSubtitles() || hasPreferredEmbeddedSubtitles())return;
        MediaItem item=controller.getCurrentMediaItem();
        if(item==null || (item.localConfiguration!=null && !item.localConfiguration.subtitleConfigurations.isEmpty()))return;
        String identity=subtitleIdentity();if(identity.equals(subtitleAttemptedIdentity))return;
        subtitleAttemptedIdentity=identity;if(TextUtils.isEmpty(currentSeriesImdbId))return;
        findAutomaticSubtitles(true);
    }
    private boolean subtitleRequestValid(String identity,int generation) {
        return !isFinishing() && !isDestroyed() && !remotePlayback && generation==subtitleRequestGeneration && identity.equals(subtitleIdentity());
    }
    private void subtitleLookupError(String identity,int generation,Exception error,boolean automatic) {
        runOnUiThread(() -> {if(subtitleRequestValid(identity,generation))Toast.makeText(this,automatic?"Subtitles unavailable. Use SUBS to retry; playback will continue.":error.getMessage(),Toast.LENGTH_LONG).show();});
    }
    private void findAutomaticSubtitles(boolean automatic) {
        if(controller==null || controller.getCurrentMediaItem()==null)return;
        if(remotePlayback){if(!automatic)Toast.makeText(this,"Disconnect Cast to use downloaded subtitles on this device.",Toast.LENGTH_LONG).show();return;}
        final int generation=++subtitleRequestGeneration;
        final String identity=subtitleIdentity(),imdb=currentSeriesImdbId,release=currentTitle,mode=playerPreferences.subtitleMode();
        final int season=currentSeriesSeason,episode=currentSeriesEpisode;
        final List<String> languages=playerPreferences.preferredSubtitleLanguages();
        final float shift=playerPreferences.onlineSubtitleShiftSeconds();
        if(!automatic)Toast.makeText(this,"Finding matching subtitles…",Toast.LENGTH_SHORT).show();
        subtitleExecutor.execute(() -> {
            try {
                List<AutoSubtitleClient.Result> results=autoSubtitleClient.search(imdb,season,episode,languages,release,automatic && PlayerPreferences.SUBTITLES_FORCED.equals(mode));
                if(automatic && !results.isEmpty()) {
                    AutoSubtitleClient.Result chosen=null;File downloaded=null;Exception lastError=null;
                    for(int i=0;i<Math.min(3,results.size());i++)try{downloaded=autoSubtitleClient.download(getCacheDir(),results.get(i),shift);chosen=results.get(i);break;}catch(Exception error){lastError=error;}
                    if(chosen==null)throw lastError==null?new java.io.IOException("No subtitle download available"):lastError;
                    final AutoSubtitleClient.Result result=chosen;final File file=downloaded;
                    runOnUiThread(() -> {
                        if(!subtitleRequestValid(identity,generation) || !mode.equals(playerPreferences.subtitleMode()) || !playerPreferences.automaticOnlineSubtitles() || hasPreferredEmbeddedSubtitles())return;
                        attachSubtitleUri(Uri.fromFile(file),file.getName().endsWith(".vtt")?MimeTypes.TEXT_VTT:MimeTypes.APPLICATION_SUBRIP,result.label(),result.language,true);
                    });
                } else runOnUiThread(() -> {
                    if(!subtitleRequestValid(identity,generation))return;
                    if(results.isEmpty()){if(!automatic)Toast.makeText(this,"No matching subtitles in your preferred languages. Try another language in Settings.",Toast.LENGTH_LONG).show();return;}
                    String[] labels=new String[results.size()];for(int i=0;i<labels.length;i++)labels[i]=results.get(i).label();
                    new AlertDialog.Builder(this).setTitle("Choose subtitles — best matches first").setItems(labels,(dialog,which)->{
                        if(!subtitleRequestValid(identity,generation))return;
                        final AutoSubtitleClient.Result result=results.get(which);
                        subtitleExecutor.execute(() -> {try {
                            File file=autoSubtitleClient.download(getCacheDir(),result,shift);
                            runOnUiThread(() -> {if(subtitleRequestValid(identity,generation))attachSubtitleUri(Uri.fromFile(file),file.getName().endsWith(".vtt")?MimeTypes.TEXT_VTT:MimeTypes.APPLICATION_SUBRIP,result.label(),result.language,false);});
                        }catch(Exception error){subtitleLookupError(identity,generation,error,false);}});
                    }).setNegativeButton("Cancel",null).show();
                });
            }catch(Exception error){subtitleLookupError(identity,generation,error,automatic);}
        });
    }

    private void searchOnlineSubtitles() {
        final SubtitleProviderStore store = new SubtitleProviderStore(this);
        final String apiKey = store.load();
        if (TextUtils.isEmpty(apiKey)) {
            new AlertDialog.Builder(this)
                    .setTitle("OpenSubtitles is not configured")
                    .setMessage("Add your free OpenSubtitles consumer key in Settings first.")
                    .setNegativeButton("Cancel", null)
                    .setPositiveButton("Open settings", new DialogInterface.OnClickListener() {
                        @Override
                        public void onClick(DialogInterface dialog, int which) {
                            startActivity(new Intent(MainActivity.this, SettingsActivity.class));
                        }
                    })
                    .show();
            return;
        }
        if (controller == null || controller.getCurrentMediaItem() == null) {
            return;
        }
        final String expectedMediaId = controller.getCurrentMediaItem().mediaId;
        final String query = currentTitle;
        final String imdbId = currentSeriesImdbId;
        final int season = currentSeriesSeason;
        final int episode = currentSeriesEpisode;
        final List<String> languages = playerPreferences.preferredSubtitleLanguages();
        Toast.makeText(this, "Searching OpenSubtitles…", Toast.LENGTH_SHORT).show();
        subtitleExecutor.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    final List<OpenSubtitlesClient.SubtitleResult> results =
                            openSubtitlesClient.search(
                                    apiKey, query, imdbId, season, episode, languages);
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            if (isCurrentMedia(expectedMediaId)) {
                                showOnlineSubtitleResults(apiKey, expectedMediaId, results);
                            }
                        }
                    });
                } catch (final Exception error) {
                    showSubtitleNetworkError(error);
                }
            }
        });
    }

    private void showOnlineSubtitleResults(
            final String apiKey,
            final String expectedMediaId,
            final List<OpenSubtitlesClient.SubtitleResult> results) {
        if (results == null || results.isEmpty()) {
            Toast.makeText(this,
                    "OpenSubtitles found no match in your preferred languages.",
                    Toast.LENGTH_LONG).show();
            return;
        }
        CharSequence[] labels = new CharSequence[results.size()];
        for (int index = 0; index < results.size(); index++) {
            labels[index] = results.get(index).label();
        }
        new AlertDialog.Builder(this)
                .setTitle("Online subtitles")
                .setItems(labels, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        downloadOnlineSubtitle(
                                apiKey, expectedMediaId, results.get(which));
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void downloadOnlineSubtitle(
            final String apiKey,
            final String expectedMediaId,
            final OpenSubtitlesClient.SubtitleResult result) {
        final float shift = playerPreferences.onlineSubtitleShiftSeconds();
        Toast.makeText(this,
                Math.abs(shift) < 0.01f
                        ? "Downloading subtitle…"
                        : String.format(Locale.getDefault(),
                                "Downloading with %+.1fs timing shift…", shift),
                Toast.LENGTH_SHORT).show();
        subtitleExecutor.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    final File file = openSubtitlesClient.download(
                            MainActivity.this, apiKey, result, shift);
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            if (!isCurrentMedia(expectedMediaId)) {
                                return;
                            }
                            String mime = subtitleMimeType(Uri.fromFile(file), null);
                            attachSubtitleUri(
                                    Uri.fromFile(file),
                                    mime == null ? MimeTypes.APPLICATION_SUBRIP : mime,
                                    result.language.toUpperCase(Locale.ROOT)
                                            + " • OpenSubtitles");
                        }
                    });
                } catch (final Exception error) {
                    showSubtitleNetworkError(error);
                }
            }
        });
    }

    private boolean isCurrentMedia(String expectedMediaId) {
        return !isFinishing()
                && controller != null
                && controller.getCurrentMediaItem() != null
                && TextUtils.equals(expectedMediaId,
                        controller.getCurrentMediaItem().mediaId);
    }

    private void showSubtitleNetworkError(final Exception error) {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if (!isFinishing()) {
                    String message = error.getMessage();
                    Toast.makeText(MainActivity.this,
                            TextUtils.isEmpty(message)
                                    ? "OpenSubtitles could not complete that request."
                                    : message,
                            Toast.LENGTH_LONG).show();
                }
            }
        });
    }

    @Nullable
    private String subtitleMimeType(Uri uri, @Nullable String suppliedMime) {
        String name = queryDisplayName(uri);
        if (TextUtils.isEmpty(name)) {
            name = uri.getLastPathSegment();
        }
        String lower = TextUtils.isEmpty(name)
                ? "" : name.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".srt")) {
            return MimeTypes.APPLICATION_SUBRIP;
        }
        if (lower.endsWith(".vtt")) {
            return MimeTypes.TEXT_VTT;
        }
        if (lower.endsWith(".ass") || lower.endsWith(".ssa")) {
            return MimeTypes.TEXT_SSA;
        }
        if (lower.endsWith(".ttml") || lower.endsWith(".dfxp")
                || lower.endsWith(".xml")) {
            return MimeTypes.APPLICATION_TTML;
        }
        if (MimeTypes.APPLICATION_SUBRIP.equals(suppliedMime)
                || MimeTypes.TEXT_VTT.equals(suppliedMime)
                || MimeTypes.TEXT_SSA.equals(suppliedMime)
                || MimeTypes.APPLICATION_TTML.equals(suppliedMime)) {
            return suppliedMime;
        }
        return null;
    }

    private void togglePlayback() {
        if (controller == null || controller.getCurrentMediaItem() == null) {
            return;
        }
        try {
            if (controller.isPlaying()) {
                pausePlayback(true);
                savePlaybackState();
            } else {
                if (safeDuration() > 0 && safePosition() >= safeDuration() - 500) {
                    seekTo(0);
                }
                if (controller.getPlaybackState() == Player.STATE_IDLE) {
                    controller.prepare();
                }
                startPlayback();
            }
        } catch (IllegalStateException error) {
            showPlaybackError("Playback stopped unexpectedly.");
        }
    }

    private void startPlayback() {
        if (controller == null || controller.getCurrentMediaItem() == null) {
            return;
        }
        try {
            applyPlaybackSpeed();
            controller.play();
            updatePlayButton();
        } catch (IllegalStateException error) {
            showPlaybackError("Playback could not be started.");
        }
    }

    private void pausePlayback(boolean ignored) {
        if (controller != null && controller.isPlaying()) {
            controller.pause();
        }
        updatePlayButton();
    }

    private void seekBy(int offsetMillis) {
        if (controller == null || controller.getCurrentMediaItem() == null) {
            return;
        }
        seekTo(safePosition() + offsetMillis);
    }

    private void playPreviousItem() {
        if (controller == null || controller.getCurrentMediaItem() == null) {
            return;
        }
        if (controller.hasPreviousMediaItem()) {
            controller.seekToPreviousMediaItem();
        } else {
            controller.seekTo(0L);
        }
        updateQueueButtons();
    }

    private void playNextItem() {
        if (controller == null || !controller.hasNextMediaItem()) {
            return;
        }
        controller.seekToNextMediaItem();
        updateQueueButtons();
    }

    private void seekTo(int positionMillis) {
        if (controller == null || controller.getCurrentMediaItem() == null) {
            return;
        }
        int target = Math.max(0, Math.min(positionMillis, safeDuration()));
        controller.seekTo(target);
        updateProgress();
    }

    private void cyclePlaybackSpeed() {
        speedIndex = (speedIndex + 1) % playbackSpeeds.length;
        float speed = playbackSpeeds[speedIndex];
        speedButton.setText(formatSpeed(speed));
        speedButton.setContentDescription("Playback speed, " + formatSpeed(speed));
        applyPlaybackSpeed();
    }

    private void applyPlaybackSpeed() {
        if (controller == null) {
            return;
        }
        try {
            controller.setPlaybackSpeed(playbackSpeeds[speedIndex]);
        } catch (Exception error) {
            speedIndex = 2;
            speedButton.setText("1×");
        }
    }

    private void toggleMute() {
        if (playerVolume > 0f) {
            volumeBeforeMute = playerVolume;
            volumeSlider.setProgress(0);
        } else {
            float restored = volumeBeforeMute > 0f ? volumeBeforeMute : 0.8f;
            volumeSlider.setProgress(Math.round(restored * 100f));
        }
        preferences.edit().putFloat(PREF_VOLUME, playerVolume).apply();
    }

    private void updateVolumeIcon() {
        volumeButton.setImageResource(playerVolume == 0f
                ? R.drawable.ic_volume_off : R.drawable.ic_volume);
        volumeButton.setContentDescription(playerVolume == 0f ? "Unmute" : "Mute");
    }

    private void applyVolume(float volume) {
        if (controller != null) {
            controller.setVolume(volume);
        }
    }

    private void updateProgress() {
        if (controller == null || controller.getCurrentMediaItem() == null) {
            return;
        }
        int duration = safeDuration();
        int position = safePosition();
        currentDurationSnapshot = duration;
        currentPositionSnapshot = position;
        if (!userSeeking) {
            int progress = duration > 0
                    ? (int) Math.min(1000L, (long) position * 1000L / duration)
                    : 0;
            timeline.setProgress(progress);
            elapsedText.setText(formatTime(position));
        }
        durationText.setText(formatTime(duration));
        updatePlayButton();
    }

    private void updatePlayButton() {
        if (playButton == null) {
            return;
        }
        boolean playing = controller != null && controller.isPlaying();
        playButton.setImageResource(playing ? R.drawable.ic_pause : R.drawable.ic_play);
        playButton.setContentDescription(playing ? "Pause" : "Play");
        playerView.setKeepScreenOn(playing && currentIsVideo);
    }

    private void setPlaybackButtonsEnabled(boolean enabled) {
        playButton.setEnabled(enabled);
        playButton.setAlpha(enabled ? 1f : 0.45f);
        updateQueueButtons();
    }

    private void updateQueueButtons() {
        if (previousButton == null || nextButton == null) {
            return;
        }
        boolean hasItem = controller != null && controller.getCurrentMediaItem() != null;
        boolean previous = hasItem && (controller.hasPreviousMediaItem() || safePosition() > 0);
        boolean next = hasItem && controller.hasNextMediaItem();
        previousButton.setEnabled(previous);
        previousButton.setFocusable(previous);
        previousButton.setAlpha(previous ? 1f : 0.35f);
        nextButton.setEnabled(next);
        nextButton.setFocusable(next);
        nextButton.setAlpha(next ? 1f : 0.35f);
    }

    private String playlistPositionLabel() {
        if (controller == null || controller.getMediaItemCount() < 2) {
            return currentPlaylistName == null ? "PLAYLIST" : currentPlaylistName;
        }
        return (currentPlaylistName == null ? "PLAYLIST" : currentPlaylistName)
                + "  " + (controller.getCurrentMediaItemIndex() + 1)
                + "/" + controller.getMediaItemCount();
    }

    private int safePosition() {
        if (controller == null) {
            return 0;
        }
        long position = Math.max(0L, controller.getCurrentPosition());
        return (int) Math.min(Integer.MAX_VALUE, position);
    }

    private int safeDuration() {
        if (controller == null) {
            return 0;
        }
        long duration = controller.getDuration();
        if (duration == C.TIME_UNSET || duration < 0L) {
            return 0;
        }
        return (int) Math.min(Integer.MAX_VALUE, duration);
    }

    private void savePlaybackState() {
        if (currentUri == null || preferences == null) {
            return;
        }
        boolean controllerMatchesCurrent = controller != null
                && controller.getCurrentMediaItem() != null
                && TextUtils.equals(currentUri.toString(),
                        controller.getCurrentMediaItem().mediaId);
        int position = controllerMatchesCurrent
                ? safePosition()
                : currentPositionSnapshot > 0 ? currentPositionSnapshot : pendingSeekPosition;
        if (rememberCurrent) {
            preferences.edit()
                    .putString(PREF_URI, currentUri.toString())
                    .putString(PREF_MIME, currentMime)
                    .putString(PREF_TITLE, currentTitle)
                    .putString(PREF_SOURCE, currentSource)
                    .putInt(PREF_POSITION, position)
                    .putFloat(PREF_VOLUME, playerVolume)
                    .apply();
        }
        if (watchStateStore != null && controller != null
                && controller.getCurrentMediaItem() != null) {
            watchStateStore.updatePlayback(
                    currentUri,
                    currentTitle,
                    currentMime,
                    currentSource,
                    position,
                    controllerMatchesCurrent ? safeDuration() : currentDurationSnapshot,
                    currentSeriesImdbId,
                    currentSeriesTitle,
                    currentSeriesSeason,
                    currentSeriesEpisode);
        }
    }

    private void completeCurrentPlayback() {
        if (currentUri == null) {
            return;
        }
        int duration = currentDurationSnapshot > 0
                ? currentDurationSnapshot : safeDuration();
        if (watchStateStore != null && duration > 0) {
            watchStateStore.updatePlayback(
                    currentUri,
                    currentTitle,
                    currentMime,
                    currentSource,
                    duration,
                    duration,
                    currentSeriesImdbId,
                    currentSeriesTitle,
                    currentSeriesSeason,
                    currentSeriesEpisode);
        } else {
            savePlaybackState();
        }
        if (playerPreferences != null
                && playerPreferences.deleteWatchedDownloads()
                && "TorBox download".equals(currentSource)
                && "file".equalsIgnoreCase(currentUri.getScheme())) {
            TorBoxDownloads.removeByPath(this, currentUri.getPath());
        }
    }

    private void showPlaybackError(String message) {
        loadingIndicator.setVisibility(View.GONE);
        prepared = false;
        if (controller != null) {
            controller.stop();
        }
        placeholder.setVisibility(View.VISIBLE);
        playerView.setVisibility(View.GONE);
        playerView.setKeepScreenOn(false);
        audioTrackButton.setVisibility(View.GONE);
        subtitleTrackButton.setVisibility(View.GONE);
        currentIsVideo = false;
        resetVideoZoom();
        placeholderIcon.setText("!");
        placeholderMessage.setText(message);
        subtitleText.setText("UNABLE TO PLAY");
        timeline.setEnabled(false);
        setPlaybackButtonsEnabled(false);
        applyOrientationLayout();
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
    }

    private String normaliseMime(String suppliedMime, Uri uri) {
        String mime = suppliedMime;
        if (mime == null || mime.isEmpty() || "*/*".equals(mime)) {
            try {
                mime = getContentResolver().getType(uri);
            } catch (Exception ignored) {
                mime = null;
            }
        }
        return mime == null ? "application/octet-stream" : mime.toLowerCase(Locale.ROOT);
    }

    private String queryDisplayName(Uri uri) {
        Cursor cursor = null;
        try {
            cursor = getContentResolver().query(
                    uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null);
            if (cursor != null && cursor.moveToFirst()) {
                int nameColumn = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (nameColumn >= 0) {
                    return cursor.getString(nameColumn);
                }
            }
        } catch (Exception ignored) {
            // Fall back to the final URI segment.
        } finally {
            if (cursor != null) {
                cursor.close();
            }
        }
        return null;
    }

    private TextView label(String text, float sizeSp, int colour, boolean bold) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextSize(sizeSp);
        view.setTextColor(colour);
        view.setGravity(Gravity.CENTER_VERTICAL);
        view.setFontFeatureSettings("kern");
        if (bold) {
            view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        }
        return view;
    }

    private TextView pillButton(String text, boolean accent) {
        TextView button = label(text, 12f, accent ? COLOR_BACKGROUND : COLOR_TEXT, true);
        button.setGravity(Gravity.CENTER);
        button.setPadding(dp(13), 0, dp(13), 0);
        button.setBackground(ripple(
                accent ? COLOR_ACCENT : COLOR_SURFACE_RAISED, dp(19), false));
        button.setClickable(true);
        button.setFocusable(true);
        DeviceUi.addRemoteFocusStyle(button);
        return button;
    }

    private TextView roundTextButton(String text, String description) {
        TextView button = label(text, 15f, COLOR_TEXT, true);
        button.setGravity(Gravity.CENTER);
        button.setBackground(ripple(COLOR_SURFACE_RAISED, dp(28), true));
        button.setContentDescription(description);
        button.setClickable(true);
        button.setFocusable(true);
        DeviceUi.addRemoteFocusStyle(button);
        return button;
    }

    private Drawable rounded(int colour, float radius, boolean oval) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(colour);
        if (oval) {
            shape.setShape(GradientDrawable.OVAL);
        } else {
            shape.setCornerRadius(radius);
        }
        return shape;
    }

    private Drawable ripple(int colour, float radius, boolean oval) {
        Drawable content = rounded(colour, radius, oval);
        Drawable mask = rounded(Color.WHITE, radius, oval);
        return new RippleDrawable(
                ColorStateList.valueOf(Color.argb(55, 255, 255, 255)), content, mask);
    }

    private int playerMinimumHeight() {
        int screenHeightDp = getResources().getConfiguration().screenHeightDp;
        if (screenHeightDp > 0 && screenHeightDp < 560) {
            return dp(120);
        }
        if (screenHeightDp > 0 && screenHeightDp < 700) {
            return dp(165);
        }
        return dp(210);
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private static String formatTime(long milliseconds) {
        long totalSeconds = Math.max(0L, milliseconds / 1000L);
        long seconds = totalSeconds % 60L;
        long minutes = (totalSeconds / 60L) % 60L;
        long hours = totalSeconds / 3600L;
        if (hours > 0L) {
            return String.format(Locale.getDefault(), "%d:%02d:%02d", hours, minutes, seconds);
        }
        return String.format(Locale.getDefault(), "%d:%02d", minutes, seconds);
    }

    private static String formatSpeed(float speed) {
        if (speed == Math.round(speed)) {
            return String.format(Locale.getDefault(), "%.0f×", speed);
        }
        if (speed * 10f == Math.round(speed * 10f)) {
            return String.format(Locale.getDefault(), "%.1f×", speed);
        }
        return String.format(Locale.getDefault(), "%.2f×", speed);
    }
}
