package com.plainplayer.app;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.content.Intent;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.TextView;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.AbstractExecutorService;
import java.util.concurrent.TimeUnit;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;
import org.robolectric.util.ReflectionHelpers;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
@LooperMode(LooperMode.Mode.PAUSED)
public final class FilmographyUiTest {
    private ActivityController<FilmographyActivity> controller;
    private FilmographyActivity activity;
    private final QueuedExecutor work = new QueuedExecutor();

    @After public void tearDown() {
        if (controller != null) controller.pause().stop().destroy();
    }

    private void start() throws Exception {
        String credits = FilmographyClientTest.recordedCredits();
        controller = Robolectric.buildActivity(FilmographyActivity.class,
                new Intent().putExtra(FilmographyActivity.EXTRA_CAST_NAME, "Lacey Chabert"));
        activity = controller.get();
        ReflectionHelpers.setField(activity, "executor", work);
        ReflectionHelpers.setField(activity, "client", new FilmographyClient(url -> {
            if (url.contains("/search/person")) return FilmographyClientTest.search("Lacey Chabert");
            if (url.contains("/person/")) return credits;
            return FilmographyClientTest.titlePage();
        }));
        controller.setup();
        drain();
    }

    private void drain() {
        for (int i = 0; i < 4; i++) {
            work.runAll();
            shadowOf(Looper.getMainLooper()).idle();
        }
    }

    @Test public void filmListLoadsEveryCreditAndSupportsMoreTvFilteringAndSort() throws Exception {
        start();
        assertNotNull(text("Films (126)"));
        assertNotNull(text("TV (47)"));
        assertNotNull(text("The Christmas Quest"));
        assertNotNull(text("SHOW 46 MORE  •  46 REMAINING"));
        text("SHOW 46 MORE  •  46 REMAINING").performClick();
        assertNotNull(text("An American Tail: The Mystery of the Night Monster"));
        text("TV (47)").performClick();
        assertNotNull(text("The Wild Thornberrys"));
        assertNull(text("The Christmas Quest"));
        text("Films (126)").performClick();
        text("Newest").performClick();
        assertNotNull(text("A–Z"));
        EditText filter = (EditText) description(root(), "Filter this actor's titles");
        filter.setText("christmas quest");
        assertNotNull(text("The Christmas Quest"));
        assertNull(text("Mean Girls"));
    }

    @Test public void creditOpensTheRightTitleAndReturnsToFilmographyOnBack() throws Exception {
        start();
        description(root(), "Open The Christmas Quest, 2024").performClick();
        drain();
        Intent intent = shadowOf(activity).getNextStartedActivity();
        assertNotNull(intent);
        assertEquals(TorBoxActivity.class.getName(), intent.getComponent().getClassName());
        assertEquals("tt32140747", intent.getStringExtra(TorBoxActivity.EXTRA_OPEN_IMDB_ID));
        assertEquals("movie", intent.getStringExtra(TorBoxActivity.EXTRA_OPEN_MEDIA_TYPE));
        assertTrue(intent.getBooleanExtra(TorBoxActivity.EXTRA_RETURN_TO_CALLER, false));
        assertFalse(activity.isFinishing());

        ActivityController<TorBoxActivity> detailsController = Robolectric.buildActivity(TorBoxActivity.class).setup();
        try {
            TorBoxActivity details = detailsController.get();
            ReflectionHelpers.setField(details, "metadataExecutor", new QueuedExecutor());
            ReflectionHelpers.callInstanceMethod(details, "showBrowser");
            ReflectionHelpers.callInstanceMethod(details, "handleLaunchIntent",
                    ReflectionHelpers.ClassParameter.from(Intent.class, intent));
            details.onBackPressed();
            assertTrue(details.isFinishing());
        } finally { detailsController.pause().stop().destroy(); }
    }

    @Test public void leavingDuringTitleLookupCannotLaunchALateResult() throws Exception {
        start();
        description(root(), "Open The Christmas Quest, 2024").performClick();
        activity.finish();
        drain();
        assertNull(shadowOf(activity).getNextStartedActivity());
    }

    @Test public void ambiguousCastNameNeedsAPersonChoiceBeforeCreditsAreLoaded() {
        controller = Robolectric.buildActivity(FilmographyActivity.class,
                new Intent().putExtra(FilmographyActivity.EXTRA_CAST_NAME, "Chris Smith"));
        activity = controller.get();
        ReflectionHelpers.setField(activity, "executor", work);
        java.util.concurrent.atomic.AtomicInteger creditRequests = new java.util.concurrent.atomic.AtomicInteger();
        ReflectionHelpers.setField(activity, "client", new FilmographyClient(url -> {
            if (url.contains("/search/person")) return FilmographyClientTest.search("Chris Smith", "Chris Smith");
            creditRequests.incrementAndGet();
            return "<table class='credits' data-department='Acting'></table>";
        }));
        controller.setup();
        drain();
        assertNotNull(text("Choose the cast member"));
        assertEquals(0, creditRequests.get());
    }

    @Test public void castChipLaunchesActorScreenAndKeepsOriginalTitle() throws Exception {
        ActivityController<TorBoxActivity> titleController = Robolectric.buildActivity(TorBoxActivity.class).setup();
        try {
            TorBoxActivity titleActivity = titleController.get();
            TorBoxClient.DiscoveryTitle title = new TorBoxClient.DiscoveryTitle("tt32140747", "movie",
                    "The Christmas Quest", "2024", "A Christmas adventure", null, null);
            Map<String, TorBoxClient.TitleDetails> cache = ReflectionHelpers.getField(titleActivity, "titleDetailCache");
            cache.put("discovery:movie:tt32140747", new TorBoxClient.TitleDetails(title, null,
                    "84 min", "6.4", Collections.singletonList("Adventure"),
                    Collections.singletonList("Lacey Chabert"), Collections.emptyList()));
            ReflectionHelpers.callInstanceMethod(titleActivity, "showBrowser");
            ReflectionHelpers.callInstanceMethod(titleActivity, "openDiscoveryTitle",
                    ReflectionHelpers.ClassParameter.from(TorBoxClient.DiscoveryTitle.class, title));
            View chip = description(titleActivity.findViewById(android.R.id.content),
                    "Show films and TV shows with Lacey Chabert");
            assertNotNull(chip);
            assertTrue(chip.isClickable());
            chip.performClick();
            Intent intent = shadowOf(titleActivity).getNextStartedActivity();
            assertEquals(FilmographyActivity.class.getName(), intent.getComponent().getClassName());
            assertEquals("Lacey Chabert", intent.getStringExtra(FilmographyActivity.EXTRA_CAST_NAME));
            assertFalse(titleActivity.isFinishing());
            LibraryCatalog.TitleGroup selected = ReflectionHelpers.getField(titleActivity, "selectedLibraryTitle");
            assertEquals("The Christmas Quest", selected.displayTitle());
        } finally { titleController.pause().stop().destroy(); }
    }

    private View root() { return activity.findViewById(android.R.id.content); }

    private TextView text(String value) {
        List<TextView> views = new ArrayList<>();
        collect(root(), views);
        for (TextView view : views) if (value.contentEquals(view.getText())) return view;
        return null;
    }

    private static void collect(View view, List<TextView> output) {
        if (view instanceof TextView) output.add((TextView) view);
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) collect(group.getChildAt(i), output);
        }
    }

    private static View description(View view, String value) {
        if (value.contentEquals(view.getContentDescription() == null ? "" : view.getContentDescription())) return view;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                View result = description(group.getChildAt(i), value);
                if (result != null) return result;
            }
        }
        return null;
    }

    private static final class QueuedExecutor extends AbstractExecutorService {
        private final ArrayDeque<Runnable> queue = new ArrayDeque<>();
        private boolean stopped;
        @Override public void execute(Runnable runnable) { queue.add(runnable); }
        void runAll() { while (!queue.isEmpty()) queue.remove().run(); }
        @Override public void shutdown() { stopped = true; }
        @Override public List<Runnable> shutdownNow() { stopped = true; queue.clear(); return Collections.emptyList(); }
        @Override public boolean isShutdown() { return stopped; }
        @Override public boolean isTerminated() { return stopped; }
        @Override public boolean awaitTermination(long timeout, TimeUnit unit) { return stopped; }
    }
}
