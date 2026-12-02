package com.plainplayer.app;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.media3.common.util.UnstableApi;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** A separate screen keeps the originating title and its scroll position on the back stack. */
@UnstableApi
public final class FilmographyActivity extends Activity {
    static final String EXTRA_CAST_NAME = "com.plainplayer.app.extra.CAST_NAME";
    private static final int BACKGROUND = Color.rgb(11, 15, 18);
    private static final int SURFACE = Color.rgb(21, 27, 32);
    private static final int ACCENT = Color.rgb(133, 242, 138);
    private static final int MUTED = Color.rgb(154, 166, 173);
    private static final int BATCH = 80;

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final FilmographyClient client = new FilmographyClient();
    private FilmographyClient.Filmography filmography;
    private FilmographyClient.Person person;
    private String castName;
    private String mediaType = "movie";
    private String query = "";
    private boolean alphabetical;
    private int limit = BATCH;
    private int generation;
    private String resolvingKey;
    private int restoredScroll;
    private TextView heading;
    private TextView status;
    private TextView movies;
    private TextView television;
    private TextView sort;
    private LinearLayout controls;
    private LinearLayout list;
    private ScrollView scroll;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        castName = getIntent().getStringExtra(EXTRA_CAST_NAME);
        if (castName == null || castName.trim().isEmpty()) { finish(); return; }
        if (state != null) {
            mediaType = state.getString("mediaType", "movie");
            query = state.getString("query", "");
            alphabetical = state.getBoolean("alphabetical");
            limit = state.getInt("limit", BATCH);
            restoredScroll = state.getInt("scroll");
            String id = state.getString("personId");
            if (id != null && id.matches("[0-9]+")) {
                person = new FilmographyClient.Person(id, state.getString("personName", castName), "");
            }
        }
        buildInterface();
        if (person == null) findPerson(); else load(person);
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putString("mediaType", mediaType);
        state.putString("query", query);
        state.putBoolean("alphabetical", alphabetical);
        state.putInt("limit", limit);
        state.putInt("scroll", scroll == null ? 0 : scroll.getScrollY());
        if (person != null) {
            state.putString("personId", person.id);
            state.putString("personName", person.name);
        }
    }

    @Override protected void onDestroy() {
        generation++;
        executor.shutdownNow();
        super.onDestroy();
    }

    private void buildInterface() {
        Window window = getWindow();
        window.setStatusBarColor(Color.TRANSPARENT);
        window.setNavigationBarColor(BACKGROUND);
        if (Build.VERSION.SDK_INT >= 30) window.setDecorFitsSystemWindows(false);
        else window.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        if (Build.VERSION.SDK_INT >= 29) window.setNavigationBarContrastEnforced(false);

        LinearLayout root = column();
        root.setBackgroundColor(BACKGROUND);
        root.setPadding(dp(16), dp(7), dp(16), dp(9));
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            view.setPadding(dp(16), dp(7) + insets.getSystemWindowInsetTop(), dp(16),
                    dp(9) + insets.getSystemWindowInsetBottom());
            return insets;
        });
        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView back = button("‹", false);
        back.setTextSize(30);
        back.setContentDescription("Back to title");
        back.setOnClickListener(view -> finish());
        header.addView(back, new LinearLayout.LayoutParams(dp(44), dp(44)));
        LinearLayout titles = column();
        titles.setPadding(dp(12), 0, 0, 0);
        heading = text(castName, 22, Color.WHITE, true);
        titles.addView(heading);
        titles.addView(text("FILMOGRAPHY", 10, ACCENT, true));
        header.addView(titles, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        root.addView(header, new LinearLayout.LayoutParams(-1, dp(74)));
        status = text("Loading full acting credits…", 12, MUTED, false);
        status.setPadding(0, dp(4), 0, dp(12));
        root.addView(status);

        controls = column();
        controls.setVisibility(View.GONE);
        LinearLayout tabs = new LinearLayout(this);
        movies = button("Films", true);
        television = button("TV", false);
        sort = button(alphabetical ? "A–Z" : "Newest", false);
        movies.setOnClickListener(view -> changeType("movie"));
        television.setOnClickListener(view -> changeType("series"));
        sort.setContentDescription("Change filmography sort order");
        sort.setOnClickListener(view -> {
            alphabetical = !alphabetical;
            limit = BATCH;
            renderList();
            scroll.scrollTo(0, 0);
        });
        tabs.addView(movies, new LinearLayout.LayoutParams(0, dp(44), 1));
        LinearLayout.LayoutParams tabParams = new LinearLayout.LayoutParams(0, dp(44), 1);
        tabParams.leftMargin = dp(8);
        tabs.addView(television, tabParams);
        LinearLayout.LayoutParams sortParams = new LinearLayout.LayoutParams(dp(86), dp(44));
        sortParams.leftMargin = dp(8);
        tabs.addView(sort, sortParams);
        controls.addView(tabs);
        EditText filter = new EditText(this);
        filter.setSingleLine(true);
        filter.setTextColor(Color.WHITE);
        filter.setHintTextColor(MUTED);
        filter.setTextSize(14);
        filter.setHint("Filter titles");
        filter.setContentDescription("Filter this actor's titles");
        filter.setText(query);
        filter.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                query = s.toString();
                limit = BATCH;
                renderList();
                scroll.scrollTo(0, 0);
            }
            @Override public void afterTextChanged(Editable value) { }
        });
        LinearLayout.LayoutParams filterParams = new LinearLayout.LayoutParams(-1, dp(52));
        filterParams.topMargin = dp(7);
        controls.addView(filter, filterParams);
        root.addView(controls);

        scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        list = column();
        scroll.addView(list, new ScrollView.LayoutParams(-1, -2));
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        TextView attribution = text("Credits: TMDB  •  View source", 11, MUTED, false);
        attribution.setGravity(Gravity.CENTER);
        attribution.setPadding(0, dp(10), 0, dp(6));
        attribution.setOnClickListener(view -> openSource(person == null ? FilmographyClient.BASE : person.url()));
        attribution.setFocusable(true);
        root.addView(attribution, new LinearLayout.LayoutParams(-1, dp(42)));
        setContentView(root);
    }

    private void findPerson() {
        int request = ++generation;
        loading("Finding " + castName + "…");
        executor.execute(() -> {
            try {
                List<FilmographyClient.Person> people = client.findPeople(castName);
                runOnUiThread(() -> {
                    if (!active(request)) return;
                    if (people.isEmpty()) {
                        error("No matching person was found.", this::findPerson);
                    } else if (people.size() == 1
                            && FilmographyClient.sameName(people.get(0).name, castName)) load(people.get(0));
                    else choosePerson(people);
                });
            } catch (Exception failure) {
                runOnUiThread(() -> { if (active(request)) error(message(failure), this::findPerson); });
            }
        });
    }

    private void choosePerson(List<FilmographyClient.Person> people) {
        status.setText("Choose the cast member");
        list.removeAllViews();
        for (FilmographyClient.Person candidate : people) {
            LinearLayout card = creditCard(candidate.name, candidate.knownFor);
            card.setOnClickListener(view -> load(candidate));
            addCard(card);
        }
    }

    private void load(FilmographyClient.Person selected) {
        person = selected;
        heading.setText(selected.name);
        int request = ++generation;
        loading("Loading full acting credits…");
        executor.execute(() -> {
            try {
                FilmographyClient.Filmography result = client.fetch(selected);
                runOnUiThread(() -> {
                    if (!active(request)) return;
                    filmography = result;
                    controls.setVisibility(View.VISIBLE);
                    renderList();
                    if (restoredScroll > 0) {
                        final int position = restoredScroll;
                        restoredScroll = 0;
                        scroll.post(() -> scroll.scrollTo(0, position));
                    }
                });
            } catch (Exception failure) {
                runOnUiThread(() -> { if (active(request)) error(message(failure), () -> load(selected)); });
            }
        });
    }

    private void changeType(String type) {
        mediaType = type;
        limit = BATCH;
        renderList();
        scroll.scrollTo(0, 0);
    }

    private void renderList() {
        if (filmography == null) return;
        int movieCount = filmography.count("movie");
        int seriesCount = filmography.count("series");
        movies.setText("Films (" + movieCount + ")");
        television.setText("TV (" + seriesCount + ")");
        styleButton(movies, "movie".equals(mediaType));
        styleButton(television, "series".equals(mediaType));
        sort.setText(alphabetical ? "A–Z" : "Newest");
        List<FilmographyClient.Credit> matches = filmography.visible(mediaType, query, alphabetical);
        status.setText(movieCount + " films  •  " + seriesCount + " TV shows  •  Acting credits");
        list.removeAllViews();
        if (matches.isEmpty()) {
            TextView empty = text(query.trim().isEmpty() ? "No credits listed in this category."
                    : "No titles match your filter.", 14, MUTED, false);
            empty.setPadding(0, dp(24), 0, 0);
            list.addView(empty);
            return;
        }
        for (int index = 0; index < Math.min(limit, matches.size()); index++) {
            FilmographyClient.Credit credit = matches.get(index);
            String facts = credit.year == 0 ? "Year not listed" : Integer.toString(credit.year);
            if (!credit.character.isEmpty()) facts += "  •  " + credit.character;
            if (credit.key().equals(resolvingKey)) facts = "Opening title…";
            LinearLayout card = creditCard(credit.title, facts);
            card.setContentDescription("Open " + credit.title
                    + (credit.year == 0 ? "" : ", " + credit.year));
            card.setOnClickListener(view -> openCredit(credit));
            addCard(card);
        }
        if (limit < matches.size()) {
            int next = Math.min(BATCH, matches.size() - limit);
            TextView more = button("SHOW " + next + " MORE  •  " + (matches.size() - limit) + " REMAINING", false);
            more.setOnClickListener(view -> {
                int position = scroll.getScrollY();
                limit += BATCH;
                renderList();
                scroll.post(() -> scroll.scrollTo(0, position));
            });
            list.addView(more, new LinearLayout.LayoutParams(-1, dp(48)));
        }
    }

    private void openCredit(FilmographyClient.Credit credit) {
        if (resolvingKey != null) return;
        resolvingKey = credit.key();
        final int request = ++generation;
        final int position = scroll.getScrollY();
        renderList();
        scroll.post(() -> scroll.scrollTo(0, position));
        executor.execute(() -> {
            try {
                TorBoxClient.DiscoveryTitle title = client.resolve(credit);
                runOnUiThread(() -> {
                    if (!active(request)) return;
                    resolvingKey = null;
                    renderList();
                    scroll.post(() -> scroll.scrollTo(0, position));
                    startActivity(new Intent(this, TorBoxActivity.class)
                            .putExtra(TorBoxActivity.EXTRA_OPEN_IMDB_ID, title.imdbId)
                            .putExtra(TorBoxActivity.EXTRA_OPEN_MEDIA_TYPE, title.mediaType)
                            .putExtra(TorBoxActivity.EXTRA_OPEN_TITLE, title.title)
                            .putExtra(TorBoxActivity.EXTRA_OPEN_YEAR, title.year)
                            .putExtra(TorBoxActivity.EXTRA_OPEN_DESCRIPTION, title.description)
                            .putExtra(TorBoxActivity.EXTRA_OPEN_POSTER, title.posterUrl)
                            .putExtra(TorBoxActivity.EXTRA_RETURN_TO_CALLER, true));
                });
            } catch (Exception failure) {
                runOnUiThread(() -> {
                    if (!active(request)) return;
                    resolvingKey = null;
                    renderList();
                    scroll.post(() -> scroll.scrollTo(0, position));
                    new android.app.AlertDialog.Builder(this).setTitle(credit.title)
                            .setMessage(message(failure)).setNegativeButton("Close", null)
                            .setNeutralButton("View on TMDB", (dialog, which) -> openSource(credit.url()))
                            .setPositiveButton("Retry", (dialog, which) -> openCredit(credit)).show();
                });
            }
        });
    }

    private void loading(String message) {
        controls.setVisibility(View.GONE);
        status.setText(message);
        list.removeAllViews();
        list.addView(new ProgressBar(this), new LinearLayout.LayoutParams(-1, dp(70)));
    }

    private void error(String message, Runnable retry) {
        status.setText("Credits unavailable");
        list.removeAllViews();
        TextView explanation = text(message, 14, MUTED, false);
        explanation.setPadding(0, dp(18), 0, dp(18));
        list.addView(explanation);
        TextView button = button("RETRY", true);
        button.setOnClickListener(view -> retry.run());
        list.addView(button, new LinearLayout.LayoutParams(-1, dp(46)));
    }

    private boolean active(int request) {
        return request == generation && !isFinishing() && !isDestroyed();
    }

    private static String message(Exception failure) {
        String message = failure.getMessage();
        return message == null || message.trim().isEmpty()
                ? "The credits could not be loaded. Please try again." : message;
    }

    private void openSource(String url) {
        try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))); }
        catch (android.content.ActivityNotFoundException ignored) { }
    }

    private LinearLayout creditCard(String title, String subtitle) {
        LinearLayout card = column();
        card.setPadding(dp(16), dp(15), dp(16), dp(15));
        card.setBackground(rounded(SURFACE));
        card.addView(text(title, 16, Color.WHITE, true));
        TextView facts = text(subtitle, 12, MUTED, false);
        facts.setPadding(0, dp(6), 0, 0);
        card.addView(facts);
        card.setClickable(true);
        card.setFocusable(true);
        DeviceUi.addRemoteFocusStyle(card);
        return card;
    }

    private void addCard(View card) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.bottomMargin = dp(9);
        list.addView(card, params);
    }

    private LinearLayout column() {
        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        return column;
    }

    private TextView text(String value, float size, int color, boolean bold) {
        TextView text = new TextView(this);
        text.setText(value);
        text.setTextSize(size);
        text.setTextColor(color);
        text.setTypeface(Typeface.DEFAULT, bold ? Typeface.BOLD : Typeface.NORMAL);
        return text;
    }

    private TextView button(String title, boolean selected) {
        TextView text = text(title, 12, Color.WHITE, true);
        text.setGravity(Gravity.CENTER);
        text.setPadding(dp(8), 0, dp(8), 0);
        text.setClickable(true);
        text.setFocusable(true);
        styleButton(text, selected);
        DeviceUi.addRemoteFocusStyle(text);
        return text;
    }

    private void styleButton(TextView button, boolean selected) {
        button.setTextColor(selected ? BACKGROUND : Color.WHITE);
        button.setBackground(rounded(selected ? ACCENT : SURFACE));
    }

    private GradientDrawable rounded(int color) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(dp(14));
        return shape;
    }

    private int dp(float value) { return Math.round(value * getResources().getDisplayMetrics().density); }
}
