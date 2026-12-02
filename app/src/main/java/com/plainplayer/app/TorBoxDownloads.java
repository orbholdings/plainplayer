package com.plainplayer.app;

import android.app.DownloadManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.os.Environment;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/** Tracks TorBox downloads stored in PlainPlayer's private external downloads folder. */
final class TorBoxDownloads {
    private static final String PREFS = "plainplayer_torbox_downloads";
    private static final String PREF_RECORDS = "records";
    private static final String DIRECTORY_NAME = "TorBox";

    static final class DownloadRecord {
        final long downloadId;
        final String path;
        final String name;
        final String mimeType;
        final long expectedBytes;
        final long createdAt;
        final int status;
        final long downloadedBytes;
        final long totalBytes;

        DownloadRecord(
                long downloadId,
                String path,
                String name,
                String mimeType,
                long expectedBytes,
                long createdAt,
                int status,
                long downloadedBytes,
                long totalBytes) {
            this.downloadId = downloadId;
            this.path = path;
            this.name = name;
            this.mimeType = mimeType;
            this.expectedBytes = expectedBytes;
            this.createdAt = createdAt;
            this.status = status;
            this.downloadedBytes = downloadedBytes;
            this.totalBytes = totalBytes;
        }

        boolean isComplete() {
            return status == DownloadManager.STATUS_SUCCESSFUL
                    && new File(path).isFile();
        }
    }

    private TorBoxDownloads() {
    }

    static synchronized DownloadRecord enqueue(
            Context context,
            String downloadUrl,
            TorBoxClient.MediaFile mediaFile) throws IOException {
        File root = downloadRoot(context);
        if (!root.exists() && !root.mkdirs()) {
            throw new IOException("Could not create the offline download folder.");
        }

        File destination = uniqueDestination(root, safeFilename(mediaFile.name));
        DownloadManager.Request request = new DownloadManager.Request(Uri.parse(downloadUrl));
        request.setTitle(mediaFile.name);
        request.setDescription("Saving from TorBox for offline playback");
        request.setMimeType(mediaFile.mimeType);
        boolean wifiOnly = new PlayerPreferences(context).wifiOnlyDownloads();
        if (wifiOnly) {
            request.setAllowedNetworkTypes(DownloadManager.Request.NETWORK_WIFI);
        }
        request.setAllowedOverMetered(!wifiOnly);
        request.setAllowedOverRoaming(false);
        request.setNotificationVisibility(
                DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
        request.setDestinationInExternalFilesDir(
                context,
                Environment.DIRECTORY_DOWNLOADS,
                DIRECTORY_NAME + File.separator + destination.getName());

        DownloadManager manager = (DownloadManager) context.getSystemService(
                Context.DOWNLOAD_SERVICE);
        if (manager == null) {
            throw new IOException("Android's download service is unavailable.");
        }

        long downloadId;
        try {
            downloadId = manager.enqueue(request);
        } catch (RuntimeException error) {
            throw new IOException("Android could not start this download.", error);
        }

        DownloadRecord record = new DownloadRecord(
                downloadId,
                destination.getAbsolutePath(),
                mediaFile.name,
                mediaFile.mimeType,
                mediaFile.sizeBytes,
                System.currentTimeMillis(),
                DownloadManager.STATUS_PENDING,
                0L,
                mediaFile.sizeBytes);
        List<DownloadRecord> records = loadStored(context);
        records.add(record);
        if (!saveStored(context, records)) {
            manager.remove(downloadId);
            throw new IOException("Android could not remember this download.");
        }
        return record;
    }

    static synchronized List<DownloadRecord> list(Context context) {
        List<DownloadRecord> stored = loadStored(context);
        List<DownloadRecord> current = new ArrayList<>();
        DownloadManager manager = (DownloadManager) context.getSystemService(
                Context.DOWNLOAD_SERVICE);

        for (DownloadRecord record : stored) {
            File file = safeRecordFile(context, record.path);
            if (file == null) {
                continue;
            }

            int status = record.status;
            long downloaded = file.isFile() ? file.length() : record.downloadedBytes;
            long total = record.totalBytes > 0L ? record.totalBytes : record.expectedBytes;
            boolean found = false;
            Cursor cursor = null;
            try {
                if (manager != null) {
                    cursor = manager.query(new DownloadManager.Query()
                            .setFilterById(record.downloadId));
                }
                if (cursor != null && cursor.moveToFirst()) {
                    found = true;
                    status = cursor.getInt(cursor.getColumnIndexOrThrow(
                            DownloadManager.COLUMN_STATUS));
                    downloaded = Math.max(0L, cursor.getLong(cursor.getColumnIndexOrThrow(
                            DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)));
                    total = cursor.getLong(cursor.getColumnIndexOrThrow(
                            DownloadManager.COLUMN_TOTAL_SIZE_BYTES));
                }
            } catch (RuntimeException ignored) {
                // Preserve the last known state when the system download row is unavailable.
            } finally {
                if (cursor != null) {
                    cursor.close();
                }
            }

            if (!found && file.isFile() && file.length() > 0L) {
                status = DownloadManager.STATUS_SUCCESSFUL;
                downloaded = file.length();
                total = file.length();
            } else if (!found && !file.exists()
                    && status != DownloadManager.STATUS_FAILED) {
                status = DownloadManager.STATUS_FAILED;
            }

            current.add(new DownloadRecord(
                    record.downloadId,
                    file.getAbsolutePath(),
                    record.name,
                    record.mimeType,
                    record.expectedBytes,
                    record.createdAt,
                    status,
                    downloaded,
                    total));
        }

        Collections.sort(current, new Comparator<DownloadRecord>() {
            @Override
            public int compare(DownloadRecord left, DownloadRecord right) {
                return Long.compare(right.createdAt, left.createdAt);
            }
        });
        saveStored(context, current);
        return current;
    }

    static synchronized void remove(Context context, DownloadRecord record) {
        DownloadManager manager = (DownloadManager) context.getSystemService(
                Context.DOWNLOAD_SERVICE);
        if (manager != null) {
            try {
                manager.remove(record.downloadId);
            } catch (RuntimeException ignored) {
                // Continue by removing PlainPlayer's local record and file.
            }
        }

        File file = safeRecordFile(context, record.path);
        if (file != null && file.exists()) {
            file.delete();
        }

        List<DownloadRecord> remaining = loadStored(context);
        for (int index = remaining.size() - 1; index >= 0; index--) {
            if (remaining.get(index).downloadId == record.downloadId) {
                remaining.remove(index);
            }
        }
        saveStored(context, remaining);
    }

    static synchronized void removeByPath(Context context, String path) {
        if (path == null || path.trim().isEmpty()) {
            return;
        }
        for (DownloadRecord record : new ArrayList<>(loadStored(context))) {
            if (path.equals(record.path)) {
                remove(context, record);
                return;
            }
        }
    }

    static synchronized boolean contains(Context context, TorBoxClient.MediaFile mediaFile) {
        if (mediaFile == null) {
            return false;
        }
        for (DownloadRecord record : loadStored(context)) {
            if (record.name.equals(mediaFile.name)
                    && (mediaFile.sizeBytes <= 0L
                    || record.expectedBytes <= 0L
                    || record.expectedBytes == mediaFile.sizeBytes)) {
                return true;
            }
        }
        return false;
    }

    static boolean isOwnedPath(Context context, String path) {
        return safeRecordFile(context, path) != null;
    }

    private static List<DownloadRecord> loadStored(Context context) {
        SharedPreferences preferences = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String value = preferences.getString(PREF_RECORDS, "[]");
        List<DownloadRecord> records = new ArrayList<>();
        try {
            JSONArray array = new JSONArray(value);
            for (int index = 0; index < array.length(); index++) {
                JSONObject object = array.optJSONObject(index);
                if (object == null) {
                    continue;
                }
                records.add(new DownloadRecord(
                        object.optLong("downloadId", -1L),
                        object.optString("path", ""),
                        object.optString("name", "Saved TorBox media"),
                        object.optString("mimeType", "application/octet-stream"),
                        Math.max(0L, object.optLong("expectedBytes", 0L)),
                        Math.max(0L, object.optLong("createdAt", 0L)),
                        object.optInt("status", DownloadManager.STATUS_PENDING),
                        Math.max(0L, object.optLong("downloadedBytes", 0L)),
                        Math.max(0L, object.optLong("totalBytes", 0L))));
            }
        } catch (JSONException ignored) {
            // A damaged record list is treated as empty; media files remain untouched.
        }
        return records;
    }

    private static boolean saveStored(Context context, List<DownloadRecord> records) {
        JSONArray array = new JSONArray();
        for (DownloadRecord record : records) {
            try {
                JSONObject object = new JSONObject();
                object.put("downloadId", record.downloadId);
                object.put("path", record.path);
                object.put("name", record.name);
                object.put("mimeType", record.mimeType);
                object.put("expectedBytes", record.expectedBytes);
                object.put("createdAt", record.createdAt);
                object.put("status", record.status);
                object.put("downloadedBytes", record.downloadedBytes);
                object.put("totalBytes", record.totalBytes);
                array.put(object);
            } catch (JSONException ignored) {
                // Primitive values above are always JSON-compatible.
            }
        }
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit()
                .putString(PREF_RECORDS, array.toString())
                .commit();
    }

    private static File downloadRoot(Context context) throws IOException {
        File external = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
        if (external == null) {
            throw new IOException("External app storage is unavailable.");
        }
        return new File(external, DIRECTORY_NAME).getCanonicalFile();
    }

    private static File safeRecordFile(Context context, String path) {
        if (path == null || path.trim().isEmpty()) {
            return null;
        }
        try {
            File root = downloadRoot(context);
            File candidate = new File(path).getCanonicalFile();
            String rootPrefix = root.getPath() + File.separator;
            return candidate.getPath().startsWith(rootPrefix) ? candidate : null;
        } catch (IOException error) {
            return null;
        }
    }

    private static File uniqueDestination(File root, String filename) throws IOException {
        File candidate = new File(root, filename).getCanonicalFile();
        String rootPrefix = root.getCanonicalPath() + File.separator;
        if (!candidate.getPath().startsWith(rootPrefix)) {
            throw new IOException("The download filename is invalid.");
        }
        if (!candidate.exists()) {
            return candidate;
        }

        int dot = filename.lastIndexOf('.');
        String stem = dot > 0 ? filename.substring(0, dot) : filename;
        String extension = dot > 0 ? filename.substring(dot) : "";
        for (int suffix = 2; suffix < 10_000; suffix++) {
            candidate = new File(root, stem + " (" + suffix + ")" + extension)
                    .getCanonicalFile();
            if (!candidate.exists()) {
                return candidate;
            }
        }
        throw new IOException("Too many files already use this download name.");
    }

    private static String safeFilename(String name) {
        String cleaned = name == null ? "TorBox media" : name;
        cleaned = cleaned.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "_").trim();
        while (cleaned.startsWith(".")) {
            cleaned = cleaned.substring(1);
        }
        if (cleaned.isEmpty()) {
            cleaned = "TorBox media";
        }
        if (cleaned.length() > 180) {
            int dot = cleaned.lastIndexOf('.');
            String extension = dot > 0 && cleaned.length() - dot <= 12
                    ? cleaned.substring(dot)
                    : "";
            cleaned = cleaned.substring(0, Math.max(1, 180 - extension.length())) + extension;
        }
        return cleaned;
    }
}
