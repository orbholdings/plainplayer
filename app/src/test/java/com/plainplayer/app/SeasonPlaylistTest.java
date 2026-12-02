package com.plainplayer.app;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.io.InputStream;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public final class SeasonPlaylistTest {
    private Context context;

    @Before public void setUp() {
        context = RuntimeEnvironment.getApplication();
        context.getSharedPreferences("plainplayer_playlists", 0).edit().clear().commit();
    }

    private static JSONObject title(String id, String name, String kind, Integer season) throws Exception {
        JSONObject value = new JSONObject().put("imdbId", id).put("title", name).put("mediaType", kind);
        if (season != null) value.put("season", season);
        return value;
    }

    private static JSONObject document() throws Exception {
        return new JSONObject().put("format", "PlainPlayerPlaylist").put("version", 2)
                .put("id", "season-test").put("name", "Timeline")
                .put("entries", new JSONArray()
                        .put(title("tt3322312", "Daredevil", "series", 1))
                        .put(title("tt0478970", "Ant-Man", "movie", null))
                        .put(title("tt3322312", "Daredevil", "series", 2))
                        .put(title("tt3322312", "Daredevil", "series", 1)));
    }

    @Test public void seasonsSurviveImportAndReloadInTheirFilmInterleavingOrder() throws Exception {
        PlainPlaylistStore.Playlist keep = PlainPlaylistStore.create(context, "Keep local files");
        PlainPlaylistStore.addEntries(context, keep.id, Collections.singletonList(
                PlainPlaylistStore.fromLocal(Uri.parse("content://test/film"), "Local film", "video/mp4", 30)));
        PlainPlaylistStore.ImportResult imported = PlainPlaylistStore.importPlaylist(context,
                PlainPlaylistFile.parse(document().toString()));
        assertEquals(3, imported.added);
        List<PlainPlaylistStore.Entry> entries = PlainPlaylistStore.find(context, imported.playlistId).entries;
        assertEquals(1, entries.get(0).season);
        assertEquals("Ant-Man", entries.get(1).title);
        assertEquals(-1, entries.get(1).season);
        assertEquals(2, entries.get(2).season);
        assertNotEquals(entries.get(0).id, entries.get(2).id);
        assertEquals("Daredevil — Season 2", entries.get(2).displayTitle());
        assertEquals("Daredevil", entries.get(2).toDiscoveryTitle().title);
        assertEquals(0, PlainPlaylistStore.importPlaylist(context,
                PlainPlaylistFile.parse(document().toString())).added);
        assertEquals("Local film", PlainPlaylistStore.find(context, keep.id).entries.get(0).title);
    }

    @Test public void wholeSeriesAndSeasonBookmarksHaveSeparateIdentities() throws Exception {
        JSONObject doc = document();
        doc.getJSONArray("entries").put(title("tt3322312", "Daredevil", "series", null));
        PlainPlaylistFile parsed = PlainPlaylistFile.parse(doc.toString());
        assertEquals(4, parsed.entries.size());
        assertEquals("discovery:series:tt3322312", parsed.entries.get(3).id);
        assertEquals(-1, parsed.entries.get(3).season);
    }

    @Test public void versionOneRemainsCompatibleAndCannotSilentlyAcceptSeasonFields() throws Exception {
        JSONObject doc = document().put("version", 1);
        assertThrows(IllegalArgumentException.class, () -> PlainPlaylistFile.parse(doc.toString()));
        JSONArray titles = new JSONArray().put(title("tt3322312", "Daredevil", "series", null));
        doc.put("entries", titles);
        PlainPlaylistFile parsed = PlainPlaylistFile.parse(doc.toString());
        assertEquals(-1, parsed.entries.get(0).season);
        assertEquals("Daredevil", parsed.entries.get(0).displayTitle());
    }

    @Test public void invalidSeasonTypesBoundsAndMovieSeasonsAreRejectedBeforeSaving() throws Exception {
        for (Object bad : new Object[]{0, -1, 1000, "2", true, 1.5, JSONObject.NULL}) {
            JSONObject doc = document();
            doc.getJSONArray("entries").getJSONObject(0).put("season", bad);
            assertThrows("Accepted season " + bad, IllegalArgumentException.class,
                    () -> PlainPlaylistFile.parse(doc.toString()));
        }
        JSONObject movie = document();
        movie.getJSONArray("entries").getJSONObject(1).put("season", 1);
        assertThrows(IllegalArgumentException.class, () -> PlainPlaylistFile.parse(movie.toString()));
        assertTrue(PlainPlaylistStore.load(context).isEmpty());
    }

    @Test public void playlistCardDisplaysAndOpensItsRequestedSeason() throws Exception {
        PlainPlaylistStore.ImportResult imported = PlainPlaylistStore.importPlaylist(context,
                PlainPlaylistFile.parse(document().toString()));
        ActivityController<PlaylistActivity> controller = Robolectric.buildActivity(PlaylistActivity.class).setup();
        try {
            PlaylistActivity activity = controller.get();
            ReflectionHelpers.setField(activity, "selectedPlaylistId", imported.playlistId);
            ReflectionHelpers.callInstanceMethod(activity, "render");
            TextView title = find(activity.findViewById(android.R.id.content), "Daredevil — Season 2");
            assertNotNull(title);
            TextView open = find((View) title.getParent(), "OPEN SEASON");
            assertNotNull(open);
            open.performClick();
            Intent intent = shadowOf(activity).getNextStartedActivity();
            assertEquals("tt3322312", intent.getStringExtra(TorBoxActivity.EXTRA_OPEN_IMDB_ID));
            assertEquals(2, intent.getIntExtra(TorBoxActivity.EXTRA_OPEN_SEASON, -1));
            assertEquals("Daredevil", intent.getStringExtra(TorBoxActivity.EXTRA_OPEN_TITLE));
        } finally { controller.pause().stop().destroy(); }
    }

    @Test public void requestedSeasonIsSelectedAndDoesNotLeakIntoTheNextNormalTitleOpen() {
        ActivityController<TorBoxActivity> controller = Robolectric.buildActivity(TorBoxActivity.class).setup();
        try {
            TorBoxActivity activity = controller.get();
            TorBoxClient.DiscoveryTitle title = new TorBoxClient.DiscoveryTitle("tt3322312", "series",
                    "Daredevil", "2015", "Test programme", null, null);
            List<TorBoxClient.EpisodeMetadata> episodes = Arrays.asList(
                    new TorBoxClient.EpisodeMetadata("tt3322312:1:1", 1, 1, "First-season episode", null, null, null),
                    new TorBoxClient.EpisodeMetadata("tt3322312:2:1", 2, 1, "Second-season episode", null, null, null));
            Map<String, TorBoxClient.TitleDetails> cache = ReflectionHelpers.getField(activity, "titleDetailCache");
            cache.put("discovery:series:tt3322312", new TorBoxClient.TitleDetails(title, null, "50 min", null,
                    Collections.emptyList(), Collections.emptyList(), episodes));
            ReflectionHelpers.callInstanceMethod(activity, "showBrowser");
            Intent request = new Intent().putExtra(TorBoxActivity.EXTRA_OPEN_IMDB_ID, title.imdbId)
                    .putExtra(TorBoxActivity.EXTRA_OPEN_MEDIA_TYPE, "series")
                    .putExtra(TorBoxActivity.EXTRA_OPEN_TITLE, title.title)
                    .putExtra(TorBoxActivity.EXTRA_OPEN_SEASON, 2);
            ReflectionHelpers.callInstanceMethod(activity, "handleLaunchIntent",
                    ReflectionHelpers.ClassParameter.from(Intent.class, request));
            assertEquals(2, (int) ReflectionHelpers.getField(activity, "selectedDetailSeason"));
            assertNotNull(find(activity.findViewById(android.R.id.content), "1. Second-season episode"));
            assertNull(find(activity.findViewById(android.R.id.content), "1. First-season episode"));
            ReflectionHelpers.callInstanceMethod(activity, "openDiscoveryTitle",
                    ReflectionHelpers.ClassParameter.from(TorBoxClient.DiscoveryTitle.class, title));
            assertEquals(1, (int) ReflectionHelpers.getField(activity, "selectedDetailSeason"));
        } finally { controller.pause().stop().destroy(); }
    }

    @Test public void missingSeasonMetadataDoesNotOpenAnotherSeason() {
        ActivityController<TorBoxActivity> controller = Robolectric.buildActivity(TorBoxActivity.class).setup();
        try {
            TorBoxActivity activity = controller.get();
            TorBoxClient.DiscoveryTitle title = new TorBoxClient.DiscoveryTitle("tt3322312", "series",
                    "Daredevil", "2015", "Test programme", null, null);
            Map<String, TorBoxClient.TitleDetails> cache = ReflectionHelpers.getField(activity, "titleDetailCache");
            cache.put("discovery:series:tt3322312", new TorBoxClient.TitleDetails(title, null, "50 min", null,
                    Collections.emptyList(), Collections.emptyList(), Collections.singletonList(
                    new TorBoxClient.EpisodeMetadata("tt3322312:1:1", 1, 1, "First-season episode", null, null, null))));
            ReflectionHelpers.callInstanceMethod(activity, "showBrowser");
            Intent request = new Intent().putExtra(TorBoxActivity.EXTRA_OPEN_IMDB_ID, title.imdbId)
                    .putExtra(TorBoxActivity.EXTRA_OPEN_MEDIA_TYPE, "series")
                    .putExtra(TorBoxActivity.EXTRA_OPEN_TITLE, title.title)
                    .putExtra(TorBoxActivity.EXTRA_OPEN_SEASON, 3);
            ReflectionHelpers.callInstanceMethod(activity, "handleLaunchIntent",
                    ReflectionHelpers.ClassParameter.from(Intent.class, request));
            assertEquals(3, (int) ReflectionHelpers.getField(activity, "selectedDetailSeason"));
            assertNotNull(find(activity.findViewById(android.R.id.content), "Season 3 guide unavailable"));
            assertNotNull(find(activity.findViewById(android.R.id.content), "SEARCH SEASON 3 EPISODE 1"));
            assertNull(find(activity.findViewById(android.R.id.content), "1. First-season episode"));
        } finally { controller.pause().stop().destroy(); }
    }

    @Test public void backupRestoresSeasonBookmarksWithoutChangingTheirOrder() throws Exception {
        PlainPlaylistStore.ImportResult imported = PlainPlaylistStore.importPlaylist(context,
                PlainPlaylistFile.parse(document().toString()));
        JSONObject snapshot = AppBackup.snapshot(context);
        context.getSharedPreferences("plainplayer_playlists", 0).edit().clear().commit();
        AppBackup.restore(context, snapshot);
        List<PlainPlaylistStore.Entry> restored = PlainPlaylistStore.find(context, imported.playlistId).entries;
        assertEquals(1, restored.get(0).season);
        assertEquals("Ant-Man", restored.get(1).title);
        assertEquals(2, restored.get(2).season);
    }

    @Test public void suppliedMarvelFilesImportEverySeasonAndFilmWithoutCollapsingShows() throws Exception {
        try (InputStream input = getClass().getResourceAsStream("/Marvel-MCU-Timeline.ppplaylist.json")) {
            PlainPlaylistFile document = PlainPlaylistFile.read(input);
            assertEquals(82, document.entries.size());
            PlainPlaylistStore.ImportResult result = PlainPlaylistStore.importPlaylist(context, document);
            assertEquals(82, result.added);
            List<PlainPlaylistStore.Entry> entries = PlainPlaylistStore.find(context, result.playlistId).entries;
            assertEquals("Eyes of Wakanda", entries.get(0).title);
            assertEquals("Daredevil", entries.get(20).title);
            assertEquals(1, entries.get(20).season);
            assertEquals("Ant-Man", entries.get(23).title);
            assertEquals("Daredevil", entries.get(24).title);
            assertEquals(2, entries.get(24).season);
            assertEquals("Spider-Man: Brand New Day", entries.get(81).title);
            assertEquals(0, PlainPlaylistStore.importPlaylist(context, document).added);
        }
        try (InputStream input = getClass().getResourceAsStream("/Marvel-Legacy-Films-and-Series.ppplaylist.json")) {
            PlainPlaylistFile document = PlainPlaylistFile.read(input);
            assertEquals(95, document.entries.size());
            assertEquals(95, PlainPlaylistStore.importPlaylist(context, document).added);
        }
        assertEquals(2, PlainPlaylistStore.load(context).size());
    }

    private static TextView find(View view, String text) {
        if (view instanceof TextView && text.contentEquals(((TextView) view).getText())) return (TextView) view;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                TextView found = find(group.getChildAt(i), text);
                if (found != null) return found;
            }
        }
        return null;
    }
}
