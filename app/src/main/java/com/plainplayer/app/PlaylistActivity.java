package com.plainplayer.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.media3.common.util.UnstableApi;

import java.io.File;
import java.io.InputStream;
import java.net.URLConnection;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Named title/local/TorBox playlists with D-pad-friendly editing and Media3 queue playback. */
@UnstableApi
public final class PlaylistActivity extends Activity {
    private static final int REQUEST_ADD_LOCAL_MEDIA = 3001;
    private static final int REQUEST_IMPORT_PLAYLIST = 3002;
    private static final int COLOR_BACKGROUND = Color.rgb(11, 15, 18);
    private static final int COLOR_SURFACE = Color.rgb(21, 27, 32);
    private static final int COLOR_SURFACE_RAISED = Color.rgb(29, 37, 43);
    private static final int COLOR_ACCENT = Color.rgb(133, 242, 138);
    private static final int COLOR_TEXT = Color.WHITE;
    private static final int COLOR_MUTED = Color.rgb(154, 166, 173);
    private static final int COLOR_DANGER = Color.rgb(255, 132, 132);

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final TorBoxClient torBoxClient = new TorBoxClient();

    private LinearLayout content;
    private ScrollView contentScroll;
    private TextView headerStatus;
    private String selectedPlaylistId;
    private String pendingLocalPlaylistId;
    private int requestGeneration;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        configureWindow();
        buildInterface();
        render();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (content != null) {
            render();
        }
    }

    @Override
    public void onBackPressed() {
        if (selectedPlaylistId != null) {
            selectedPlaylistId = null;
            render();
            return;
        }
        super.onBackPressed();
    }

    @Override
    protected void onDestroy() {
        requestGeneration++;
        executor.shutdownNow();
        super.onDestroy();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQUEST_IMPORT_PLAYLIST) {
            if (resultCode == RESULT_OK && data != null && data.getData() != null)
                readPlaylistFile(data.getData());
            return;
        }
        if (requestCode != REQUEST_ADD_LOCAL_MEDIA
                || resultCode != RESULT_OK
                || data == null
                || pendingLocalPlaylistId == null) {
            pendingLocalPlaylistId = null;
            return;
        }

        String playlistId = pendingLocalPlaylistId;
        pendingLocalPlaylistId = null;
        List<Uri> uris = new ArrayList<>();
        ClipData clips = data.getClipData();
        if (clips != null) {
            for (int index = 0; index < clips.getItemCount(); index++) {
                Uri uri = clips.getItemAt(index).getUri();
                if (uri != null) {
                    uris.add(uri);
                }
            }
        } else if (data.getData() != null) {
            uris.add(data.getData());
        }

        List<PlainPlaylistStore.Entry> entries = new ArrayList<>();
        for (Uri uri : uris) {
            try {
                getContentResolver().takePersistableUriPermission(
                        uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (SecurityException ignored) {
                // The provider may still grant access for the current app installation.
            }
            LocalMediaDetails details = queryLocalMedia(uri);
            entries.add(PlainPlaylistStore.fromLocal(
                    uri, details.title, details.mimeType, details.sizeBytes));
        }

        int added = PlainPlaylistStore.addEntries(this, playlistId, entries);
        Toast.makeText(this,
                added == 1 ? "Added 1 item." : "Added " + added + " items.",
                Toast.LENGTH_SHORT).show();
        selectedPlaylistId = playlistId;
        render();
    }

    private void configureWindow() {
        Window window = getWindow();
        window.setStatusBarColor(Color.TRANSPARENT);
        window.setNavigationBarColor(COLOR_BACKGROUND);
        if (Build.VERSION.SDK_INT >= 30) {
            window.setDecorFitsSystemWindows(false);
        } else {
            window.getDecorView().setSystemUiVisibility(
                    View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                            | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                            | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        }
        if (Build.VERSION.SDK_INT >= 29) {
            window.setNavigationBarContrastEnforced(false);
        }
    }

    private void buildInterface() {
        final int horizontalPadding = dp(16);
        final int topPadding = dp(7);
        final int bottomPadding = dp(9);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(COLOR_BACKGROUND);
        root.setPadding(horizontalPadding, topPadding, horizontalPadding, bottomPadding);
        root.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override
            public WindowInsets onApplyWindowInsets(View view, WindowInsets insets) {
                view.setPadding(
                        horizontalPadding,
                        topPadding + insets.getSystemWindowInsetTop(),
                        horizontalPadding,
                        bottomPadding + insets.getSystemWindowInsetBottom());
                return insets;
            }
        });

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        root.addView(header, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(60)));

        TextView back = roundButton("‹", "Back");
        back.setTextSize(30f);
        back.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                onBackPressed();
            }
        });
        header.addView(back, new LinearLayout.LayoutParams(dp(42), dp(42)));

        LinearLayout heading = new LinearLayout(this);
        heading.setOrientation(LinearLayout.VERTICAL);
        heading.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams headingParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        headingParams.leftMargin = dp(11);
        header.addView(heading, headingParams);
        heading.addView(label("Playlists", 20f, COLOR_TEXT, true));
        headerStatus = label("PRIVATE  •  ON THIS DEVICE", 10f, COLOR_ACCENT, true);
        headerStatus.setLetterSpacing(0.09f);
        heading.addView(headerStatus);

        TextView create = pillButton("NEW", true);
        create.setContentDescription("Create a new playlist");
        create.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                askForPlaylistName("New playlist", "", new TextValueListener() {
                    @Override
                    public void onValue(String value) {
                        PlainPlaylistStore.Playlist created =
                                PlainPlaylistStore.create(PlaylistActivity.this, value);
                        selectedPlaylistId = created.id;
                        render();
                    }
                });
            }
        });
        header.addView(create, new LinearLayout.LayoutParams(dp(72), dp(38)));

        contentScroll = new ScrollView(this);
        contentScroll.setFillViewport(true);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(0, dp(4), 0, dp(14));
        contentScroll.addView(content, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(contentScroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        setContentView(root);
    }

    private void render() {
        if (content == null) {
            return;
        }
        if (selectedPlaylistId == null) {
            renderPlaylistList();
        } else {
            PlainPlaylistStore.Playlist playlist =
                    PlainPlaylistStore.find(this, selectedPlaylistId);
            if (playlist == null) {
                selectedPlaylistId = null;
                renderPlaylistList();
            } else {
                renderPlaylistDetails(playlist);
            }
        }
    }

    private void renderPlaylistList() {
        content.removeAllViews();
        headerStatus.setText("PRIVATE  •  ON THIS DEVICE");
        List<PlainPlaylistStore.Playlist> playlists = PlainPlaylistStore.load(this);

        TextView summary = label(
                playlists.size() + (playlists.size() == 1 ? " playlist" : " playlists"),
                12f,
                COLOR_MUTED,
                false);
        summary.setPadding(dp(2), dp(2), dp(2), dp(10));
        content.addView(summary);

        TextView importFile = pillButton("IMPORT PLAYLIST", false);
        importFile.setContentDescription("Import a PlainPlayer playlist file");
        importFile.setOnClickListener(view -> {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT)
                    .addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            try { startActivityForResult(intent, REQUEST_IMPORT_PLAYLIST); }
            catch (RuntimeException error) {
                Toast.makeText(this, "No file picker is available.", Toast.LENGTH_LONG).show();
            }
        });
        LinearLayout.LayoutParams importParams = new LinearLayout.LayoutParams(-1, dp(44));
        importParams.bottomMargin = dp(14);
        content.addView(importFile, importParams);

        if (playlists.isEmpty()) {
            LinearLayout empty = card();
            TextView icon = label("♫", 54f, COLOR_ACCENT, true);
            icon.setGravity(Gravity.CENTER);
            empty.addView(icon);
            TextView title = label("No playlists yet", 19f, COLOR_TEXT, true);
            title.setGravity(Gravity.CENTER);
            empty.addView(title);
            TextView detail = label(
                    "Import a playlist, or create one and add files from this device. Use Add to "
                            + "playlist beside a searched title or TorBox file.",
                    13f,
                    COLOR_MUTED,
                    false);
            detail.setGravity(Gravity.CENTER);
            detail.setPadding(dp(8), dp(8), dp(8), dp(6));
            empty.addView(detail);
            content.addView(empty, matchCardParams());
            return;
        }

        for (final PlainPlaylistStore.Playlist playlist : playlists) {
            LinearLayout card = card();
            TextView name = label(playlist.name, 18f, COLOR_TEXT, true);
            name.setMaxLines(2);
            name.setEllipsize(TextUtils.TruncateAt.END);
            card.addView(name);
            TextView count = label(
                    playlist.entries.size()
                            + (playlist.entries.size() == 1 ? " item" : " items"),
                    11f,
                    COLOR_MUTED,
                    false);
            count.setPadding(0, dp(5), 0, dp(10));
            card.addView(count);

            LinearLayout actions = new LinearLayout(this);
            actions.setOrientation(LinearLayout.HORIZONTAL);
            card.addView(actions, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(40)));
            TextView play = pillButton("PLAY ALL", true);
            setButtonEnabled(play, hasPlayableEntry(playlist));
            play.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    playPlaylist(playlist.id, 0);
                }
            });
            actions.addView(play, new LinearLayout.LayoutParams(0, dp(38), 1f));
            TextView open = pillButton("OPEN", false);
            open.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    selectedPlaylistId = playlist.id;
                    render();
                }
            });
            LinearLayout.LayoutParams openParams = new LinearLayout.LayoutParams(0, dp(38), 0.8f);
            openParams.leftMargin = dp(8);
            actions.addView(open, openParams);
            content.addView(card, matchCardParams());
        }
        contentScroll.scrollTo(0, 0);
    }

    private void renderPlaylistDetails(final PlainPlaylistStore.Playlist playlist) {
        content.removeAllViews();
        headerStatus.setText(playlist.entries.size()
                + (playlist.entries.size() == 1 ? " ITEM" : " ITEMS"));

        TextView back = pillButton("‹  ALL PLAYLISTS", false);
        back.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                selectedPlaylistId = null;
                render();
            }
        });
        LinearLayout.LayoutParams backParams = new LinearLayout.LayoutParams(dp(152), dp(40));
        backParams.bottomMargin = dp(10);
        content.addView(back, backParams);

        LinearLayout hero = card();
        TextView name = label(playlist.name, 22f, COLOR_TEXT, true);
        name.setMaxLines(2);
        hero.addView(name);
        TextView filter = label(MediaFilters.description(this), 11f, COLOR_MUTED, false);
        filter.setPadding(0, dp(5), 0, dp(10));
        hero.addView(filter);

        TextView playAll = pillButton("PLAY ALL", true);
        setButtonEnabled(playAll, hasPlayableEntry(playlist));
        playAll.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                playPlaylist(playlist.id, 0);
            }
        });
        hero.addView(playAll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(42)));

        LinearLayout editActions = new LinearLayout(this);
        editActions.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams editParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(42));
        editParams.topMargin = dp(8);
        hero.addView(editActions, editParams);

        TextView addLocal = pillButton("ADD LOCAL FILES", false);
        addLocal.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                chooseLocalFiles(playlist.id);
            }
        });
        editActions.addView(addLocal, new LinearLayout.LayoutParams(0, dp(40), 1.25f));

        TextView rename = pillButton("RENAME", false);
        rename.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                askForPlaylistName("Rename playlist", playlist.name, new TextValueListener() {
                    @Override
                    public void onValue(String value) {
                        PlainPlaylistStore.rename(PlaylistActivity.this, playlist.id, value);
                        render();
                    }
                });
            }
        });
        LinearLayout.LayoutParams renameParams = new LinearLayout.LayoutParams(0, dp(40), 0.8f);
        renameParams.leftMargin = dp(8);
        editActions.addView(rename, renameParams);
        content.addView(hero, matchCardParams());

        TextView delete = label("DELETE PLAYLIST", 11f, COLOR_DANGER, true);
        delete.setGravity(Gravity.CENTER);
        delete.setClickable(true);
        delete.setFocusable(true);
        DeviceUi.addRemoteFocusStyle(delete);
        delete.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                confirmDeletePlaylist(playlist);
            }
        });
        LinearLayout.LayoutParams deleteParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(46));
        deleteParams.bottomMargin = dp(8);
        content.addView(delete, deleteParams);

        if (playlist.entries.isEmpty()) {
            TextView empty = label(
                    "This playlist is empty. Add local files above, or add a searched title "
                            + "or playable file from TorBox.",
                    13f,
                    COLOR_MUTED,
                    false);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(dp(14), dp(30), dp(14), dp(20));
            content.addView(empty);
            return;
        }

        for (int index = 0; index < playlist.entries.size(); index++) {
            content.addView(entryCard(playlist, playlist.entries.get(index), index),
                    matchCardParams());
        }
        contentScroll.scrollTo(0, 0);
    }

    private View entryCard(
            final PlainPlaylistStore.Playlist playlist,
            final PlainPlaylistStore.Entry entry,
            final int index) {
        LinearLayout card = card();
        final boolean discovery = entry.isDiscovery();
        boolean allowed = discovery || entryAllowed(entry);
        TextView order = label(String.format(Locale.getDefault(), "ITEM %02d", index + 1),
                10f, allowed ? COLOR_ACCENT : COLOR_DANGER, true);
        order.setLetterSpacing(0.08f);
        card.addView(order);
        TextView title = label(entry.displayTitle(), 15f, COLOR_TEXT, true);
        title.setMaxLines(2);
        title.setEllipsize(TextUtils.TruncateAt.END);
        title.setPadding(0, dp(4), 0, 0);
        card.addView(title);

        String details;
        if (discovery) {
            StringBuilder titleDetails = new StringBuilder("DISCOVERY  •  ")
                    .append("series".equals(entry.mediaType) ? "SERIES" : "MOVIE");
            if (entry.season >= 1) titleDetails.append("  •  SEASON ").append(entry.season);
            if (!TextUtils.isEmpty(entry.year)) {
                titleDetails.append("  •  ").append(entry.year);
            }
            if (!TextUtils.isEmpty(entry.imdbId)) {
                titleDetails.append("  •  IMDb ").append(entry.imdbId);
            }
            details = titleDetails.toString();
        } else {
            String source = entry.isTorBox() ? "TORBOX" : "LOCAL";
            details = source + "  •  " + formatBytes(entry.sizeBytes)
                    + "  •  " + friendlyFormat(entry.mimeType);
            if (!allowed) {
                details += "  •  FILTERED OUT";
            }
        }
        TextView metadata = label(details, 10f, allowed ? COLOR_MUTED : COLOR_DANGER, false);
        metadata.setPadding(0, dp(5), 0, dp(9));
        card.addView(metadata);

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        card.addView(actions, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(38)));

        TextView play = pillButton(discovery
                ? (entry.season >= 1 ? "OPEN SEASON" : "OPEN TITLE") : "PLAY", true);
        setButtonEnabled(play, allowed);
        play.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                if (discovery) {
                    openDiscoveryTitle(entry);
                } else {
                    playPlaylist(playlist.id, index);
                }
            }
        });
        actions.addView(play, new LinearLayout.LayoutParams(0, dp(36), 1f));

        TextView up = pillButton("↑", false);
        setButtonEnabled(up, index > 0);
        up.setContentDescription("Move item up");
        up.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                PlainPlaylistStore.moveEntry(
                        PlaylistActivity.this, playlist.id, entry.id, -1);
                render();
            }
        });
        LinearLayout.LayoutParams smallParams = new LinearLayout.LayoutParams(0, dp(36), 0.5f);
        smallParams.leftMargin = dp(7);
        actions.addView(up, smallParams);

        TextView down = pillButton("↓", false);
        setButtonEnabled(down, index < playlist.entries.size() - 1);
        down.setContentDescription("Move item down");
        down.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                PlainPlaylistStore.moveEntry(
                        PlaylistActivity.this, playlist.id, entry.id, 1);
                render();
            }
        });
        LinearLayout.LayoutParams downParams = new LinearLayout.LayoutParams(0, dp(36), 0.5f);
        downParams.leftMargin = dp(7);
        actions.addView(down, downParams);

        TextView remove = pillButton("REMOVE", false);
        remove.setTextColor(COLOR_DANGER);
        remove.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                PlainPlaylistStore.removeEntry(
                        PlaylistActivity.this, playlist.id, entry.id);
                render();
            }
        });
        LinearLayout.LayoutParams removeParams = new LinearLayout.LayoutParams(0, dp(36), 0.85f);
        removeParams.leftMargin = dp(7);
        actions.addView(remove, removeParams);
        return card;
    }

    private void readPlaylistFile(Uri uri) {
        Toast.makeText(this, "Reading playlist…", Toast.LENGTH_SHORT).show();
        executor.execute(() -> {
            try (InputStream input = getContentResolver().openInputStream(uri)) {
                PlainPlaylistFile document = PlainPlaylistFile.read(input);
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    new AlertDialog.Builder(this).setTitle("Import playlist?")
                            .setMessage(document.name + "\n\n" + document.entries.size()
                                    + " titles. Adds title bookmarks to your playlists. "
                                    + "Open a title to look for playable files.")
                            .setNegativeButton("Cancel", null)
                            .setPositiveButton("Import", (dialog, which) -> saveImportedPlaylist(document))
                            .show();
                });
            } catch (Exception error) { showPlaylistImportError(error); }
        });
    }

    private void saveImportedPlaylist(PlainPlaylistFile document) {
        executor.execute(() -> {
            try {
                PlainPlaylistStore.ImportResult result = PlainPlaylistStore.importPlaylist(this, document);
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    selectedPlaylistId = result.playlistId;
                    render();
                    Toast.makeText(this, result.added == 0 ? "These titles are already in this playlist."
                            : "Added " + result.added + (result.added == 1 ? " title." : " titles."),
                            Toast.LENGTH_LONG).show();
                });
            } catch (Exception error) { showPlaylistImportError(error); }
        });
    }

    private void showPlaylistImportError(Exception error) {
        runOnUiThread(() -> {
            if (isFinishing() || isDestroyed()) return;
            String message = error instanceof IllegalArgumentException ? error.getMessage()
                    : "Could not read this PlainPlayer playlist file.";
            Toast.makeText(this, message, Toast.LENGTH_LONG).show();
        });
    }

    private void chooseLocalFiles(String playlistId) {
        pendingLocalPlaylistId = playlistId;
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        intent.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"audio/*", "video/*"});
        intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        try {
            startActivityForResult(Intent.createChooser(intent, "Add media to playlist"),
                    REQUEST_ADD_LOCAL_MEDIA);
        } catch (Exception error) {
            pendingLocalPlaylistId = null;
            Toast.makeText(this, "No file picker is available.", Toast.LENGTH_LONG).show();
        }
    }

    private void playPlaylist(final String playlistId, final int startIndex) {
        final PlainPlaylistStore.Playlist playlist = PlainPlaylistStore.find(this, playlistId);
        if (playlist == null || playlist.entries.isEmpty()) {
            Toast.makeText(this, "This playlist is empty.", Toast.LENGTH_SHORT).show();
            return;
        }

        final int generation = ++requestGeneration;
        Toast.makeText(this, "Preparing " + playlist.name + "…", Toast.LENGTH_SHORT).show();
        executor.execute(new Runnable() {
            @Override
            public void run() {
                ArrayList<String> uris = new ArrayList<>();
                ArrayList<String> titles = new ArrayList<>();
                ArrayList<String> mimeTypes = new ArrayList<>();
                ArrayList<String> sources = new ArrayList<>();
                ArrayList<Boolean> rememberValues = new ArrayList<>();
                int skipped = 0;
                String token = new TorBoxTokenStore(PlaylistActivity.this).load();

                for (int index = Math.max(0, startIndex);
                        index < playlist.entries.size(); index++) {
                    PlainPlaylistStore.Entry entry = playlist.entries.get(index);
                    if (entry.isDiscovery()) {
                        continue;
                    }
                    if (!entryAllowed(entry)) {
                        skipped++;
                        continue;
                    }
                    try {
                        String uriValue;
                        String source;
                        boolean remember;
                        if (entry.isTorBox()) {
                            TorBoxClient.MediaFile mediaFile = entry.toMediaFile();
                            if (token == null || mediaFile == null) {
                                skipped++;
                                continue;
                            }
                            uriValue = torBoxClient.requestDownloadUrl(token, mediaFile);
                            source = "Playlist • TorBox";
                            remember = false;
                        } else {
                            uriValue = entry.uri;
                            Uri uri = uriValue == null ? null : Uri.parse(uriValue);
                            if (uri == null || !isAllowedLocalUri(uri)) {
                                skipped++;
                                continue;
                            }
                            source = "Playlist • Device";
                            remember = true;
                        }
                        uris.add(uriValue);
                        titles.add(entry.title);
                        mimeTypes.add(entry.mimeType);
                        sources.add(source);
                        rememberValues.add(remember);
                    } catch (Exception error) {
                        skipped++;
                    }
                }

                final int skippedCount = skipped;
                final boolean[] remembers = new boolean[rememberValues.size()];
                for (int index = 0; index < rememberValues.size(); index++) {
                    remembers[index] = rememberValues.get(index);
                }
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (generation != requestGeneration || isFinishing()) {
                            return;
                        }
                        if (uris.isEmpty()) {
                            Toast.makeText(PlaylistActivity.this,
                                    "No playable items remain. Check the filter, TorBox token, "
                                            + "and local file access.",
                                    Toast.LENGTH_LONG).show();
                            return;
                        }
                        Intent intent = new Intent(PlaylistActivity.this, MainActivity.class)
                                .setAction(MainActivity.ACTION_OPEN_INTERNAL_PLAYLIST)
                                .putStringArrayListExtra(MainActivity.EXTRA_PLAYLIST_URIS, uris)
                                .putStringArrayListExtra(MainActivity.EXTRA_PLAYLIST_TITLES, titles)
                                .putStringArrayListExtra(MainActivity.EXTRA_PLAYLIST_MIMES, mimeTypes)
                                .putStringArrayListExtra(MainActivity.EXTRA_PLAYLIST_SOURCES, sources)
                                .putExtra(MainActivity.EXTRA_PLAYLIST_REMEMBER, remembers)
                                .putExtra(MainActivity.EXTRA_PLAYLIST_NAME, playlist.name);
                        startActivity(intent);
                        if (skippedCount > 0) {
                            Toast.makeText(PlaylistActivity.this,
                                    skippedCount + (skippedCount == 1
                                            ? " item was skipped." : " items were skipped."),
                                    Toast.LENGTH_LONG).show();
                        }
                    }
                });
            }
        });
    }

    private boolean isAllowedLocalUri(Uri uri) {
        String scheme = uri.getScheme();
        if ("content".equalsIgnoreCase(scheme)) {
            return true;
        }
        return "file".equalsIgnoreCase(scheme)
                && TorBoxDownloads.isOwnedPath(this, uri.getPath());
    }

    private boolean entryAllowed(PlainPlaylistStore.Entry entry) {
        return !entry.isDiscovery()
                && (!entry.isTorBox()
                || MediaFilters.allows(this,
                        safe(entry.parentName) + " " + safe(entry.title),
                        entry.sizeBytes));
    }

    private boolean hasPlayableEntry(PlainPlaylistStore.Playlist playlist) {
        for (PlainPlaylistStore.Entry entry : playlist.entries) {
            if (entryAllowed(entry)) {
                return true;
            }
        }
        return false;
    }

    private void openDiscoveryTitle(PlainPlaylistStore.Entry entry) {
        TorBoxClient.DiscoveryTitle title = entry.toDiscoveryTitle();
        if (title == null) {
            Toast.makeText(this,
                    "This saved title is incomplete. Remove it and add it again from Search.",
                    Toast.LENGTH_LONG).show();
            return;
        }
        Intent intent = new Intent(this, TorBoxActivity.class)
                .putExtra(TorBoxActivity.EXTRA_OPEN_IMDB_ID, title.imdbId)
                .putExtra(TorBoxActivity.EXTRA_OPEN_MEDIA_TYPE, title.mediaType)
                .putExtra(TorBoxActivity.EXTRA_OPEN_TITLE, title.title)
                .putExtra(TorBoxActivity.EXTRA_OPEN_YEAR, title.year)
                .putExtra(TorBoxActivity.EXTRA_OPEN_DESCRIPTION, title.description)
                .putExtra(TorBoxActivity.EXTRA_OPEN_POSTER, title.posterUrl)
                .putExtra(TorBoxActivity.EXTRA_OPEN_BACKGROUND, title.backgroundUrl);
        if (entry.season >= 1) intent.putExtra(TorBoxActivity.EXTRA_OPEN_SEASON, entry.season);
        startActivity(intent);
    }

    private LocalMediaDetails queryLocalMedia(Uri uri) {
        String title = null;
        long sizeBytes = 0L;
        Cursor cursor = null;
        try {
            cursor = getContentResolver().query(
                    uri,
                    new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE},
                    null,
                    null,
                    null);
            if (cursor != null && cursor.moveToFirst()) {
                int nameColumn = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                int sizeColumn = cursor.getColumnIndex(OpenableColumns.SIZE);
                if (nameColumn >= 0) {
                    title = cursor.getString(nameColumn);
                }
                if (sizeColumn >= 0 && !cursor.isNull(sizeColumn)) {
                    sizeBytes = Math.max(0L, cursor.getLong(sizeColumn));
                }
            }
        } catch (RuntimeException ignored) {
            // Fall back to the URI below.
        } finally {
            if (cursor != null) {
                cursor.close();
            }
        }
        if (TextUtils.isEmpty(title)) {
            title = uri.getLastPathSegment();
        }
        if (TextUtils.isEmpty(title)) {
            title = "Local media";
        }
        String mime = null;
        try {
            mime = getContentResolver().getType(uri);
        } catch (RuntimeException ignored) {
            // Guess from the display name below.
        }
        if (TextUtils.isEmpty(mime)) {
            mime = URLConnection.guessContentTypeFromName(title);
        }
        if (TextUtils.isEmpty(mime)) {
            mime = "application/octet-stream";
        }
        return new LocalMediaDetails(title, mime, sizeBytes);
    }

    private void confirmDeletePlaylist(final PlainPlaylistStore.Playlist playlist) {
        new AlertDialog.Builder(this)
                .setTitle("Delete playlist?")
                .setMessage(playlist.name + "\n\nMedia files will not be deleted.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Delete", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        PlainPlaylistStore.delete(PlaylistActivity.this, playlist.id);
                        selectedPlaylistId = null;
                        render();
                    }
                })
                .show();
    }

    private interface TextValueListener {
        void onValue(String value);
    }

    private void askForPlaylistName(
            String title,
            String initialValue,
            final TextValueListener listener) {
        if (DeviceUi.isTelevision(this)) {
            TvKeyboardDialog.show(this, title, initialValue, false, false,
                    new TvKeyboardDialog.Listener() {
                        @Override
                        public void onTextEntered(String value) {
                            if (!value.trim().isEmpty()) {
                                listener.onValue(value);
                            }
                        }
                    });
            return;
        }

        final EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setText(initialValue);
        input.setSelectAllOnFocus(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        input.setPadding(dp(14), 0, dp(14), 0);
        new AlertDialog.Builder(this)
                .setTitle(title)
                .setView(input)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Save", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        String value = input.getText().toString().trim();
                        if (!value.isEmpty()) {
                            listener.onValue(value);
                        }
                    }
                })
                .show();
    }

    private void setButtonEnabled(TextView button, boolean enabled) {
        button.setEnabled(enabled);
        button.setClickable(enabled);
        button.setFocusable(enabled);
        button.setAlpha(enabled ? 1f : 0.38f);
    }

    private LinearLayout card() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(16), dp(14), dp(16), dp(14));
        card.setBackground(rounded(COLOR_SURFACE, dp(16)));
        return card;
    }

    private LinearLayout.LayoutParams matchCardParams() {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.bottomMargin = dp(10);
        return params;
    }

    private TextView label(String value, float size, int colour, boolean bold) {
        TextView text = new TextView(this);
        text.setText(value);
        text.setTextSize(size);
        text.setTextColor(colour);
        text.setTypeface(Typeface.DEFAULT, bold ? Typeface.BOLD : Typeface.NORMAL);
        return text;
    }

    private TextView pillButton(String value, boolean accent) {
        TextView button = label(value, 12f, accent ? COLOR_BACKGROUND : COLOR_TEXT, true);
        button.setGravity(Gravity.CENTER);
        button.setPadding(dp(11), 0, dp(11), 0);
        button.setBackground(ripple(accent ? COLOR_ACCENT : COLOR_SURFACE_RAISED, dp(19)));
        button.setClickable(true);
        button.setFocusable(true);
        DeviceUi.addRemoteFocusStyle(button);
        return button;
    }

    private TextView roundButton(String value, String description) {
        TextView button = pillButton(value, false);
        button.setContentDescription(description);
        button.setPadding(0, 0, 0, 0);
        return button;
    }

    private GradientDrawable rounded(int colour, int radius) {
        GradientDrawable background = new GradientDrawable();
        background.setColor(colour);
        background.setCornerRadius(radius);
        return background;
    }

    private RippleDrawable ripple(int colour, int radius) {
        return new RippleDrawable(
                ColorStateList.valueOf(Color.argb(60, 255, 255, 255)),
                rounded(colour, radius),
                null);
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private static String formatBytes(long bytes) {
        if (bytes <= 0L) {
            return "SIZE UNKNOWN";
        }
        double value = bytes;
        String unit = "B";
        if (value >= 1024d) {
            value /= 1024d;
            unit = "KB";
        }
        if (value >= 1024d) {
            value /= 1024d;
            unit = "MB";
        }
        if (value >= 1024d) {
            value /= 1024d;
            unit = "GB";
        }
        return String.format(Locale.getDefault(), value >= 10d ? "%.0f %s" : "%.1f %s",
                value, unit);
    }

    private static String friendlyFormat(String mime) {
        if (mime == null) {
            return "MEDIA";
        }
        int slash = mime.indexOf('/');
        return (slash >= 0 && slash < mime.length() - 1
                ? mime.substring(slash + 1) : mime).toUpperCase(Locale.ROOT);
    }

    private static String safe(String value) {
        return value == null ? "" : value;
    }

    private static final class LocalMediaDetails {
        final String title;
        final String mimeType;
        final long sizeBytes;

        LocalMediaDetails(String title, String mimeType, long sizeBytes) {
            this.title = title;
            this.mimeType = mimeType;
            this.sizeBytes = sizeBytes;
        }
    }
}
