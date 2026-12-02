package com.plainplayer.app;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/** Profile-owned discovery rows, explicit search history and bounded, reusable title results. */
final class DiscoveryStore {
    static final long CACHE_AGE_MS = 24L * 60 * 60 * 1000;
    static final String SEARCH_CACHE_NAMESPACE = "v4";
    private static final int CACHE_SCHEMA_VERSION = 4;
    private static final Object LOCK = new Object();
    private final SharedPreferences preferences;

    static final class Shelf {
        final String id, title, query, mediaType, genre;
        final int year;
        final boolean custom, enabled;

        Shelf(String id, String title, String query, String mediaType, String genre,
                int year, boolean custom, boolean enabled) {
            this.id = id; this.title = title; this.query = query; this.mediaType = mediaType;
            this.genre = genre; this.year = year; this.custom = custom; this.enabled = enabled;
        }

        String cacheKey() { return "shelf:" + id + ':' + query; }
    }

    static final class Entry {
        final String key, query, explanation;
        final long savedAt;
        final boolean usedAi;
        final List<TorBoxClient.DiscoveryTitle> titles;

        Entry(String key, String query, String explanation, long savedAt, boolean usedAi,
                List<TorBoxClient.DiscoveryTitle> titles) {
            this.key = key; this.query = query; this.explanation = explanation;
            this.savedAt = savedAt; this.usedAi = usedAi; this.titles = titles;
        }

        boolean fresh() { return System.currentTimeMillis() - savedAt < CACHE_AGE_MS; }

        SmartSearch.Plan plan(SmartSearch.Plan local) {
            SmartSearch.Plan plan = local.copy();
            plan.onlineEnhanced = usedAi;
            plan.directTitleSearch = false;
            plan.explanation = explanation;
            return plan;
        }
    }

    DiscoveryStore(Context context) {
        String profileId = new ProfileStore(context).active().id.replaceAll("[^A-Za-z0-9]", "");
        preferences = context.getSharedPreferences("plainplayer_discovery_" + profileId, Context.MODE_PRIVATE);
        if (preferences.getInt("cache_schema", 0) != CACHE_SCHEMA_VERSION) {
            preferences.edit()
                    .remove("cache_entries")
                    .putInt("cache_schema", CACHE_SCHEMA_VERSION)
                    .apply();
        }
    }

    static String searchKey(String query, AiSearchConfigStore.Config config) {
        String identity = SmartSearch.cleanQuery(query).toLowerCase(Locale.ROOT) + "\n"
                + (config == null ? "catalogue" : config.endpoint + '\n' + config.model);
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(identity.getBytes(StandardCharsets.UTF_8));
            StringBuilder key = new StringBuilder("search:")
                    .append(SEARCH_CACHE_NAMESPACE).append(':');
            for (byte value : digest) key.append(String.format(Locale.ROOT, "%02x", value & 255));
            return key.toString();
        } catch (Exception error) { throw new IllegalStateException(error); }
    }

    Entry cached(String key) {
        Entry entry = peek(key);
        return entry != null && entry.fresh() ? entry : null;
    }

    Entry peek(String key) {
        try {
            JSONArray entries = new JSONArray(preferences.getString("cache_entries", "[]"));
            for (int i = 0; i < entries.length(); i++) {
                JSONObject item = entries.optJSONObject(i);
                if (item != null && key.equals(item.optString("key"))) {
                    return new Entry(key, item.optString("query"), nullable(item, "explanation"),
                            item.optLong("savedAt"), item.optBoolean("usedAi"),
                            decodeTitles(item.optJSONArray("titles")));
                }
            }
        } catch (JSONException ignored) { }
        return null;
    }

    void put(String key, String query, SmartSearch.Plan plan,
            List<TorBoxClient.DiscoveryTitle> titles, boolean usedAi, boolean rememberQuery) {
        if (titles.isEmpty()) return;
        synchronized (LOCK) {
            try {
                JSONObject item = new JSONObject().put("key", key).put("query", SmartSearch.cleanQuery(query))
                        .put("savedAt", System.currentTimeMillis()).put("usedAi", usedAi)
                        .put("explanation", plan == null ? null : plan.explanation)
                        .put("titles", encodeTitles(titles));
                JSONArray updated = new JSONArray().put(item);
                JSONArray old = new JSONArray(preferences.getString("cache_entries", "[]"));
                for (int i = 0; i < old.length() && updated.length() < 40; i++) {
                    JSONObject previous = old.optJSONObject(i);
                    if (previous != null && !key.equals(previous.optString("key"))) updated.put(previous);
                }
                preferences.edit().putString("cache_entries", updated.toString()).apply();
                if (rememberQuery) remember(query);
            } catch (JSONException ignored) { }
        }
    }

    void remember(String query) {
        String cleaned = SmartSearch.cleanQuery(query);
        if (cleaned.length() < 2) return;
        synchronized (LOCK) {
            JSONArray output = new JSONArray().put(cleaned);
            for (String previous : recentQueries()) {
                if (!cleaned.equalsIgnoreCase(previous) && output.length() < 20) output.put(previous);
            }
            preferences.edit().putString("search_history", output.toString()).apply();
        }
    }

    List<String> recentQueries() {
        List<String> output = new ArrayList<>();
        try {
            JSONArray items = new JSONArray(preferences.getString("search_history", "[]"));
            for (int i = 0; i < items.length() && output.size() < 20; i++) {
                String query = SmartSearch.cleanQuery(items.optString(i));
                if (query.length() >= 2) output.add(query);
            }
        } catch (JSONException ignored) { }
        return output;
    }

    void clearHistory() { preferences.edit().remove("search_history").apply(); }
    void clearCache() { preferences.edit().remove("cache_entries").apply(); }

    List<Shelf> shelves() { return shelves(Calendar.getInstance().get(Calendar.YEAR)); }

    List<Shelf> shelves(int year) {
        Map<String, Shelf> defaults = new LinkedHashMap<>();
        defaults.put("popular", new Shelf("popular", "Popular tonight", "popular movies", "movie", null, 0, false, true));
        defaults.put("horror", new Shelf("horror", "Popular horror", "popular horror films", "movie", "Horror", 0, false, true));
        defaults.put("new", new Shelf("new", "New for " + year, "films released in " + year, "movie", null, year, false, true));
        defaults.put("series", new Shelf("series", "Series worth starting", "popular series", "series", null, 0, false, true));
        List<Shelf> custom = new ArrayList<>();
        try {
            JSONArray saved = new JSONArray(preferences.getString("home_shelves", "[]"));
            for (int i = 0; i < saved.length(); i++) {
                JSONObject item = saved.optJSONObject(i);
                if (item == null) continue;
                String id = item.optString("id");
                Shelf original = defaults.get(id);
                if (original != null) {
                    defaults.put(id, new Shelf(id, original.title, original.query, original.mediaType,
                            original.genre, original.year, false, item.optBoolean("enabled", true)));
                } else if (id.startsWith("custom_") && custom.size() < 8) {
                    String title = item.optString("title");
                    String query = SmartSearch.cleanQuery(item.optString("query"));
                    if (!title.isEmpty() && query.length() >= 2) custom.add(new Shelf(id, title,
                            query, null, null, 0, true, item.optBoolean("enabled", true)));
                }
            }
        } catch (JSONException ignored) { }
        List<Shelf> output = new ArrayList<>(defaults.values());
        output.addAll(custom);
        return output;
    }

    Shelf addShelf(String title, String query) {
        List<Shelf> shelves = shelves();
        if (shelves.size() >= 12) throw new IllegalArgumentException("You can create up to eight custom shelves.");
        String name = SmartSearch.cleanQuery(title), phrase = SmartSearch.cleanQuery(query);
        if (name.length() < 2 || name.length() > 36 || phrase.length() < 2 || phrase.length() > 250)
            throw new IllegalArgumentException("Use a short name and a description of what to watch.");
        Shelf shelf = new Shelf("custom_" + UUID.randomUUID(), name, phrase, null, null, 0, true, true);
        shelves.add(shelf); saveShelves(shelves); return shelf;
    }

    void setEnabled(String id, boolean enabled) {
        List<Shelf> output = new ArrayList<>();
        for (Shelf shelf : shelves()) output.add(new Shelf(shelf.id, shelf.title, shelf.query,
                shelf.mediaType, shelf.genre, shelf.year, shelf.custom, shelf.id.equals(id) ? enabled : shelf.enabled));
        saveShelves(output);
    }

    void removeShelf(String id) {
        List<Shelf> output = shelves();
        for (int i = output.size() - 1; i >= 0; i--) if (output.get(i).custom && output.get(i).id.equals(id)) output.remove(i);
        saveShelves(output);
    }

    private void saveShelves(List<Shelf> shelves) {
        JSONArray items = new JSONArray();
        try {
            for (Shelf shelf : shelves) items.put(new JSONObject().put("id", shelf.id)
                    .put("title", shelf.title).put("query", shelf.query).put("enabled", shelf.enabled));
            preferences.edit().putString("home_shelves", items.toString()).apply();
        } catch (JSONException ignored) { }
    }

    static JSONArray encodeTitles(List<TorBoxClient.DiscoveryTitle> titles) throws JSONException {
        JSONArray items = new JSONArray();
        for (TorBoxClient.DiscoveryTitle title : titles) {
            if (items.length() >= 50) break;
            items.put(new JSONObject().put("id", title.imdbId).put("type", title.mediaType)
                    .put("title", title.title).put("year", title.year).put("description", title.description)
                    .put("poster", title.posterUrl).put("background", title.backgroundUrl)
                    .put("reason", title.smartReason));
        }
        return items;
    }

    static List<TorBoxClient.DiscoveryTitle> decodeTitles(JSONArray items) {
        if (items == null) return Collections.emptyList();
        List<TorBoxClient.DiscoveryTitle> titles = new ArrayList<>();
        for (int i = 0; i < items.length() && titles.size() < 50; i++) {
            JSONObject item = items.optJSONObject(i);
            if (item == null || !item.optString("id").matches("tt[0-9]{5,12}")
                    || !("movie".equals(item.optString("type")) || "series".equals(item.optString("type")))
                    || item.optString("title").isEmpty()) continue;
            titles.add(new TorBoxClient.DiscoveryTitle(item.optString("id"), item.optString("type"),
                    item.optString("title"), nullable(item, "year"), nullable(item, "description"),
                    nullable(item, "poster"), nullable(item, "background"), nullable(item, "reason")));
        }
        return titles;
    }

    private static String nullable(JSONObject item, String key) {
        return item.isNull(key) ? null : item.optString(key, null);
    }
}
