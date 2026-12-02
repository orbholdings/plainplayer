package com.plainplayer.app;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.Locale;
import java.util.regex.Pattern;

/** User-controlled TorBox size and resolution limits shared by library and playlists. */
final class MediaFilters {
    private static final String PREFS = "plainplayer_media_filters";
    private static final String PREF_MAX_BYTES = "max_file_size_bytes";
    private static final String PREF_HIDE_4K = "hide_4k";
    private static final long GIB = 1024L * 1024L * 1024L;
    private static final Pattern ULTRA_HD_PATTERN = Pattern.compile(
            "(?i)(?:^|[^a-z0-9])(?:2160p?|4320p?|4k|8k|uhd)(?:[^a-z0-9]|$)");

    private MediaFilters() {
    }

    static long maxBytes(Context context) {
        return Math.max(0L, preferences(context).getLong(PREF_MAX_BYTES, 0L));
    }

    static boolean hide4k(Context context) {
        return preferences(context).getBoolean(PREF_HIDE_4K, false);
    }

    static void setMaxBytes(Context context, long bytes) {
        preferences(context).edit().putLong(PREF_MAX_BYTES, Math.max(0L, bytes)).apply();
    }

    static void setHide4k(Context context, boolean hide) {
        preferences(context).edit().putBoolean(PREF_HIDE_4K, hide).apply();
    }

    static void reset(Context context) {
        preferences(context).edit().clear().apply();
    }

    static boolean allows(Context context, String name, long sizeBytes) {
        long maximum = maxBytes(context);
        if (maximum > 0L && sizeBytes > 0L && sizeBytes > maximum) {
            return false;
        }
        return !hide4k(context) || !isUltraHd(name);
    }

    static boolean isUltraHd(String value) {
        return value != null && ULTRA_HD_PATTERN.matcher(value).find();
    }

    static long gibibytes(int value) {
        return Math.max(0, value) * GIB;
    }

    static String buttonLabel(Context context) {
        long maximum = maxBytes(context);
        boolean hideUltraHd = hide4k(context);
        if (maximum <= 0L && !hideUltraHd) {
            return "FILTER";
        }
        StringBuilder label = new StringBuilder();
        if (maximum > 0L) {
            label.append('≤').append(formatMaximum(maximum));
        }
        if (hideUltraHd) {
            if (label.length() > 0) {
                label.append("  •  ");
            }
            label.append("NO 4K");
        }
        return label.toString();
    }

    static String description(Context context) {
        long maximum = maxBytes(context);
        boolean hideUltraHd = hide4k(context);
        if (maximum <= 0L && !hideUltraHd) {
            return "No size or resolution filter";
        }
        StringBuilder value = new StringBuilder();
        if (maximum > 0L) {
            value.append("Maximum ").append(formatMaximum(maximum));
        }
        if (hideUltraHd) {
            if (value.length() > 0) {
                value.append("; ");
            }
            value.append("4K/2160p hidden");
        }
        return value.toString();
    }

    private static String formatMaximum(long bytes) {
        double gib = bytes / (double) GIB;
        if (Math.abs(gib - Math.rint(gib)) < 0.01d) {
            return String.format(Locale.getDefault(), "%.0f GB", gib);
        }
        return String.format(Locale.getDefault(), "%.1f GB", gib);
    }

    private static SharedPreferences preferences(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
