package com.plainplayer.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.VpnService;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;
import android.database.Cursor;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.MultiFormatWriter;
import com.google.zxing.common.BitMatrix;

import androidx.media3.common.util.UnstableApi;

import java.util.List;
import java.util.Locale;
import java.util.Arrays;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;

/** Local profiles, playback defaults, downloads, phone remote and diagnostics. */
@UnstableApi
public final class SettingsActivity extends Activity {
    private static final int COLOR_BACKGROUND = Color.rgb(11, 15, 18);
    private static final int COLOR_SURFACE = Color.rgb(21, 27, 32);
    private static final int COLOR_RAISED = Color.rgb(29, 37, 43);
    private static final int COLOR_ACCENT = Color.rgb(133, 242, 138);
    private static final int COLOR_TEXT = Color.WHITE;
    private static final int COLOR_MUTED = Color.rgb(154, 166, 173);
    private static final int COLOR_DANGER = Color.rgb(255, 132, 132);

    private LinearLayout content;
    private ProfileStore profileStore;
    private PlayerPreferences playerPreferences;
    private static final int REQUEST_EXPORT_BACKUP = 5101;
    private static final int REQUEST_IMPORT_BACKUP = 5102;
    private static final int REQUEST_IMPORT_VPN = 5201;
    private static final int REQUEST_VPN_PERMISSION = 5202;
    private static final String PROTON_WIREGUARD_URL =
            "https://protonvpn.com/support/wireguard-configurations";
    private final ExecutorService backupExecutor = Executors.newSingleThreadExecutor();
    private char[] pendingBackupPassword;
    private VpnConfigStore vpnConfigStore;
    private PlainVpnManager vpnManager;
    private TextView vpnStatusText;
    private TextView vpnConnectButton;
    private VpnIpCheckClient vpnIpCheckClient;
    private VpnIpCheckStore vpnIpCheckStore;
    private TextView vpnIpStatusText;
    private TextView vpnIpCheckButton;
    private volatile boolean vpnIpCheckRunning;
    private final PlainVpnManager.Listener vpnListener =
            new PlainVpnManager.Listener() {
                @Override
                public void onVpnStatusChanged(PlainVpnManager.Status status, String detail) {
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            updateVpnUi();
                        }
                    });
                }
            };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        profileStore = new ProfileStore(this);
        playerPreferences = new PlayerPreferences(this);
        vpnConfigStore = new VpnConfigStore(this);
        vpnManager = PlainVpnManager.getInstance(this);
        vpnIpCheckClient = new VpnIpCheckClient();
        vpnIpCheckStore = new VpnIpCheckStore(this);
        Window window = getWindow();
        window.setStatusBarColor(COLOR_BACKGROUND);
        window.setNavigationBarColor(COLOR_BACKGROUND);
        render();
    }

    private void render() {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(COLOR_BACKGROUND);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(18), dp(18), dp(18), dp(36));
        scroll.addView(content, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        setContentView(scroll);

        addHeader();
        addProfiles();
        addPlaybackPreferences();
        addSubtitlePreferences();
        addOnlineSubtitles();
        addDownloadPreferences();
        addDiscoveryPreferences();
        addVpn();
        addBackups();
        if (!profileStore.active().child) addAbout();
        addPhoneRemote();
        addDiagnostics();
    }

    @Override
    protected void onStart() {
        super.onStart();
        vpnManager.addListener(vpnListener);
    }

    @Override
    protected void onStop() {
        vpnManager.removeListener(vpnListener);
        super.onStop();
    }

    private void addHeader() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        content.addView(row, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(54)));
        TextView back = roundButton("‹", "Back");
        back.setTextSize(28f);
        back.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                finish();
            }
        });
        row.addView(back, new LinearLayout.LayoutParams(dp(42), dp(42)));
        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        titleParams.leftMargin = dp(12);
        row.addView(titles, titleParams);
        titles.addView(label("Settings", 21f, COLOR_TEXT, true));
        ProfileStore.Profile active = profileStore.active();
        titles.addView(label(active.name + "  •  LOCAL PROFILE", 10f, COLOR_ACCENT, true));
    }

    private void addProfiles() {
        addSectionHeading("PROFILES", "Separate Continue Watching, history and watchlists.");
        LinearLayout card = card();
        List<ProfileStore.Profile> profiles = profileStore.list();
        ProfileStore.Profile active = profileStore.active();
        for (final ProfileStore.Profile profile : profiles) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout info = new LinearLayout(this);
            info.setOrientation(LinearLayout.VERTICAL);
            row.addView(info, new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            info.addView(label(profile.name, 14f, COLOR_TEXT, true));
            info.addView(label(
                    (profile.child ? "CHILD PROFILE" : "STANDARD PROFILE")
                            + (profile.hasPin() ? "  •  PIN" : ""),
                    9f,
                    COLOR_MUTED,
                    true));
            TextView use = pillButton(profile.id.equals(active.id) ? "ACTIVE" : "USE", false);
            use.setEnabled(!profile.id.equals(active.id));
            use.setAlpha(profile.id.equals(active.id) ? 0.55f : 1f);
            use.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    activateProfile(profile);
                }
            });
            row.addView(use, new LinearLayout.LayoutParams(dp(72), dp(38)));
            LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(58));
            card.addView(row, rowParams);
        }
        TextView add = pillButton("ADD PROFILE", true);
        add.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                showAddProfileDialog();
            }
        });
        LinearLayout.LayoutParams addParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(44));
        addParams.topMargin = dp(8);
        card.addView(add, addParams);
        TextView note = label(
                "A profile PIN protects entry to that profile. Child profiles separate viewing "
                        + "data; age-rating enforcement will only be applied where metadata supplies it.",
                10f,
                COLOR_MUTED,
                false);
        note.setPadding(0, dp(10), 0, 0);
        card.addView(note);
        content.addView(card, sectionParams());
    }

    private void activateProfile(final ProfileStore.Profile profile) {
        if (!profile.hasPin()) {
            profileStore.activate(profile.id, "");
            if (!NativeTubeHaus.enabled(this)) NativeTubeHaus.stop(this);
            playerPreferences = new PlayerPreferences(this);
            render();
            return;
        }
        final EditText pin = input("Profile PIN", true);
        new AlertDialog.Builder(this)
                .setTitle("Open " + profile.name)
                .setView(pin)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Open", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        if (!profileStore.activate(profile.id, pin.getText().toString())) {
                            Toast.makeText(SettingsActivity.this,
                                    "That PIN was not correct.", Toast.LENGTH_LONG).show();
                            return;
                        }
                        if (!NativeTubeHaus.enabled(SettingsActivity.this)) NativeTubeHaus.stop(SettingsActivity.this);
                        playerPreferences = new PlayerPreferences(SettingsActivity.this);
                        render();
                    }
                })
                .show();
    }

    private void showAddProfileDialog() {
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        int padding = dp(20);
        form.setPadding(padding, dp(5), padding, 0);
        final EditText name = input("Profile name", false);
        form.addView(name, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(50)));
        final EditText pin = input("Optional 4–8 digit PIN", true);
        LinearLayout.LayoutParams pinParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(50));
        pinParams.topMargin = dp(8);
        form.addView(pin, pinParams);
        final CheckBox child = new CheckBox(this);
        child.setText("Child profile");
        child.setTextColor(COLOR_TEXT);
        child.setButtonTintList(ColorStateList.valueOf(COLOR_ACCENT));
        form.addView(child);
        new AlertDialog.Builder(this)
                .setTitle("Add local profile")
                .setView(form)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Add", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        try {
                            profileStore.add(
                                    name.getText().toString(),
                                    child.isChecked(),
                                    pin.getText().toString());
                            if (!NativeTubeHaus.enabled(SettingsActivity.this)) NativeTubeHaus.stop(SettingsActivity.this);
                        playerPreferences = new PlayerPreferences(SettingsActivity.this);
                            render();
                        } catch (RuntimeException error) {
                            Toast.makeText(SettingsActivity.this,
                                    error.getMessage(), Toast.LENGTH_LONG).show();
                        }
                    }
                })
                .show();
    }

    private void addPlaybackPreferences() {
        addSectionHeading("PLAYBACK", "Automatic language and source-quality choices.");
        final LinearLayout card = card();
        final EditText audio = input("Preferred audio: en, fr, de", false);
        audio.setText(join(playerPreferences.preferredAudioLanguages()));
        card.addView(settingLabel("Audio language order"));
        card.addView(audio, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48)));
        final EditText subtitles = input("Preferred subtitles: en", false);
        subtitles.setText(join(playerPreferences.preferredSubtitleLanguages()));
        TextView subtitleLabel = settingLabel("Subtitle language order");
        subtitleLabel.setPadding(0, dp(10), 0, dp(5));
        card.addView(subtitleLabel);
        card.addView(subtitles, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48)));
        TextView saveLanguages = pillButton("SAVE LANGUAGE PREFERENCES", true);
        saveLanguages.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                playerPreferences.setPreferredAudioLanguages(audio.getText().toString());
                playerPreferences.setPreferredSubtitleLanguages(subtitles.getText().toString());
                Toast.makeText(SettingsActivity.this,
                        "Language preferences saved.", Toast.LENGTH_SHORT).show();
            }
        });
        LinearLayout.LayoutParams saveParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(42));
        saveParams.topMargin = dp(10);
        card.addView(saveLanguages, saveParams);

        final TextView quality = pillButton(qualityLabel(), false);
        quality.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                String current = playerPreferences.qualityProfile();
                String next = PlayerPreferences.QUALITY_COMPATIBLE.equals(current)
                        ? PlayerPreferences.QUALITY_BALANCED
                        : PlayerPreferences.QUALITY_BALANCED.equals(current)
                                ? PlayerPreferences.QUALITY_BEST
                                : PlayerPreferences.QUALITY_COMPATIBLE;
                playerPreferences.setQualityProfile(next);
                quality.setText(qualityLabel());
            }
        });
        LinearLayout.LayoutParams qualityParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(42));
        qualityParams.topMargin = dp(10);
        card.addView(quality, qualityParams);

        final TextView pip = pillButton(pipLabel(), false);
        pip.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                playerPreferences.setPictureInPictureEnabled(
                        !playerPreferences.pictureInPictureEnabled());
                pip.setText(pipLabel());
            }
        });
        LinearLayout.LayoutParams pipParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(42));
        pipParams.topMargin = dp(8);
        card.addView(pip, pipParams);
        content.addView(card, sectionParams());
    }

    private void addSubtitlePreferences() {
        addSectionHeading("SUBTITLES", "Defaults still allow a per-file override in the player.");
        LinearLayout card = card();
        final TextView mode = pillButton(subtitleModeLabel(), false);
        mode.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                String current = playerPreferences.subtitleMode();
                String next = PlayerPreferences.SUBTITLES_OFF.equals(current)
                        ? PlayerPreferences.SUBTITLES_FORCED
                        : PlayerPreferences.SUBTITLES_FORCED.equals(current)
                                ? PlayerPreferences.SUBTITLES_PREFERRED
                                : PlayerPreferences.SUBTITLES_PREFERRED.equals(current)
                                        ? PlayerPreferences.SUBTITLES_ALWAYS
                                        : PlayerPreferences.SUBTITLES_OFF;
                playerPreferences.setSubtitleMode(next);
                mode.setText(subtitleModeLabel());
            }
        });
        card.addView(mode, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(42)));

        card.addView(settingLabel("Subtitle size"));
        final SeekBar size = seekBar(65, 180,
                Math.round(playerPreferences.subtitleScale() * 100f));
        size.setOnSeekBarChangeListener(new SimpleSeekListener() {
            @Override
            public void changed(int value) {
                playerPreferences.setSubtitleScale(value / 100f);
            }
        });
        card.addView(size, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(42)));

        card.addView(settingLabel("Subtitle height from bottom"));
        final SeekBar bottom = seekBar(2, 30,
                Math.round(playerPreferences.subtitleBottomPadding() * 100f));
        bottom.setOnSeekBarChangeListener(new SimpleSeekListener() {
            @Override
            public void changed(int value) {
                playerPreferences.setSubtitleBottomPadding(value / 100f);
            }
        });
        card.addView(bottom, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(42)));

        final TextView style = pillButton(subtitleStyleLabel(), false);
        style.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                String current = playerPreferences.subtitleStyle();
                String next = PlayerPreferences.SUBTITLE_STYLE_SYSTEM.equals(current)
                        ? PlayerPreferences.SUBTITLE_STYLE_OUTLINE
                        : PlayerPreferences.SUBTITLE_STYLE_OUTLINE.equals(current)
                                ? PlayerPreferences.SUBTITLE_STYLE_HIGH_CONTRAST
                                : PlayerPreferences.SUBTITLE_STYLE_HIGH_CONTRAST.equals(current)
                                        ? PlayerPreferences.SUBTITLE_STYLE_YELLOW
                                        : PlayerPreferences.SUBTITLE_STYLE_SYSTEM;
                playerPreferences.setSubtitleStyle(next);
                style.setText(subtitleStyleLabel());
            }
        });
        LinearLayout.LayoutParams styleParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(42));
        styleParams.topMargin = dp(8);
        card.addView(style, styleParams);
        content.addView(card, sectionParams());
    }

    private void addOnlineSubtitles() {
        addSectionHeading(
                "ONLINE SUBTITLES",
                "Automatically finds subtitles for identified films and episodes using the public OpenSubtitles add-on. No API key needed. Embedded tracks are preferred.");
        LinearLayout card = card();
        TextView automatic=pillButton(playerPreferences.automaticOnlineSubtitles()?"AUTO ONLINE SUBTITLES: ON":"AUTO ONLINE SUBTITLES: OFF",false);
        automatic.setOnClickListener(v->{playerPreferences.setAutomaticOnlineSubtitles(!playerPreferences.automaticOnlineSubtitles());automatic.setText(playerPreferences.automaticOnlineSubtitles()?"AUTO ONLINE SUBTITLES: ON":"AUTO ONLINE SUBTITLES: OFF");});
        card.addView(automatic,new LinearLayout.LayoutParams(-1,dp(48)));
        final SubtitleProviderStore store = new SubtitleProviderStore(this);
        TextView configure = pillButton(
                store.hasKey() ? "OPENSUBTITLES: CONFIGURED" : "OPTIONAL: MY OPENSUBTITLES API KEY",
                !store.hasKey());
        configure.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                showSubtitleKeyEditor(store);
            }
        });
        card.addView(configure, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(42)));

        final TextView shiftLabel = settingLabel(onlineSubtitleShiftLabel());
        shiftLabel.setPadding(0, dp(12), 0, dp(3));
        card.addView(shiftLabel);
        SeekBar shift = seekBar(0, 40,
                Math.round(playerPreferences.onlineSubtitleShiftSeconds() * 2f) + 20);
        shift.setOnSeekBarChangeListener(new SimpleSeekListener() {
            @Override
            public void changed(int value) {
                playerPreferences.setOnlineSubtitleShiftSeconds((value - 20) / 2f);
                shiftLabel.setText(onlineSubtitleShiftLabel());
            }
        });
        card.addView(shift, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(42)));
        TextView note = label(
                "The timing shift is applied when an online subtitle is downloaded. "
                        + "OpenSubtitles applies its own daily download allowance.",
                10f, COLOR_MUTED, false);
        card.addView(note);
        content.addView(card, sectionParams());
    }

    private void showSubtitleKeyEditor(final SubtitleProviderStore store) {
        final EditText key = input("OpenSubtitles API key", true);
        key.setInputType(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        LinearLayout wrapper = new LinearLayout(this);
        wrapper.setPadding(dp(20), dp(6), dp(20), 0);
        wrapper.addView(key, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(50)));
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("OpenSubtitles")
                .setMessage("Create a consumer key in your OpenSubtitles account. "
                        + "PlainPlayer never sends it anywhere except api.opensubtitles.com.")
                .setView(wrapper)
                .setNegativeButton("Cancel", null)
                .setNeutralButton(store.hasKey() ? "Remove key" : "", null)
                .setPositiveButton("Save", null)
                .create();
        dialog.setOnShowListener(ignored -> {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
                try {
                    store.save(key.getText().toString());
                    dialog.dismiss();
                    render();
                } catch (Exception error) {
                    Toast.makeText(SettingsActivity.this,
                            error.getMessage(), Toast.LENGTH_LONG).show();
                }
            });
            if (store.hasKey()) {
                dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(view -> {
                    store.clear();
                    dialog.dismiss();
                    render();
                });
            }
        });
        dialog.show();
    }

    private void addDownloadPreferences() {
        addSectionHeading("SMART DOWNLOADS", "Applies to new PlainPlayer offline downloads.");
        LinearLayout card = card();
        final TextView wifi = pillButton(wifiLabel(), false);
        wifi.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                playerPreferences.setWifiOnlyDownloads(!playerPreferences.wifiOnlyDownloads());
                wifi.setText(wifiLabel());
            }
        });
        card.addView(wifi, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(42)));
        final TextView next = pillButton(downloadCountLabel(), false);
        next.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                playerPreferences.setAutoDownloadCount(
                        (playerPreferences.autoDownloadCount() + 1) % 4);
                next.setText(downloadCountLabel());
            }
        });
        LinearLayout.LayoutParams nextParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(42));
        nextParams.topMargin = dp(8);
        card.addView(next, nextParams);
        final TextView delete = pillButton(deleteLabel(), false);
        delete.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                playerPreferences.setDeleteWatchedDownloads(
                        !playerPreferences.deleteWatchedDownloads());
                delete.setText(deleteLabel());
            }
        });
        LinearLayout.LayoutParams deleteParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(42));
        deleteParams.topMargin = dp(8);
        card.addView(delete, deleteParams);
        content.addView(card, sectionParams());
    }

    private void addPhoneRemote() {
        addSectionHeading("PHONE REMOTE", "Control a media box and type searches over local Wi-Fi.");
        LinearLayout card = card();
        final TextView toggle = pillButton(remoteLabel(), true);
        toggle.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                playerPreferences.setLocalRemoteEnabled(!playerPreferences.localRemoteEnabled());
                Intent service = new Intent(SettingsActivity.this, PlaybackService.class)
                        .setAction(PlaybackService.ACTION_REFRESH_LOCAL_REMOTE);
                try {
                    startService(service);
                } catch (RuntimeException ignored) {
                    // The remote will start with the playback service on the next app launch.
                }
                render();
            }
        });
        card.addView(toggle, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(44)));
        if (playerPreferences.localRemoteEnabled()) {
            String url = LocalRemoteServer.localRemoteUrl(this);
            if (url == null) {
                card.addView(label(
                        "Connect the media box to Wi-Fi or Ethernet to obtain its remote address.",
                        11f, COLOR_MUTED, false));
            } else {
                ImageView qr = new ImageView(this);
                qr.setImageBitmap(qrCode(url, 460));
                qr.setBackgroundColor(Color.WHITE);
                LinearLayout.LayoutParams qrParams = new LinearLayout.LayoutParams(
                        dp(230), dp(230));
                qrParams.gravity = Gravity.CENTER_HORIZONTAL;
                qrParams.topMargin = dp(12);
                card.addView(qr, qrParams);
                TextView address = label(url, 11f, COLOR_TEXT, false);
                address.setGravity(Gravity.CENTER);
                address.setTextIsSelectable(true);
                address.setPadding(0, dp(10), 0, dp(5));
                card.addView(address);
                TextView note = label(
                        "Scan with the phone camera while both devices use the same network. "
                                + "For typing, leave PlainPlayer's TorBox Search screen open on the TV.",
                        10f, COLOR_MUTED, false);
                note.setGravity(Gravity.CENTER);
                card.addView(note);
            }
        }
        content.addView(card, sectionParams());
    }

    private void addDiscoveryPreferences() {
        addSectionHeading("DISCOVERY", "Search history and saved results belong to the active profile.");
        LinearLayout card = card();
        TextView history = pillButton("CLEAR SEARCH HISTORY", false);
        history.setOnClickListener(view -> {
            new DiscoveryStore(this).clearHistory(); Toast.makeText(this, "Search history cleared.", Toast.LENGTH_SHORT).show();
        });
        card.addView(history, new LinearLayout.LayoutParams(-1, dp(44)));
        TextView cache = pillButton("CLEAR SAVED SEARCH RESULTS", false);
        cache.setOnClickListener(view -> {
            new DiscoveryStore(this).clearCache(); Toast.makeText(this, "Saved results cleared. Your shelf descriptions remain.", Toast.LENGTH_SHORT).show();
        });
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, dp(44)); params.topMargin = dp(8);
        card.addView(cache, params); content.addView(card, sectionParams());
    }

    private void addVpn() {
        addSectionHeading(
                "PRIVATE VPN",
                "Optional WireGuard protection for PlainPlayer and TorBox. No VPN account password is stored.");
        LinearLayout card = card();
        vpnStatusText = label("", 12f, COLOR_TEXT, true);
        card.addView(vpnStatusText);
        TextView config = label(
                vpnConfigStore.hasConfig()
                        ? "CONFIGURATION  •  " + vpnConfigStore.configName()
                        : "NO WIREGUARD CONFIGURATION IMPORTED",
                9f,
                vpnConfigStore.hasConfig() ? COLOR_ACCENT : COLOR_MUTED,
                true);
        config.setPadding(0, dp(3), 0, dp(10));
        card.addView(config);

        vpnConnectButton = pillButton("CONNECT PRIVATE VPN", true);
        vpnConnectButton.setOnClickListener(view -> {
            if (vpnManager.isConnected()) {
                vpnManager.disconnect();
            } else {
                requestVpnPermissionAndConnect();
            }
        });
        card.addView(vpnConnectButton, new LinearLayout.LayoutParams(-1, dp(46)));

        vpnIpStatusText = label(
                vpnIpCheckStore.hasDirectBaseline()
                        ? "DIRECT IP BASELINE SAVED  •  READY TO COMPARE"
                        : "NO DIRECT IP BASELINE  •  RUN ONCE WHILE DISCONNECTED",
                10f,
                COLOR_MUTED,
                true);
        vpnIpStatusText.setPadding(0, dp(12), 0, dp(7));
        vpnIpStatusText.setTextIsSelectable(true);
        card.addView(vpnIpStatusText);

        vpnIpCheckButton = pillButton("CHECK PLAINPLAYER IP", false);
        vpnIpCheckButton.setOnClickListener(view -> checkPlainPlayerIp());
        card.addView(vpnIpCheckButton, new LinearLayout.LayoutParams(-1, dp(44)));

        TextView importFile = pillButton("IMPORT WIREGUARD .CONF", false);
        importFile.setOnClickListener(view -> {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT)
                    .addCategory(Intent.CATEGORY_OPENABLE)
                    .setType("*/*")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            try {
                startActivityForResult(intent, REQUEST_IMPORT_VPN);
            } catch (RuntimeException error) {
                Toast.makeText(this, "No file picker is available.", Toast.LENGTH_LONG).show();
            }
        });
        LinearLayout.LayoutParams importParams = new LinearLayout.LayoutParams(-1, dp(44));
        importParams.topMargin = dp(8);
        card.addView(importFile, importParams);

        TextView paste = pillButton("PASTE WIREGUARD CONFIG", false);
        paste.setOnClickListener(view -> showPasteVpnConfig());
        LinearLayout.LayoutParams pasteParams = new LinearLayout.LayoutParams(-1, dp(44));
        pasteParams.topMargin = dp(8);
        card.addView(paste, pasteParams);

        TextView proton = pillButton("GET FREE PROTON VPN CONFIG", false);
        proton.setOnClickListener(view -> {
            try {
                startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(PROTON_WIREGUARD_URL)));
            } catch (RuntimeException error) {
                Toast.makeText(this, "No browser is available.", Toast.LENGTH_LONG).show();
            }
        });
        LinearLayout.LayoutParams protonParams = new LinearLayout.LayoutParams(-1, dp(44));
        protonParams.topMargin = dp(8);
        card.addView(proton, protonParams);

        final TextView routing = pillButton("VPN SCOPE: PLAINPLAYER ONLY", false);
        routing.setContentDescription(
                "VPN scope is locked to PlainPlayer. Other apps use the normal device network.");
        LinearLayout.LayoutParams optionParams = new LinearLayout.LayoutParams(-1, dp(44));
        optionParams.topMargin = dp(13);
        card.addView(routing, optionParams);

        final TextView auto = pillButton(vpnAutoLabel(), false);
        auto.setOnClickListener(view -> {
            vpnConfigStore.setAutoConnectForTorBox(!vpnConfigStore.autoConnectForTorBox());
            auto.setText(vpnAutoLabel());
        });
        LinearLayout.LayoutParams autoParams = new LinearLayout.LayoutParams(-1, dp(44));
        autoParams.topMargin = dp(8);
        card.addView(auto, autoParams);

        final TextView protection = pillButton(vpnProtectionLabel(), false);
        protection.setOnClickListener(view -> {
            vpnConfigStore.setProtectOnDrop(!vpnConfigStore.protectOnDrop());
            protection.setText(vpnProtectionLabel());
        });
        LinearLayout.LayoutParams protectionParams = new LinearLayout.LayoutParams(-1, dp(44));
        protectionParams.topMargin = dp(8);
        card.addView(protection, protectionParams);

        if (vpnConfigStore.hasConfig()) {
            TextView remove = pillButton("REMOVE VPN CONFIGURATION", false);
            remove.setTextColor(COLOR_DANGER);
            remove.setOnClickListener(view -> confirmRemoveVpnConfig());
            LinearLayout.LayoutParams removeParams = new LinearLayout.LayoutParams(-1, dp(44));
            removeParams.topMargin = dp(8);
            card.addView(remove, removeParams);
        }

        TextView note = label(
                "Create a free Proton VPN account, download a standard WireGuard .conf, then import it here. "
                        + "The private key is encrypted by Android Keystore and excluded from PlainPlayer backups. "
                        + "The tunnel is permanently limited to PlainPlayer; other apps use the normal network. "
                        + "The IP check runs only when tapped and sends no account tokens; run it once disconnected "
                        + "and once connected to verify that PlainPlayer's public address changes. Android still "
                        + "displays its standard VPN key icon whenever any VPN service is active.",
                10f, COLOR_MUTED, false);
        note.setPadding(0, dp(11), 0, 0);
        card.addView(note);
        content.addView(card, sectionParams());
        updateVpnUi();
    }

    private void checkPlainPlayerIp() {
        PlainVpnManager.Status startStatus = vpnManager.status();
        if (startStatus == PlainVpnManager.Status.CONNECTING
                || startStatus == PlainVpnManager.Status.DISCONNECTING) {
            Toast.makeText(this, "Wait for the VPN state to settle, then test again.",
                    Toast.LENGTH_LONG).show();
            return;
        }
        if (vpnIpCheckRunning) return;
        final boolean connectedAtStart = vpnManager.isConnected();
        vpnIpCheckRunning = true;
        vpnIpStatusText.setText("CHECKING PLAINPLAYER'S PUBLIC IP…");
        vpnIpStatusText.setTextColor(COLOR_MUTED);
        vpnIpCheckButton.setText("CHECKING…");
        vpnIpCheckButton.setEnabled(false);
        vpnIpCheckButton.setAlpha(0.55f);
        backupExecutor.execute(() -> {
            try {
                VpnIpCheckClient.Result result = vpnIpCheckClient.fetchPublicIp();
                runOnUiThread(() -> finishPlainPlayerIpCheck(connectedAtStart, result, null));
            } catch (Exception error) {
                runOnUiThread(() -> finishPlainPlayerIpCheck(connectedAtStart, null, error));
            }
        });
    }

    private void finishPlainPlayerIpCheck(boolean connectedAtStart,
            VpnIpCheckClient.Result result, Exception error) {
        if (isFinishing() || isDestroyed()) return;
        vpnIpCheckRunning = false;
        vpnIpCheckButton.setText("CHECK PLAINPLAYER IP");
        vpnIpCheckButton.setEnabled(true);
        vpnIpCheckButton.setAlpha(1f);
        if (connectedAtStart != vpnManager.isConnected()) {
            vpnIpStatusText.setText("VPN STATE CHANGED DURING THE TEST  •  RUN IT AGAIN");
            vpnIpStatusText.setTextColor(COLOR_DANGER);
            return;
        }
        if (error != null || result == null) {
            vpnIpStatusText.setText((connectedAtStart
                    ? "VPN NOT VERIFIED  •  " : "IP CHECK FAILED  •  ")
                    + friendlyIpCheckError(error));
            vpnIpStatusText.setTextColor(COLOR_DANGER);
            return;
        }
        if (!connectedAtStart) {
            vpnIpCheckStore.saveDirect(result);
            vpnIpStatusText.setText("DIRECT IP SAVED  •  " + result.ip
                    + "\nConnect the VPN, then run this check again.");
            vpnIpStatusText.setTextColor(COLOR_MUTED);
            return;
        }
        if (!vpnIpCheckStore.hasDirectBaseline()) {
            vpnIpStatusText.setText("VPN ACTIVE  •  PLAINPLAYER IP " + result.ip
                    + "\nDisconnect and test once to save a direct comparison baseline.");
            vpnIpStatusText.setTextColor(COLOR_ACCENT);
            return;
        }
        if (vpnIpCheckStore.matchesDirect(result)) {
            vpnIpStatusText.setText("IP UNCHANGED  •  " + result.ip
                    + "\nThe tunnel reports connected, but this matches the saved direct IP.");
            vpnIpStatusText.setTextColor(COLOR_DANGER);
            return;
        }
        vpnIpStatusText.setText("VPN VERIFIED  •  PLAINPLAYER IP " + result.ip
                + "\nThis differs from the saved direct connection.");
        vpnIpStatusText.setTextColor(COLOR_ACCENT);
    }

    private static String friendlyIpCheckError(Exception error) {
        String message = error == null ? null : error.getMessage();
        if (message == null || message.trim().isEmpty()) {
            return "Could not reach the public-IP service.";
        }
        return message;
    }

    private void requestVpnPermissionAndConnect() {
        if (!vpnConfigStore.hasConfig()) {
            Toast.makeText(this, "Import a WireGuard configuration first.", Toast.LENGTH_LONG).show();
            return;
        }
        Intent permission = VpnService.prepare(this);
        if (permission == null) {
            vpnManager.connect();
            return;
        }
        try {
            startActivityForResult(permission, REQUEST_VPN_PERMISSION);
        } catch (RuntimeException error) {
            Toast.makeText(this, "Android could not open VPN permission.", Toast.LENGTH_LONG).show();
        }
    }

    private void showPasteVpnConfig() {
        final EditText value = new EditText(this);
        value.setTextColor(COLOR_TEXT);
        value.setHintTextColor(COLOR_MUTED);
        value.setHint("[Interface]\nPrivateKey = …\n\n[Peer]\nPublicKey = …");
        value.setTextSize(12f);
        value.setGravity(Gravity.TOP | Gravity.START);
        value.setSingleLine(false);
        value.setMinLines(10);
        value.setMaxLines(18);
        value.setInputType(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        value.setPadding(dp(12), dp(12), dp(12), dp(12));
        value.setBackground(rounded(COLOR_RAISED, dp(11)));
        LinearLayout container = new LinearLayout(this);
        container.setPadding(dp(18), dp(4), dp(18), 0);
        container.addView(value, new LinearLayout.LayoutParams(-1, dp(280)));
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("Paste WireGuard configuration")
                .setView(container)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Encrypt & import", null)
                .create();
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(view -> {
                    String raw = value.getText().toString();
                    try {
                        vpnConfigStore.save(raw, "Pasted WireGuard", getPackageName());
                        value.setText("");
                        vpnManager.configurationSaved();
                        dialog.dismiss();
                        render();
                        Toast.makeText(this,
                                "VPN configuration encrypted. Tap Connect once to approve Android's VPN prompt.",
                                Toast.LENGTH_LONG).show();
                    } catch (Exception error) {
                        value.setError(error.getMessage() == null
                                ? "This is not a valid WireGuard configuration." : error.getMessage());
                    }
                }));
        dialog.show();
    }

    private void importVpnConfig(final Uri uri) {
        Toast.makeText(this, "Checking WireGuard configuration…", Toast.LENGTH_SHORT).show();
        backupExecutor.execute(() -> {
            try (InputStream input = getContentResolver().openInputStream(uri);
                    ByteArrayOutputStream bytes = new ByteArrayOutputStream()) {
                if (input == null) {
                    throw new IllegalArgumentException("Could not open the selected file.");
                }
                byte[] buffer = new byte[4096];
                int count;
                int total = 0;
                while ((count = input.read(buffer)) != -1) {
                    total += count;
                    if (total > WireGuardConfigPolicy.MAX_CONFIG_BYTES) {
                        throw new IllegalArgumentException("The WireGuard configuration is too large.");
                    }
                    bytes.write(buffer, 0, count);
                }
                String raw = new String(bytes.toByteArray(), StandardCharsets.UTF_8);
                vpnConfigStore.save(raw, displayName(uri), getPackageName());
                vpnManager.configurationSaved();
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    render();
                    Toast.makeText(this,
                            "VPN configuration encrypted. Tap Connect once to approve Android's VPN prompt.",
                            Toast.LENGTH_LONG).show();
                });
            } catch (Exception error) {
                backupMessage(error.getMessage() == null
                        ? "That is not a valid WireGuard configuration." : error.getMessage());
            }
        });
    }

    private String displayName(Uri uri) {
        try (Cursor cursor = getContentResolver().query(
                uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                String value = cursor.getString(0);
                if (value != null && !value.trim().isEmpty()) {
                    return value;
                }
            }
        } catch (RuntimeException ignored) {
        }
        String last = uri.getLastPathSegment();
        return last == null ? "WireGuard" : last;
    }

    private void confirmRemoveVpnConfig() {
        new AlertDialog.Builder(this)
                .setTitle("Remove private VPN?")
                .setMessage("This disconnects the tunnel and permanently deletes the encrypted WireGuard configuration from this device.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Remove", (dialog, which) -> {
                    vpnManager.disconnect();
                    vpnConfigStore.clear();
                    vpnManager.configurationRemoved();
                    render();
                })
                .show();
    }

    private void updateVpnUi() {
        if (vpnStatusText == null || vpnConnectButton == null || vpnManager == null) {
            return;
        }
        PlainVpnManager.Status status = vpnManager.status();
        vpnStatusText.setText(vpnStatusLabel(status) + "  •  " + vpnManager.detail());
        boolean busy = status == PlainVpnManager.Status.CONNECTING
                || status == PlainVpnManager.Status.DISCONNECTING;
        vpnConnectButton.setEnabled(!busy);
        vpnConnectButton.setAlpha(busy ? 0.55f : 1f);
        vpnConnectButton.setText(status == PlainVpnManager.Status.CONNECTED
                ? "DISCONNECT PRIVATE VPN"
                : status == PlainVpnManager.Status.CONNECTING
                        ? "CONNECTING…"
                        : status == PlainVpnManager.Status.DISCONNECTING
                                ? "DISCONNECTING…" : "CONNECT PRIVATE VPN");
        boolean accent = status != PlainVpnManager.Status.CONNECTED;
        vpnConnectButton.setTextColor(accent ? COLOR_BACKGROUND : COLOR_TEXT);
        vpnConnectButton.setBackground(rounded(
                accent ? COLOR_ACCENT : COLOR_RAISED, dp(20)));
        if (vpnIpCheckButton != null && !vpnIpCheckRunning) {
            vpnIpCheckButton.setEnabled(!busy);
            vpnIpCheckButton.setAlpha(busy ? 0.55f : 1f);
        }
    }

    private static String vpnStatusLabel(PlainVpnManager.Status status) {
        switch (status) {
            case CONNECTED: return "CONNECTED";
            case CONNECTING: return "CONNECTING";
            case DISCONNECTING: return "DISCONNECTING";
            case DISCONNECTED: return "READY";
            case ERROR: return "NEEDS ATTENTION";
            default: return "NOT CONFIGURED";
        }
    }

    private String vpnAutoLabel() {
        return "AUTO-CONNECT FOR TORBOX: "
                + (vpnConfigStore.autoConnectForTorBox() ? "ON" : "OFF");
    }

    private String vpnProtectionLabel() {
        return "BLOCK & PAUSE IF VPN DROPS: "
                + (vpnConfigStore.protectOnDrop() ? "ON" : "OFF");
    }

    private void addAbout() {
        addSectionHeading("ABOUT PLAINPLAYER", "Free, local-first playback.");
        LinearLayout card = card();
        TextView note = label("PlainPlayer is free. Supporting development is completely optional.",
                13f, COLOR_MUTED, false);
        note.setPadding(0, 0, 0, dp(10));
        card.addView(note);
        TextView support = pillButton("Buy me a coffee", false);
        support.setOnClickListener(view -> {
            try {
                startActivity(new Intent(Intent.ACTION_VIEW,
                        Uri.parse("https://square.link/u/kAddgU4q"))
                        .addCategory(Intent.CATEGORY_BROWSABLE));
            } catch (RuntimeException unavailable) {
                Toast.makeText(this, "No browser could open the support link.", Toast.LENGTH_SHORT).show();
            }
        });
        card.addView(support, new LinearLayout.LayoutParams(-1, dp(46)));
        content.addView(card, sectionParams());
    }

    private void addBackups() {
        addSectionHeading("BACKUP & RESTORE", "Password-protected profiles, progress, watchlists, playlists, home shelves and preferences.");
        LinearLayout card = card();
        TextView export = pillButton("SAVE AN ENCRYPTED BACKUP", true);
        export.setOnClickListener(view -> askBackupPassword(true, password -> {
            clearPendingBackupPassword(); pendingBackupPassword = password;
            Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                    .setType("application/octet-stream").putExtra(Intent.EXTRA_TITLE,
                            "PlainPlayer-" + new java.text.SimpleDateFormat("yyyy-MM-dd", Locale.ROOT)
                                    .format(new java.util.Date()) + ".ppbackup");
            try { startActivityForResult(intent, REQUEST_EXPORT_BACKUP); }
            catch (RuntimeException error) { clearPendingBackupPassword(); Toast.makeText(this, "No file picker is available.", Toast.LENGTH_LONG).show(); }
        }));
        card.addView(export, new LinearLayout.LayoutParams(-1, dp(46)));
        TextView restore = pillButton("RESTORE A BACKUP", false);
        restore.setOnClickListener(view -> {
            try { startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                    .setType("*/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), REQUEST_IMPORT_BACKUP); }
            catch (RuntimeException error) { Toast.makeText(this, "No file picker is available.", Toast.LENGTH_LONG).show(); }
        });
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, dp(44)); params.topMargin = dp(8);
        card.addView(restore, params);
        TextView note = label("Account keys and media files are not included. On a new device, reconnect your accounts and select local files again.", 11f, COLOR_MUTED, false);
        note.setPadding(0, dp(11), 0, 0); card.addView(note); content.addView(card, sectionParams());
    }

    private interface PasswordAction { void run(char[] password); }

    private void askBackupPassword(boolean creating, PasswordAction action) {
        LinearLayout fields = new LinearLayout(this); fields.setOrientation(LinearLayout.VERTICAL);
        fields.setPadding(dp(22), dp(10), dp(22), dp(2));
        EditText password = input(creating ? "Choose a password (at least 8 characters)" : "Backup password", false);
        password.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        fields.addView(password, new LinearLayout.LayoutParams(-1, dp(48)));
        EditText confirm = input("Repeat the password", false);
        confirm.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        if (creating) { LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, dp(48)); p.topMargin = dp(9); fields.addView(confirm, p); }
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle(creating ? "Protect your backup" : "Unlock backup")
                .setView(fields).setNegativeButton("Cancel", null).setPositiveButton(creating ? "Choose file" : "Review backup", null).create();
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            String value = password.getText().toString();
            if (creating && value.length() < 8) { password.setError("Use at least eight characters."); return; }
            if (creating && !value.equals(confirm.getText().toString())) { confirm.setError("The passwords do not match."); return; }
            if (value.isEmpty()) { password.setError("Enter the backup password."); return; }
            char[] chars = value.toCharArray(); password.setText(""); confirm.setText(""); dialog.dismiss(); action.run(chars);
        })); dialog.show();
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request == REQUEST_VPN_PERMISSION) {
            if (result == RESULT_OK) {
                vpnManager.connect();
            } else {
                Toast.makeText(this,
                        "VPN permission was not granted. PlainPlayer did not connect.",
                        Toast.LENGTH_LONG).show();
            }
            return;
        }
        if (request == REQUEST_IMPORT_VPN) {
            if (result == RESULT_OK && data != null && data.getData() != null) {
                importVpnConfig(data.getData());
            }
            return;
        }
        if (request != REQUEST_EXPORT_BACKUP && request != REQUEST_IMPORT_BACKUP) return;
        if (result != RESULT_OK || data == null || data.getData() == null) { clearPendingBackupPassword(); return; }
        Uri uri = data.getData();
        if (request == REQUEST_EXPORT_BACKUP) {
            final char[] password = pendingBackupPassword; pendingBackupPassword = null;
            if (password == null) { Toast.makeText(this, "Choose Save backup again.", Toast.LENGTH_LONG).show(); return; }
            Toast.makeText(this, "Saving your encrypted backup…", Toast.LENGTH_SHORT).show();
            backupExecutor.execute(() -> {
                try {
                    String encrypted = AppBackup.encrypt(AppBackup.snapshot(getApplicationContext()), password);
                    try (OutputStream output = getContentResolver().openOutputStream(uri, "wt")) {
                        if (output == null) throw new IllegalStateException("Could not open the selected file.");
                        output.write(encrypted.getBytes(StandardCharsets.UTF_8));
                    }
                    backupMessage("Backup saved.");
                } catch (Exception error) { backupMessage(error.getMessage()); }
                finally { Arrays.fill(password, '\0'); }
            });
        } else askBackupPassword(false, password -> {
            backupExecutor.execute(() -> {
                try {
                    String encoded;
                    try (InputStream input = getContentResolver().openInputStream(uri);
                         ByteArrayOutputStream bytes = new ByteArrayOutputStream()) {
                        if (input == null) throw new IllegalArgumentException("Could not open the selected backup.");
                        byte[] buffer = new byte[8192]; int count, size = 0;
                        while ((count = input.read(buffer)) != -1) {
                            size += count; if (size > AppBackup.MAX_BYTES) throw new IllegalArgumentException("This backup is too large.");
                            bytes.write(buffer, 0, count);
                        }
                        encoded = new String(bytes.toByteArray(), StandardCharsets.UTF_8);
                    }
                    org.json.JSONObject backup = AppBackup.decrypt(encoded, password);
                    String summary = AppBackup.summary(backup);
                    runOnUiThread(() -> {
                        if (isFinishing() || isDestroyed()) return;
                        new AlertDialog.Builder(this).setTitle("Restore this backup?").setMessage(summary)
                                .setNegativeButton("Cancel", null).setPositiveButton("Restore", (dialog, which) ->
                                        backupExecutor.execute(() -> {
                                            try {
                                                AppBackup.restore(getApplicationContext(), backup);
                                                runOnUiThread(() -> {
                                                    if (isFinishing() || isDestroyed()) return;
                                                    profileStore = new ProfileStore(this); playerPreferences = new PlayerPreferences(this); render();
                                                    try { startService(new Intent(this, PlaybackService.class)
                                                            .setAction(PlaybackService.ACTION_REFRESH_LOCAL_REMOTE)); }
                                                    catch (RuntimeException ignored) { }
                                                    Toast.makeText(this, "Backup restored.", Toast.LENGTH_LONG).show();
                                                });
                                            } catch (Exception error) { backupMessage(error.getMessage()); }
                                        })).show();
                    });
                } catch (Exception error) { backupMessage(error.getMessage()); }
                finally { Arrays.fill(password, '\0'); }
            });
        });
    }

    private void backupMessage(String message) {
        runOnUiThread(() -> { if (!isFinishing() && !isDestroyed()) Toast.makeText(this,
                message == null ? "The backup could not be completed." : message, Toast.LENGTH_LONG).show(); });
    }

    private void clearPendingBackupPassword() {
        if (pendingBackupPassword != null) Arrays.fill(pendingBackupPassword, '\0'); pendingBackupPassword = null;
    }

    @Override protected void onDestroy() {
        clearPendingBackupPassword(); backupExecutor.shutdown(); super.onDestroy();
    }

    private void addDiagnostics() {
        addSectionHeading("PLAYBACK DIAGNOSTICS", "Useful when video freezes but audio continues.");
        LinearLayout card = card();
        TextView report = label(PlaybackDiagnostics.shortSummary(this), 11f, COLOR_MUTED, false);
        report.setTextIsSelectable(true);
        card.addView(report);
        TextView share = pillButton("SHARE DIAGNOSTIC REPORT", false);
        share.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                Intent send = new Intent(Intent.ACTION_SEND)
                        .setType("text/plain")
                        .putExtra(Intent.EXTRA_SUBJECT, "PlainPlayer diagnostics")
                        .putExtra(Intent.EXTRA_TEXT,
                                PlaybackDiagnostics.report(SettingsActivity.this));
                startActivity(Intent.createChooser(send, "Share diagnostics"));
            }
        });
        LinearLayout.LayoutParams shareParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(42));
        shareParams.topMargin = dp(10);
        card.addView(share, shareParams);
        content.addView(card, sectionParams());
    }

    private String qualityLabel() {
        String profile = playerPreferences.qualityProfile();
        return "SOURCE PRIORITY: " + (PlayerPreferences.QUALITY_BEST.equals(profile)
                ? "BEST QUALITY" : PlayerPreferences.QUALITY_BALANCED.equals(profile)
                        ? "BALANCED" : "BEST COMPATIBILITY");
    }

    private String pipLabel() {
        return "PICTURE-IN-PICTURE: "
                + (playerPreferences.pictureInPictureEnabled() ? "ON" : "OFF");
    }

    private String subtitleModeLabel() {
        String mode = playerPreferences.subtitleMode();
        String label = PlayerPreferences.SUBTITLES_OFF.equals(mode) ? "OFF"
                : PlayerPreferences.SUBTITLES_FORCED.equals(mode) ? "FORCED ONLY"
                : PlayerPreferences.SUBTITLES_PREFERRED.equals(mode) ? "WHEN AUDIO IS FOREIGN"
                : "ALWAYS";
        return "AUTOMATIC SUBTITLES: " + label;
    }

    private String subtitleStyleLabel() {
        String style = playerPreferences.subtitleStyle();
        String label = PlayerPreferences.SUBTITLE_STYLE_OUTLINE.equals(style) ? "OUTLINE"
                : PlayerPreferences.SUBTITLE_STYLE_HIGH_CONTRAST.equals(style)
                        ? "HIGH CONTRAST"
                        : PlayerPreferences.SUBTITLE_STYLE_YELLOW.equals(style)
                                ? "YELLOW" : "SYSTEM";
        return "SUBTITLE STYLE: " + label;
    }

    private String onlineSubtitleShiftLabel() {
        float shift = playerPreferences.onlineSubtitleShiftSeconds();
        return String.format(Locale.getDefault(),
                "Online subtitle timing: %+.1f seconds", shift);
    }

    private String wifiLabel() {
        return "DOWNLOAD NETWORK: "
                + (playerPreferences.wifiOnlyDownloads() ? "WI-FI ONLY" : "ANY NETWORK");
    }

    private String downloadCountLabel() {
        int count = playerPreferences.autoDownloadCount();
        return count == 0 ? "AUTO-DOWNLOAD NEXT EPISODES: OFF"
                : "AUTO-DOWNLOAD NEXT EPISODES: " + count;
    }

    private String deleteLabel() {
        return "DELETE WATCHED DOWNLOADS: "
                + (playerPreferences.deleteWatchedDownloads() ? "ON" : "OFF");
    }

    private String remoteLabel() {
        return "PHONE REMOTE: " + (playerPreferences.localRemoteEnabled() ? "ON" : "OFF");
    }

    private void addSectionHeading(String title, String description) {
        TextView heading = label(title, 11f, COLOR_ACCENT, true);
        heading.setLetterSpacing(0.1f);
        LinearLayout.LayoutParams headingParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        headingParams.topMargin = dp(20);
        content.addView(heading, headingParams);
        TextView descriptionView = label(description, 11f, COLOR_MUTED, false);
        descriptionView.setPadding(0, dp(3), 0, dp(8));
        content.addView(descriptionView);
    }

    private LinearLayout card() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(15), dp(14), dp(15), dp(14));
        card.setBackground(rounded(COLOR_SURFACE, dp(16)));
        return card;
    }

    private LinearLayout.LayoutParams sectionParams() {
        return new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private TextView settingLabel(String text) {
        TextView label = label(text, 10f, COLOR_MUTED, true);
        label.setPadding(0, dp(6), 0, dp(5));
        return label;
    }

    private TextView label(String text, float size, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextSize(size);
        view.setTextColor(color);
        view.setLineSpacing(0f, 1.08f);
        view.setGravity(Gravity.CENTER_VERTICAL);
        if (bold) {
            view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        }
        return view;
    }

    private TextView pillButton(String text, boolean accent) {
        TextView button = label(text, 11f, accent ? COLOR_BACKGROUND : COLOR_TEXT, true);
        button.setGravity(Gravity.CENTER);
        button.setPadding(dp(12), 0, dp(12), 0);
        button.setBackground(rounded(accent ? COLOR_ACCENT : COLOR_RAISED, dp(20)));
        button.setClickable(true);
        button.setFocusable(true);
        DeviceUi.addRemoteFocusStyle(button);
        return button;
    }

    private TextView roundButton(String text, String description) {
        TextView button = pillButton(text, false);
        button.setContentDescription(description);
        return button;
    }

    private EditText input(String hint, boolean pin) {
        EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setHint(hint);
        input.setTextColor(COLOR_TEXT);
        input.setHintTextColor(COLOR_MUTED);
        input.setTextSize(13f);
        input.setPadding(dp(13), 0, dp(13), 0);
        input.setBackground(rounded(COLOR_RAISED, dp(11)));
        input.setInputType(pin
                ? InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD
                : InputType.TYPE_CLASS_TEXT);
        return input;
    }

    private SeekBar seekBar(int minimum, int maximum, int value) {
        SeekBar seekBar = new SeekBar(this);
        if (android.os.Build.VERSION.SDK_INT >= 26) {
            seekBar.setMin(minimum);
        }
        seekBar.setMax(maximum);
        seekBar.setProgress(Math.max(minimum, Math.min(maximum, value)));
        seekBar.setProgressTintList(ColorStateList.valueOf(COLOR_ACCENT));
        seekBar.setThumbTintList(ColorStateList.valueOf(COLOR_ACCENT));
        return seekBar;
    }

    private GradientDrawable rounded(int color, float radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(radius);
        return drawable;
    }

    private Bitmap qrCode(String value, int size) {
        try {
            BitMatrix matrix = new MultiFormatWriter().encode(
                    value, BarcodeFormat.QR_CODE, size, size);
            Bitmap bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.RGB_565);
            for (int y = 0; y < size; y++) {
                for (int x = 0; x < size; x++) {
                    bitmap.setPixel(x, y, matrix.get(x, y) ? Color.BLACK : Color.WHITE);
                }
            }
            return bitmap;
        } catch (Exception error) {
            return Bitmap.createBitmap(1, 1, Bitmap.Config.RGB_565);
        }
    }

    private static String join(List<String> values) {
        StringBuilder output = new StringBuilder();
        for (String value : values) {
            if (output.length() > 0) {
                output.append(", ");
            }
            output.append(value);
        }
        return output.toString();
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private abstract static class SimpleSeekListener implements SeekBar.OnSeekBarChangeListener {
        abstract void changed(int value);

        @Override
        public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
            if (fromUser) {
                changed(progress);
            }
        }

        @Override
        public void onStartTrackingTouch(SeekBar seekBar) {
        }

        @Override
        public void onStopTrackingTouch(SeekBar seekBar) {
        }
    }
}
