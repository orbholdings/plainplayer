package com.plainplayer.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;

import androidx.media3.common.Format;
import androidx.media3.common.util.UnstableApi;

import java.text.DateFormat;
import java.util.Date;
import java.util.Locale;

/** Persists a compact, shareable playback report without recording URLs or API tokens. */
@UnstableApi
final class PlaybackDiagnostics {
    private static final String PREFS = "plainplayer_playback_diagnostics";
    private static final String VIDEO_DECODER = "video_decoder";
    private static final String AUDIO_DECODER = "audio_decoder";
    private static final String VIDEO_FORMAT = "video_format";
    private static final String AUDIO_FORMAT = "audio_format";
    private static final String LAST_ERROR = "last_error";
    private static final String UPDATED = "updated";
    private static final String DROPPED = "dropped_frames";
    private static final String RECOVERIES = "video_recoveries";

    private PlaybackDiagnostics() {
    }

    static void recordVideoDecoder(Context context, String decoder) {
        put(context, VIDEO_DECODER, clean(decoder));
    }

    static void recordAudioDecoder(Context context, String decoder) {
        put(context, AUDIO_DECODER, clean(decoder));
    }

    static void recordVideoFormat(Context context, Format format) {
        put(context, VIDEO_FORMAT, format == null ? null : formatDescription(format));
    }

    static void recordAudioFormat(Context context, Format format) {
        put(context, AUDIO_FORMAT, format == null ? null : formatDescription(format));
    }

    static void recordDroppedFrames(Context context, int count) {
        if (count <= 0) {
            return;
        }
        SharedPreferences preferences = prefs(context);
        preferences.edit()
                .putInt(DROPPED, preferences.getInt(DROPPED, 0) + count)
                .putLong(UPDATED, System.currentTimeMillis())
                .apply();
    }

    static void recordRecovery(Context context) {
        SharedPreferences preferences = prefs(context);
        preferences.edit()
                .putInt(RECOVERIES, preferences.getInt(RECOVERIES, 0) + 1)
                .putLong(UPDATED, System.currentTimeMillis())
                .apply();
    }

    static void recordError(Context context, String message) {
        put(context, LAST_ERROR, clean(message));
    }

    static String shortSummary(Context context) {
        SharedPreferences values = prefs(context);
        return "Video decoder: " + value(values, VIDEO_DECODER, "Not recorded yet")
                + "\nVideo: " + value(values, VIDEO_FORMAT, "Not recorded yet")
                + "\nAudio: " + value(values, AUDIO_FORMAT, "Not recorded yet")
                + "\nDropped frames: " + values.getInt(DROPPED, 0)
                + "  •  automatic recoveries: " + values.getInt(RECOVERIES, 0)
                + "\nLast error: " + value(values, LAST_ERROR, "None recorded");
    }

    static String report(Context context) {
        SharedPreferences values = prefs(context);
        long updated = values.getLong(UPDATED, 0L);
        return "PlainPlayer " + versionName(context) + " playback diagnostics\n"
                + "Generated: " + DateFormat.getDateTimeInstance().format(new Date()) + "\n"
                + "Device: " + Build.MANUFACTURER + ' ' + Build.MODEL + "\n"
                + "Android: " + Build.VERSION.RELEASE + " (API " + Build.VERSION.SDK_INT + ")\n"
                + "ABI: " + join(Build.SUPPORTED_ABIS) + "\n"
                + "Profile: " + new ProfileStore(context).active().name + "\n"
                + "Video decoder: " + value(values, VIDEO_DECODER, "Not recorded") + "\n"
                + "Audio decoder: " + value(values, AUDIO_DECODER, "Not recorded") + "\n"
                + "Video format: " + value(values, VIDEO_FORMAT, "Not recorded") + "\n"
                + "Audio format: " + value(values, AUDIO_FORMAT, "Not recorded") + "\n"
                + "Dropped frames: " + values.getInt(DROPPED, 0) + "\n"
                + "Automatic video recoveries: " + values.getInt(RECOVERIES, 0) + "\n"
                + "Last error: " + value(values, LAST_ERROR, "None") + "\n"
                + "Last playback event: " + (updated == 0L ? "Not recorded"
                        : DateFormat.getDateTimeInstance().format(new Date(updated))) + "\n\n"
                + "This report intentionally excludes media URLs, TorBox tokens and AI keys.";
    }

    private static String versionName(Context context) {
        try {
            return context.getPackageManager()
                    .getPackageInfo(context.getPackageName(), 0).versionName;
        } catch (Exception ignored) {
            return "3.2.7";
        }
    }

    private static String formatDescription(Format format) {
        StringBuilder output = new StringBuilder();
        if (format.sampleMimeType != null) {
            output.append(format.sampleMimeType);
        }
        if (format.codecs != null) {
            append(output, format.codecs);
        }
        if (format.width > 0 && format.height > 0) {
            append(output, format.width + "×" + format.height);
        }
        if (format.frameRate > 0f) {
            append(output, String.format(Locale.ROOT, "%.2f fps", format.frameRate));
        }
        if (format.channelCount > 0) {
            append(output, format.channelCount + " channels");
        }
        if (format.bitrate > 0) {
            append(output, Math.round(format.bitrate / 1000f) + " kbps");
        }
        if (format.language != null) {
            append(output, format.language);
        }
        return output.length() == 0 ? "Unknown format" : output.toString();
    }

    private static void append(StringBuilder output, String value) {
        if (output.length() > 0) {
            output.append("  •  ");
        }
        output.append(value);
    }

    private static void put(Context context, String key, String value) {
        SharedPreferences.Editor editor = prefs(context).edit()
                .putLong(UPDATED, System.currentTimeMillis());
        if (value == null || value.isEmpty()) {
            editor.remove(key);
        } else {
            editor.putString(key, value);
        }
        editor.apply();
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private static String value(SharedPreferences values, String key, String fallback) {
        String value = values.getString(key, null);
        return value == null || value.trim().isEmpty() ? fallback : value;
    }

    private static String clean(String value) {
        if (value == null) {
            return null;
        }
        String cleaned = value.replace('\n', ' ').replace('\r', ' ').trim();
        return cleaned.length() > 240 ? cleaned.substring(0, 240) : cleaned;
    }

    private static String join(String[] values) {
        if (values == null || values.length == 0) {
            return "Unknown";
        }
        StringBuilder output = new StringBuilder();
        for (String value : values) {
            if (output.length() > 0) {
                output.append(", ");
            }
            output.append(value);
        }
        return output.toString();
    }
}
