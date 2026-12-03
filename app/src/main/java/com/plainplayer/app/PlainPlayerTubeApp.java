package com.plainplayer.app;

import android.app.Activity;
import android.content.Intent;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import app.tubehaus.android.TubeApp;
import java.util.LinkedHashMap;

public final class PlainPlayerTubeApp extends TubeApp {
    @Override public boolean getEmbeddedInPlainPlayer() { return true; }

    @Override public View playerChrome(Activity activity) {
        LinearLayout shell = new LinearLayout(activity);
        shell.setTag("plainplayer_online_chrome");
        shell.setOrientation(LinearLayout.VERTICAL);
        PrimaryNavigation.add(activity, shell, "online", (tab, anchor) -> {
            if ("online".equals(tab)) return;
            if (!"more".equals(tab)) {
                PrimaryNavigation.open(activity, tab, anchor);
                return;
            }
            PopupMenu menu = new PopupMenu(activity, anchor);
            menu.getMenu().add("Saved links and official player").setOnMenuItemClickListener(item -> {
                activity.startActivity(new Intent(activity, OnlineVideoActivity.class)
                        .putExtra(OnlineVideoActivity.EXTRA_SHOW_SHELF, true)
                        .addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT | Intent.FLAG_ACTIVITY_SINGLE_TOP));
                return true;
            });
            menu.getMenu().add("Playlists").setOnMenuItemClickListener(item -> {
                activity.startActivity(new Intent(activity, PlaylistActivity.class));
                return true;
            });
            menu.getMenu().add("Settings and backups").setOnMenuItemClickListener(item -> {
                activity.startActivity(new Intent(activity, SettingsActivity.class));
                return true;
            });
            menu.show();
        });
        return shell;
    }

    @Override public LinkedHashMap<String, String> oldSavedVideos() {
        LinkedHashMap<String, String> links = new LinkedHashMap<>();
        for (OnlineVideoStore.Video entry : new OnlineVideoStore(this, "default").videos()) {
            links.put(entry.id(), entry.title().startsWith("YouTube · ") ? "" : entry.title());
        }
        return links;
    }

    @Override public void openSavedLinks(Activity activity) {
        activity.startActivity(new Intent(activity, OnlineVideoActivity.class)
                .putExtra(OnlineVideoActivity.EXTRA_SHOW_SHELF, true)
                .addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT | Intent.FLAG_ACTIVITY_SINGLE_TOP));
    }
}
