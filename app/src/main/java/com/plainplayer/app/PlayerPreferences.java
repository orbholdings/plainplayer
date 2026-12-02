package com.plainplayer.app;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Shared user-facing playback, source-ranking and download preferences. */
final class PlayerPreferences {
    static final String QUALITY_COMPATIBLE = "compatible";
    static final String QUALITY_BALANCED = "balanced";
    static final String QUALITY_BEST = "best";

    static final String SUBTITLES_OFF = "off";
    static final String SUBTITLES_FORCED = "forced";
    static final String SUBTITLES_PREFERRED = "preferred";
    static final String SUBTITLES_ALWAYS = "always";

    static final String SUBTITLE_STYLE_SYSTEM = "system";
    static final String SUBTITLE_STYLE_OUTLINE = "outline";
    static final String SUBTITLE_STYLE_HIGH_CONTRAST = "contrast";
    static final String SUBTITLE_STYLE_YELLOW = "yellow";

    private static final String PREFS = "plainplayer_player_preferences";
    private static final String KEY_AUDIO_LANGUAGES = "audio_languages";
    private static final String KEY_SUBTITLE_LANGUAGES = "subtitle_languages";
    private static final String KEY_SUBTITLE_MODE = "subtitle_mode";
    private static final String KEY_SUBTITLE_SCALE = "subtitle_scale";
    private static final String KEY_SUBTITLE_BOTTOM = "subtitle_bottom";
    private static final String KEY_SUBTITLE_STYLE = "subtitle_style";
    private static final String KEY_ONLINE_SUBTITLE_SHIFT = "online_subtitle_shift";
    private static final String KEY_QUALITY_PROFILE = "quality_profile";
    private static final String KEY_PIP = "picture_in_picture";
    private static final String KEY_WIFI_ONLY = "download_wifi_only";
    private static final String KEY_AUTO_DOWNLOAD_COUNT = "auto_download_count";
    private static final String KEY_DELETE_WATCHED = "delete_watched_downloads";
    private static final String KEY_REMOTE = "local_remote_enabled";

    private final SharedPreferences preferences;

    PlayerPreferences(Context context) {
        String profileId = new ProfileStore(context).active().id.replaceAll("[^A-Za-z0-9]", "");
        preferences = context.getSharedPreferences(
                PREFS + '_' + (profileId.isEmpty() ? "default" : profileId),
                Context.MODE_PRIVATE);
    }

    List<String> preferredAudioLanguages() {
        return languageList(preferences.getString(KEY_AUDIO_LANGUAGES, "en"));
    }

    void setPreferredAudioLanguages(String value) {
        preferences.edit().putString(KEY_AUDIO_LANGUAGES, normaliseLanguageList(value)).apply();
    }

    List<String> preferredSubtitleLanguages() {
        return languageList(preferences.getString(KEY_SUBTITLE_LANGUAGES, "en"));
    }

    void setPreferredSubtitleLanguages(String value) {
        preferences.edit().putString(KEY_SUBTITLE_LANGUAGES, normaliseLanguageList(value)).apply();
    }

    boolean automaticOnlineSubtitles() {return preferences.getBoolean("automatic_online_subtitles",true);}
    void setAutomaticOnlineSubtitles(boolean enabled) {preferences.edit().putBoolean("automatic_online_subtitles",enabled).apply();}
    String subtitleMode() {
        String value = preferences.getString(KEY_SUBTITLE_MODE, SUBTITLES_PREFERRED);
        return SUBTITLES_OFF.equals(value) || SUBTITLES_PREFERRED.equals(value)
                || SUBTITLES_ALWAYS.equals(value) ? value : SUBTITLES_FORCED;
    }

    void setSubtitleMode(String value) {
        String mode = SUBTITLES_OFF.equals(value) || SUBTITLES_PREFERRED.equals(value)
                || SUBTITLES_ALWAYS.equals(value) ? value : SUBTITLES_FORCED;
        preferences.edit().putString(KEY_SUBTITLE_MODE, mode).apply();
    }

    float subtitleScale() {
        return Math.max(0.65f, Math.min(1.8f,
                preferences.getFloat(KEY_SUBTITLE_SCALE, 1f)));
    }

    void setSubtitleScale(float value) {
        preferences.edit().putFloat(KEY_SUBTITLE_SCALE,
                Math.max(0.65f, Math.min(1.8f, value))).apply();
    }

    float subtitleBottomPadding() {
        return Math.max(0.02f, Math.min(0.3f,
                preferences.getFloat(KEY_SUBTITLE_BOTTOM, 0.08f)));
    }

    void setSubtitleBottomPadding(float value) {
        preferences.edit().putFloat(KEY_SUBTITLE_BOTTOM,
                Math.max(0.02f, Math.min(0.3f, value))).apply();
    }

    String subtitleStyle() {
        String value = preferences.getString(KEY_SUBTITLE_STYLE, SUBTITLE_STYLE_SYSTEM);
        return SUBTITLE_STYLE_OUTLINE.equals(value)
                || SUBTITLE_STYLE_HIGH_CONTRAST.equals(value)
                || SUBTITLE_STYLE_YELLOW.equals(value)
                ? value : SUBTITLE_STYLE_SYSTEM;
    }

    void setSubtitleStyle(String value) {
        String style = SUBTITLE_STYLE_OUTLINE.equals(value)
                || SUBTITLE_STYLE_HIGH_CONTRAST.equals(value)
                || SUBTITLE_STYLE_YELLOW.equals(value)
                ? value : SUBTITLE_STYLE_SYSTEM;
        preferences.edit().putString(KEY_SUBTITLE_STYLE, style).apply();
    }

    float onlineSubtitleShiftSeconds() {
        return Math.max(-10f, Math.min(10f,
                preferences.getFloat(KEY_ONLINE_SUBTITLE_SHIFT, 0f)));
    }

    void setOnlineSubtitleShiftSeconds(float seconds) {
        preferences.edit().putFloat(KEY_ONLINE_SUBTITLE_SHIFT,
                Math.max(-10f, Math.min(10f, seconds))).apply();
    }

    String qualityProfile() {
        String value = preferences.getString(KEY_QUALITY_PROFILE, QUALITY_COMPATIBLE);
        return QUALITY_BEST.equals(value) || QUALITY_BALANCED.equals(value)
                ? value : QUALITY_COMPATIBLE;
    }

    void setQualityProfile(String value) {
        String profile = QUALITY_BEST.equals(value) || QUALITY_BALANCED.equals(value)
                ? value : QUALITY_COMPATIBLE;
        preferences.edit().putString(KEY_QUALITY_PROFILE, profile).apply();
    }

    boolean pictureInPictureEnabled() {
        return preferences.getBoolean(KEY_PIP, true);
    }

    void setPictureInPictureEnabled(boolean enabled) {
        preferences.edit().putBoolean(KEY_PIP, enabled).apply();
    }

    boolean wifiOnlyDownloads() {
        return preferences.getBoolean(KEY_WIFI_ONLY, true);
    }

    void setWifiOnlyDownloads(boolean enabled) {
        preferences.edit().putBoolean(KEY_WIFI_ONLY, enabled).apply();
    }

    int autoDownloadCount() {
        return Math.max(0, Math.min(3,
                preferences.getInt(KEY_AUTO_DOWNLOAD_COUNT, 0)));
    }

    void setAutoDownloadCount(int count) {
        preferences.edit().putInt(KEY_AUTO_DOWNLOAD_COUNT,
                Math.max(0, Math.min(3, count))).apply();
    }

    boolean deleteWatchedDownloads() {
        return preferences.getBoolean(KEY_DELETE_WATCHED, false);
    }

    void setDeleteWatchedDownloads(boolean enabled) {
        preferences.edit().putBoolean(KEY_DELETE_WATCHED, enabled).apply();
    }

    boolean localRemoteEnabled() {
        return preferences.getBoolean(KEY_REMOTE, false);
    }

    void setLocalRemoteEnabled(boolean enabled) {
        preferences.edit().putBoolean(KEY_REMOTE, enabled).apply();
    }

    private static List<String> languageList(String raw) {
        List<String> output = new ArrayList<>();
        if (raw == null) {
            return output;
        }
        for (String part : raw.split("[,; ]+")) {
            String language = normaliseLanguage(part);
            if (language != null && !output.contains(language)) {
                output.add(language);
            }
        }
        return output;
    }

    private static String normaliseLanguageList(String raw) {
        List<String> values = languageList(raw);
        if (values.isEmpty()) {
            return "en";
        }
        StringBuilder output = new StringBuilder();
        for (String value : values) {
            if (output.length() > 0) {
                output.append(',');
            }
            output.append(value);
        }
        return output.toString();
    }

    private static String normaliseLanguage(String raw) {
        if (raw == null) {
            return null;
        }
        String value = raw.trim().replace('_', '-').toLowerCase(Locale.ROOT);
        if (value.matches("[a-z]{2,3}(?:-[a-z0-9]{2,8})*")) {
            return value;
        }
        return null;
    }
}
