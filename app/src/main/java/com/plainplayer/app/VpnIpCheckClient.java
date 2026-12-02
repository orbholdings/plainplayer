package com.plainplayer.app;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/** On-demand public-IP lookup made by PlainPlayer's own network connection. */
final class VpnIpCheckClient {
    private static final String[] ENDPOINTS = {
            "https://api64.ipify.org?format=json",
            "https://api.ipify.org?format=json"
    };
    private static final int MAX_RESPONSE_BYTES = 2048;
    private static final int TIMEOUT_MS = 8000;

    interface ConnectionFactory {
        HttpURLConnection open(String endpoint) throws IOException;
    }

    static final class Result {
        final String ip;
        final String comparisonKey;

        Result(String ip, String comparisonKey) {
            this.ip = ip;
            this.comparisonKey = comparisonKey;
        }
    }

    private final ConnectionFactory connections;

    VpnIpCheckClient() {
        this(endpoint -> (HttpURLConnection) new URL(endpoint).openConnection());
    }

    VpnIpCheckClient(ConnectionFactory connections) {
        this.connections = connections;
    }

    Result fetchPublicIp() throws IOException {
        IOException last = null;
        for (String endpoint : ENDPOINTS) {
            try {
                return fetch(endpoint);
            } catch (IOException error) {
                last = error;
            }
        }
        throw last == null ? new IOException("The IP check service did not respond.") : last;
    }

    private Result fetch(String endpoint) throws IOException {
        HttpURLConnection connection = null;
        try {
            connection = connections.open(endpoint);
            connection.setConnectTimeout(TIMEOUT_MS);
            connection.setReadTimeout(TIMEOUT_MS);
            connection.setUseCaches(false);
            connection.setInstanceFollowRedirects(false);
            connection.setRequestMethod("GET");
            connection.setRequestProperty("Accept", "application/json");
            connection.setRequestProperty("Cache-Control", "no-store");
            connection.setRequestProperty("User-Agent", "PlainPlayer/3.2.7 Android");
            int status = connection.getResponseCode();
            if (status != HttpURLConnection.HTTP_OK) {
                throw new IOException("IP check failed (HTTP " + status + ").");
            }
            try (InputStream input = connection.getInputStream()) {
                return parseResponse(readLimited(input));
            }
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    static Result parseResponse(String body) throws IOException {
        try {
            String value = new JSONObject(body).optString("ip", "").trim();
            if (value.isEmpty()) throw new IOException("The IP check returned no address.");
            return new Result(value, comparisonKey(value));
        } catch (JSONException error) {
            throw new IOException("The IP check returned an unreadable response.", error);
        }
    }

    static String comparisonKey(String value) throws IOException {
        String input = value == null ? "" : value.trim();
        if (input.indexOf(':') < 0) {
            String[] parts = input.split("\\.", -1);
            if (parts.length != 4) throw invalidAddress();
            StringBuilder key = new StringBuilder("4:");
            for (int i = 0; i < parts.length; i++) {
                if (parts[i].isEmpty() || !parts[i].matches("[0-9]{1,3}")) throw invalidAddress();
                int octet;
                try {
                    octet = Integer.parseInt(parts[i]);
                } catch (NumberFormatException error) {
                    throw invalidAddress();
                }
                if (octet < 0 || octet > 255) throw invalidAddress();
                if (i > 0) key.append('.');
                key.append(octet);
            }
            return key.toString();
        }
        if (!input.matches("[0-9a-fA-F:.]+")) throw invalidAddress();
        try {
            byte[] bytes = InetAddress.getByName(input).getAddress();
            if (bytes.length != 16 && bytes.length != 4) throw invalidAddress();
            StringBuilder key = new StringBuilder(bytes.length == 16 ? "6:" : "4:");
            for (byte item : bytes) key.append(String.format(Locale.ROOT, "%02x", item & 0xff));
            return key.toString();
        } catch (Exception error) {
            throw invalidAddress();
        }
    }

    private static String readLimited(InputStream input) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        byte[] buffer = new byte[512];
        int count;
        while ((count = input.read(buffer)) != -1) {
            if (output.size() + count > MAX_RESPONSE_BYTES) {
                throw new IOException("The IP check response was too large.");
            }
            output.write(buffer, 0, count);
        }
        return new String(output.toByteArray(), StandardCharsets.UTF_8);
    }

    private static IOException invalidAddress() {
        return new IOException("The IP check returned an invalid address.");
    }
}
