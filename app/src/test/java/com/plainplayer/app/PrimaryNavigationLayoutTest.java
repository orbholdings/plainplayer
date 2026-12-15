package com.plainplayer.app;

import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "w393dp-h873dp-port-xhdpi-finger")
public final class PrimaryNavigationLayoutTest {
    @Test public void builtInPlainTubeCentersEveryIconAboveItsOwnLabel() {
        var application = (PlainPlayerTubeApp) RuntimeEnvironment.getApplication();
        try (var session = Robolectric.buildActivity(SettingsActivity.class).setup()) {
            var chrome = application.playerChrome(session.get());
            LinearLayout bar = chrome.findViewWithTag("plainplayer_primary_navigation");
            assertEquals(6, bar.getChildCount());
            for (int width : new int[] { 640, 786, 1920 }) {
                chrome.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(116, View.MeasureSpec.EXACTLY));
                chrome.layout(0, 0, width, 116);
                String[] labels = {"Home", "Music", "Online Video", "Library", "Offline", "More"};
                for (int index = 0; index < labels.length; index++) {
                    LinearLayout tab = (LinearLayout) bar.getChildAt(index);
                    ImageView icon = (ImageView) tab.getChildAt(0);
                    TextView label = (TextView) tab.getChildAt(1);
                    assertNotNull(icon.getDrawable());
                    assertEquals(labels[index], label.getText().toString());
                    assertTrue(icon.getRight() <= tab.getWidth() && icon.getLeft() >= 0);
                    assertTrue(icon.getBottom() <= label.getTop());
                    assertTrue(Math.abs(icon.getLeft() + icon.getRight()
                            - label.getLeft() - label.getRight()) <= 1);
                    assertEquals(label.getCurrentTextColor(), icon.getImageTintList().getDefaultColor());
                    assertEquals(index == 2, tab.isSelected());
                }
            }
        }
    }
}
