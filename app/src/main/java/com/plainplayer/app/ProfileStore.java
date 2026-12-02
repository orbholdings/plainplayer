package com.plainplayer.app;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** Small local-only profile store. Profiles separate history, watchlists and preferences. */
final class ProfileStore {
    private static final String PREFS = "plainplayer_profiles";
    private static final String KEY_PROFILES = "profiles";
    private static final String KEY_ACTIVE = "active_profile";
    private static final String DEFAULT_ID = "default";

    static final class Profile {
        final String id;
        final String name;
        final boolean child;
        final String pinHash;

        Profile(String id, String name, boolean child, String pinHash) {
            this.id = id;
            this.name = name;
            this.child = child;
            this.pinHash = pinHash;
        }

        boolean hasPin() {
            return pinHash != null && !pinHash.isEmpty();
        }
    }

    private final SharedPreferences preferences;

    ProfileStore(Context context) {
        preferences = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        ensureDefault();
    }

    synchronized List<Profile> list() {
        List<Profile> profiles = readProfiles();
        return Collections.unmodifiableList(new ArrayList<>(profiles));
    }

    synchronized Profile active() {
        List<Profile> profiles = readProfiles();
        String activeId = preferences.getString(KEY_ACTIVE, DEFAULT_ID);
        for (Profile profile : profiles) {
            if (profile.id.equals(activeId)) {
                return profile;
            }
        }
        Profile fallback = profiles.get(0);
        preferences.edit().putString(KEY_ACTIVE, fallback.id).apply();
        return fallback;
    }

    synchronized Profile add(String nameValue, boolean child, String pinValue) {
        String name = cleanName(nameValue);
        List<Profile> profiles = readProfiles();
        if (profiles.size() >= 8) {
            throw new IllegalStateException("PlainPlayer supports up to eight local profiles.");
        }
        for (Profile profile : profiles) {
            if (profile.name.equalsIgnoreCase(name)) {
                throw new IllegalArgumentException("A profile with that name already exists.");
            }
        }
        String id = UUID.randomUUID().toString().replace("-", "");
        Profile profile = new Profile(id, name, child, hashPin(id, cleanPin(pinValue)));
        profiles.add(profile);
        writeProfiles(profiles);
        preferences.edit().putString(KEY_ACTIVE, id).apply();
        return profile;
    }

    synchronized void update(String id, String nameValue, boolean child, String pinValue) {
        String name = cleanName(nameValue);
        List<Profile> profiles = readProfiles();
        List<Profile> updated = new ArrayList<>();
        boolean found = false;
        for (Profile profile : profiles) {
            if (profile.id.equals(id)) {
                String cleanedPin = pinValue == null ? null : pinValue.trim();
                String pinHash = cleanedPin == null || cleanedPin.isEmpty()
                        ? profile.pinHash : hashPin(id, cleanPin(cleanedPin));
                updated.add(new Profile(id, name, child, pinHash));
                found = true;
            } else {
                if (profile.name.equalsIgnoreCase(name)) {
                    throw new IllegalArgumentException(
                            "A profile with that name already exists.");
                }
                updated.add(profile);
            }
        }
        if (!found) {
            throw new IllegalArgumentException("That profile no longer exists.");
        }
        writeProfiles(updated);
    }

    synchronized boolean activate(String id, String pin) {
        for (Profile profile : readProfiles()) {
            if (!profile.id.equals(id)) {
                continue;
            }
            if (profile.hasPin() && !profile.pinHash.equals(hashPin(id, pin == null ? "" : pin))) {
                return false;
            }
            preferences.edit().putString(KEY_ACTIVE, id).apply();
            return true;
        }
        return false;
    }

    synchronized void remove(String id) {
        if (DEFAULT_ID.equals(id)) {
            throw new IllegalArgumentException("The default profile cannot be removed.");
        }
        List<Profile> kept = new ArrayList<>();
        for (Profile profile : readProfiles()) {
            if (!profile.id.equals(id)) {
                kept.add(profile);
            }
        }
        writeProfiles(kept);
        if (id.equals(preferences.getString(KEY_ACTIVE, DEFAULT_ID))) {
            preferences.edit().putString(KEY_ACTIVE, DEFAULT_ID).apply();
        }
    }

    private void ensureDefault() {
        if (!preferences.contains(KEY_PROFILES)) {
            writeProfiles(Collections.singletonList(
                    new Profile(DEFAULT_ID, "Default", false, null)));
            preferences.edit().putString(KEY_ACTIVE, DEFAULT_ID).apply();
        }
    }

    private List<Profile> readProfiles() {
        List<Profile> profiles = new ArrayList<>();
        String raw = preferences.getString(KEY_PROFILES, "[]");
        try {
            JSONArray array = new JSONArray(raw);
            for (int index = 0; index < array.length(); index++) {
                JSONObject object = array.optJSONObject(index);
                if (object == null) {
                    continue;
                }
                String id = object.optString("id", "").trim();
                String name = object.optString("name", "").trim();
                if (!id.isEmpty() && !name.isEmpty()) {
                    profiles.add(new Profile(
                            id,
                            name,
                            object.optBoolean("child", false),
                            nullable(object.optString("pinHash", null))));
                }
            }
        } catch (JSONException ignored) {
            profiles.clear();
        }
        if (profiles.isEmpty()) {
            profiles.add(new Profile(DEFAULT_ID, "Default", false, null));
            writeProfiles(profiles);
        }
        return profiles;
    }

    private void writeProfiles(List<Profile> profiles) {
        JSONArray array = new JSONArray();
        try {
            for (Profile profile : profiles) {
                JSONObject object = new JSONObject()
                        .put("id", profile.id)
                        .put("name", profile.name)
                        .put("child", profile.child);
                if (profile.pinHash != null) {
                    object.put("pinHash", profile.pinHash);
                }
                array.put(object);
            }
        } catch (JSONException error) {
            throw new IllegalStateException("Could not save local profiles.", error);
        }
        if (!preferences.edit().putString(KEY_PROFILES, array.toString()).commit()) {
            throw new IllegalStateException("Android could not save the local profiles.");
        }
    }

    private static String cleanName(String value) {
        String name = value == null ? "" : value.trim().replaceAll("\\s+", " ");
        if (name.length() < 1 || name.length() > 24) {
            throw new IllegalArgumentException("Profile names must be 1–24 characters.");
        }
        return name;
    }

    private static String cleanPin(String value) {
        String pin = value == null ? "" : value.trim();
        if (pin.isEmpty()) {
            return "";
        }
        if (!pin.matches("[0-9]{4,8}")) {
            throw new IllegalArgumentException("A profile PIN must contain 4–8 numbers.");
        }
        return pin;
    }

    private static String hashPin(String id, String pin) {
        if (pin == null || pin.isEmpty()) {
            return null;
        }
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(("plainplayer:" + id + ':' + pin)
                    .getBytes(StandardCharsets.UTF_8));
            StringBuilder output = new StringBuilder(hash.length * 2);
            for (byte value : hash) {
                output.append(String.format(Locale.ROOT, "%02x", value & 0xff));
            }
            return output.toString();
        } catch (Exception error) {
            throw new IllegalStateException("Android could not protect the profile PIN.", error);
        }
    }

    private static String nullable(String value) {
        return value == null || value.trim().isEmpty() || "null".equals(value) ? null : value;
    }
}
