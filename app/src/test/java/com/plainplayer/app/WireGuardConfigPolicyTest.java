package com.plainplayer.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.wireguard.config.Config;

import org.junit.Test;

import java.util.Collections;

public final class WireGuardConfigPolicyTest {
    private static final String SAMPLE = "# Proton VPN\n"
            + "[Interface]\n"
            + "PrivateKey = AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=\n"
            + "Address = 10.2.0.2/32\n"
            + "IncludedApplications = old.app\n"
            + "ExcludedApplications = other.app\n\n"
            + "[Peer]\n"
            + "PublicKey = AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=\n"
            + "AllowedIPs = 0.0.0.0/0, ::/0\n"
            + "Endpoint = node.example:51820\n";

    @Test
    public void appOnlyReplacesImportedApplicationRules() {
        String output = WireGuardConfigPolicy.apply(
                SAMPLE, "com.plainplayer.app");

        assertTrue(output.contains(
                "[Interface]\nIncludedApplications = com.plainplayer.app\n"));
        assertFalse(output.contains("old.app"));
        assertFalse(output.contains("ExcludedApplications"));
        assertTrue(output.contains("AllowedIPs = 0.0.0.0/0, ::/0"));
    }

    @Test
    public void parsedConfigHasExactlyOneAllowedApplication() throws Exception {
        Config config = WireGuardConfigPolicy.parse(SAMPLE, "com.plainplayer.app");

        assertEquals(Collections.singleton("com.plainplayer.app"),
                config.getInterface().getIncludedApplications());
        assertTrue(config.getInterface().getExcludedApplications().isEmpty());
    }

    @Test(expected = IllegalArgumentException.class)
    public void missingInterfaceIsRejectedBeforeImport() {
        WireGuardConfigPolicy.apply(
                "[Peer]\nAllowedIPs = 0.0.0.0/0\n",
                "com.plainplayer.app");
    }
}
