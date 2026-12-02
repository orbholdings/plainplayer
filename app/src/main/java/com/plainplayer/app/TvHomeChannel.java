package com.plainplayer.app;

import android.annotation.TargetApi;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.media.tv.TvContract;
import android.net.Uri;
import android.os.Build;

import androidx.media3.common.util.UnstableApi;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Publishes profile-scoped Continue Watching items to the Android TV home screen. */
@TargetApi(26)
@UnstableApi
final class TvHomeChannel {
    private static final String PREFS = "plainplayer_tv_home";
    private static final String KEY_CHANNEL_ID = "channel_id";
    private static final String CHANNEL_PROVIDER_ID = "plainplayer_continue_watching";

    private TvHomeChannel() {
    }

    static void sync(Context context, WatchStateStore store) {
        if (Build.VERSION.SDK_INT < 26 || context == null || store == null) {
            return;
        }
        try {
            long channelId = ensureChannel(context);
            if (channelId < 0L) {
                return;
            }
            context.getContentResolver().delete(
                    TvContract.PreviewPrograms.CONTENT_URI,
                    TvContract.PreviewPrograms.COLUMN_CHANNEL_ID + "=?",
                    new String[]{String.valueOf(channelId)});

            Map<String, WatchStateStore.WatchlistItem> artwork = new HashMap<>();
            for (WatchStateStore.WatchlistItem item : store.watchlist()) {
                artwork.put(item.imdbId, item);
            }
            int weight = 100;
            for (WatchStateStore.Record record : store.continueWatching()) {
                if (weight < 89) {
                    break;
                }
                insertRecord(context, channelId, weight--, record, artwork.get(record.imdbId));
            }
            if (weight == 100) {
                for (WatchStateStore.WatchlistItem item : store.watchlist()) {
                    if (weight < 89) {
                        break;
                    }
                    insertWatchlist(context, channelId, weight--, item);
                }
            }
        } catch (RuntimeException ignored) {
            // Some TV providers reject preview channels; the in-app Home screen still works.
        }
    }

    private static long ensureChannel(Context context) {
        SharedPreferences preferences = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        long storedId = preferences.getLong(KEY_CHANNEL_ID, -1L);
        if (storedId >= 0L && channelExists(context, storedId)) {
            return storedId;
        }
        ContentValues values = new ContentValues();
        values.put(TvContract.Channels.COLUMN_TYPE, TvContract.Channels.TYPE_PREVIEW);
        values.put(TvContract.Channels.COLUMN_DISPLAY_NAME, "Continue Watching in PlainPlayer");
        values.put(TvContract.Channels.COLUMN_INTERNAL_PROVIDER_ID, CHANNEL_PROVIDER_ID);
        Intent appIntent = new Intent(context, HomeActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        values.put(TvContract.Channels.COLUMN_APP_LINK_INTENT_URI,
                appIntent.toUri(Intent.URI_INTENT_SCHEME));
        Uri created = context.getContentResolver().insert(
                TvContract.Channels.CONTENT_URI, values);
        if (created == null) {
            return -1L;
        }
        long channelId = ContentUris.parseId(created);
        preferences.edit().putLong(KEY_CHANNEL_ID, channelId).apply();
        try {
            TvContract.requestChannelBrowsable(context, channelId);
        } catch (RuntimeException ignored) {
            // The channel remains available for the user to enable manually.
        }
        return channelId;
    }

    private static boolean channelExists(Context context, long channelId) {
        Cursor cursor = null;
        try {
            cursor = context.getContentResolver().query(
                    TvContract.buildChannelUri(channelId),
                    new String[]{TvContract.Channels._ID}, null, null, null);
            return cursor != null && cursor.moveToFirst();
        } catch (RuntimeException ignored) {
            return false;
        } finally {
            if (cursor != null) {
                cursor.close();
            }
        }
    }

    private static void insertRecord(
            Context context,
            long channelId,
            int weight,
            WatchStateStore.Record record,
            WatchStateStore.WatchlistItem artwork) {
        Intent intent = new Intent(context, HomeActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP)
                .putExtra(HomeActivity.EXTRA_TV_TITLE, record.title)
                .putExtra(HomeActivity.EXTRA_TV_URI, record.uri)
                .putExtra(HomeActivity.EXTRA_TV_MIME, record.mime)
                .putExtra(HomeActivity.EXTRA_TV_SOURCE, record.source)
                .putExtra(HomeActivity.EXTRA_TV_POSITION, record.positionMs)
                .putExtra(HomeActivity.EXTRA_TV_IMDB_ID, record.imdbId)
                .putExtra(HomeActivity.EXTRA_TV_MEDIA_TYPE,
                        record.seriesTitle == null ? "movie" : "series")
                .putExtra(SeriesAutoplay.EXTRA_IMDB_ID, record.imdbId)
                .putExtra(SeriesAutoplay.EXTRA_TITLE, record.seriesTitle)
                .putExtra(SeriesAutoplay.EXTRA_SEASON, record.season)
                .putExtra(SeriesAutoplay.EXTRA_EPISODE, record.episode);
        ContentValues values = baseProgram(
                channelId, weight, record.key, record.title,
                record.seriesTitle == null ? null
                        : "S" + record.season + " E" + record.episode,
                intent);
        values.put(TvContract.PreviewPrograms.COLUMN_TYPE,
                record.seriesTitle == null
                        ? TvContract.PreviewPrograms.TYPE_MOVIE
                        : TvContract.PreviewPrograms.TYPE_TV_EPISODE);
        values.put(TvContract.PreviewPrograms.COLUMN_DURATION_MILLIS, record.durationMs);
        values.put(TvContract.PreviewPrograms.COLUMN_LAST_PLAYBACK_POSITION_MILLIS,
                record.positionMs);
        if (artwork != null && artwork.posterUrl != null) {
            values.put(TvContract.PreviewPrograms.COLUMN_POSTER_ART_URI, artwork.posterUrl);
        }
        context.getContentResolver().insert(TvContract.PreviewPrograms.CONTENT_URI, values);
    }

    private static void insertWatchlist(
            Context context,
            long channelId,
            int weight,
            WatchStateStore.WatchlistItem item) {
        Intent intent = new Intent(context, HomeActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP)
                .putExtra(HomeActivity.EXTRA_TV_IMDB_ID, item.imdbId)
                .putExtra(HomeActivity.EXTRA_TV_MEDIA_TYPE, item.mediaType)
                .putExtra(HomeActivity.EXTRA_TV_TITLE, item.title);
        ContentValues values = baseProgram(
                channelId, weight, "watchlist:" + item.imdbId,
                item.title, item.description, intent);
        values.put(TvContract.PreviewPrograms.COLUMN_TYPE,
                "series".equals(item.mediaType)
                        ? TvContract.PreviewPrograms.TYPE_TV_SERIES
                        : TvContract.PreviewPrograms.TYPE_MOVIE);
        if (item.posterUrl != null) {
            values.put(TvContract.PreviewPrograms.COLUMN_POSTER_ART_URI, item.posterUrl);
        }
        context.getContentResolver().insert(TvContract.PreviewPrograms.CONTENT_URI, values);
    }

    private static ContentValues baseProgram(
            long channelId,
            int weight,
            String providerId,
            String title,
            String description,
            Intent intent) {
        ContentValues values = new ContentValues();
        values.put(TvContract.PreviewPrograms.COLUMN_CHANNEL_ID, channelId);
        values.put(TvContract.PreviewPrograms.COLUMN_WEIGHT, weight);
        values.put(TvContract.PreviewPrograms.COLUMN_INTERNAL_PROVIDER_ID, providerId);
        values.put(TvContract.PreviewPrograms.COLUMN_TITLE, title);
        values.put(TvContract.PreviewPrograms.COLUMN_INTENT_URI,
                intent.toUri(Intent.URI_INTENT_SCHEME));
        if (description != null && !description.trim().isEmpty()) {
            values.put(TvContract.PreviewPrograms.COLUMN_SHORT_DESCRIPTION, description);
        }
        return values;
    }
}
