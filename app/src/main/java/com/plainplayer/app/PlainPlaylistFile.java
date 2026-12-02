package com.plainplayer.app;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** A portable list of title bookmarks, independent of accounts and device files. */
final class PlainPlaylistFile {
    static final int MAX_BYTES = 1024 * 1024;
    private static final int MAX_ENTRIES = 500;

    final String id;
    final String name;
    final List<PlainPlaylistStore.Entry> entries;

    private PlainPlaylistFile(String id, String name, List<PlainPlaylistStore.Entry> entries) {
        this.id = id;
        this.name = name;
        this.entries = entries;
    }

    static PlainPlaylistFile read(InputStream input) throws Exception {
        if (input == null) throw new IOException("Could not open this playlist file.");
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int count;
        while ((count = input.read(buffer)) != -1) {
            if (bytes.size() + count > MAX_BYTES)
                throw new IllegalArgumentException("This playlist file is too large.");
            bytes.write(buffer, 0, count);
        }
        return parse(new String(bytes.toByteArray(), StandardCharsets.UTF_8));
    }

    static PlainPlaylistFile parse(String text) throws Exception {
        if (text == null || text.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES)
            throw new IllegalArgumentException("This playlist file is too large.");
        if (text.startsWith("\uFEFF")) text = text.substring(1);
        JSONObject document = new JSONObject(text);
        if (!"PlainPlayerPlaylist".equals(document.optString("format")))
            throw new IllegalArgumentException("Choose a PlainPlayer playlist file (.ppplaylist.json).");
        boolean seasonFormat = Integer.valueOf(2).equals(document.opt("version"));
        if (!seasonFormat && !Integer.valueOf(1).equals(document.opt("version")))
            throw new IllegalArgumentException("This playlist format needs a newer version of PlainPlayer.");
        String id = required(document, "id", 100);
        if (!id.matches("[A-Za-z0-9._-]+"))
            throw new IllegalArgumentException("This playlist has an invalid identifier.");
        String name = required(document, "name", 60);
        JSONArray titles = document.getJSONArray("entries");
        if (titles.length() < 1 || titles.length() > MAX_ENTRIES)
            throw new IllegalArgumentException("A playlist must contain between 1 and 500 titles.");
        List<PlainPlaylistStore.Entry> entries = new ArrayList<>();
        Set<String> identities = new HashSet<>();
        for (int index = 0; index < titles.length(); index++) {
            JSONObject title = titles.getJSONObject(index);
            String imdbId = required(title, "imdbId", 20);
            String mediaType = required(title, "mediaType", 10);
            if (!imdbId.matches("tt[0-9]{7,12}")
                    || !("movie".equals(mediaType) || "series".equals(mediaType)))
                throw new IllegalArgumentException("Title " + (index + 1) + " has an invalid film or series ID.");
            String year = optional(title, "year", 4);
            if (year != null && !year.matches("[0-9]{4}"))
                throw new IllegalArgumentException("Title " + (index + 1) + " has an invalid year.");
            int season = -1;
            if (title.has("season")) {
                if (!seasonFormat)
                    throw new IllegalArgumentException("Season entries require playlist format version 2.");
                Object rawSeason = title.opt("season");
                if (!(rawSeason instanceof Integer) || (Integer) rawSeason < 1
                        || (Integer) rawSeason > 999 || !"series".equals(mediaType))
                    throw new IllegalArgumentException("Title " + (index + 1) + " has an invalid series season.");
                season = (Integer) rawSeason;
            }
            PlainPlaylistStore.Entry entry = PlainPlaylistStore.fromDiscovery(
                    new TorBoxClient.DiscoveryTitle(imdbId, mediaType,
                            required(title, "title", 200), year,
                            optional(title, "description", 2000),
                            imageUrl(title, "posterUrl"), imageUrl(title, "backgroundUrl")), season);
            if (identities.add(entry.id)) entries.add(entry);
        }
        return new PlainPlaylistFile(id, name, entries);
    }

    private static String required(JSONObject value, String key, int maxLength) {
        String text = optional(value, key, maxLength);
        if (text == null) throw new IllegalArgumentException("The playlist is missing " + key + ".");
        return text;
    }

    private static String optional(JSONObject value, String key, int maxLength) {
        if (!value.has(key) || value.isNull(key)) return null;
        Object raw = value.opt(key);
        if (!(raw instanceof String))
            throw new IllegalArgumentException("The playlist has an invalid " + key + ".");
        String text = ((String) raw).trim();
        if (text.length() > maxLength)
            throw new IllegalArgumentException("The playlist has an overlong " + key + ".");
        return text.isEmpty() ? null : text;
    }

    private static String imageUrl(JSONObject value, String key) {
        String url = optional(value, key, 2000);
        if (url != null && !url.startsWith("https://"))
            throw new IllegalArgumentException("Playlist artwork must use HTTPS.");
        return url;
    }
}
