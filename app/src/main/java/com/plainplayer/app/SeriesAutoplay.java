package com.plainplayer.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.text.TextUtils;

/** Shared preferences and media metadata used by continuous series playback. */
final class SeriesAutoplay {
    static final String PREFS = "plainplayer_library_catalog";
    static final String PREF_ENABLED = "series_autoplay";
    static final String PREF_FIND_MISSING = "series_autofind_missing";

    static final String EXTRA_IMDB_ID = "com.plainplayer.app.SERIES_IMDB_ID";
    static final String EXTRA_TITLE = "com.plainplayer.app.SERIES_TITLE";
    static final String EXTRA_SEASON = "com.plainplayer.app.SERIES_SEASON";
    static final String EXTRA_EPISODE = "com.plainplayer.app.SERIES_EPISODE";

    private SeriesAutoplay() {
    }

    static boolean enabled(Context context) {
        return preferences(context).getBoolean(PREF_ENABLED, true);
    }

    static void setEnabled(Context context, boolean enabled) {
        preferences(context).edit().putBoolean(PREF_ENABLED, enabled).apply();
    }

    static boolean findMissingEnabled(Context context) {
        return preferences(context).getBoolean(PREF_FIND_MISSING, false);
    }

    static void setFindMissingEnabled(Context context, boolean enabled) {
        preferences(context).edit().putBoolean(PREF_FIND_MISSING, enabled).apply();
    }

    static void putEpisode(
            Bundle extras,
            String imdbId,
            String title,
            int season,
            int episode) {
        if (extras == null || TextUtils.isEmpty(imdbId) || season < 0 || episode < 1) {
            return;
        }
        extras.putString(EXTRA_IMDB_ID, imdbId);
        extras.putString(EXTRA_TITLE, TextUtils.isEmpty(title) ? "Series" : title);
        extras.putInt(EXTRA_SEASON, season);
        extras.putInt(EXTRA_EPISODE, episode);
    }

    static void putMediaIdentity(Bundle extras,String imdbId,String title,int season,int episode) {
        if(season>=0){putEpisode(extras,imdbId,title,season,episode);return;}
        if(extras==null || imdbId==null || !imdbId.matches("tt[0-9]{5,12}") || episode!=0)return;
        extras.putString(EXTRA_IMDB_ID,imdbId);extras.putString(EXTRA_TITLE,title);
        extras.putInt(EXTRA_SEASON,-1);extras.putInt(EXTRA_EPISODE,0);
    }
    static boolean hasEpisode(Bundle extras) {
        return extras != null
                && !TextUtils.isEmpty(extras.getString(EXTRA_IMDB_ID))
                && extras.getInt(EXTRA_SEASON, -1) >= 0
                && extras.getInt(EXTRA_EPISODE, 0) > 0;
    }

    static long episodeOrder(int season, int episode) {
        return (long) season * 100_000L + episode;
    }

    private static SharedPreferences preferences(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
