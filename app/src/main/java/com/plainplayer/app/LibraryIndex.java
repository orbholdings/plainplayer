package com.plainplayer.app;

import android.content.Context;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.LinkedHashMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Set;

/** Positive library matches only; it stores no stream links, account tokens or availability claims. */
final class LibraryIndex {
    private final android.content.SharedPreferences preferences;
    private final Context context;
    private String cachedRaw;
    private JSONArray cachedEntries = new JSONArray();
    private final Set<String> ids = new HashSet<>(), names = new HashSet<>();
    private final Map<String, TorBoxClient.DiscoveryTitle> knownTitles = new HashMap<>();
    private final Set<String> missingTitles = new HashSet<>();

    LibraryIndex(Context context) {
        this.context = context.getApplicationContext();
        preferences = context.getSharedPreferences("plainplayer_library_index", Context.MODE_PRIVATE);
    }

    synchronized void update(List<LibraryCatalog.TitleGroup> groups, boolean complete) {
        try {
            Map<String, JSONObject> merged = new LinkedHashMap<>();
            if (!complete) {
                JSONArray old = new JSONArray(preferences.getString("titles", "[]"));
                for (int i = 0; i < old.length(); i++) {
                    JSONObject item = old.optJSONObject(i);
                    if (item != null) merged.put(item.optString("key", item.optString("type") + ':'
                            + item.optString("name") + ':' + item.optString("year")), item);
                }
            }
            for (LibraryCatalog.TitleGroup group : groups) {
                if (group.audioOnly) continue;
                String name = SmartSearch.normalize(group.displayTitle());
                String type = group.series ? "series" : "movie";
                merged.put(group.key, new JSONObject().put("key", group.key).put("name", name).put("type", type)
                        .put("title", group.displayTitle()).put("year", group.displayYear())
                        .put("poster", group.posterUrl()).put("description", group.description())
                        .put("background", group.metadata == null ? null : group.metadata.backgroundUrl)
                        .put("id", group.metadata == null ? null : group.metadata.imdbId));
            }
            JSONArray entries = new JSONArray();
            for (JSONObject item : merged.values()) entries.put(item);
            preferences.edit().putString("titles", entries.toString()).apply();
        } catch (Exception ignored) { }
    }

    synchronized boolean contains(TorBoxClient.DiscoveryTitle title) {
        refreshCache();
        if (ids.contains(title.mediaType + ':' + title.imdbId)) return true;
        String name = title.mediaType + ':' + SmartSearch.normalize(title.title);
        if (title.isSeries()) return names.contains(name);
        return title.year != null && title.year.length() >= 4 && names.contains(name + ':' + title.year.substring(0, 4));
    }

    private void refreshCache() {
        String raw = preferences.getString("titles", "[]");
        if (raw.equals(cachedRaw)) return;
        cachedRaw = raw; ids.clear(); names.clear(); knownTitles.clear(); missingTitles.clear();
        try {
            cachedEntries = new JSONArray(raw);
            for (int i = 0; i < cachedEntries.length(); i++) {
                JSONObject item = cachedEntries.optJSONObject(i); if (item == null) continue;
                String type = item.optString("type"), name = type + ':' + item.optString("name");
                String id = item.optString("id", "");
                if (id.matches("tt[0-9]{5,12}")) ids.add(type + ':' + id);
                if ("series".equals(type)) names.add(name);
                else {
                    String year = item.optString("year", "");
                    if (year.matches("(?:19|20)[0-9]{2}.*")) names.add(name + ':' + year.substring(0, 4));
                }
            }
        } catch (Exception ignored) { }
    }

    synchronized TorBoxClient.DiscoveryTitle titleById(String imdbId) {
        if (imdbId == null) return null;
        refreshCache();
        if (knownTitles.containsKey(imdbId)) return knownTitles.get(imdbId);
        if (missingTitles.contains(imdbId)) return null;
        try {
            JSONArray entries = cachedEntries;
            for (int i = 0; i < entries.length(); i++) {
                JSONObject item = entries.optJSONObject(i);
                if (item != null && imdbId.equals(item.optString("id"))) {
                    List<TorBoxClient.DiscoveryTitle> titles = DiscoveryStore.decodeTitles(new JSONArray().put(item));
                    if (!titles.isEmpty()) { knownTitles.put(imdbId, titles.get(0)); return titles.get(0); }
                }
            }
            // Existing installations already have library artwork; reuse it on the new home.
            for (java.util.Map.Entry<String, ?> saved : context.getSharedPreferences(
                    SeriesAutoplay.PREFS, Context.MODE_PRIVATE).getAll().entrySet()) {
                if (!saved.getKey().startsWith("metadata_") || !(saved.getValue() instanceof String)) continue;
                JSONObject item = new JSONObject((String) saved.getValue());
                if (imdbId.equals(item.optString("imdb_id")) && !item.optBoolean("missing")) {
                    TorBoxClient.DiscoveryTitle found = new TorBoxClient.DiscoveryTitle(imdbId, item.optString("media_type", "movie"),
                            item.optString("title"), item.optString("year", null),
                            item.optString("description", null), item.optString("poster", null),
                            item.optString("background", null));
                    knownTitles.put(imdbId, found); return found;
                }
            }
        } catch (Exception ignored) { }
        missingTitles.add(imdbId);
        return null;
    }
}
