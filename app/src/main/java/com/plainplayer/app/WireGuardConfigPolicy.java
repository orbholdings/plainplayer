package com.plainplayer.app;

import com.wireguard.config.Config;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/** Validates imported WireGuard files and locks the tunnel to PlainPlayer only. */
final class WireGuardConfigPolicy {
    static final int MAX_CONFIG_BYTES = 64 * 1024;

    private WireGuardConfigPolicy() {
    }

    static Config parse(String raw, String packageName) throws Exception {
        String prepared = apply(raw, packageName);
        Config config = Config.parse(new ByteArrayInputStream(
                prepared.getBytes(StandardCharsets.UTF_8)));
        if (config.getPeers().isEmpty()) {
            throw new IllegalArgumentException("The WireGuard configuration has no peer.");
        }
        if (config.getInterface().getIncludedApplications().size() != 1
                || !config.getInterface().getIncludedApplications().contains(packageName)
                || !config.getInterface().getExcludedApplications().isEmpty()) {
            throw new IllegalStateException(
                    "PlainPlayer refused to start a VPN without its app-only allow-list.");
        }
        return config;
    }

    static String apply(String raw, String packageName) {
        if (raw == null || raw.trim().isEmpty()) {
            throw new IllegalArgumentException("The WireGuard configuration is empty.");
        }
        byte[] utf8 = raw.getBytes(StandardCharsets.UTF_8);
        if (utf8.length > MAX_CONFIG_BYTES) {
            throw new IllegalArgumentException("The WireGuard configuration is too large.");
        }
        if (packageName == null || !packageName.matches("[A-Za-z0-9_.]+")) {
            throw new IllegalArgumentException("PlainPlayer could not apply app-only routing.");
        }

        String normalised = raw.charAt(0) == '\ufeff' ? raw.substring(1) : raw;
        normalised = normalised.replace("\r\n", "\n").replace('\r', '\n');
        String[] lines = normalised.split("\n", -1);
        StringBuilder output = new StringBuilder(normalised.length() + 64);
        boolean insideInterface = false;
        boolean insertedApp = false;
        boolean sawInterface = false;

        for (String line : lines) {
            String withoutComment = line;
            int comment = withoutComment.indexOf('#');
            if (comment >= 0) {
                withoutComment = withoutComment.substring(0, comment);
            }
            String trimmed = withoutComment.trim();
            if (trimmed.startsWith("[") && trimmed.endsWith("]")) {
                insideInterface = "[interface]".equals(trimmed.toLowerCase(Locale.ROOT));
                if (insideInterface) {
                    sawInterface = true;
                }
                appendLine(output, line);
                if (insideInterface && !insertedApp) {
                    appendLine(output, "IncludedApplications = " + packageName);
                    insertedApp = true;
                }
                continue;
            }
            if (insideInterface) {
                int equals = trimmed.indexOf('=');
                String key = equals < 0 ? trimmed : trimmed.substring(0, equals).trim();
                if ("includedapplications".equalsIgnoreCase(key)
                        || "excludedapplications".equalsIgnoreCase(key)) {
                    continue;
                }
            }
            appendLine(output, line);
        }
        if (!sawInterface) {
            throw new IllegalArgumentException("The file has no [Interface] section.");
        }
        return output.toString();
    }

    private static void appendLine(StringBuilder output, String line) {
        output.append(line).append('\n');
    }
}
