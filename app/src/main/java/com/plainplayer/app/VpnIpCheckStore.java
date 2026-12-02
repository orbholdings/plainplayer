package com.plainplayer.app;

import android.content.Context;
import android.content.SharedPreferences;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Locale;

/** Device-local direct-IP fingerprint used only to compare an on-demand VPN test. */
final class VpnIpCheckStore {
    static final String PREFS = "plainplayer_vpn_ip_check";
    private static final String PREF_DIRECT_FINGERPRINT = "direct_ip_fingerprint";
    private final SharedPreferences preferences;

    VpnIpCheckStore(Context context) {
        preferences = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    boolean hasDirectBaseline() {
        return !preferences.getString(PREF_DIRECT_FINGERPRINT, "").isEmpty();
    }

    void saveDirect(VpnIpCheckClient.Result result) {
        preferences.edit().putString(
                PREF_DIRECT_FINGERPRINT, fingerprint(result.comparisonKey)).apply();
    }

    boolean matchesDirect(VpnIpCheckClient.Result result) {
        String saved = preferences.getString(PREF_DIRECT_FINGERPRINT, "");
        return !saved.isEmpty() && MessageDigest.isEqual(
                saved.getBytes(StandardCharsets.US_ASCII),
                fingerprint(result.comparisonKey).getBytes(StandardCharsets.US_ASCII));
    }

    private static String fingerprint(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(
                    ("PlainPlayer direct IP v1\n" + value).getBytes(StandardCharsets.UTF_8));
            StringBuilder output = new StringBuilder(digest.length * 2);
            for (byte item : digest) output.append(String.format(Locale.ROOT, "%02x", item & 0xff));
            return output.toString();
        } catch (Exception error) {
            throw new IllegalStateException("Android cannot create an IP comparison fingerprint.", error);
        }
    }
}
