package com.plainplayer.app;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Small OpenSubtitles REST client. It never logs or persists the consumer key. */
final class OpenSubtitlesClient {
    private static final String API = "https://api.opensubtitles.com/api/v1";
    private static final String USER_AGENT = "PlainPlayer v3.3.1";
    private static final int MAX_RESPONSE_BYTES = 2 * 1024 * 1024;

    static final class SubtitleResult {
        final int fileId;
        final String language;
        final String release;
        final String fileName;
        final int downloads;
        final boolean hearingImpaired;

        SubtitleResult(
                int fileId,
                String language,
                String release,
                String fileName,
                int downloads,
                boolean hearingImpaired) {
            this.fileId = fileId;
            this.language = language;
            this.release = release;
            this.fileName = fileName;
            this.downloads = downloads;
            this.hearingImpaired = hearingImpaired;
        }

        String label() {
            return language.toUpperCase(Locale.ROOT) + "  •  "
                    + (release == null ? fileName : release)
                    + (hearingImpaired ? "  •  SDH" : "")
                    + (downloads > 0 ? "  •  " + downloads + " downloads" : "");
        }
    }

    List<SubtitleResult> search(
            String apiKey,
            String query,
            String imdbId,
            int season,
            int episode,
            List<String> languages) throws Exception {
        StringBuilder endpoint = new StringBuilder(API).append("/subtitles?");
        append(endpoint, "hearing_impaired", "include");
        append(endpoint, "languages", joinLanguages(languages));
        if (imdbId != null && imdbId.matches("tt[0-9]{5,12}")) {
            String numericId = imdbId.substring(2).replaceFirst("^0+(?!$)", "");
            append(endpoint, season >= 0 ? "parent_imdb_id" : "imdb_id", numericId);
        }
        if (season >= 0) {
            append(endpoint, "season_number", String.valueOf(season));
        }
        if (episode > 0) {
            append(endpoint, "episode_number", String.valueOf(episode));
        }
        if ((imdbId == null || !imdbId.matches("tt[0-9]{5,12}")) && query != null && !query.trim().isEmpty()) {
            append(endpoint, "query", query.trim());
        }
        JSONObject response = requestJson(endpoint.toString(), "GET", apiKey, null);
        JSONArray data = response.optJSONArray("data");
        List<SubtitleResult> results = new ArrayList<>();
        if (data == null) {
            return results;
        }
        for (int index = 0; index < data.length() && results.size() < 20; index++) {
            JSONObject attributes = data.optJSONObject(index) == null ? null
                    : data.optJSONObject(index).optJSONObject("attributes");
            JSONArray files = attributes == null ? null : attributes.optJSONArray("files");
            JSONObject file = files == null ? null : files.optJSONObject(0);
            int fileId = file == null ? 0 : file.optInt("file_id", 0);
            if (fileId <= 0) {
                continue;
            }
            results.add(new SubtitleResult(
                    fileId,
                    attributes.optString("language", "und"),
                    attributes.optString("release", null),
                    file.optString("file_name", "subtitle.srt"),
                    attributes.optInt("download_count", 0),
                    attributes.optBoolean("hearing_impaired", false)));
        }
        return results;
    }

    File download(
            Context context,
            String apiKey,
            SubtitleResult result,
            float timeShiftSeconds) throws Exception {
        JSONObject body = new JSONObject().put("file_id", result.fileId);
        if (Math.abs(timeShiftSeconds) >= 0.01f) {
            body.put("timeshift", timeShiftSeconds);
        }
        JSONObject response = requestJson(
                API + "/download", "POST", apiKey, body.toString());
        String link = response.optString("link", "");
        if (!link.startsWith("https://")) {
            throw new Exception(response.optString(
                    "message", "OpenSubtitles did not return a download link."));
        }
        File directory = new File(context.getCacheDir(), "online_subtitles");
        if (!directory.exists() && !directory.mkdirs()) {
            throw new Exception("PlainPlayer could not create its subtitle cache.");
        }
        String fileName = safeFilename(response.optString("file_name", result.fileName));
        File destination = new File(directory, System.currentTimeMillis() + "-" + fileName);
        downloadFile(link, destination);
        return destination;
    }

    private static JSONObject requestJson(
            String endpoint,
            String method,
            String apiKey,
            String body) throws Exception {
        HttpURLConnection connection = (HttpURLConnection) new URL(endpoint).openConnection();
        connection.setConnectTimeout(15_000);
        connection.setReadTimeout(25_000);
        connection.setRequestMethod(method);
        connection.setRequestProperty("Api-Key", apiKey);
        connection.setRequestProperty("User-Agent", USER_AGENT);
        connection.setRequestProperty("Accept", "application/json");
        connection.setInstanceFollowRedirects(true);
        if (body != null) {
            byte[] payload = body.getBytes(StandardCharsets.UTF_8);
            connection.setDoOutput(true);
            connection.setRequestProperty("Content-Type", "application/json");
            connection.setFixedLengthStreamingMode(payload.length);
            try (OutputStream output = connection.getOutputStream()) {
                output.write(payload);
            }
        }
        int status = connection.getResponseCode();
        InputStream stream = status >= 200 && status < 300
                ? connection.getInputStream() : connection.getErrorStream();
        String text = readUtf8(stream, MAX_RESPONSE_BYTES);
        connection.disconnect();
        JSONObject response = text.isEmpty() ? new JSONObject() : new JSONObject(text);
        if (status < 200 || status >= 300) {
            String message = response.optString("message", "OpenSubtitles request failed.");
            throw new Exception(message + " (HTTP " + status + ")");
        }
        return response;
    }

    private static void downloadFile(String endpoint, File destination) throws Exception {
        HttpURLConnection connection = (HttpURLConnection) new URL(endpoint).openConnection();
        connection.setConnectTimeout(15_000);
        connection.setReadTimeout(30_000);
        connection.setRequestProperty("User-Agent", USER_AGENT);
        connection.setInstanceFollowRedirects(true);
        int status = connection.getResponseCode();
        if (status < 200 || status >= 300) {
            connection.disconnect();
            throw new Exception("Subtitle download failed (HTTP " + status + ").");
        }
        try (InputStream input = new BufferedInputStream(connection.getInputStream());
                FileOutputStream output = new FileOutputStream(destination)) {
            byte[] buffer = new byte[16 * 1024];
            int total = 0;
            int count;
            while ((count = input.read(buffer)) >= 0) {
                total += count;
                if (total > 8 * 1024 * 1024) {
                    throw new Exception("The subtitle file was unexpectedly large.");
                }
                output.write(buffer, 0, count);
            }
        } finally {
            connection.disconnect();
        }
    }

    private static String readUtf8(InputStream input, int maximum) throws Exception {
        if (input == null) {
            return "";
        }
        try (InputStream stream = input; ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            int count;
            int total = 0;
            while ((count = stream.read(buffer)) >= 0) {
                total += count;
                if (total > maximum) {
                    throw new Exception("OpenSubtitles returned too much data.");
                }
                output.write(buffer, 0, count);
            }
            return new String(output.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    private static void append(StringBuilder endpoint, String key, String value) throws Exception {
        if (value == null || value.isEmpty()) {
            return;
        }
        if (endpoint.charAt(endpoint.length() - 1) != '?') {
            endpoint.append('&');
        }
        endpoint.append(URLEncoder.encode(key, "UTF-8"))
                .append('=')
                .append(URLEncoder.encode(value, "UTF-8"));
    }

    private static String joinLanguages(List<String> languages) {
        StringBuilder output = new StringBuilder();
        if (languages != null) {
            for (String language : languages) {
                if (output.length() > 0) {
                    output.append(',');
                }
                output.append(language);
            }
        }
        return output.length() == 0 ? "en" : output.toString();
    }

    private static String safeFilename(String value) {
        String name = value == null ? "subtitle.srt" : value.trim();
        name = name.replaceAll("[^A-Za-z0-9._ -]", "_");
        if (name.isEmpty()) {
            name = "subtitle.srt";
        }
        return name.length() > 100 ? name.substring(name.length() - 100) : name;
    }
}
