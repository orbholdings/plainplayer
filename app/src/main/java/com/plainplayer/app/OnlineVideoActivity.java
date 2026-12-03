package com.plainplayer.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputFilter;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import java.util.List;

public final class OnlineVideoActivity extends Activity {
    private static final int BG = 0xff11141a, CARD = 0xff222b34, TEXT = 0xfff5f7fa;
    private static final int MUTED = 0xffb6bec8, ACCENT = 0xff9befae;
    static final String EXTRA_SHOW_SHELF = "com.plainplayer.app.extra.SHOW_ONLINE_SHELF";
    private static final String YOUTUBE = "com.google.android.youtube";
    private static final String YOUTUBE_TV = "com.google.android.youtube.tv";
    private OnlineVideoStore store;
    private LinearLayout page;
    private WebView player;
    private FrameLayout root;
    private FrameLayout fullscreen;
    private WebChromeClient.CustomViewCallback fullscreenCallback;
    private String selected, profileId, playingId;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable sample = new Runnable() {
        @Override public void run() {
            checkpoint(false);
            if (player != null) handler.postDelayed(this, 1800);
        }
    };

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        ProfileStore.Profile profile = new ProfileStore(this).active();
        if (profile.child) { finish(); return; }
        profileId = profile.id;
        store = new OnlineVideoStore(this, profileId);
        if (state != null) selected = state.getString("selected");
        render(false);
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (intent.getBooleanExtra(EXTRA_SHOW_SHELF, false)
                && profileId != null && profileId.equals(new ProfileStore(this).active().id)) {
            selected = null;
            render(false);
        }
    }

    @Override protected void onResume() {
        super.onResume();
        ProfileStore.Profile profile = new ProfileStore(this).active();
        if (profile.child) { finish(); return; }
        if (!profile.id.equals(profileId)) {
            profileId = profile.id;
            store = new OnlineVideoStore(this, profileId);
            selected = null;
            render(false);
        } else if (player == null && selected == null) render(false);
    }

    @Override protected void onPause() {
        checkpoint(true);
        super.onPause();
    }

    private void checkpoint(boolean pause) {
        WebView view = player;
        String id = playingId;
        OnlineVideoStore target = store;
        if (view == null || id == null) return;
        try {
            view.evaluateJavascript("(function(){try{var p=window.plainPlayerYT;"
                    + "if(!p||!p.getPlayerState)return null;var state=p.getPlayerState();"
                    + "var t=state===0?0:((state===1||state===2)?Math.floor(p.getCurrentTime()):null);"
                    + (pause ? "if(state===1||state===3)p.pauseVideo();" : "")
                    + "return t;}catch(e){return null;}})()", value -> {
                if (value == null || !value.matches("[0-9]{1,6}")) return;
                int seconds = Integer.parseInt(value);
                if (player == view && target == store) target.savePosition(id, seconds);
            });
        } catch (RuntimeException ignored) { }
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putString("selected", selected);
    }

    @Override public void onBackPressed() {
        if (fullscreen != null) { closeFullscreen(); return; }
        if (selected == null) super.onBackPressed();
        else { selected = null; render(false); }
    }

    @Override protected void onStop() {
        super.onStop();
        // Do not continue YouTube video or audio when the app is no longer visible.
        if (player != null) render(false);
    }

    @Override protected void onDestroy() {
        releasePlayer();
        super.onDestroy();
    }

    private void releasePlayer() {
        closeFullscreen();
        handler.removeCallbacks(sample);
        playingId = null;
        if (player == null) return;
        player.onPause();
        player.stopLoading();
        if (player.getParent() instanceof ViewGroup parent) parent.removeView(player);
        player.destroy();
        player = null;
    }

    private void render(boolean loadPlayer) {
        releasePlayer();
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(BG);
        page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        int inset = DeviceUi.isTelevision(this) ? 36 : 18;
        page.setPadding(dp(inset), dp(14), dp(inset), dp(24));
        scroll.addView(page, new ScrollView.LayoutParams(-1, -2));
        root = new FrameLayout(this);
        LinearLayout shell = new LinearLayout(this);
        shell.setBackgroundColor(BG);
        shell.setOrientation(LinearLayout.VERTICAL);
        shell.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        PrimaryNavigation.add(this, shell, "online", (tab, anchor) -> {
            if ("online".equals(tab)) {
                if (selected != null && player == null) render(true);
                else if (selected != null) onBackPressed();
            } else PrimaryNavigation.open(this, tab, anchor);
        });
        root.addView(shell, new FrameLayout.LayoutParams(-1, -1));
        ViewCompat.setOnApplyWindowInsetsListener(shell, (view, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });
        setContentView(root);
        ViewCompat.requestApplyInsets(shell);
        List<OnlineVideoStore.Video> videos = store.videos();
        OnlineVideoStore.Video active = null;
        for (OnlineVideoStore.Video video : videos) if (video.id().equals(selected)) active = video;
        if (active != null) {
            videoPage(active, loadPlayer);
            return;
        }
        selected = null;
        add(label("Online Video", 30, TEXT, true), 0);
        add(label("Save YouTube links for trailers, music videos and more. Links stay on this device.", 15, MUTED, false), 8);
        TextView addLink = action("＋  Add YouTube link", true, () -> edit(null));
        add(addLink, 16);
        if (NativeTubeHaus.enabled(this))
            add(action("Browse built-in TubeHaus", true, () -> openNative(null)), 8);
        add(action("Open YouTube Watch Later", false, this::openWatchLater), 8);
        add(action("Import links or a playlist file", false, this::showImport), 8);
        String crashReport = app.tubehaus.android.NativeStartupReport.read(this);
        if (crashReport != null && !crashReport.isEmpty()) {
            add(action("Copy TubeHaus crash details", false, () -> {
                android.content.ClipboardManager clipboard =
                        (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                if (clipboard != null) {
                    clipboard.setPrimaryClip(android.content.ClipData.newPlainText("TubeHaus crash details", crashReport));
                    message("Crash details copied. Nothing was sent.");
                }
            }), 8);
        }
        if (videos.isEmpty()) {
            add(label("Paste a video link to start your shelf.", 15, MUTED, false), 24);
        }
        for (OnlineVideoStore.Video video : videos) {
            TextView open = action("▶  " + video.title(), false, () -> {
                selected = video.id();
                render(!NativeTubeHaus.enabled(this));
            });
            open.setMaxLines(2);
            open.setEllipsize(android.text.TextUtils.TruncateAt.END);
            add(open, 12);
        }
        if (DeviceUi.isTelevision(this)) addLink.requestFocus();
    }

    private void videoPage(OnlineVideoStore.Video video, boolean loadPlayer) {
        add(action("‹  Saved videos", false, this::onBackPressed), 0);
        add(label(video.title(), 24, TEXT, true), 14);
        add(label("YouTube", 13, MUTED, true), 3);
        if (NativeTubeHaus.enabled(this))
            add(action("Play in built-in TubeHaus", true, () -> openNative(video.id())), 12);
        if (loadPlayer) addPlayer(video.id());
        else {
            int seconds = store.position(video.id());
            String label = seconds > 0 ? "Resume at " + MusicActivity.formatTime(seconds * 1000L) : "Load YouTube player";
            add(action(label, true, () -> render(true)), 12);
        }
        add(action("Open in YouTube", false, () -> openYouTube(video.id())), 12);
        if (tubeHausAvailable(video.id())) {
            add(action("Open in TubeHaus", false, () -> {
                if (!open(intent(video.id(), OnlineVideoLink.TUBEHAUS_PACKAGE)))
                    message("TubeHaus is not available for this link.");
            }), 8);
        }
        add(action("Rename saved video", false, () -> edit(video)), 14);
        add(action("Remove from saved videos", false, () -> new AlertDialog.Builder(this)
                .setTitle("Remove this saved link?")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Remove", (d, w) -> {
                    try { store.remove(video.id()); onBackPressed(); }
                    catch (Exception e) { message("Could not remove this link."); }
                }).show()), 8);
    }

    private void addPlayer(String id) {
        try {
            player = new WebView(this);
            WebSettings settings = player.getSettings();
            settings.setJavaScriptEnabled(true);
            settings.setDomStorageEnabled(true);
            settings.setAllowFileAccess(false);
            settings.setAllowContentAccess(false);
            settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
            settings.setMediaPlaybackRequiresUserGesture(true);
            player.setContentDescription("YouTube video player");
            final String origin = "https://" + getPackageName();
            player.setWebViewClient(new WebViewClient() {
                @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                    return route(request.getUrl(), request.isForMainFrame(), request.hasGesture(), origin);
                }
                @Override public boolean shouldOverrideUrlLoading(WebView view, String url) {
                    // Android 6 does not provide frame/gesture information in this callback.
                    Uri uri = Uri.parse(url);
                    return !"https".equals(uri.getScheme());
                }
            });
            player.setWebChromeClient(new WebChromeClient() {
                @Override public void onShowCustomView(View view, CustomViewCallback callback) {
                    if (fullscreen != null) { callback.onCustomViewHidden(); return; }
                    fullscreenCallback = callback;
                    fullscreen = new FrameLayout(OnlineVideoActivity.this);
                    fullscreen.setBackgroundColor(BG);
                    fullscreen.addView(view, new FrameLayout.LayoutParams(-1, -1));
                    root.getChildAt(0).setVisibility(View.GONE);
                    root.addView(fullscreen, new FrameLayout.LayoutParams(-1, -1));
                    WindowCompat.getInsetsController(getWindow(), root).hide(WindowInsetsCompat.Type.systemBars());
                    view.requestFocus();
                }

                @Override public void onHideCustomView() { closeFullscreen(); }
            });
            // Keep the full official controls unobscured. The minimum viewport is 200 x 200.
            int width = getResources().getConfiguration().screenWidthDp
                    - (DeviceUi.isTelevision(this) ? 72 : 36);
            LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(-1,
                    dp(Math.max(200, Math.min(440, (int) (width * 9f / 16f)))));
            size.topMargin = dp(12);
            page.addView(player, size);
            playingId = id;
            player.loadDataWithBaseURL(origin + "/", OnlineVideoLink.playerHtml(id, store.position(id)),
                    "text/html", "UTF-8", null);
            handler.postDelayed(sample, 1200);
        } catch (RuntimeException e) {
            releasePlayer();
            add(label("The YouTube player isn't available on this device. Open it in YouTube instead.", 15, MUTED, false), 12);
        }
    }

    private void closeFullscreen() {
        if (fullscreen == null) return;
        FrameLayout current = fullscreen;
        WebChromeClient.CustomViewCallback callback = fullscreenCallback;
        fullscreen = null;
        fullscreenCallback = null;
        current.removeAllViews();
        root.removeView(current);
        root.getChildAt(0).setVisibility(View.VISIBLE);
        WindowCompat.getInsetsController(getWindow(), root).show(WindowInsetsCompat.Type.systemBars());
        if (callback != null) callback.onCustomViewHidden();
    }

    private boolean route(Uri uri, boolean mainFrame, boolean userGesture, String origin) {
        if (!"https".equals(uri.getScheme())) return true;
        if (!mainFrame) return false;
        if ((origin + "/").equals(uri.toString())) return false;
        if (userGesture) {
            String videoId = OnlineVideoLink.extractId(uri.toString());
            if (videoId != null) openYouTube(videoId);
            else if ("www.youtube.com".equals(uri.getHost())
                    || "support.google.com".equals(uri.getHost())
                    || "accounts.google.com".equals(uri.getHost())
                    || "consent.youtube.com".equals(uri.getHost())) open(new Intent(Intent.ACTION_VIEW, uri));
        }
        return true;
    }

    private void openNative(String id) {
        if (!NativeTubeHaus.enabled(this)) return;
        if (player != null) checkpoint(true);
        if (!open(NativeTubeHaus.playerIntent(this, id)))
            message("The built-in TubeHaus screen couldn't open. Try the official player.");
    }

    private void openYouTube(String id) {
        boolean tv = DeviceUi.isTelevision(this);
        if (open(intent(id, tv ? YOUTUBE_TV : YOUTUBE))
                || open(intent(id, tv ? YOUTUBE : YOUTUBE_TV))
                || open(intent(id, null))) return;
        message("No app or browser is available to open YouTube.");
    }

    private void openWatchLater() {
        Uri uri = Uri.parse("https://www.youtube.com/playlist?list=WL");
        String pkg = DeviceUi.isTelevision(this) ? YOUTUBE_TV : YOUTUBE;
        if (!open(new Intent(Intent.ACTION_VIEW, uri).setPackage(pkg))
                && !open(new Intent(Intent.ACTION_VIEW, uri))) message("No app or browser can open Watch Later.");
    }

    private void showImport() {
        new AlertDialog.Builder(this).setTitle("Import to your shelf")
                .setItems(new String[]{"Paste YouTube links", "Choose a CSV or text file"}, (d, index) -> {
                    if (index == 1) {
                        Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*")
                                .addCategory(Intent.CATEGORY_OPENABLE)
                                .putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"text/csv", "text/plain", "application/csv", "application/octet-stream"});
                        try { startActivityForResult(pick, 914); }
                        catch (ActivityNotFoundException e) { message("No file picker is available."); }
                    } else if (DeviceUi.isTelevision(this)) {
                        TvKeyboardDialog.show(this, "Paste YouTube video links", "", false, false, this::importLinks);
                    } else {
                        EditText field = new EditText(this);
                        field.setHint("YouTube links, one per line");
                        field.setMinLines(4);
                        field.setFilters(new InputFilter[]{new InputFilter.LengthFilter(512000)});
                        new AlertDialog.Builder(this).setTitle("Paste YouTube links").setView(field)
                                .setNegativeButton("Cancel", null)
                                .setPositiveButton("Import", (dialog, button) -> importLinks(field.getText().toString())).show();
                    }
                }).setNegativeButton("Cancel", null).show();
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != 914 || result != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        String owner = profileId;
        new Thread(() -> {
            try (java.io.InputStream in = getContentResolver().openInputStream(uri)) {
                if (in == null) throw new java.io.IOException("No file");
                java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
                byte[] chunk = new byte[8192];
                for (int n; (n = in.read(chunk)) != -1;) {
                    if (out.size() + n > 512000) throw new java.io.IOException("File too large");
                    out.write(chunk, 0, n);
                }
                String dataText = new String(out.toByteArray(), java.nio.charset.StandardCharsets.UTF_8);
                runOnUiThread(() -> { if (!isFinishing() && !isDestroyed() && owner.equals(profileId)) importLinks(dataText); });
            } catch (Exception e) {
                runOnUiThread(() -> { if (!isFinishing() && !isDestroyed()) message("Could not read the import file (512 KB limit)."); });
            }
        }, "plainplayer-online-import").start();
    }

    private void importLinks(String value) {
        try {
            List<String> ids = OnlineVideoLink.importedIds(value);
            if (ids.isEmpty()) { message("No YouTube video links or IDs found."); return; }
            int added = store.importIds(ids);
            message(added == 0 ? "Those videos are already saved, or the shelf is full." : "Added " + added + " videos.");
            render(false);
        } catch (Exception e) { message("Could not import these videos."); }
    }

    private Intent intent(String id, String pkg) {
        return new Intent(Intent.ACTION_VIEW, Uri.parse(OnlineVideoLink.watchUrl(id)))
                .addCategory(Intent.CATEGORY_BROWSABLE).setPackage(pkg);
    }

    private boolean open(Intent intent) {
        try { startActivity(intent); return true; }
        catch (ActivityNotFoundException | SecurityException ignored) { return false; }
    }

    private boolean tubeHausAvailable(String id) {
        PackageManager packages = getPackageManager();
        return intent(id, OnlineVideoLink.TUBEHAUS_PACKAGE).resolveActivity(packages) != null;
    }

    private void edit(OnlineVideoStore.Video old) {
        if (old == null && DeviceUi.isTelevision(this)) {
            TvKeyboardDialog.show(this, "YouTube link or 11-character video ID", "", false, false, url -> {
                String id = OnlineVideoLink.validId(url.trim()) ? url.trim() : OnlineVideoLink.extractId(url);
                if (id == null) message("Enter a YouTube video link or ID.");
                else save(id, "");
            });
            return;
        }
        if (old != null && DeviceUi.isTelevision(this)) {
            TvKeyboardDialog.show(this, "Rename saved video", old.title(), false, false,
                    title -> save(old.id(), title));
            return;
        }
        LinearLayout fields = new LinearLayout(this);
        fields.setOrientation(LinearLayout.VERTICAL);
        fields.setPadding(dp(18), 0, dp(18), 0);
        EditText url = new EditText(this);
        if (old == null) {
            url.setHint("https://youtu.be/…");
            url.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
            url.setFilters(new InputFilter[]{new InputFilter.LengthFilter(4096)});
            url.setSingleLine(true);
            fields.addView(url);
        }
        EditText title = new EditText(this);
        title.setHint("Name (optional)");
        title.setSingleLine(true);
        title.setFilters(new InputFilter[]{new InputFilter.LengthFilter(100)});
        if (old != null) title.setText(old.title());
        fields.addView(title);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle(old == null ? "Save a YouTube video" : "Rename saved video")
                .setView(fields).setNegativeButton("Cancel", null).setPositiveButton("Save", null).create();
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String id = old == null ? OnlineVideoLink.extractId(url.getText().toString()) : old.id();
            if (id == null) { url.setError("Enter a full YouTube video link."); return; }
            if (save(id, title.getText().toString())) dialog.dismiss();
        });
    }

    private boolean save(String id, String title) {
        try { store.put(id, title); render(false); return true; }
        catch (IllegalStateException e) { message(e.getMessage()); return false; }
        catch (Exception e) { message("Could not save this link."); return false; }
    }

    private void add(View view, int top) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(top);
        page.addView(view, lp);
    }

    private TextView label(String text, int sp, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextSize(sp);
        view.setTextColor(color);
        if (bold) view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return view;
    }

    private TextView action(String title, boolean primary, Runnable task) {
        TextView view = label(title, 15, primary ? BG : TEXT, true);
        view.setGravity(Gravity.CENTER_VERTICAL);
        view.setMinHeight(dp(48));
        view.setPadding(dp(15), dp(9), dp(15), dp(9));
        StateListDrawable states = new StateListDrawable();
        states.addState(new int[]{android.R.attr.state_focused}, shape(primary ? 0xffd5ffdd : 0xff324637, primary ? 0xffffffff : ACCENT));
        states.addState(new int[]{android.R.attr.state_pressed}, shape(primary ? 0xff7ed995 : 0xff324637, ACCENT));
        states.addState(new int[]{}, shape(primary ? ACCENT : CARD, primary ? ACCENT : CARD));
        view.setBackground(states);
        view.setFocusable(true);
        view.setOnClickListener(v -> task.run());
        return view;
    }

    private GradientDrawable shape(int fill, int border) {
        GradientDrawable b = new GradientDrawable();
        b.setCornerRadius(dp(12));
        b.setColor(fill);
        b.setStroke(dp(2), border);
        return b;
    }

    private int dp(int x) { return Math.round(x * getResources().getDisplayMetrics().density); }
    private void message(String text) { Toast.makeText(this, text, Toast.LENGTH_SHORT).show(); }
}
