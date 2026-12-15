package com.plainplayer.app;

import android.app.Activity;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.TextView;

final class PrimaryNavigation {
    private static final int BACKGROUND = 0xff0d1214, MUTED = 0xffa2b2b5, ACCENT = 0xff8ff390;
    private record Tab(String key, String label, int icon) {}
    private static final Tab[] ITEMS = {
        new Tab("home", "Home", R.drawable.nav_home),
        new Tab("music", "Music", R.drawable.nav_music),
        new Tab("online", "Online Video", R.drawable.nav_plaintube),
        new Tab("library", "Library", R.drawable.nav_library),
        new Tab("offline", "Offline", R.drawable.nav_offline),
        new Tab("more", "More", R.drawable.nav_more)
    };
    interface Select { void open(String destination, View anchor); }
    private PrimaryNavigation() {}

    static LinearLayout add(Activity activity, LinearLayout parent, String active, Select route) {
        LinearLayout bar = new LinearLayout(activity);
        bar.setTag("plainplayer_primary_navigation");
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackgroundColor(BACKGROUND);
        parent.addView(bar, new LinearLayout.LayoutParams(-1, dp(activity, 58)));
        for (Tab entry : ITEMS) {
            LinearLayout item = new LinearLayout(activity);
            item.setTag(entry.key());
            item.setContentDescription(entry.label());
            item.setOrientation(LinearLayout.VERTICAL);
            item.setGravity(Gravity.CENTER);
            item.setFocusable(true);
            item.setOnClickListener(v -> route.open(entry.key(), v));
            DeviceUi.addRemoteFocusStyle(item);
            ImageView icon = new ImageView(activity);
            icon.setImageResource(entry.icon());
            icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
            icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            LinearLayout.LayoutParams iconLayout = new LinearLayout.LayoutParams(dp(activity, 22), dp(activity, 22));
            iconLayout.gravity = Gravity.CENTER_HORIZONTAL;
            iconLayout.bottomMargin = dp(activity, 3);
            item.addView(icon, iconLayout);

            TextView label = new TextView(activity);
            label.setText(entry.label());
            label.setTextSize(9);
            label.setGravity(Gravity.CENTER);
            label.setMaxLines(1);
            item.addView(label, new LinearLayout.LayoutParams(-1, -2));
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
            int tint = selected ? ACCENT : MUTED;
            ((ImageView) item.getChildAt(0)).setImageTintList(ColorStateList.valueOf(tint));
            TextView label = (TextView) item.getChildAt(1);
            label.setTextColor(tint);
            label.setTypeface(Typeface.DEFAULT, selected ? Typeface.BOLD : Typeface.NORMAL);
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
