package com.plainplayer.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.DownloadManager;
import android.content.ActivityNotFoundException;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.net.VpnService;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.LruCache;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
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

import androidx.media3.common.util.UnstableApi;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Optional TorBox v1 browser for streaming and app-private offline downloads. */
@UnstableApi
public final class TorBoxActivity extends Activity {
    static final String EXTRA_OPEN_IMDB_ID = "com.plainplayer.app.extra.OPEN_IMDB_ID";
    static final String EXTRA_RETURN_TO_CALLER = "com.plainplayer.app.extra.RETURN_TO_CALLER";
    static final String EXTRA_OPEN_MEDIA_TYPE = "com.plainplayer.app.extra.OPEN_MEDIA_TYPE";
    static final String EXTRA_OPEN_TITLE = "com.plainplayer.app.extra.OPEN_TITLE";
    static final String EXTRA_OPEN_YEAR = "com.plainplayer.app.extra.OPEN_YEAR";
    static final String EXTRA_OPEN_DESCRIPTION = "com.plainplayer.app.extra.OPEN_DESCRIPTION";
    static final String EXTRA_OPEN_POSTER = "com.plainplayer.app.extra.OPEN_POSTER";
    static final String EXTRA_OPEN_BACKGROUND = "com.plainplayer.app.extra.OPEN_BACKGROUND";
    static final String EXTRA_OPEN_SEASON = "com.plainplayer.app.extra.OPEN_SEASON";
    static final String EXTRA_OPEN_EPISODE = "com.plainplayer.app.extra.OPEN_EPISODE";
    static final String EXTRA_SEARCH_QUERY = "com.plainplayer.app.extra.SEARCH_QUERY";
    static final String EXTRA_OPEN_TAB = "com.plainplayer.app.extra.OPEN_TAB";
    static final String EXTRA_HOME_SHELF_KEY = "com.plainplayer.app.extra.HOME_SHELF_KEY";
    static final String EXTRA_HOME_SHELF_TITLE = "com.plainplayer.app.extra.HOME_SHELF_TITLE";
    private static final int REQUEST_CHOOSE_POSTER = 2001;
    private static final int REQUEST_VPN_PERMISSION = 2002;
    private static final int REQUEST_OPEN_MEDIA = 2003;
    private static final int COLOR_BACKGROUND = Color.rgb(11, 15, 18);
    private static final int COLOR_SURFACE = Color.rgb(21, 27, 32);
    private static final int COLOR_SURFACE_RAISED = Color.rgb(29, 37, 43);
    private static final int COLOR_ACCENT = Color.rgb(133, 242, 138);
    private static final int COLOR_TEXT = Color.WHITE;
    private static final int COLOR_MUTED = Color.rgb(154, 166, 173);
    private static final int COLOR_DANGER = Color.rgb(255, 132, 132);

    private static final int TAB_ALL = 0;
    private static final int TAB_TORRENTS = 1;
    private static final int TAB_USENET = 2;
    private static final int TAB_WEB = 3;
    private static final int TAB_DISCOVER = 4;
    private static final int TAB_OFFLINE = 5;
    private static final int HOME_SECTION_LIMIT = 16;
    private static final int POSTER_GRID_BATCH = 80;
    private static final int TITLE_FILE_BATCH = 60;
    private static final int METADATA_LOOKUP_BUDGET = 48;
    private static final int SERIES_AUTOPLAY_QUEUE_LIMIT = 50;
    private static final long DISCOVERY_SEARCH_DEBOUNCE_MS = 500L;
    private static final int UNSELECTED_SEASON = Integer.MIN_VALUE;
    private static final String LIBRARY_PREFS = SeriesAutoplay.PREFS;
    private static final String PREF_RECENT_TITLES = "recent_title_keys";
    private static final String CATEGORY_HOME = "home";
    private static final String CATEGORY_MOVIES = "movies";
    private static final String CATEGORY_SERIES = "series";
    private static final String CATEGORY_AUDIO = "audio";

    private final TorBoxClient client = new TorBoxClient();
    private final AiSearchClient aiSearchClient = new AiSearchClient();
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final ExecutorService discoveryExecutor = Executors.newFixedThreadPool(2);
    private final ExecutorService metadataExecutor = Executors.newFixedThreadPool(2);
    private final ExecutorService posterExecutor = Executors.newFixedThreadPool(3);
    private final Handler discoverySearchHandler = new Handler(Looper.getMainLooper());
    private final DiscoverySearchState discoverySearchState = new DiscoverySearchState();
    private final List<TextView> tabViews = new ArrayList<>();
    private final List<Integer> tabIds = new ArrayList<>();
    private final Map<String, List<PosterBinding>> posterBindings = new HashMap<>();
    private final Set<String> metadataRequestsInFlight = new HashSet<>();
    private final Set<String> metadataUnavailableKeys = new HashSet<>();
    private final Map<String, TorBoxClient.TitleDetails> titleDetailCache = new HashMap<>();
    private final Set<String> titleDetailRequestsInFlight = new HashSet<>();
    private final Map<String, String> titleDetailErrors = new HashMap<>();
    private final LruCache<String, Bitmap> posterMemoryCache =
            new LruCache<String, Bitmap>(12 * 1024 * 1024) {
                @Override
                protected int sizeOf(String key, Bitmap bitmap) {
                    return bitmap.getByteCount();
                }
            };

    private TorBoxTokenStore tokenStore;
    private AiSearchConfigStore aiSearchStore;
    private AiSearchConfigStore.Config aiSearchConfig;
    private VpnConfigStore vpnConfigStore;
    private PlainVpnManager vpnManager;
    private DiscoveryStore discoveryStore;
    private LibraryIndex libraryIndex;
    private SharedPreferences libraryPreferences;
    private String token;
    private int currentTab = TAB_DISCOVER;
    private int requestGeneration;
    private int loadedTab = -1;
    private String loadedScope = "your TorBox library";
    private String libraryQuery = "";
    private String discoveryQuery = "";
    private String lastDiscoveryQuery = "";
    private TorBoxClient.DiscoveryTitle selectedDiscoveryTitle;
    private int selectedSeason;
    private int selectedEpisode;
    private String discoveryReturnTitleKey;
    private int discoveryReturnTab = TAB_ALL;
    private int discoveryReturnSeason = UNSELECTED_SEASON;
    private LibraryCatalog.TitleGroup discoveryReturnSearchTitle;
    private boolean changingSearchText;
    private boolean discoverySearchInFlight;
    private boolean showingAiSettings;
    private boolean lastSearchUsedOnlineAi;
    private String smartSearchStatus;
    private String lastAiSearchError;
    private SmartSearch.Plan activeSearchPlan;
    private Runnable pendingDiscoverySearch;
    private boolean refreshSavedSearch;
    private boolean initialTorBoxStarted;
    private boolean waitingForVpn;
    private List<TorBoxClient.MediaFile> loadedFiles = new ArrayList<>();
    private List<LibraryCatalog.TitleGroup> loadedTitles = new ArrayList<>();
    private List<LibraryCatalog.TitleGroup> allLoadedTitles = new ArrayList<>();
    private LibraryCatalog.TitleGroup selectedLibraryTitle;
    private boolean selectedTitleFromDiscovery;
    private boolean finishWhenTitleClosed;
    private int selectedTitleFileLimit = TITLE_FILE_BATCH;
    private int selectedDetailSeason = UNSELECTED_SEASON;
    private String activeLibraryCategory = CATEGORY_HOME;
    private int posterGridLimit = POSTER_GRID_BATCH;
    private int metadataLookupBudget;
    private String pendingPosterTitleKey;
    private List<TorBoxDownloads.DownloadRecord> loadedDownloads = new ArrayList<>();
    private List<TorBoxClient.DiscoveryTitle> discoveryTitles = new ArrayList<>();
    private List<TorBoxClient.DiscoveryResult> discoveryResults = new ArrayList<>();

    private TextView headerStatus;
    private TextView headerTitle;
    private TextView tokenButton;
    private LinearLayout appHeader;
    private LinearLayout browserActions;
    private HorizontalScrollView tabsScroller;
    private TextView filterButton;
    private TextView refreshButton;
    private LinearLayout searchBar;
    private EditText searchInput;
    private TextView aiSearchButton;
    private TextView searchAction;
    private LinearLayout content;
    private ScrollView contentScroll;
    private LinearLayout bottomNavigation;
    private View detailEpisodeAnchor;
    private TextView selectedSeasonTabView;
    private final PlainVpnManager.Listener vpnListener =
            new PlainVpnManager.Listener() {
                @Override
                public void onVpnStatusChanged(PlainVpnManager.Status status, String detail) {
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            if (isFinishing()) return;
                            if (waitingForVpn && status == PlainVpnManager.Status.CONNECTED) {
                                waitingForVpn = false;
                                startInitialTorBoxContent();
                            } else if (waitingForVpn
                                    && status == PlainVpnManager.Status.ERROR) {
                                waitingForVpn = false;
                                showVpnGateError(detail);
                            }
                        }
                    });
                }
            };

    private static final class PosterBinding {
        final LibraryCatalog.TitleGroup title;
        final ImageView poster;
        final TextView placeholder;
        final TextView titleText;
        final TextView metadataText;
        final TextView descriptionText;

        PosterBinding(
                LibraryCatalog.TitleGroup title,
                ImageView poster,
                TextView placeholder,
                TextView titleText,
                TextView metadataText,
                TextView descriptionText) {
            this.title = title;
            this.poster = poster;
            this.placeholder = placeholder;
            this.titleText = titleText;
            this.metadataText = metadataText;
            this.descriptionText = descriptionText;
        }
    }

    private static final class ResolvedPlaybackQueue {
        final ArrayList<String> uris = new ArrayList<>();
        final ArrayList<String> titles = new ArrayList<>();
        final ArrayList<String> mimeTypes = new ArrayList<>();
        final ArrayList<String> sources = new ArrayList<>();
        final ArrayList<String> seriesImdbIds = new ArrayList<>();
        final ArrayList<String> seriesTitles = new ArrayList<>();
        final ArrayList<Integer> seriesSeasons = new ArrayList<>();
        final ArrayList<Integer> seriesEpisodes = new ArrayList<>();
        final ArrayList<TorBoxClient.MediaFile> mediaFiles = new ArrayList<>();

        void add(
                TorBoxClient.MediaFile mediaFile,
                String uri,
                TorBoxClient.DiscoveryTitle seriesMetadata) {
            uris.add(uri);
            titles.add(mediaFile.name);
            mimeTypes.add(mediaFile.mimeType);
            sources.add("Series autoplay • TorBox");
            LibraryCatalog.EpisodeNumber number = LibraryCatalog.episodeNumber(mediaFile);
            boolean identifiedSeries = seriesMetadata != null
                    && seriesMetadata.isSeries() && number != null;
            seriesImdbIds.add(seriesMetadata != null && (!seriesMetadata.isSeries() || identifiedSeries) ? seriesMetadata.imdbId : "");
            seriesTitles.add(seriesMetadata != null ? seriesMetadata.title : "");
            seriesSeasons.add(identifiedSeries ? number.season : -1);
            seriesEpisodes.add(identifiedSeries ? number.episode : 0);
            mediaFiles.add(mediaFile);
        }

        int size() {
            return uris.size();
        }

        int seriesEpisodeAt(int index) {
            return index >= 0 && index < seriesEpisodes.size()
                    ? seriesEpisodes.get(index) : 0;
        }

        void setEpisode(
                int index,
                TorBoxClient.DiscoveryTitle metadata,
                int season,
                int episode) {
            if (metadata == null || !metadata.isSeries()
                    || index < 0 || index >= size()) {
                return;
            }
            seriesImdbIds.set(index, metadata.imdbId);
            seriesTitles.set(index, metadata.title);
            seriesSeasons.set(index, season);
            seriesEpisodes.set(index, episode);
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        tokenStore = new TorBoxTokenStore(this);
        aiSearchStore = new AiSearchConfigStore(this);
        aiSearchConfig = aiSearchStore.load();
        discoveryStore = new DiscoveryStore(this);
        libraryIndex = new LibraryIndex(this);
        libraryPreferences = getSharedPreferences(LIBRARY_PREFS, MODE_PRIVATE);
        vpnConfigStore = new VpnConfigStore(this);
        vpnManager = PlainVpnManager.getInstance(this);
        vpnManager.addListener(vpnListener);
        token = tokenStore.load();
        configureWindow();
        buildInterface();
        beginInitialTorBoxContent();
    }

    private void beginInitialTorBoxContent() {
        if (initialTorBoxStarted || waitingForVpn) return;
        if (!vpnConfigStore.hasConfig() || !vpnConfigStore.autoConnectForTorBox()
                || vpnManager.isConnected()) {
            startInitialTorBoxContent();
            return;
        }
        waitingForVpn = true;
        showLoading("Connecting PlainPlayer's private VPN…");
        Intent permission = VpnService.prepare(this);
        if (permission != null) {
            try {
                startActivityForResult(permission, REQUEST_VPN_PERMISSION);
            } catch (RuntimeException error) {
                waitingForVpn = false;
                showVpnGateError("Android could not open VPN permission.");
            }
        } else {
            vpnManager.connect();
        }
    }

    private void startInitialTorBoxContent() {
        if (initialTorBoxStarted) return;
        initialTorBoxStarted = true;
        if (token == null || token.trim().isEmpty()) {
            showTokenEditor(null);
        } else {
            showBrowser();
            loadCurrentTab();
            handleLaunchIntent(getIntent());
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (token != null && !token.trim().isEmpty()) {
            handleLaunchIntent(intent);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        updateBottomNavigation();
        if (!initialTorBoxStarted && !waitingForVpn) {
            beginInitialTorBoxContent();
        } else if (initialTorBoxStarted && vpnConfigStore.hasConfig()
                && vpnConfigStore.autoConnectForTorBox()
                && !vpnManager.isConnected()
                && VpnService.prepare(this) == null) {
            vpnManager.connect();
        }
        RemoteCommandBus.setSearchListener(new RemoteCommandBus.SearchListener() {
            @Override
            public void onRemoteSearch(final String query) {
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        openRemoteSearch(query);
                    }
                });
            }
        });
        if (content != null && currentTab == TAB_OFFLINE && token != null) {
            loadCurrentTab();
        }
    }

    @Override
    protected void onPause() {
        RemoteCommandBus.setSearchListener(null);
        super.onPause();
    }

    @Override
    public void onBackPressed() {
        if (showingAiSettings) {
            closeAiSearchSettings();
            return;
        }
        if (selectedDiscoveryTitle != null) {
            if (returnToLibrarySeries()) {
                return;
            }
            requestGeneration++;
            clearDiscoveryPreparingState();
            selectedDiscoveryTitle = null;
            selectedSeason = 0;
            selectedEpisode = 0;
            discoveryResults.clear();
            renderDiscovery();
            return;
        }
        if (selectedLibraryTitle != null) {
            closeLibraryTitle();
            return;
        }
        if (!CATEGORY_HOME.equals(activeLibraryCategory)
                && currentTab != TAB_DISCOVER
                && currentTab != TAB_OFFLINE) {
            activeLibraryCategory = CATEGORY_HOME;
            posterGridLimit = POSTER_GRID_BATCH;
            renderFilteredFiles();
            return;
        }
        super.onBackPressed();
    }

    @Override
    protected void onDestroy() {
        requestGeneration++;
        if (vpnManager != null) vpnManager.removeListener(vpnListener);
        cancelPendingDiscoverySearch();
        discoverySearchHandler.removeCallbacksAndMessages(null);
        executor.shutdownNow();
        discoveryExecutor.shutdownNow();
        metadataExecutor.shutdownNow();
        posterExecutor.shutdownNow();
        super.onDestroy();
    }

    private void handleLaunchIntent(Intent intent) {
        if (intent == null) {
            return;
        }
        String shelfKey = intent.getStringExtra(EXTRA_HOME_SHELF_KEY);
        if (shelfKey != null) {
            discoveryStore = new DiscoveryStore(this);
            DiscoveryStore.Entry shelf = discoveryStore.peek(shelfKey);
            intent.removeExtra(EXTRA_HOME_SHELF_KEY);
            if (shelf != null && !shelf.titles.isEmpty()) {
                requestGeneration++; cancelPendingDiscoverySearch();
                currentTab = TAB_DISCOVER; loadedTab = TAB_DISCOVER;
                selectedDiscoveryTitle = null; selectedLibraryTitle = null;
                discoveryQuery = shelf.query; lastDiscoveryQuery = shelf.query;
                discoverySearchState.submitted(shelf.query);
                activeSearchPlan = shelf.plan(SmartSearch.parse(shelf.query));
                String heading = intent.getStringExtra(EXTRA_HOME_SHELF_TITLE);
                activeSearchPlan.explanation = heading == null ? shelf.query : heading;
                discoveryTitles = new ArrayList<>(shelf.titles);
                discoverySearchInFlight = false; lastAiSearchError = null;
                smartSearchStatus = shelf.usedAi ? "SAVED AI SHELF  •  VERIFIED TITLES" : "BROWSE  •  CINEMETA";
                showBrowser(); renderDiscovery(); return;
            }
        }
        String requestedTab = intent.getStringExtra(EXTRA_OPEN_TAB);
        if (requestedTab != null) {
            if ("offline".equals(requestedTab)) {
                currentTab = TAB_OFFLINE;
            } else if ("library".equals(requestedTab)) {
                currentTab = TAB_ALL;
            } else if ("torrents".equals(requestedTab)) {
                currentTab = TAB_TORRENTS;
            } else {
                currentTab = TAB_DISCOVER;
            }
            loadedTab = -1;
            selectedLibraryTitle = null;
            selectedDiscoveryTitle = null;
            showBrowser();
            updateTabs();
            configureSearchBar();
            loadCurrentTab();
            intent.removeExtra(EXTRA_OPEN_TAB);
            return;
        }
        String imdbId = intent.getStringExtra(EXTRA_OPEN_IMDB_ID);
        if (imdbId != null && imdbId.matches("tt[0-9]{5,12}")) {
            finishWhenTitleClosed = intent.getBooleanExtra(EXTRA_RETURN_TO_CALLER, false);
            String mediaType = intent.getStringExtra(EXTRA_OPEN_MEDIA_TYPE);
            if (!"series".equals(mediaType)) {
                mediaType = "movie";
            }
            String title = intent.getStringExtra(EXTRA_OPEN_TITLE);
            if (title == null || title.trim().isEmpty()) {
                title = imdbId;
            }
            openDiscoveryTitle(new TorBoxClient.DiscoveryTitle(
                    imdbId,
                    mediaType,
                    title,
                    intent.getStringExtra(EXTRA_OPEN_YEAR),
                    intent.getStringExtra(EXTRA_OPEN_DESCRIPTION),
                    intent.getStringExtra(EXTRA_OPEN_POSTER),
                    intent.getStringExtra(EXTRA_OPEN_BACKGROUND)));
            int requestedSeason = intent.getIntExtra(EXTRA_OPEN_SEASON, -1);
            if (requestedSeason >= 0 && selectedLibraryTitle != null) {
                selectedDetailSeason = requestedSeason;
                renderLibraryTitleDetails();
            }
            if (!finishWhenTitleClosed) intent.removeExtra(EXTRA_OPEN_IMDB_ID);
            return;
        }
        String query = intent.getStringExtra(EXTRA_SEARCH_QUERY);
        if (query != null && query.trim().length() >= 2) {
            openRemoteSearch(query);
            intent.removeExtra(EXTRA_SEARCH_QUERY);
        }
    }

    private void openRemoteSearch(String query) {
        if (query == null || query.trim().length() < 2 || searchInput == null) {
            return;
        }
        selectedLibraryTitle = null;
        selectedDiscoveryTitle = null;
        currentTab = TAB_DISCOVER;
        loadedTab = TAB_DISCOVER;
        showBrowser();
        updateTabs();
        configureSearchBar();
        discoveryQuery = query.trim();
        changingSearchText = true;
        searchInput.setText(discoveryQuery);
        searchInput.setSelection(searchInput.length());
        changingSearchText = false;
        submitDiscoverySearch(true);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQUEST_VPN_PERMISSION) {
            if (resultCode == RESULT_OK) {
                waitingForVpn = true;
                vpnManager.connect();
            } else {
                waitingForVpn = false;
                showVpnGateError("VPN permission was not granted.");
            }
            return;
        }
        if (requestCode == REQUEST_OPEN_MEDIA) {
            if (resultCode != RESULT_OK || data == null || data.getData() == null) return;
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
            return;
        }
        if (requestCode != REQUEST_CHOOSE_POSTER) {
            return;
        }
        if (resultCode != RESULT_OK
                || data == null
                || data.getData() == null
                || pendingPosterTitleKey == null) {
            pendingPosterTitleKey = null;
            return;
        }
        LibraryCatalog.TitleGroup title = titleForKey(pendingPosterTitleKey);
        pendingPosterTitleKey = null;
        if (title == null) {
            Toast.makeText(this, "That title is no longer loaded.", Toast.LENGTH_LONG).show();
            return;
        }
        saveCustomPoster(title, data.getData());
    }

    private void showVpnGateError(String detail) {
        showBrowser();
        content.removeAllViews();
        LinearLayout panel = card();
        panel.addView(label("Private VPN is not connected", 19f, COLOR_TEXT, true));
        TextView message = label(
                (detail == null || detail.trim().isEmpty()
                        ? "PlainPlayer stopped before contacting TorBox."
                        : detail)
                        + "\n\nRetry, review the imported WireGuard configuration, or explicitly continue without VPN for this app session.",
                12f, COLOR_MUTED, false);
        message.setPadding(0, dp(8), 0, dp(12));
        panel.addView(message);
        TextView retry = pillButton("RETRY PRIVATE VPN", true);
        retry.setOnClickListener(view -> beginInitialTorBoxContent());
        panel.addView(retry, new LinearLayout.LayoutParams(-1, dp(46)));
        TextView settings = pillButton("OPEN VPN SETTINGS", false);
        settings.setOnClickListener(view ->
                startActivity(new Intent(this, SettingsActivity.class)));
        LinearLayout.LayoutParams settingsParams = new LinearLayout.LayoutParams(-1, dp(44));
        settingsParams.topMargin = dp(8);
        panel.addView(settings, settingsParams);
        TextView continueDirect = pillButton("CONTINUE WITHOUT VPN THIS SESSION", false);
        continueDirect.setTextColor(COLOR_DANGER);
        continueDirect.setOnClickListener(view -> {
            vpnManager.allowUnprotectedForSession();
            waitingForVpn = false;
            startInitialTorBoxContent();
        });
        LinearLayout.LayoutParams directParams = new LinearLayout.LayoutParams(-1, dp(44));
        directParams.topMargin = dp(8);
        panel.addView(continueDirect, directParams);
        content.addView(panel, matchCardParams());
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
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(COLOR_BACKGROUND);
        final int horizontalPadding = dp(16);
        final int topPadding = dp(7);
        final int bottomPadding = dp(8);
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
        appHeader = header;
        root.addView(header, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(60)));

        TextView back = roundButton("‹", "Back");
        back.setTextSize(30f);
        back.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                if (showingAiSettings) {
                    closeAiSearchSettings();
                } else {
                    finish();
                }
            }
        });
        header.addView(back, new LinearLayout.LayoutParams(dp(42), dp(42)));

        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        titles.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        titleParams.leftMargin = dp(11);
        header.addView(titles, titleParams);

        headerTitle = label("TorBox", 20f, COLOR_TEXT, true);
        titles.addView(headerTitle);
        headerStatus = label("OPTIONAL ONLINE LIBRARY", 10f, COLOR_ACCENT, true);
        headerStatus.setLetterSpacing(0.09f);
        titles.addView(headerStatus);

        tokenButton = pillButton("TOKEN", false);
        tokenButton.setContentDescription("Change TorBox API token");
        tokenButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                showTokenEditor(null);
            }
        });
        header.addView(tokenButton, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(38)));

        LinearLayout browserActions = new LinearLayout(this);
        browserActions.setOrientation(LinearLayout.HORIZONTAL);
        browserActions.setGravity(Gravity.CENTER_VERTICAL);
        this.browserActions = browserActions;
        LinearLayout.LayoutParams actionsParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48));
        actionsParams.bottomMargin = dp(5);
        root.addView(browserActions, actionsParams);

        tabsScroller = new HorizontalScrollView(this);
        tabsScroller.setHorizontalScrollBarEnabled(false);
        tabsScroller.setFillViewport(false);
        LinearLayout tabs = new LinearLayout(this);
        tabs.setOrientation(LinearLayout.HORIZONTAL);
        tabs.setGravity(Gravity.CENTER_VERTICAL);
        tabsScroller.addView(tabs, new HorizontalScrollView.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT));
        browserActions.addView(tabsScroller, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));

        addTab(tabs, "SEARCH", TAB_DISCOVER);
        addTab(tabs, "LIBRARY", TAB_ALL);
        addTab(tabs, "TORRENTS", TAB_TORRENTS);
        addTab(tabs, "OFFLINE", TAB_OFFLINE);

        filterButton = pillButton("FILTER", false);
        filterButton.setTextSize(9f);
        filterButton.setMaxLines(2);
        filterButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                showMediaFilterDialog();
            }
        });
        LinearLayout.LayoutParams filterParams = new LinearLayout.LayoutParams(dp(86), dp(40));
        filterParams.leftMargin = dp(8);
        browserActions.addView(filterButton, filterParams);
        updateFilterButton();

        refreshButton = roundButton("↻", "Refresh library");
        refreshButton.setTextSize(23f);
        refreshButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                if (currentTab == TAB_DISCOVER) {
                    refreshSavedSearch = true;
                    submitDiscoverySearch();
                } else {
                    loadCurrentTab();
                }
            }
        });
        LinearLayout.LayoutParams refreshParams = new LinearLayout.LayoutParams(dp(40), dp(40));
        refreshParams.leftMargin = dp(8);
        browserActions.addView(refreshButton, refreshParams);

        searchBar = new LinearLayout(this);
        searchBar.setOrientation(LinearLayout.HORIZONTAL);
        searchBar.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams searchBarParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(50));
        searchBarParams.bottomMargin = dp(7);
        root.addView(searchBar, searchBarParams);

        searchInput = new EditText(this);
        searchInput.setSingleLine(true);
        searchInput.setTextColor(COLOR_TEXT);
        searchInput.setHintTextColor(COLOR_MUTED);
        searchInput.setTextSize(14f);
        searchInput.setInputType(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        searchInput.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        searchInput.setPadding(dp(14), 0, dp(14), 0);
        searchInput.setBackground(rounded(COLOR_SURFACE_RAISED, dp(12)));
        searchInput.setContentDescription("Search TorBox");
        configureTvInput(searchInput, "Search PlainPlayer", false, false);
        searchInput.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence value, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence value, int start, int before, int count) {
                if (changingSearchText) {
                    return;
                }
                if (currentTab == TAB_DISCOVER) {
                    discoveryQuery = SmartSearch.cleanQuery(value == null ? null : value.toString());
                    scheduleDiscoverySearch();
                } else {
                    libraryQuery = value == null ? "" : value.toString();
                    posterGridLimit = POSTER_GRID_BATCH;
                    applyLocalFilter();
                }
            }

            @Override
            public void afterTextChanged(Editable value) {
            }
        });
        searchInput.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override
            public boolean onEditorAction(TextView view, int actionId, android.view.KeyEvent event) {
                if (currentTab == TAB_DISCOVER && actionId == EditorInfo.IME_ACTION_SEARCH) {
                    submitDiscoverySearch();
                    return true;
                }
                return false;
            }
        });
        searchBar.addView(searchInput, new LinearLayout.LayoutParams(0, dp(46), 1f));

        aiSearchButton = pillButton("AI", false);
        aiSearchButton.setTextSize(10f);
        aiSearchButton.setContentDescription("Configure optional AI Smart Search");
        aiSearchButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                showAiSearchSettings(null);
            }
        });
        LinearLayout.LayoutParams aiSearchParams = new LinearLayout.LayoutParams(dp(62), dp(40));
        aiSearchParams.leftMargin = dp(7);
        searchBar.addView(aiSearchButton, aiSearchParams);

        searchAction = pillButton("CLEAR", false);
        searchAction.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                if (currentTab == TAB_DISCOVER) {
                    submitDiscoverySearch();
                } else {
                    libraryQuery = "";
                    searchInput.setText("");
                }
            }
        });
        searchAction.setOnLongClickListener(view -> {
            if (currentTab != TAB_DISCOVER) return false;
            refreshSavedSearch = true; submitDiscoverySearch(true); return true;
        });
        LinearLayout.LayoutParams searchActionParams = new LinearLayout.LayoutParams(
                dp(82), dp(40));
        searchActionParams.leftMargin = dp(8);
        searchBar.addView(searchAction, searchActionParams);

        contentScroll = new ScrollView(this);
        contentScroll.setFillViewport(true);
        contentScroll.setClipToPadding(false);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(0, dp(4), 0, dp(12));
        contentScroll.addView(content, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(contentScroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        addBottomNavigation(root);

        setContentView(root);
    }

    private void addTab(LinearLayout parent, String text, final int tab) {
        TextView view = pillButton(text, false);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(36));
        params.rightMargin = dp(7);
        parent.addView(view, params);
        tabViews.add(view);
        tabIds.add(tab);
        view.setOnClickListener(clicked -> selectBrowserTab(tab));
    }

    private void addBottomNavigation(LinearLayout root) {
        bottomNavigation = PrimaryNavigation.add(this, root,
                currentTab == TAB_OFFLINE ? "offline" : "library", (tab, view) -> {
            switch (tab) {
                case "library": selectBrowserTab(TAB_ALL); break;
                case "offline": selectBrowserTab(TAB_OFFLINE); break;
                case "more": showBottomMore(view); break;
                default: PrimaryNavigation.open(this, tab, view);
            }
        });
    }

    private void updateBottomNavigation() {
        if (bottomNavigation != null) PrimaryNavigation.update(this, bottomNavigation,
                currentTab == TAB_OFFLINE ? "offline" : "library");
    }

    private void selectBrowserTab(int tab) {
        finishWhenTitleClosed = false;
        boolean alreadyAtRoot = currentTab == tab
                && loadedTab == tab
                && selectedDiscoveryTitle == null
                && selectedLibraryTitle == null
                && !showingAiSettings;
        if (alreadyAtRoot) {
            if (contentScroll != null) contentScroll.smoothScrollTo(0, 0);
            updateBottomNavigation();
            return;
        }
        if (tab != TAB_DISCOVER) {
            cancelPendingDiscoverySearch();
            discoverySearchInFlight = false;
            clearDiscoveryPreparingState();
        }
        clearDiscoveryReturn();
        selectedDiscoveryTitle = null;
        selectedLibraryTitle = null;
        selectedDetailSeason = UNSELECTED_SEASON;
        activeLibraryCategory = CATEGORY_HOME;
        currentTab = tab;
        showBrowser();
        loadCurrentTab();
    }

    private void showBottomMore(View anchor) {
        PopupMenu menu = new PopupMenu(this, anchor);
        menu.getMenu().add(0, 1, 0, "Open a local file");
        menu.getMenu().add(0, 2, 1, "Playlists");
        menu.getMenu().add(0, 3, 2, "Private VPN • "
                + (vpnManager != null && vpnManager.isConnected() ? "connected" : "settings"));
        menu.getMenu().add(0, 4, 3, "Settings and backups");
        menu.getMenu().add(0, 5, 4, "TorBox API docs");
        menu.getMenu().add(0, 6, 5, "TypeScript SDK");
        menu.getMenu().add(0, 7, 6, "Python SDK");
        menu.getMenu().add(0, 8, 7, "Cinemeta");
        menu.getMenu().add(0, 9, 8, "Torrentio Lite");
        menu.setOnMenuItemClickListener(item -> {
            switch (item.getItemId()) {
                case 1: chooseLocalFile(); break;
                case 2: startActivity(new Intent(this, PlaylistActivity.class)); break;
                case 3:
                case 4: startActivity(new Intent(this, SettingsActivity.class)); break;
                case 5: openWebPage(TorBoxClient.API_DOCS_URL); break;
                case 6: openWebPage(TorBoxClient.TYPESCRIPT_SDK_URL); break;
                case 7: openWebPage(TorBoxClient.PYTHON_SDK_URL); break;
                case 8: openWebPage(TorBoxClient.CINEMETA_URL); break;
                case 9: openWebPage(TorBoxClient.TORRENTIO_LITE_URL); break;
                default: return false;
            }
            return true;
        });
        menu.show();
    }

    private void chooseLocalFile() {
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

    private void showBrowser() {
        showingAiSettings = false;
        if (headerTitle != null) {
            headerTitle.setText("TorBox");
        }
        appHeader.setVisibility(View.VISIBLE);
        browserActions.setVisibility(View.VISIBLE);
        tabsScroller.setVisibility(View.VISIBLE);
        filterButton.setVisibility(View.VISIBLE);
        refreshButton.setVisibility(View.VISIBLE);
        searchBar.setVisibility(View.VISIBLE);
        tokenButton.setVisibility(View.VISIBLE);
        headerStatus.setText("v3.2.7  •  SEARCH + LIBRARY  •  ENCRYPTED");
        updateTabs();
        configureSearchBar();
        updateFilterButton();
    }

    private void updateFilterButton() {
        if (filterButton == null) {
            return;
        }
        filterButton.setText(MediaFilters.buttonLabel(this));
        filterButton.setContentDescription("Media filter. " + MediaFilters.description(this));
    }

    private void showMediaFilterDialog() {
        final long maximum = MediaFilters.maxBytes(this);
        final long[] choices = new long[]{
                0L,
                MediaFilters.gibibytes(2),
                MediaFilters.gibibytes(4),
                MediaFilters.gibibytes(8),
                MediaFilters.gibibytes(15),
                MediaFilters.gibibytes(25)
        };
        CharSequence[] options = new CharSequence[]{
                filterChoice(maximum == choices[0], "No size limit"),
                filterChoice(maximum == choices[1], "Maximum 2 GB"),
                filterChoice(maximum == choices[2], "Maximum 4 GB"),
                filterChoice(maximum == choices[3], "Maximum 8 GB"),
                filterChoice(maximum == choices[4], "Maximum 15 GB"),
                filterChoice(maximum == choices[5], "Maximum 25 GB"),
                "Custom maximum…",
                filterChoice(MediaFilters.hide4k(this), "Hide 4K / 2160p / UHD"),
                "Reset size and 4K filters"
        };
        new AlertDialog.Builder(this)
                .setTitle("TorBox media filter")
                .setItems(options, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        if (which >= 0 && which < choices.length) {
                            MediaFilters.setMaxBytes(TorBoxActivity.this, choices[which]);
                            applyMediaFilters();
                        } else if (which == 6) {
                            askForMaximumSize();
                        } else if (which == 7) {
                            MediaFilters.setHide4k(
                                    TorBoxActivity.this,
                                    !MediaFilters.hide4k(TorBoxActivity.this));
                            applyMediaFilters();
                        } else if (which == 8) {
                            MediaFilters.reset(TorBoxActivity.this);
                            applyMediaFilters();
                        }
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private static String filterChoice(boolean selected, String label) {
        return (selected ? "✓  " : "     ") + label;
    }

    private void askForMaximumSize() {
        final TextValueListener listener = new TextValueListener() {
            @Override
            public void onValue(String value) {
                try {
                    int gibibytes = Integer.parseInt(value == null ? "" : value.trim());
                    if (gibibytes < 1 || gibibytes > 2048) {
                        throw new NumberFormatException();
                    }
                    MediaFilters.setMaxBytes(
                            TorBoxActivity.this, MediaFilters.gibibytes(gibibytes));
                    applyMediaFilters();
                } catch (NumberFormatException error) {
                    Toast.makeText(TorBoxActivity.this,
                            "Enter a whole number from 1 to 2048 GB.",
                            Toast.LENGTH_LONG).show();
                }
            }
        };
        if (DeviceUi.isTelevision(this)) {
            TvKeyboardDialog.show(
                    this,
                    "Maximum file size in GB",
                    "",
                    false,
                    true,
                    new TvKeyboardDialog.Listener() {
                        @Override
                        public void onTextEntered(String value) {
                            listener.onValue(value);
                        }
                    });
            return;
        }
        final EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setHint("GB");
        input.setInputType(InputType.TYPE_CLASS_NUMBER);
        input.setPadding(dp(14), 0, dp(14), 0);
        new AlertDialog.Builder(this)
                .setTitle("Custom maximum file size")
                .setMessage("Enter a whole number in GB.")
                .setView(input)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Apply", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        listener.onValue(input.getText().toString());
                    }
                })
                .show();
    }

    private void applyMediaFilters() {
        updateFilterButton();
        if (currentTab == TAB_DISCOVER) {
            if (selectedTitleFromDiscovery && selectedLibraryTitle != null
                    && selectedLibraryTitle.metadata != null) {
                int seasonToKeep = selectedDetailSeason;
                rebuildFilteredLibraryCatalog();
                selectedLibraryTitle = discoveryTitleGroup(selectedLibraryTitle.metadata);
                selectedDetailSeason = seasonToKeep;
                renderLibraryTitleDetails();
                return;
            }
            renderDiscovery();
            return;
        }
        if (currentTab != TAB_OFFLINE && loadedTab == currentTab) {
            String selectedKey = selectedLibraryTitle == null ? null : selectedLibraryTitle.key;
            rebuildFilteredLibraryCatalog();
            if (selectedKey != null) {
                LibraryCatalog.TitleGroup refreshed = titleForKey(selectedKey);
                if (refreshed != null) {
                    selectedLibraryTitle = refreshed;
                    renderLibraryTitleDetails();
                    return;
                }
                selectedLibraryTitle = null;
                selectedDetailSeason = UNSELECTED_SEASON;
                showBrowser();
            }
            activeLibraryCategory = CATEGORY_HOME;
            posterGridLimit = POSTER_GRID_BATCH;
            renderFilteredFiles();
        }
    }

    private void rebuildFilteredLibraryCatalog() {
        allLoadedTitles = LibraryCatalog.group(loadedFiles);
        for (LibraryCatalog.TitleGroup title : allLoadedTitles) restoreCachedMetadata(title);
        if (libraryIndex != null) libraryIndex.update(allLoadedTitles, currentTab == TAB_ALL);
        List<TorBoxClient.MediaFile> visibleFiles = new ArrayList<>();
        for (TorBoxClient.MediaFile mediaFile : loadedFiles) {
            if (MediaFilters.allows(
                    this,
                    mediaFile.parentName + " " + mediaFile.name,
                    mediaFile.sizeBytes)) {
                visibleFiles.add(mediaFile);
            }
        }
        loadedTitles = LibraryCatalog.group(visibleFiles);
        for (LibraryCatalog.TitleGroup title : loadedTitles) {
            restoreCachedMetadata(title);
        }
    }

    private int filteredLibraryFileCount() {
        int count = 0;
        for (LibraryCatalog.TitleGroup title : loadedTitles) {
            count += title.files.size();
        }
        return count;
    }

    private void showTokenEditor(String errorMessage) {
        showingAiSettings = false;
        if (headerTitle != null) {
            headerTitle.setText("TorBox");
        }
        requestGeneration++;
        cancelPendingDiscoverySearch();
        discoverySearchInFlight = false;
        appHeader.setVisibility(View.VISIBLE);
        browserActions.setVisibility(View.GONE);
        tabsScroller.setVisibility(View.GONE);
        filterButton.setVisibility(View.GONE);
        refreshButton.setVisibility(View.GONE);
        searchBar.setVisibility(View.GONE);
        tokenButton.setVisibility(View.GONE);
        headerStatus.setText("SECURE ON-DEVICE SETUP");
        clearContent();

        LinearLayout card = card();
        content.addView(card, matchCardParams());
        card.addView(label(token == null ? "Connect TorBox" : "Replace TorBox token",
                20f, COLOR_TEXT, true));

        TextView explanation = label(
                "Paste the API token from your TorBox settings. It is tested once, then "
                        + "encrypted with Android Keystore and kept only on this device.",
                13f,
                COLOR_MUTED,
                false);
        explanation.setPadding(0, dp(8), 0, dp(14));
        card.addView(explanation);

        if (errorMessage != null) {
            TextView error = label(errorMessage, 13f, COLOR_DANGER, true);
            error.setPadding(0, 0, 0, dp(12));
            card.addView(error);
        }

        final EditText tokenInput = new EditText(this);
        tokenInput.setSingleLine(true);
        tokenInput.setTextColor(COLOR_TEXT);
        tokenInput.setHintTextColor(COLOR_MUTED);
        tokenInput.setTextSize(15f);
        tokenInput.setHint(token == null ? "TorBox API token" : "Paste a new token");
        tokenInput.setInputType(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_VARIATION_PASSWORD
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        tokenInput.setSaveEnabled(false);
        tokenInput.setPadding(dp(14), 0, dp(14), 0);
        tokenInput.setBackground(rounded(COLOR_SURFACE_RAISED, dp(12)));
        configureTvInput(tokenInput, "Enter TorBox API token", true, false);
        card.addView(tokenInput, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(52)));

        TextView connect = pillButton("TEST & CONNECT", true);
        connect.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                testAndSaveToken(tokenInput.getText().toString());
            }
        });
        LinearLayout.LayoutParams connectParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(46));
        connectParams.topMargin = dp(14);
        card.addView(connect, connectParams);

        if (token != null) {
            TextView keep = pillButton("BACK TO SEARCH", false);
            keep.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    showBrowser();
                    loadCurrentTab();
                }
            });
            LinearLayout.LayoutParams keepParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(42));
            keepParams.topMargin = dp(9);
            card.addView(keep, keepParams);

            TextView remove = label("REMOVE TOKEN", 11f, COLOR_DANGER, true);
            remove.setGravity(Gravity.CENTER);
            remove.setPadding(0, dp(14), 0, dp(5));
            remove.setClickable(true);
            remove.setFocusable(true);
            DeviceUi.addRemoteFocusStyle(remove);
            remove.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    confirmRemoveToken();
                }
            });
            card.addView(remove, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(48)));
        }

        TextView privacy = label(
                "PlainPlayer never logs the token or stores it inside media URLs. "
                        + "It is never sent to Cinemeta or Torrentio Lite. TorBox browsing, "
                        + "discovery metadata, streaming, and downloads are the only features "
                        + "that use the Internet.",
                12f,
                COLOR_MUTED,
                false);
        LinearLayout.LayoutParams privacyParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        privacyParams.topMargin = dp(16);
        content.addView(privacy, privacyParams);
    }

    private void showAiSearchSettings(String errorMessage) {
        requestGeneration++;
        cancelPendingDiscoverySearch();
        discoverySearchInFlight = false;
        showingAiSettings = true;
        appHeader.setVisibility(View.VISIBLE);
        browserActions.setVisibility(View.GONE);
        tabsScroller.setVisibility(View.GONE);
        filterButton.setVisibility(View.GONE);
        refreshButton.setVisibility(View.GONE);
        searchBar.setVisibility(View.GONE);
        tokenButton.setVisibility(View.GONE);
        headerTitle.setText("AI Smart Search");
        headerStatus.setText(aiSearchConfig != null
                ? "ENABLED  •  KEY ENCRYPTED"
                : "OPTIONAL  •  PRIVATE FALLBACK INCLUDED");
        clearContent();

        LinearLayout card = card();
        content.addView(card, matchCardParams());
        card.addView(label("OpenRouter free search", 20f, COLOR_TEXT, true));

        TextView explanation = label(
                "Use OpenRouter's free-model router to understand conversational requests. "
                        + "A free OpenRouter account and API key are still required. PlainPlayer "
                        + "sends only the phrase you type—never your TorBox token, library, "
                        + "file names, or stream links. Saving runs one small test request so "
                        + "an invalid key or provider limit is shown immediately.",
                12f,
                COLOR_MUTED,
                false);
        explanation.setPadding(0, dp(8), 0, dp(12));
        card.addView(explanation);

        if (errorMessage != null) {
            TextView error = label(errorMessage, 12f, COLOR_DANGER, true);
            error.setPadding(0, 0, 0, dp(10));
            card.addView(error);
        }

        final EditText endpointInput = aiSettingsInput(
                "Chat-completions endpoint",
                aiSearchConfig == null
                        ? AiSearchConfigStore.OPENROUTER_ENDPOINT : aiSearchConfig.endpoint,
                false);
        card.addView(endpointInput, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(50)));

        final EditText modelInput = aiSettingsInput(
                "Model ID",
                aiSearchConfig == null
                        ? AiSearchConfigStore.OPENROUTER_FREE_MODEL : aiSearchConfig.model,
                false);
        LinearLayout.LayoutParams modelParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(50));
        modelParams.topMargin = dp(8);
        card.addView(modelInput, modelParams);

        final EditText apiKeyInput = aiSettingsInput(
                aiSearchConfig == null ? "OpenRouter API key" : "New key (leave blank to keep)",
                "",
                true);
        LinearLayout.LayoutParams keyParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(50));
        keyParams.topMargin = dp(8);
        card.addView(apiKeyInput, keyParams);

        TextView preset = pillButton("USE OPENROUTER FREE", false);
        preset.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                endpointInput.setText(AiSearchConfigStore.OPENROUTER_ENDPOINT);
                modelInput.setText(AiSearchConfigStore.OPENROUTER_FREE_MODEL);
            }
        });
        LinearLayout.LayoutParams presetParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(42));
        presetParams.topMargin = dp(10);
        card.addView(preset, presetParams);

        TextView save = pillButton("TEST & SAVE AI SEARCH", true);
        save.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                testAndSaveAiSearchSettings(
                        endpointInput.getText().toString(),
                        modelInput.getText().toString(),
                        apiKeyInput.getText().toString());
            }
        });
        LinearLayout.LayoutParams saveParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(46));
        saveParams.topMargin = dp(9);
        card.addView(save, saveParams);

        TextView keys = pillButton("GET OPENROUTER KEY", false);
        keys.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                openWebPage("https://openrouter.ai/keys");
            }
        });
        LinearLayout.LayoutParams keysParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(42));
        keysParams.topMargin = dp(9);
        card.addView(keys, keysParams);

        if (aiSearchConfig != null) {
            TextView disable = label("DISABLE & REMOVE AI KEY", 11f, COLOR_DANGER, true);
            disable.setGravity(Gravity.CENTER);
            disable.setClickable(true);
            disable.setFocusable(true);
            DeviceUi.addRemoteFocusStyle(disable);
            disable.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    aiSearchStore.clear();
                    aiSearchConfig = null;
                    smartSearchStatus = "PRIVATE SMART SEARCH";
                    showAiSearchSettings(null);
                    Toast.makeText(
                            TorBoxActivity.this,
                            "Online AI disabled. Private Smart Search remains available.",
                            Toast.LENGTH_LONG).show();
                }
            });
            LinearLayout.LayoutParams disableParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(48));
            disableParams.topMargin = dp(6);
            card.addView(disable, disableParams);
        }

        TextView privacy = label(
                "Live results while typing never call an AI provider. OpenRouter is contacted "
                        + "only when you press Search, and any provider failure automatically "
                        + "falls back to PlainPlayer's private parser. Free-model availability "
                        + "and limits are controlled by OpenRouter.",
                11f,
                COLOR_MUTED,
                false);
        LinearLayout.LayoutParams privacyParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        privacyParams.topMargin = dp(8);
        content.addView(privacy, privacyParams);
    }

    private EditText aiSettingsInput(String hint, String value, boolean secret) {
        EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setText(value);
        input.setTextColor(COLOR_TEXT);
        input.setHintTextColor(COLOR_MUTED);
        input.setTextSize(13f);
        input.setHint(hint);
        input.setInputType(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
                | (secret ? InputType.TYPE_TEXT_VARIATION_PASSWORD
                : InputType.TYPE_TEXT_VARIATION_URI));
        input.setSaveEnabled(!secret);
        input.setPadding(dp(14), 0, dp(14), 0);
        input.setBackground(rounded(COLOR_SURFACE_RAISED, dp(12)));
        configureTvInput(input, hint, secret, false);
        return input;
    }

    private void testAndSaveAiSearchSettings(
            String endpoint,
            String model,
            String keyValue) {
        String key = keyValue == null ? "" : keyValue.trim();
        if (key.isEmpty() && aiSearchConfig != null) {
            key = aiSearchConfig.apiKey;
        }
        final AiSearchConfigStore.Config config;
        try {
            aiSearchStore.save(endpoint, model, key);
            aiSearchConfig = aiSearchStore.load();
            if (aiSearchConfig == null) {
                throw new IllegalStateException("Android could not read the encrypted AI key.");
            }
            config = aiSearchConfig;
        } catch (Exception error) {
            String message = error.getMessage();
            showAiSearchSettings(message == null
                    ? "PlainPlayer could not save the AI settings." : message);
            return;
        }

        final int generation = ++requestGeneration;
        showLoading(config.isOpenRouterFree()
                ? "Testing OpenRouter free connection (up to 20 seconds)…"
                : "Testing AI connection (up to 20 seconds)…");
        discoveryExecutor.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    SmartSearch.Plan testPlan = SmartSearch.parse(
                            "Recommend one well-known science-fiction film similar to Interstellar");
                    SmartSearch.Plan response = aiSearchClient.enhance(
                            "Recommend one well-known science-fiction film similar to Interstellar",
                            testPlan,
                            config);
                    if (!response.onlineEnhanced || response.titleQueries.isEmpty()) {
                        throw new AiSearchClient.AiSearchException(
                                "The AI replied but did not return a usable title recommendation.");
                    }
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            if (generation != requestGeneration || isFinishing()) {
                                return;
                            }
                            closeAiSearchSettings();
                            Toast.makeText(
                                    TorBoxActivity.this,
                                    config.isOpenRouterFree()
                                            ? "OpenRouter replied successfully. AI search is ready."
                                            : "The AI provider replied successfully. AI search is ready.",
                                    Toast.LENGTH_LONG).show();
                        }
                    });
                } catch (final AiSearchClient.AiSearchException error) {
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            if (generation != requestGeneration || isFinishing()) {
                                return;
                            }
                            String message = error.getMessage();
                            showAiSearchSettings((message == null
                                    ? "The AI connection test failed." : message)
                                    + " Your encrypted settings were kept so you can retry.");
                        }
                    });
                }
            }
        });
    }

    private void closeAiSearchSettings() {
        showingAiSettings = false;
        if (token == null || token.trim().isEmpty()) {
            showTokenEditor(null);
            return;
        }
        showBrowser();
        if (currentTab == TAB_DISCOVER) {
            loadedTab = TAB_DISCOVER;
            renderDiscovery();
        } else {
            loadCurrentTab();
        }
    }

    private void testAndSaveToken(String candidateValue) {
        final String candidate = candidateValue == null ? "" : candidateValue.trim();
        if (candidate.length() < 16) {
            Toast.makeText(this, "Paste the complete TorBox API token.", Toast.LENGTH_LONG).show();
            return;
        }

        final int generation = ++requestGeneration;
        showLoading("Testing TorBox token…");
        executor.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    final List<TorBoxClient.MediaFile> files = client.fetchMediaFiles(
                            candidate, TorBoxClient.Source.TORRENTS);
                    tokenStore.save(candidate);
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            if (generation != requestGeneration || isFinishing()) {
                                return;
                            }
                            token = candidate;
                            currentTab = TAB_DISCOVER;
                            showBrowser();
                            loadedTab = TAB_DISCOVER;
                            renderDiscovery();
                            Toast.makeText(TorBoxActivity.this,
                                    "TorBox connected.", Toast.LENGTH_SHORT).show();
                        }
                    });
                } catch (final Exception error) {
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            if (generation != requestGeneration || isFinishing()) {
                                return;
                            }
                            showTokenEditor(friendlyError(error));
                        }
                    });
                }
            }
        });
    }

    private void confirmRemoveToken() {
        new AlertDialog.Builder(this)
                .setTitle("Remove TorBox token?")
                .setMessage("Offline downloads will remain. TorBox streaming will disconnect.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Remove", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        requestGeneration++;
                        tokenStore.clear();
                        token = null;
                        currentTab = TAB_DISCOVER;
                        showTokenEditor(null);
                    }
                })
                .show();
    }

    private void loadCurrentTab() {
        updateTabs();
        configureSearchBar();
        final int selectedTab = currentTab;
        final int generation = ++requestGeneration;
        loadedTab = -1;

        if (selectedTab == TAB_DISCOVER) {
            loadedTab = TAB_DISCOVER;
            renderDiscovery();
            String query = discoveryQuery == null ? "" : discoveryQuery.trim();
            if (query.length() >= 2
                    && !query.equalsIgnoreCase(lastDiscoveryQuery.trim())
                    && pendingDiscoverySearch == null
                    && !discoverySearchInFlight) {
                scheduleDiscoverySearch();
            }
            return;
        }
        if (selectedTab == TAB_OFFLINE) {
            showLoading("Checking offline downloads…");
            executor.execute(new Runnable() {
                @Override
                public void run() {
                    final List<TorBoxDownloads.DownloadRecord> records =
                            TorBoxDownloads.list(TorBoxActivity.this);
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            if (generation == requestGeneration && !isFinishing()) {
                                renderOffline(records);
                            }
                        }
                    });
                }
            });
            return;
        }

        if (token == null) {
            showTokenEditor(null);
            return;
        }
        final TorBoxClient.Source source = selectedTab == TAB_ALL
                ? null
                : sourceForTab(selectedTab);
        showLoading(selectedTab == TAB_ALL
                ? "Loading your TorBox library…"
                : "Loading " + source.label.toLowerCase(Locale.ROOT) + "…");
        executor.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    final List<TorBoxClient.MediaFile> files = new ArrayList<>();
                    final String scope;
                    if (selectedTab == TAB_ALL) {
                        Exception firstError = null;
                        int successfulSources = 0;
                        for (TorBoxClient.Source librarySource : TorBoxClient.Source.values()) {
                            try {
                                files.addAll(client.fetchMediaFiles(token, librarySource));
                                successfulSources++;
                            } catch (Exception error) {
                                if (firstError == null) {
                                    firstError = error;
                                }
                            }
                        }
                        if (successfulSources == 0 && firstError != null) {
                            throw firstError;
                        }
                        sortMediaFiles(files);
                        scope = successfulSources == TorBoxClient.Source.values().length
                                ? "your TorBox library"
                                : "available TorBox library sources";
                    } else {
                        files.addAll(client.fetchMediaFiles(token, source));
                        scope = "completed " + source.label.toLowerCase(Locale.ROOT);
                    }
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            if (generation == requestGeneration && !isFinishing()) {
                                renderFiles(files, scope);
                            }
                        }
                    });
                } catch (final Exception error) {
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            if (generation == requestGeneration && !isFinishing()) {
                                showLoadError(friendlyError(error));
                            }
                        }
                    });
                }
            }
        });
    }

    private void renderFiles(List<TorBoxClient.MediaFile> files, String scope) {
        loadedFiles = new ArrayList<>(files);
        metadataUnavailableKeys.clear();
        rebuildFilteredLibraryCatalog();
        loadedScope = scope;
        loadedTab = currentTab;
        selectedLibraryTitle = null;
        selectedTitleFromDiscovery = false;
        selectedTitleFileLimit = TITLE_FILE_BATCH;
        activeLibraryCategory = CATEGORY_HOME;
        posterGridLimit = POSTER_GRID_BATCH;
        renderFilteredFiles();
    }

    private void renderFilteredFiles() {
        String query = libraryQuery.trim().toLowerCase(Locale.ROOT);
        List<LibraryCatalog.TitleGroup> filtered = new ArrayList<>();
        for (LibraryCatalog.TitleGroup title : loadedTitles) {
            if (!query.isEmpty()) {
                if (LibraryCatalog.matches(title, query)) {
                    filtered.add(title);
                }
            } else if (matchesActiveCategory(title)) {
                filtered.add(title);
            }
        }

        clearContent();
        posterBindings.clear();
        metadataLookupBudget = METADATA_LOOKUP_BUDGET;
        int fileCount = 0;
        for (LibraryCatalog.TitleGroup title : filtered) {
            fileCount += title.files.size();
        }
        String count = filtered.size() + (filtered.size() == 1 ? " title" : " titles")
                + "  •  " + fileCount + (fileCount == 1 ? " file" : " files");
        int hiddenCount = Math.max(0, loadedFiles.size() - filteredLibraryFileCount());
        if (hiddenCount > 0) {
            count += "  •  " + hiddenCount + " hidden by filter";
        }
        TextView summary = label(count,
                12f,
                COLOR_MUTED,
                false);
        summary.setPadding(dp(2), dp(1), dp(2), dp(8));
        content.addView(summary);

        if (filtered.isEmpty()) {
            addEmptyState(
                    query.isEmpty() ? "No titles found" : "No library matches",
                    query.isEmpty()
                            ? hiddenCount > 0
                                    ? "Every completed file in this section is hidden by your "
                                            + "size or 4K filter. Change Filter to show more."
                                    : "Only completed audio and video files are shown. Pull the "
                                            + "latest state with refresh after TorBox finishes a download."
                            : "Try a title, year, episode, filename, or source.");
            return;
        }

        if (!query.isEmpty()) {
            addPosterGrid(filtered);
        } else if (!CATEGORY_HOME.equals(activeLibraryCategory)) {
            addCategoryBackRow(categoryHeading(activeLibraryCategory));
            addPosterGrid(filtered);
        } else {
            List<LibraryCatalog.TitleGroup> recent = recentTitles();
            List<LibraryCatalog.TitleGroup> movies = new ArrayList<>();
            List<LibraryCatalog.TitleGroup> series = new ArrayList<>();
            List<LibraryCatalog.TitleGroup> audio = new ArrayList<>();
            for (LibraryCatalog.TitleGroup title : loadedTitles) {
                if (title.audioOnly) {
                    audio.add(title);
                } else if (title.series) {
                    series.add(title);
                } else {
                    movies.add(title);
                }
            }
            addPosterSection("Recently Played", recent, null);
            addPosterSection("Movies", movies, CATEGORY_MOVIES);
            addPosterSection("Series", series, CATEGORY_SERIES);
            addPosterSection("Music & Audio", audio, CATEGORY_AUDIO);
        }
        contentScroll.scrollTo(0, 0);
    }

    private boolean matchesActiveCategory(LibraryCatalog.TitleGroup title) {
        if (CATEGORY_MOVIES.equals(activeLibraryCategory)) {
            return !title.audioOnly && !title.series;
        }
        if (CATEGORY_SERIES.equals(activeLibraryCategory)) {
            return !title.audioOnly && title.series;
        }
        if (CATEGORY_AUDIO.equals(activeLibraryCategory)) {
            return title.audioOnly;
        }
        return true;
    }

    private String categoryHeading(String category) {
        if (CATEGORY_MOVIES.equals(category)) {
            return "Movies";
        }
        if (CATEGORY_SERIES.equals(category)) {
            return "Series";
        }
        return "Music & Audio";
    }

    private void addCategoryBackRow(String heading) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView back = pillButton("‹  HOME", false);
        back.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                activeLibraryCategory = CATEGORY_HOME;
                posterGridLimit = POSTER_GRID_BATCH;
                renderFilteredFiles();
            }
        });
        row.addView(back, new LinearLayout.LayoutParams(dp(96), dp(38)));
        TextView title = label(heading, 19f, COLOR_TEXT, true);
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        titleParams.leftMargin = dp(12);
        row.addView(title, titleParams);
        LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48));
        rowParams.bottomMargin = dp(5);
        content.addView(row, rowParams);
    }

    private void addPosterSection(
            String heading,
            List<LibraryCatalog.TitleGroup> titles,
            final String category) {
        if (titles.isEmpty()) {
            return;
        }
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = label(heading, 18f, COLOR_TEXT, true);
        header.addView(title, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (category != null && titles.size() > HOME_SECTION_LIMIT) {
            TextView seeAll = label("SEE ALL  ›", 11f, COLOR_MUTED, true);
            seeAll.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
            seeAll.setClickable(true);
            seeAll.setFocusable(true);
            seeAll.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    activeLibraryCategory = category;
                    posterGridLimit = POSTER_GRID_BATCH;
                    renderFilteredFiles();
                }
            });
            header.addView(seeAll, new LinearLayout.LayoutParams(dp(92), dp(40)));
        }
        LinearLayout.LayoutParams headerParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(46));
        headerParams.topMargin = dp(7);
        content.addView(header, headerParams);

        HorizontalScrollView scroller = new HorizontalScrollView(this);
        scroller.setHorizontalScrollBarEnabled(false);
        scroller.setClipToPadding(false);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        int visibleCount = Math.min(titles.size(), HOME_SECTION_LIMIT);
        for (int index = 0; index < visibleCount; index++) {
            View poster = posterCard(titles.get(index), dp(132));
            LinearLayout.LayoutParams posterParams = new LinearLayout.LayoutParams(
                    dp(132), ViewGroup.LayoutParams.WRAP_CONTENT);
            posterParams.rightMargin = dp(11);
            row.addView(poster, posterParams);
        }
        scroller.addView(row, new HorizontalScrollView.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams scrollerParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(270));
        scrollerParams.bottomMargin = dp(8);
        content.addView(scroller, scrollerParams);
    }

    private void addPosterGrid(final List<LibraryCatalog.TitleGroup> titles) {
        int availableWidth = getResources().getDisplayMetrics().widthPixels - dp(32);
        float widthDp = availableWidth / getResources().getDisplayMetrics().density;
        int columns = widthDp >= 840f ? 5 : widthDp >= 620f ? 4 : widthDp >= 440f ? 3 : 2;
        int gap = dp(12);
        int cardWidth = (availableWidth - gap * (columns - 1)) / columns;
        int displayCount = Math.min(titles.size(), posterGridLimit);
        for (int index = 0; index < displayCount; index += columns) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.TOP);
            for (int column = 0; column < columns && index + column < displayCount; column++) {
                LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(
                        cardWidth, ViewGroup.LayoutParams.WRAP_CONTENT);
                if (column > 0) {
                    cardParams.leftMargin = gap;
                }
                row.addView(posterCard(titles.get(index + column), cardWidth), cardParams);
            }
            LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rowParams.bottomMargin = dp(14);
            content.addView(row, rowParams);
        }
        if (displayCount < titles.size()) {
            int nextCount = Math.min(POSTER_GRID_BATCH, titles.size() - displayCount);
            TextView showMore = pillButton(
                    "SHOW " + nextCount + " MORE  •  "
                            + (titles.size() - displayCount) + " REMAINING",
                    false);
            showMore.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    final int scrollY = contentScroll.getScrollY();
                    posterGridLimit += POSTER_GRID_BATCH;
                    renderFilteredFiles();
                    contentScroll.post(new Runnable() {
                        @Override
                        public void run() {
                            contentScroll.scrollTo(0, scrollY);
                        }
                    });
                }
            });
            LinearLayout.LayoutParams showMoreParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(46));
            showMoreParams.bottomMargin = dp(12);
            content.addView(showMore, showMoreParams);
        }
    }

    private View posterCard(final LibraryCatalog.TitleGroup title, int cardWidth) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setClickable(true);
        card.setFocusable(true);
        card.setContentDescription("Open " + title.displayTitle());
        DeviceUi.addRemoteFocusStyle(card);

        TextView titleText = label(title.displayTitle(), 13f, COLOR_TEXT, true);
        titleText.setMaxLines(2);
        titleText.setEllipsize(TextUtils.TruncateAt.END);
        TextView metadataText = label(displayTitleMetadata(title), 10f, COLOR_MUTED, false);
        metadataText.setSingleLine(true);
        metadataText.setEllipsize(TextUtils.TruncateAt.END);

        int posterHeight = Math.round(cardWidth * 1.46f);
        card.addView(posterArtwork(
                        title,
                        cardWidth,
                        posterHeight,
                        titleText,
                        metadataText,
                        null,
                        false),
                new LinearLayout.LayoutParams(cardWidth, posterHeight));
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(39));
        titleParams.topMargin = dp(7);
        card.addView(titleText, titleParams);
        card.addView(metadataText, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(18)));
        card.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                openLibraryTitle(title);
            }
        });
        return card;
    }

    private FrameLayout posterArtwork(
            LibraryCatalog.TitleGroup title,
            int width,
            int height,
            TextView titleText,
            TextView metadataText,
            TextView descriptionText,
            boolean forceMetadata) {
        FrameLayout artwork = new FrameLayout(this);
        artwork.setBackground(rounded(posterColour(title.key), dp(13)));
        artwork.setClipToOutline(true);

        TextView placeholder = label(posterInitials(title.searchTitle), 28f, COLOR_TEXT, true);
        placeholder.setGravity(Gravity.CENTER);
        placeholder.setPadding(dp(12), dp(12), dp(12), dp(12));
        artwork.addView(placeholder, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        ImageView poster = new ImageView(this);
        poster.setScaleType(ImageView.ScaleType.CENTER_CROP);
        poster.setVisibility(View.GONE);
        poster.setContentDescription("Poster for " + title.displayTitle());
        artwork.addView(poster, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        TextView badge = label(
                title.files.size() + (title.files.size() == 1 ? " FILE" : " FILES"),
                9f,
                COLOR_TEXT,
                true);
        badge.setGravity(Gravity.CENTER);
        badge.setPadding(dp(8), 0, dp(8), 0);
        badge.setBackground(rounded(Color.argb(205, 10, 13, 17), dp(10)));
        FrameLayout.LayoutParams badgeParams = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(25));
        badgeParams.gravity = Gravity.BOTTOM | Gravity.END;
        badgeParams.rightMargin = dp(8);
        badgeParams.bottomMargin = dp(8);
        artwork.addView(badge, badgeParams);

        PosterBinding binding = new PosterBinding(
                title,
                poster,
                placeholder,
                titleText,
                metadataText,
                descriptionText);
        List<PosterBinding> bindings = posterBindings.get(title.key);
        if (bindings == null) {
            bindings = new ArrayList<>();
            posterBindings.put(title.key, bindings);
        }
        bindings.add(binding);
        applyPosterBinding(binding);
        ensureTitleMetadata(title, forceMetadata);
        return artwork;
    }

    private void openLibraryTitle(LibraryCatalog.TitleGroup title) {
        openTitleDetails(title, false);
    }

    private void openDiscoveryTitle(TorBoxClient.DiscoveryTitle discoveryTitle) {
        cancelPendingDiscoverySearch();
        requestGeneration++;
        discoverySearchInFlight = false;
        clearDiscoveryReturn();
        selectedDiscoveryTitle = null;
        selectedSeason = 0;
        selectedEpisode = 0;
        discoveryResults.clear();
        openTitleDetails(discoveryTitleGroup(discoveryTitle), true);
    }

    private void openTitleDetails(LibraryCatalog.TitleGroup title, boolean fromDiscovery) {
        selectedLibraryTitle = title;
        selectedTitleFromDiscovery = fromDiscovery;
        selectedTitleFileLimit = TITLE_FILE_BATCH;
        selectedDetailSeason = UNSELECTED_SEASON;
        appHeader.setVisibility(View.GONE);
        browserActions.setVisibility(View.GONE);
        tabsScroller.setVisibility(View.GONE);
        filterButton.setVisibility(View.GONE);
        refreshButton.setVisibility(View.GONE);
        searchBar.setVisibility(View.GONE);
        renderLibraryTitleDetails();
    }

    private void closeLibraryTitle() {
        if (finishWhenTitleClosed) {
            finish();
            return;
        }
        boolean returnToSearch = selectedTitleFromDiscovery;
        selectedLibraryTitle = null;
        selectedTitleFromDiscovery = false;
        selectedTitleFileLimit = TITLE_FILE_BATCH;
        selectedDetailSeason = UNSELECTED_SEASON;
        detailEpisodeAnchor = null;
        selectedSeasonTabView = null;
        showBrowser();
        if (returnToSearch) {
            renderDiscovery();
        } else {
            renderFilteredFiles();
        }
    }

    private LibraryCatalog.TitleGroup discoveryTitleGroup(
            TorBoxClient.DiscoveryTitle discoveryTitle) {
        LibraryCatalog.TitleGroup libraryMatch = null;
        for (LibraryCatalog.TitleGroup candidate : loadedTitles) {
            if (candidate.series != discoveryTitle.isSeries()) {
                continue;
            }
            if (candidate.metadata != null
                    && discoveryTitle.imdbId.equals(candidate.metadata.imdbId)) {
                libraryMatch = candidate;
                break;
            }
            if (candidate.displayTitle().equalsIgnoreCase(discoveryTitle.title)
                    && yearsOverlap(candidate.displayYear(), discoveryTitle.year)) {
                libraryMatch = candidate;
            }
        }

        String key = libraryMatch == null
                ? "discovery:" + discoveryTitle.mediaType + ":" + discoveryTitle.imdbId
                : libraryMatch.key;
        LibraryCatalog.TitleGroup title = new LibraryCatalog.TitleGroup(
                key,
                discoveryTitle.title,
                discoveryTitle.year,
                discoveryTitle.isSeries(),
                false);
        title.metadata = discoveryTitle;
        if (libraryMatch != null) {
            title.files.addAll(libraryMatch.files);
        }
        return title;
    }

    private static boolean yearsOverlap(String libraryYear, String discoveryYear) {
        if (libraryYear == null || libraryYear.trim().isEmpty()
                || discoveryYear == null || discoveryYear.trim().isEmpty()) {
            return true;
        }
        String firstDiscoveryYear = discoveryYear.split("[-–—]", 2)[0].trim();
        return libraryYear.contains(firstDiscoveryYear)
                || discoveryYear.contains(libraryYear.trim());
    }

    private void renderLibraryTitleDetails() {
        final LibraryCatalog.TitleGroup title = selectedLibraryTitle;
        if (title == null) {
            closeLibraryTitle();
            return;
        }
        TorBoxClient.TitleDetails details = titleDetailCache.get(title.key);
        if (details != null) {
            title.metadata = details.title;
        }
        clearContent();
        metadataLookupBudget = METADATA_LOOKUP_BUDGET;

        addTitleHero(title, details);
        addTitleInformation(title, details);
        if (title.series) {
            addSeriesAutoplayControl();
        }

        if (title.series) {
            if (details != null && !details.episodes.isEmpty()) {
                renderSeriesGuide(title, details);
            } else {
                addEpisodeGuideStatus(title);
                if (!selectedTitleFromDiscovery || !title.files.isEmpty()) {
                    renderRawTitleFiles(title, "Library episodes & files");
                }
            }
        } else if (selectedTitleFromDiscovery) {
            addDiscoveryMovieSourceAction(title);
            if (!title.files.isEmpty()) {
                renderRawTitleFiles(title, "Available files");
            }
        } else {
            renderRawTitleFiles(title, title.audioOnly ? "Tracks & files" : "Available files");
        }

        if (title.metadata == null) {
            ensureTitleMetadata(title, true);
        } else if (!title.audioOnly) {
            ensureTitleDetails(title, false);
        }
        contentScroll.scrollTo(0, 0);
    }

    private void addTitleHero(
            final LibraryCatalog.TitleGroup title,
            TorBoxClient.TitleDetails details) {
        FrameLayout hero = new FrameLayout(this);
        hero.setBackground(rounded(posterColour(title.key), dp(18)));
        hero.setClipToOutline(true);

        TextView placeholder = label(posterInitials(title.searchTitle), 42f, COLOR_TEXT, true);
        placeholder.setGravity(Gravity.CENTER);
        hero.addView(placeholder, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        ImageView artwork = new ImageView(this);
        artwork.setScaleType(ImageView.ScaleType.CENTER_CROP);
        artwork.setVisibility(View.GONE);
        artwork.setContentDescription("Artwork for " + title.displayTitle());
        hero.addView(artwork, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        File customPoster = customPosterFile(title);
        if (customPoster.isFile()) {
            loadCustomPoster(artwork, placeholder, customPoster);
        } else {
            String artworkUrl = title.metadata == null ? null : title.metadata.backgroundUrl;
            if (artworkUrl == null || !artworkUrl.startsWith("https://")) {
                artworkUrl = title.posterUrl();
            }
            if (artworkUrl != null && artworkUrl.startsWith("https://")) {
                loadPoster(artwork, placeholder, artworkUrl);
            }
        }

        View shade = new View(this);
        GradientDrawable shadeBackground = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{
                        Color.argb(35, 5, 7, 10),
                        Color.argb(80, 5, 7, 10),
                        Color.argb(245, 11, 15, 18)});
        shadeBackground.setCornerRadius(dp(18));
        shade.setBackground(shadeBackground);
        hero.addView(shade, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        TextView back = roundButton("‹", finishWhenTitleClosed ? "Back to filmography" : selectedTitleFromDiscovery
                ? "Back to search results" : "Back to poster library");
        back.setTextSize(28f);
        back.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                closeLibraryTitle();
            }
        });
        FrameLayout.LayoutParams backParams = new FrameLayout.LayoutParams(dp(42), dp(42));
        backParams.gravity = Gravity.TOP | Gravity.START;
        backParams.leftMargin = dp(12);
        backParams.topMargin = dp(12);
        hero.addView(back, backParams);

        LinearLayout heroActions = new LinearLayout(this);
        heroActions.setOrientation(LinearLayout.HORIZONTAL);
        heroActions.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
        TextView edit = pillButton(customPoster.isFile() ? "ART ✓" : "ART", false);
        edit.setTextSize(10f);
        edit.setContentDescription("Edit artwork for " + title.displayTitle());
        edit.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                showPosterEditor(title);
            }
        });
        heroActions.addView(edit, new LinearLayout.LayoutParams(dp(64), dp(38)));
        if (title.metadata != null && title.metadata.imdbId != null) {
            final TextView watch = pillButton(
                    new WatchStateStore(this).isWatchlisted(title.metadata.imdbId)
                            ? "✓ WATCH" : "+ WATCH",
                    false);
            watch.setTextSize(9f);
            watch.setContentDescription("Add or remove " + title.displayTitle()
                    + " from the watchlist");
            watch.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    boolean added = new WatchStateStore(TorBoxActivity.this)
                            .toggleWatchlist(title.metadata);
                    watch.setText(added ? "✓ WATCH" : "+ WATCH");
                    Toast.makeText(
                            TorBoxActivity.this,
                            added ? "Added to Watchlist." : "Removed from Watchlist.",
                            Toast.LENGTH_SHORT).show();
                }
            });
            LinearLayout.LayoutParams watchParams = new LinearLayout.LayoutParams(
                    dp(76), dp(38));
            watchParams.leftMargin = dp(7);
            heroActions.addView(watch, watchParams);
        }
        if (selectedTitleFromDiscovery && title.metadata != null) {
            TextView list = pillButton("+ LIST", false);
            list.setTextSize(10f);
            list.setContentDescription("Add " + title.displayTitle() + " to a playlist");
            list.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    addDiscoveryTitleToPlaylist(title.metadata);
                }
            });
            LinearLayout.LayoutParams listParams = new LinearLayout.LayoutParams(dp(74), dp(38));
            listParams.leftMargin = dp(7);
            heroActions.addView(list, listParams);
        } else if (!title.files.isEmpty()) {
            TextView list = pillButton("+ LIST", false);
            list.setTextSize(10f);
            list.setContentDescription("Add all playable files for "
                    + title.displayTitle() + " to a playlist");
            list.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    addMediaFilesToPlaylist(title.files, title.displayTitle());
                }
            });
            LinearLayout.LayoutParams listParams = new LinearLayout.LayoutParams(dp(74), dp(38));
            listParams.leftMargin = dp(7);
            heroActions.addView(list, listParams);
        }
        FrameLayout.LayoutParams actionsParams = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(40));
        actionsParams.gravity = Gravity.TOP | Gravity.END;
        actionsParams.topMargin = dp(13);
        actionsParams.rightMargin = dp(12);
        hero.addView(heroActions, actionsParams);

        LinearLayout heroTitleBlock = new LinearLayout(this);
        heroTitleBlock.setOrientation(LinearLayout.VERTICAL);
        TextView type = label(title.typeLabel(), 10f, COLOR_ACCENT, true);
        type.setLetterSpacing(0.12f);
        heroTitleBlock.addView(type);
        TextView name = label(title.displayTitle(), DeviceUi.isTelevision(this) ? 31f : 27f,
                COLOR_TEXT, true);
        name.setMaxLines(2);
        name.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams nameParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nameParams.topMargin = dp(4);
        heroTitleBlock.addView(name, nameParams);
        FrameLayout.LayoutParams titleParams = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        titleParams.gravity = Gravity.BOTTOM;
        titleParams.leftMargin = dp(18);
        titleParams.rightMargin = dp(18);
        titleParams.bottomMargin = dp(18);
        hero.addView(heroTitleBlock, titleParams);

        LinearLayout.LayoutParams heroParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(DeviceUi.isTelevision(this) ? 300 : 320));
        heroParams.bottomMargin = dp(14);
        content.addView(hero, heroParams);
    }

    private void addTitleInformation(
            LibraryCatalog.TitleGroup title,
            TorBoxClient.TitleDetails details) {
        StringBuilder facts = new StringBuilder();
        if (details != null && details.runtime != null) {
            facts.append(details.runtime);
        }
        String year = title.displayYear();
        if (year != null && !year.trim().isEmpty()) {
            appendFact(facts, year);
        }
        if (details != null && details.imdbRating != null) {
            appendFact(facts, "★ " + details.imdbRating + " IMDb");
        } else if (title.metadata != null && title.metadata.imdbId != null) {
            appendFact(facts, "IMDb " + title.metadata.imdbId);
        }
        TextView factsView = label(facts.length() == 0 ? title.typeLabel() : facts.toString(),
                12f, COLOR_MUTED, false);
        factsView.setPadding(dp(3), 0, dp(3), dp(9));
        content.addView(factsView);

        TextView description = label(detailDescription(title), 13f, COLOR_TEXT, false);
        description.setPadding(dp(3), 0, dp(3), dp(12));
        content.addView(description);

        LibraryCatalog.TitleGroup allTitle = allLibraryTitle(title);
        int allFiles = allTitle == null ? title.files.size() : allTitle.files.size();
        int hiddenFiles = Math.max(0, allFiles - title.files.size());
        String availability;
        if (selectedTitleFromDiscovery && title.files.isEmpty()) {
            availability = title.series
                    ? "Choose an episode below to find torrent sources"
                    : "Find a torrent source for this movie below";
        } else {
            availability = title.files.size() + (title.files.size() == 1
                    ? " playable TorBox file" : " playable TorBox files");
            if (hiddenFiles > 0) {
                availability += "  •  " + hiddenFiles + " hidden by your filter";
            }
        }
        TextView availabilityView = label(availability, 11f, COLOR_ACCENT, true);
        availabilityView.setPadding(dp(3), 0, dp(3), dp(12));
        content.addView(availabilityView);

        if (details != null) {
            addMetadataChipRow("GENRES", details.genres, 10);
            addMetadataChipRow("CAST", details.cast, 12);
        }
    }

    private static void appendFact(StringBuilder facts, String value) {
        if (value == null || value.trim().isEmpty()) {
            return;
        }
        if (facts.length() > 0) {
            facts.append("  •  ");
        }
        facts.append(value.trim());
    }

    private void addMetadataChipRow(String heading, List<String> values, int maximum) {
        if (values == null || values.isEmpty()) {
            return;
        }
        TextView label = label(heading, 10f, COLOR_MUTED, true);
        label.setLetterSpacing(0.1f);
        label.setPadding(dp(3), dp(2), 0, dp(6));
        content.addView(label);

        HorizontalScrollView scroller = new HorizontalScrollView(this);
        scroller.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        int count = Math.min(maximum, values.size());
        for (int index = 0; index < count; index++) {
            final String value = values.get(index);
            TextView chip = label(value, 11f, COLOR_TEXT, false);
            chip.setGravity(Gravity.CENTER);
            chip.setPadding(dp(13), 0, dp(13), 0);
            chip.setBackground(rounded(COLOR_SURFACE_RAISED, dp(18)));
            if ("CAST".equals(heading)) {
                chip.setText(value + "  ›");
                chip.setTextColor(COLOR_ACCENT);
                chip.setContentDescription("Show films and TV shows with " + value);
                chip.setFocusable(true);
                DeviceUi.addRemoteFocusStyle(chip);
                chip.setOnClickListener(view -> startActivity(
                        new Intent(this, FilmographyActivity.class)
                                .putExtra(FilmographyActivity.EXTRA_CAST_NAME, value)));
            }
            LinearLayout.LayoutParams chipParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, dp(36));
            chipParams.rightMargin = dp(7);
            row.addView(chip, chipParams);
        }
        scroller.addView(row, new HorizontalScrollView.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(36)));
        LinearLayout.LayoutParams scrollerParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(44));
        scrollerParams.bottomMargin = dp(4);
        content.addView(scroller, scrollerParams);
    }

    private void addSeriesAutoplayControl() {
        final boolean enabled = seriesAutoplayEnabled();
        final boolean findMissing = SeriesAutoplay.findMissingEnabled(this);
        LinearLayout autoplay = card();
        autoplay.setPadding(dp(14), dp(11), dp(14), dp(11));

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        autoplay.addView(row, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout text = new LinearLayout(this);
        text.setOrientation(LinearLayout.VERTICAL);
        row.addView(text, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        text.addView(label("Autoplay next episode", 14f, COLOR_TEXT, true));
        TextView explanation = label(
                "Continues through later episodes already available in the TorBox pack or "
                        + "library.",
                10f,
                COLOR_MUTED,
                false);
        LinearLayout.LayoutParams explanationParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        explanationParams.topMargin = dp(3);
        text.addView(explanation, explanationParams);

        TextView toggle = pillButton(enabled ? "ON" : "OFF", enabled);
        toggle.setContentDescription("Autoplay next episode, " + (enabled ? "on" : "off"));
        toggle.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                SeriesAutoplay.setEnabled(TorBoxActivity.this, !enabled);
                if (enabled) {
                    SeriesAutoplay.setFindMissingEnabled(TorBoxActivity.this, false);
                }
                rerenderTitleAtCurrentScroll();
            }
        });
        LinearLayout.LayoutParams toggleParams = new LinearLayout.LayoutParams(dp(66), dp(38));
        toggleParams.leftMargin = dp(10);
        row.addView(toggle, toggleParams);

        View separator = new View(this);
        separator.setBackgroundColor(COLOR_SURFACE_RAISED);
        LinearLayout.LayoutParams separatorParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(1));
        separatorParams.topMargin = dp(11);
        separatorParams.bottomMargin = dp(11);
        autoplay.addView(separator, separatorParams);

        LinearLayout findRow = new LinearLayout(this);
        findRow.setOrientation(LinearLayout.HORIZONTAL);
        findRow.setGravity(Gravity.CENTER_VERTICAL);
        autoplay.addView(findRow, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout findText = new LinearLayout(this);
        findText.setOrientation(LinearLayout.VERTICAL);
        findRow.addView(findText, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        findText.addView(label("Auto-find missing episodes", 14f, COLOR_TEXT, true));
        TextView findExplanation = label(
                "When the exact next episode is missing, automatically selects the best "
                        + "filtered Torrentio result and adds it to your TorBox account.",
                10f,
                COLOR_MUTED,
                false);
        LinearLayout.LayoutParams findExplanationParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        findExplanationParams.topMargin = dp(3);
        findText.addView(findExplanation, findExplanationParams);

        TextView findToggle = pillButton(findMissing ? "ON" : "OFF", findMissing && enabled);
        findToggle.setContentDescription(
                "Automatically find missing episodes, " + (findMissing ? "on" : "off"));
        findToggle.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                if (findMissing) {
                    SeriesAutoplay.setFindMissingEnabled(TorBoxActivity.this, false);
                    rerenderTitleAtCurrentScroll();
                    return;
                }
                new AlertDialog.Builder(TorBoxActivity.this)
                        .setTitle("Enable automatic episode search?")
                        .setMessage(
                                "PlainPlayer will search Torrentio Lite for the exact next "
                                        + "episode, choose the highest-ranked result allowed by "
                                        + "your size and 4K filter, and add it to TorBox without "
                                        + "asking again for each episode.")
                        .setNegativeButton("Cancel", null)
                        .setPositiveButton("Enable", new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface dialog, int which) {
                                SeriesAutoplay.setEnabled(TorBoxActivity.this, true);
                                SeriesAutoplay.setFindMissingEnabled(
                                        TorBoxActivity.this, true);
                                rerenderTitleAtCurrentScroll();
                            }
                        })
                        .show();
            }
        });
        LinearLayout.LayoutParams findToggleParams = new LinearLayout.LayoutParams(
                dp(66), dp(38));
        findToggleParams.leftMargin = dp(10);
        findRow.addView(findToggle, findToggleParams);
        content.addView(autoplay, matchCardParams());
    }

    private boolean seriesAutoplayEnabled() {
        return SeriesAutoplay.enabled(this);
    }

    private void rerenderTitleAtCurrentScroll() {
        final int scrollY = contentScroll.getScrollY();
        renderLibraryTitleDetails();
        contentScroll.post(new Runnable() {
            @Override
            public void run() {
                contentScroll.scrollTo(0, scrollY);
            }
        });
    }

    private void addDiscoveryMovieSourceAction(final LibraryCatalog.TitleGroup title) {
        LinearLayout sourceCard = card();
        TextView heading = label("Torrent sources", 16f, COLOR_TEXT, true);
        sourceCard.addView(heading);
        TextView explanation = label(
                "Find filtered Torrentio Lite choices for this movie, then confirm Add & Play.",
                11f,
                COLOR_MUTED,
                false);
        LinearLayout.LayoutParams explanationParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        explanationParams.topMargin = dp(5);
        sourceCard.addView(explanation, explanationParams);

        TextView find = pillButton("FIND TORRENT SOURCES", true);
        find.setContentDescription("Find torrent sources for " + title.displayTitle());
        find.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                findEpisodeSources(title.metadata, 0, 0);
            }
        });
        LinearLayout.LayoutParams findParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(40));
        findParams.topMargin = dp(11);
        sourceCard.addView(find, findParams);
        content.addView(sourceCard, matchCardParams());
    }

    private void addEpisodeGuideStatus(final LibraryCatalog.TitleGroup title) {
        String error = titleDetailErrors.get(title.key);
        if (error == null && title.metadata == null
                && metadataUnavailableKeys.contains(title.key)) {
            error = "Cinemeta could not previously match this TorBox folder to an IMDb series. "
                    + "Retry after checking the folder title, or keep using the library files below.";
        }
        LinearLayout state = card();
        TextView heading = label(error == null ? "Loading complete episode guide…"
                : "Episode guide unavailable", 14f,
                error == null ? COLOR_TEXT : COLOR_DANGER, true);
        state.addView(heading);
        TextView explanation = label(error == null
                ? "PlainPlayer is matching every Cinemeta season to the files in your TorBox library."
                : error, 11f, COLOR_MUTED, false);
        LinearLayout.LayoutParams explanationParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        explanationParams.topMargin = dp(5);
        state.addView(explanation, explanationParams);
        if (error != null) {
            TextView retry = pillButton("RETRY EPISODE GUIDE", false);
            retry.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    titleDetailErrors.remove(title.key);
                    metadataUnavailableKeys.remove(title.key);
                    if (title.metadata == null) {
                        ensureTitleMetadata(title, true);
                    } else {
                        ensureTitleDetails(title, true);
                    }
                    renderLibraryTitleDetails();
                }
            });
            LinearLayout.LayoutParams retryParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(38));
            retryParams.topMargin = dp(10);
            state.addView(retry, retryParams);
        }
        content.addView(state, matchCardParams());
        if (selectedDetailSeason >= 1 && title.metadata != null) {
            addSeasonSourceSearch(title, selectedDetailSeason);
        }
    }

    private void addSeasonSourceSearch(final LibraryCatalog.TitleGroup title, final int season) {
        LinearLayout state = card();
        state.addView(label("Season " + season + " guide unavailable", 14f, COLOR_TEXT, true));
        TextView explanation = label(
                "Episode details for this season are not available yet. Search for "
                        + "episode 1 to start this season.",
                11f, COLOR_MUTED, false);
        explanation.setPadding(0, dp(5), 0, dp(10));
        state.addView(explanation);
        TextView find = pillButton("SEARCH SEASON " + season + " EPISODE 1", false);
        find.setOnClickListener(view -> findEpisodeSources(title.metadata, season, 1));
        state.addView(find, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(40)));
        content.addView(state, matchCardParams());
    }

    private void renderRawTitleFiles(
            final LibraryCatalog.TitleGroup title,
            String filesHeading) {
        TextView heading = label(filesHeading, 18f, COLOR_TEXT, true);
        heading.setPadding(dp(2), dp(8), 0, dp(10));
        content.addView(heading);
        detailEpisodeAnchor = heading;

        int displayCount = Math.min(title.files.size(), selectedTitleFileLimit);
        for (int index = 0; index < displayCount; index++) {
            content.addView(titleFileCard(title, title.files.get(index), index), matchCardParams());
        }
        addMoreTitleFilesButton(title, displayCount, title.files.size());
    }

    private void addMoreTitleFilesButton(
            final LibraryCatalog.TitleGroup title,
            int displayCount,
            int totalCount) {
        if (displayCount >= totalCount) {
            return;
        }
        int nextCount = Math.min(TITLE_FILE_BATCH, totalCount - displayCount);
        TextView showMore = pillButton(
                "SHOW " + nextCount + " MORE  •  " + (totalCount - displayCount)
                        + " REMAINING",
                false);
        showMore.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                final int scrollY = contentScroll.getScrollY();
                selectedTitleFileLimit += TITLE_FILE_BATCH;
                renderLibraryTitleDetails();
                contentScroll.post(new Runnable() {
                    @Override
                    public void run() {
                        contentScroll.scrollTo(0, scrollY);
                    }
                });
            }
        });
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(44));
        params.bottomMargin = dp(12);
        content.addView(showMore, params);
    }

    private void renderSeriesGuide(
            final LibraryCatalog.TitleGroup title,
            final TorBoxClient.TitleDetails details) {
        LibraryCatalog.TitleGroup allTitle = allLibraryTitle(title);
        if (allTitle == null) {
            allTitle = title;
        }

        final TreeSet<Integer> seasons = new TreeSet<>();
        for (TorBoxClient.EpisodeMetadata episode : details.episodes) {
            seasons.add(episode.season);
        }
        for (TorBoxClient.MediaFile mediaFile : allTitle.files) {
            LibraryCatalog.EpisodeNumber number = LibraryCatalog.episodeNumber(mediaFile);
            if (number != null) {
                seasons.add(number.season);
            }
        }
        // Keep an explicitly opened playlist season even when the catalogue is incomplete.
        if (selectedDetailSeason >= 0) {
            seasons.add(selectedDetailSeason);
        }
        if (seasons.isEmpty()) {
            addEpisodeGuideStatus(title);
            renderRawTitleFiles(title, "Library episodes & files");
            return;
        }
        if (selectedDetailSeason == UNSELECTED_SEASON) {
            selectedDetailSeason = preferredSeason(title.files, seasons);
        }

        Map<Long, List<TorBoxClient.MediaFile>> visibleFilesByEpisode =
                episodeFileMap(title.files);
        Map<Long, List<TorBoxClient.MediaFile>> allFilesByEpisode =
                episodeFileMap(allTitle.files);

        TextView heading = label("Seasons & episodes", 19f, COLOR_TEXT, true);
        heading.setPadding(dp(2), dp(13), 0, dp(4));
        content.addView(heading);
        detailEpisodeAnchor = heading;

        int matchedEpisodes = 0;
        for (TorBoxClient.EpisodeMetadata episode : details.episodes) {
            List<TorBoxClient.MediaFile> matches = visibleFilesByEpisode.get(
                    episodeKey(episode.season, episode.episode));
            if (matches != null && !matches.isEmpty()) {
                matchedEpisodes++;
            }
        }
        TextView guideSummary = label(
                seasons.size() + (seasons.size() == 1 ? " season" : " seasons")
                        + "  •  " + details.episodes.size() + " catalogued episodes"
                        + "  •  " + matchedEpisodes + " playable",
                11f,
                COLOR_MUTED,
                false);
        guideSummary.setPadding(dp(2), 0, dp(2), dp(10));
        content.addView(guideSummary);

        TextView catalogueNote = label(
                selectedTitleFromDiscovery
                        ? "Every Cinemeta season is listed. Select an episode row to find its "
                                + "torrent sources."
                        : "Every Cinemeta season is listed, including episodes that are not in "
                                + "TorBox. Use Search episode to look for an exact missing episode.",
                11f,
                COLOR_MUTED,
                false);
        catalogueNote.setPadding(dp(2), 0, dp(2), dp(10));
        content.addView(catalogueNote);

        addSeasonTabs(title, seasons);

        List<TorBoxClient.EpisodeMetadata> seasonEpisodes = new ArrayList<>();
        Set<Long> cataloguedKeys = new HashSet<>();
        for (TorBoxClient.EpisodeMetadata episode : details.episodes) {
            if (episode.season == selectedDetailSeason) {
                seasonEpisodes.add(episode);
                cataloguedKeys.add(episodeKey(episode.season, episode.episode));
            }
        }

        TextView seasonHeading = label(
                seasonName(selectedDetailSeason) + "  •  " + seasonEpisodes.size()
                        + (seasonEpisodes.size() == 1 ? " episode" : " episodes"),
                15f,
                COLOR_TEXT,
                true);
        seasonHeading.setPadding(dp(2), dp(5), 0, dp(9));
        content.addView(seasonHeading);

        if (seasonEpisodes.isEmpty() && selectedDetailSeason >= 1 && title.metadata != null) {
            addSeasonSourceSearch(title, selectedDetailSeason);
        }

        int displayCount = Math.min(seasonEpisodes.size(), selectedTitleFileLimit);
        for (int index = 0; index < displayCount; index++) {
            TorBoxClient.EpisodeMetadata episode = seasonEpisodes.get(index);
            long key = episodeKey(episode.season, episode.episode);
            List<TorBoxClient.MediaFile> visibleMatches = visibleFilesByEpisode.get(key);
            List<TorBoxClient.MediaFile> allMatches = allFilesByEpisode.get(key);
            content.addView(episodeCard(
                    title,
                    details.title,
                    episode,
                    visibleMatches == null ? Collections.<TorBoxClient.MediaFile>emptyList()
                            : visibleMatches,
                    allMatches == null ? Collections.<TorBoxClient.MediaFile>emptyList()
                            : allMatches),
                    matchCardParams());
        }
        addMoreTitleFilesButton(title, displayCount, seasonEpisodes.size());

        List<TorBoxClient.MediaFile> extraFiles = new ArrayList<>();
        for (TorBoxClient.MediaFile mediaFile : title.files) {
            LibraryCatalog.EpisodeNumber number = LibraryCatalog.episodeNumber(mediaFile);
            if (number == null || (number.season == selectedDetailSeason
                    && !cataloguedKeys.contains(episodeKey(number.season, number.episode)))) {
                extraFiles.add(mediaFile);
            }
        }
        if (!extraFiles.isEmpty()) {
            TextView other = label("Other library files", 15f, COLOR_TEXT, true);
            other.setPadding(dp(2), dp(12), 0, dp(9));
            content.addView(other);
            int extraCount = Math.min(extraFiles.size(), TITLE_FILE_BATCH);
            for (int index = 0; index < extraCount; index++) {
                content.addView(titleFileCard(title, extraFiles.get(index), index),
                        matchCardParams());
            }
        }
    }

    private void addSeasonTabs(
            final LibraryCatalog.TitleGroup title,
            TreeSet<Integer> seasons) {
        HorizontalScrollView scroller = new HorizontalScrollView(this);
        scroller.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        selectedSeasonTabView = null;
        for (final Integer season : seasons) {
            final boolean selected = season == selectedDetailSeason;
            TextView tab = pillButton(seasonName(season), selected);
            tab.setTextSize(11f);
            tab.setContentDescription(seasonName(season)
                    + (selected ? ", selected" : ", show episodes"));
            tab.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    selectedDetailSeason = season;
                    selectedTitleFileLimit = TITLE_FILE_BATCH;
                    renderLibraryTitleDetails();
                    contentScroll.post(new Runnable() {
                        @Override
                        public void run() {
                            if (detailEpisodeAnchor != null) {
                                contentScroll.smoothScrollTo(0, detailEpisodeAnchor.getTop());
                            }
                            if (DeviceUi.isTelevision(TorBoxActivity.this)
                                    && selectedSeasonTabView != null) {
                                selectedSeasonTabView.requestFocus();
                            }
                        }
                    });
                }
            });
            if (selected) {
                selectedSeasonTabView = tab;
            }
            LinearLayout.LayoutParams tabParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, dp(40));
            tabParams.rightMargin = dp(7);
            row.addView(tab, tabParams);
        }
        scroller.addView(row, new HorizontalScrollView.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(40)));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(51));
        params.bottomMargin = dp(4);
        content.addView(scroller, params);
    }

    private View episodeCard(
            final LibraryCatalog.TitleGroup title,
            final TorBoxClient.DiscoveryTitle discoveryTitle,
            final TorBoxClient.EpisodeMetadata episode,
            final List<TorBoxClient.MediaFile> visibleMatches,
            final List<TorBoxClient.MediaFile> allMatches) {
        LinearLayout card = card();
        card.setPadding(dp(10), dp(10), dp(10), dp(10));

        LinearLayout main = new LinearLayout(this);
        main.setOrientation(LinearLayout.HORIZONTAL);
        card.addView(main, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        int thumbnailWidth = dp(DeviceUi.isTelevision(this) ? 150 : 106);
        int thumbnailHeight = Math.round(thumbnailWidth * 0.59f);
        FrameLayout thumbnail = new FrameLayout(this);
        thumbnail.setBackground(rounded(posterColour(title.key + ":" + episode.id), dp(9)));
        thumbnail.setClipToOutline(true);
        TextView thumbnailPlaceholder = label(
                String.format(Locale.getDefault(), "S%02d\nE%02d", episode.season,
                        episode.episode),
                12f,
                COLOR_TEXT,
                true);
        thumbnailPlaceholder.setGravity(Gravity.CENTER);
        thumbnail.addView(thumbnailPlaceholder, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        ImageView thumbnailImage = new ImageView(this);
        thumbnailImage.setScaleType(ImageView.ScaleType.CENTER_CROP);
        thumbnailImage.setVisibility(View.GONE);
        thumbnailImage.setContentDescription("Thumbnail for " + episode.title);
        thumbnail.addView(thumbnailImage, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        if (episode.thumbnailUrl != null && episode.thumbnailUrl.startsWith("https://")) {
            loadPoster(thumbnailImage, thumbnailPlaceholder, episode.thumbnailUrl);
        }
        main.addView(thumbnail, new LinearLayout.LayoutParams(thumbnailWidth, thumbnailHeight));

        LinearLayout information = new LinearLayout(this);
        information.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams informationParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        informationParams.leftMargin = dp(11);
        main.addView(information, informationParams);

        LinearLayout titleRow = new LinearLayout(this);
        titleRow.setOrientation(LinearLayout.HORIZONTAL);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView episodeTitle = label(episode.episode + ". " + episode.title,
                14f, COLOR_TEXT, true);
        episodeTitle.setMaxLines(2);
        episodeTitle.setEllipsize(TextUtils.TruncateAt.END);
        titleRow.addView(episodeTitle, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        String releaseDate = formatReleaseDate(episode.released);
        if (releaseDate != null) {
            TextView date = label(releaseDate, 9f, COLOR_MUTED, false);
            date.setGravity(Gravity.TOP | Gravity.END);
            LinearLayout.LayoutParams dateParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            dateParams.leftMargin = dp(7);
            titleRow.addView(date, dateParams);
        }
        information.addView(titleRow);

        if (episode.overview != null && !episode.overview.trim().isEmpty()) {
            TextView overview = label(episode.overview, 11f, COLOR_MUTED, false);
            overview.setMaxLines(3);
            overview.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams overviewParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            overviewParams.topMargin = dp(4);
            information.addView(overview, overviewParams);
        }

        boolean playable = !visibleMatches.isEmpty();
        boolean hiddenByFilter = !playable && !allMatches.isEmpty();
        final boolean searchableEpisode = selectedTitleFromDiscovery
                && !playable && !hiddenByFilter;
        String availability = playable
                ? "IN LIBRARY  •  " + visibleMatches.size()
                        + (visibleMatches.size() == 1 ? " FILE" : " FILES")
                : hiddenByFilter
                        ? "IN TORBOX  •  HIDDEN BY FILTER"
                        : searchableEpisode
                                ? "SELECT TO FIND TORRENT SOURCES"
                                : "NOT IN TORBOX LIBRARY";
        TextView status = label(availability, 9f,
                playable || searchableEpisode ? COLOR_ACCENT : COLOR_MUTED, true);
        status.setLetterSpacing(0.06f);
        LinearLayout.LayoutParams statusParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        statusParams.topMargin = dp(6);
        information.addView(status, statusParams);

        if (searchableEpisode) {
            card.setClickable(true);
            card.setFocusable(true);
            card.setContentDescription("Find torrent sources for " + title.displayTitle()
                    + ", season " + episode.season + ", episode " + episode.episode);
            DeviceUi.addRemoteFocusStyle(card);
            card.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    findEpisodeSources(discoveryTitle, episode.season, episode.episode);
                }
            });
            return card;
        }

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams actionsParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(37));
        actionsParams.topMargin = dp(9);
        card.addView(actions, actionsParams);

        if (playable) {
            TextView play = pillButton("PLAY", true);
            play.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    chooseEpisodeFile("Play", visibleMatches, new MediaFileAction() {
                        @Override
                        public void run(TorBoxClient.MediaFile mediaFile) {
                            rememberRecent(title);
                            resolveAndPlaySeries(title, mediaFile);
                        }
                    });
                }
            });
            actions.addView(play, new LinearLayout.LayoutParams(0, dp(36), 1f));

            TextView list = pillButton("+ LIST", false);
            list.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    chooseEpisodeFile("Add to playlist", visibleMatches, new MediaFileAction() {
                        @Override
                        public void run(TorBoxClient.MediaFile mediaFile) {
                            addMediaFileToPlaylist(mediaFile);
                        }
                    });
                }
            });
            LinearLayout.LayoutParams listParams = new LinearLayout.LayoutParams(
                    0, dp(36), 0.82f);
            listParams.leftMargin = dp(7);
            actions.addView(list, listParams);

            TextView offline = pillButton("OFFLINE", false);
            offline.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    chooseEpisodeFile("Save offline", visibleMatches, new MediaFileAction() {
                        @Override
                        public void run(TorBoxClient.MediaFile mediaFile) {
                            resolveAndDownload(mediaFile);
                        }
                    });
                }
            });
            LinearLayout.LayoutParams offlineParams = new LinearLayout.LayoutParams(
                    0, dp(36), 1f);
            offlineParams.leftMargin = dp(7);
            actions.addView(offline, offlineParams);
        } else if (hiddenByFilter) {
            TextView filter = pillButton("CHANGE FILTER", false);
            filter.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    showMediaFilterDialog();
                }
            });
            actions.addView(filter, new LinearLayout.LayoutParams(0, dp(36), 1f));
        } else {
            TextView find = pillButton("SEARCH EPISODE", false);
            find.setContentDescription("Find torrent sources for " + title.displayTitle()
                    + ", season " + episode.season + ", episode " + episode.episode);
            find.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    findEpisodeSources(discoveryTitle, episode.season, episode.episode);
                }
            });
            actions.addView(find, new LinearLayout.LayoutParams(0, dp(36), 1f));
        }
        return card;
    }

    private interface MediaFileAction {
        void run(TorBoxClient.MediaFile mediaFile);
    }

    private void chooseEpisodeFile(
            String actionName,
            final List<TorBoxClient.MediaFile> files,
            final MediaFileAction action) {
        if (files == null || files.isEmpty()) {
            return;
        }
        if (files.size() == 1) {
            action.run(files.get(0));
            return;
        }
        CharSequence[] choices = new CharSequence[files.size()];
        for (int index = 0; index < files.size(); index++) {
            TorBoxClient.MediaFile file = files.get(index);
            choices[index] = shortFileName(file.name) + "\n" + file.source.label
                    + "  •  " + formatBytes(file.sizeBytes);
        }
        new AlertDialog.Builder(this)
                .setTitle(actionName + " — choose file")
                .setItems(choices, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        if (which >= 0 && which < files.size()) {
                            action.run(files.get(which));
                        }
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void findEpisodeSources(
            TorBoxClient.DiscoveryTitle title,
            int season,
            int episode) {
        boolean returningToSearchTitle = selectedTitleFromDiscovery;
        discoveryReturnTitleKey = selectedLibraryTitle == null
                ? null : selectedLibraryTitle.key;
        discoveryReturnTab = currentTab;
        discoveryReturnSeason = selectedDetailSeason;
        discoveryReturnSearchTitle = returningToSearchTitle ? selectedLibraryTitle : null;
        selectedLibraryTitle = null;
        selectedTitleFromDiscovery = false;
        selectedDetailSeason = UNSELECTED_SEASON;
        currentTab = TAB_DISCOVER;
        activeLibraryCategory = CATEGORY_HOME;
        if (!returningToSearchTitle) {
            discoveryQuery = title.title;
            lastDiscoveryQuery = title.title;
            discoveryTitles = new ArrayList<>();
            discoveryTitles.add(title);
        }
        showBrowser();
        loadTorrentCandidates(title, season, episode);
    }

    private boolean returnToLibrarySeries() {
        if (discoveryReturnTitleKey == null) {
            return false;
        }
        String titleKey = discoveryReturnTitleKey;
        int returnTab = discoveryReturnTab;
        int returnSeason = discoveryReturnSeason;
        LibraryCatalog.TitleGroup searchTitle = discoveryReturnSearchTitle;
        clearDiscoveryReturn();
        requestGeneration++;
        selectedDiscoveryTitle = null;
        selectedSeason = 0;
        selectedEpisode = 0;
        discoveryResults.clear();
        currentTab = returnTab;
        loadedTab = returnTab;

        LibraryCatalog.TitleGroup title = searchTitle == null
                ? titleForKey(titleKey) : searchTitle;
        if (title == null) {
            showBrowser();
            if (currentTab == TAB_DISCOVER) {
                renderDiscovery();
            } else {
                renderFilteredFiles();
            }
            return true;
        }
        selectedLibraryTitle = title;
        selectedTitleFromDiscovery = searchTitle != null;
        selectedTitleFileLimit = TITLE_FILE_BATCH;
        selectedDetailSeason = returnSeason;
        appHeader.setVisibility(View.GONE);
        browserActions.setVisibility(View.GONE);
        tabsScroller.setVisibility(View.GONE);
        filterButton.setVisibility(View.GONE);
        refreshButton.setVisibility(View.GONE);
        searchBar.setVisibility(View.GONE);
        renderLibraryTitleDetails();
        return true;
    }

    private void clearDiscoveryReturn() {
        discoveryReturnTitleKey = null;
        discoveryReturnTab = TAB_ALL;
        discoveryReturnSeason = UNSELECTED_SEASON;
        discoveryReturnSearchTitle = null;
    }

    private void clearDiscoveryPreparingState() {
        for (TorBoxClient.DiscoveryResult result : discoveryResults) {
            result.preparing = false;
        }
    }

    private LibraryCatalog.TitleGroup allLibraryTitle(LibraryCatalog.TitleGroup title) {
        for (LibraryCatalog.TitleGroup candidate : allLoadedTitles) {
            if (candidate.key.equals(title.key)) {
                return candidate;
            }
        }
        return null;
    }

    private static Map<Long, List<TorBoxClient.MediaFile>> episodeFileMap(
            List<TorBoxClient.MediaFile> files) {
        Map<Long, List<TorBoxClient.MediaFile>> result = new HashMap<>();
        for (TorBoxClient.MediaFile file : files) {
            LibraryCatalog.EpisodeNumber number = LibraryCatalog.episodeNumber(file);
            if (number == null) {
                continue;
            }
            long key = episodeKey(number.season, number.episode);
            List<TorBoxClient.MediaFile> matches = result.get(key);
            if (matches == null) {
                matches = new ArrayList<>();
                result.put(key, matches);
            }
            matches.add(file);
        }
        return result;
    }

    private static long episodeKey(int season, int episode) {
        return (long) season * 10_000L + episode;
    }

    private static int preferredSeason(
            List<TorBoxClient.MediaFile> visibleFiles,
            TreeSet<Integer> seasons) {
        int preferred = Integer.MAX_VALUE;
        for (TorBoxClient.MediaFile file : visibleFiles) {
            LibraryCatalog.EpisodeNumber number = LibraryCatalog.episodeNumber(file);
            if (number != null && number.season > 0 && seasons.contains(number.season)) {
                preferred = Math.min(preferred, number.season);
            }
        }
        if (preferred != Integer.MAX_VALUE) {
            return preferred;
        }
        for (Integer season : seasons) {
            if (season > 0) {
                return season;
            }
        }
        return seasons.first();
    }

    private static String seasonName(int season) {
        return season == 0 ? "Specials" : "Season " + season;
    }

    private static String formatReleaseDate(String released) {
        if (released == null || released.length() < 10
                || released.charAt(4) != '-' || released.charAt(7) != '-') {
            return null;
        }
        try {
            int month = Integer.parseInt(released.substring(5, 7));
            int day = Integer.parseInt(released.substring(8, 10));
            if (month < 1 || month > 12 || day < 1 || day > 31) {
                return null;
            }
            String[] months = {"Jan", "Feb", "Mar", "Apr", "May", "Jun",
                    "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"};
            return day + " " + months[month - 1] + " " + released.substring(0, 4);
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private View titleFileCard(
            final LibraryCatalog.TitleGroup title,
            final TorBoxClient.MediaFile mediaFile,
            int index) {
        LinearLayout card = card();
        String fileLabel = title.series
                ? LibraryCatalog.episodeLabel(mediaFile)
                : title.audioOnly
                        ? String.format(Locale.getDefault(), "TRACK %02d", index + 1)
                        : title.files.size() == 1
                                ? "READY TO PLAY"
                                : String.format(Locale.getDefault(), "FILE %02d", index + 1);
        TextView episode = label(fileLabel, 10f, COLOR_ACCENT, true);
        episode.setLetterSpacing(0.08f);
        card.addView(episode);

        TextView name = label(shortFileName(mediaFile.name), 14f, COLOR_TEXT, true);
        name.setMaxLines(2);
        name.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams nameParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nameParams.topMargin = dp(4);
        card.addView(name, nameParams);

        TextView metadata = label(
                mediaFile.source.label + "  •  " + formatBytes(mediaFile.sizeBytes)
                        + "  •  " + friendlyFormat(mediaFile.mimeType),
                10f,
                COLOR_MUTED,
                false);
        LinearLayout.LayoutParams metadataParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        metadataParams.topMargin = dp(5);
        card.addView(metadata, metadataParams);

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams actionsParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(40));
        actionsParams.topMargin = dp(10);
        card.addView(actions, actionsParams);
        TextView play = pillButton("PLAY", true);
        play.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                rememberRecent(title);
                if (title.series) {
                    resolveAndPlaySeries(title, mediaFile);
                } else {
                    resolveAndPlay(mediaFile,title.metadata);
                }
            }
        });
        actions.addView(play, new LinearLayout.LayoutParams(0, dp(38), 1f));

        TextView addToPlaylist = pillButton("+ LIST", false);
        addToPlaylist.setContentDescription("Add " + mediaFile.name + " to a playlist");
        addToPlaylist.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                addMediaFileToPlaylist(mediaFile);
            }
        });
        LinearLayout.LayoutParams playlistParams = new LinearLayout.LayoutParams(
                0, dp(38), 0.8f);
        playlistParams.leftMargin = dp(8);
        actions.addView(addToPlaylist, playlistParams);

        TextView save = pillButton("SAVE OFFLINE", false);
        save.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                resolveAndDownload(mediaFile);
            }
        });
        LinearLayout.LayoutParams saveParams = new LinearLayout.LayoutParams(0, dp(38), 1.15f);
        saveParams.leftMargin = dp(8);
        actions.addView(save, saveParams);
        return card;
    }

    private void showPosterEditor(final LibraryCatalog.TitleGroup title) {
        final boolean hasCustomPoster = customPosterFile(title).isFile();
        CharSequence[] options = hasCustomPoster
                ? new CharSequence[]{"Choose a new image", "Reset to online artwork"}
                : new CharSequence[]{"Choose image from this device", "Retry online artwork"};
        new AlertDialog.Builder(this)
                .setTitle("Poster for " + title.displayTitle())
                .setItems(options, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        if (which == 0) {
                            chooseCustomPoster(title);
                        } else if (hasCustomPoster) {
                            resetCustomPoster(title);
                        } else {
                            retryOnlinePoster(title);
                        }
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void chooseCustomPoster(LibraryCatalog.TitleGroup title) {
        pendingPosterTitleKey = title.key;
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("image/*");
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            startActivityForResult(Intent.createChooser(intent, "Choose poster image"),
                    REQUEST_CHOOSE_POSTER);
        } catch (ActivityNotFoundException error) {
            pendingPosterTitleKey = null;
            Toast.makeText(this, "No image picker is available on this device.",
                    Toast.LENGTH_LONG).show();
        }
    }

    private void saveCustomPoster(
            final LibraryCatalog.TitleGroup title,
            final Uri selectedImage) {
        Toast.makeText(this, "Saving poster…", Toast.LENGTH_SHORT).show();
        posterExecutor.execute(new Runnable() {
            @Override
            public void run() {
                boolean saved = false;
                Bitmap bitmap = decodeSelectedPoster(selectedImage);
                if (bitmap != null) {
                    File destination = customPosterFile(title);
                    File directory = destination.getParentFile();
                    File temporary = new File(destination.getAbsolutePath() + ".new");
                    File backup = new File(destination.getAbsolutePath() + ".old");
                    if ((directory != null && (directory.isDirectory() || directory.mkdirs()))) {
                        try (FileOutputStream output = new FileOutputStream(temporary)) {
                            saved = bitmap.compress(Bitmap.CompressFormat.JPEG, 92, output);
                        } catch (IOException ignored) {
                            saved = false;
                        }
                    }
                    bitmap.recycle();
                    if (saved) {
                        if (backup.isFile()) {
                            backup.delete();
                        }
                        boolean hadPrevious = destination.isFile();
                        boolean destinationReady = !hadPrevious || destination.renameTo(backup);
                        saved = destinationReady && temporary.renameTo(destination);
                        if (saved) {
                            if (backup.isFile()) {
                                backup.delete();
                            }
                        } else if (hadPrevious && backup.isFile()) {
                            backup.renameTo(destination);
                        }
                    }
                    if (temporary.isFile()) {
                        temporary.delete();
                    }
                }
                final boolean posterSaved = saved;
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (isFinishing() || isDestroyed()) {
                            return;
                        }
                        if (!posterSaved) {
                            Toast.makeText(TorBoxActivity.this,
                                    "That image could not be used as a poster.",
                                    Toast.LENGTH_LONG).show();
                            return;
                        }
                        posterMemoryCache.evictAll();
                        updatePosterBindings(title.key);
                        if (selectedLibraryTitle == title) {
                            renderLibraryTitleDetails();
                        }
                        Toast.makeText(TorBoxActivity.this,
                                "Custom poster saved.", Toast.LENGTH_SHORT).show();
                    }
                });
            }
        });
    }

    private Bitmap decodeSelectedPoster(Uri selectedImage) {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        try (InputStream input = getContentResolver().openInputStream(selectedImage)) {
            BitmapFactory.decodeStream(input, null, bounds);
        } catch (IOException | SecurityException ignored) {
            return null;
        }
        if (bounds.outWidth < 1 || bounds.outHeight < 1) {
            return null;
        }
        int sample = 1;
        while (bounds.outWidth / sample > 1800 || bounds.outHeight / sample > 2600) {
            sample *= 2;
        }
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inSampleSize = sample;
        options.inPreferredConfig = Bitmap.Config.ARGB_8888;
        try (InputStream input = getContentResolver().openInputStream(selectedImage)) {
            return BitmapFactory.decodeStream(input, null, options);
        } catch (IOException | SecurityException | OutOfMemoryError ignored) {
            return null;
        }
    }

    private void resetCustomPoster(LibraryCatalog.TitleGroup title) {
        File custom = customPosterFile(title);
        boolean removed = !custom.isFile() || custom.delete();
        if (!removed) {
            Toast.makeText(this, "The custom poster could not be removed.",
                    Toast.LENGTH_LONG).show();
            return;
        }
        posterMemoryCache.evictAll();
        updatePosterBindings(title.key);
        if (selectedLibraryTitle == title) {
            renderLibraryTitleDetails();
        }
        Toast.makeText(this, "Using online artwork again.", Toast.LENGTH_SHORT).show();
    }

    private void retryOnlinePoster(LibraryCatalog.TitleGroup title) {
        String posterUrl = title.posterUrl();
        if (posterUrl != null) {
            posterMemoryCache.remove(posterUrl);
            File cached = onlinePosterCacheFile(posterUrl);
            if (cached.isFile()) {
                cached.delete();
            }
        }
        if (title.metadata == null) {
            libraryPreferences.edit().remove(metadataPreferenceKey(title.key)).apply();
            metadataUnavailableKeys.remove(title.key);
            ensureTitleMetadata(title, true);
        } else {
            updatePosterBindings(title.key);
        }
        Toast.makeText(this, "Retrying online artwork…", Toast.LENGTH_SHORT).show();
    }

    private LibraryCatalog.TitleGroup titleForKey(String key) {
        for (LibraryCatalog.TitleGroup title : loadedTitles) {
            if (title.key.equals(key)) {
                return title;
            }
        }
        return null;
    }

    private File customPosterFile(LibraryCatalog.TitleGroup title) {
        File current = customPosterFileForKey(title.key);
        if (current.isFile() || !title.series || title.year == null) {
            return current;
        }
        // Version 2.1 keyed series artwork by a release year. Preserve that custom image when
        // the corrected year-independent series grouping is first opened.
        File legacy = customPosterFileForKey(title.key + title.year);
        if (legacy.isFile()) {
            File parent = current.getParentFile();
            if ((parent.isDirectory() || parent.mkdirs()) && legacy.renameTo(current)) {
                return current;
            }
            return legacy;
        }
        return current;
    }

    private File customPosterFileForKey(String titleKey) {
        String first = Integer.toHexString(titleKey.hashCode());
        String second = Integer.toHexString((titleKey + ":plainplayer").hashCode());
        return new File(new File(getFilesDir(), "custom-posters"),
                first + "-" + second + ".jpg");
    }

    private List<LibraryCatalog.TitleGroup> recentTitles() {
        List<LibraryCatalog.TitleGroup> recent = new ArrayList<>();
        String saved = libraryPreferences.getString(PREF_RECENT_TITLES, "");
        if (saved == null || saved.trim().isEmpty()) {
            return recent;
        }
        Map<String, LibraryCatalog.TitleGroup> byKey = new HashMap<>();
        for (LibraryCatalog.TitleGroup title : loadedTitles) {
            byKey.put(title.key, title);
            if (title.series && title.year != null) {
                byKey.put(title.key + title.year, title);
            }
        }
        for (String key : saved.split("\\n")) {
            LibraryCatalog.TitleGroup title = byKey.get(key);
            if (title != null) {
                recent.add(title);
            }
        }
        return recent;
    }

    private void rememberRecent(LibraryCatalog.TitleGroup selected) {
        List<String> keys = new ArrayList<>();
        keys.add(selected.key);
        String saved = libraryPreferences.getString(PREF_RECENT_TITLES, "");
        if (saved != null) {
            for (String key : saved.split("\\n")) {
                if (!key.isEmpty() && !selected.key.equals(key) && keys.size() < 12) {
                    keys.add(key);
                }
            }
        }
        StringBuilder value = new StringBuilder();
        for (String key : keys) {
            if (value.length() > 0) {
                value.append('\n');
            }
            value.append(key);
        }
        libraryPreferences.edit().putString(PREF_RECENT_TITLES, value.toString()).apply();
    }

    private void ensureTitleMetadata(
            final LibraryCatalog.TitleGroup title,
            boolean force) {
        if (title.audioOnly || title.metadata != null
                || metadataUnavailableKeys.contains(title.key)
                || metadataRequestsInFlight.contains(title.key)) {
            return;
        }
        if (!force && metadataLookupBudget <= 0) {
            return;
        }
        if (!force) {
            metadataLookupBudget--;
        }
        metadataRequestsInFlight.add(title.key);
        metadataExecutor.execute(new Runnable() {
            @Override
            public void run() {
                TorBoxClient.DiscoveryTitle match = null;
                Exception failure = null;
                try {
                    match = client.findBestTitle(title.searchTitle, title.series, title.year);
                } catch (Exception error) {
                    failure = error;
                }
                final TorBoxClient.DiscoveryTitle resolved = match;
                final Exception requestFailure = failure;
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        metadataRequestsInFlight.remove(title.key);
                        if (isFinishing() || isDestroyed()) {
                            return;
                        }
                        if (resolved != null) {
                            title.metadata = resolved;
                            saveCachedMetadata(title, resolved, false);
                            updatePosterBindings(title.key);
                            if (selectedLibraryTitle != null
                                    && selectedLibraryTitle.key.equals(title.key)) {
                                ensureTitleDetails(title, false);
                                rerenderSelectedTitle(title.key);
                            }
                        } else if (requestFailure == null) {
                            metadataUnavailableKeys.add(title.key);
                            saveCachedMetadata(title, null, true);
                            if (selectedLibraryTitle != null
                                    && selectedLibraryTitle.key.equals(title.key)) {
                                titleDetailErrors.put(title.key,
                                        "Cinemeta could not match this TorBox folder to an IMDb "
                                                + "series. Your library files remain available below.");
                                rerenderSelectedTitle(title.key);
                            }
                        } else if (selectedLibraryTitle != null
                                && selectedLibraryTitle.key.equals(title.key)) {
                            titleDetailErrors.put(title.key, friendlyError(requestFailure));
                            rerenderSelectedTitle(title.key);
                        }
                    }
                });
            }
        });
    }

    private void ensureTitleDetails(
            final LibraryCatalog.TitleGroup title,
            boolean force) {
        if (title.audioOnly || title.metadata == null
                || titleDetailCache.containsKey(title.key)
                || titleDetailRequestsInFlight.contains(title.key)) {
            return;
        }
        if (!force && titleDetailErrors.containsKey(title.key)) {
            return;
        }
        titleDetailErrors.remove(title.key);
        titleDetailRequestsInFlight.add(title.key);
        metadataExecutor.execute(new Runnable() {
            @Override
            public void run() {
                TorBoxClient.TitleDetails details = null;
                Exception failure = null;
                try {
                    details = client.fetchTitleDetails(title.metadata);
                } catch (Exception error) {
                    failure = error;
                }
                final TorBoxClient.TitleDetails resolved = details;
                final Exception requestFailure = failure;
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        titleDetailRequestsInFlight.remove(title.key);
                        if (isFinishing() || isDestroyed()) {
                            return;
                        }
                        if (resolved != null) {
                            titleDetailCache.put(title.key, resolved);
                            title.metadata = resolved.title;
                            titleDetailErrors.remove(title.key);
                            saveCachedMetadata(title, resolved.title, false);
                            updatePosterBindings(title.key);
                        } else {
                            titleDetailErrors.put(title.key, requestFailure == null
                                    ? "Cinemeta did not return an episode guide for this title."
                                    : friendlyError(requestFailure));
                        }
                        rerenderSelectedTitle(title.key);
                    }
                });
            }
        });
    }

    private void rerenderSelectedTitle(final String titleKey) {
        if (selectedLibraryTitle == null || !selectedLibraryTitle.key.equals(titleKey)) {
            return;
        }
        final int scrollY = contentScroll.getScrollY();
        renderLibraryTitleDetails();
        contentScroll.post(new Runnable() {
            @Override
            public void run() {
                if (selectedLibraryTitle != null
                        && selectedLibraryTitle.key.equals(titleKey)) {
                    contentScroll.scrollTo(0, scrollY);
                }
            }
        });
    }

    private void restoreCachedMetadata(LibraryCatalog.TitleGroup title) {
        String raw = libraryPreferences.getString(metadataPreferenceKey(title.key), null);
        if (raw == null) {
            return;
        }
        try {
            JSONObject value = new JSONObject(raw);
            if (!title.key.equals(value.optString("key"))) {
                return;
            }
            long savedAt = value.optLong("saved_at", 0L);
            if (value.optBoolean("missing", false)) {
                if (System.currentTimeMillis() - savedAt < 7L * 24L * 60L * 60L * 1000L) {
                    metadataUnavailableKeys.add(title.key);
                }
                return;
            }
            String imdbId = nullableJsonString(value, "imdb_id");
            String mediaType = nullableJsonString(value, "media_type");
            String displayTitle = nullableJsonString(value, "title");
            if (imdbId == null || mediaType == null || displayTitle == null) {
                return;
            }
            title.metadata = new TorBoxClient.DiscoveryTitle(
                    imdbId,
                    mediaType,
                    displayTitle,
                    nullableJsonString(value, "year"),
                    nullableJsonString(value, "description"),
                    nullableJsonString(value, "poster"),
                    nullableJsonString(value, "background"));
        } catch (JSONException ignored) {
            // Ignore a stale or partially written cache entry.
        }
    }

    private void saveCachedMetadata(
            LibraryCatalog.TitleGroup title,
            TorBoxClient.DiscoveryTitle metadata,
            boolean missing) {
        try {
            JSONObject value = new JSONObject();
            value.put("key", title.key);
            value.put("saved_at", System.currentTimeMillis());
            value.put("missing", missing);
            if (metadata != null) {
                value.put("imdb_id", metadata.imdbId);
                value.put("media_type", metadata.mediaType);
                value.put("title", metadata.title);
                value.put("year", metadata.year);
                value.put("description", metadata.description);
                value.put("poster", metadata.posterUrl);
                value.put("background", metadata.backgroundUrl);
            }
            libraryPreferences.edit()
                    .putString(metadataPreferenceKey(title.key), value.toString())
                    .apply();
            if (metadata != null && libraryIndex != null)
                libraryIndex.update(java.util.Collections.singletonList(title), false);
        } catch (JSONException ignored) {
            // The catalog still works with its generated placeholder.
        }
    }

    private void updatePosterBindings(String titleKey) {
        List<PosterBinding> bindings = posterBindings.get(titleKey);
        if (bindings == null) {
            return;
        }
        for (PosterBinding binding : new ArrayList<>(bindings)) {
            applyPosterBinding(binding);
        }
    }

    private void applyPosterBinding(PosterBinding binding) {
        LibraryCatalog.TitleGroup title = binding.title;
        if (binding.titleText != null) {
            binding.titleText.setText(title.displayTitle());
        }
        if (binding.metadataText != null) {
            binding.metadataText.setText(displayTitleMetadata(title));
        }
        if (binding.descriptionText != null) {
            binding.descriptionText.setText(detailDescription(title));
        }
        binding.poster.setContentDescription("Poster for " + title.displayTitle());
        File customPoster = customPosterFile(title);
        if (customPoster.isFile()) {
            loadCustomPoster(binding.poster, binding.placeholder, customPoster);
            return;
        }
        String posterUrl = title.posterUrl();
        if (posterUrl == null || !posterUrl.startsWith("https://")) {
            binding.poster.setVisibility(View.GONE);
            binding.placeholder.setVisibility(View.VISIBLE);
            return;
        }
        loadPoster(binding.poster, binding.placeholder, posterUrl);
    }

    private void loadCustomPoster(
            final ImageView poster,
            final TextView placeholder,
            final File customPoster) {
        final String cacheKey = "custom:" + customPoster.getAbsolutePath()
                + ":" + customPoster.lastModified();
        poster.setTag(cacheKey);
        Bitmap cached = posterMemoryCache.get(cacheKey);
        if (cached != null && !cached.isRecycled()) {
            poster.setImageBitmap(cached);
            poster.setVisibility(View.VISIBLE);
            placeholder.setVisibility(View.GONE);
            return;
        }
        posterExecutor.execute(new Runnable() {
            @Override
            public void run() {
                final Bitmap bitmap = BitmapFactory.decodeFile(customPoster.getAbsolutePath());
                if (bitmap == null) {
                    return;
                }
                posterMemoryCache.put(cacheKey, bitmap);
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (!isFinishing() && cacheKey.equals(poster.getTag())) {
                            poster.setImageBitmap(bitmap);
                            poster.setVisibility(View.VISIBLE);
                            placeholder.setVisibility(View.GONE);
                        }
                    }
                });
            }
        });
    }

    private void loadPoster(
            final ImageView poster,
            final TextView placeholder,
            final String posterUrl) {
        poster.setTag(posterUrl);
        Bitmap cached = posterMemoryCache.get(posterUrl);
        if (cached != null && !cached.isRecycled()) {
            poster.setImageBitmap(cached);
            poster.setVisibility(View.VISIBLE);
            placeholder.setVisibility(View.GONE);
            return;
        }
        posterExecutor.execute(new Runnable() {
            @Override
            public void run() {
                final Bitmap bitmap = loadPosterBitmap(posterUrl);
                if (bitmap == null) {
                    return;
                }
                posterMemoryCache.put(posterUrl, bitmap);
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (!isFinishing() && posterUrl.equals(poster.getTag())) {
                            poster.setImageBitmap(bitmap);
                            poster.setVisibility(View.VISIBLE);
                            placeholder.setVisibility(View.GONE);
                        }
                    }
                });
            }
        });
    }

    private Bitmap loadPosterBitmap(String posterUrl) {
        File cacheFile = onlinePosterCacheFile(posterUrl);
        if (cacheFile.isFile() && cacheFile.length() > 0L) {
            Bitmap cached = BitmapFactory.decodeFile(cacheFile.getAbsolutePath());
            if (cached != null) {
                return cached;
            }
        }

        HttpURLConnection connection = null;
        try {
            URL url = new URL(posterUrl);
            if (!"https".equalsIgnoreCase(url.getProtocol())) {
                return null;
            }
            connection = (HttpURLConnection) url.openConnection();
            connection.setConnectTimeout(12_000);
            connection.setReadTimeout(20_000);
            connection.setInstanceFollowRedirects(true);
            connection.setRequestProperty("User-Agent", "PlainPlayer/3.2.7 Android");
            connection.connect();
            int status = connection.getResponseCode();
            if (status < 200 || status >= 300
                    || !"https".equalsIgnoreCase(connection.getURL().getProtocol())) {
                return null;
            }
            int contentLength = connection.getContentLength();
            if (contentLength > 8 * 1024 * 1024) {
                return null;
            }
            Bitmap bitmap;
            try (BufferedInputStream input = new BufferedInputStream(connection.getInputStream())) {
                bitmap = BitmapFactory.decodeStream(input);
            }
            if (bitmap != null) {
                try (FileOutputStream output = new FileOutputStream(cacheFile)) {
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 88, output);
                } catch (IOException ignored) {
                    // Memory caching still keeps the poster for this app session.
                }
            }
            return bitmap;
        } catch (IOException ignored) {
            return null;
        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
    }

    private File onlinePosterCacheFile(String posterUrl) {
        File cacheDirectory = new File(getCacheDir(), "posters");
        if (!cacheDirectory.isDirectory() && !cacheDirectory.mkdirs()) {
            cacheDirectory = getCacheDir();
        }
        return new File(cacheDirectory, Integer.toHexString(posterUrl.hashCode()) + ".jpg");
    }

    private String displayTitleMetadata(LibraryCatalog.TitleGroup title) {
        StringBuilder value = new StringBuilder(title.typeLabel());
        String year = title.displayYear();
        if (year != null && !year.trim().isEmpty()) {
            value.append("  •  ").append(year);
        }
        value.append("  •  ").append(title.files.size())
                .append(title.files.size() == 1 ? " FILE" : " FILES");
        return value.toString();
    }

    private String detailDescription(LibraryCatalog.TitleGroup title) {
        if (title.description() != null && !title.description().trim().isEmpty()) {
            return title.description();
        }
        return "Grouped from " + title.files.size()
                + (title.files.size() == 1 ? " playable TorBox file." : " playable TorBox files.");
    }

    private static String metadataPreferenceKey(String titleKey) {
        return "metadata_" + Integer.toHexString(titleKey.hashCode());
    }

    private static String nullableJsonString(JSONObject value, String key) {
        if (!value.has(key) || value.isNull(key)) {
            return null;
        }
        String text = value.optString(key, null);
        return text == null || text.trim().isEmpty() ? null : text;
    }

    private static String posterInitials(String value) {
        if (value == null || value.trim().isEmpty()) {
            return "▶";
        }
        StringBuilder initials = new StringBuilder();
        for (String word : value.trim().split("\\s+")) {
            if (!word.isEmpty() && Character.isLetterOrDigit(word.charAt(0))) {
                initials.append(Character.toUpperCase(word.charAt(0)));
                if (initials.length() == 2) {
                    break;
                }
            }
        }
        return initials.length() == 0 ? "▶" : initials.toString();
    }

    private static int posterColour(String key) {
        int[] colours = new int[]{
                Color.rgb(49, 45, 104),
                Color.rgb(31, 79, 92),
                Color.rgb(91, 48, 71),
                Color.rgb(80, 62, 35),
                Color.rgb(43, 72, 51),
                Color.rgb(72, 51, 101)
        };
        return colours[(key.hashCode() & Integer.MAX_VALUE) % colours.length];
    }

    private static String shortFileName(String value) {
        if (value == null) {
            return "Media file";
        }
        String normalized = value.replace('\\', '/');
        int slash = normalized.lastIndexOf('/');
        return slash >= 0 && slash < normalized.length() - 1
                ? normalized.substring(slash + 1)
                : normalized;
    }

    private static String friendlyFormat(String mimeType) {
        if (mimeType == null) {
            return "MEDIA";
        }
        int slash = mimeType.indexOf('/');
        return (slash >= 0 ? mimeType.substring(slash + 1) : mimeType)
                .replace("x-matroska", "MKV")
                .replace("mpeg", "MP3")
                .toUpperCase(Locale.ROOT);
    }

    private static void sortMediaFiles(List<TorBoxClient.MediaFile> files) {
        Collections.sort(files, new Comparator<TorBoxClient.MediaFile>() {
            @Override
            public int compare(TorBoxClient.MediaFile left, TorBoxClient.MediaFile right) {
                int parent = left.parentName.compareToIgnoreCase(right.parentName);
                if (parent != 0) {
                    return parent;
                }
                return left.name.compareToIgnoreCase(right.name);
            }
        });
    }

    private View mediaCard(final TorBoxClient.MediaFile mediaFile) {
        LinearLayout card = card();

        TextView name = label(mediaFile.name, 15f, COLOR_TEXT, true);
        name.setMaxLines(2);
        name.setEllipsize(TextUtils.TruncateAt.END);
        card.addView(name);

        String metadata = mediaFile.source.label + "  •  " + mediaFile.parentName
                + "  •  " + formatBytes(mediaFile.sizeBytes) + "  •  " + mediaFile.mimeType;
        TextView details = label(metadata, 11f, COLOR_MUTED, false);
        details.setMaxLines(2);
        details.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams detailsParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        detailsParams.topMargin = dp(5);
        card.addView(details, detailsParams);

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams actionsParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(40));
        actionsParams.topMargin = dp(10);
        card.addView(actions, actionsParams);

        TextView play = pillButton("PLAY", true);
        play.setContentDescription("Stream " + mediaFile.name);
        play.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                resolveAndPlay(mediaFile);
            }
        });
        actions.addView(play, new LinearLayout.LayoutParams(0, dp(38), 1f));

        TextView addToPlaylist = pillButton("+ LIST", false);
        addToPlaylist.setContentDescription("Add " + mediaFile.name + " to a playlist");
        addToPlaylist.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                addMediaFileToPlaylist(mediaFile);
            }
        });
        LinearLayout.LayoutParams playlistParams = new LinearLayout.LayoutParams(
                0, dp(38), 0.8f);
        playlistParams.leftMargin = dp(8);
        actions.addView(addToPlaylist, playlistParams);

        TextView save = pillButton("SAVE OFFLINE", false);
        save.setContentDescription("Download " + mediaFile.name + " for offline playback");
        save.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                resolveAndDownload(mediaFile);
            }
        });
        LinearLayout.LayoutParams saveParams = new LinearLayout.LayoutParams(0, dp(38), 1.15f);
        saveParams.leftMargin = dp(8);
        actions.addView(save, saveParams);

        card.setClickable(true);
        card.setFocusable(true);
        card.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                resolveAndPlay(mediaFile);
            }
        });
        return card;
    }

    private void addMediaFileToPlaylist(TorBoxClient.MediaFile mediaFile) {
        List<PlainPlaylistStore.Entry> entries = new ArrayList<>();
        entries.add(PlainPlaylistStore.fromTorBox(mediaFile));
        choosePlaylistForEntries(entries, shortFileName(mediaFile.name));
    }

    private void addDiscoveryTitleToPlaylist(TorBoxClient.DiscoveryTitle title) {
        List<PlainPlaylistStore.Entry> entries = new ArrayList<>();
        entries.add(PlainPlaylistStore.fromDiscovery(title));
        choosePlaylistForEntries(entries, title.title);
    }

    private void addMediaFilesToPlaylist(
            List<TorBoxClient.MediaFile> mediaFiles,
            String suggestedName) {
        List<PlainPlaylistStore.Entry> entries = new ArrayList<>();
        for (TorBoxClient.MediaFile mediaFile : mediaFiles) {
            entries.add(PlainPlaylistStore.fromTorBox(mediaFile));
        }
        choosePlaylistForEntries(entries, suggestedName);
    }

    private void addOfflineDownloadToPlaylist(TorBoxDownloads.DownloadRecord record) {
        File file = new File(record.path);
        if (!record.isComplete() || !TorBoxDownloads.isOwnedPath(this, record.path)) {
            Toast.makeText(this, "This offline file is no longer available.",
                    Toast.LENGTH_LONG).show();
            loadCurrentTab();
            return;
        }
        String mimeType = TextUtils.isEmpty(record.mimeType)
                ? "application/octet-stream" : record.mimeType;
        List<PlainPlaylistStore.Entry> entries = new ArrayList<>();
        entries.add(PlainPlaylistStore.fromLocal(
                Uri.fromFile(file), record.name, mimeType, file.length()));
        choosePlaylistForEntries(entries, shortFileName(record.name));
    }

    private void choosePlaylistForEntries(
            final List<PlainPlaylistStore.Entry> entries,
            final String suggestedName) {
        if (entries == null || entries.isEmpty()) {
            return;
        }
        final List<PlainPlaylistStore.Playlist> playlists = PlainPlaylistStore.load(this);
        if (playlists.isEmpty()) {
            createPlaylistAndAdd(entries, suggestedName);
            return;
        }

        CharSequence[] options = new CharSequence[playlists.size() + 1];
        options[0] = "+  Create new playlist…";
        for (int index = 0; index < playlists.size(); index++) {
            PlainPlaylistStore.Playlist playlist = playlists.get(index);
            options[index + 1] = playlist.name + "  •  " + playlist.entries.size()
                    + (playlist.entries.size() == 1 ? " item" : " items");
        }
        new AlertDialog.Builder(this)
                .setTitle(entries.size() == 1
                        ? "Add to playlist" : "Add " + entries.size() + " items to playlist")
                .setItems(options, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        if (which == 0) {
                            createPlaylistAndAdd(entries, suggestedName);
                        } else if (which > 0 && which <= playlists.size()) {
                            addEntriesToPlaylist(playlists.get(which - 1), entries);
                        }
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void createPlaylistAndAdd(
            final List<PlainPlaylistStore.Entry> entries,
            String suggestedName) {
        askForPlaylistName("New playlist", suggestedName, new TextValueListener() {
            @Override
            public void onValue(String value) {
                PlainPlaylistStore.Playlist playlist =
                        PlainPlaylistStore.create(TorBoxActivity.this, value);
                addEntriesToPlaylist(playlist, entries);
            }
        });
    }

    private void addEntriesToPlaylist(
            PlainPlaylistStore.Playlist playlist,
            List<PlainPlaylistStore.Entry> entries) {
        int added = PlainPlaylistStore.addEntries(this, playlist.id, entries);
        String message;
        if (added == 0) {
            message = "Those items are already in " + playlist.name + ".";
        } else if (added == 1) {
            message = "Added 1 item to " + playlist.name + ".";
        } else {
            message = "Added " + added + " items to " + playlist.name + ".";
        }
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
    }

    private interface TextValueListener {
        void onValue(String value);
    }

    private void askForPlaylistName(
            String title,
            String initialValue,
            final TextValueListener listener) {
        String initial = initialValue == null ? "" : initialValue.trim();
        if (DeviceUi.isTelevision(this)) {
            TvKeyboardDialog.show(
                    this,
                    title,
                    initial,
                    false,
                    false,
                    new TvKeyboardDialog.Listener() {
                        @Override
                        public void onTextEntered(String value) {
                            if (value != null && !value.trim().isEmpty()) {
                                listener.onValue(value.trim());
                            }
                        }
                    });
            return;
        }

        final EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setText(initial);
        input.setSelectAllOnFocus(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        input.setPadding(dp(14), 0, dp(14), 0);
        new AlertDialog.Builder(this)
                .setTitle(title)
                .setView(input)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Create", new DialogInterface.OnClickListener() {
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

    private void scheduleDiscoverySearch() {
        if (showingAiSettings || !discoverySearchState.queryEdited(discoveryQuery)) {
            return;
        }
        cancelPendingDiscoverySearch();
        requestGeneration++;
        clearDiscoveryPreparingState();
        clearDiscoveryReturn();
        selectedDiscoveryTitle = null;
        selectedSeason = 0;
        selectedEpisode = 0;
        discoveryResults.clear();
        lastAiSearchError = null;

        final String expectedQuery = SmartSearch.cleanQuery(discoveryQuery);
        final int scheduledGeneration = requestGeneration;
        loadedTab = TAB_DISCOVER;
        if (expectedQuery.length() < 2) {
            discoverySearchInFlight = false;
            lastDiscoveryQuery = "";
            discoveryTitles.clear();
            renderDiscovery();
            return;
        }

        discoverySearchInFlight = true;
        renderDiscovery();
        pendingDiscoverySearch = new Runnable() {
            @Override
            public void run() {
                if (pendingDiscoverySearch != this) {
                    return;
                }
                pendingDiscoverySearch = null;
                String currentQuery = SmartSearch.cleanQuery(discoveryQuery);
                if (currentTab == TAB_DISCOVER && expectedQuery.equals(currentQuery)
                        && scheduledGeneration == requestGeneration
                        && discoverySearchState.mayRunLiveSearch(currentQuery)) {
                    submitDiscoverySearch(false);
                }
            }
        };
        discoverySearchHandler.postDelayed(
                pendingDiscoverySearch, DISCOVERY_SEARCH_DEBOUNCE_MS);
    }

    private void cancelPendingDiscoverySearch() {
        if (pendingDiscoverySearch != null) {
            discoverySearchHandler.removeCallbacks(pendingDiscoverySearch);
            pendingDiscoverySearch = null;
        }
    }

    private void updateDiscoverySearchStage(final int generation, final String status) {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if (generation != requestGeneration || isFinishing()
                        || currentTab != TAB_DISCOVER || !discoverySearchInFlight) {
                    return;
                }
                smartSearchStatus = status;
                renderDiscovery();
            }
        });
    }

    private void submitDiscoverySearch() {
        submitDiscoverySearch(true);
    }

    private void submitDiscoverySearch(final boolean allowOnlineAi) {
        final boolean bypassCache = refreshSavedSearch;
        refreshSavedSearch = false;
        if (!allowOnlineAi && !discoverySearchState.mayRunLiveSearch(discoveryQuery)) {
            return;
        }
        cancelPendingDiscoverySearch();
        if (token == null) {
            discoverySearchInFlight = false;
            showTokenEditor(null);
            return;
        }
        final String query = SmartSearch.cleanQuery(allowOnlineAi && searchInput != null
                ? searchInput.getText().toString() : discoveryQuery);
        if (query.length() < 2) {
            discoverySearchInFlight = false;
            Toast.makeText(this, "Enter at least two characters to search titles.",
                    Toast.LENGTH_LONG).show();
            return;
        }
        String lowered = query.toLowerCase(Locale.ROOT);
        if (lowered.contains("themoviedb.org") || lowered.startsWith("tmdb:")) {
            discoverySearchInFlight = false;
            renderDiscovery();
            Toast.makeText(this,
                    "This discovery source uses IMDb IDs. Search by title or paste an IMDb tt ID.",
                    Toast.LENGTH_LONG).show();
            return;
        }

        discoveryQuery = query;
        if (allowOnlineAi) {
            discoverySearchState.submitted(query);
        }
        final SmartSearch.Plan localPlan = SmartSearch.parse(query);
        final boolean useOnlineAi = !localPlan.directTitleSearch
                && DiscoverySearchState.useOnlineAi(allowOnlineAi, aiSearchConfig != null);
        activeSearchPlan = localPlan;
        lastSearchUsedOnlineAi = false;
        lastAiSearchError = null;
        if (useOnlineAi) {
            smartSearchStatus = aiSearchConfig.isOpenRouterFree()
                    ? "CONTACTING OPENROUTER FREE…"
                    : "CONTACTING AI PROVIDER…";
        } else if (allowOnlineAi && localPlan.shouldUseOnlineAi()) {
            smartSearchStatus =
                    "PRIVATE SMART SEARCH  •  TAP AI TO ENABLE OPTIONAL ONLINE PICKS";
        } else {
            smartSearchStatus = allowOnlineAi ? "MATCHING TITLE WITH CINEMETA…"
                    : "PRIVATE LIVE SEARCH";
        }
        clearDiscoveryReturn();
        final int generation = ++requestGeneration;
        final AiSearchConfigStore.Config aiConfigSnapshot = aiSearchConfig;
        final DiscoveryStore storeSnapshot = new DiscoveryStore(this);
        final String searchCacheKey = DiscoveryStore.searchKey(query, aiConfigSnapshot);
        final List<LibraryCatalog.TitleGroup> librarySnapshot =
                new ArrayList<>(allLoadedTitles);
        loadedTab = TAB_DISCOVER;
        discoverySearchInFlight = true;
        renderDiscovery();
        discoveryExecutor.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    SmartSearch.Plan resolvedPlan = localPlan;
                    boolean usedOnlineAi = false;
                    String aiFallback = null;
                    DiscoveryStore.Entry savedSearch = allowOnlineAi && !bypassCache ? storeSnapshot.cached(searchCacheKey) : null;
                    boolean fromCache = savedSearch != null && !savedSearch.titles.isEmpty();
                    if (fromCache) {
                        resolvedPlan = savedSearch.plan(localPlan);
                        usedOnlineAi = savedSearch.usedAi;
                    } else if (useOnlineAi) {
                        try {
                            resolvedPlan = aiSearchClient.enhance(
                                    query, localPlan, aiConfigSnapshot);
                            usedOnlineAi = true;
                        } catch (AiSearchClient.AiSearchException error) {
                            aiFallback = error.getMessage();
                        }
                    }

                    updateDiscoverySearchStage(
                            generation,
                            usedOnlineAi
                                    ? "AI READY  •  MATCHING TITLES WITH CINEMETA…"
                                    : aiFallback != null
                                            ? "OPENROUTER FAILED  •  USING PRIVATE SEARCH…"
                                            : "MATCHING TITLES WITH CINEMETA…");

                    List<TorBoxClient.DiscoveryTitle> foundTitles =
                            fromCache ? new ArrayList<>(savedSearch.titles) : client.smartSearchTitles(resolvedPlan);
                    if (allowOnlineAi && aiFallback == null && !foundTitles.isEmpty()) {
                        storeSnapshot.put(searchCacheKey, query, resolvedPlan, foundTitles, usedOnlineAi, true);
                    }
                    List<LibraryCatalog.TitleGroup> resolvedLibrary = librarySnapshot;
                    if (resolvedPlan.onlyLibrary && resolvedLibrary.isEmpty()) {
                        List<TorBoxClient.MediaFile> torrentFiles = client.fetchMediaFiles(
                                token, TorBoxClient.Source.TORRENTS);
                        resolvedLibrary = LibraryCatalog.group(torrentFiles);
                    }
                    if (resolvedPlan.onlyLibrary) {
                        foundTitles = filterToLibraryTitles(foundTitles, resolvedLibrary);
                    }

                    final List<TorBoxClient.DiscoveryTitle> titles = foundTitles;
                    final List<LibraryCatalog.TitleGroup> loadedForSearch = resolvedLibrary;
                    final SmartSearch.Plan completedPlan = resolvedPlan;
                    final boolean completedWithAi = usedOnlineAi;
                    final boolean completedFromCache = fromCache;
                    final String fallbackMessage = aiFallback;
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            if (generation != requestGeneration || isFinishing()) {
                                return;
                            }
                            discoverySearchInFlight = false;
                            lastDiscoveryQuery = query;
                            activeSearchPlan = completedPlan;
                            lastSearchUsedOnlineAi = completedWithAi;
                            lastAiSearchError = fallbackMessage;
                            if (completedFromCache) {
                                smartSearchStatus = completedWithAi
                                        ? "SAVED AI SEARCH  •  VERIFIED TITLES" : "SAVED SEARCH  •  CINEMETA";
                            } else if (completedWithAi) {
                                smartSearchStatus = titles.isEmpty()
                                        ? "AI READY  •  NO CATALOGUE MATCH"
                                        : aiConfigSnapshot.isOpenRouterFree()
                                        ? "OPENROUTER FREE  •  RESULTS VERIFIED WITH CINEMETA"
                                        : "AI SMART SEARCH  •  RESULTS VERIFIED WITH CINEMETA";
                            } else if (fallbackMessage != null) {
                                smartSearchStatus = "AI UNAVAILABLE  •  PRIVATE SMART SEARCH USED";
                            } else if (completedPlan.directTitleSearch) {
                                smartSearchStatus = "LIVE TITLE SEARCH  •  CINEMETA";
                            } else {
                                smartSearchStatus = "PRIVATE SMART SEARCH  •  CINEMETA";
                            }
                            if (completedPlan.onlyLibrary && !loadedForSearch.isEmpty()) {
                                allLoadedTitles = new ArrayList<>(loadedForSearch);
                            }
                            discoveryTitles = new ArrayList<>(titles);
                            discoveryResults.clear();
                            selectedDiscoveryTitle = null;
                            selectedSeason = 0;
                            selectedEpisode = 0;
                            loadedTab = TAB_DISCOVER;
                            renderDiscovery();
                            if (fallbackMessage != null && allowOnlineAi) {
                                Toast.makeText(
                                        TorBoxActivity.this,
                                        fallbackMessage,
                                        Toast.LENGTH_LONG).show();
                            }
                        }
                    });
                } catch (final Exception error) {
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            if (generation == requestGeneration && !isFinishing()) {
                                discoverySearchInFlight = false;
                                loadedTab = TAB_DISCOVER;
                                if (discoveryTitles.isEmpty()) {
                                    showLoadError(friendlyError(error));
                                } else {
                                    renderDiscovery();
                                    Toast.makeText(TorBoxActivity.this,
                                            friendlyError(error), Toast.LENGTH_LONG).show();
                                }
                            }
                        }
                    });
                }
            }
        });
    }

    private List<TorBoxClient.DiscoveryTitle> filterToLibraryTitles(
            List<TorBoxClient.DiscoveryTitle> titles,
            List<LibraryCatalog.TitleGroup> libraryTitles) {
        List<TorBoxClient.DiscoveryTitle> matches = new ArrayList<>();
        for (TorBoxClient.DiscoveryTitle title : titles) {
            String titleName = SmartSearch.normalize(title.title);
            boolean found = false;
            for (LibraryCatalog.TitleGroup libraryTitle : libraryTitles) {
                if (libraryTitle.audioOnly || libraryTitle.series != title.isSeries()) {
                    continue;
                }
                if (libraryTitle.metadata != null
                        && title.imdbId.equalsIgnoreCase(libraryTitle.metadata.imdbId)) {
                    found = true;
                    break;
                }
                String libraryName = SmartSearch.normalize(libraryTitle.displayTitle());
                if (titleName.equals(libraryName)
                        || (titleName.length() >= 5 && libraryName.contains(titleName))
                        || (libraryName.length() >= 5 && titleName.contains(libraryName))) {
                    found = true;
                    break;
                }
            }
            if (found) {
                String reason = title.smartReason == null || title.smartReason.trim().isEmpty()
                        ? "IN TORBOX"
                        : title.smartReason + "  •  IN TORBOX";
                matches.add(title.withSmartReason(reason));
            }
        }
        return matches;
    }

    private void renderDiscovery() {
        clearContent();
        TextView explanation = label(
                "Describe what you want to watch. Typing searches privately; Search uses "
                        + "your configured AI. Every result is resolved "
                        + "against Cinemeta before TorBox is used.",
                12f,
                COLOR_MUTED,
                false);
        explanation.setPadding(dp(2), 0, dp(2), dp(11));
        content.addView(explanation);

        if (selectedDiscoveryTitle != null) {
            renderTorrentCandidates();
            return;
        }

        String activeQuery = SmartSearch.cleanQuery(discoveryQuery);
        if (activeQuery.length() < 2) {
            addEmptyState(
                    "What are you in the mood for?",
                    "Search a title or describe it naturally. Live results stay private; "
                            + "the AI button is optional.");
            addSmartSearchExamples();
            return;
        }

        List<TorBoxClient.DiscoveryTitle> visibleTitles =
                matchingDiscoveryTitles(activeQuery);

        if (discoverySearchInFlight) {
            addDiscoverySearchStatus(
                    smartSearchStatus == null ? "Searching Cinemeta…" : smartSearchStatus);
            if (visibleTitles.isEmpty()) {
                return;
            }
        }

        if (activeSearchPlan != null && activeSearchPlan.explanation != null) {
            TextView interpretation = label(
                    activeSearchPlan.explanation,
                    12f,
                    COLOR_ACCENT,
                    true);
            interpretation.setPadding(dp(2), 0, dp(2), dp(4));
            content.addView(interpretation);
        }
        if (smartSearchStatus != null) {
            TextView sourceStatus = label(smartSearchStatus, 9f, COLOR_MUTED, true);
            sourceStatus.setLetterSpacing(0.04f);
            sourceStatus.setPadding(dp(2), 0, dp(2), dp(9));
            content.addView(sourceStatus);
        }
        if (lastAiSearchError != null && !lastAiSearchError.trim().isEmpty()) {
            TextView aiError = label(lastAiSearchError, 11f, COLOR_DANGER, false);
            aiError.setPadding(dp(2), 0, dp(2), dp(9));
            content.addView(aiError);
        }

        TextView summary = label(
                visibleTitles.size()
                        + (visibleTitles.size() == 1 ? " title for “" : " titles for “")
                        + activeQuery + "”",
                12f,
                COLOR_MUTED,
                false);
        summary.setPadding(dp(2), 0, dp(2), dp(10));
        content.addView(summary);

        if (visibleTitles.isEmpty()) {
            boolean unresolvedCastClue = activeSearchPlan != null
                    && activeSearchPlan.castFromTitle != null && !activeSearchPlan.onlineEnhanced;
            addEmptyState(
                    unresolvedCastClue ? "AI needed for this cast clue" : "No matching titles",
                    activeSearchPlan != null && activeSearchPlan.onlyLibrary
                            ? "No matching title is currently in your TorBox torrent library."
                            : unresolvedCastClue
                                    ? "Try the film title or the actor's name, or retry Search when AI is available."
                            : "Try fewer constraints, a shorter title, or another description.");
            return;
        }

        int visibleCount = Math.min(visibleTitles.size(), 50);
        for (int index = 0; index < visibleCount; index++) {
            content.addView(discoveryTitleCard(visibleTitles.get(index)), matchCardParams());
        }
        if (visibleTitles.size() > visibleCount) {
            TextView limit = label(
                    "Showing the first " + visibleCount + " IMDb-backed title matches.",
                    12f,
                    COLOR_MUTED,
                    false);
            limit.setPadding(dp(3), dp(8), dp(3), dp(8));
            content.addView(limit);
        }
        contentScroll.scrollTo(0, 0);
    }

    private List<TorBoxClient.DiscoveryTitle> matchingDiscoveryTitles(String query) {
        if (SmartSearch.cleanQuery(query).equalsIgnoreCase(SmartSearch.cleanQuery(lastDiscoveryQuery))) {
            return new ArrayList<>(discoveryTitles);
        }
        String normalizedQuery = SmartSearch.cleanQuery(query).toLowerCase(Locale.ROOT);
        String[] terms = normalizedQuery.split("\\s+");
        List<TorBoxClient.DiscoveryTitle> matches = new ArrayList<>();
        for (TorBoxClient.DiscoveryTitle title : discoveryTitles) {
            String searchable = ((title.title == null ? "" : title.title) + " "
                    + (title.year == null ? "" : title.year) + " "
                    + (title.description == null ? "" : title.description) + " "
                    + (title.imdbId == null ? "" : title.imdbId) + " "
                    + title.typeLabel()).toLowerCase(Locale.ROOT);
            boolean matchesEveryTerm = true;
            for (String term : terms) {
                if (!term.isEmpty() && !searchable.contains(term)) {
                    matchesEveryTerm = false;
                    break;
                }
            }
            if (matchesEveryTerm) {
                matches.add(title);
            }
        }
        return matches;
    }

    private void addSmartSearchExamples() {
        TextView heading = label("TRY A SMART SEARCH", 10f, COLOR_MUTED, true);
        heading.setLetterSpacing(0.08f);
        heading.setPadding(dp(3), dp(8), dp(3), dp(7));
        content.addView(heading);

        HorizontalScrollView scroller = new HorizontalScrollView(this);
        scroller.setHorizontalScrollBarEnabled(false);
        LinearLayout choices = new LinearLayout(this);
        choices.setOrientation(LinearLayout.HORIZONTAL);
        scroller.addView(choices, new HorizontalScrollView.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(44)));
        content.addView(scroller, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(44)));

        for (final String example : new String[]{
                "Funny British series",
                "Highly rated sci-fi movies",
                "90s action films",
                "A movie under 100 minutes"}) {
            TextView choice = pillButton(example, false);
            choice.setTextSize(10f);
            choice.setContentDescription("Search for " + example);
            choice.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    discoveryQuery = example;
                    changingSearchText = true;
                    searchInput.setText(example);
                    searchInput.setSelection(searchInput.length());
                    changingSearchText = false;
                    submitDiscoverySearch(true);
                }
            });
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, dp(38));
            params.rightMargin = dp(7);
            choices.addView(choice, params);
        }
    }

    private void addDiscoverySearchStatus(String message) {
        LinearLayout status = new LinearLayout(this);
        status.setOrientation(LinearLayout.HORIZONTAL);
        status.setGravity(Gravity.CENTER_VERTICAL);
        status.setPadding(dp(12), dp(8), dp(12), dp(11));

        ProgressBar progress = new ProgressBar(this);
        progress.setIndeterminateTintList(ColorStateList.valueOf(COLOR_ACCENT));
        status.addView(progress, new LinearLayout.LayoutParams(dp(24), dp(24)));

        TextView text = label(message, 12f, COLOR_MUTED, false);
        LinearLayout.LayoutParams textParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        textParams.leftMargin = dp(10);
        status.addView(text, textParams);
        content.addView(status, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private View discoveryTitleCard(final TorBoxClient.DiscoveryTitle titleResult) {
        LinearLayout card = card();
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.TOP);
        card.addView(row, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        int posterWidth = dp(DeviceUi.isTelevision(this) ? 122 : 92);
        int posterHeight = Math.round(posterWidth * 1.48f);
        FrameLayout artwork = new FrameLayout(this);
        artwork.setBackground(rounded(posterColour(titleResult.imdbId), dp(10)));
        artwork.setClipToOutline(true);
        TextView placeholder = label(posterInitials(titleResult.title), 23f, COLOR_TEXT, true);
        placeholder.setGravity(Gravity.CENTER);
        placeholder.setPadding(dp(8), dp(8), dp(8), dp(8));
        artwork.addView(placeholder, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        ImageView poster = new ImageView(this);
        poster.setScaleType(ImageView.ScaleType.CENTER_CROP);
        poster.setVisibility(View.GONE);
        poster.setContentDescription("Poster for " + titleResult.title);
        artwork.addView(poster, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        String artworkUrl = titleResult.posterUrl != null
                ? titleResult.posterUrl : titleResult.backgroundUrl;
        if (artworkUrl != null && artworkUrl.startsWith("https://")) {
            loadPoster(poster, placeholder, artworkUrl);
        }
        row.addView(artwork, new LinearLayout.LayoutParams(posterWidth, posterHeight));

        LinearLayout information = new LinearLayout(this);
        information.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams informationParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        informationParams.leftMargin = dp(12);
        row.addView(information, informationParams);

        TextView title = label(titleResult.title, 16f, COLOR_TEXT, true);
        title.setMaxLines(2);
        title.setEllipsize(TextUtils.TruncateAt.END);
        information.addView(title);

        StringBuilder metadata = new StringBuilder(titleResult.typeLabel());
        if (titleResult.year != null) {
            metadata.append("  •  ").append(titleResult.year);
        }
        metadata.append("  •  IMDb ").append(titleResult.imdbId);
        TextView details = label(metadata.toString(), 11f, COLOR_MUTED, false);
        details.setPadding(0, dp(5), 0,
                titleResult.smartReason == null && titleResult.description == null
                        ? dp(10) : dp(4));
        information.addView(details);

        if (libraryIndex != null && libraryIndex.contains(titleResult)) {
            TextView badge = label("✓  IN YOUR LIBRARY", 9f, COLOR_ACCENT, true);
            badge.setPadding(0, dp(3), 0, dp(6)); information.addView(badge);
        }

        if (titleResult.smartReason != null && !titleResult.smartReason.trim().isEmpty()) {
            TextView smartReason = label(titleResult.smartReason, 9f, COLOR_ACCENT, true);
            smartReason.setLetterSpacing(0.04f);
            smartReason.setPadding(0, dp(1), 0,
                    titleResult.description == null ? dp(10) : dp(5));
            information.addView(smartReason);
        }

        if (titleResult.description != null) {
            TextView description = label(titleResult.description, 12f, COLOR_MUTED, false);
            description.setMaxLines(3);
            description.setEllipsize(TextUtils.TruncateAt.END);
            description.setPadding(0, 0, 0, dp(10));
            information.addView(description);
        }

        View.OnClickListener openTitle = new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                openDiscoveryTitle(titleResult);
            }
        };
        card.setClickable(true);
        card.setFocusable(true);
        card.setContentDescription("Open details for " + titleResult.title);
        DeviceUi.addRemoteFocusStyle(card);
        card.setOnClickListener(openTitle);

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        information.addView(actions, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(40)));

        TextView find = pillButton("OPEN TITLE", true);
        find.setContentDescription("Open details for " + titleResult.title);
        find.setOnClickListener(openTitle);
        actions.addView(find, new LinearLayout.LayoutParams(0, dp(40), 1.35f));

        TextView addToPlaylist = pillButton("+ LIST", false);
        addToPlaylist.setContentDescription("Add " + titleResult.title + " to a playlist");
        addToPlaylist.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                addDiscoveryTitleToPlaylist(titleResult);
            }
        });
        LinearLayout.LayoutParams listParams = new LinearLayout.LayoutParams(0, dp(40), 0.72f);
        listParams.leftMargin = dp(7);
        actions.addView(addToPlaylist, listParams);
        return card;
    }

    private void loadTorrentCandidates(
            final TorBoxClient.DiscoveryTitle titleResult,
            final int season,
            final int episode) {
        selectedDiscoveryTitle = titleResult;
        selectedSeason = season;
        selectedEpisode = episode;
        final int generation = ++requestGeneration;
        loadedTab = -1;
        showLoading("Finding torrent sources with Torrentio Lite…");
        executor.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    final List<TorBoxClient.DiscoveryResult> results =
                            SourceRanker.rank(
                                    TorBoxActivity.this,
                                    client.searchTorrents(titleResult, season, episode));
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            if (generation != requestGeneration || isFinishing()) {
                                return;
                            }
                            discoveryResults = new ArrayList<>(results);
                            loadedTab = TAB_DISCOVER;
                            renderDiscovery();
                        }
                    });
                } catch (final Exception error) {
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            if (generation == requestGeneration && !isFinishing()) {
                                showLoadError(friendlyError(error));
                            }
                        }
                    });
                }
            }
        });
    }

    private void renderTorrentCandidates() {
        String backLabel = discoveryReturnTitleKey == null
                ? "BACK TO TITLES"
                : selectedDiscoveryTitle != null && selectedDiscoveryTitle.isSeries()
                        ? "BACK TO SERIES" : "BACK TO MOVIE";
        TextView back = pillButton(backLabel, false);
        back.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                if (returnToLibrarySeries()) {
                    return;
                }
                selectedDiscoveryTitle = null;
                selectedSeason = 0;
                selectedEpisode = 0;
                discoveryResults.clear();
                renderDiscovery();
            }
        });
        LinearLayout.LayoutParams backParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(38));
        backParams.bottomMargin = dp(10);
        content.addView(back, backParams);

        String episodeLabel = selectedDiscoveryTitle.isSeries()
                ? "  •  S" + selectedSeason + "E" + selectedEpisode
                : "";
        List<TorBoxClient.DiscoveryResult> visibleResults = new ArrayList<>();
        for (TorBoxClient.DiscoveryResult result : discoveryResults) {
            if (MediaFilters.allows(this, result.title, result.sizeBytes)) {
                visibleResults.add(result);
            }
        }
        int hiddenCount = discoveryResults.size() - visibleResults.size();
        TextView summary = label(
                visibleResults.size()
                        + (visibleResults.size() == 1 ? " torrent for " : " torrents for ")
                        + selectedDiscoveryTitle.title + episodeLabel
                        + (hiddenCount > 0
                                ? "  •  " + hiddenCount + " hidden by filter" : ""),
                12f,
                COLOR_MUTED,
                false);
        summary.setPadding(dp(2), 0, dp(2), dp(10));
        content.addView(summary);

        if (visibleResults.isEmpty()) {
            addEmptyState(
                    discoveryResults.isEmpty() ? "No torrent sources" : "All torrents filtered",
                    discoveryResults.isEmpty()
                            ? "Torrentio Lite did not return an info-hash source for this title. "
                                    + "Try another title or episode."
                            : "Change Filter to allow larger files or show 4K sources.");
            return;
        }
        int visibleCount = Math.min(visibleResults.size(), 100);
        for (int index = 0; index < visibleCount; index++) {
            content.addView(discoveryCard(visibleResults.get(index)), matchCardParams());
        }
        if (visibleResults.size() > visibleCount) {
            TextView limit = label(
                    "Showing the first " + visibleCount + " torrent sources.",
                    12f,
                    COLOR_MUTED,
                    false);
            limit.setPadding(dp(3), dp(8), dp(3), dp(8));
            content.addView(limit);
        }
        contentScroll.scrollTo(0, 0);
    }

    private View discoveryCard(final TorBoxClient.DiscoveryResult result) {
        LinearLayout card = card();
        TextView compatibility = label(
                SourceRanker.label(this, result), 9f, COLOR_ACCENT, true);
        compatibility.setLetterSpacing(0.05f);
        compatibility.setPadding(0, 0, 0, dp(5));
        card.addView(compatibility);
        TextView title = label(result.title, 15f, COLOR_TEXT, true);
        title.setMaxLines(3);
        title.setEllipsize(TextUtils.TruncateAt.END);
        card.addView(title);

        StringBuilder metadata = new StringBuilder();
        if (result.sizeBytes > 0L) {
            metadata.append(formatBytes(result.sizeBytes));
        }
        if (result.seeders >= 0) {
            if (metadata.length() > 0) {
                metadata.append("  •  ");
            }
            metadata.append(result.seeders)
                    .append(result.seeders == 1 ? " seeder" : " seeders");
        }
        if (metadata.length() > 0) {
            metadata.append("  •  ");
        }
        metadata.append("STREMIO TORRENT SOURCE");
        if (result.sourceLabel != null && !result.sourceLabel.equalsIgnoreCase("Torrentio Lite")) {
            metadata.append("  •  ").append(result.sourceLabel);
        }
        TextView details = label(metadata.toString(), 11f, COLOR_MUTED, false);
        details.setPadding(0, dp(6), 0, dp(10));
        card.addView(details);

        String actionLabel = !result.added
                ? "ADD & PLAY"
                : result.preparing
                        ? "PREPARING PLAYBACK…"
                        : result.readyFile != null ? "PLAY" : "TRY PLAY AGAIN";
        TextView add = pillButton(actionLabel, !result.preparing);
        add.setContentDescription(actionLabel + " " + result.title);
        if (!result.preparing) {
            add.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    if (!result.added) {
                        confirmAddDiscoveryResult(result);
                    } else if (result.readyFile != null) {
                        resolveAndPlay(result.readyFile,selectedDiscoveryTitle);
                    } else {
                        prepareAddedDiscoveryResult(result);
                    }
                }
            });
        } else {
            add.setClickable(false);
            add.setFocusable(false);
        }
        card.addView(add, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(40)));
        return card;
    }

    private void confirmAddDiscoveryResult(final TorBoxClient.DiscoveryResult result) {
        String size = result.sizeBytes > 0L ? "\n\nSize: " + formatBytes(result.sizeBytes) : "";
        new AlertDialog.Builder(this)
                .setTitle("Add and play?")
                .setMessage(result.title + size
                        + "\n\nThis info hash came from a Stremio torrent source. TorBox will "
                        + "add the torrent only after you confirm. PlainPlayer will start it "
                        + "automatically as soon as TorBox reports the file ready. Continue only "
                        + "for content you are entitled to access.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Add & Play", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        addDiscoveryResult(result);
                    }
                })
                .show();
    }

    private void addDiscoveryResult(final TorBoxClient.DiscoveryResult result) {
        if (token == null) {
            showTokenEditor(null);
            return;
        }
        final TorBoxClient.DiscoveryTitle title = selectedDiscoveryTitle;
        final int season = selectedSeason;
        final int episode = selectedEpisode;
        final int generation = ++requestGeneration;
        result.preparing = true;
        renderDiscovery();
        Toast.makeText(this, "Adding to TorBox…", Toast.LENGTH_SHORT).show();
        executor.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    final TorBoxClient.AddedTorrent added = client.addTorrent(token, result);
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            if (generation != requestGeneration || isFinishing()) {
                                return;
                            }
                            result.added = true;
                            result.addedTorrent = added;
                            result.preparing = true;
                            renderDiscovery();
                            Toast.makeText(TorBoxActivity.this,
                                    "Added. Waiting for TorBox to prepare playback…",
                                    Toast.LENGTH_LONG).show();
                        }
                    });
                    waitForAddedTorrentAndPlay(
                            result, added, title, season, episode, generation);
                } catch (final Exception error) {
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            if (generation != requestGeneration || isFinishing()) {
                                return;
                            }
                            result.preparing = false;
                            renderDiscovery();
                            Toast.makeText(TorBoxActivity.this,
                                    friendlyError(error), Toast.LENGTH_LONG).show();
                        }
                    });
                }
            }
        });
    }

    private void prepareAddedDiscoveryResult(final TorBoxClient.DiscoveryResult result) {
        if (token == null) {
            showTokenEditor(null);
            return;
        }
        final TorBoxClient.AddedTorrent added = result.addedTorrent;
        if (added == null) {
            Toast.makeText(this,
                    "Refresh the library to play this item.", Toast.LENGTH_LONG).show();
            return;
        }
        final TorBoxClient.DiscoveryTitle title = selectedDiscoveryTitle;
        final int season = selectedSeason;
        final int episode = selectedEpisode;
        final int generation = ++requestGeneration;
        result.preparing = true;
        renderDiscovery();
        Toast.makeText(this,
                "Checking whether TorBox is ready…", Toast.LENGTH_SHORT).show();
        executor.execute(new Runnable() {
            @Override
            public void run() {
                waitForAddedTorrentAndPlay(
                        result, added, title, season, episode, generation);
            }
        });
    }

    private void waitForAddedTorrentAndPlay(
            final TorBoxClient.DiscoveryResult result,
            final TorBoxClient.AddedTorrent added,
            final TorBoxClient.DiscoveryTitle title,
            final int season,
            final int episode,
            final int generation) {
        TorBoxClient.TorrentStatus lastStatus = null;
        try {
            for (int attempt = 0; attempt < 16; attempt++) {
                if (attempt > 0) {
                    Thread.sleep(2500L);
                }
                if (Thread.currentThread().isInterrupted()) {
                    return;
                }
                lastStatus = client.fetchTorrentStatus(token, added);
                if (!lastStatus.ready) {
                    continue;
                }
                final TorBoxClient.MediaFile mediaFile = chooseAutoPlayFile(
                        lastStatus.files, title, season, episode);
                if (mediaFile == null) {
                    String message = lastStatus.files.isEmpty()
                            ? "TorBox finished preparing the torrent, but it contains no playable "
                                    + "audio or video file."
                            : "TorBox is ready, but PlainPlayer could not identify the exact "
                                    + "episode in this multi-file torrent.";
                    throw new TorBoxClient.ApiException(message);
                }
                List<TorBoxClient.MediaFile> autoplayFiles = title != null && title.isSeries()
                        ? seriesAutoplayFiles(lastStatus.files, mediaFile)
                        : Collections.singletonList(mediaFile);
                final ResolvedPlaybackQueue playbackQueue =
                        resolvePlaybackQueue(autoplayFiles, title);
                if (title != null && title.isSeries() && playbackQueue.size() > 0
                        && playbackQueue.seriesEpisodeAt(0) < 1) {
                    playbackQueue.setEpisode(0, title, season, episode);
                }
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (generation != requestGeneration || isFinishing()) {
                            return;
                        }
                        result.added = true;
                        result.preparing = false;
                        result.addedTorrent = added;
                        result.readyFile = mediaFile;
                        renderDiscovery();
                        launchResolvedPlaybackQueue(
                                playbackQueue,
                                title == null ? mediaFile.name : title.title);
                    }
                });
                return;
            }

            final String state = lastStatus == null || lastStatus.state == null
                    ? "preparing" : lastStatus.state;
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    if (generation != requestGeneration || isFinishing()) {
                        return;
                    }
                    result.added = true;
                    result.preparing = false;
                    result.addedTorrent = added;
                    renderDiscovery();
                    Toast.makeText(TorBoxActivity.this,
                            "Added, but TorBox is still " + state
                                    + ". Tap Try Play Again later.",
                            Toast.LENGTH_LONG).show();
                }
            });
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        } catch (final Exception error) {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    if (generation != requestGeneration || isFinishing()) {
                        return;
                    }
                    result.added = true;
                    result.preparing = false;
                    result.addedTorrent = added;
                    renderDiscovery();
                    Toast.makeText(TorBoxActivity.this,
                            "Added to TorBox. " + friendlyError(error)
                                    + " Tap Try Play Again later.",
                            Toast.LENGTH_LONG).show();
                }
            });
        }
    }

    private static TorBoxClient.MediaFile chooseAutoPlayFile(
            List<TorBoxClient.MediaFile> files,
            TorBoxClient.DiscoveryTitle title,
            int season,
            int episode) {
        if (files == null || files.isEmpty()) {
            return null;
        }
        TorBoxClient.MediaFile best = null;
        if (title != null && title.isSeries() && season > 0 && episode > 0) {
            for (TorBoxClient.MediaFile file : files) {
                LibraryCatalog.EpisodeNumber number = LibraryCatalog.episodeNumber(file);
                if (number != null && number.season == season && number.episode == episode
                        && (best == null || file.sizeBytes > best.sizeBytes)) {
                    best = file;
                }
            }
            if (best != null) {
                return best;
            }
            return files.size() == 1 ? files.get(0) : null;
        }
        for (TorBoxClient.MediaFile file : files) {
            if (best == null || file.sizeBytes > best.sizeBytes) {
                best = file;
            }
        }
        return best;
    }

    private void resolveAndPlaySeries(
            final LibraryCatalog.TitleGroup title,
            final TorBoxClient.MediaFile mediaFile) {
        if (!seriesAutoplayEnabled()) {
            resolveAndPlay(mediaFile,title.metadata);
            return;
        }
        final List<TorBoxClient.MediaFile> queueFiles =
                seriesAutoplayFiles(title.files, mediaFile);
        final int generation = ++requestGeneration;
        Toast.makeText(this,
                queueFiles.size() > 1
                        ? "Preparing episode autoplay…"
                        : "Preparing secure TorBox stream…",
                Toast.LENGTH_SHORT).show();
        executor.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    final ResolvedPlaybackQueue playbackQueue =
                            resolvePlaybackQueue(queueFiles, title.metadata);
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            if (generation != requestGeneration || isFinishing()) {
                                return;
                            }
                            launchResolvedPlaybackQueue(playbackQueue, title.displayTitle());
                        }
                    });
                } catch (final Exception error) {
                    showOperationError(generation, error);
                }
            }
        });
    }

    private List<TorBoxClient.MediaFile> seriesAutoplayFiles(
            List<TorBoxClient.MediaFile> availableFiles,
            TorBoxClient.MediaFile startFile) {
        List<TorBoxClient.MediaFile> queue = new ArrayList<>();
        queue.add(startFile);
        if (!seriesAutoplayEnabled() || availableFiles == null || availableFiles.isEmpty()) {
            return queue;
        }
        final long startOrder = autoplayEpisodeOrder(startFile);
        if (startOrder == Long.MAX_VALUE) {
            return queue;
        }

        List<TorBoxClient.MediaFile> sorted = new ArrayList<>(availableFiles);
        Collections.sort(sorted, new Comparator<TorBoxClient.MediaFile>() {
            @Override
            public int compare(TorBoxClient.MediaFile left, TorBoxClient.MediaFile right) {
                long leftOrder = autoplayEpisodeOrder(left);
                long rightOrder = autoplayEpisodeOrder(right);
                if (leftOrder != rightOrder) {
                    return Long.compare(leftOrder, rightOrder);
                }
                return Long.compare(right.sizeBytes, left.sizeBytes);
            }
        });

        Set<Long> addedEpisodes = new HashSet<>();
        addedEpisodes.add(startOrder);
        for (TorBoxClient.MediaFile candidate : sorted) {
            long order = autoplayEpisodeOrder(candidate);
            if (order <= startOrder || order == Long.MAX_VALUE
                    || addedEpisodes.contains(order)
                    || candidate.mimeType == null
                    || !candidate.mimeType.startsWith("video/")
                    || !MediaFilters.allows(
                            this,
                            candidate.parentName + " " + candidate.name,
                            candidate.sizeBytes)) {
                continue;
            }
            queue.add(candidate);
            addedEpisodes.add(order);
            if (queue.size() >= SERIES_AUTOPLAY_QUEUE_LIMIT) {
                break;
            }
        }
        return queue;
    }

    private static long autoplayEpisodeOrder(TorBoxClient.MediaFile mediaFile) {
        LibraryCatalog.EpisodeNumber number = LibraryCatalog.episodeNumber(mediaFile);
        if (number == null) {
            return Long.MAX_VALUE;
        }
        return (long) number.season * 100_000L + number.episode;
    }

    private ResolvedPlaybackQueue resolvePlaybackQueue(
            List<TorBoxClient.MediaFile> mediaFiles,
            TorBoxClient.DiscoveryTitle seriesMetadata) throws Exception {
        ResolvedPlaybackQueue queue = new ResolvedPlaybackQueue();
        for (TorBoxClient.MediaFile mediaFile : mediaFiles) {
            try {
                queue.add(
                        mediaFile,
                        client.requestDownloadUrl(token, mediaFile),
                        seriesMetadata);
            } catch (Exception error) {
                if (queue.size() == 0) {
                    throw error;
                }
            }
        }
        return queue;
    }

    private void launchResolvedPlaybackQueue(
            ResolvedPlaybackQueue queue,
            String seriesTitle) {
        if (queue == null || queue.size() == 0) {
            Toast.makeText(this, "No playable episode was available.", Toast.LENGTH_LONG).show();
            return;
        }
        enqueueSmartNextEpisodes(queue);
        if (queue.size() == 1) {
            Intent intent = new Intent(this, MainActivity.class)
                    .setAction(MainActivity.ACTION_OPEN_INTERNAL)
                    .putExtra(MainActivity.EXTRA_INTERNAL_URI, queue.uris.get(0))
                    .putExtra(MainActivity.EXTRA_INTERNAL_TITLE, queue.titles.get(0))
                    .putExtra(MainActivity.EXTRA_INTERNAL_MIME, queue.mimeTypes.get(0))
                    .putExtra(MainActivity.EXTRA_INTERNAL_REMEMBER, false)
                    .putExtra(MainActivity.EXTRA_INTERNAL_AUTOPLAY, true)
                    .putExtra(SeriesAutoplay.EXTRA_IMDB_ID, queue.seriesImdbIds.get(0))
                    .putExtra(SeriesAutoplay.EXTRA_TITLE, queue.seriesTitles.get(0))
                    .putExtra(SeriesAutoplay.EXTRA_SEASON, queue.seriesSeasons.get(0))
                    .putExtra(SeriesAutoplay.EXTRA_EPISODE, queue.seriesEpisodes.get(0));
            startActivity(intent);
            return;
        }

        boolean[] remembers = new boolean[queue.size()];
        Intent intent = new Intent(this, MainActivity.class)
                .setAction(MainActivity.ACTION_OPEN_INTERNAL_PLAYLIST)
                .putStringArrayListExtra(MainActivity.EXTRA_PLAYLIST_URIS, queue.uris)
                .putStringArrayListExtra(MainActivity.EXTRA_PLAYLIST_TITLES, queue.titles)
                .putStringArrayListExtra(MainActivity.EXTRA_PLAYLIST_MIMES, queue.mimeTypes)
                .putStringArrayListExtra(MainActivity.EXTRA_PLAYLIST_SOURCES, queue.sources)
                .putStringArrayListExtra(
                        MainActivity.EXTRA_PLAYLIST_SERIES_IMDB_IDS, queue.seriesImdbIds)
                .putStringArrayListExtra(
                        MainActivity.EXTRA_PLAYLIST_SERIES_TITLES, queue.seriesTitles)
                .putExtra(
                        MainActivity.EXTRA_PLAYLIST_SERIES_SEASONS,
                        integerArray(queue.seriesSeasons))
                .putExtra(
                        MainActivity.EXTRA_PLAYLIST_SERIES_EPISODES,
                        integerArray(queue.seriesEpisodes))
                .putExtra(MainActivity.EXTRA_PLAYLIST_REMEMBER, remembers)
                .putExtra(MainActivity.EXTRA_PLAYLIST_NAME,
                        (seriesTitle == null || seriesTitle.trim().isEmpty()
                                ? "Series" : seriesTitle) + " • Autoplay")
                .putExtra(MainActivity.EXTRA_PLAYLIST_RETURN_TO_LIBRARY, true);
        startActivity(intent);
        Toast.makeText(this,
                queue.size() + " episodes queued for autoplay.",
                Toast.LENGTH_SHORT).show();
    }

    private void enqueueSmartNextEpisodes(ResolvedPlaybackQueue queue) {
        int requested = new PlayerPreferences(this).autoDownloadCount();
        if (requested <= 0 || queue == null || queue.size() < 2) {
            return;
        }
        int started = 0;
        for (int index = 1; index < queue.size() && started < requested; index++) {
            TorBoxClient.MediaFile mediaFile = queue.mediaFiles.get(index);
            if (TorBoxDownloads.contains(this, mediaFile)) {
                continue;
            }
            try {
                TorBoxDownloads.enqueue(this, queue.uris.get(index), mediaFile);
                started++;
            } catch (Exception ignored) {
                // Playback should never be blocked by an optional background download.
            }
        }
        if (started > 0) {
            Toast.makeText(this,
                    "Smart download queued " + started + " next episode"
                            + (started == 1 ? "." : "s."),
                    Toast.LENGTH_SHORT).show();
        }
    }

    private static int[] integerArray(List<Integer> values) {
        int[] result = new int[values.size()];
        for (int index = 0; index < values.size(); index++) {
            result[index] = values.get(index);
        }
        return result;
    }

    private void resolveAndPlay(final TorBoxClient.MediaFile mediaFile) {resolveAndPlay(mediaFile,null);}
    private void resolveAndPlay(final TorBoxClient.MediaFile mediaFile,final TorBoxClient.DiscoveryTitle subtitleMetadata) {
        if (token == null) {
            showTokenEditor(null);
            return;
        }
        final LibraryCatalog.EpisodeNumber number=LibraryCatalog.episodeNumber(mediaFile);
        final int subtitleSeason=number!=null?number.season:subtitleMetadata==selectedDiscoveryTitle?selectedSeason:-1;
        final int subtitleEpisode=number!=null?number.episode:subtitleMetadata==selectedDiscoveryTitle?selectedEpisode:0;
        final int generation = ++requestGeneration;
        Toast.makeText(this, "Preparing secure TorBox stream…", Toast.LENGTH_SHORT).show();
        executor.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    final String streamUrl = client.requestDownloadUrl(token, mediaFile);
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            if (generation != requestGeneration || isFinishing()) {
                                return;
                            }
                            Intent intent = new Intent(TorBoxActivity.this, MainActivity.class)
                                    .setAction(MainActivity.ACTION_OPEN_INTERNAL)
                                    .putExtra(MainActivity.EXTRA_INTERNAL_URI, streamUrl)
                                    .putExtra(MainActivity.EXTRA_INTERNAL_TITLE, mediaFile.name)
                                    .putExtra(MainActivity.EXTRA_INTERNAL_MIME, mediaFile.mimeType)
                                    .putExtra(MainActivity.EXTRA_INTERNAL_REMEMBER, false)
                                    .putExtra(MainActivity.EXTRA_INTERNAL_AUTOPLAY, true);
                            if(subtitleMetadata!=null && (!subtitleMetadata.isSeries() || subtitleSeason>=0 && subtitleEpisode>0)) {
                                intent.putExtra(SeriesAutoplay.EXTRA_IMDB_ID,subtitleMetadata.imdbId).putExtra(SeriesAutoplay.EXTRA_TITLE,subtitleMetadata.title)
                                    .putExtra(SeriesAutoplay.EXTRA_SEASON,subtitleMetadata.isSeries()?subtitleSeason:-1).putExtra(SeriesAutoplay.EXTRA_EPISODE,subtitleMetadata.isSeries()?subtitleEpisode:0);
                            }
                            startActivity(intent);
                        }
                    });
                } catch (final Exception error) {
                    showOperationError(generation, error);
                }
            }
        });
    }

    private void resolveAndDownload(final TorBoxClient.MediaFile mediaFile) {
        if (token == null) {
            showTokenEditor(null);
            return;
        }
        final int generation = ++requestGeneration;
        Toast.makeText(this, "Preparing offline download…", Toast.LENGTH_SHORT).show();
        executor.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    String downloadUrl = client.requestDownloadUrl(token, mediaFile);
                    TorBoxDownloads.enqueue(TorBoxActivity.this, downloadUrl, mediaFile);
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            if (generation != requestGeneration || isFinishing()) {
                                return;
                            }
                            Toast.makeText(TorBoxActivity.this,
                                    "Download started. Android will notify you when it is ready.",
                                    Toast.LENGTH_LONG).show();
                            currentTab = TAB_OFFLINE;
                            updateTabs();
                            loadCurrentTab();
                        }
                    });
                } catch (final Exception error) {
                    showOperationError(generation, error);
                }
            }
        });
    }

    private void showOperationError(final int generation, final Exception error) {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if (generation == requestGeneration && !isFinishing()) {
                    Toast.makeText(TorBoxActivity.this,
                            friendlyError(error), Toast.LENGTH_LONG).show();
                }
            }
        });
    }

    private void renderOffline(List<TorBoxDownloads.DownloadRecord> records) {
        loadedDownloads = new ArrayList<>(records);
        loadedTab = currentTab;
        renderFilteredOffline();
    }

    private void renderFilteredOffline() {
        String query = libraryQuery.trim().toLowerCase(Locale.ROOT);
        List<TorBoxDownloads.DownloadRecord> filtered = new ArrayList<>();
        for (TorBoxDownloads.DownloadRecord record : loadedDownloads) {
            if (query.isEmpty()
                    || contains(record.name, query)
                    || contains(record.mimeType, query)
                    || contains(downloadStatus(record), query)) {
                filtered.add(record);
            }
        }

        clearContent();
        String count = query.isEmpty()
                ? filtered.size() + (filtered.size() == 1 ? " offline item" : " offline items")
                : filtered.size() + " of " + loadedDownloads.size() + " offline items";
        TextView summary = label(
                count,
                12f,
                COLOR_MUTED,
                false);
        summary.setPadding(dp(2), 0, dp(2), dp(10));
        content.addView(summary);

        if (filtered.isEmpty()) {
            addEmptyState(
                    query.isEmpty() ? "Nothing saved yet" : "No offline matches",
                    query.isEmpty()
                            ? "Choose Save offline beside a TorBox file. Downloads live in "
                                    + "PlainPlayer's app folder and require no broad storage permission."
                            : "Try a different file name, format, or download state.");
            return;
        }
        for (TorBoxDownloads.DownloadRecord record : filtered) {
            content.addView(downloadCard(record), matchCardParams());
        }
        contentScroll.scrollTo(0, 0);
    }

    private View downloadCard(final TorBoxDownloads.DownloadRecord record) {
        LinearLayout card = card();
        TextView name = label(record.name, 15f, COLOR_TEXT, true);
        name.setMaxLines(2);
        name.setEllipsize(TextUtils.TruncateAt.END);
        card.addView(name);

        TextView state = label(downloadStatus(record), 11f,
                record.status == DownloadManager.STATUS_FAILED ? COLOR_DANGER : COLOR_MUTED,
                false);
        LinearLayout.LayoutParams stateParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        stateParams.topMargin = dp(5);
        card.addView(state, stateParams);

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams actionParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(40));
        actionParams.topMargin = dp(10);
        card.addView(actions, actionParams);

        if (record.isComplete()) {
            TextView play = pillButton("PLAY OFFLINE", true);
            play.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    playOffline(record);
                }
            });
            actions.addView(play, new LinearLayout.LayoutParams(0, dp(38), 1f));

            TextView addToPlaylist = pillButton("+ LIST", false);
            addToPlaylist.setContentDescription(
                    "Add " + record.name + " to an offline playlist");
            addToPlaylist.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    addOfflineDownloadToPlaylist(record);
                }
            });
            LinearLayout.LayoutParams playlistParams = new LinearLayout.LayoutParams(
                    0, dp(38), 0.72f);
            playlistParams.leftMargin = dp(8);
            actions.addView(addToPlaylist, playlistParams);
        } else {
            TextView waiting = pillButton("REFRESH STATUS", false);
            waiting.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    loadCurrentTab();
                }
            });
            actions.addView(waiting, new LinearLayout.LayoutParams(0, dp(38), 1f));
        }

        TextView remove = pillButton("REMOVE", false);
        remove.setTextColor(COLOR_DANGER);
        remove.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                confirmRemoveDownload(record);
            }
        });
        LinearLayout.LayoutParams removeParams = new LinearLayout.LayoutParams(0, dp(38), 0.72f);
        removeParams.leftMargin = dp(8);
        actions.addView(remove, removeParams);
        return card;
    }

    private void playOffline(TorBoxDownloads.DownloadRecord record) {
        File file = new File(record.path);
        if (!record.isComplete() || !TorBoxDownloads.isOwnedPath(this, record.path)) {
            Toast.makeText(this, "This offline file is no longer available.",
                    Toast.LENGTH_LONG).show();
            loadCurrentTab();
            return;
        }
        Intent intent = new Intent(this, MainActivity.class)
                .setAction(MainActivity.ACTION_OPEN_INTERNAL)
                .putExtra(MainActivity.EXTRA_INTERNAL_URI, Uri.fromFile(file).toString())
                .putExtra(MainActivity.EXTRA_INTERNAL_TITLE, record.name)
                .putExtra(MainActivity.EXTRA_INTERNAL_MIME, record.mimeType)
                .putExtra(MainActivity.EXTRA_INTERNAL_REMEMBER, true);
        startActivity(intent);
    }

    private void confirmRemoveDownload(final TorBoxDownloads.DownloadRecord record) {
        new AlertDialog.Builder(this)
                .setTitle("Remove offline item?")
                .setMessage(record.name)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Remove", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        TorBoxDownloads.remove(TorBoxActivity.this, record);
                        loadCurrentTab();
                    }
                })
                .show();
    }

    private void showLoading(String message) {
        clearContent();
        LinearLayout holder = new LinearLayout(this);
        holder.setOrientation(LinearLayout.VERTICAL);
        holder.setGravity(Gravity.CENTER);
        holder.setPadding(dp(24), dp(70), dp(24), dp(40));
        content.addView(holder, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        ProgressBar progress = new ProgressBar(this);
        progress.setIndeterminateTintList(ColorStateList.valueOf(COLOR_ACCENT));
        holder.addView(progress, new LinearLayout.LayoutParams(dp(46), dp(46)));

        TextView label = label(message, 13f, COLOR_MUTED, false);
        label.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams labelParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        labelParams.topMargin = dp(14);
        holder.addView(label, labelParams);
    }

    private void showLoadError(String message) {
        clearContent();
        addEmptyState(
                currentTab == TAB_DISCOVER ? "Could not load discovery" : "Could not load TorBox",
                message);
        TextView retry = pillButton("TRY AGAIN", true);
        retry.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                if (currentTab == TAB_DISCOVER) {
                    if (selectedDiscoveryTitle == null) {
                        submitDiscoverySearch();
                    } else {
                        loadTorrentCandidates(
                                selectedDiscoveryTitle,
                                selectedSeason,
                                selectedEpisode);
                    }
                } else {
                    loadCurrentTab();
                }
            }
        });
        LinearLayout.LayoutParams retryParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(44));
        retryParams.topMargin = dp(12);
        content.addView(retry, retryParams);
    }

    private void addEmptyState(String title, String message) {
        LinearLayout empty = card();
        empty.setGravity(Gravity.CENTER_HORIZONTAL);
        TextView icon = label("☁", 52f, COLOR_ACCENT, true);
        icon.setGravity(Gravity.CENTER);
        empty.addView(icon, new LinearLayout.LayoutParams(dp(90), dp(70)));

        TextView heading = label(title, 18f, COLOR_TEXT, true);
        heading.setGravity(Gravity.CENTER);
        empty.addView(heading);

        TextView detail = label(message, 13f, COLOR_MUTED, false);
        detail.setGravity(Gravity.CENTER);
        detail.setPadding(dp(8), dp(8), dp(8), dp(6));
        empty.addView(detail);
        content.addView(empty, matchCardParams());
    }

    private void updateTabs() {
        for (int index = 0; index < tabViews.size(); index++) {
            boolean selected = index < tabIds.size() && tabIds.get(index) == currentTab;
            TextView tab = tabViews.get(index);
            tab.setTextColor(selected ? COLOR_BACKGROUND : COLOR_TEXT);
            tab.setBackground(ripple(
                    selected ? COLOR_ACCENT : COLOR_SURFACE_RAISED,
                    dp(18)));
        }
        updateBottomNavigation();
    }

    private void configureSearchBar() {
        if (searchInput == null || searchAction == null || aiSearchButton == null) {
            return;
        }
        boolean discovery = currentTab == TAB_DISCOVER;
        String value = discovery ? discoveryQuery : libraryQuery;
        changingSearchText = true;
        searchInput.setText(value);
        searchInput.setSelection(searchInput.length());
        changingSearchText = false;
        String inputHint = discovery
                ? "Describe a film or series…"
                : currentTab == TAB_ALL
                        ? "Search all completed media"
                        : currentTab == TAB_OFFLINE
                                ? "Search offline files"
                                : "Search loaded files";
        searchInput.setHint(DeviceUi.isTelevision(this)
                ? "SELECT TO TYPE  •  " + inputHint
                : inputHint);
        searchAction.setText(discovery ? "SEARCH" : "CLEAR");
        searchAction.setTextColor(discovery ? COLOR_BACKGROUND : COLOR_TEXT);
        searchAction.setBackground(ripple(
                discovery ? COLOR_ACCENT : COLOR_SURFACE_RAISED,
                dp(19)));
        searchAction.setContentDescription(discovery
                ? "Run Smart Search"
                : "Clear library search");
        aiSearchButton.setVisibility(discovery ? View.VISIBLE : View.GONE);
        if (aiSearchConfig == null) {
            aiSearchButton.setText("AI");
            aiSearchButton.setTextColor(COLOR_TEXT);
            aiSearchButton.setBackground(ripple(COLOR_SURFACE_RAISED, dp(19)));
        } else {
            aiSearchButton.setText(aiSearchConfig.isOpenRouterFree() ? "AI FREE" : "AI+");
            aiSearchButton.setTextColor(COLOR_BACKGROUND);
            aiSearchButton.setBackground(ripple(COLOR_ACCENT, dp(19)));
        }
        refreshButton.setContentDescription(discovery
                ? "Repeat title search"
                : "Refresh TorBox library");
    }

    private void applyLocalFilter() {
        if (loadedTab != currentTab) {
            return;
        }
        if (currentTab == TAB_OFFLINE) {
            renderFilteredOffline();
        } else if (currentTab != TAB_DISCOVER) {
            renderFilteredFiles();
        }
    }

    private void clearContent() {
        posterBindings.clear();
        content.removeAllViews();
        contentScroll.scrollTo(0, 0);
    }

    private TorBoxClient.Source sourceForTab(int tab) {
        if (tab == TAB_USENET) {
            return TorBoxClient.Source.USENET;
        }
        if (tab == TAB_WEB) {
            return TorBoxClient.Source.WEB_DOWNLOADS;
        }
        return TorBoxClient.Source.TORRENTS;
    }

    private static boolean contains(String value, String query) {
        return value != null && value.toLowerCase(Locale.ROOT).contains(query);
    }

    private String friendlyError(Exception error) {
        if (error instanceof TorBoxClient.ApiException) {
            return error.getMessage();
        }
        if (error instanceof IOException) {
            return "Could not reach TorBox. Check your connection and try again.";
        }
        String message = error.getMessage();
        return message == null || message.trim().isEmpty()
                ? "PlainPlayer could not complete that TorBox request."
                : message;
    }

    private String downloadStatus(TorBoxDownloads.DownloadRecord record) {
        if (record.status == DownloadManager.STATUS_SUCCESSFUL) {
            long size = new File(record.path).isFile()
                    ? new File(record.path).length()
                    : record.totalBytes;
            return "READY OFFLINE  •  " + formatBytes(size) + "  •  " + record.mimeType;
        }
        if (record.status == DownloadManager.STATUS_FAILED) {
            return "DOWNLOAD FAILED  •  TAP REMOVE AND TRY AGAIN";
        }
        if (record.status == DownloadManager.STATUS_PAUSED) {
            return "DOWNLOAD PAUSED  •  " + progressText(record);
        }
        if (record.status == DownloadManager.STATUS_RUNNING) {
            return "DOWNLOADING  •  " + progressText(record);
        }
        return "WAITING TO DOWNLOAD";
    }

    private String progressText(TorBoxDownloads.DownloadRecord record) {
        if (record.totalBytes > 0L) {
            long percent = Math.min(100L, record.downloadedBytes * 100L / record.totalBytes);
            return percent + "%  •  " + formatBytes(record.downloadedBytes)
                    + " / " + formatBytes(record.totalBytes);
        }
        return formatBytes(record.downloadedBytes);
    }

    private void openWebPage(String url) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (ActivityNotFoundException error) {
            Toast.makeText(this, "No web browser is available.", Toast.LENGTH_LONG).show();
        }
    }

    private void configureTvInput(
            final EditText input,
            final String title,
            final boolean secret,
            final boolean numeric) {
        if (!DeviceUi.isTelevision(this)) {
            return;
        }
        input.setShowSoftInputOnFocus(false);
        input.setContentDescription(title + ". Select to open the PlainPlayer keyboard.");
        DeviceUi.addRemoteFocusStyle(input);
        input.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                TvKeyboardDialog.show(
                        TorBoxActivity.this,
                        title,
                        input.getText().toString(),
                        secret,
                        numeric,
                        new TvKeyboardDialog.Listener() {
                            @Override
                            public void onTextEntered(String value) {
                                input.setText(value);
                                input.setSelection(input.length());
                                input.requestFocus();
                            }
                        });
            }
        });
    }

    private LinearLayout card() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(15), dp(14), dp(15), dp(14));
        card.setBackground(ripple(COLOR_SURFACE, dp(15)));
        return card;
    }

    private LinearLayout.LayoutParams matchCardParams() {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.bottomMargin = dp(9);
        return params;
    }

    private TextView label(String text, float sizeSp, int colour, boolean bold) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextSize(sizeSp);
        view.setTextColor(colour);
        view.setGravity(Gravity.CENTER_VERTICAL);
        view.setLineSpacing(0f, 1.08f);
        if (bold) {
            view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        }
        return view;
    }

    private TextView pillButton(String text, boolean accent) {
        TextView button = label(text, 11f, accent ? COLOR_BACKGROUND : COLOR_TEXT, true);
        button.setGravity(Gravity.CENTER);
        button.setPadding(dp(12), 0, dp(12), 0);
        button.setBackground(ripple(
                accent ? COLOR_ACCENT : COLOR_SURFACE_RAISED,
                dp(19)));
        button.setClickable(true);
        button.setFocusable(true);
        DeviceUi.addRemoteFocusStyle(button);
        return button;
    }

    private TextView roundButton(String text, String description) {
        TextView button = label(text, 18f, COLOR_TEXT, true);
        button.setGravity(Gravity.CENTER);
        button.setBackground(ripple(COLOR_SURFACE_RAISED, dp(22)));
        button.setContentDescription(description);
        button.setClickable(true);
        button.setFocusable(true);
        DeviceUi.addRemoteFocusStyle(button);
        return button;
    }

    private Drawable rounded(int colour, float radius) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(colour);
        shape.setCornerRadius(radius);
        return shape;
    }

    private Drawable ripple(int colour, float radius) {
        Drawable contentDrawable = rounded(colour, radius);
        Drawable mask = rounded(Color.WHITE, radius);
        return new RippleDrawable(
                ColorStateList.valueOf(Color.argb(55, 255, 255, 255)),
                contentDrawable,
                mask);
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private static String formatBytes(long bytes) {
        if (bytes <= 0L) {
            return "Unknown size";
        }
        double value = bytes;
        String[] units = {"B", "KB", "MB", "GB", "TB"};
        int unit = 0;
        while (value >= 1024d && unit < units.length - 1) {
            value /= 1024d;
            unit++;
        }
        return unit == 0
                ? String.format(Locale.getDefault(), "%.0f %s", value, units[unit])
                : String.format(Locale.getDefault(), "%.1f %s", value, units[unit]);
    }
}
