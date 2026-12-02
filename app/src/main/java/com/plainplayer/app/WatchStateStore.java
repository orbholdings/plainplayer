package com.plainplayer.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/** Profile-scoped watch progress and watchlist data. No temporary TorBox URL is persisted. */
final class WatchStateStore {
    private static final String PREFS_PREFIX = "plainplayer_watch_state_";
    private static final String KEY_HISTORY = "history";
    private static final String KEY_WATCHLIST = "watchlist";
    private static final int MAX_HISTORY = 120;
    private static final int MAX_WATCHLIST = 100;

    static final class Record {
        final String key;
        final String title;
        final String uri;
        final String mime;
        final String source;
        final int positionMs;
        final int durationMs;
        final long updatedAt;
        final String imdbId;
        final String seriesTitle;
        final int season;
        final int episode;

        Record(
                String key,
                String title,
                String uri,
                String mime,
                String source,
                int positionMs,
                int durationMs,
                long updatedAt,
                String imdbId,
                String seriesTitle,
                int season,
                int episode) {
            this.key = key;
            this.title = title;
            this.uri = uri;
            this.mime = mime;
            this.source = source;
            this.positionMs = positionMs;
            this.durationMs = durationMs;
            this.updatedAt = updatedAt;
            this.imdbId = imdbId;
            this.seriesTitle = seriesTitle;
            this.season = season;
            this.episode = episode;
        }

        boolean isComplete() {
            return durationMs > 0 && positionMs >= durationMs * 9L / 10L;
        }

        int progressPercent() {
            return durationMs <= 0 ? 0
                    : Math.max(0, Math.min(100, Math.round(positionMs * 100f / durationMs)));
        }
    }

    static final class WatchlistItem {
        final String imdbId;
        final String mediaType;
        final String title;
        final String year;
        final String description;
        final String posterUrl;
        final String backgroundUrl;
        final long addedAt;

        WatchlistItem(
                String imdbId,
                String mediaType,
                String title,
                String year,
                String description,
                String posterUrl,
                String backgroundUrl,
                long addedAt) {
            this.imdbId = imdbId;
            this.mediaType = mediaType;
            this.title = title;
            this.year = year;
            this.description = description;
            this.posterUrl = posterUrl;
            this.backgroundUrl = backgroundUrl;
            this.addedAt = addedAt;
        }

        TorBoxClient.DiscoveryTitle asDiscoveryTitle() {
            return new TorBoxClient.DiscoveryTitle(
                    imdbId, mediaType, title, year, description, posterUrl, backgroundUrl);
        }
    }

    private final SharedPreferences preferences;

    WatchStateStore(Context context) {
        String profileId = new ProfileStore(context).active().id;
        preferences = context.getSharedPreferences(
                PREFS_PREFIX + safeProfileId(profileId), Context.MODE_PRIVATE);
    }

    synchronized void updatePlayback(
            Uri mediaUri,
            String title,
            String mime,
            String source,
            int positionMs,
            int durationMs,
            String imdbId,
            String seriesTitle,
            int season,
            int episode) {
        if (title == null || title.trim().isEmpty() || positionMs < 0) {
            return;
        }
        String safeUri = persistentUri(mediaUri, source);
        String key = historyKey(mediaUri, title, imdbId, season, episode);
        Record record = new Record(
                key,
                title.trim(),
                safeUri,
                nullable(mime),
                nullable(source),
                Math.max(0, positionMs),
                Math.max(0, durationMs),
                System.currentTimeMillis(),
                nullable(imdbId),
                nullable(seriesTitle),
                season,
                episode);
        List<Record> records = readHistory();
        List<Record> updated = new ArrayList<>();
        updated.add(record);
        for (Record existing : records) {
            if (!existing.key.equals(key) && updated.size() < MAX_HISTORY) {
                updated.add(existing);
            }
        }
        writeHistory(updated);
    }

    synchronized List<Record> continueWatching() {
        List<Record> output = new ArrayList<>();
        for (Record record : readHistory()) {
            if (record.positionMs >= 10_000
                    && record.durationMs >= 60_000
                    && !record.isComplete()) {
                output.add(record);
            }
            if (output.size() >= 24) {
                break;
            }
        }
        return Collections.unmodifiableList(output);
    }

    synchronized List<Record> recent() {
        List<Record> records = readHistory();
        return Collections.unmodifiableList(new ArrayList<>(
                records.subList(0, Math.min(24, records.size()))));
    }

    synchronized void removeHistory(String key) {
        List<Record> kept = new ArrayList<>();
        for (Record record : readHistory()) {
            if (!record.key.equals(key)) {
                kept.add(record);
            }
        }
        writeHistory(kept);
    }

    synchronized boolean isWatchlisted(String imdbId) {
        if (imdbId == null) {
            return false;
        }
        for (WatchlistItem item : readWatchlist()) {
            if (imdbId.equals(item.imdbId)) {
                return true;
            }
        }
        return false;
    }

    synchronized boolean toggleWatchlist(TorBoxClient.DiscoveryTitle title) {
        if (title == null || title.imdbId == null || title.imdbId.trim().isEmpty()) {
            return false;
        }
        List<WatchlistItem> current = readWatchlist();
        List<WatchlistItem> updated = new ArrayList<>();
        boolean removed = false;
        for (WatchlistItem item : current) {
            if (title.imdbId.equals(item.imdbId)) {
                removed = true;
            } else {
                updated.add(item);
            }
        }
        if (!removed) {
            updated.add(0, new WatchlistItem(
                    title.imdbId,
                    title.mediaType,
                    title.title,
                    title.year,
                    title.description,
                    title.posterUrl,
                    title.backgroundUrl,
                    System.currentTimeMillis()));
        }
        if (updated.size() > MAX_WATCHLIST) {
            updated = new ArrayList<>(updated.subList(0, MAX_WATCHLIST));
        }
        writeWatchlist(updated);
        return !removed;
    }

    synchronized List<WatchlistItem> watchlist() {
        return Collections.unmodifiableList(new ArrayList<>(readWatchlist()));
    }

    private List<Record> readHistory() {
        List<Record> records = new ArrayList<>();
        String raw = preferences.getString(KEY_HISTORY, "[]");
        try {
            JSONArray array = new JSONArray(raw);
            for (int index = 0; index < array.length(); index++) {
                JSONObject object = array.optJSONObject(index);
                if (object == null) {
                    continue;
                }
                String key = object.optString("key", "").trim();
                String title = object.optString("title", "").trim();
                if (key.isEmpty() || title.isEmpty()) {
                    continue;
                }
                records.add(new Record(
                        key,
                        title,
                        nullable(object.optString("uri", null)),
                        nullable(object.optString("mime", null)),
                        nullable(object.optString("source", null)),
                        Math.max(0, object.optInt("positionMs", 0)),
                        Math.max(0, object.optInt("durationMs", 0)),
                        Math.max(0L, object.optLong("updatedAt", 0L)),
                        nullable(object.optString("imdbId", null)),
                        nullable(object.optString("seriesTitle", null)),
                        object.optInt("season", -1),
                        object.optInt("episode", 0)));
            }
        } catch (JSONException ignored) {
            records.clear();
        }
        Collections.sort(records, new Comparator<Record>() {
            @Override
            public int compare(Record left, Record right) {
                return Long.compare(right.updatedAt, left.updatedAt);
            }
        });
        return records;
    }

    private void writeHistory(List<Record> records) {
        JSONArray array = new JSONArray();
        try {
            for (Record record : records) {
                JSONObject object = new JSONObject()
                        .put("key", record.key)
                        .put("title", record.title)
                        .put("positionMs", record.positionMs)
                        .put("durationMs", record.durationMs)
                        .put("updatedAt", record.updatedAt)
                        .put("season", record.season)
                        .put("episode", record.episode);
                putNullable(object, "uri", record.uri);
                putNullable(object, "mime", record.mime);
                putNullable(object, "source", record.source);
                putNullable(object, "imdbId", record.imdbId);
                putNullable(object, "seriesTitle", record.seriesTitle);
                array.put(object);
            }
        } catch (JSONException error) {
            return;
        }
        preferences.edit().putString(KEY_HISTORY, array.toString()).apply();
    }

    private List<WatchlistItem> readWatchlist() {
        List<WatchlistItem> items = new ArrayList<>();
        String raw = preferences.getString(KEY_WATCHLIST, "[]");
        try {
            JSONArray array = new JSONArray(raw);
            for (int index = 0; index < array.length(); index++) {
                JSONObject object = array.optJSONObject(index);
                if (object == null) {
                    continue;
                }
                String imdbId = object.optString("imdbId", "").trim();
                String title = object.optString("title", "").trim();
                if (imdbId.isEmpty() || title.isEmpty()) {
                    continue;
                }
                items.add(new WatchlistItem(
                        imdbId,
                        object.optString("mediaType", "movie"),
                        title,
                        nullable(object.optString("year", null)),
                        nullable(object.optString("description", null)),
                        nullable(object.optString("posterUrl", null)),
                        nullable(object.optString("backgroundUrl", null)),
                        object.optLong("addedAt", 0L)));
            }
        } catch (JSONException ignored) {
            items.clear();
        }
        return items;
    }

    private void writeWatchlist(List<WatchlistItem> items) {
        JSONArray array = new JSONArray();
        try {
            for (WatchlistItem item : items) {
                JSONObject object = new JSONObject()
                        .put("imdbId", item.imdbId)
                        .put("mediaType", item.mediaType)
                        .put("title", item.title)
                        .put("addedAt", item.addedAt);
                putNullable(object, "year", item.year);
                putNullable(object, "description", item.description);
                putNullable(object, "posterUrl", item.posterUrl);
                putNullable(object, "backgroundUrl", item.backgroundUrl);
                array.put(object);
            }
        } catch (JSONException error) {
            return;
        }
        preferences.edit().putString(KEY_WATCHLIST, array.toString()).apply();
    }

    private static String persistentUri(Uri uri, String source) {
        if (uri == null) {
            return null;
        }
        String scheme = uri.getScheme();
        if ("http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme)
                || (source != null && source.toLowerCase(Locale.ROOT).contains("torbox"))) {
            return null;
        }
        return uri.toString();
    }

    private static String historyKey(
            Uri uri,
            String title,
            String imdbId,
            int season,
            int episode) {
        if (imdbId != null && !imdbId.trim().isEmpty()) {
            return imdbId.trim() + ':' + season + ':' + episode;
        }
        if (uri != null) {
            return Integer.toHexString(uri.toString().hashCode());
        }
        return Integer.toHexString(title.toLowerCase(Locale.ROOT).hashCode());
    }

    private static String safeProfileId(String value) {
        return value == null ? "default" : value.replaceAll("[^A-Za-z0-9]", "");
    }

    private static String nullable(String value) {
        return value == null || value.trim().isEmpty() || "null".equals(value) ? null : value;
    }

    private static void putNullable(JSONObject object, String key, String value)
            throws JSONException {
        if (value != null) {
            object.put(key, value);
        }
    }
}
