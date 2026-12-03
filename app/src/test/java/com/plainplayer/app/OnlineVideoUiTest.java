package com.plainplayer.app;

import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.ResolveInfo;
import android.net.Uri;
import android.os.Looper;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.WebView;
import android.widget.EditText;
import android.widget.TextView;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAlertDialog;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "w393dp-h873dp-port-xhdpi-finger")
public class OnlineVideoUiTest {
    private static final String ID = "M7lc1UVf-VE";

    @Test public void savesPlaysRenamesAndRemovesThroughShelf() {
        try (var session = Robolectric.buildActivity(OnlineVideoActivity.class).setup()) {
            OnlineVideoActivity a = session.get();
            button(a, "＋  Add YouTube link").performClick();
            AlertDialog add = ShadowAlertDialog.getLatestAlertDialog();
            edit(add.getWindow().getDecorView(), "https://youtu.be/…").setText("https://youtu.be/" + ID);
            edit(add.getWindow().getDecorView(), "Name (optional)").setText("Trailer");
            add.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
            button(a, "▶  Trailer").performClick();
            button(a, "Load YouTube player").performClick();
            assertNotNull(find(a.getWindow().getDecorView(), WebView.class, null));
            assertNotNull(button(a, "Open in YouTube"));
            assertNull(find(a.getWindow().getDecorView(), TextView.class, "Open in TubeHaus"));
            button(a, "Rename saved video").performClick();
            AlertDialog rename = ShadowAlertDialog.getLatestAlertDialog();
            edit(rename.getWindow().getDecorView(), "Name (optional)").setText("Music video");
            rename.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
            assertNotNull(button(a, "Music video"));
            button(a, "Remove from saved videos").performClick();
            ShadowAlertDialog.getLatestAlertDialog().getButton(AlertDialog.BUTTON_POSITIVE).performClick();
            shadowOf(Looper.getMainLooper()).idle();
            assertNotNull(button(a, "Paste a video link to start your shelf."));
        }
    }

    @Test public void tubeHausHandoffOnlyAppearsWhenAppCanHandleVideo() throws Exception {
        new OnlineVideoStore(RuntimeEnvironment.getApplication(), "default").put(ID, "Saved");
        try (var session = Robolectric.buildActivity(OnlineVideoActivity.class).setup()) {
            OnlineVideoActivity a = session.get();
            Intent target = new Intent(Intent.ACTION_VIEW, Uri.parse(OnlineVideoLink.watchUrl(ID)))
                    .addCategory(Intent.CATEGORY_BROWSABLE).setPackage(OnlineVideoLink.TUBEHAUS_PACKAGE);
            ResolveInfo result = new ResolveInfo();
            result.isDefault = true;
            result.activityInfo = new ActivityInfo();
            result.activityInfo.packageName = OnlineVideoLink.TUBEHAUS_PACKAGE;
            result.activityInfo.name = "TestTubeHausActivity";
            shadowOf(a.getPackageManager()).addResolveInfoForIntent(target, result);
            button(a, "▶  Saved").performClick();
            button(a, "Open in TubeHaus").performClick();
            Intent sent = shadowOf(a).getNextStartedActivity();
            assertEquals(OnlineVideoLink.TUBEHAUS_PACKAGE, sent.getPackage());
            assertEquals(OnlineVideoLink.watchUrl(ID), sent.getDataString());
        }
    }

    @Test public void duplicateLinksStayUniqueAndProfilesStaySeparate() throws Exception {
        var first = new OnlineVideoStore(RuntimeEnvironment.getApplication(), "a");
        first.put(ID, "First");
        first.put(ID, "New title");
        assertEquals(1, first.videos().size());
        assertEquals("New title", first.videos().get(0).title());
        assertTrue(new OnlineVideoStore(RuntimeEnvironment.getApplication(), "b").videos().isEmpty());
    }

    @Test public void watchLaterShortcutAndBottomBarWorkFromOnlineVideo() {
        try (var session = Robolectric.buildActivity(OnlineVideoActivity.class).setup()) {
            OnlineVideoActivity a = session.get();
            button(a, "Open YouTube Watch Later").performClick();
            assertEquals("https://www.youtube.com/playlist?list=WL",
                    shadowOf(a).getNextStartedActivity().getDataString());
            TextView music = button(a, "Music");
            ((View) music.getParent()).performClick();
            assertEquals(MusicActivity.class.getName(),
                    shadowOf(a).getNextStartedActivity().getComponent().getClassName());
        }
    }

    @Test public void remembersResumePerVideoAndKeepsBarOnPlayerScreen() throws Exception {
        var store = new OnlineVideoStore(RuntimeEnvironment.getApplication(), "default");
        store.put(ID, "Saved");
        store.savePosition(ID, 97);
        Bundle state = new Bundle();
        state.putString("selected", ID);
        try (var session = Robolectric.buildActivity(OnlineVideoActivity.class).setup(state)) {
            OnlineVideoActivity a = session.get();
            button(a, "Resume at 1:37").performClick();
            assertNotNull(find(a.getWindow().getDecorView(), WebView.class, null));
            assertNotNull(button(a, "Offline"));
            session.pause().stop().restart();
            assertNotNull(button(a, "Resume at 1:37"));
        }
        store.remove(ID);
        assertEquals(0, store.position(ID));
    }

    @Test public void shareOnlySavesAfterConfirmation() {
        var context = RuntimeEnvironment.getApplication();
        var store = new OnlineVideoStore(context, "default");
        Intent share = new Intent(Intent.ACTION_SEND).setType("text/plain")
                .putExtra(Intent.EXTRA_TEXT, "https://youtu.be/" + ID);
        try (var session = Robolectric.buildActivity(ShareVideoActivity.class, share).setup()) {
            assertTrue(store.videos().isEmpty());
            ShadowAlertDialog.getLatestAlertDialog().getButton(AlertDialog.BUTTON_POSITIVE).performClick();
            shadowOf(Looper.getMainLooper()).idle();
            assertEquals(ID, store.videos().get(0).id());
        }
    }

    @Test public void builtInTubeHausReceivesTheExactLinkInTheSamePackage() throws Exception {
        var context = RuntimeEnvironment.getApplication();
        new OnlineVideoStore(context, "default").put(ID, "Saved");
        try (var session = Robolectric.buildActivity(OnlineVideoActivity.class).setup()) {
            var a = session.get();
            button(a, "Browse built-in TubeHaus").performClick();
            Intent landing = shadowOf(a).getNextStartedActivity();
            assertEquals(a.getPackageName(), landing.getComponent().getPackageName());
            assertEquals(NativeTubeHaus.PLAYER, landing.getComponent().getClassName());
            button(a, "▶  Saved").performClick();
            button(a, "Play in built-in TubeHaus").performClick();
            Intent playing = shadowOf(a).getNextStartedActivity();
            assertEquals(NativeTubeHaus.PLAYER, playing.getComponent().getClassName());
            assertEquals(OnlineVideoLink.watchUrl(ID), playing.getDataString());
        }
    }

    @Test public void childProfileCannotOpenOnlineVideo() {
        ProfileStore profiles = new ProfileStore(RuntimeEnvironment.getApplication());
        profiles.add("Junior", true, "");
        try (var session = Robolectric.buildActivity(OnlineVideoActivity.class).setup()) {
            assertTrue(session.get().isFinishing());
        }
    }

    @Test @Config(sdk = 34, qualifiers = "w960dp-h540dp-land-television-notouch")
    public void tvEntryPointIsFocusable() {
        try (var session = Robolectric.buildActivity(OnlineVideoActivity.class).setup()) {
            var a = session.get();
            assertTrue(button(a, "＋  Add YouTube link").isFocusable());
            assertTrue(DeviceUi.isTelevision(a));
        }
    }

    private static TextView button(OnlineVideoActivity a, String text) {
        TextView result = find(a.getWindow().getDecorView(), TextView.class, text);
        assertNotNull(text, result);
        return result;
    }

    private static EditText edit(View view, String hint) {
        if (view instanceof EditText e && hint.contentEquals(e.getHint())) return e;
        if (view instanceof ViewGroup g) for (int i = 0; i < g.getChildCount(); i++) {
            EditText result = edit(g.getChildAt(i), hint);
            if (result != null) return result;
        }
        return null;
    }

    private static <T extends View> T find(View view, Class<T> type, String text) {
        if (type.isInstance(view) && (text == null || view instanceof TextView t && text.contentEquals(t.getText())))
            return type.cast(view);
        if (view instanceof ViewGroup g) for (int i = 0; i < g.getChildCount(); i++) {
            T found = find(g.getChildAt(i), type, text);
            if (found != null) return found;
        }
        return null;
    }
}
