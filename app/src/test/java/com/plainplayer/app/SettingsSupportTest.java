package com.plainplayer.app;

import android.content.Intent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public final class SettingsSupportTest {
    @Test public void exactSquareLinkOpensOnlyWhenTapped() {
        try (var session = Robolectric.buildActivity(SettingsActivity.class).setup()) {
            var activity = session.get();
            assertNull(shadowOf(activity).getNextStartedActivity());
            var link = find(activity.getWindow().getDecorView());
            assertNotNull(link);
            link.performClick();
            var intent = shadowOf(activity).getNextStartedActivity();
            assertEquals(Intent.ACTION_VIEW, intent.getAction());
            assertEquals("https://square.link/u/kAddgU4q", intent.getDataString());
        }
    }

    @Test public void childProfileDoesNotSeeExternalSupportLink() {
        new ProfileStore(RuntimeEnvironment.getApplication()).add("Junior", true, "");
        try (var session = Robolectric.buildActivity(SettingsActivity.class).setup()) {
            assertNull(find(session.get().getWindow().getDecorView()));
        }
    }

    private static View find(View view) {
        if (view instanceof TextView tv && "Buy me a coffee".contentEquals(tv.getText())) return tv;
        if (view instanceof ViewGroup parent) for (int i = 0; i < parent.getChildCount(); i++) {
            View found = find(parent.getChildAt(i));
            if (found != null) return found;
        }
        return null;
    }
}
