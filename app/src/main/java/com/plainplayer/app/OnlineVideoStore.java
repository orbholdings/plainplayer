package com.plainplayer.app;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.List;

final class OnlineVideoStore {
    record Video(String id, String title) {}
    static final int MAX = 250;
    private final SharedPreferences prefs;
    private final String key;

    OnlineVideoStore(Context context, String profileId) {
        prefs = context.getSharedPreferences("plainplayer_online_video", Context.MODE_PRIVATE);
        key = "videos_" + profileId;
    }

    List<Video> videos() {
        List<Video> result = new ArrayList<>();
        try {
            JSONArray array = new JSONArray(prefs.getString(key, "[]"));
            for (int i = 0; i < array.length() && result.size() < MAX; i++) {
                JSONObject value = array.optJSONObject(i);
                if (value == null) continue;
                String id = value.optString("id");
                if (OnlineVideoLink.validId(id)) result.add(new Video(id, value.optString("title")));
            }
        } catch (Exception ignored) {}
        return result;
    }

    void put(String id, String title) throws Exception {
        if (!OnlineVideoLink.validId(id)) throw new IllegalArgumentException("Invalid video ID");
        List<Video> items = videos();
        int old = -1;
        for (int i = 0; i < items.size(); i++) if (items.get(i).id().equals(id)) { old = i; break; }
        String name = title == null ? "" : title.trim();
        if (name.isEmpty()) name = old < 0 ? "YouTube · " + id : items.get(old).title();
        Video next = new Video(id, name.substring(0, Math.min(100, name.length())));
        if (old >= 0) items.set(old, next);
        else {
            if (items.size() >= MAX) throw new IllegalStateException("Remove a saved video first (250 maximum).");
            items.add(0, next);
        }
        write(items);
    }

    int importIds(List<String> ids) throws Exception {
        List<Video> current = videos();
        java.util.Set<String> existing = new java.util.HashSet<>();
        for (Video v : current) existing.add(v.id());
        List<Video> added = new ArrayList<>();
        for (String id : ids) {
            if (current.size() + added.size() >= MAX) break;
            if (OnlineVideoLink.validId(id) && existing.add(id))
                added.add(new Video(id, "YouTube · " + id));
        }
        if (!added.isEmpty()) { added.addAll(current); write(added); }
        return existing.size() - current.size();
    }

    int position(String id) { return prefs.getInt(key + "_position_" + id, 0); }

    void savePosition(String id, int seconds) {
        if (OnlineVideoLink.validId(id) && seconds >= 0 && seconds <= 604800
                && position(id) != seconds)
            prefs.edit().putInt(key + "_position_" + id, seconds).apply();
    }

    void remove(String id) throws Exception {
        List<Video> items = videos();
        items.removeIf(video -> video.id().equals(id));
        write(items);
        prefs.edit().remove(key + "_position_" + id).apply();
    }

    private void write(List<Video> items) throws Exception {
        JSONArray array = new JSONArray();
        for (Video v : items) array.put(new JSONObject().put("id", v.id()).put("title", v.title()));
        prefs.edit().putString(key, array.toString()).apply();
    }
}
