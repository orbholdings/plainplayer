package com.plainplayer.app;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.List;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public final class PlaylistImportTest {
    private Context context;
    private ActivityController<PlaylistActivity> controller;

    @Before public void setUp() {
        context = RuntimeEnvironment.getApplication();
        context.getSharedPreferences("plainplayer_playlists", Context.MODE_PRIVATE)
                .edit().clear().commit();
    }

    @After public void tearDown() {
        if (controller != null) controller.pause().stop().destroy();
    }

    @Test public void suppliedReelImportsAllSevenTitlesAndPreservesExistingData() throws Exception {
        PlainPlaylistStore.Playlist existing = PlainPlaylistStore.create(context, "Keep this playlist");
        PlainPlaylistStore.addEntries(context, existing.id, Collections.singletonList(
                PlainPlaylistStore.fromLocal(Uri.parse("content://test/local-video"), "Local video", "video/mp4", 42)));
        context.getSharedPreferences("plainplayer_watch_state_default", Context.MODE_PRIVATE)
                .edit().putString("history", "keep progress").commit();
        PlainPlaylistFile document = fixture();
        PlainPlaylistStore.ImportResult result = PlainPlaylistStore.importPlaylist(context, document);
        assertEquals(7, result.added);
        List<PlainPlaylistStore.Playlist> all = PlainPlaylistStore.load(context);
        assertEquals(2, all.size());
        assertEquals(existing.id, all.get(0).id);
        assertEquals("Local video", all.get(0).entries.get(0).title);
        assertEquals("keep progress", context.getSharedPreferences("plainplayer_watch_state_default",
                Context.MODE_PRIVATE).getString("history", null));
        List<PlainPlaylistStore.Entry> titles = all.get(1).entries;
        assertEquals("Big Vape: The Rise and Fall of Juul", titles.get(0).title);
        assertEquals("series", titles.get(0).mediaType);
        assertEquals("tt14081634", titles.get(0).imdbId);
        assertEquals("Dark Money", titles.get(6).title);
        for (PlainPlaylistStore.Entry title : titles) {
            assertTrue(title.isDiscovery());
            assertNotNull(title.toDiscoveryTitle());
            assertNull(title.toMediaFile());
            assertNull(title.uri);
        }
    }

    @Test public void reimportSkipsDuplicatesAndKeepsUserChanges() throws Exception {
        PlainPlaylistFile document = fixture();
        PlainPlaylistStore.ImportResult first = PlainPlaylistStore.importPlaylist(context, document);
        PlainPlaylistStore.rename(context, first.playlistId, "My documentary night");
        PlainPlaylistStore.addEntries(context, first.playlistId, Collections.singletonList(
                PlainPlaylistStore.fromLocal(Uri.parse("content://test/extra"), "Extra", "video/mp4", 42)));
        assertEquals(0, PlainPlaylistStore.importPlaylist(context, document).added);
        assertEquals(1, PlainPlaylistStore.load(context).size());
        PlainPlaylistStore.Playlist saved = PlainPlaylistStore.find(context, first.playlistId);
        assertEquals("My documentary night", saved.name);
        assertEquals(8, saved.entries.size());
    }

    @Test public void invalidLastEntryCannotPartiallyChangeSavedPlaylists() throws Exception {
        PlainPlaylistStore.create(context, "Keep me");
        String before = context.getSharedPreferences("plainplayer_playlists", Context.MODE_PRIVATE)
                .getString("playlist_data_v1", null);
        JSONObject invalid = new JSONObject(fixtureText());
        invalid.getJSONArray("entries").getJSONObject(6).put("imdbId", "not-a-title");
        assertThrows(IllegalArgumentException.class, () -> PlainPlaylistStore.importPlaylist(context,
                PlainPlaylistFile.parse(invalid.toString())));
        assertEquals(before, context.getSharedPreferences("plainplayer_playlists", Context.MODE_PRIVATE)
                .getString("playlist_data_v1", null));
    }

    @Test public void limitsAndFileTypeAreCheckedBeforeSaving() throws Exception {
        assertThrows(IllegalArgumentException.class, () -> PlainPlaylistFile.read(
                new ByteArrayInputStream(new byte[PlainPlaylistFile.MAX_BYTES + 1])));
        JSONObject wrongFormat = new JSONObject(fixtureText()).put("format", "PlainPlayerBackup");
        assertThrows(IllegalArgumentException.class, () -> PlainPlaylistFile.parse(wrongFormat.toString()));
        JSONObject wrongKind = new JSONObject(fixtureText());
        wrongKind.getJSONArray("entries").getJSONObject(0).put("mediaType", "local");
        assertThrows(IllegalArgumentException.class, () -> PlainPlaylistFile.parse(wrongKind.toString()));
        assertTrue(PlainPlaylistStore.load(context).isEmpty());
    }

    @Test public void importButtonOpensAnAndroidDocumentPicker() {
        controller = Robolectric.buildActivity(PlaylistActivity.class).setup();
        PlaylistActivity activity = controller.get();
        TextView button = findText(activity.findViewById(android.R.id.content), "IMPORT PLAYLIST");
        assertNotNull(button);
        button.performClick();
        Intent picker = shadowOf(activity).getNextStartedActivity();
        assertEquals(Intent.ACTION_OPEN_DOCUMENT, picker.getAction());
        assertTrue(picker.hasCategory(Intent.CATEGORY_OPENABLE));
        assertEquals("*/*", picker.getType());
    }

    private PlainPlaylistFile fixture() throws Exception {
        try (InputStream input = getClass().getResourceAsStream("/facebook-documentaries.ppplaylist.json")) {
            return PlainPlaylistFile.read(input);
        }
    }

    private String fixtureText() throws Exception {
        try (InputStream input = getClass().getResourceAsStream("/facebook-documentaries.ppplaylist.json")) {
            assertNotNull(input);
            return new String(input.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static TextView findText(View view, String text) {
        if (view instanceof TextView && text.equals(((TextView) view).getText().toString()))
            return (TextView) view;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                TextView found = findText(group.getChildAt(i), text);
                if (found != null) return found;
            }
        }
        return null;
    }
}
