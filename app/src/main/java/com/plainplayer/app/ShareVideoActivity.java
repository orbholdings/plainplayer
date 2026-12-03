package com.plainplayer.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.os.Bundle;
import android.widget.Toast;
import java.util.List;

/** Android Share target: only offers to save validated YouTube references. */
public final class ShareVideoActivity extends Activity {
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        Intent incoming = getIntent();
        ProfileStore.Profile profile = new ProfileStore(this).active();
        if (profile.child || !Intent.ACTION_SEND.equals(incoming.getAction())
                || !"text/plain".equals(incoming.getType())) { finish(); return; }
        CharSequence shared;
        try { shared = incoming.getCharSequenceExtra(Intent.EXTRA_TEXT); }
        catch (RuntimeException invalid) { finish(); return; }
        List<String> ids = OnlineVideoLink.importedIds(shared == null ? "" : shared.toString());
        if (ids.isEmpty()) {
            Toast.makeText(this, "No YouTube video links found.", Toast.LENGTH_SHORT).show();
            finish(); return;
        }
        new AlertDialog.Builder(this)
                .setTitle(ids.size() == 1 ? "Save video to PlainPlayer?" : "Save " + ids.size() + " videos to PlainPlayer?")
                .setMessage("Only the links are saved, in your Online Video shelf.")
                .setNegativeButton("Cancel", (d, w) -> finish())
                .setOnCancelListener(d -> finish())
                .setPositiveButton("Save", (d, w) -> {
                    ProfileStore.Profile current = new ProfileStore(this).active();
                    if (current.child || !current.id.equals(profile.id)) { finish(); return; }
                    try {
                        int count = new OnlineVideoStore(this, profile.id).importIds(ids);
                        Toast.makeText(this, count == 0 ? "Already saved, or the shelf is full." :
                                count == 1 ? "Saved to Online Video." : "Saved " + count + " videos.", Toast.LENGTH_SHORT).show();
                        if (NativeTubeHaus.enabled(this)) startActivity(NativeTubeHaus.playerIntent(this, null)
                                .putExtra("com.plainplayer.app.extra.SHOW_NATIVE_WATCH_LATER", true));
                        else startActivity(new Intent(this, OnlineVideoActivity.class)
                                .putExtra(OnlineVideoActivity.EXTRA_SHOW_SHELF, true)
                                .addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT | Intent.FLAG_ACTIVITY_SINGLE_TOP));
                    } catch (Exception e) {
                        Toast.makeText(this, "Could not save these links.", Toast.LENGTH_SHORT).show();
                    }
                    finish();
                }).show();
    }
}
