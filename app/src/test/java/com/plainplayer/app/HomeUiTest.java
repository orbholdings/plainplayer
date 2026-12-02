package com.plainplayer.app;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.net.Uri;
import android.os.Looper;
import android.util.LruCache;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.TextView;

import org.json.JSONArray;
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
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.annotation.LooperMode;
import org.robolectric.util.ReflectionHelpers;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.HashMap;
import java.util.concurrent.AbstractExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "w393dp-h873dp-port-xhdpi-finger")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
public final class HomeUiTest {
    private ActivityController<HomeActivity> controller;
    private HomeActivity activity;
    private final QueuedExecutor work = new QueuedExecutor();
    private final QueuedExecutor artwork = new QueuedExecutor();
    private final AtomicInteger aiCalls = new AtomicInteger();
    private final Map<String, List<TorBoxClient.DiscoveryTitle>> fixtures = new HashMap<>();
    private JSONObject qa;

    @Before public void setUp() throws Exception {
        Context context = RuntimeEnvironment.getApplication();
        shadowOf(context.getPackageManager()).setSystemFeature(PackageManager.FEATURE_TOUCHSCREEN, true);
        if (DeviceUi.isTelevision(context)) new android.app.Instrumentation().setInTouchMode(false);
        String dataPath = System.getProperty("plainplayer.home.qa.data");
        if (dataPath != null) qa = new JSONObject(new String(Files.readAllBytes(new File(dataPath).toPath()), StandardCharsets.UTF_8));
        DiscoveryStore store = new DiscoveryStore(context);
        for (DiscoveryStore.Shelf shelf : store.shelves()) {
            List<TorBoxClient.DiscoveryTitle> titles = new ArrayList<>();
            if (qa != null) {
                JSONArray raw = qa.getJSONObject("shelves").optJSONArray(shelf.id);
                if (raw != null) for (int i = 0; i < raw.length(); i++) {
                    JSONObject value = raw.getJSONObject(i);
                    titles.add(new TorBoxClient.DiscoveryTitle(value.getString("id"), value.optString("type", shelf.mediaType),
                            value.getString("name"), value.optString("releaseInfo", null), value.optString("description", null),
                            value.optString("poster", null), value.optString("background", null)));
                }
            }
            if (titles.isEmpty()) {
                String name = "horror".equals(shelf.id) ? "Alien" : "new".equals(shelf.id) ? "A New Beginning"
                        : "series".equals(shelf.id) ? "Evening Stories" : "Last Christmas";
                String id = "horror".equals(shelf.id) ? "tt0078748" : "popular".equals(shelf.id) ? "tt8623904" : "tt0002026";
                titles.add(new TorBoxClient.DiscoveryTitle(id, shelf.mediaType, name,
                        "popular".equals(shelf.id) ? "2019" : "2026", "A story worth getting lost in tonight.", null, null));
            }
            fixtures.put(shelf.id, titles);
            store.put(shelf.cacheKey(), shelf.query, SmartSearch.parse(shelf.query), titles, false, false);
        }
        new WatchStateStore(context).updatePlayback(Uri.parse("content://test/episode"),
                "Clarksons.Farm.S01.1080p.WEBRip.x265[eztv.re]", "video/mp4", "local", 1_240_000, 2_000_000,
                "tt10541088", "Clarkson's Farm", 1, 2);
        new WatchStateStore(context).updatePlayback(Uri.parse("content://test/eden"),
                "East.of.Eden.2026.S01.1080p.NF.WEB-DL.DDP5", "video/mp4", "local", 100_000, 2_000_000,
                "tt0002026", "East of Eden", 1, 1);
        controller = Robolectric.buildActivity(HomeActivity.class);
        activity = controller.get();
        ReflectionHelpers.setField(activity, "discoveryExecutor", work);
        ReflectionHelpers.setField(activity, "artworkExecutor", artwork);
        ReflectionHelpers.setField(activity, "ai", new AiSearchClient(endpoint -> {
            aiCalls.incrementAndGet(); throw new java.io.IOException("Home must not automatically call AI");
        }));
        ReflectionHelpers.setField(activity, "client", new TorBoxClient(endpoint -> {
            try {
                if (endpoint.contains("/meta/")) {
                    TorBoxClient.DiscoveryTitle title = fixtures.get("popular").get(0);
                    return new JSONObject().put("meta", new JSONObject().put("id", title.imdbId)
                            .put("name", title.title).put("type", title.mediaType).put("releaseInfo", title.year)
                            .put("description", "A story worth getting lost in tonight.")
                            .put("background", title.backgroundUrl).put("poster", title.posterUrl));
                }
                if (endpoint.contains("/catalog/movie/top/search=Last%20Christmas.json")) {
                    return new JSONObject().put("metas", new JSONArray().put(new JSONObject()
                            .put("id", "tt8623904").put("type", "movie").put("name", "Last Christmas")
                            .put("releaseInfo", "2019")));
                }
                return new JSONObject().put("metas", new JSONArray());
            } catch (Exception error) { throw new TorBoxClient.ApiException(error.getMessage()); }
        }));
        if (qa != null) {
            LruCache<String, Bitmap> images = new LruCache<>(100);
            JSONObject paths = qa.getJSONObject("artwork"); java.util.Iterator<String> keys = paths.keys();
            while (keys.hasNext()) {
                String url = keys.next(); BitmapFactory.Options options = new BitmapFactory.Options(); options.inSampleSize = 2;
                Bitmap image = BitmapFactory.decodeFile(paths.getString(url), options);
                if (image != null) images.put(url, image);
            }
            ReflectionHelpers.setField(activity, "artworkMemory", images);
        }
        controller.setup(); work.runAll(); shadowOf(Looper.getMainLooper()).idle();
    }

    @After public void tearDown() { if (controller != null) controller.pause().stop().destroy(); }

    @Test public void landingPageHasFeaturedDiscoveryAndCompactNavigation() {
        assertNotNull(findText("PlainPlayer")); assertNotNull(findText("Home"));
        assertNotNull(findText("Library")); assertNotNull(findText("Offline")); assertNotNull(findText("More"));
        assertNotNull(findText("Popular horror")); assertNotNull(findText("New for 2026"));
        assertNull(findText("OPEN")); assertNull(findText("PLAYLISTS"));
        assertNotNull(findText("Clarkson's Farm")); assertNull(findText("Clarksons.Farm.S01.1080p.WEBRip.x265[eztv.re]"));
        assertEquals(0, aiCalls.get());
    }

    @Test public void onlineVideoOpensFromHomeNavigation() {
        View title = findText("Online Video");
        assertNotNull(title);
        ((View) title.getParent()).performClick();
        Intent next = shadowOf(activity).getNextStartedActivity();
        assertNotNull(next);
        assertEquals(OnlineVideoActivity.class.getName(), next.getComponent().getClassName());
    }

    @Test public void homeSearchSurvivesAnAsynchronousShelfRedraw() {
        EditText input = ReflectionHelpers.getField(activity, "searchInput");
        input.setText("a film with the actress from game of thrones");
        ReflectionHelpers.callInstanceMethod(activity, "render");
        assertSame(input, ReflectionHelpers.getField(activity, "searchInput"));
        assertEquals("a film with the actress from game of thrones", input.getText().toString());
    }

    @Test public void genreFilterAndSeeAllOpenSavedTitlesWithoutCallingAi() {
        findText("Horror").performClick(); shadowOf(Looper.getMainLooper()).idle();
        assertNotNull(findText("Popular horror")); assertNull(findText("Popular tonight"));
        findText("See all  ›").performClick();
        Intent next = shadowOf(activity).getNextStartedActivity();
        assertNotNull(next); assertEquals(TorBoxActivity.class.getName(), next.getComponent().getClassName());
        assertTrue(next.getStringExtra(TorBoxActivity.EXTRA_HOME_SHELF_KEY).startsWith("shelf:horror:"));
        assertEquals(0, aiCalls.get());
    }

    @Test public void heroAndWatchlistActionsUseTheFeaturedRealTitle() {
        View hero = activity.findViewById(android.R.id.content).findViewWithTag("featured_open"); assertNotNull(hero);
        hero.performClick(); Intent next = shadowOf(activity).getNextStartedActivity();
        assertEquals(fixtures.get("popular").get(0).imdbId, next.getStringExtra(TorBoxActivity.EXTRA_OPEN_IMDB_ID));
        findText("＋  Watchlist").performClick();
        assertTrue(new WatchStateStore(activity).isWatchlisted(fixtures.get("popular").get(0).imdbId));
        assertNotNull(findText("Your watchlist"));
    }

    @Test public void renderPhonePreview() throws Exception {
        String directory = System.getProperty("plainplayer.screenshot.dir");
        if (directory == null) return;
        View decor = activity.getWindow().getDecorView();
        float density = activity.getResources().getDisplayMetrics().density;
        int width = Math.round(393 * density), height = Math.round(873 * density);
        decor.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY)); decor.layout(0, 0, width, height);
        shadowOf(Looper.getMainLooper()).idle();
        Bitmap image = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        decor.draw(new Canvas(image)); File folder = new File(directory); folder.mkdirs();
        try (FileOutputStream output = new FileOutputStream(new File(folder, "plainplayer-home-phone.png"))) {
            image.compress(Bitmap.CompressFormat.PNG, 100, output);
        }
    }

    @Test public void creatingAnAiShelfFetchesOnceAndLaterOpeningHomeUsesItsSavedPicks() {
        ReflectionHelpers.setField(activity, "aiConfig", new AiSearchConfigStore.Config(
                AiSearchConfigStore.OPENROUTER_ENDPOINT, "openrouter/free", "unused-test-key"));
        ReflectionHelpers.setField(activity, "ai", new AiSearchClient(endpoint -> {
            aiCalls.incrementAndGet(); return new TorBoxSearchUiTest.CompletionConnection(endpoint);
        }));
        ReflectionHelpers.callInstanceMethod(activity, "showCreateShelf");
        shadowOf(Looper.getMainLooper()).idle();
        android.app.AlertDialog dialog = org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();
        List<EditText> fields = new ArrayList<>(); collectInputs(dialog.getWindow().getDecorView(), fields);
        fields.get(0).setText("Christmas with Emilia"); fields.get(1).setText("Christmas films with Emilia Clarke");
        dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE).performClick();
        work.runAll(); shadowOf(Looper.getMainLooper()).idle();
        DiscoveryStore store = new DiscoveryStore(activity);
        assertEquals(5, store.shelves().size());
        DiscoveryStore.Shelf custom = store.shelves().get(4);
        assertEquals("Last Christmas", store.peek(custom.cacheKey()).titles.get(0).title);
        assertEquals(1, aiCalls.get());
        ReflectionHelpers.callInstanceMethod(activity, "loadDiscoveryShelves",
                ReflectionHelpers.ClassParameter.from(boolean.class, false));
        work.runAll(); shadowOf(Looper.getMainLooper()).idle();
        assertEquals(1, aiCalls.get()); assertNotNull(findText("Christmas with Emilia"));
    }

    private static void collectInputs(View view, List<EditText> fields) {
        if (view instanceof EditText) fields.add((EditText) view);
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) collectInputs(group.getChildAt(i), fields);
        }
    }

    @Test @Config(sdk = 34, qualifiers = "w960dp-h540dp-land-television-xhdpi-notouch")
    public void televisionHomeHasFocusableNavigationAndItsOwnKeyboard() throws Exception {
        controller.visible().windowFocusChanged(true);
        View decor = activity.getWindow().getDecorView();
        int width = Math.round(960 * activity.getResources().getDisplayMetrics().density);
        int height = Math.round(540 * activity.getResources().getDisplayMetrics().density);
        decor.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
        decor.layout(0, 0, width, height); shadowOf(Looper.getMainLooper()).idle();
        assertTrue(DeviceUi.isTelevision(activity));
        assertTrue(findText("Home").getParent() instanceof View);
        View category = findText("Horror");
        assertTrue("TV category accepts remote focus: shown=" + category.isShown() + ", touch="
                + category.isInTouchMode() + ", size=" + category.getWidth() + "x" + category.getHeight(), category.requestFocus());
        assertTrue("TV category owns focus before a redraw", findText("Horror").isFocused());
        findText("Horror").performClick();
        shadowOf(Looper.getMainLooper()).idle();
        assertTrue("TV category retains focus after a redraw: " + activity.getCurrentFocus(), findText("Horror").isFocused());
        findText("Discover").requestFocus(); findText("Discover").performClick();
        shadowOf(Looper.getMainLooper()).idle();
        View hero = activity.findViewById(android.R.id.content).findViewWithTag("featured_open");
        assertTrue(hero.isFocusable());
        EditText input = ReflectionHelpers.getField(activity, "searchInput"); input.performClick();
        shadowOf(Looper.getMainLooper()).idle();
        assertNotNull(org.robolectric.shadows.ShadowDialog.getLatestDialog());
        org.robolectric.shadows.ShadowDialog.getLatestDialog().dismiss();
        String directory = System.getProperty("plainplayer.screenshot.dir");
        if (directory != null) capture(directory, "plainplayer-home-tv.png", 960, 540);
    }

    private void capture(String directory, String filename, int widthDp, int heightDp) throws Exception {
        View decor = activity.getWindow().getDecorView();
        float density = activity.getResources().getDisplayMetrics().density;
        int width = Math.round(widthDp * density), height = Math.round(heightDp * density);
        decor.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY)); decor.layout(0, 0, width, height);
        shadowOf(Looper.getMainLooper()).idle();
        Bitmap image = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888); decor.draw(new Canvas(image));
        File folder = new File(directory); folder.mkdirs();
        try (FileOutputStream output = new FileOutputStream(new File(folder, filename))) { image.compress(Bitmap.CompressFormat.PNG, 100, output); }
    }

    private View findText(String text) { return find(activity.findViewById(android.R.id.content), text); }
    private static View find(View view, String text) {
        if (view instanceof TextView && ((TextView) view).getText().toString().equals(text)) return view;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) { View found = find(group.getChildAt(i), text); if (found != null) return found; }
        }
        return null;
    }

    private static final class QueuedExecutor extends AbstractExecutorService {
        private final Deque<Runnable> tasks = new ArrayDeque<>(); private boolean stopped;
        @Override public void execute(Runnable task) { tasks.add(task); }
        void runAll() { while (!tasks.isEmpty()) tasks.remove().run(); }
        @Override public void shutdown() { stopped = true; }
        @Override public List<Runnable> shutdownNow() { stopped = true; tasks.clear(); return new ArrayList<>(); }
        @Override public boolean isShutdown() { return stopped; }
        @Override public boolean isTerminated() { return stopped; }
        @Override public boolean awaitTermination(long timeout, TimeUnit unit) { return stopped; }
    }
}
