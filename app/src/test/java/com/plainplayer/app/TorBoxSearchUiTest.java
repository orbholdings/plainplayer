package com.plainplayer.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.Intent;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.TextView;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.AbstractExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;
import org.robolectric.util.ReflectionHelpers;

/** Exercises the real EditText, Search click listener, worker callbacks and rendered cards. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
@LooperMode(LooperMode.Mode.PAUSED)
public final class TorBoxSearchUiTest {
    private static final String QUERY = "christmas film with the actress from game of thrones";
    private ActivityController<TorBoxActivity> controller;
    private TorBoxActivity activity;
    private EditText input;
    private TextView search;
    private final QueuedExecutor work = new QueuedExecutor();
    private final AtomicInteger aiCalls = new AtomicInteger();

    @Before
    public void setUp() throws Exception {
        controller = Robolectric.buildActivity(TorBoxActivity.class).setup();
        activity = controller.get();
        ReflectionHelpers.setField(activity, "token", "unused-test-token");
        ReflectionHelpers.setField(activity, "aiSearchConfig", new AiSearchConfigStore.Config(
                AiSearchConfigStore.OPENROUTER_ENDPOINT, "openrouter/free", "unused-test-key"));
        ReflectionHelpers.setField(activity, "discoveryExecutor", work);
        ReflectionHelpers.setField(activity, "aiSearchClient", new AiSearchClient(endpoint -> {
            aiCalls.incrementAndGet();
            return new CompletionConnection(endpoint);
        }));
        ReflectionHelpers.setField(activity, "client", new TorBoxClient(endpoint -> {
            try {
                JSONArray metas = new JSONArray();
                if (endpoint.contains("/catalog/movie/top/search=Last%20Christmas.json")) {
                    metas.put(new JSONObject().put("id", "tt8623904").put("type", "movie")
                            .put("name", "Last Christmas").put("releaseInfo", "2019"));
                } else if (endpoint.contains("/catalog/movie/top/search=Alien.json")) {
                    metas.put(new JSONObject().put("id", "tt0078748").put("type", "movie")
                            .put("name", "Alien").put("releaseInfo", "1979"));
                }
                return new JSONObject().put("metas", metas);
            } catch (org.json.JSONException error) {
                throw new TorBoxClient.ApiException(error.getMessage());
            }
        }));
        ReflectionHelpers.callInstanceMethod(activity, "showBrowser");
        input = ReflectionHelpers.getField(activity, "searchInput");
        search = ReflectionHelpers.getField(activity, "searchAction");
    }

    @After
    public void tearDown() {
        if (controller != null) controller.pause().stop().destroy();
    }

    @Test
    public void searchButtonUsesConfiguredAiAndRendersTheFilmCard() {
        input.setText(QUERY);
        search.performClick();
        work.runAll();
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(1, aiCalls.get());
        assertFilmCard();
    }

    @Test
    public void explicitPlainTitleSearchBypassesAiAndRendersCatalogueMatches() {
        input.setText("Last Christmas");
        assertFalse(SmartSearch.parse("Last Christmas").shouldUseOnlineAi());
        search.performClick();
        work.runAll();
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(0, aiCalls.get());
        List<String> text = texts();
        assertTrue(text.toString(), text.contains("Last Christmas"));
        assertTrue(text.toString(), text.contains("OPEN TITLE"));
        assertTrue(text.toString(), text.contains("LIVE TITLE SEARCH  •  CINEMETA"));
        assertFalse(text.toString(), text.contains("No matching titles"));
    }

    @Test
    public void keyboardSpacesAndStaleTypingCallbackCannotReplaceTheSubmittedAiResult() {
        input.setText(QUERY);
        Runnable oldTypingSearch = ReflectionHelpers.getField(activity, "pendingDiscoverySearch");
        search.performClick();
        oldTypingSearch.run();
        input.setText("christmas\u00a0film with the actress from game\u202fof\u200b thrones ");
        work.runAll();
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1));
        work.runAll();
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(1, aiCalls.get());
        assertFilmCard();
    }

    @Test
    public void typingOnlyDoesNotCallAiAndARealEditSupersedesAnOldAiRequest() {
        input.setText(QUERY);
        search.performClick();
        input.setText("Alien");
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1));
        work.runAll();
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(1, aiCalls.get());
        assertTrue(texts().contains("Alien"));
        assertFalse(texts().contains("Last Christmas"));
    }

    @Test
    public void typingWithoutPressingSearchNeverUsesAnAiRequest() {
        input.setText("Alien");
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1));
        work.runAll();
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(0, aiCalls.get());
        assertTrue(texts().contains("Alien"));
    }

    @Test
    public void completedCardSurvivesAnEquivalentKeyboardTextUpdate() {
        input.setText(QUERY);
        search.performClick();
        work.runAll();
        shadowOf(Looper.getMainLooper()).idle();
        assertFilmCard();
        input.setText("christmas film with the actress from game\u00a0of thrones  ");
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1));
        work.runAll();
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(1, aiCalls.get());
        assertFilmCard();
    }

    @Test
    public void repeatedSearchUsesSavedResultsAndRefreshRequestsFreshAi() {
        input.setText(QUERY); search.performClick(); work.runAll(); shadowOf(Looper.getMainLooper()).idle();
        search.performClick(); work.runAll(); shadowOf(Looper.getMainLooper()).idle();
        assertEquals(1, aiCalls.get());
        assertTrue(texts().contains("SAVED AI SEARCH  •  VERIFIED TITLES"));
        TextView refresh = ReflectionHelpers.getField(activity, "refreshButton");
        refresh.performClick(); work.runAll(); shadowOf(Looper.getMainLooper()).idle();
        assertEquals(2, aiCalls.get()); assertFilmCard();
    }

    @Test
    public void torBoxScreensKeepMainNavigationAndHomeReturnsToLandingPage() {
        View root = activity.findViewById(android.R.id.content);
        TextView home = findText(root, "Home");
        assertNotNull(home);
        assertNotNull(findText(root, "Library"));
        assertNotNull(findText(root, "Music"));
        assertNotNull(findText(root, "Online Video"));
        assertNotNull(findText(root, "Offline"));
        assertNotNull(findText(root, "More"));
        ((View) home.getParent()).performClick();
        Intent next = shadowOf(activity).getNextStartedActivity();
        assertNotNull(next);
        assertEquals(HomeActivity.class.getName(), next.getComponent().getClassName());
    }

    private void assertFilmCard() {
        List<String> text = texts();
        assertTrue(text.toString(), text.contains("Last Christmas"));
        assertTrue(text.toString(), text.contains("OPEN TITLE"));
        assertTrue(text.toString(), text.contains("+ LIST"));
        assertTrue(text.toString(), text.contains("OPENROUTER FREE  •  RESULTS VERIFIED WITH CINEMETA"));
        assertFalse(text.toString(), text.contains("No matching titles"));
    }

    private List<String> texts() {
        List<String> text = new ArrayList<>();
        ViewGroup content = ReflectionHelpers.getField(activity, "content");
        collect(content, text);
        return text;
    }

    private static void collect(View view, List<String> text) {
        if (view instanceof TextView && !(view instanceof EditText)) {
            text.add(((TextView) view).getText().toString());
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) collect(group.getChildAt(i), text);
        }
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
                if (found != null) return found;
            }
        }
        return null;
    }

    static final class CompletionConnection extends HttpURLConnection {
        CompletionConnection(String endpoint) throws java.net.MalformedURLException { super(new URL(endpoint)); }
        @Override public void connect() { }
        @Override public void disconnect() { }
        @Override public boolean usingProxy() { return false; }
        @Override public OutputStream getOutputStream() { return new ByteArrayOutputStream(); }
        @Override public int getResponseCode() { return 200; }
        @Override public InputStream getInputStream() {
            String plan = "{\"title_queries\":[\"Last Christmas (2019)\"],\"media_type\":\"movie\","
                    + "\"people\":[\"Emilia Clarke\"],\"explanation\":\"Last Christmas, starring Emilia Clarke\"}";
            try {
                JSONObject reply = new JSONObject().put("choices", new JSONArray().put(
                        new JSONObject().put("message", new JSONObject().put("content", plan))));
                return new ByteArrayInputStream(reply.toString().getBytes(StandardCharsets.UTF_8));
            } catch (org.json.JSONException error) { throw new AssertionError(error); }
        }
    }

    private static final class QueuedExecutor extends AbstractExecutorService {
        private final Deque<Runnable> tasks = new ArrayDeque<>();
        private boolean stopped;
        @Override public void execute(Runnable task) { tasks.add(task); }
        void runAll() { while (!tasks.isEmpty()) tasks.remove().run(); }
        @Override public void shutdown() { stopped = true; }
        @Override public List<Runnable> shutdownNow() { stopped = true; tasks.clear(); return new ArrayList<>(); }
        @Override public boolean isShutdown() { return stopped; }
        @Override public boolean isTerminated() { return stopped; }
        @Override public boolean awaitTermination(long timeout, TimeUnit unit) { return stopped; }
    }
}
