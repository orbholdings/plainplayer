package com.plainplayer.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/** Stores the optional AI endpoint/model and encrypts its API key with Android Keystore. */
final class AiSearchConfigStore {
    static final String OPENROUTER_ENDPOINT =
            "https://openrouter.ai/api/v1/chat/completions";
    static final String OPENROUTER_FREE_MODEL = "openrouter/free";

    private static final String PREFS = "plainplayer_ai_search_credentials";
    private static final String PREF_ENDPOINT = "endpoint";
    private static final String PREF_MODEL = "model";
    private static final String PREF_CIPHERTEXT = "key_ciphertext";
    private static final String PREF_IV = "key_iv";
    private static final String KEY_ALIAS = "plainplayer_ai_search_key_v1";
    private static final String ANDROID_KEY_STORE = "AndroidKeyStore";
    private static final String TRANSFORMATION = "AES/GCM/NoPadding";

    static final class Config {
        final String endpoint;
        final String model;
        final String apiKey;

        Config(String endpoint, String model, String apiKey) {
            this.endpoint = endpoint;
            this.model = model;
            this.apiKey = apiKey;
        }

        boolean isOpenRouterFree() {
            return endpoint.startsWith("https://openrouter.ai/")
                    && OPENROUTER_FREE_MODEL.equals(model);
        }
    }

    private final SharedPreferences preferences;

    AiSearchConfigStore(Context context) {
        preferences = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    boolean hasConfig() {
        return preferences.contains(PREF_ENDPOINT)
                && preferences.contains(PREF_MODEL)
                && preferences.contains(PREF_CIPHERTEXT)
                && preferences.contains(PREF_IV);
    }

    void save(String endpointValue, String modelValue, String apiKeyValue) throws Exception {
        String endpoint = validateEndpoint(endpointValue);
        String model = cleanModel(modelValue);
        String apiKey = apiKeyValue == null ? "" : apiKeyValue.trim();
        if (apiKey.length() < 8 || apiKey.length() > 1024) {
            throw new IllegalArgumentException("Enter the complete AI API key.");
        }

        Cipher cipher = Cipher.getInstance(TRANSFORMATION);
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey());
        byte[] ciphertext = cipher.doFinal(apiKey.getBytes(StandardCharsets.UTF_8));
        boolean saved = preferences.edit()
                .putString(PREF_ENDPOINT, endpoint)
                .putString(PREF_MODEL, model)
                .putString(PREF_CIPHERTEXT,
                        Base64.encodeToString(ciphertext, Base64.NO_WRAP))
                .putString(PREF_IV,
                        Base64.encodeToString(cipher.getIV(), Base64.NO_WRAP))
                .commit();
        if (!saved) {
            throw new IllegalStateException("Android could not save the encrypted AI key.");
        }
    }

    Config load() {
        String endpoint = preferences.getString(PREF_ENDPOINT, null);
        String model = preferences.getString(PREF_MODEL, null);
        String ciphertextValue = preferences.getString(PREF_CIPHERTEXT, null);
        String ivValue = preferences.getString(PREF_IV, null);
        if (endpoint == null || model == null || ciphertextValue == null || ivValue == null) {
            return null;
        }
        try {
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(
                    Cipher.DECRYPT_MODE,
                    getExistingKey(),
                    new GCMParameterSpec(128, Base64.decode(ivValue, Base64.NO_WRAP)));
            byte[] plaintext = cipher.doFinal(
                    Base64.decode(ciphertextValue, Base64.NO_WRAP));
            return new Config(
                    validateEndpoint(endpoint),
                    cleanModel(model),
                    new String(plaintext, StandardCharsets.UTF_8));
        } catch (Exception error) {
            clear();
            return null;
        }
    }

    void clear() {
        preferences.edit().clear().commit();
        try {
            KeyStore keyStore = KeyStore.getInstance(ANDROID_KEY_STORE);
            keyStore.load(null);
            if (keyStore.containsAlias(KEY_ALIAS)) {
                keyStore.deleteEntry(KEY_ALIAS);
            }
        } catch (Exception ignored) {
            // Removing the encrypted bytes is sufficient if Keystore is unavailable.
        }
    }

    private static String validateEndpoint(String value) throws Exception {
        String endpoint = value == null ? "" : value.trim();
        if (endpoint.length() < 12 || endpoint.length() > 2048) {
            throw new IllegalArgumentException("Enter a valid HTTPS chat-completions endpoint.");
        }
        URL url = new URL(endpoint);
        if (!"https".equalsIgnoreCase(url.getProtocol())
                || url.getHost() == null || url.getHost().trim().isEmpty()
                || url.getUserInfo() != null || url.getRef() != null) {
            throw new IllegalArgumentException("The AI endpoint must be a normal HTTPS URL.");
        }
        return url.toString();
    }

    private static String cleanModel(String value) {
        String model = value == null ? "" : value.trim();
        if (model.length() < 2 || model.length() > 160
                || !model.matches("[A-Za-z0-9._:/-]+")) {
            throw new IllegalArgumentException("Enter a valid AI model ID.");
        }
        return model;
    }

    private SecretKey getOrCreateKey() throws Exception {
        SecretKey existing = getExistingKey();
        if (existing != null) {
            return existing;
        }
        KeyGenerator keyGenerator = KeyGenerator.getInstance(
                KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEY_STORE);
        keyGenerator.init(new KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build());
        return keyGenerator.generateKey();
    }

    private SecretKey getExistingKey() throws Exception {
        KeyStore keyStore = KeyStore.getInstance(ANDROID_KEY_STORE);
        keyStore.load(null);
        KeyStore.Entry entry = keyStore.getEntry(KEY_ALIAS, null);
        return entry instanceof KeyStore.SecretKeyEntry
                ? ((KeyStore.SecretKeyEntry) entry).getSecretKey() : null;
    }
}
