package com.plainplayer.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javax.crypto.Cipher;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;

/** Portable, authenticated backups of explicitly allowed user data. Credentials never enter them. */
final class AppBackup {
    static final int MAX_BYTES = 12 * 1024 * 1024;
    private static final int ITERATIONS = 600_000;
    private static final String PROFILES = "plainplayer_profiles";
    private static final String PLAYLISTS = "plainplayer_playlists";
    private static final String WATCH = "plainplayer_watch_state_";
    private static final String PLAYER = "plainplayer_player_preferences_";
    private static final String DISCOVERY = "plainplayer_discovery_";
    private static final Set<String> PLAYER_KEYS = new HashSet<>(Arrays.asList(
            "audio_languages", "subtitle_languages", "subtitle_mode", "subtitle_scale",
            "subtitle_bottom", "subtitle_style", "online_subtitle_shift", "quality_profile",
            "picture_in_picture", "download_wifi_only", "auto_download_count", "delete_watched_downloads"));

    private AppBackup() { }

    static JSONObject snapshot(Context context) throws Exception {
        JSONObject preferences = new JSONObject();
        List<String> names = namesForProfiles(context);
        for (String name : names) {
            JSONObject values = new JSONObject();
            for (Map.Entry<String, ?> entry : context.getSharedPreferences(name, Context.MODE_PRIVATE).getAll().entrySet()) {
                if (allowedKey(name, entry.getKey())) values.put(entry.getKey(), encodeValue(entry.getValue()));
            }
            preferences.put(name, values);
        }
        return new JSONObject().put("format", "PlainPlayerBackup").put("version", 1)
                .put("createdAt", System.currentTimeMillis()).put("preferences", preferences);
    }

    static String encrypt(JSONObject snapshot, char[] password) throws Exception {
        if (password == null || password.length < 8) throw new IllegalArgumentException("Use a backup password with at least eight characters.");
        byte[] salt = new byte[16], iv = new byte[12];
        SecureRandom random = new SecureRandom(); random.nextBytes(salt); random.nextBytes(iv);
        String kdf = "PBKDF2WithHmacSHA256";
        try { SecretKeyFactory.getInstance(kdf); }
        catch (java.security.NoSuchAlgorithmException unavailable) { kdf = "PBKDF2WithHmacSHA1"; }
        byte[] plain = snapshot.toString().getBytes(StandardCharsets.UTF_8);
        if (plain.length > MAX_BYTES / 2) throw new IllegalArgumentException("This backup is too large.");
        byte[] key = derive(password, salt, kdf, ITERATIONS);
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, iv));
            cipher.updateAAD("PlainPlayer backup v1".getBytes(StandardCharsets.UTF_8));
            byte[] encrypted = cipher.doFinal(plain);
            return new JSONObject().put("format", "PlainPlayerEncryptedBackup").put("version", 1)
                    .put("kdf", kdf).put("iterations", ITERATIONS).put("salt", b64(salt))
                    .put("iv", b64(iv)).put("data", b64(encrypted)).toString();
        } finally { Arrays.fill(key, (byte) 0); Arrays.fill(plain, (byte) 0); }
    }

    static JSONObject decrypt(String encoded, char[] password) throws Exception {
        if (encoded == null || encoded.length() > MAX_BYTES) throw new IllegalArgumentException("This is not a supported PlainPlayer backup.");
        JSONObject envelope = new JSONObject(encoded);
        if (!"PlainPlayerEncryptedBackup".equals(envelope.optString("format")) || envelope.optInt("version") != 1)
            throw new IllegalArgumentException("This is not a supported PlainPlayer backup.");
        String kdf = envelope.getString("kdf"); int iterations = envelope.getInt("iterations");
        if (!("PBKDF2WithHmacSHA256".equals(kdf) || "PBKDF2WithHmacSHA1".equals(kdf))
                || iterations < 100_000 || iterations > 1_000_000) throw new IllegalArgumentException("Unsupported backup encryption settings.");
        byte[] salt = Base64.decode(envelope.getString("salt"), Base64.NO_WRAP);
        byte[] iv = Base64.decode(envelope.getString("iv"), Base64.NO_WRAP);
        byte[] encrypted = Base64.decode(envelope.getString("data"), Base64.NO_WRAP);
        if (salt.length != 16 || iv.length != 12 || encrypted.length < 16 || encrypted.length > MAX_BYTES)
            throw new IllegalArgumentException("The backup is damaged.");
        byte[] key = derive(password, salt, kdf, iterations);
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, iv));
            cipher.updateAAD("PlainPlayer backup v1".getBytes(StandardCharsets.UTF_8));
            byte[] plain = cipher.doFinal(encrypted);
            try { return new JSONObject(new String(plain, StandardCharsets.UTF_8)); }
            finally { Arrays.fill(plain, (byte) 0); }
        } catch (javax.crypto.AEADBadTagException error) {
            throw new IllegalArgumentException("The password is incorrect or the backup is damaged.");
        } finally { Arrays.fill(key, (byte) 0); }
    }

    static void restore(Context context, JSONObject backup) throws Exception {
        // Validate and decode everything before changing a single preference.
        Map<String, Map<String, Object>> decoded = validate(backup);
        Set<String> names = new HashSet<>(namesForProfiles(context)); names.addAll(decoded.keySet());
        Map<String, Map<String, ?>> previous = new LinkedHashMap<>();
        for (String name : names) previous.put(name, new LinkedHashMap<>(
                context.getSharedPreferences(name, Context.MODE_PRIVATE).getAll()));
        List<String> changed = new ArrayList<>();
        try {
            for (String name : names) {
                SharedPreferences.Editor editor = context.getSharedPreferences(name, Context.MODE_PRIVATE).edit();
                // The shared catalogue also contains artwork; only backup-owned flags are replaced.
                if (SeriesAutoplay.PREFS.equals(name)) {
                    editor.remove(SeriesAutoplay.PREF_ENABLED).putBoolean(SeriesAutoplay.PREF_FIND_MISSING, false);
                } else editor.clear();
                Map<String, Object> values = decoded.get(name);
                if (values != null) for (Map.Entry<String, Object> value : values.entrySet()) put(editor, value.getKey(), value.getValue());
                if (name.startsWith(PLAYER)) editor.putBoolean("local_remote_enabled", false);
                changed.add(name);
                if (!editor.commit()) throw new IllegalStateException("Android could not restore the backup.");
            }
        } catch (Exception error) {
            for (String name : changed) {
                SharedPreferences.Editor rollback = context.getSharedPreferences(name, Context.MODE_PRIVATE).edit().clear();
                for (Map.Entry<String, ?> value : previous.get(name).entrySet()) put(rollback, value.getKey(), value.getValue());
                rollback.commit();
            }
            throw error;
        }
        // Rebuildable indexes are intentionally not transferred between devices.
        context.getSharedPreferences("plainplayer_library_index", Context.MODE_PRIVATE).edit().clear().apply();
    }

    private static Map<String, Map<String, Object>> validate(JSONObject backup) throws Exception {
        if (!"PlainPlayerBackup".equals(backup.optString("format")) || backup.optInt("version") != 1)
            throw new IllegalArgumentException("Unsupported backup format.");
        JSONObject data = backup.getJSONObject("preferences");
        JSONObject profileValues = data.getJSONObject(PROFILES);
        Object profilesValue = decodeValue(profileValues.getJSONObject("profiles"));
        if (!(profilesValue instanceof String)) throw new IllegalArgumentException("Invalid profiles in backup.");
        JSONArray profiles = new JSONArray((String) profilesValue);
        if (profiles.length() < 1 || profiles.length() > 8) throw new IllegalArgumentException("Invalid profile count.");
        Set<String> allowed = new HashSet<>(Arrays.asList(PROFILES, PLAYLISTS, SeriesAutoplay.PREFS));
        Set<String> ids = new HashSet<>();
        for (int i = 0; i < profiles.length(); i++) {
            JSONObject profile = profiles.getJSONObject(i);
            String id = profile.getString("id"), name = profile.getString("name");
            if (!id.matches("[A-Za-z0-9]{1,64}") || name.trim().isEmpty() || name.length() > 80 || !ids.add(id))
                throw new IllegalArgumentException("Invalid profile in backup.");
            allowed.add(WATCH + id); allowed.add(PLAYER + id); allowed.add(DISCOVERY + id);
        }
        if (!ids.contains("default")) throw new IllegalArgumentException("The default profile is missing.");
        Map<String, Map<String, Object>> decoded = new LinkedHashMap<>();
        Iterator<String> names = data.keys();
        while (names.hasNext()) {
            String name = names.next();
            if (!allowed.contains(name)) throw new IllegalArgumentException("The backup contains unsupported account or device data.");
            JSONObject values = data.getJSONObject(name); Map<String, Object> output = new LinkedHashMap<>();
            Iterator<String> keys = values.keys();
            while (keys.hasNext()) {
                String key = keys.next();
                if (!allowedKey(name, key)) throw new IllegalArgumentException("The backup contains an unsupported setting.");
                JSONObject encoded = values.getJSONObject(key);
                String expected = name.startsWith(PLAYER)
                        ? ("auto_download_count".equals(key) ? "int"
                        : Arrays.asList("subtitle_scale", "subtitle_bottom", "online_subtitle_shift").contains(key) ? "float"
                        : Arrays.asList("picture_in_picture", "download_wifi_only", "delete_watched_downloads").contains(key) ? "boolean" : "string")
                        : SeriesAutoplay.PREFS.equals(name) ? "boolean" : "string";
                if (!expected.equals(encoded.optString("type"))) throw new IllegalArgumentException("Invalid setting type in backup.");
                Object value = decodeValue(encoded);
                if (value instanceof String && (name.startsWith(WATCH) || name.startsWith(DISCOVERY) || PLAYLISTS.equals(name)))
                    new JSONArray((String) value);
                output.put(key, value);
            }
            decoded.put(name, output);
        }
        return decoded;
    }

    private static boolean allowedKey(String name, String key) {
        if (PROFILES.equals(name)) return "profiles".equals(key) || "active_profile".equals(key);
        if (PLAYLISTS.equals(name)) return "playlist_data_v1".equals(key);
        if (SeriesAutoplay.PREFS.equals(name)) return SeriesAutoplay.PREF_ENABLED.equals(key);
        if (name.startsWith(WATCH)) return "history".equals(key) || "watchlist".equals(key);
        if (name.startsWith(DISCOVERY)) return "search_history".equals(key) || "home_shelves".equals(key);
        return name.startsWith(PLAYER) && PLAYER_KEYS.contains(key);
    }

    private static List<String> namesForProfiles(Context context) {
        List<String> names = new ArrayList<>(Arrays.asList(PROFILES, PLAYLISTS, SeriesAutoplay.PREFS));
        for (ProfileStore.Profile profile : new ProfileStore(context).list()) {
            String id = profile.id.replaceAll("[^A-Za-z0-9]", "");
            names.add(WATCH + id); names.add(PLAYER + id); names.add(DISCOVERY + id);
        }
        return names;
    }

    private static JSONObject encodeValue(Object value) throws Exception {
        String type = value instanceof String ? "string" : value instanceof Boolean ? "boolean"
                : value instanceof Integer ? "int" : value instanceof Long ? "long" : value instanceof Float ? "float" : null;
        if (type == null) throw new IllegalArgumentException("Unsupported preference type.");
        return new JSONObject().put("type", type).put("value", value);
    }

    private static Object decodeValue(JSONObject encoded) throws Exception {
        String type = encoded.getString("type"); Object value = encoded.get("value");
        switch (type) {
            case "string": if (value instanceof String && ((String) value).length() < MAX_BYTES / 2) return value; break;
            case "boolean": if (value instanceof Boolean) return value; break;
            case "int": if (value instanceof Number) return ((Number) value).intValue(); break;
            case "long": if (value instanceof Number) return ((Number) value).longValue(); break;
            case "float": if (value instanceof Number && !Double.isNaN(((Number) value).doubleValue())
                    && !Double.isInfinite(((Number) value).doubleValue())) return ((Number) value).floatValue(); break;
            default: break;
        }
        throw new IllegalArgumentException("Invalid setting in backup.");
    }

    @SuppressWarnings("unchecked")
    private static void put(SharedPreferences.Editor editor, String name, Object value) {
        if (value instanceof String) editor.putString(name, (String) value);
        else if (value instanceof Boolean) editor.putBoolean(name, (Boolean) value);
        else if (value instanceof Integer) editor.putInt(name, (Integer) value);
        else if (value instanceof Long) editor.putLong(name, (Long) value);
        else if (value instanceof Float) editor.putFloat(name, (Float) value);
        else if (value instanceof Set) editor.putStringSet(name, (Set<String>) value);
    }

    private static byte[] derive(char[] password, byte[] salt, String algorithm, int iterations) throws Exception {
        PBEKeySpec spec = new PBEKeySpec(password, salt, iterations, 256);
        try { return SecretKeyFactory.getInstance(algorithm).generateSecret(spec).getEncoded(); }
        finally { spec.clearPassword(); }
    }

    private static String b64(byte[] bytes) { return Base64.encodeToString(bytes, Base64.NO_WRAP); }

    static String summary(JSONObject backup) throws Exception {
        validate(backup);
        JSONObject profiles = backup.getJSONObject("preferences").getJSONObject(PROFILES);
        JSONArray items = new JSONArray((String) decodeValue(profiles.getJSONObject("profiles")));
        StringBuilder names = new StringBuilder();
        for (int i = 0; i < items.length(); i++) {
            if (i > 0) names.append(", "); names.append(items.getJSONObject(i).getString("name"));
        }
        return "Profiles: " + names + ".\n\nThis replaces saved profiles, progress, lists, home shelves and preferences. "
                + "Account connections stay on this device. Local files may need selecting again. "
                + "Remote access and automatic adding remain off until you enable them.";
    }
}
