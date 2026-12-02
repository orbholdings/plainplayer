package com.plainplayer.app;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import com.wireguard.android.backend.GoBackend;
import com.wireguard.android.backend.Tunnel;
import com.wireguard.config.Config;

import java.io.IOException;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Process-wide controller for PlainPlayer's optional embedded WireGuard tunnel. */
final class PlainVpnManager {
    enum Status {
        UNCONFIGURED,
        DISCONNECTED,
        CONNECTING,
        CONNECTED,
        DISCONNECTING,
        ERROR
    }

    interface Listener {
        void onVpnStatusChanged(Status status, String detail);
    }

    private static volatile PlainVpnManager instance;

    static PlainVpnManager getInstance(Context context) {
        PlainVpnManager current = instance;
        if (current == null) {
            synchronized (PlainVpnManager.class) {
                current = instance;
                if (current == null) {
                    current = new PlainVpnManager(context.getApplicationContext());
                    instance = current;
                }
            }
        }
        return current;
    }

    static boolean isProtectedNetworkBlocked() {
        PlainVpnManager current = instance;
        return current != null
                && current.store.hasConfig()
                && current.store.autoConnectForTorBox()
                && current.store.protectOnDrop()
                && !current.allowUnprotectedForSession
                && current.status != Status.CONNECTED;
    }

    static void requireProtectedNetwork() throws IOException {
        if (isProtectedNetworkBlocked()) {
            throw new IOException(
                    "PlainPlayer's private VPN is not connected. Reconnect it in Settings.");
        }
    }

    private final Context context;
    private final VpnConfigStore store;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final CopyOnWriteArrayList<Listener> listeners = new CopyOnWriteArrayList<>();
    private final Tunnel tunnel = new Tunnel() {
        @Override
        public String getName() {
            return "PlainPlayer";
        }

        @Override
        public void onStateChange(State newState) {
            update(newState == State.UP ? Status.CONNECTED
                    : store.hasConfig() ? Status.DISCONNECTED : Status.UNCONFIGURED,
                    newState == State.UP ? "Private VPN connected" : "Private VPN disconnected");
        }
    };

    private volatile Status status;
    private volatile String detail;
    private volatile boolean allowUnprotectedForSession;
    private GoBackend backend;

    private PlainVpnManager(Context context) {
        this.context = context;
        store = new VpnConfigStore(context);
        status = store.hasConfig() ? Status.DISCONNECTED : Status.UNCONFIGURED;
        detail = store.hasConfig() ? "Ready to connect" : "No WireGuard configuration";
    }

    Status status() {
        return status;
    }

    String detail() {
        return detail;
    }

    boolean isConnected() {
        return status == Status.CONNECTED;
    }

    void addListener(Listener listener) {
        if (listener != null) {
            listeners.addIfAbsent(listener);
            listener.onVpnStatusChanged(status, detail);
        }
    }

    void removeListener(Listener listener) {
        listeners.remove(listener);
    }

    void connect() {
        if (!store.hasConfig()) {
            update(Status.UNCONFIGURED, "Import a WireGuard configuration first");
            return;
        }
        if (status == Status.CONNECTED || status == Status.CONNECTING) {
            return;
        }
        update(Status.CONNECTING, "Starting the private VPN…");
        executor.execute(() -> connectInternal(false));
    }

    void allowUnprotectedForSession() {
        allowUnprotectedForSession = true;
    }

    void reconnect() {
        if (!store.hasConfig()) {
            update(Status.UNCONFIGURED, "Import a WireGuard configuration first");
            return;
        }
        update(Status.CONNECTING, "Restarting the PlainPlayer-only VPN…");
        executor.execute(() -> connectInternal(true));
    }

    void disconnect() {
        if (status == Status.UNCONFIGURED || status == Status.DISCONNECTED
                || status == Status.DISCONNECTING) {
            return;
        }
        update(Status.DISCONNECTING, "Stopping the private VPN…");
        executor.execute(() -> {
            try {
                if (backend != null) {
                    backend.setState(tunnel, Tunnel.State.DOWN, null);
                }
                update(store.hasConfig() ? Status.DISCONNECTED : Status.UNCONFIGURED,
                        "Private VPN disconnected");
            } catch (Exception error) {
                update(Status.ERROR, friendly(error));
            }
        });
    }

    void configurationRemoved() {
        if (backend != null && status == Status.CONNECTED) {
            disconnect();
        } else {
            update(Status.UNCONFIGURED, "No WireGuard configuration");
        }
    }

    void configurationSaved() {
        if (status == Status.CONNECTED) {
            reconnect();
        } else {
            update(Status.DISCONNECTED, "WireGuard configuration ready");
        }
    }

    private void connectInternal(boolean restart) {
        try {
            if (backend == null) {
                backend = new GoBackend(context);
            }
            if (restart && backend.getState(tunnel) == Tunnel.State.UP) {
                backend.setState(tunnel, Tunnel.State.DOWN, null);
            }
            String raw = store.loadConfig();
            if (raw == null) {
                update(Status.UNCONFIGURED, "Import a WireGuard configuration first");
                return;
            }
            Config config = WireGuardConfigPolicy.parse(
                    raw, context.getPackageName());
            Tunnel.State result = backend.setState(tunnel, Tunnel.State.UP, config);
            if (result == Tunnel.State.UP) {
                allowUnprotectedForSession = false;
            }
            update(result == Tunnel.State.UP ? Status.CONNECTED : Status.ERROR,
                    result == Tunnel.State.UP
                            ? "Private VPN connected" : "The VPN did not connect");
        } catch (Exception | LinkageError error) {
            update(Status.ERROR, friendly(error));
        }
    }

    private void update(Status newStatus, String newDetail) {
        status = newStatus;
        detail = newDetail == null || newDetail.trim().isEmpty()
                ? statusLabel(newStatus) : newDetail;
        mainHandler.post(() -> {
            for (Listener listener : listeners) {
                listener.onVpnStatusChanged(status, detail);
            }
        });
    }

    private static String friendly(Throwable error) {
        String message = error == null ? null : error.getMessage();
        if (message == null || message.trim().isEmpty()) {
            return "The private VPN could not connect. Check the imported configuration.";
        }
        if (message.toLowerCase(java.util.Locale.ROOT).contains("not authorized")) {
            return "Android has not authorised PlainPlayer to create a VPN.";
        }
        return message;
    }

    private static String statusLabel(Status status) {
        switch (status) {
            case CONNECTED:
                return "Private VPN connected";
            case CONNECTING:
                return "Connecting private VPN…";
            case DISCONNECTING:
                return "Disconnecting private VPN…";
            case DISCONNECTED:
                return "Private VPN disconnected";
            case ERROR:
                return "Private VPN error";
            default:
                return "No WireGuard configuration";
        }
    }
}
