package com.plainplayer.app;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.TextView;

final class PrimaryNavigation {
    private static final int BACKGROUND = 0xff0d1214, MUTED = 0xffa2b2b5, ACCENT = 0xff8ff390;
    private static final String[][] ITEMS = {
        {"home", "⌂", "Home"}, {"music", "♫", "Music"}, {"online", "▶", "Online Video"},
        {"library", "▤", "Library"}, {"offline", "↓", "Offline"}, {"more", "•••", "More"}
    };
    interface Select { void open(String destination, View anchor); }
    private PrimaryNavigation() {}

    static LinearLayout add(Activity activity, LinearLayout parent, String active, Select route) {
        LinearLayout bar = new LinearLayout(activity);
        bar.setTag("plainplayer_primary_navigation");
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackgroundColor(BACKGROUND);
        parent.addView(bar, new LinearLayout.LayoutParams(-1, dp(activity, 58)));
        for (String[] entry : ITEMS) {
            LinearLayout item = new LinearLayout(activity);
            item.setTag(entry[0]);
            item.setContentDescription(entry[2]);
            item.setOrientation(LinearLayout.VERTICAL);
            item.setGravity(Gravity.CENTER);
            item.setFocusable(true);
            item.setOnClickListener(v -> route.open(entry[0], v));
            DeviceUi.addRemoteFocusStyle(item);
            for (int i = 1; i <= 2; i++) {
                TextView text = new TextView(activity);
                text.setText(entry[i]);
                text.setTextSize(i == 1 ? 20 : 9);
                text.setGravity(Gravity.CENTER);
                text.setMaxLines(1);
                item.addView(text, new LinearLayout.LayoutParams(-1, i == 1 ? dp(activity, 25) : -2));
            }
            bar.addView(item, new LinearLayout.LayoutParams(0, dp(activity, 50), 1f));
        }
        update(activity, bar, active);
        return bar;
    }

    static void update(Activity activity, LinearLayout bar, String active) {
        boolean child = new ProfileStore(activity).active().child;
        for (int index = 0; index < bar.getChildCount(); index++) {
            LinearLayout item = (LinearLayout) bar.getChildAt(index);
            boolean selected = active.equals(item.getTag());
            item.setVisibility(child && "online".equals(item.getTag()) ? View.GONE : View.VISIBLE);
            item.setSelected(selected);
            for (int i = 0; i < item.getChildCount(); i++) {
                TextView label = (TextView) item.getChildAt(i);
                label.setTextColor(selected ? ACCENT : MUTED);
                label.setTypeface(Typeface.DEFAULT, selected && i == 1 ? Typeface.BOLD : Typeface.NORMAL);
            }
        }
    }

    static void open(Activity a, String tab, View anchor) {
        Intent i;
        switch (tab) {
            case "home": i = new Intent(a, HomeActivity.class); break;
            case "music": i = new Intent(a, MusicActivity.class); break;
            case "online":
                if (new ProfileStore(a).active().child) return;
                i = NativeTubeHaus.enabled(a) ? NativeTubeHaus.playerIntent(a, null) : new Intent(a, OnlineVideoActivity.class); break;
            case "library": case "offline":
                i = new Intent(a, TorBoxActivity.class).putExtra(TorBoxActivity.EXTRA_OPEN_TAB, tab); break;
            case "more":
                PopupMenu menu = new PopupMenu(a, anchor);
                menu.getMenu().add("Playlists").setOnMenuItemClickListener(item -> {
                    a.startActivity(new Intent(a, PlaylistActivity.class)); return true;
                });
                menu.getMenu().add("Settings and backups").setOnMenuItemClickListener(item -> {
                    a.startActivity(new Intent(a, SettingsActivity.class)); return true;
                });
                menu.show();
                return;
            default: return;
        }
        a.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT | Intent.FLAG_ACTIVITY_SINGLE_TOP));
    }

    private static int dp(Activity a, int value) {
        return Math.round(value * a.getResources().getDisplayMetrics().density);
    }
}
