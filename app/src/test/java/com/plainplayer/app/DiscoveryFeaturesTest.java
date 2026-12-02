package com.plainplayer.app;

import static org.junit.Assert.*;
import android.content.Context;
import android.net.Uri;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public final class DiscoveryFeaturesTest {
    private Context context() { return RuntimeEnvironment.getApplication(); }
    private TorBoxClient.DiscoveryTitle title(String id, String name, String year) {
        return new TorBoxClient.DiscoveryTitle(id, "movie", name, year, null, null, null);
    }

    @Test public void queryCacheIsReusableAndNeverStoresTheAiKey() throws Exception {
        Context context = context(); DiscoveryStore store = new DiscoveryStore(context);
        AiSearchConfigStore.Config config = new AiSearchConfigStore.Config(
                AiSearchConfigStore.OPENROUTER_ENDPOINT, "openrouter/free", "private-key-that-must-not-be-copied");
        String key = DiscoveryStore.searchKey("  Last\u00a0Christmas ", config);
        assertTrue(key.startsWith("search:v4:"));
        assertEquals(key, DiscoveryStore.searchKey("last christmas", config));
        assertNotEquals(key, DiscoveryStore.searchKey("last christmas", null));
        store.put(key, "Last Christmas", SmartSearch.parse("Last Christmas"),
                Collections.singletonList(title("tt8623904", "Last Christmas", "2019")), true, true);
        assertEquals("tt8623904", new DiscoveryStore(context).cached(key).titles.get(0).imdbId);
        assertEquals(Collections.singletonList("Last Christmas"), store.recentQueries());
        assertFalse(context.getSharedPreferences("plainplayer_discovery_default", 0).getAll().toString().contains(config.apiKey));
        store.put(key, "Last Christmas", null, Collections.emptyList(), true, true);
        assertEquals(1, store.cached(key).titles.size());
        store.clearCache(); assertNull(store.cached(key)); assertEquals(1, store.recentQueries().size());
    }

    @Test public void upgradedSearchCacheDropsSparseRowsButKeepsHistory() throws Exception {
        Context context = context();
        DiscoveryStore store = new DiscoveryStore(context);
        String key = DiscoveryStore.searchKey("Christmas films", null);
        store.put(key, "Christmas films", SmartSearch.parse("Christmas films"),
                Collections.singletonList(title("tt8623904", "Last Christmas", "2019")),
                false, true);
        context.getSharedPreferences("plainplayer_discovery_default", 0).edit()
                .putInt("cache_schema", 3).commit();

        DiscoveryStore upgraded = new DiscoveryStore(context);
        assertNull(upgraded.peek(key));
        assertEquals(Collections.singletonList("Christmas films"), upgraded.recentQueries());
    }

    @Test public void cachedRowsDoNotTriggerAiWhenHomeOpens() throws Exception {
        DiscoveryStore store = new DiscoveryStore(context());
        DiscoveryStore.Shelf custom = store.addShelf("Sunday films", "Christmas films with Emilia Clarke");
        store.put(custom.cacheKey(), custom.query, SmartSearch.parse(custom.query),
                Collections.singletonList(title("tt8623904", "Last Christmas", "2019")), true, false);
        AtomicInteger calls = new AtomicInteger();
        AiSearchClient ai = new AiSearchClient(endpoint -> { calls.incrementAndGet(); throw new java.io.IOException("Should not call AI"); });
        TorBoxClient catalogue = new TorBoxClient(endpoint -> { throw new java.io.IOException("Should use saved results"); });
        HomeDiscovery home = new HomeDiscovery(catalogue, ai, store);
        assertEquals(1, home.load(custom, null, false).titles.size()); assertEquals(0, calls.get());
        store.clearCache(); assertNull(home.load(custom, null, false)); assertEquals(0, calls.get());
    }

    @Test public void builtInYearAndGenreRowsUseCatalogueCriteriaInProviderOrder() throws Exception {
        AtomicInteger genreCalls = new AtomicInteger();
        TorBoxClient catalogue = new TorBoxClient(endpoint -> {
            try {
                if (endpoint.contains("genre=Horror")) genreCalls.incrementAndGet();
                return new JSONObject().put("metas", new JSONArray()
                        .put(new JSONObject().put("id", "tt0002026").put("type", "movie").put("name", "First 2026 pick").put("releaseInfo", "2026"))
                        .put(new JSONObject().put("id", "tt0002019").put("type", "movie").put("name", "Older film").put("releaseInfo", "2019"))
                        .put(new JSONObject().put("id", "tt1002026").put("type", "movie").put("name", "Second 2026 pick").put("releaseInfo", "2026")));
            } catch (Exception error) { throw new TorBoxClient.ApiException(error.getMessage()); }
        });
        List<TorBoxClient.DiscoveryTitle> year = catalogue.browseTitles("movie", null, 2026);
        assertEquals(2, year.size()); assertEquals("First 2026 pick", year.get(0).title);
        assertEquals("Second 2026 pick", year.get(1).title);
        catalogue.browseTitles("movie", "Horror", 0); assertEquals(1, genreCalls.get());
    }

    @Test public void defaultYearRollsForwardWithoutLosingShelfChoices() {
        DiscoveryStore store = new DiscoveryStore(context());
        store.setEnabled("horror", false);
        DiscoveryStore.Shelf year = store.shelves(2027).get(2);
        assertEquals("New for 2027", year.title); assertEquals(2027, year.year);
        assertFalse(store.shelves(2027).get(1).enabled);
    }

    @Test public void libraryBadgesDistinguishSameNameRemakesAndClearOnFullRefresh() {
        Context context = context(); LibraryIndex index = new LibraryIndex(context);
        LibraryCatalog.TitleGroup group = new LibraryCatalog.TitleGroup("movie:it:2017", "It", "2017", false, false);
        group.metadata = title("tt1396484", "It", "2017");
        index.update(Collections.singletonList(group), true);
        assertTrue(index.contains(title("tt1396484", "It", "2017")));
        assertFalse(index.contains(title("tt0099864", "It", "1990")));
        index.update(Collections.emptyList(), true);
        assertFalse(index.contains(title("tt1396484", "It", "2017")));
    }

    @Test public void backupsExcludeCredentialsAndRoundTripTheUserData() throws Exception {
        Context context = context();
        context.getSharedPreferences("plainplayer_ai_search_credentials", 0).edit().putString("key_ciphertext", "secret-credential").commit();
        DiscoveryStore store = new DiscoveryStore(context()); store.remember("Christmas films"); store.addShelf("Horror night", "Popular horror films");
        new WatchStateStore(context).toggleWatchlist(title("tt8623904", "Last Christmas", "2019"));
        PlainPlaylistStore.create(context, "My films");
        new PlayerPreferences(context).setPreferredAudioLanguages("fr,en");
        JSONObject snapshot = AppBackup.snapshot(context);
        assertFalse(snapshot.toString().contains("secret-credential")); assertFalse(snapshot.toString().contains("cache_entries"));
        String encrypted = AppBackup.encrypt(snapshot, "my-backup-password".toCharArray());
        assertFalse(encrypted.contains("Horror night"));
        store.clearHistory(); new PlayerPreferences(context).setPreferredAudioLanguages("de");
        AppBackup.restore(context, AppBackup.decrypt(encrypted, "my-backup-password".toCharArray()));
        assertEquals("Christmas films", new DiscoveryStore(context).recentQueries().get(0));
        assertEquals(5, new DiscoveryStore(context).shelves().size());
        assertEquals("Last Christmas", new WatchStateStore(context).watchlist().get(0).title);
        assertEquals("My films", PlainPlaylistStore.load(context).get(0).name);
        assertEquals("fr", new PlayerPreferences(context).preferredAudioLanguages().get(0));
        assertEquals("secret-credential", context.getSharedPreferences("plainplayer_ai_search_credentials", 0).getString("key_ciphertext", null));
    }

    @Test public void wrongPasswordOrDamagedBackupCannotBeAccepted() throws Exception {
        String encrypted = AppBackup.encrypt(AppBackup.snapshot(context()), "a-good-password".toCharArray());
        try { AppBackup.decrypt(encrypted, "wrong-password".toCharArray()); fail("Accepted wrong password"); }
        catch (IllegalArgumentException expected) { }
        JSONObject damaged = new JSONObject(encrypted); String data = damaged.getString("data");
        damaged.put("data", (data.charAt(0) == 'A' ? "B" : "A") + data.substring(1));
        try { AppBackup.decrypt(damaged.toString(), "a-good-password".toCharArray()); fail("Accepted tampered backup"); }
        catch (IllegalArgumentException expected) { }
    }

    @Test public void invalidRestoreDoesNotPartiallyReplaceExistingPreferences() throws Exception {
        Context context = context(); DiscoveryStore store = new DiscoveryStore(context()); store.remember("Keep this query");
        JSONObject snapshot = AppBackup.snapshot(context);
        snapshot.getJSONObject("preferences").getJSONObject("plainplayer_player_preferences_default")
                .put("subtitle_mode", new JSONObject().put("type", "int").put("value", 5));
        try { AppBackup.restore(context, snapshot); fail("Accepted invalid settings"); }
        catch (IllegalArgumentException expected) { }
        assertEquals("Keep this query", new DiscoveryStore(context).recentQueries().get(0));
    }
}
