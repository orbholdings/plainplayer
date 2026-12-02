package com.plainplayer.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.content.Intent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import java.util.Collections;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public final class PlaylistDiscoveryTest {
    private Context context;
    private ActivityController<PlaylistActivity> controller;

    @Before
    public void setUp() {
        context = RuntimeEnvironment.getApplication();
        context.getSharedPreferences("plainplayer_playlists", Context.MODE_PRIVATE)
                .edit()
                .clear()
                .commit();
    }

    @After
    public void tearDown() {
        if (controller != null) {
            controller.pause().stop().destroy();
        }
    }

    @Test
    public void searchedTitleRoundTripsWithoutBecomingAPlayableFile() {
        PlainPlaylistStore.Playlist playlist = PlainPlaylistStore.create(context, "Films to watch");
        TorBoxClient.DiscoveryTitle title = discoveryTitle();

        assertEquals(1, PlainPlaylistStore.addEntries(
                context,
                playlist.id,
                Collections.singletonList(PlainPlaylistStore.fromDiscovery(title))));
        assertEquals(0, PlainPlaylistStore.addEntries(
                context,
                playlist.id,
                Collections.singletonList(PlainPlaylistStore.fromDiscovery(title))));

        PlainPlaylistStore.Entry restored = PlainPlaylistStore.find(context, playlist.id)
                .entries.get(0);
        assertTrue(restored.isDiscovery());
        assertFalse(restored.isTorBox());
        assertNull(restored.toMediaFile());
        TorBoxClient.DiscoveryTitle restoredTitle = restored.toDiscoveryTitle();
        assertNotNull(restoredTitle);
        assertEquals("tt8623904", restoredTitle.imdbId);
        assertEquals("Last Christmas", restoredTitle.title);
        assertEquals("2019", restoredTitle.year);
        assertEquals("https://images.example/poster.jpg", restoredTitle.posterUrl);
    }

    @Test
    public void openingASavedSearchResultReturnsToItsTitlePage() {
        PlainPlaylistStore.Playlist playlist = PlainPlaylistStore.create(context, "Films to watch");
        PlainPlaylistStore.addEntries(
                context,
                playlist.id,
                Collections.singletonList(PlainPlaylistStore.fromDiscovery(discoveryTitle())));

        controller = Robolectric.buildActivity(PlaylistActivity.class).setup();
        PlaylistActivity activity = controller.get();
        TextView openPlaylist = findText(activity.findViewById(android.R.id.content), "OPEN");
        assertNotNull(openPlaylist);
        openPlaylist.performClick();

        TextView playAll = findText(activity.findViewById(android.R.id.content), "PLAY ALL");
        assertNotNull(playAll);
        assertFalse(playAll.isEnabled());
        TextView openTitle = findText(activity.findViewById(android.R.id.content), "OPEN TITLE");
        assertNotNull(openTitle);
        openTitle.performClick();

        Intent intent = shadowOf(activity).getNextStartedActivity();
        assertNotNull(intent);
        assertEquals(TorBoxActivity.class.getName(), intent.getComponent().getClassName());
        assertEquals("tt8623904", intent.getStringExtra(TorBoxActivity.EXTRA_OPEN_IMDB_ID));
        assertEquals("movie", intent.getStringExtra(TorBoxActivity.EXTRA_OPEN_MEDIA_TYPE));
        assertEquals("Last Christmas", intent.getStringExtra(TorBoxActivity.EXTRA_OPEN_TITLE));
    }

    private static TorBoxClient.DiscoveryTitle discoveryTitle() {
        return new TorBoxClient.DiscoveryTitle(
                "tt8623904",
                "movie",
                "Last Christmas",
                "2019",
                "A festive romantic comedy.",
                "https://images.example/poster.jpg",
                "https://images.example/background.jpg");
    }

    private static TextView findText(View view, String text) {
        if (view instanceof TextView
                && text.equals(((TextView) view).getText().toString())) {
            return (TextView) view;
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int index = 0; index < group.getChildCount(); index++) {
                TextView found = findText(group.getChildAt(index), text);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }
}
