package com.plainplayer.app;

import android.app.UiModeManager;
import android.content.Context;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.view.View;

/** Small shared helpers for Android TV and remote-control devices. */
final class DeviceUi {
    private DeviceUi() {
    }

    static boolean isTelevision(Context context) {
        UiModeManager manager = (UiModeManager) context.getSystemService(Context.UI_MODE_SERVICE);
        boolean televisionMode = manager != null
                && manager.getCurrentModeType() == Configuration.UI_MODE_TYPE_TELEVISION;
        PackageManager packages = context.getPackageManager();
        boolean noConfiguredTouchscreen = context.getResources()
                .getConfiguration().touchscreen == Configuration.TOUCHSCREEN_NOTOUCH;
        return televisionMode
                || packages.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
                || !packages.hasSystemFeature(PackageManager.FEATURE_TOUCHSCREEN)
                || noConfiguredTouchscreen;
    }

    static void addRemoteFocusStyle(final View view) {
        if (!isTelevision(view.getContext())) {
            return;
        }
        view.setFocusable(true);
        view.setFocusableInTouchMode(false);
        view.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override
            public void onFocusChange(View focusedView, boolean hasFocus) {
                float scale = hasFocus ? 1.055f : 1f;
                focusedView.animate()
                        .scaleX(scale)
                        .scaleY(scale)
                        .setDuration(90L)
                        .start();
                focusedView.setElevation(hasFocus ? 12f : 0f);
                focusedView.setAlpha(hasFocus ? 1f : 0.92f);
            }
        });
    }
}
