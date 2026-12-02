package com.plainplayer.app;

import android.content.Context;
import android.os.Bundle;
import android.os.Handler;
import android.text.TextUtils;
import android.widget.Toast;

import androidx.annotation.Nullable;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MediaMetadata;
import androidx.media3.common.Player;
import androidx.media3.common.util.UnstableApi;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Prepares and inserts an exact missing next episode while the current one plays. */
@UnstableApi
final class SeriesAutoplayCoordinator {
    interface PlayerProvider {
        @Nullable
        Player getPlayer();
    }

    private static final int PREPARATION_POLL_ATTEMPTS = 900;
    private static final long PREPARATION_POLL_INTERVAL_MS = 4_000L;

    private final Context context;
    private final Handler mainHandler;
    private final PlayerProvider playerProvider;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final TorBoxClient client = new TorBoxClient();
    private final TorBoxTokenStore tokenStore;
    private final Map<String, TorBoxClient.TitleDetails> detailCache = new HashMap<>();
    private final Map<String, TorBoxClient.MediaFile> preparedEpisodeFiles = new HashMap<>();
    private List<TorBoxClient.MediaFile> completedTorrentFiles;

    private volatile int generation;
    private String lastScheduledEpisode;

    SeriesAutoplayCoordinator(
            Context context,
            Handler mainHandler,
            PlayerProvider playerProvider) {
        this.context = context.getApplicationContext();
        this.mainHandler = mainHandler;
        this.playerProvider = playerProvider;
        tokenStore = new TorBoxTokenStore(this.context);
    }

    void onMediaItemTransition(@Nullable MediaItem mediaItem) {
        Bundle extras = mediaItem == null ? null : mediaItem.mediaMetadata.extras;
        if (!SeriesAutoplay.enabled(context)
                || !SeriesAutoplay.findMissingEnabled(context)
                || !SeriesAutoplay.hasEpisode(extras)) {
            generation++;
            lastScheduledEpisode = null;
            return;
        }

        final String imdbId = extras.getString(SeriesAutoplay.EXTRA_IMDB_ID);
        final String seriesTitle = extras.getString(SeriesAutoplay.EXTRA_TITLE, "Series");
        final int season = extras.getInt(SeriesAutoplay.EXTRA_SEASON, -1);
        final int episode = extras.getInt(SeriesAutoplay.EXTRA_EPISODE, 0);
        final String currentKey = episodeKey(imdbId, season, episode);
        if (TextUtils.equals(lastScheduledEpisode, currentKey)) {
            return;
        }
        lastScheduledEpisode = currentKey;
        final int request = ++generation;

        executor.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    TorBoxClient.TitleDetails details = detailCache.get(imdbId);
                    if (details == null) {
                        details = client.fetchTitleDetails(new TorBoxClient.DiscoveryTitle(
                                imdbId,
                                "series",
                                seriesTitle,
                                null,
                                null,
                                null,
                                null));
                        detailCache.put(imdbId, details);
                    }
                    final TorBoxClient.EpisodeMetadata next = nextEpisode(
                            details.episodes, season, episode);
                    if (next == null || stale(request)) {
                        return;
                    }
                    final TorBoxClient.DiscoveryTitle resolvedTitle = details.title;
                    mainHandler.post(new Runnable() {
                        @Override
                        public void run() {
                            if (stale(request)
                                    || !currentEpisodeMatches(imdbId, season, episode)) {
                                return;
                            }
                            Player activePlayer = playerProvider.getPlayer();
                            if (activePlayer == null
                                    || moveQueuedEpisodeNext(activePlayer, imdbId, next)) {
                                return;
                            }
                            int currentIndex = activePlayer.getCurrentMediaItemIndex();
                            if (currentIndex >= 0
                                    && currentIndex + 1 < activePlayer.getMediaItemCount()) {
                                // Do not skip over the missing exact episode while it is being
                                // prepared. Later items are resolved again as playback advances.
                                activePlayer.removeMediaItems(
                                        currentIndex + 1, activePlayer.getMediaItemCount());
                            }
                            Toast.makeText(
                                    context,
                                    "Autoplay is preparing S" + next.season + "E"
                                            + next.episode + "…",
                                    Toast.LENGTH_SHORT).show();
                            prepareMissingEpisode(
                                    request,
                                    resolvedTitle,
                                    next,
                                    season,
                                    episode);
                        }
                    });
                } catch (Exception error) {
                    showFailure(request, season, episode, error);
                }
            }
        });
    }

    void release() {
        generation++;
        executor.shutdownNow();
    }

    private void prepareMissingEpisode(
            final int request,
            final TorBoxClient.DiscoveryTitle title,
            final TorBoxClient.EpisodeMetadata next,
            final int currentSeason,
            final int currentEpisode) {
        executor.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    String token = tokenStore.load();
                    if (TextUtils.isEmpty(token)) {
                        throw new TorBoxClient.ApiException(
                                "Reconnect the TorBox token before using automatic search.");
                    }

                    String cacheKey = episodeKey(title.imdbId, next.season, next.episode);
                    TorBoxClient.MediaFile mediaFile = preparedEpisodeFiles.get(cacheKey);
                    if (mediaFile == null) {
                        mediaFile = existingLibraryEpisode(
                                token, title, next.season, next.episode);
                    }
                    if (mediaFile == null) {
                        List<TorBoxClient.DiscoveryResult> results =
                                client.searchTorrents(title, next.season, next.episode);
                        TorBoxClient.DiscoveryResult selected = bestAllowedResult(results);
                        if (selected == null) {
                            throw new TorBoxClient.ApiException(
                                    "No torrent source passed the current size and 4K filter.");
                        }

                        TorBoxClient.AddedTorrent added = client.addTorrent(token, selected);
                        mediaFile = waitForEpisode(
                                request, token, added, title.imdbId, next.season, next.episode);
                        if (mediaFile == null) {
                            return;
                        }
                    }

                    if (!MediaFilters.allows(
                            context,
                            mediaFile.parentName + " " + mediaFile.name,
                            mediaFile.sizeBytes)) {
                        throw new TorBoxClient.ApiException(
                                "The prepared episode is excluded by the current filter.");
                    }
                    final TorBoxClient.MediaFile preparedFile = mediaFile;
                    final String streamUrl = client.requestDownloadUrl(token, preparedFile);
                    if (stale(request)) {
                        return;
                    }
                    PlayerPreferences preferences = new PlayerPreferences(context);
                    if (preferences.autoDownloadCount() > 0
                            && !TorBoxDownloads.contains(context, preparedFile)) {
                        try {
                            TorBoxDownloads.enqueue(context, streamUrl, preparedFile);
                        } catch (Exception ignored) {
                            // Smart downloads are optional and must not interrupt autoplay.
                        }
                    }
                    mainHandler.post(new Runnable() {
                        @Override
                        public void run() {
                            insertPreparedEpisode(
                                    request,
                                    title,
                                    next,
                                    preparedFile,
                                    streamUrl,
                                    currentSeason,
                                    currentEpisode);
                        }
                    });
                } catch (InterruptedException ignored) {
                    Thread.currentThread().interrupt();
                } catch (Exception error) {
                    showFailure(request, next.season, next.episode, error);
                }
            }
        });
    }

    @Nullable
    private TorBoxClient.MediaFile existingLibraryEpisode(
            String token,
            TorBoxClient.DiscoveryTitle title,
            int season,
            int episode) throws Exception {
        if (completedTorrentFiles == null) {
            completedTorrentFiles = client.fetchMediaFiles(token, TorBoxClient.Source.TORRENTS);
        }
        String expectedTitle = normalizedTitle(title.title);
        TorBoxClient.MediaFile best = null;
        for (TorBoxClient.MediaFile file : completedTorrentFiles) {
            LibraryCatalog.EpisodeNumber number = LibraryCatalog.episodeNumber(file);
            if (number == null || number.season != season || number.episode != episode
                    || file.mimeType == null || !file.mimeType.startsWith("video/")) {
                continue;
            }
            String releaseTitle = normalizedTitle(file.parentName + " " + file.name);
            if (!TextUtils.isEmpty(expectedTitle) && !releaseTitle.contains(expectedTitle)) {
                continue;
            }
            if (best == null || file.sizeBytes > best.sizeBytes) {
                best = file;
            }
        }
        if (best != null) {
            preparedEpisodeFiles.put(episodeKey(title.imdbId, season, episode), best);
        }
        return best;
    }

    @Nullable
    private TorBoxClient.MediaFile waitForEpisode(
            int request,
            String token,
            TorBoxClient.AddedTorrent added,
            String imdbId,
            int season,
            int episode) throws Exception {
        for (int attempt = 0; attempt < PREPARATION_POLL_ATTEMPTS; attempt++) {
            if (stale(request)) {
                return null;
            }
            if (attempt > 0) {
                Thread.sleep(PREPARATION_POLL_INTERVAL_MS);
            }
            TorBoxClient.TorrentStatus status = client.fetchTorrentStatus(token, added);
            if (!status.ready) {
                continue;
            }

            TorBoxClient.MediaFile selected = null;
            for (TorBoxClient.MediaFile file : status.files) {
                LibraryCatalog.EpisodeNumber number = LibraryCatalog.episodeNumber(file);
                if (number == null || file.mimeType == null
                        || !file.mimeType.startsWith("video/")) {
                    continue;
                }
                String key = episodeKey(imdbId, number.season, number.episode);
                TorBoxClient.MediaFile existing = preparedEpisodeFiles.get(key);
                if (existing == null || file.sizeBytes > existing.sizeBytes) {
                    preparedEpisodeFiles.put(key, file);
                }
                if (number.season == season && number.episode == episode
                        && (selected == null || file.sizeBytes > selected.sizeBytes)) {
                    selected = file;
                }
            }
            if (selected == null && status.files.size() == 1) {
                selected = status.files.get(0);
            }
            if (selected == null) {
                throw new TorBoxClient.ApiException(
                        "TorBox prepared the torrent but the exact episode was not identifiable.");
            }
            preparedEpisodeFiles.put(episodeKey(imdbId, season, episode), selected);
            return selected;
        }
        throw new TorBoxClient.ApiException(
                "TorBox is still preparing this episode. Autoplay will stop here for now.");
    }

    @Nullable
    private TorBoxClient.DiscoveryResult bestAllowedResult(
            List<TorBoxClient.DiscoveryResult> results) {
        if (results == null) {
            return null;
        }
        for (TorBoxClient.DiscoveryResult result : SourceRanker.rank(context, results)) {
            if (MediaFilters.allows(context, result.title, result.sizeBytes)) {
                return result;
            }
        }
        return null;
    }

    private void insertPreparedEpisode(
            int request,
            TorBoxClient.DiscoveryTitle title,
            TorBoxClient.EpisodeMetadata episode,
            TorBoxClient.MediaFile mediaFile,
            String streamUrl,
            int currentSeason,
            int currentEpisode) {
        if (stale(request)
                || !currentEpisodeMatches(title.imdbId, currentSeason, currentEpisode)) {
            return;
        }
        Player activePlayer = playerProvider.getPlayer();
        if (activePlayer == null || moveQueuedEpisodeNext(activePlayer, title.imdbId, episode)) {
            return;
        }

        Bundle extras = new Bundle();
        extras.putBoolean(PlaybackService.EXTRA_REMEMBER, false);
        extras.putString(PlaybackService.EXTRA_SOURCE, "Series autoplay • TorBox");
        extras.putString(
                PlaybackService.EXTRA_PLAYLIST_NAME,
                (TextUtils.isEmpty(title.title) ? "Series" : title.title) + " • Autoplay");
        SeriesAutoplay.putEpisode(
                extras, title.imdbId, title.title, episode.season, episode.episode);
        MediaMetadata metadata = new MediaMetadata.Builder()
                .setTitle(mediaFile.name)
                .setIsBrowsable(false)
                .setIsPlayable(true)
                .setMediaType(MediaMetadata.MEDIA_TYPE_VIDEO)
                .setExtras(extras)
                .build();
        MediaItem item = new MediaItem.Builder()
                .setMediaId(streamUrl)
                .setUri(streamUrl)
                .setMimeType(mediaFile.mimeType)
                .setMediaMetadata(metadata)
                .build();

        int insertionIndex = activePlayer.getCurrentMediaItemIndex() + 1;
        boolean resumeFromEnd = activePlayer.getPlaybackState() == Player.STATE_ENDED;
        activePlayer.addMediaItem(insertionIndex, item);
        if (resumeFromEnd) {
            activePlayer.seekTo(insertionIndex, 0L);
            activePlayer.prepare();
            activePlayer.play();
        }
        Toast.makeText(
                context,
                "S" + episode.season + "E" + episode.episode + " is ready for autoplay.",
                Toast.LENGTH_SHORT).show();
    }

    private boolean moveQueuedEpisodeNext(
            Player activePlayer,
            String imdbId,
            TorBoxClient.EpisodeMetadata expected) {
        int currentIndex = activePlayer.getCurrentMediaItemIndex();
        for (int index = currentIndex + 1;
                index < activePlayer.getMediaItemCount();
                index++) {
            Bundle extras = activePlayer.getMediaItemAt(index).mediaMetadata.extras;
            if (episodeMatches(extras, imdbId, expected.season, expected.episode)) {
                if (index != currentIndex + 1) {
                    activePlayer.moveMediaItem(index, currentIndex + 1);
                }
                return true;
            }
        }
        return false;
    }

    private boolean currentEpisodeMatches(String imdbId, int season, int episode) {
        Player activePlayer = playerProvider.getPlayer();
        MediaItem current = activePlayer == null ? null : activePlayer.getCurrentMediaItem();
        return current != null
                && episodeMatches(current.mediaMetadata.extras, imdbId, season, episode);
    }

    private static boolean episodeMatches(
            Bundle extras,
            String imdbId,
            int season,
            int episode) {
        return SeriesAutoplay.hasEpisode(extras)
                && TextUtils.equals(imdbId, extras.getString(SeriesAutoplay.EXTRA_IMDB_ID))
                && season == extras.getInt(SeriesAutoplay.EXTRA_SEASON, -1)
                && episode == extras.getInt(SeriesAutoplay.EXTRA_EPISODE, 0);
    }

    @Nullable
    private static TorBoxClient.EpisodeMetadata nextEpisode(
            List<TorBoxClient.EpisodeMetadata> episodes,
            int currentSeason,
            int currentEpisode) {
        long currentOrder = SeriesAutoplay.episodeOrder(currentSeason, currentEpisode);
        TorBoxClient.EpisodeMetadata next = null;
        long nextOrder = Long.MAX_VALUE;
        for (TorBoxClient.EpisodeMetadata candidate : episodes) {
            long order = SeriesAutoplay.episodeOrder(candidate.season, candidate.episode);
            if (order > currentOrder && order < nextOrder) {
                next = candidate;
                nextOrder = order;
            }
        }
        return next;
    }

    private void showFailure(
            final int request,
            final int season,
            final int episode,
            final Exception error) {
        if (stale(request)) {
            return;
        }
        mainHandler.post(new Runnable() {
            @Override
            public void run() {
                if (stale(request)) {
                    return;
                }
                lastScheduledEpisode = null;
                String detail = error.getMessage();
                Toast.makeText(
                        context,
                        "Autoplay could not prepare S" + season + "E" + episode
                                + (TextUtils.isEmpty(detail) ? "." : ". " + detail),
                        Toast.LENGTH_LONG).show();
            }
        });
    }

    private boolean stale(int request) {
        return request != generation || Thread.currentThread().isInterrupted();
    }

    private static String episodeKey(String imdbId, int season, int episode) {
        return imdbId + ":" + season + ":" + episode;
    }

    private static String normalizedTitle(String value) {
        return value == null ? "" : value.toLowerCase(Locale.ROOT)
                .replace("'", "")
                .replace("’", "")
                .replace('&', ' ')
                .replaceAll("[^a-z0-9]+", " ")
                .replaceAll("\\s+", " ")
                .trim();
    }
}
