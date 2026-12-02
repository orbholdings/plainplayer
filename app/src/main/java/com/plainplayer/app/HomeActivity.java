package com.plainplayer.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.net.VpnService;
import android.os.Bundle;
import android.text.InputType;
import android.text.TextUtils;
import android.util.LruCache;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowCompat;
import androidx.media3.common.util.UnstableApi;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Artwork-led, profile-owned discovery home. Loading rows never changes the search field. */
@UnstableApi
public final class HomeActivity extends Activity {
    static final String EXTRA_TV_URI = "com.plainplayer.app.extra.TV_URI";
    static final String EXTRA_TV_TITLE = "com.plainplayer.app.extra.TV_TITLE";
    static final String EXTRA_TV_MIME = "com.plainplayer.app.extra.TV_MIME";
    static final String EXTRA_TV_SOURCE = "com.plainplayer.app.extra.TV_SOURCE";
    static final String EXTRA_TV_POSITION = "com.plainplayer.app.extra.TV_POSITION";
    static final String EXTRA_TV_IMDB_ID = "com.plainplayer.app.extra.TV_IMDB_ID";
    static final String EXTRA_TV_MEDIA_TYPE = "com.plainplayer.app.extra.TV_MEDIA_TYPE";
    private static final int REQUEST_OPEN_MEDIA = 3001;
    private static final int COLOR_BACKGROUND = Color.rgb(10, 16, 18);
    private static final int COLOR_SURFACE = Color.rgb(20, 29, 31);
    private static final int COLOR_RAISED = Color.rgb(29, 40, 41);
    private static final int COLOR_ACCENT = Color.rgb(137, 243, 147);
    private static final int COLOR_TEXT = Color.rgb(245, 248, 245);
    private static final int COLOR_MUTED = Color.rgb(153, 171, 167);

    private final TorBoxClient client = new TorBoxClient();
    private final AiSearchClient ai = new AiSearchClient();
    private final ExecutorService discoveryExecutor = Executors.newFixedThreadPool(3);
    private final ExecutorService artworkExecutor = Executors.newFixedThreadPool(3);
    private final LruCache<String, Bitmap> artworkMemory = new LruCache<String, Bitmap>(10 * 1024 * 1024) {
        @Override protected int sizeOf(String key, Bitmap value) { return value.getByteCount(); }
    };
    private final Map<String, List<TorBoxClient.DiscoveryTitle>> shelfTitles = new LinkedHashMap<>();
    private final Map<String, String> shelfErrors = new HashMap<>();
    private final Set<String> loadingShelves = new HashSet<>();
    private final Map<String, TorBoxClient.DiscoveryTitle> detailedTitles = new HashMap<>();
    private final Set<String> requestedDetails = new HashSet<>();
    private final Map<String, Integer> horizontalPositions = new HashMap<>();

    private LinearLayout shell, content, filterRow;
    private ScrollView homeScroll;
    private EditText searchInput;
    private TextView profileButton;
    private LinearLayout primaryNavigation;
    private PlainVpnManager vpnManager;
    private VpnConfigStore vpnConfigStore;
    private boolean homeNetworkStarted;
    private WatchStateStore watchStateStore;
    private DiscoveryStore discoveryStore;
    private LibraryIndex libraryIndex;
    private AiSearchConfigStore.Config aiConfig;
    private String activeProfileId;
    private String selectedShelfId = "all";
    private boolean scrollToTop;
    private int homeGeneration;
    private List<NextEpisodeItem> nextEpisodes = new ArrayList<>();
    private boolean nextEpisodesLoading;
    private String nextEpisodesProfileId;
    private final PlainVpnManager.Listener vpnListener = (status, detail) -> {
        if (status == PlainVpnManager.Status.CONNECTED && !homeNetworkStarted) {
            homeNetworkStarted = true;
            loadDiscoveryShelves(false);
        }
    };

    private static final class NextEpisodeItem {
        final TorBoxClient.DiscoveryTitle title;
        final TorBoxClient.EpisodeMetadata episode;
        NextEpisodeItem(TorBoxClient.DiscoveryTitle title, TorBoxClient.EpisodeMetadata episode) {
            this.title = title; this.episode = episode;
        }
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(COLOR_BACKGROUND);
        getWindow().setNavigationBarColor(COLOR_BACKGROUND);
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN
                | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        initialiseProfile();
        vpnConfigStore = new VpnConfigStore(this);
        vpnManager = PlainVpnManager.getInstance(this);
        vpnManager.addListener(vpnListener);
        render();
        handleLaunchIntent(getIntent());
        startHomeNetwork();
    }

    private void initialiseProfile() {
        activeProfileId = new ProfileStore(this).active().id;
        watchStateStore = new WatchStateStore(this);
        discoveryStore = new DiscoveryStore(this);
        libraryIndex = new LibraryIndex(this);
        aiConfig = new AiSearchConfigStore(this).load();
        shelfTitles.clear(); shelfErrors.clear(); loadingShelves.clear();
        detailedTitles.clear(); requestedDetails.clear();
        for (DiscoveryStore.Shelf shelf : discoveryStore.shelves()) {
            DiscoveryStore.Entry entry = discoveryStore.peek(shelf.cacheKey());
            if (entry != null) shelfTitles.put(shelf.id, entry.titles);
        }
    }

    @Override protected void onResume() {
        super.onResume();
        if (!TextUtils.equals(activeProfileId, new ProfileStore(this).active().id)) {
            homeGeneration++; initialiseProfile(); nextEpisodes.clear(); nextEpisodesLoading = false;
            if (searchInput != null) searchInput.setText("");
            homeNetworkStarted = false;
            startHomeNetwork();
        }
        watchStateStore = new WatchStateStore(this);
        aiConfig = new AiSearchConfigStore(this).load();
        if (content != null) render();
        String profileId = new ProfileStore(this).active().id;
        if (!TextUtils.equals(profileId, nextEpisodesProfileId)) {
            nextEpisodesProfileId = profileId; nextEpisodes.clear();
        }
        loadNextEpisodes();
        discoveryExecutor.execute(() -> TvHomeChannel.sync(getApplicationContext(), watchStateStore));
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent); setIntent(intent); handleLaunchIntent(intent);
    }

    private void handleLaunchIntent(Intent intent) {
        if (intent == null) return;
        String uri = intent.getStringExtra(EXTRA_TV_URI);
        if (uri != null && (uri.startsWith("content:") || uri.startsWith("file:"))) {
            startActivity(new Intent(this, MainActivity.class).setAction(MainActivity.ACTION_RESUME_LOCAL)
                    .putExtra(MainActivity.EXTRA_INTERNAL_URI, uri)
                    .putExtra(MainActivity.EXTRA_INTERNAL_TITLE, intent.getStringExtra(EXTRA_TV_TITLE))
                    .putExtra(MainActivity.EXTRA_INTERNAL_MIME, intent.getStringExtra(EXTRA_TV_MIME))
                    .putExtra(MainActivity.EXTRA_INTERNAL_SOURCE, intent.getStringExtra(EXTRA_TV_SOURCE))
                    .putExtra(MainActivity.EXTRA_INTERNAL_POSITION, Math.max(0, intent.getIntExtra(EXTRA_TV_POSITION, 0)))
                    .putExtra(SeriesAutoplay.EXTRA_IMDB_ID, intent.getStringExtra(SeriesAutoplay.EXTRA_IMDB_ID))
                    .putExtra(SeriesAutoplay.EXTRA_TITLE, intent.getStringExtra(SeriesAutoplay.EXTRA_TITLE))
                    .putExtra(SeriesAutoplay.EXTRA_SEASON, intent.getIntExtra(SeriesAutoplay.EXTRA_SEASON, -1))
                    .putExtra(SeriesAutoplay.EXTRA_EPISODE, intent.getIntExtra(SeriesAutoplay.EXTRA_EPISODE, 0)));
            intent.removeExtra(EXTRA_TV_URI); return;
        }
        String imdb = intent.getStringExtra(EXTRA_TV_IMDB_ID);
        if (imdb != null && imdb.matches("tt[0-9]{5,12}")) {
            startActivity(new Intent(this, TorBoxActivity.class)
                    .putExtra(TorBoxActivity.EXTRA_OPEN_IMDB_ID, imdb)
                    .putExtra(TorBoxActivity.EXTRA_OPEN_MEDIA_TYPE, intent.getStringExtra(EXTRA_TV_MEDIA_TYPE))
                    .putExtra(TorBoxActivity.EXTRA_OPEN_TITLE, intent.getStringExtra(EXTRA_TV_TITLE)));
            intent.removeExtra(EXTRA_TV_IMDB_ID);
        }
    }

    @Override protected void onDestroy() {
        if (vpnManager != null) vpnManager.removeListener(vpnListener);
        homeGeneration++; discoveryExecutor.shutdownNow(); artworkExecutor.shutdownNow(); super.onDestroy();
    }

    private void startHomeNetwork() {
        if (homeNetworkStarted) return;
        if (!vpnConfigStore.hasConfig() || !vpnConfigStore.autoConnectForTorBox()) {
            homeNetworkStarted = true;
            loadDiscoveryShelves(false);
            return;
        }
        if (vpnManager.isConnected()) {
            homeNetworkStarted = true;
            loadDiscoveryShelves(false);
            return;
        }
        // Android's one-time approval is requested in Settings or when TorBox is opened.
        // After approval, Home reconnects quietly before refreshing its online shelves.
        if (VpnService.prepare(this) == null) {
            vpnManager.connect();
        }
    }

    private void buildShell() {
        shell = new LinearLayout(this);
        shell.setOrientation(LinearLayout.VERTICAL);
        shell.setBackgroundColor(COLOR_BACKGROUND);
        if (!DeviceUi.isTelevision(this)) {
            shell.setFocusableInTouchMode(true); shell.requestFocus();
        }
        ViewCompat.setOnApplyWindowInsetsListener(shell, (view, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
            Insets ime = insets.getInsets(WindowInsetsCompat.Type.ime());
            view.setPadding(bars.left, bars.top, bars.right, Math.max(bars.bottom, ime.bottom));
            return insets;
        });
        setContentView(shell);
        ViewCompat.requestApplyInsets(shell);
        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(18), 0, dp(18), 0);
        shell.addView(header, new LinearLayout.LayoutParams(-1, dp(58)));
        TextView logo = label("▶", 16f, COLOR_ACCENT, true);
        header.addView(logo, new LinearLayout.LayoutParams(dp(28), dp(34)));
        TextView brand = label("PlainPlayer", 21f, COLOR_TEXT, true);
        header.addView(brand, new LinearLayout.LayoutParams(0, -1, 1f));
        profileButton = pillButton("YOU", false);
        profileButton.setTextSize(10f);
        profileButton.setContentDescription("Profiles and settings");
        profileButton.setOnClickListener(view -> startActivity(new Intent(this, SettingsActivity.class)));
        header.addView(profileButton, new LinearLayout.LayoutParams(dp(44), dp(38)));

        LinearLayout search = new LinearLayout(this);
        search.setGravity(Gravity.CENTER_VERTICAL);
        search.setBackground(rounded(COLOR_SURFACE, dp(15)));
        LinearLayout.LayoutParams searchParams = new LinearLayout.LayoutParams(-1, dp(48));
        searchParams.setMargins(dp(18), dp(3), dp(18), dp(3));
        if (DeviceUi.isTelevision(this)) {
            header.removeView(profileButton);
            LinearLayout.LayoutParams inline = new LinearLayout.LayoutParams(0, dp(44), 2f);
            inline.leftMargin = dp(16); header.addView(search, inline);
            LinearLayout.LayoutParams avatar = new LinearLayout.LayoutParams(dp(44), dp(38));
            avatar.leftMargin = dp(14); header.addView(profileButton, avatar);
        } else shell.addView(search, searchParams);
        searchInput = new EditText(this);
        searchInput.setSingleLine(true); searchInput.setTextSize(13f);
        searchInput.setTextColor(COLOR_TEXT); searchInput.setHintTextColor(COLOR_MUTED);
        searchInput.setHint("A title, a mood, a half-remembered scene…");
        searchInput.setInputType(InputType.TYPE_CLASS_TEXT);
        searchInput.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        searchInput.setPadding(dp(14), 0, dp(5), 0);
        searchInput.setBackgroundColor(Color.TRANSPARENT);
        if (DeviceUi.isTelevision(this)) {
            searchInput.setShowSoftInputOnFocus(false);
            searchInput.setOnClickListener(view -> TvKeyboardDialog.show(this, "What would you like to watch?",
                    searchInput.getText().toString(), false, false, new TvKeyboardDialog.Listener() {
                        @Override public void onTextEntered(String value) {
                            searchInput.setText(value); openSearch(value);
                        }
                    }));
        }
        searchInput.setOnEditorActionListener((view, action, event) -> {
            if (action == EditorInfo.IME_ACTION_SEARCH) { openSearch(searchInput.getText().toString()); return true; }
            return false;
        });
        search.addView(searchInput, new LinearLayout.LayoutParams(0, -1, 1f));
        TextView submit = label("→", 24f, COLOR_ACCENT, true);
        submit.setGravity(Gravity.CENTER); submit.setContentDescription("Search films and series");
        submit.setFocusable(true); DeviceUi.addRemoteFocusStyle(submit);
        submit.setOnClickListener(view -> openSearch(searchInput.getText().toString()));
        search.addView(submit, new LinearLayout.LayoutParams(dp(48), -1));

        HorizontalScrollView filters = new HorizontalScrollView(this);
        filters.setHorizontalScrollBarEnabled(false);
        filterRow = new LinearLayout(this);
        filterRow.setGravity(Gravity.CENTER_VERTICAL);
        filterRow.setPadding(dp(18), dp(4), dp(18), dp(3));
        filters.addView(filterRow, new HorizontalScrollView.LayoutParams(-2, -1));
        shell.addView(filters, new LinearLayout.LayoutParams(-1, dp(42)));

        homeScroll = new ScrollView(this);
        homeScroll.setFillViewport(true); homeScroll.setClipToPadding(false);
        homeScroll.setVerticalScrollBarEnabled(false);
        content = new LinearLayout(this); content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(18), dp(8), dp(18), dp(22));
        homeScroll.addView(content, new ScrollView.LayoutParams(-1, -2));
        shell.addView(homeScroll, new LinearLayout.LayoutParams(-1, 0, 1f));
        addNavigation();
    }

    private void addNavigation() {
        primaryNavigation = PrimaryNavigation.add(this, shell, "home", (tab, view) -> {
            if ("home".equals(tab)) {
                selectedShelfId = "all"; scrollToTop = true; render();
            } else if ("more".equals(tab)) showMore(view);
            else PrimaryNavigation.open(this, tab, view);
        });
    }

    private void showMore(View anchor) {
        PopupMenu menu = new PopupMenu(this, anchor);
        menu.getMenu().add(0, 1, 0, "Open a local file");
        menu.getMenu().add(0, 2, 1, "Playlists");
        menu.getMenu().add(0, 3, 2, "Create an AI shelf");
        menu.getMenu().add(0, 4, 3, "Choose home rows");
        menu.getMenu().add(0, 5, 4, "Recent searches");
        menu.getMenu().add(0, 6, 5, "Refresh catalogue rows");
        menu.getMenu().add(0, 7, 6, "Private VPN • "
                + (vpnManager != null && vpnManager.isConnected() ? "connected" : "settings"));
        menu.getMenu().add(0, 8, 7, "Settings and backups");
        menu.setOnMenuItemClickListener(item -> {
            switch (item.getItemId()) {
                case 1: chooseFile(); break;
                case 2: startActivity(new Intent(this, PlaylistActivity.class)); break;
                case 3: showCreateShelf(); break;
                case 4: showShelfChoices(); break;
                case 5: showRecentSearches(); break;
                case 6: loadDiscoveryShelves(true); break;
                case 7:
                case 8: startActivity(new Intent(this, SettingsActivity.class)); break;
                default: return false;
            }
            return true;
        });
        menu.show();
    }

    private void render() {
        if (shell == null) buildShell();
        final int scrollY = scrollToTop ? 0 : homeScroll.getScrollY(); scrollToTop = false;
        for (int i = 0; i < content.getChildCount(); i++) {
            View child = content.getChildAt(i);
            if (child instanceof HorizontalScrollView && child.getTag() instanceof String)
                horizontalPositions.put((String) child.getTag(), child.getScrollX());
        }
        View focused = getCurrentFocus();
        Object focusTag = focused == null ? null : focused.getTag();
        content.removeAllViews(); renderFilters();
        ProfileStore.Profile active = new ProfileStore(this).active();
        String profile = active.name;
        PrimaryNavigation.update(this, primaryNavigation, "home");
        profileButton.setText("Default".equalsIgnoreCase(profile) ? "YOU" : initials(profile));
        if (java.time.LocalDate.now().getMonthValue() == 12) {
            TextView christmas = label("✦  CHRISTMAS AT PLAINPLAYER  ✦\nYour advent film is waiting  →\n25 days of festive favourites", 18f, 0xffffe5ae, true);
            christmas.setTag("christmas_advent"); christmas.setGravity(Gravity.CENTER);
            christmas.setPadding(dp(14), dp(18), dp(14), dp(18));
            christmas.setBackground(ChristmasActivity.background(0xff80273a, 0xff145445));
            christmas.setFocusable(true); christmas.setContentDescription("Open Christmas film advent calendar");
            christmas.setOnClickListener(v -> startActivity(new Intent(this, ChristmasActivity.class)));
            DeviceUi.addRemoteFocusStyle(christmas);
            LinearLayout.LayoutParams festive = new LinearLayout.LayoutParams(-1, -2); festive.bottomMargin = dp(16);
            content.addView(christmas, festive);
            if (android.os.Build.VERSION.SDK_INT >= 26 && android.animation.ValueAnimator.areAnimatorsEnabled()) {
                android.view.animation.AlphaAnimation glow = new android.view.animation.AlphaAnimation(0.78f, 1f);
                glow.setDuration(1800); glow.setRepeatMode(android.view.animation.Animation.REVERSE); glow.setRepeatCount(3);
                christmas.startAnimation(glow);
            }
        }
        addHero();
        List<WatchStateStore.Record> continuing = watchStateStore.continueWatching();
        if (!continuing.isEmpty()) addHistoryShelf("Pick up where you left off", continuing, true);
        if (!nextEpisodes.isEmpty()) addNextEpisodesShelf();
        for (DiscoveryStore.Shelf shelf : discoveryStore.shelves()) {
            if (shelf.enabled && ("all".equals(selectedShelfId) || selectedShelfId.equals(shelf.id))) addDiscoveryShelf(shelf);
        }
        List<WatchStateStore.WatchlistItem> watchlist = watchStateStore.watchlist();
        if (!watchlist.isEmpty()) addWatchlistShelf(watchlist);
        TextView tailor = label("＋  Make a shelf for your kind of film", 12f, COLOR_ACCENT, true);
        tailor.setTag("create_shelf");
        tailor.setGravity(Gravity.CENTER); tailor.setBackground(rounded(COLOR_SURFACE, dp(14)));
        tailor.setPadding(dp(12), 0, dp(12), 0); tailor.setFocusable(true);
        tailor.setOnClickListener(view -> showCreateShelf()); DeviceUi.addRemoteFocusStyle(tailor);
        LinearLayout.LayoutParams tailorParams = new LinearLayout.LayoutParams(-1, dp(48));
        tailorParams.topMargin = dp(25); content.addView(tailor, tailorParams);
        homeScroll.post(() -> {
            homeScroll.scrollTo(0, scrollY);
            if (DeviceUi.isTelevision(this) && focusTag != null) {
                View replacement = shell.findViewWithTag(focusTag); if (replacement != null) replacement.requestFocus();
            }
        });
    }

    private void renderFilters() {
        String[] ids = {"all", "horror", "new", "series"};
        String[] names = {"Discover", "Horror", Integer.toString(Calendar.getInstance().get(Calendar.YEAR)), "Series"};
        for (int i = 0; i < ids.length; i++) {
            final String id = ids[i];
            TextView filter;
            if (i < filterRow.getChildCount()) filter = (TextView) filterRow.getChildAt(i);
            else {
                filter = label(names[i], 11f, COLOR_MUTED, true);
                filter.setPadding(dp(15), 0, dp(15), 0); filter.setGravity(Gravity.CENTER);
                filter.setFocusable(true); DeviceUi.addRemoteFocusStyle(filter);
                filter.setTag("filter_" + id);
                filter.setOnClickListener(view -> { selectedShelfId = id; scrollToTop = true; render(); });
                LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-2, dp(31)); params.rightMargin = dp(5);
                filterRow.addView(filter, params);
            }
            filter.setText(names[i]);
            filter.setTextColor(id.equals(selectedShelfId) ? COLOR_BACKGROUND : COLOR_MUTED);
            filter.setBackground(rounded(id.equals(selectedShelfId) ? COLOR_ACCENT : COLOR_BACKGROUND, dp(16)));
        }
    }

    private TorBoxClient.DiscoveryTitle featuredTitle() {
        String id = "all".equals(selectedShelfId) ? "popular" : selectedShelfId;
        List<TorBoxClient.DiscoveryTitle> titles = shelfTitles.get(id);
        if (titles == null || titles.isEmpty()) return null;
        TorBoxClient.DiscoveryTitle title = titles.get(0);
        return detailedTitles.containsKey(title.imdbId) ? detailedTitles.get(title.imdbId) : title;
    }

    private void addHero() {
        final TorBoxClient.DiscoveryTitle featured = featuredTitle();
        FrameLayout hero = new FrameLayout(this); hero.setClipToOutline(true);
        hero.setBackground(rounded(COLOR_SURFACE, dp(22)));
        content.addView(hero, new LinearLayout.LayoutParams(-1, dp(DeviceUi.isTelevision(this) ? 220 : 278)));
        View fallback = new View(this);
        GradientDrawable wash = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{Color.rgb(27, 66, 52), Color.rgb(12, 26, 28), COLOR_BACKGROUND});
        fallback.setBackground(wash); hero.addView(fallback, new FrameLayout.LayoutParams(-1, -1));
        ImageView artwork = new ImageView(this); artwork.setScaleType(ImageView.ScaleType.CENTER_CROP);
        artwork.setVisibility(View.GONE); hero.addView(artwork, new FrameLayout.LayoutParams(-1, -1));
        if (featured != null) {
            String url = featured.backgroundUrl != null ? featured.backgroundUrl : featured.posterUrl;
            if (url != null && url.startsWith("https://")) loadArtwork(artwork, fallback, url);
        }
        View shade = new View(this);
        shade.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x080a1012, 0x990a1012, 0xff0a1012}));
        hero.addView(shade, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout overlay = new LinearLayout(this); overlay.setOrientation(LinearLayout.VERTICAL);
        overlay.setPadding(dp(19), dp(DeviceUi.isTelevision(this) ? 14 : 18), dp(19), dp(DeviceUi.isTelevision(this) ? 14 : 20));
        FrameLayout.LayoutParams overlayParams = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
        hero.addView(overlay, overlayParams);
        TextView eyebrow = label(featured == null ? "YOUR NEXT GOOD WATCH" : "IN THE SPOTLIGHT", 9f, COLOR_ACCENT, true);
        eyebrow.setLetterSpacing(0.15f); overlay.addView(eyebrow);
        TextView name = label(featured == null ? "What are you\nin the mood for?" : featured.title,
                DeviceUi.isTelevision(this) ? 32f : 29f, COLOR_TEXT, true);
        name.setMaxLines(2); name.setEllipsize(TextUtils.TruncateAt.END);
        name.setPadding(0, dp(6), 0, dp(5)); overlay.addView(name);
        if (featured != null) {
            overlay.addView(label((featured.year == null ? "" : featured.year + "  ·  ")
                    + (featured.isSeries() ? "SERIES" : "FILM"), 10f, COLOR_MUTED, true));
            if (!DeviceUi.isTelevision(this) && featured.description != null && !featured.description.isEmpty()) {
                TextView description = label(featured.description, 12f, COLOR_TEXT, false);
                description.setMaxLines(2); description.setEllipsize(TextUtils.TruncateAt.END);
                description.setPadding(0, dp(7), 0, 0); overlay.addView(description);
            }
            LinearLayout actions = new LinearLayout(this); actions.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout.LayoutParams actionsParams = new LinearLayout.LayoutParams(-1, dp(43));
            actionsParams.topMargin = dp(15); overlay.addView(actions, actionsParams);
            TextView open = pillButton("View title  →", true); open.setTag("featured_open");
            open.setOnClickListener(view -> openTitle(featured));
            actions.addView(open, new LinearLayout.LayoutParams(0, -1, 1f));
            TextView save = pillButton(watchStateStore.isWatchlisted(featured.imdbId) ? "✓  Saved" : "＋  Watchlist", false);
            save.setTag("featured_save");
            save.setOnClickListener(view -> { watchStateStore.toggleWatchlist(featured); render(); });
            LinearLayout.LayoutParams saveParams = new LinearLayout.LayoutParams(0, -1, 1f);
            saveParams.leftMargin = dp(9); actions.addView(save, saveParams);
            ensureFeaturedDetails(featured);
        } else {
            TextView detail = label(loadingShelves.isEmpty() ? "A scene, a star, a feeling. Start with a search above."
                    : "Finding something worth watching…", 13f, COLOR_MUTED, false);
            detail.setPadding(0, dp(9), 0, 0); overlay.addView(detail);
        }
    }

    private void ensureFeaturedDetails(TorBoxClient.DiscoveryTitle title) {
        if ((title.description != null && title.backgroundUrl != null) || !requestedDetails.add(title.imdbId)) return;
        final int generation = homeGeneration;
        discoveryExecutor.execute(() -> {
            try {
                TorBoxClient.DiscoveryTitle detailed = client.fetchTitleDetails(title).title;
                runOnUiThread(() -> {
                    if (!isFinishing() && !isDestroyed() && generation == homeGeneration) {
                        detailedTitles.put(title.imdbId, detailed); render();
                    }
                });
            } catch (Exception ignored) { }
        });
    }

    private void addDiscoveryShelf(DiscoveryStore.Shelf shelf) {
        LinearLayout heading = shelfHeading(shelf.title, () -> openShelf(shelf));
        if (shelf.custom) {
            TextView refresh = label("↻", 20f, COLOR_ACCENT, true); refresh.setGravity(Gravity.CENTER);
            refresh.setTag("shelf_refresh_" + shelf.id);
            refresh.setContentDescription("Refresh " + shelf.title + " with AI"); refresh.setFocusable(true);
            refresh.setOnClickListener(view -> loadShelf(shelf, true));
            heading.addView(refresh, new LinearLayout.LayoutParams(dp(36), dp(36)));
            heading.setOnLongClickListener(view -> {
                new AlertDialog.Builder(this).setTitle(shelf.title)
                        .setItems(new String[]{"Refresh AI suggestions", "Remove this shelf"}, (dialog, which) -> {
                            if (which == 0) loadShelf(shelf, true);
                            else { discoveryStore.removeShelf(shelf.id); shelfTitles.remove(shelf.id); render(); }
                        }).show(); return true;
            });
        }
        List<TorBoxClient.DiscoveryTitle> titles = shelfTitles.get(shelf.id);
        if (titles == null || titles.isEmpty()) {
            LinearLayout empty = new LinearLayout(this); empty.setGravity(Gravity.CENTER_VERTICAL);
            empty.setBackground(rounded(COLOR_SURFACE, dp(14))); empty.setPadding(dp(15), dp(10), dp(12), dp(10));
            String message = loadingShelves.contains(shelf.id) ? "Finding your next watch…"
                    : shelfErrors.containsKey(shelf.id) ? shelfErrors.get(shelf.id)
                    : shelf.custom ? "Tap refresh to build this AI shelf." : "Connect to explore this row.";
            TextView label = label(message, 12f, COLOR_MUTED, false); label.setMaxLines(3);
            empty.addView(label, new LinearLayout.LayoutParams(0, -2, 1f));
            if (!loadingShelves.contains(shelf.id)) {
                TextView retry = pillButton("↻", false); retry.setOnClickListener(view -> loadShelf(shelf, true));
                retry.setTag("shelf_retry_" + shelf.id);
                retry.setContentDescription("Refresh " + shelf.title); empty.addView(retry, new LinearLayout.LayoutParams(dp(40), dp(40)));
            }
            content.addView(empty, new LinearLayout.LayoutParams(-1, dp(82))); return;
        }
        HorizontalScrollView scroller = shelfScroller("shelf_" + shelf.id);
        LinearLayout row = shelfRow(scroller);
        for (int i = 0; i < Math.min(14, titles.size()); i++) {
            TorBoxClient.DiscoveryTitle title = titles.get(i);
            View card = discoveryCard(title); card.setTag("shelf_" + shelf.id + '_' + title.imdbId);
            row.addView(card, posterParams());
        }
        addScroller(scroller, posterHeightDp() + 57);
    }

    private View discoveryCard(TorBoxClient.DiscoveryTitle title) {
        return titleCard(title.title, (title.year == null ? "" : title.year)
                + (libraryIndex.contains(title) ? "  ·  In library" : ""), title.posterUrl,
                view -> openTitle(title));
    }

    private View titleCard(String title, String metadata, String posterUrl, View.OnClickListener click) {
        LinearLayout card = new LinearLayout(this); card.setOrientation(LinearLayout.VERTICAL);
        card.setFocusable(true); card.setClickable(true); card.setTag("title_" + title);
        card.setContentDescription("Open " + title); card.setOnClickListener(click); DeviceUi.addRemoteFocusStyle(card);
        FrameLayout poster = new FrameLayout(this); poster.setClipToOutline(true);
        poster.setBackground(rounded(posterColour(title), dp(13)));
        TextView initials = label(initials(title), 24f, COLOR_TEXT, true); initials.setGravity(Gravity.CENTER);
        poster.addView(initials, new FrameLayout.LayoutParams(-1, -1));
        ImageView image = new ImageView(this); image.setScaleType(ImageView.ScaleType.CENTER_CROP); image.setVisibility(View.GONE);
        poster.addView(image, new FrameLayout.LayoutParams(-1, -1));
        if (posterUrl != null && posterUrl.startsWith("https://")) loadArtwork(image, initials, posterUrl);
        card.addView(poster, new LinearLayout.LayoutParams(-1, dp(posterHeightDp())));
        TextView name = label(title, 11f, COLOR_TEXT, true); name.setMaxLines(1); name.setEllipsize(TextUtils.TruncateAt.END);
        name.setPadding(dp(1), dp(7), 0, 0); card.addView(name);
        if (metadata != null && !metadata.isEmpty()) {
            TextView meta = label(metadata, 9f, COLOR_MUTED, false); meta.setMaxLines(1);
            meta.setEllipsize(TextUtils.TruncateAt.END); meta.setPadding(dp(1), dp(2), 0, 0); card.addView(meta);
        }
        return card;
    }

    private void addHistoryShelf(String heading, List<WatchStateStore.Record> records, boolean progress) {
        shelfHeading(heading, null);
        HorizontalScrollView scroller = shelfScroller("continue"); LinearLayout row = shelfRow(scroller);
        for (int i = 0; i < Math.min(8, records.size()); i++) {
            WatchStateStore.Record record = records.get(i);
            TorBoxClient.DiscoveryTitle metadata = libraryIndex.titleById(record.imdbId);
            FrameLayout card = new FrameLayout(this); card.setClipToOutline(true);
            card.setBackground(rounded(COLOR_SURFACE, dp(15))); card.setFocusable(true); card.setClickable(true);
            card.setTag("continue_" + record.key); DeviceUi.addRemoteFocusStyle(card);
            card.setOnClickListener(view -> openHistory(record));
            TextView placeholder = label("", 12, COLOR_MUTED, false);
            card.addView(placeholder, new FrameLayout.LayoutParams(-1, -1));
            ImageView art = new ImageView(this); art.setScaleType(ImageView.ScaleType.CENTER_CROP); art.setVisibility(View.GONE);
            card.addView(art, new FrameLayout.LayoutParams(-1, -1));
            if (metadata != null) {
                String url = metadata.backgroundUrl != null ? metadata.backgroundUrl : metadata.posterUrl;
                if (url != null && url.startsWith("https://")) loadArtwork(art, placeholder, url);
            }
            View shade = new View(this); shade.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                    new int[]{0x55141d1f, 0xef141d1f, 0xff141d1f})); card.addView(shade, new FrameLayout.LayoutParams(-1, -1));
            LinearLayout info = new LinearLayout(this); info.setOrientation(LinearLayout.VERTICAL); info.setPadding(dp(14), dp(12), dp(14), dp(13));
            card.addView(info, new FrameLayout.LayoutParams(-1, -1));
            String episode = record.season >= 0 && record.episode > 0
                    ? "S" + record.season + " · E" + record.episode : "CONTINUE WATCHING";
            info.addView(label(episode, 9f, COLOR_ACCENT, true));
            TextView title = label(metadata == null ? cleanHistoryTitle(record) : metadata.title, 16f, COLOR_TEXT, true);
            title.setMaxLines(2); title.setEllipsize(TextUtils.TruncateAt.END);
            info.addView(title, new LinearLayout.LayoutParams(-1, 0, 1f));
            ProgressBar bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
            bar.setMax(100); bar.setProgress(record.progressPercent());
            bar.setProgressTintList(ColorStateList.valueOf(COLOR_ACCENT)); bar.setProgressBackgroundTintList(ColorStateList.valueOf(COLOR_RAISED));
            info.addView(bar, new LinearLayout.LayoutParams(-1, dp(3)));
            TextView remaining = label(record.progressPercent() + "% watched", 9f, COLOR_MUTED, false);
            remaining.setPadding(0, dp(6), 0, 0); info.addView(remaining);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dp(225), dp(137)); params.rightMargin = dp(11);
            row.addView(card, params);
        }
        addScroller(scroller, 141);
    }

    static String cleanHistoryTitle(WatchStateStore.Record record) {
        String raw = record.seriesTitle == null ? record.title : record.seriesTitle;
        TorBoxClient.MediaFile file = new TorBoxClient.MediaFile(TorBoxClient.Source.TORRENTS,
                "history", "history", raw, raw, record.mime, 0L);
        List<LibraryCatalog.TitleGroup> grouped = LibraryCatalog.group(Collections.singletonList(file));
        return grouped.isEmpty() ? raw : grouped.get(0).displayTitle();
    }

    private void addWatchlistShelf(List<WatchStateStore.WatchlistItem> items) {
        shelfHeading("Your watchlist", null);
        HorizontalScrollView scroller = shelfScroller("watchlist"); LinearLayout row = shelfRow(scroller);
        for (int i = 0; i < Math.min(14, items.size()); i++) {
            WatchStateStore.WatchlistItem item = items.get(i);
            row.addView(titleCard(item.title, item.year, item.posterUrl, view -> openTitle(item.asDiscoveryTitle())), posterParams());
        }
        addScroller(scroller, posterHeightDp() + 57);
    }

    private void addNextEpisodesShelf() {
        shelfHeading("Up next", null);
        HorizontalScrollView scroller = shelfScroller("next"); LinearLayout row = shelfRow(scroller);
        for (NextEpisodeItem item : nextEpisodes) row.addView(titleCard(item.title.title,
                "S" + item.episode.season + " · E" + item.episode.episode, item.title.posterUrl,
                view -> startActivity(titleIntent(item.title)
                        .putExtra(TorBoxActivity.EXTRA_OPEN_SEASON, item.episode.season)
                        .putExtra(TorBoxActivity.EXTRA_OPEN_EPISODE, item.episode.episode))), posterParams());
        addScroller(scroller, posterHeightDp() + 57);
    }

    private LinearLayout shelfHeading(String text, Runnable seeAll) {
        LinearLayout row = new LinearLayout(this); row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, dp(40));
        params.topMargin = dp(17); params.bottomMargin = dp(5); content.addView(row, params);
        TextView heading = label(text, 18f, COLOR_TEXT, true); heading.setMaxLines(1);
        heading.setEllipsize(TextUtils.TruncateAt.END); row.addView(heading, new LinearLayout.LayoutParams(0, -1, 1f));
        if (seeAll != null) {
            TextView more = label("See all  ›", 10f, COLOR_MUTED, true); more.setPadding(dp(8), 0, dp(2), 0);
            more.setTag("seeall_" + text);
            more.setFocusable(true); more.setOnClickListener(view -> seeAll.run()); DeviceUi.addRemoteFocusStyle(more);
            row.addView(more, new LinearLayout.LayoutParams(-2, dp(36)));
        }
        return row;
    }

    private HorizontalScrollView shelfScroller(String id) {
        HorizontalScrollView scroller = new HorizontalScrollView(this);
        scroller.setHorizontalScrollBarEnabled(false); scroller.setClipToPadding(false); scroller.setTag(id);
        return scroller;
    }

    private LinearLayout shelfRow(HorizontalScrollView scroll) {
        LinearLayout row = new LinearLayout(this); row.setOrientation(LinearLayout.HORIZONTAL);
        scroll.addView(row, new HorizontalScrollView.LayoutParams(-2, -1)); return row;
    }

    private void addScroller(HorizontalScrollView scroll, int height) {
        content.addView(scroll, new LinearLayout.LayoutParams(-1, dp(height)));
        Integer saved = horizontalPositions.get((String) scroll.getTag());
        if (saved != null) scroll.post(() -> scroll.scrollTo(saved, 0));
    }

    private LinearLayout.LayoutParams posterParams() {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dp(posterWidthDp()), dp(posterHeightDp() + 54));
        params.rightMargin = dp(11); return params;
    }

    private void loadDiscoveryShelves(boolean forceCatalogueRefresh) {
        for (DiscoveryStore.Shelf shelf : discoveryStore.shelves()) {
            if (shelf.enabled) loadShelf(shelf, forceCatalogueRefresh && !shelf.custom);
        }
    }

    private void loadShelf(DiscoveryStore.Shelf shelf, boolean explicitRefresh) {
        if (!loadingShelves.add(shelf.id)) return;
        shelfErrors.remove(shelf.id); render();
        final int generation = homeGeneration;
        final DiscoveryStore store = discoveryStore;
        final AiSearchConfigStore.Config config = aiConfig;
        discoveryExecutor.execute(() -> {
            DiscoveryStore.Entry result = null; String failure = null;
            try { result = new HomeDiscovery(client, ai, store).load(shelf, config, explicitRefresh); }
            catch (Exception error) { failure = error.getMessage(); }
            final DiscoveryStore.Entry completed = result; final String message = failure;
            runOnUiThread(() -> {
                if (generation != homeGeneration || isFinishing() || isDestroyed()) return;
                loadingShelves.remove(shelf.id);
                if (completed != null) shelfTitles.put(shelf.id, completed.titles);
                if (message != null) shelfErrors.put(shelf.id, message);
                render();
                if (explicitRefresh && message != null) Toast.makeText(this, message, Toast.LENGTH_LONG).show();
            });
        });
    }

    private void openShelf(DiscoveryStore.Shelf shelf) {
        DiscoveryStore.Entry entry = discoveryStore.peek(shelf.cacheKey());
        if (entry == null || entry.titles.isEmpty()) { loadShelf(shelf, true); return; }
        startActivity(new Intent(this, TorBoxActivity.class)
                .putExtra(TorBoxActivity.EXTRA_HOME_SHELF_KEY, shelf.cacheKey())
                .putExtra(TorBoxActivity.EXTRA_HOME_SHELF_TITLE, shelf.title));
    }

    private void showCreateShelf() {
        LinearLayout fields = new LinearLayout(this); fields.setOrientation(LinearLayout.VERTICAL);
        fields.setPadding(dp(22), dp(8), dp(22), 0);
        EditText name = new EditText(this); name.setSingleLine(true); name.setHint("Shelf name, e.g. Sunday chills"); fields.addView(name);
        EditText prompt = new EditText(this); prompt.setHint("What belongs here? E.g. popular horror films from 2026");
        prompt.setMinLines(2); prompt.setMaxLines(4); fields.addView(prompt);
        enableTvTextEntry(name, "Shelf name"); enableTvTextEntry(prompt, "What belongs on this shelf?");
        TextView note = label("AI runs when you create or refresh this shelf. Opening Home uses your saved picks.", 12, COLOR_MUTED, false);
        note.setPadding(0, dp(9), 0, dp(4)); fields.addView(note);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("Create your own shelf").setView(fields)
                .setNegativeButton("Cancel", null).setPositiveButton("Create shelf", null).create();
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            try {
                if (aiConfig == null) throw new IllegalArgumentException("Add your AI key in Search first.");
                DiscoveryStore.Shelf shelf = discoveryStore.addShelf(name.getText().toString(), prompt.getText().toString());
                dialog.dismiss(); selectedShelfId = "all"; loadShelf(shelf, true);
            } catch (Exception error) { prompt.setError(error.getMessage()); }
        }));
        dialog.show();
    }

    private void enableTvTextEntry(EditText field, String title) {
        if (!DeviceUi.isTelevision(this)) return;
        field.setShowSoftInputOnFocus(false); DeviceUi.addRemoteFocusStyle(field);
        field.setOnClickListener(view -> TvKeyboardDialog.show(this, title, field.getText().toString(),
                false, false, value -> field.setText(value)));
    }

    private void showShelfChoices() {
        List<DiscoveryStore.Shelf> shelves = discoveryStore.shelves();
        String[] names = new String[shelves.size()]; boolean[] selected = new boolean[shelves.size()];
        for (int i = 0; i < shelves.size(); i++) { names[i] = shelves.get(i).title; selected[i] = shelves.get(i).enabled; }
        new AlertDialog.Builder(this).setTitle("Your home rows")
                .setMultiChoiceItems(names, selected, (dialog, which, enabled) -> {
                    discoveryStore.setEnabled(shelves.get(which).id, enabled);
                }).setPositiveButton("Done", (dialog, which) -> { render(); loadDiscoveryShelves(false); }).show();
    }

    private void showRecentSearches() {
        List<String> recent = discoveryStore.recentQueries();
        if (recent.isEmpty()) { Toast.makeText(this, "Your recent searches will appear here.", Toast.LENGTH_SHORT).show(); return; }
        new AlertDialog.Builder(this).setTitle("Recent searches")
                .setItems(recent.toArray(new String[0]), (dialog, which) -> openSearch(recent.get(which)))
                .setNeutralButton("Clear history", (dialog, which) -> discoveryStore.clearHistory()).setNegativeButton("Close", null).show();
    }

    private void loadNextEpisodes() {
        if (nextEpisodesLoading) {
            return;
        }
        final String profileId = new ProfileStore(this).active().id;
        final List<WatchStateStore.Record> history = watchStateStore.recent();
        nextEpisodesLoading = true;
        discoveryExecutor.execute(new Runnable() {
            @Override
            public void run() {
                List<NextEpisodeItem> found = new ArrayList<>();
                Set<String> seenSeries = new HashSet<>();
                for (WatchStateStore.Record record : history) {
                    if (found.size() >= 8) {
                        break;
                    }
                    if (!record.isComplete()
                            || record.imdbId == null
                            || record.seriesTitle == null
                            || record.season < 0
                            || record.episode < 1
                            || !seenSeries.add(record.imdbId)) {
                        continue;
                    }
                    try {
                        TorBoxClient.TitleDetails details = client.fetchTitleDetails(
                                new TorBoxClient.DiscoveryTitle(
                                        record.imdbId,
                                        "series",
                                        record.seriesTitle,
                                        null,
                                        null,
                                        null,
                                        null));
                        TorBoxClient.EpisodeMetadata next = nextEpisode(
                                details.episodes, record.season, record.episode);
                        if (next != null) {
                            found.add(new NextEpisodeItem(details.title, next));
                        }
                    } catch (Exception ignored) {
                        // One unavailable guide should not hide other Next Episode items.
                    }
                }
                final List<NextEpisodeItem> completed = found;
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        nextEpisodesLoading = false;
                        if (!isFinishing()
                                && TextUtils.equals(
                                        profileId, new ProfileStore(HomeActivity.this).active().id)) {
                            nextEpisodes = completed;
                            render();
                        }
                    }
                });
            }
        });
    }

    private static TorBoxClient.EpisodeMetadata nextEpisode(
            List<TorBoxClient.EpisodeMetadata> episodes,
            int currentSeason,
            int currentEpisode) {
        long current = (long) currentSeason * 100_000L + currentEpisode;
        TorBoxClient.EpisodeMetadata next = null;
        long nextOrder = Long.MAX_VALUE;
        for (TorBoxClient.EpisodeMetadata candidate : episodes) {
            long order = (long) candidate.season * 100_000L + candidate.episode;
            if (order > current && order < nextOrder) {
                next = candidate;
                nextOrder = order;
            }
        }
        return next;
    }

    private void openHistory(WatchStateStore.Record record) {
        if (record.uri != null) {
            Intent play = new Intent(this, MainActivity.class)
                    .setAction(MainActivity.ACTION_RESUME_LOCAL)
                    .putExtra(MainActivity.EXTRA_INTERNAL_URI, record.uri)
                    .putExtra(MainActivity.EXTRA_INTERNAL_TITLE, record.title)
                    .putExtra(MainActivity.EXTRA_INTERNAL_MIME, record.mime)
                    .putExtra(MainActivity.EXTRA_INTERNAL_SOURCE, record.source)
                    .putExtra(MainActivity.EXTRA_INTERNAL_POSITION, record.positionMs)
                    .putExtra(SeriesAutoplay.EXTRA_IMDB_ID, record.imdbId)
                    .putExtra(SeriesAutoplay.EXTRA_TITLE, record.seriesTitle)
                    .putExtra(SeriesAutoplay.EXTRA_SEASON, record.season)
                    .putExtra(SeriesAutoplay.EXTRA_EPISODE, record.episode);
            startActivity(play);
            return;
        }
        if (record.imdbId != null) {
            Intent title = titleIntent(
                    new TorBoxClient.DiscoveryTitle(
                            record.imdbId,
                            record.seriesTitle == null ? "movie" : "series",
                            record.seriesTitle == null ? record.title : record.seriesTitle,
                            null,
                            null,
                            null,
                            null));
            startActivity(title);
            return;
        }
        Toast.makeText(this,
                "This online stream expired. Find it again from Search.",
                Toast.LENGTH_LONG).show();
    }

    private void openTitle(TorBoxClient.DiscoveryTitle title) {
        startActivity(titleIntent(title));
    }

    private Intent titleIntent(TorBoxClient.DiscoveryTitle title) {
        return new Intent(this, TorBoxActivity.class)
                .putExtra(TorBoxActivity.EXTRA_OPEN_IMDB_ID, title.imdbId)
                .putExtra(TorBoxActivity.EXTRA_OPEN_MEDIA_TYPE, title.mediaType)
                .putExtra(TorBoxActivity.EXTRA_OPEN_TITLE, title.title)
                .putExtra(TorBoxActivity.EXTRA_OPEN_YEAR, title.year)
                .putExtra(TorBoxActivity.EXTRA_OPEN_DESCRIPTION, title.description)
                .putExtra(TorBoxActivity.EXTRA_OPEN_POSTER, title.posterUrl)
                .putExtra(TorBoxActivity.EXTRA_OPEN_BACKGROUND, title.backgroundUrl);
    }

    private void openSearch(String query) {
        Intent intent = new Intent(this, TorBoxActivity.class);
        if (query != null && query.trim().length() >= 2) {
            intent.putExtra(TorBoxActivity.EXTRA_SEARCH_QUERY, query.trim());
        }
        startActivity(intent);
    }

    private void chooseFile() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType("*/*")
                .putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"audio/*", "video/*"})
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                        | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        try {
            startActivityForResult(intent, REQUEST_OPEN_MEDIA);
        } catch (RuntimeException error) {
            Toast.makeText(this, "No file picker is available.", Toast.LENGTH_LONG).show();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQUEST_OPEN_MEDIA || resultCode != RESULT_OK
                || data == null || data.getData() == null) {
            return;
        }
        Uri uri = data.getData();
        try {
            getContentResolver().takePersistableUriPermission(
                    uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
        } catch (RuntimeException ignored) {
            // Session access remains usable for providers without persistent grants.
        }
        startActivity(new Intent(this, MainActivity.class)
                .setAction(Intent.ACTION_VIEW)
                .setDataAndType(uri, data.getType())
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                        | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION));
    }

    private void loadArtwork(
            final ImageView target,
            final View placeholder,
            final String url) {
        Bitmap memory = artworkMemory.get(url);
        if (memory != null) {
            target.setImageBitmap(memory);
            target.setVisibility(View.VISIBLE);
            placeholder.setVisibility(View.GONE);
            return;
        }
        artworkExecutor.execute(new Runnable() {
            @Override
            public void run() {
                Bitmap bitmap = readArtworkCache(url);
                if (bitmap == null) {
                    bitmap = downloadArtwork(url);
                }
                final Bitmap result = bitmap;
                if (result != null) {
                    artworkMemory.put(url, result);
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            if (!isFinishing() && !isDestroyed()) {
                                target.setImageBitmap(result);
                                target.setVisibility(View.VISIBLE);
                                placeholder.setVisibility(View.GONE);
                            }
                        }
                    });
                }
            }
        });
    }

    private Bitmap downloadArtwork(String value) {
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) new URL(value).openConnection();
            connection.setConnectTimeout(8_000);
            connection.setReadTimeout(15_000);
            connection.setInstanceFollowRedirects(false);
            connection.setRequestProperty("User-Agent", "PlainPlayer/3.2.7 Android");
            if (connection.getResponseCode() < 200 || connection.getResponseCode() >= 300) {
                return null;
            }
            try (InputStream input = new BufferedInputStream(connection.getInputStream());
                 ByteArrayOutputStream output = new ByteArrayOutputStream()) {
                byte[] buffer = new byte[8192];
                int total = 0;
                int count;
                while ((count = input.read(buffer)) != -1) {
                    total += count;
                    if (total > 5 * 1024 * 1024) {
                        return null;
                    }
                    output.write(buffer, 0, count);
                }
                byte[] bytes = output.toByteArray();
                Bitmap bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
                if (bitmap != null) {
                    writeArtworkCache(value, bytes);
                }
                return bitmap;
            }
        } catch (Exception ignored) {
            return null;
        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
    }

    private Bitmap readArtworkCache(String url) {
        File file = artworkFile(url);
        if (!file.isFile()) {
            return null;
        }
        try (FileInputStream input = new FileInputStream(file)) {
            return BitmapFactory.decodeStream(input);
        } catch (Exception ignored) {
            return null;
        }
    }

    private void writeArtworkCache(String url, byte[] bytes) {
        File file = artworkFile(url);
        File parent = file.getParentFile();
        if (parent == null || (!parent.isDirectory() && !parent.mkdirs())) {
            return;
        }
        try (FileOutputStream output = new FileOutputStream(file)) {
            output.write(bytes);
        } catch (Exception ignored) {
            // Artwork can always be fetched again.
        }
    }

    private File artworkFile(String url) {
        return new File(new File(getCacheDir(), "home_artwork"),
                Integer.toHexString(url.hashCode()) + ".img");
    }

    private TextView label(String text, float size, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextSize(size);
        view.setTextColor(color);
        view.setGravity(Gravity.CENTER_VERTICAL);
        if (bold) {
            view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        }
        return view;
    }

    private TextView pillButton(String text, boolean accent) {
        TextView button = label(text, 11f, accent ? COLOR_BACKGROUND : COLOR_TEXT, true);
        button.setGravity(Gravity.CENTER);
        button.setPadding(dp(11), 0, dp(11), 0);
        button.setBackground(rounded(accent ? COLOR_ACCENT : COLOR_RAISED, dp(18)));
        button.setClickable(true);
        button.setFocusable(true);
        DeviceUi.addRemoteFocusStyle(button);
        return button;
    }

    private GradientDrawable rounded(int color, float radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(radius);
        return drawable;
    }

    private int posterWidthDp() {
        return DeviceUi.isTelevision(this) ? 138 : 112;
    }

    private int posterHeightDp() {
        return Math.round(posterWidthDp() * 1.48f);
    }

    private int posterColour(String value) {
        int hash = value == null ? 0 : value.hashCode();
        int red = 35 + Math.abs(hash & 0x3f);
        int green = 45 + Math.abs((hash >> 6) & 0x3f);
        int blue = 55 + Math.abs((hash >> 12) & 0x4f);
        return Color.rgb(Math.min(115, red), Math.min(125, green), Math.min(135, blue));
    }

    private String initials(String title) {
        if (title == null || title.trim().isEmpty()) {
            return "PP";
        }
        String[] words = title.trim().split("\\s+");
        StringBuilder initials = new StringBuilder();
        for (String word : words) {
            if (!word.isEmpty() && Character.isLetterOrDigit(word.charAt(0))) {
                initials.append(Character.toUpperCase(word.charAt(0)));
            }
            if (initials.length() >= 2) {
                break;
            }
        }
        return initials.length() == 0 ? "PP" : initials.toString();
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
