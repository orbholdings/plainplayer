package com.plainplayer.app;

import android.content.Intent;
import android.content.ComponentName;
import android.view.View;
import androidx.media3.session.SessionToken;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.shadows.ShadowAlertDialog;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "w393dp-h873dp-port-xhdpi-finger")
public class NativeTubeHausLaunchTest {
    @Test @Config(sdk = 23) public void olderAndroidRetainsRegularOnlineVideo() {
        var context = RuntimeEnvironment.getApplication();
        assertFalse(NativeTubeHaus.enabled(context));
        try (var session = Robolectric.buildActivity(OnlineVideoActivity.class).setup()) {
            assertFalse(session.get().isFinishing());
            assertNull(shadowOf(session.get()).getNextStartedActivity());
        }
    }

    @Test public void packageResolvesPrivateNativeMediaLibraryService() {
        var context = RuntimeEnvironment.getApplication();
        var service = new ComponentName(context, "app.tubehaus.android.PlaybackService");
        var token = new SessionToken(context, service);
        assertEquals(SessionToken.TYPE_LIBRARY_SERVICE, token.getType());
    }

    @Test public void builtInAndRegularPlaybackServicesCanCoexist() throws Exception {
        Class<? extends android.app.Service> embedded = Class.forName("app.tubehaus.android.PlaybackService")
                .asSubclass(android.app.Service.class);
        var regular = Robolectric.buildService(PlaybackService.class).create();
        try {
            var nativeService = Robolectric.buildService(embedded).create();
            nativeService.destroy();
        } finally {
            regular.destroy();
        }
    }

    @Test public void audioOnlyDisablesVideoOutputWithoutReplacingTheMediaItem() {
        var application = (PlainPlayerTubeApp) RuntimeEnvironment.getApplication();
        var player = application.getPlatform().getAndroidPlayer();
        var exo = player.getExo();
        var item = androidx.media3.common.MediaItem.fromUri("file:///test.mp4");
        exo.setMediaItem(item, 1200);
        exo.pause();
        try {
            assertTrue(player.setLocalAudioOnly(true));
            assertTrue(player.getState().getValue().getVideoOutputDisabled());
            assertTrue(exo.getTrackSelectionParameters().disabledTrackTypes.contains(androidx.media3.common.C.TRACK_TYPE_VIDEO));
            assertFalse(exo.getTrackSelectionParameters().disabledTrackTypes.contains(androidx.media3.common.C.TRACK_TYPE_AUDIO));
            assertEquals(item, exo.getCurrentMediaItem());
            assertEquals(1200L, exo.getCurrentPosition());
            assertFalse(exo.getPlayWhenReady());
            assertTrue(player.setLocalAudioOnly(false));
            assertFalse(player.getState().getValue().getVideoOutputDisabled());
            assertFalse(exo.getTrackSelectionParameters().disabledTrackTypes.contains(androidx.media3.common.C.TRACK_TYPE_VIDEO));
            assertEquals(item, exo.getCurrentMediaItem());
            assertEquals(1200L, exo.getCurrentPosition());
            assertFalse(exo.getPlayWhenReady());
        } finally {
            player.stop();
        }
    }

    @Test public void exportingAudioUsesAndroidFilePickerWithItsActualFormat() {
        var context = RuntimeEnvironment.getApplication();
        shadowOf(context).declareComponentUnbindable(
                new ComponentName(context, "app.tubehaus.android.PlaybackService"));
        try (var lifecycle = Robolectric.buildActivity(app.tubehaus.android.MainActivity.class).setup()) {
            var activity = lifecycle.get();
            activity.copyDownload("/unused/test.m4a", "Interview.m4a", "audio/mp4", ok -> kotlin.Unit.INSTANCE);
            var outgoing = shadowOf(activity).getNextStartedActivityForResult().intent;
            assertEquals(Intent.ACTION_CREATE_DOCUMENT, outgoing.getAction());
            assertEquals("audio/mp4", outgoing.getType());
            assertEquals("Interview.m4a", outgoing.getStringExtra(Intent.EXTRA_TITLE));
            assertTrue(outgoing.hasCategory(Intent.CATEGORY_OPENABLE));
        }
    }

    @Test public void sharedOnlineBarRoutesDirectlyToMainLibrary() {
        var application = (PlainPlayerTubeApp) RuntimeEnvironment.getApplication();
        try (var session = Robolectric.buildActivity(SettingsActivity.class).setup()) {
            var activity = session.get();
            var chrome = application.playerChrome(activity);
            assertNotNull(chrome.findViewWithTag("plainplayer_primary_navigation"));
            var active = chrome.findViewWithTag("online");
            assertTrue(active.isSelected());
            chrome.findViewWithTag("library").performClick();
            var intent = shadowOf(activity).getNextStartedActivity();
            assertEquals(TorBoxActivity.class.getName(), intent.getComponent().getClassName());
            assertEquals("library", intent.getStringExtra(TorBoxActivity.EXTRA_OPEN_TAB));
        }
    }

    @Test public void embeddedActivityCanStartAndRender() throws Exception {
        Class<? extends android.app.Activity> player = Class.forName(NativeTubeHaus.PLAYER)
                .asSubclass(android.app.Activity.class);
        var context = RuntimeEnvironment.getApplication();
        String saved = "M7lc1UVf-VE";
        new OnlineVideoStore(context, "default").put(saved, "Existing saved video");
        // Robolectric does not run this media service binder from the activity, but
        // the real merged manifest and SessionToken path are still exercised.
        shadowOf(context).declareComponentUnbindable(
                new ComponentName(context, "app.tubehaus.android.PlaybackService"));
        try (var lifecycle = Robolectric.buildActivity(player, new Intent()).setup()) {
            var activity = lifecycle.get();
            assertFalse(activity.isFinishing());
            assertNull("No service-start error dialog", ShadowAlertDialog.getLatestAlertDialog());
            View view = activity.findViewById(android.R.id.content);
            view.measure(View.MeasureSpec.makeMeasureSpec(786, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(1746, View.MeasureSpec.EXACTLY));
            view.layout(0, 0, 786, 1746);
            assertTrue(view.isShown());
            assertTrue(context.getSharedPreferences("plainplayer_native_link_import", 0)
                    .getStringSet("seen", java.util.Collections.emptySet()).contains(saved));
        }
    }
}
