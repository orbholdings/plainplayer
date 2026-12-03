package com.plainplayer.app;

import android.app.PendingIntent;
import android.content.Intent;
import android.content.SharedPreferences;
import android.media.MediaFormat;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.TextUtils;
import android.widget.Toast;

import androidx.annotation.Nullable;
import androidx.media3.cast.CastPlayer;
import androidx.media3.common.AudioAttributes;
import androidx.media3.common.C;
import androidx.media3.common.Format;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MediaMetadata;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.util.Size;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.DefaultRenderersFactory;
import androidx.media3.exoplayer.DecoderReuseEvaluation;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.analytics.AnalyticsListener;
import androidx.media3.exoplayer.video.VideoFrameMetadataListener;
import androidx.media3.session.LibraryResult;
import androidx.media3.session.MediaLibraryService;
import androidx.media3.session.MediaSession;
import androidx.media3.session.SessionError;

import com.google.common.collect.ImmutableList;
import com.google.common.util.concurrent.Futures;
import com.google.common.util.concurrent.ListenableFuture;

import java.util.ArrayList;
import java.util.List;

/** Owns the single Media3 player used by the phone UI, system controls, and Android Auto. */
@UnstableApi
public final class PlaybackService extends MediaLibraryService {
    static final String PREFS = "plain_player_state";
    static final String PREF_URI = "last_uri";
    static final String PREF_MIME = "last_mime";
    static final String PREF_TITLE = "last_title";
    static final String PREF_POSITION = "last_position";
    static final String EXTRA_REMEMBER = "com.plainplayer.app.REMEMBER_MEDIA";
    static final String EXTRA_SOURCE = "com.plainplayer.app.MEDIA_SOURCE";
    static final String EXTRA_PLAYLIST_NAME = "com.plainplayer.app.PLAYLIST_NAME";
    static final String ACTION_REFRESH_LOCAL_REMOTE =
            "com.plainplayer.app.action.REFRESH_LOCAL_REMOTE";

    private static final String ROOT_ID = "plainplayer_root";
    private static final long VIDEO_STALL_CHECK_INTERVAL_MS = 1_000L;
    private static final long VIDEO_STALL_TIMEOUT_MS = 4_500L;
    private static final long VIDEO_STALL_PROGRESS_MS = 2_000L;
    private static final long VIDEO_RECOVERY_COOLDOWN_MS = 15_000L;
    private static final int MAX_AUTOMATIC_VIDEO_RECOVERIES = 2;

    private ExoPlayer player;
    private CastPlayer castPlayer;
    private MediaLibrarySession librarySession;
    private SharedPreferences preferences;
    private Handler videoMonitorHandler;
    private SeriesAutoplayCoordinator seriesAutoplayCoordinator;
    private LocalRemoteServer localRemoteServer;
    private volatile long lastVideoFrameRealtimeMs;
    private long observedVideoFrameRealtimeMs;
    private long videoStallStartedRealtimeMs = -1L;
    private long videoStallStartedPositionMs;
    private long lastVideoRecoveryRealtimeMs = -1L;
    private int automaticVideoRecoveryCount;
    private String monitoredMediaId;
    private PlainVpnManager vpnManager;
    private boolean previousVpnConnected;
    private boolean vpnSuspendedPlayback;
    private boolean vpnResumeWhenConnected;
    private int vpnSuspendedMediaIndex;
    private long vpnSuspendedPositionMs;
    private String vpnSuspendedMediaKey;
    private final PlainVpnManager.Listener vpnListener =
            new PlainVpnManager.Listener() {
                @Override
                public void onVpnStatusChanged(PlainVpnManager.Status status, String detail) {
                    if (status == PlainVpnManager.Status.CONNECTED) {
                        previousVpnConnected = true;
                        resumeAfterVpnReconnect();
                    } else {
                        if (previousVpnConnected
                                && new VpnConfigStore(PlaybackService.this).protectOnDrop()) {
                            suspendTorBoxPlaybackForVpn();
                        }
                        previousVpnConnected = false;
                    }
                }
            };

    private final Runnable videoStallMonitor = new Runnable() {
        @Override
        public void run() {
            checkForFrozenVideo();
            if (videoMonitorHandler != null) {
                videoMonitorHandler.postDelayed(this, VIDEO_STALL_CHECK_INTERVAL_MS);
            }
        }
    };

    private final Runnable castInitializer = new Runnable() {
        @Override
        public void run() {
            initializeCastPlayer();
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        preferences = getSharedPreferences(PREFS, MODE_PRIVATE);
        vpnManager = PlainVpnManager.getInstance(this);
        vpnManager.addListener(vpnListener);

        AudioAttributes audioAttributes = new AudioAttributes.Builder()
                .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                .setUsage(C.USAGE_MEDIA)
                .build();

        DefaultRenderersFactory renderersFactory = new DefaultRenderersFactory(this)
                .setEnableDecoderFallback(true);
        if (Build.VERSION.SDK_INT >= 23 && Build.VERSION.SDK_INT <= 30) {
            // Media3 recommends asynchronous codec queueing for stuttering video on these APIs.
            renderersFactory.forceEnableMediaCodecAsynchronousQueueing();
        }

        player = new ExoPlayer.Builder(this, renderersFactory).build();
        player.setAudioAttributes(audioAttributes, true);
        player.setHandleAudioBecomingNoisy(true);
        player.setWakeMode(C.WAKE_MODE_NETWORK);
        player.setVideoFrameMetadataListener(new VideoFrameMetadataListener() {
            @Override
            public void onVideoFrameAboutToBeRendered(
                    long presentationTimeUs,
                    long releaseTimeNs,
                    Format format,
                    @Nullable MediaFormat mediaFormat) {
                lastVideoFrameRealtimeMs = SystemClock.elapsedRealtime();
            }
        });
        player.addAnalyticsListener(new AnalyticsListener() {
            @Override
            public void onVideoDecoderInitialized(
                    EventTime eventTime,
                    String decoderName,
                    long initializedTimestampMs,
                    long initializationDurationMs) {
                PlaybackDiagnostics.recordVideoDecoder(PlaybackService.this, decoderName);
            }

            @Override
            public void onAudioDecoderInitialized(
                    EventTime eventTime,
                    String decoderName,
                    long initializedTimestampMs,
                    long initializationDurationMs) {
                PlaybackDiagnostics.recordAudioDecoder(PlaybackService.this, decoderName);
            }

            @Override
            public void onVideoInputFormatChanged(
                    EventTime eventTime,
                    Format format,
                    @Nullable DecoderReuseEvaluation decoderReuseEvaluation) {
                PlaybackDiagnostics.recordVideoFormat(PlaybackService.this, format);
            }

            @Override
            public void onAudioInputFormatChanged(
                    EventTime eventTime,
                    Format format,
                    @Nullable DecoderReuseEvaluation decoderReuseEvaluation) {
                PlaybackDiagnostics.recordAudioFormat(PlaybackService.this, format);
            }

            @Override
            public void onDroppedVideoFrames(EventTime eventTime, int droppedFrames, long elapsedMs) {
                PlaybackDiagnostics.recordDroppedFrames(PlaybackService.this, droppedFrames);
            }

            @Override
            public void onPlayerError(EventTime eventTime, PlaybackException error) {
                PlaybackDiagnostics.recordError(PlaybackService.this, error.getMessage());
            }
        });
        videoMonitorHandler = new Handler(Looper.getMainLooper());
        seriesAutoplayCoordinator = new SeriesAutoplayCoordinator(
                this,
                videoMonitorHandler,
                new SeriesAutoplayCoordinator.PlayerProvider() {
                    @Nullable
                    @Override
                    public Player getPlayer() {
                        return librarySession == null ? player : librarySession.getPlayer();
                    }
                });
        player.addListener(new Player.Listener() {
            @Override
            public void onMediaItemTransition(@Nullable MediaItem mediaItem, int reason) {
                resetVideoMonitorForItem(mediaItem);
                if (librarySession != null) {
                    boolean music = mediaItem != null && mediaItem.mediaMetadata.extras != null
                            && mediaItem.mediaMetadata.extras.getBoolean("plainplayer_music", false);
                    Intent launch = new Intent(PlaybackService.this, music ? MusicActivity.class : MainActivity.class)
                            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
                    librarySession.setSessionActivity(PendingIntent.getActivity(PlaybackService.this, music ? 41 : 0,
                            launch, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
                }
                savePlayerState();
                notifyLibraryChanged();
                if (seriesAutoplayCoordinator != null) {
                    seriesAutoplayCoordinator.onMediaItemTransition(mediaItem);
                }
            }

            @Override
            public void onIsPlayingChanged(boolean isPlaying) {
                if (!isPlaying) {
                    savePlayerState();
                }
            }
        });
        videoMonitorHandler.postDelayed(videoStallMonitor, VIDEO_STALL_CHECK_INTERVAL_MS);

        Intent activityIntent = new Intent(this, MainActivity.class)
                .setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent sessionActivity = PendingIntent.getActivity(
                this,
                0,
                activityIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        librarySession = new MediaLibrarySession.Builder(
                this, player, new LibraryCallback())
                .setSessionActivity(sessionActivity)
                .setId("plainplayer-library")
                .build();

        syncLocalRemoteServer();

        // Establish the normal local session first. Cast is optional and initializes only after
        // controllers can connect, so broken or missing Play services cannot block app launch.
        videoMonitorHandler.postDelayed(castInitializer, 1_000L);
    }

    @Nullable
    @Override
    public MediaLibrarySession onGetSession(MediaSession.ControllerInfo controllerInfo) {
        return librarySession;
    }

    @Override
    public int onStartCommand(@Nullable Intent intent, int flags, int startId) {
        int result = super.onStartCommand(intent, flags, startId);
        if (intent != null && ACTION_REFRESH_LOCAL_REMOTE.equals(intent.getAction())) {
            syncLocalRemoteServer();
        }
        return result;
    }

    private void syncLocalRemoteServer() {
        boolean enabled = new PlayerPreferences(this).localRemoteEnabled();
        if (!enabled) {
            if (localRemoteServer != null) {
                localRemoteServer.stop();
                localRemoteServer = null;
            }
            return;
        }
        if (localRemoteServer == null) {
            localRemoteServer = new LocalRemoteServer(
                    this,
                    videoMonitorHandler == null
                            ? new Handler(Looper.getMainLooper()) : videoMonitorHandler,
                    new LocalRemoteServer.PlayerProvider() {
                        @Nullable
                        @Override
                        public Player getPlayer() {
                            return librarySession == null ? player : librarySession.getPlayer();
                        }
                    });
        }
        localRemoteServer.start();
    }

    private void initializeCastPlayer() {
        if (castPlayer != null || player == null || librarySession == null) {
            return;
        }
        try {
            CastPlayer candidate = new CastPlayer.Builder(this)
                    .setLocalPlayer(player)
                    .setTransferCallback(new PlainPlayerCastTransferCallback())
                    .build();
            candidate.addListener(new Player.Listener() {
                @Override
                public void onMediaItemTransition(@Nullable MediaItem mediaItem, int reason) {
                    if (seriesAutoplayCoordinator != null) {
                        seriesAutoplayCoordinator.onMediaItemTransition(mediaItem);
                    }
                }
            });
            librarySession.setPlayer(candidate);
            castPlayer = candidate;
        } catch (RuntimeException | LinkageError castUnavailable) {
            // The already-created ExoPlayer session remains active and fully functional.
            castPlayer = null;
        }
    }

    @Override
    public void onDestroy() {
        if (vpnManager != null) {
            vpnManager.removeListener(vpnListener);
        }
        if (localRemoteServer != null) {
            localRemoteServer.stop();
            localRemoteServer = null;
        }
        if (seriesAutoplayCoordinator != null) {
            seriesAutoplayCoordinator.release();
            seriesAutoplayCoordinator = null;
        }
        if (videoMonitorHandler != null) {
            videoMonitorHandler.removeCallbacks(videoStallMonitor);
            videoMonitorHandler.removeCallbacks(castInitializer);
            videoMonitorHandler = null;
        }
        savePlayerState();
        if (librarySession != null) {
            librarySession.release();
            librarySession = null;
        }
        if (castPlayer != null) {
            // CastPlayer owns and releases both its remote player and the configured local player.
            castPlayer.release();
            castPlayer = null;
            player = null;
        }
        if (player != null) {
            player.release();
            player = null;
        }
        super.onDestroy();
    }

    private void suspendTorBoxPlaybackForVpn() {
        if (player == null || vpnSuspendedPlayback) return;
        MediaItem item = player.getCurrentMediaItem();
        if (!isTorBoxItem(item)) return;
        vpnSuspendedMediaIndex = Math.max(0, player.getCurrentMediaItemIndex());
        vpnSuspendedPositionMs = Math.max(0L, player.getCurrentPosition());
        vpnResumeWhenConnected = player.getPlayWhenReady();
        vpnSuspendedMediaKey = mediaKey(item);
        vpnSuspendedPlayback = true;
        // stop() closes the stream connection, preventing buffered network work from silently
        // continuing outside the tunnel. The item and exact position remain in the queue.
        player.pause();
        player.stop();
        player.seekTo(vpnSuspendedMediaIndex, vpnSuspendedPositionMs);
        Toast.makeText(this,
                "Playback paused because the private VPN disconnected.",
                Toast.LENGTH_LONG).show();
    }

    private void resumeAfterVpnReconnect() {
        if (!vpnSuspendedPlayback || player == null) return;
        MediaItem item = player.getCurrentMediaItem();
        if (item == null || !TextUtils.equals(vpnSuspendedMediaKey, mediaKey(item))) {
            clearVpnSuspension();
            return;
        }
        boolean shouldResume = vpnResumeWhenConnected;
        player.seekTo(vpnSuspendedMediaIndex, vpnSuspendedPositionMs);
        player.prepare();
        player.setPlayWhenReady(shouldResume);
        clearVpnSuspension();
        Toast.makeText(this,
                shouldResume
                        ? "Private VPN reconnected. Resuming playback."
                        : "Private VPN reconnected. Playback is ready.",
                Toast.LENGTH_SHORT).show();
    }

    private void clearVpnSuspension() {
        vpnSuspendedPlayback = false;
        vpnResumeWhenConnected = false;
        vpnSuspendedMediaKey = null;
        vpnSuspendedMediaIndex = 0;
        vpnSuspendedPositionMs = 0L;
    }

    private static boolean isTorBoxItem(@Nullable MediaItem item) {
        if (item == null || item.localConfiguration == null) return false;
        Bundle extras = item.mediaMetadata.extras;
        String source = extras == null ? null : extras.getString(EXTRA_SOURCE);
        if (source != null && source.toLowerCase(java.util.Locale.ROOT).contains("torbox")) {
            return true;
        }
        String host = item.localConfiguration.uri.getHost();
        return host != null && host.toLowerCase(java.util.Locale.ROOT).contains("torbox");
    }

    private static String mediaKey(@Nullable MediaItem item) {
        if (item == null || item.localConfiguration == null) return "";
        return item.mediaId + "|" + item.localConfiguration.uri;
    }

    private void checkForFrozenVideo() {
        ExoPlayer activePlayer = player;
        if (activePlayer == null
                || !activePlayer.isPlaying()
                || activePlayer.getPlaybackState() != Player.STATE_READY
                || activePlayer.getVideoFormat() == null) {
            resetVideoStallWindow();
            return;
        }

        Size surfaceSize = activePlayer.getSurfaceSize();
        if (surfaceSize.getWidth() <= 0 || surfaceSize.getHeight() <= 0) {
            // Video can legitimately keep playing as audio while the app is in the background.
            resetVideoStallWindow();
            return;
        }

        long now = SystemClock.elapsedRealtime();
        long currentPosition = Math.max(0L, activePlayer.getCurrentPosition());
        long frameRealtime = lastVideoFrameRealtimeMs;
        if (frameRealtime != observedVideoFrameRealtimeMs) {
            observedVideoFrameRealtimeMs = frameRealtime;
            videoStallStartedRealtimeMs = now;
            videoStallStartedPositionMs = currentPosition;
            return;
        }

        if (videoStallStartedRealtimeMs < 0L) {
            videoStallStartedRealtimeMs = now;
            videoStallStartedPositionMs = currentPosition;
            return;
        }

        boolean recoveryCoolingDown = lastVideoRecoveryRealtimeMs >= 0L
                && now - lastVideoRecoveryRealtimeMs < VIDEO_RECOVERY_COOLDOWN_MS;
        if (now - videoStallStartedRealtimeMs < VIDEO_STALL_TIMEOUT_MS
                || currentPosition - videoStallStartedPositionMs < VIDEO_STALL_PROGRESS_MS
                || recoveryCoolingDown
                || automaticVideoRecoveryCount >= MAX_AUTOMATIC_VIDEO_RECOVERIES) {
            return;
        }

        restartFrozenVideo(activePlayer, now);
    }

    private void restartFrozenVideo(ExoPlayer activePlayer, long now) {
        MediaItem mediaItem = activePlayer.getCurrentMediaItem();
        if (mediaItem == null || activePlayer != player) {
            resetVideoStallWindow();
            return;
        }

        long position = Math.max(0L, activePlayer.getCurrentPosition());
        int mediaItemIndex = activePlayer.getCurrentMediaItemIndex();
        boolean playWhenReady = activePlayer.getPlayWhenReady();
        automaticVideoRecoveryCount++;
        PlaybackDiagnostics.recordRecovery(this);
        lastVideoRecoveryRealtimeMs = now;
        resetVideoStallWindow();

        // Stopping and preparing keeps the MediaSession and full playlist attached while fully
        // reinitialising the device's video codec at the same item and playback position.
        activePlayer.stop();
        activePlayer.seekTo(mediaItemIndex, position);
        activePlayer.prepare();
        activePlayer.setPlayWhenReady(playWhenReady);
    }

    private void resetVideoMonitorForItem(@Nullable MediaItem mediaItem) {
        if (mediaItem != null && !TextUtils.equals(monitoredMediaId, mediaItem.mediaId)) {
            monitoredMediaId = mediaItem.mediaId;
            automaticVideoRecoveryCount = 0;
            lastVideoRecoveryRealtimeMs = -1L;
        }
        observedVideoFrameRealtimeMs = lastVideoFrameRealtimeMs;
        resetVideoStallWindow();
    }

    private void resetVideoStallWindow() {
        videoStallStartedRealtimeMs = -1L;
        videoStallStartedPositionMs = 0L;
    }

    private final class LibraryCallback implements MediaLibrarySession.Callback {
        @Override
        public ListenableFuture<LibraryResult<MediaItem>> onGetLibraryRoot(
                MediaLibrarySession session,
                MediaSession.ControllerInfo browser,
                @Nullable LibraryParams params) {
            return Futures.immediateFuture(LibraryResult.ofItem(buildRootItem(), params));
        }

        @Override
        public ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> onGetChildren(
                MediaLibrarySession session,
                MediaSession.ControllerInfo browser,
                String parentId,
                int page,
                int pageSize,
                @Nullable LibraryParams params) {
            if (!ROOT_ID.equals(parentId)) {
                return Futures.immediateFuture(
                        LibraryResult.ofError(SessionError.ERROR_BAD_VALUE));
            }

            List<MediaItem> items = buildRecentAudioItems();
            int fromIndex = Math.min(items.size(), page * pageSize);
            int toIndex = Math.min(items.size(), fromIndex + pageSize);
            return Futures.immediateFuture(
                    LibraryResult.ofItemList(items.subList(fromIndex, toIndex), params));
        }

        @Override
        public ListenableFuture<LibraryResult<MediaItem>> onGetItem(
                MediaLibrarySession session,
                MediaSession.ControllerInfo browser,
                String mediaId) {
            if (ROOT_ID.equals(mediaId)) {
                return Futures.immediateFuture(LibraryResult.ofItem(buildRootItem(), null));
            }
            for (MediaItem item : buildRecentAudioItems()) {
                if (item.mediaId.equals(mediaId)) {
                    return Futures.immediateFuture(LibraryResult.ofItem(item, null));
                }
            }
            return Futures.immediateFuture(
                    LibraryResult.ofError(SessionError.ERROR_BAD_VALUE));
        }

        @Override
        public ListenableFuture<List<MediaItem>> onAddMediaItems(
                MediaSession session,
                MediaSession.ControllerInfo controller,
                List<MediaItem> requestedItems) {
            List<MediaItem> resolvedItems = new ArrayList<>();
            List<MediaItem> recentAudio = buildRecentAudioItems();
            for (MediaItem requested : requestedItems) {
                if (requested.localConfiguration != null) {
                    resolvedItems.add(requested);
                    continue;
                }
                for (MediaItem candidate : recentAudio) {
                    if (candidate.mediaId.equals(requested.mediaId)) {
                        resolvedItems.add(candidate);
                        break;
                    }
                }
            }
            return Futures.immediateFuture(resolvedItems);
        }
    }

    private MediaItem buildRootItem() {
        MediaMetadata metadata = new MediaMetadata.Builder()
                .setTitle("PlainPlayer")
                .setSubtitle("Audio on this phone")
                .setIsBrowsable(true)
                .setIsPlayable(false)
                .setMediaType(MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)
                .build();
        return new MediaItem.Builder()
                .setMediaId(ROOT_ID)
                .setMediaMetadata(metadata)
                .build();
    }

    private List<MediaItem> buildRecentAudioItems() {
        List<MediaItem> items = new ArrayList<>();
        MusicStore musicStore = new MusicStore(this);
        for (MusicStore.Track track : musicStore.load()) {
            if (track.imported || musicStore.canScan()) items.add(track.item());
        }
        if (!items.isEmpty()) return items;
        String uriValue = preferences.getString(PREF_URI, null);
        String mime = preferences.getString(PREF_MIME, null);
        if (uriValue == null || mime == null || !mime.startsWith("audio/")) {
            return items;
        }

        String title = preferences.getString(PREF_TITLE, "Recently opened audio");
        MediaMetadata metadata = new MediaMetadata.Builder()
                .setTitle(title)
                .setSubtitle("On this phone")
                .setIsBrowsable(false)
                .setIsPlayable(true)
                .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
                .setExtras(rememberableExtras())
                .build();
        items.add(new MediaItem.Builder()
                .setMediaId(uriValue)
                .setUri(Uri.parse(uriValue))
                .setMimeType(mime)
                .setMediaMetadata(metadata)
                .build());
        return items;
    }

    private void notifyLibraryChanged() {
        if (librarySession != null) {
            librarySession.notifyChildrenChanged(
                    ROOT_ID, buildRecentAudioItems().size(), null);
        }
    }

    private void savePlayerState() {
        if (player == null) {
            return;
        }
        MediaItem item = player.getCurrentMediaItem();
        if (item == null || item.localConfiguration == null) {
            return;
        }
        Bundle extras = item.mediaMetadata.extras;
        if (extras != null && !extras.getBoolean(EXTRA_REMEMBER, true)) {
            return;
        }

        Uri uri = item.localConfiguration.uri;
        String mime = item.localConfiguration.mimeType;
        CharSequence title = item.mediaMetadata.title;
        long position = Math.max(0L, player.getCurrentPosition());
        preferences.edit()
                .putString(PREF_URI, uri.toString())
                .putString(PREF_MIME, mime == null ? "application/octet-stream" : mime)
                .putString(PREF_TITLE, title == null ? "Local media" : title.toString())
                .putInt(PREF_POSITION, (int) Math.min(Integer.MAX_VALUE, position))
                .apply();
    }

    private static Bundle rememberableExtras() {
        Bundle extras = new Bundle();
        extras.putBoolean(EXTRA_REMEMBER, true);
        return extras;
    }
}
