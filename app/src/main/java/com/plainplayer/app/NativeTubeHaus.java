package com.plainplayer.app;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;

final class NativeTubeHaus {
    static final String PLAYER = "app.tubehaus.android.MainActivity";
    private static final String SERVICE = "app.tubehaus.android.PlaybackService";

    private NativeTubeHaus() { }

    static boolean enabled(Context context) {
        // Keep regular PlainPlayer installable on Android 6/7.0 without opening the newer player.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N_MR1) return false;
        ProfileStore.Profile profile = new ProfileStore(context).active();
        return !profile.child && "default".equals(profile.id);
    }

    static Intent playerIntent(Context context, String videoId) {
        Intent intent = new Intent().setClassName(context, PLAYER)
                .addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        if (videoId != null) intent.setAction(Intent.ACTION_VIEW)
                .setData(Uri.parse(OnlineVideoLink.watchUrl(videoId)));
        return intent;
    }

    static void stop(Context context) {
        context.stopService(new Intent().setClassName(context, SERVICE));
    }
}
