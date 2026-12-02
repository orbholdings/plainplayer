package com.plainplayer.app;

import android.content.Context;
import android.net.Uri;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Small JSON-backed store for private, on-device named playlists. */
final class PlainPlaylistStore {
    private static final String PREFS = "plainplayer_playlists";
    private static final String PREF_DATA = "playlist_data_v1";
    private static final String TYPE_TORBOX = "torbox";
    private static final String TYPE_LOCAL = "local";
    private static final String TYPE_DISCOVERY = "discovery";
    private static final String DISCOVERY_MIME = "application/x-plainplayer-title";

    static final class Entry {
        final String id;
        final String type;
        final String title;
        final String mimeType;
        final long sizeBytes;
        final String uri;
        final String sourceName;
        final String parentId;
        final String fileId;
        final String parentName;
        final String imdbId;
        final String mediaType;
        final String year;
        final String description;
        final String posterUrl;
        final String backgroundUrl;
        final int season;

        Entry(
                String id,
                String type,
                String title,
                String mimeType,
                long sizeBytes,
                String uri,
                String sourceName,
                String parentId,
                String fileId,
                String parentName) {
            this(
                    id,
                    type,
                    title,
                    mimeType,
                    sizeBytes,
                    uri,
                    sourceName,
                    parentId,
                    fileId,
                    parentName,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null);
        }

        Entry(
                String id,
                String type,
                String title,
                String mimeType,
                long sizeBytes,
                String uri,
                String sourceName,
                String parentId,
                String fileId,
                String parentName,
                String imdbId,
                String mediaType,
                String year,
                String description,
                String posterUrl,
                String backgroundUrl) {
            this(id, type, title, mimeType, sizeBytes, uri, sourceName, parentId, fileId,
                    parentName, imdbId, mediaType, year, description, posterUrl, backgroundUrl, -1);
        }

        Entry(
                String id, String type, String title, String mimeType, long sizeBytes,
                String uri, String sourceName, String parentId, String fileId, String parentName,
                String imdbId, String mediaType, String year, String description,
                String posterUrl, String backgroundUrl, int season) {
            this.id = id;
            this.type = type;
            this.title = title;
            this.mimeType = mimeType;
            this.sizeBytes = Math.max(0L, sizeBytes);
            this.uri = uri;
            this.sourceName = sourceName;
            this.parentId = parentId;
            this.fileId = fileId;
            this.parentName = parentName;
            this.imdbId = imdbId;
            this.mediaType = mediaType;
            this.year = year;
            this.description = description;
            this.posterUrl = posterUrl;
            this.backgroundUrl = backgroundUrl;
            this.season = "series".equals(mediaType) && season >= 1 && season <= 999 ? season : -1;
        }

        String displayTitle() {
            return season >= 1 ? title + " — Season " + season : title;
        }

        boolean isTorBox() {
            return TYPE_TORBOX.equals(type);
        }

        boolean isDiscovery() {
            return TYPE_DISCOVERY.equals(type);
        }

        TorBoxClient.MediaFile toMediaFile() {
            if (!isTorBox()) {
                return null;
            }
            TorBoxClient.Source source;
            try {
                source = TorBoxClient.Source.valueOf(sourceName);
            } catch (Exception error) {
                return null;
            }
            return new TorBoxClient.MediaFile(
                    source,
                    parentId,
                    fileId,
                    parentName,
                    title,
                    mimeType,
                    sizeBytes);
        }

        TorBoxClient.DiscoveryTitle toDiscoveryTitle() {
            if (!isDiscovery() || imdbId == null || mediaType == null) {
                return null;
            }
            return new TorBoxClient.DiscoveryTitle(
                    imdbId,
                    mediaType,
                    title,
                    year,
                    description,
                    posterUrl,
                    backgroundUrl);
        }
    }

    static final class Playlist {
        final String id;
        String name;
        final List<Entry> entries;

        Playlist(String id, String name, List<Entry> entries) {
            this.id = id;
            this.name = name;
            this.entries = entries;
        }
    }

    private PlainPlaylistStore() {
    }

    static Entry fromTorBox(TorBoxClient.MediaFile file) {
        String identity = "torbox:" + file.source.name() + ':' + file.parentId + ':' + file.fileId;
        return new Entry(
                identity,
                TYPE_TORBOX,
                file.name,
                file.mimeType,
                file.sizeBytes,
                null,
                file.source.name(),
                file.parentId,
                file.fileId,
                file.parentName);
    }

    static Entry fromLocal(Uri uri, String title, String mimeType, long sizeBytes) {
        String value = uri.toString();
        return new Entry(
                "local:" + value,
                TYPE_LOCAL,
                title,
                mimeType,
                sizeBytes,
                value,
                null,
                null,
                null,
                null);
    }

    static Entry fromDiscovery(TorBoxClient.DiscoveryTitle title) {
        return fromDiscovery(title, -1);
    }

    static Entry fromDiscovery(TorBoxClient.DiscoveryTitle title, int season) {
        if (season != -1 && (season < 1 || season > 999 || !title.isSeries())) {
            throw new IllegalArgumentException("Choose a valid series season.");
        }
        String mediaType = title.isSeries() ? "series" : "movie";
        return new Entry(
                "discovery:" + mediaType + ':' + title.imdbId
                        + (season >= 1 ? ":season:" + season : ""),
                TYPE_DISCOVERY,
                title.title,
                DISCOVERY_MIME,
                0L,
                null,
                null,
                null,
                null,
                null,
                title.imdbId,
                mediaType,
                title.year,
                title.description,
                title.posterUrl,
                title.backgroundUrl,
                season);
    }

    static synchronized List<Playlist> load(Context context) {
        String raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getString(PREF_DATA, "[]");
        List<Playlist> playlists = new ArrayList<>();
        try {
            JSONArray playlistArray = new JSONArray(raw);
            for (int playlistIndex = 0; playlistIndex < playlistArray.length(); playlistIndex++) {
                JSONObject playlistObject = playlistArray.optJSONObject(playlistIndex);
                if (playlistObject == null) {
                    continue;
                }
                String playlistId = playlistObject.optString("id", "");
                String playlistName = playlistObject.optString("name", "Playlist").trim();
                if (playlistId.isEmpty()) {
                    continue;
                }
                if (playlistName.isEmpty()) {
                    playlistName = "Playlist";
                }
                List<Entry> entries = new ArrayList<>();
                JSONArray entryArray = playlistObject.optJSONArray("entries");
                if (entryArray != null) {
                    for (int entryIndex = 0; entryIndex < entryArray.length(); entryIndex++) {
                        Entry entry = parseEntry(entryArray.optJSONObject(entryIndex));
                        if (entry != null) {
                            entries.add(entry);
                        }
                    }
                }
                playlists.add(new Playlist(playlistId, playlistName, entries));
            }
        } catch (JSONException ignored) {
            // A damaged list is treated as empty without touching any media files.
        }
        return playlists;
    }

    static synchronized Playlist create(Context context, String requestedName) {
        List<Playlist> playlists = load(context);
        String name = cleanName(requestedName, "New playlist");
        Playlist playlist = new Playlist(UUID.randomUUID().toString(), name, new ArrayList<Entry>());
        playlists.add(playlist);
        save(context, playlists);
        return playlist;
    }

    static final class ImportResult {
        final String playlistId;
        final int added;

        ImportResult(String playlistId, int added) {
            this.playlistId = playlistId;
            this.added = added;
        }
    }

    /** Validate the entire file first, then add it with one preference commit. */
    static synchronized ImportResult importPlaylist(Context context, PlainPlaylistFile document) {
        List<Playlist> playlists = load(context);
        String id = "import:" + document.id;
        Playlist playlist = find(playlists, id);
        if (playlist == null) {
            playlist = new Playlist(id, document.name, new ArrayList<Entry>());
            playlists.add(playlist);
        }
        int added = 0;
        for (Entry entry : document.entries) {
            if (!containsEntry(playlist, entry.id)) {
                playlist.entries.add(entry);
                added++;
            }
        }
        if (added > 0 && !save(context, playlists))
            throw new IllegalStateException("Android could not save this playlist.");
        return new ImportResult(id, added);
    }

    static synchronized boolean rename(Context context, String playlistId, String requestedName) {
        List<Playlist> playlists = load(context);
        Playlist playlist = find(playlists, playlistId);
        if (playlist == null) {
            return false;
        }
        playlist.name = cleanName(requestedName, playlist.name);
        return save(context, playlists);
    }

    static synchronized boolean delete(Context context, String playlistId) {
        List<Playlist> playlists = load(context);
        for (int index = 0; index < playlists.size(); index++) {
            if (playlists.get(index).id.equals(playlistId)) {
                playlists.remove(index);
                return save(context, playlists);
            }
        }
        return false;
    }

    static synchronized int addEntries(
            Context context,
            String playlistId,
            List<Entry> requestedEntries) {
        List<Playlist> playlists = load(context);
        Playlist playlist = find(playlists, playlistId);
        if (playlist == null) {
            return 0;
        }
        int added = 0;
        for (Entry entry : requestedEntries) {
            if (entry == null || containsEntry(playlist, entry.id)) {
                continue;
            }
            playlist.entries.add(entry);
            added++;
        }
        if (added > 0 && !save(context, playlists)) {
            return 0;
        }
        return added;
    }

    static synchronized boolean removeEntry(
            Context context,
            String playlistId,
            String entryId) {
        List<Playlist> playlists = load(context);
        Playlist playlist = find(playlists, playlistId);
        if (playlist == null) {
            return false;
        }
        for (int index = 0; index < playlist.entries.size(); index++) {
            if (playlist.entries.get(index).id.equals(entryId)) {
                playlist.entries.remove(index);
                return save(context, playlists);
            }
        }
        return false;
    }

    static synchronized boolean moveEntry(
            Context context,
            String playlistId,
            String entryId,
            int direction) {
        List<Playlist> playlists = load(context);
        Playlist playlist = find(playlists, playlistId);
        if (playlist == null || direction == 0) {
            return false;
        }
        for (int index = 0; index < playlist.entries.size(); index++) {
            if (!playlist.entries.get(index).id.equals(entryId)) {
                continue;
            }
            int destination = index + (direction < 0 ? -1 : 1);
            if (destination < 0 || destination >= playlist.entries.size()) {
                return false;
            }
            Entry entry = playlist.entries.remove(index);
            playlist.entries.add(destination, entry);
            return save(context, playlists);
        }
        return false;
    }

    static Playlist find(Context context, String playlistId) {
        return find(load(context), playlistId);
    }

    private static Playlist find(List<Playlist> playlists, String playlistId) {
        if (playlistId == null) {
            return null;
        }
        for (Playlist playlist : playlists) {
            if (playlist.id.equals(playlistId)) {
                return playlist;
            }
        }
        return null;
    }

    private static boolean containsEntry(Playlist playlist, String entryId) {
        for (Entry existing : playlist.entries) {
            if (existing.id.equals(entryId)) {
                return true;
            }
        }
        return false;
    }

    private static Entry parseEntry(JSONObject object) {
        if (object == null) {
            return null;
        }
        String id = nullable(object, "id");
        String type = nullable(object, "type");
        String title = nullable(object, "title");
        String mime = nullable(object, "mimeType");
        if (id == null || type == null || title == null || mime == null) {
            return null;
        }
        return new Entry(
                id,
                type,
                title,
                mime,
                object.optLong("sizeBytes", 0L),
                nullable(object, "uri"),
                nullable(object, "sourceName"),
                nullable(object, "parentId"),
                nullable(object, "fileId"),
                nullable(object, "parentName"),
                nullable(object, "imdbId"),
                nullable(object, "mediaType"),
                nullable(object, "year"),
                nullable(object, "description"),
                nullable(object, "posterUrl"),
                nullable(object, "backgroundUrl"),
                object.optInt("season", -1));
    }

    private static boolean save(Context context, List<Playlist> playlists) {
        JSONArray playlistArray = new JSONArray();
        try {
            for (Playlist playlist : playlists) {
                JSONObject playlistObject = new JSONObject();
                playlistObject.put("id", playlist.id);
                playlistObject.put("name", playlist.name);
                JSONArray entryArray = new JSONArray();
                for (Entry entry : playlist.entries) {
                    JSONObject entryObject = new JSONObject();
                    entryObject.put("id", entry.id);
                    entryObject.put("type", entry.type);
                    entryObject.put("title", entry.title);
                    entryObject.put("mimeType", entry.mimeType);
                    entryObject.put("sizeBytes", entry.sizeBytes);
                    putNullable(entryObject, "uri", entry.uri);
                    putNullable(entryObject, "sourceName", entry.sourceName);
                    putNullable(entryObject, "parentId", entry.parentId);
                    putNullable(entryObject, "fileId", entry.fileId);
                    putNullable(entryObject, "parentName", entry.parentName);
                    putNullable(entryObject, "imdbId", entry.imdbId);
                    putNullable(entryObject, "mediaType", entry.mediaType);
                    putNullable(entryObject, "year", entry.year);
                    putNullable(entryObject, "description", entry.description);
                    putNullable(entryObject, "posterUrl", entry.posterUrl);
                    putNullable(entryObject, "backgroundUrl", entry.backgroundUrl);
                    if (entry.season >= 1) entryObject.put("season", entry.season);
                    entryArray.put(entryObject);
                }
                playlistObject.put("entries", entryArray);
                playlistArray.put(playlistObject);
            }
        } catch (JSONException error) {
            return false;
        }
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit()
                .putString(PREF_DATA, playlistArray.toString())
                .commit();
    }

    private static void putNullable(JSONObject object, String key, String value)
            throws JSONException {
        if (value != null) {
            object.put(key, value);
        }
    }

    private static String nullable(JSONObject object, String key) {
        String value = object.optString(key, null);
        return value == null || value.trim().isEmpty() ? null : value;
    }

    private static String cleanName(String value, String fallback) {
        String cleaned = value == null ? "" : value.trim().replaceAll("\\s+", " ");
        if (cleaned.isEmpty()) {
            return fallback;
        }
        return cleaned.length() > 60 ? cleaned.substring(0, 60).trim() : cleaned;
    }
}
