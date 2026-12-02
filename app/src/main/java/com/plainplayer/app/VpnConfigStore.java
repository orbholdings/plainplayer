package com.plainplayer.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.util.Arrays;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/** Device-owned VPN preferences. The imported private key is encrypted with Android Keystore. */
final class VpnConfigStore {
    private static final String PREFS = "plainplayer_vpn_credentials";
    private static final String PREF_NAME = "config_name";
    private static final String PREF_CIPHERTEXT = "config_ciphertext";
    private static final String PREF_IV = "config_iv";
    private static final String PREF_AUTO_CONNECT = "auto_connect_torbox";
    private static final String PREF_PROTECT = "protect_on_drop";
    private static final String KEY_ALIAS = "plainplayer_wireguard_config_v1";
    private static final String ANDROID_KEY_STORE = "AndroidKeyStore";
    private static final String TRANSFORMATION = "AES/GCM/NoPadding";

    private final SharedPreferences preferences;

    VpnConfigStore(Context context) {
        preferences = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    boolean hasConfig() {
        return preferences.contains(PREF_CIPHERTEXT) && preferences.contains(PREF_IV);
    }

    String configName() {
        String value = preferences.getString(PREF_NAME, "WireGuard");
        return value == null || value.trim().isEmpty() ? "WireGuard" : value;
    }

    void save(String rawConfig, String displayName, String packageName) throws Exception {
        // Validate the mandatory app-only route before accepting private key material.
        WireGuardConfigPolicy.parse(rawConfig, packageName);
        byte[] plaintext = rawConfig.getBytes(StandardCharsets.UTF_8);
        try {
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey());
            byte[] ciphertext = cipher.doFinal(plaintext);
            String name = cleanName(displayName);
            boolean saved = preferences.edit()
                    .putString(PREF_NAME, name)
                    .putString(PREF_CIPHERTEXT,
                            Base64.encodeToString(ciphertext, Base64.NO_WRAP))
                    .putString(PREF_IV,
                            Base64.encodeToString(cipher.getIV(), Base64.NO_WRAP))
                    .putBoolean(PREF_AUTO_CONNECT, true)
                    .putBoolean(PREF_PROTECT, true)
                    .commit();
            Arrays.fill(ciphertext, (byte) 0);
            if (!saved) {
                throw new IllegalStateException("Android could not save the encrypted VPN configuration.");
            }
        } finally {
            Arrays.fill(plaintext, (byte) 0);
        }
    }

    String loadConfig() throws Exception {
        String ciphertextValue = preferences.getString(PREF_CIPHERTEXT, null);
        String ivValue = preferences.getString(PREF_IV, null);
        if (ciphertextValue == null || ivValue == null) {
            return null;
        }
        byte[] plaintext = null;
        try {
            SecretKey key = getExistingKey();
            if (key == null) {
                throw new IllegalStateException("The Android encryption key is unavailable.");
            }
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.DECRYPT_MODE, key,
                    new GCMParameterSpec(128, Base64.decode(ivValue, Base64.NO_WRAP)));
            plaintext = cipher.doFinal(Base64.decode(ciphertextValue, Base64.NO_WRAP));
            return new String(plaintext, StandardCharsets.UTF_8);
        } catch (Exception error) {
            removeEncryptedConfig();
            throw new IllegalStateException(
                    "Android could not unlock the saved VPN configuration. Import it again.", error);
        } finally {
            if (plaintext != null) {
                Arrays.fill(plaintext, (byte) 0);
            }
        }
    }

    boolean autoConnectForTorBox() {
        return preferences.getBoolean(PREF_AUTO_CONNECT, true);
    }

    void setAutoConnectForTorBox(boolean value) {
        preferences.edit().putBoolean(PREF_AUTO_CONNECT, value).apply();
    }

    boolean protectOnDrop() {
        return preferences.getBoolean(PREF_PROTECT, true);
    }

    void setProtectOnDrop(boolean value) {
        preferences.edit().putBoolean(PREF_PROTECT, value).apply();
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
            // Removing the ciphertext is sufficient if Keystore is temporarily unavailable.
        }
    }

    private void removeEncryptedConfig() {
        preferences.edit()
                .remove(PREF_NAME)
                .remove(PREF_CIPHERTEXT)
                .remove(PREF_IV)
                .commit();
    }

    private static String cleanName(String value) {
        String name = value == null ? "WireGuard" : value.trim();
        name = name.replaceAll("[\\r\\n\\t]", " ").replaceAll("\\s{2,}", " ");
        if (name.toLowerCase(java.util.Locale.ROOT).endsWith(".conf")) {
            name = name.substring(0, name.length() - 5);
        }
        if (name.isEmpty()) {
            return "WireGuard";
        }
        return name.length() > 80 ? name.substring(0, 80) : name;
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
