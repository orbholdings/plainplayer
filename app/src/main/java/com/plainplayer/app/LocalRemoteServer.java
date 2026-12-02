package com.plainplayer.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.text.TextUtils;

import androidx.annotation.Nullable;
import androidx.media3.common.MediaItem;
import androidx.media3.common.Player;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Collections;
import java.util.Enumeration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Token-protected local-network web remote. It never connects to an Internet service. */
final class LocalRemoteServer {
    interface PlayerProvider {
        @Nullable
        Player getPlayer();
    }

    private static final int PORT = 8798;
    private static final String PREFS = "plainplayer_local_remote";
    private static final String KEY_TOKEN = "pairing_token";
    private static final int MAX_REQUEST_BYTES = 16 * 1024;

    private final Context context;
    private final Handler mainHandler;
    private final PlayerProvider playerProvider;
    private final String token;
    private ExecutorService executor;
    private volatile boolean running;
    private ServerSocket serverSocket;

    LocalRemoteServer(Context context, Handler mainHandler, PlayerProvider playerProvider) {
        this.context = context.getApplicationContext();
        this.mainHandler = mainHandler;
        this.playerProvider = playerProvider;
        token = pairingToken(context);
    }

    synchronized void start() {
        if (running) {
            return;
        }
        running = true;
        executor = Executors.newSingleThreadExecutor();
        executor.execute(new Runnable() {
            @Override
            public void run() {
                runServer();
            }
        });
    }

    synchronized void stop() {
        running = false;
        if (serverSocket != null) {
            try {
                serverSocket.close();
            } catch (IOException ignored) {
                // Closing is best-effort.
            }
            serverSocket = null;
        }
        if (executor != null) {
            executor.shutdownNow();
            executor = null;
        }
    }

    boolean isRunning() {
        return running && serverSocket != null && !serverSocket.isClosed();
    }

    String remoteUrl() {
        String address = localIpv4Address();
        return address == null ? null
                : "http://" + address + ':' + PORT + "/?token=" + token;
    }

    static String pairingToken(Context context) {
        SharedPreferences preferences = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String stored = preferences.getString(KEY_TOKEN, null);
        if (stored != null && stored.matches("[0-9a-f]{16}")) {
            return stored;
        }
        byte[] random = new byte[8];
        new SecureRandom().nextBytes(random);
        StringBuilder generated = new StringBuilder(16);
        for (byte value : random) {
            generated.append(String.format(java.util.Locale.ROOT, "%02x", value & 0xff));
        }
        preferences.edit().putString(KEY_TOKEN, generated.toString()).apply();
        return generated.toString();
    }

    static String localRemoteUrl(Context context) {
        String address = localIpv4Address();
        return address == null ? null
                : "http://" + address + ':' + PORT + "/?token=" + pairingToken(context);
    }

    private void runServer() {
        try {
            ServerSocket socket = new ServerSocket(PORT);
            socket.setReuseAddress(true);
            synchronized (this) {
                if (!running) {
                    socket.close();
                    return;
                }
                serverSocket = socket;
            }
            while (running) {
                try {
                    handle(socket.accept());
                } catch (SocketException error) {
                    if (running) {
                        running = false;
                    }
                } catch (IOException ignored) {
                    // A malformed or abandoned phone request does not stop the remote.
                }
            }
        } catch (IOException error) {
            running = false;
        } finally {
            synchronized (this) {
                if (serverSocket != null) {
                    try {
                        serverSocket.close();
                    } catch (IOException ignored) {
                        // Best-effort cleanup.
                    }
                    serverSocket = null;
                }
            }
        }
    }

    private void handle(Socket socket) throws IOException {
        try (Socket client = socket;
             BufferedInputStream input = new BufferedInputStream(client.getInputStream());
             BufferedOutputStream output = new BufferedOutputStream(client.getOutputStream())) {
            client.setSoTimeout(3_000);
            String requestLine = readLine(input);
            if (requestLine == null || requestLine.length() > 4096) {
                writeResponse(output, 400, "text/plain; charset=utf-8", "Bad request");
                return;
            }
            String[] request = requestLine.split(" ");
            if (request.length < 2 || !"GET".equals(request[0])) {
                writeResponse(output, 405, "text/plain; charset=utf-8", "GET only");
                return;
            }
            int consumed = requestLine.length();
            String line;
            while ((line = readLine(input)) != null && !line.isEmpty()) {
                consumed += line.length();
                if (consumed > MAX_REQUEST_BYTES) {
                    writeResponse(output, 413, "text/plain; charset=utf-8", "Request too large");
                    return;
                }
            }
            String target = request[1];
            int queryIndex = target.indexOf('?');
            String path = queryIndex < 0 ? target : target.substring(0, queryIndex);
            Map<String, String> query = queryIndex < 0
                    ? Collections.<String, String>emptyMap()
                    : parseQuery(target.substring(queryIndex + 1));
            if (!token.equals(query.get("token"))) {
                writeResponse(output, 403, "text/plain; charset=utf-8", "Pairing token required");
                return;
            }
            if ("/".equals(path)) {
                writeResponse(output, 200, "text/html; charset=utf-8", remoteHtml(token));
            } else if ("/status".equals(path)) {
                writeResponse(output, 200, "application/json; charset=utf-8", statusJson());
            } else if ("/command".equals(path)) {
                handleCommand(query);
                writeResponse(output, 200, "application/json; charset=utf-8", "{\"ok\":true}");
            } else if ("/search".equals(path)) {
                final String search = query.get("q");
                final boolean[] delivered = new boolean[1];
                mainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        delivered[0] = RemoteCommandBus.deliverSearch(search);
                    }
                });
                writeResponse(output, 200, "application/json; charset=utf-8",
                        "{\"ok\":true,\"message\":\"Search sent to PlainPlayer\"}");
            } else {
                writeResponse(output, 404, "text/plain; charset=utf-8", "Not found");
            }
        }
    }

    private void handleCommand(final Map<String, String> query) {
        final String command = query.get("name");
        final int value = parseInt(query.get("value"), 0);
        mainHandler.post(new Runnable() {
            @Override
            public void run() {
                Player player = playerProvider.getPlayer();
                if (player == null) {
                    return;
                }
                if ("playpause".equals(command)) {
                    if (player.isPlaying()) {
                        player.pause();
                    } else {
                        player.play();
                    }
                } else if ("play".equals(command)) {
                    player.play();
                } else if ("pause".equals(command)) {
                    player.pause();
                } else if ("seek".equals(command)) {
                    long duration = Math.max(0L, player.getDuration());
                    long target = Math.max(0L, player.getCurrentPosition() + value * 1000L);
                    player.seekTo(duration > 0L ? Math.min(duration, target) : target);
                } else if ("next".equals(command) && player.hasNextMediaItem()) {
                    player.seekToNextMediaItem();
                } else if ("previous".equals(command)) {
                    if (player.hasPreviousMediaItem()) {
                        player.seekToPreviousMediaItem();
                    } else {
                        player.seekTo(0L);
                    }
                }
            }
        });
    }

    private String statusJson() {
        final JSONObject object = new JSONObject();
        final Object lock = new Object();
        final boolean[] ready = new boolean[1];
        mainHandler.post(new Runnable() {
            @Override
            public void run() {
                try {
                    Player player = playerProvider.getPlayer();
                    MediaItem item = player == null ? null : player.getCurrentMediaItem();
                    CharSequence title = item == null ? null : item.mediaMetadata.title;
                    object.put("title", title == null ? "Nothing playing" : title.toString());
                    object.put("playing", player != null && player.isPlaying());
                    object.put("position", player == null ? 0L : player.getCurrentPosition());
                    object.put("duration", player == null ? 0L : player.getDuration());
                } catch (JSONException ignored) {
                    // Empty JSON remains valid.
                }
                synchronized (lock) {
                    ready[0] = true;
                    lock.notifyAll();
                }
            }
        });
        synchronized (lock) {
            if (!ready[0]) {
                try {
                    lock.wait(750L);
                } catch (InterruptedException error) {
                    Thread.currentThread().interrupt();
                }
            }
        }
        return object.toString();
    }

    private static String remoteHtml(String token) {
        return "<!doctype html><html><head><meta name=viewport content='width=device-width,initial-scale=1'>"
                + "<title>PlainPlayer Remote</title><style>body{background:#0b0f12;color:#fff;font-family:"
                + "system-ui;margin:0;padding:22px}.card{background:#151b20;padding:18px;border-radius:18px;"
                + "max-width:520px;margin:auto}h1{margin:0;color:#85f28a}#title{color:#9aa6ad;margin:8px 0 18px}"
                + ".grid{display:grid;grid-template-columns:repeat(3,1fr);gap:10px}button,input{font:inherit;"
                + "border:0;border-radius:14px;padding:15px;background:#1d252b;color:white}button{font-weight:700}"
                + ".go{background:#85f28a;color:#0b0f12}.wide{grid-column:span 3}.search{display:flex;gap:8px;"
                + "margin-top:18px}.search input{min-width:0;flex:1}</style></head><body><div class=card>"
                + "<h1>PlainPlayer</h1><div id=title>Connecting…</div><div class=grid>"
                + "<button onclick=c('previous')>Previous</button><button class=go onclick=c('playpause')>Play / Pause</button>"
                + "<button onclick=c('next')>Next</button><button onclick=c('seek',-30)>−30s</button>"
                + "<button onclick=c('seek',-10)>−10s</button><button onclick=c('seek',10)>+10s</button>"
                + "<button class=wide onclick=c('seek',30)>Forward 30 seconds</button></div>"
                + "<div class=search><input id=q placeholder='Search films and series'><button class=go onclick=s()>Search</button>"
                + "</div></div><script>const t='" + token + "';async function c(n,v=0){await fetch('/command?token='+t+'&name='+n+'&value='+v)}"
                + "async function s(){let q=document.getElementById('q').value;await fetch('/search?token='+t+'&q='+encodeURIComponent(q));}"
                + "async function u(){try{let r=await fetch('/status?token='+t);let j=await r.json();document.getElementById('title').textContent="
                + "(j.playing?'▶ ':'❚❚ ')+j.title}catch(e){document.getElementById('title').textContent='TV not reachable'}}"
                + "u();setInterval(u,1500);</script></body></html>";
    }

    private static String readLine(BufferedInputStream input) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        int value;
        while ((value = input.read()) != -1) {
            if (value == '\n') {
                break;
            }
            if (value != '\r') {
                output.write(value);
            }
            if (output.size() > 8192) {
                throw new IOException("Line too long");
            }
        }
        if (value == -1 && output.size() == 0) {
            return null;
        }
        return output.toString(StandardCharsets.UTF_8.name());
    }

    private static void writeResponse(
            OutputStream output,
            int status,
            String contentType,
            String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        String reason = status == 200 ? "OK" : status == 403 ? "Forbidden"
                : status == 404 ? "Not Found" : "Error";
        String headers = "HTTP/1.1 " + status + ' ' + reason + "\r\n"
                + "Content-Type: " + contentType + "\r\n"
                + "Content-Length: " + bytes.length + "\r\n"
                + "Cache-Control: no-store\r\nConnection: close\r\n\r\n";
        output.write(headers.getBytes(StandardCharsets.US_ASCII));
        output.write(bytes);
        output.flush();
    }

    private static Map<String, String> parseQuery(String query) {
        Map<String, String> values = new LinkedHashMap<>();
        for (String part : query.split("&")) {
            int equals = part.indexOf('=');
            String key = equals < 0 ? part : part.substring(0, equals);
            String value = equals < 0 ? "" : part.substring(equals + 1);
            try {
                values.put(
                        URLDecoder.decode(key, "UTF-8"),
                        URLDecoder.decode(value, "UTF-8"));
            } catch (Exception ignored) {
                // Invalid pairs are simply ignored.
            }
        }
        return values;
    }

    private static int parseInt(String value, int fallback) {
        try {
            return Integer.parseInt(value);
        } catch (Exception ignored) {
            return fallback;
        }
    }

    private static String localIpv4Address() {
        try {
            Enumeration<NetworkInterface> interfaces = NetworkInterface.getNetworkInterfaces();
            if (interfaces == null) {
                return null;
            }
            for (NetworkInterface network : Collections.list(interfaces)) {
                if (!network.isUp() || network.isLoopback()) {
                    continue;
                }
                for (InetAddress address : Collections.list(network.getInetAddresses())) {
                    if (address instanceof Inet4Address
                            && !address.isLoopbackAddress()
                            && address.isSiteLocalAddress()) {
                        return address.getHostAddress();
                    }
                }
            }
        } catch (SocketException ignored) {
            return null;
        }
        return null;
    }
}
