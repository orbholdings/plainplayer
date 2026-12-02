package com.plainplayer.app;

import java.net.URI;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/** Only a validated video ID crosses the boundary into the embedded player. */
final class OnlineVideoLink {
    static final String TUBEHAUS_PACKAGE = "io.github.biolend83.tubehaus";
    private static final Pattern ID = Pattern.compile("[A-Za-z0-9_-]{11}");
    private static final Set<String> HOSTS = Set.of(
            "youtube.com", "www.youtube.com", "m.youtube.com", "music.youtube.com");

    private OnlineVideoLink() {}

    static boolean validId(String id) {
        return id != null && ID.matcher(id).matches();
    }

    static String extractId(String input) {
        if (input == null || input.length() > 4096) return null;
        try {
            URI uri = new URI(input.trim());
            if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null
                    || uri.getRawUserInfo() != null || uri.getPort() != -1) return null;
            String host = uri.getHost().toLowerCase(Locale.ROOT);
            String path = uri.getRawPath();
            String id = null;
            if ("youtu.be".equals(host) && path.matches("/[A-Za-z0-9_-]{11}/?")) {
                id = path.substring(1, 12);
            } else if (HOSTS.contains(host)) {
                if ("/watch".equals(path) && uri.getRawQuery() != null) {
                    for (String parameter : uri.getRawQuery().split("&")) {
                        if (parameter.startsWith("v=")) {
                            if (id != null) return null;
                            id = parameter.substring(2);
                        }
                    }
                } else if (path.matches("/(shorts|live|embed)/[A-Za-z0-9_-]{11}/?")) {
                    id = path.split("/")[2];
                }
            }
            return validId(id) ? id : null;
        } catch (Exception ignored) {
            return null;
        }
    }

    static java.util.List<String> importedIds(String content) {
        java.util.Set<String> found = new java.util.LinkedHashSet<>();
        if (content == null || content.length() > 512_000) return new java.util.ArrayList<>();
        for (String line : content.split("\\R")) {
            // Accept a column of IDs (including playlist CSV files) or pasted video links.
            String first = line.replace("\ufeff", "").trim().split(",", 2)[0].trim();
            if (first.length() > 1 && first.startsWith("\"") && first.endsWith("\""))
                first = first.substring(1, first.length() - 1);
            if (validId(first)) found.add(first);
            java.util.regex.Matcher links = Pattern.compile("https://[^\\s,\"<>]+").matcher(line);
            while (links.find()) {
                String id = extractId(links.group().replaceFirst("[).;\\]]+$", ""));
                if (id != null) found.add(id);
            }
            if (found.size() >= 250) break;
        }
        return new java.util.ArrayList<>(found);
    }

    static String watchUrl(String id) {
        if (!validId(id)) throw new IllegalArgumentException("Invalid video ID");
        return "https://www.youtube.com/watch?v=" + id;
    }

    static String playerHtml(String id) { return playerHtml(id, 0); }

    static String playerHtml(String id, int startSeconds) {
        if (!validId(id)) throw new IllegalArgumentException("Invalid video ID");
        return """
            <!doctype html><html lang="en"><head><meta charset="utf-8">
            <meta name="viewport" content="width=device-width,initial-scale=1">
            <meta name="referrer" content="strict-origin-when-cross-origin">
            <style>html,body{margin:0;height:100%;background:#11141a;color:#fff;font:14px sans-serif}
            #player{width:100%;height:100%;border:0}#status:empty{display:none}
            #status{position:absolute;inset:0;display:grid;place-items:center;text-align:center;padding:14px;background:#11141a}</style>
            </head><body><div id="player"></div><div id="status" role="status">Loading YouTube…</div>
            <script>
            const statusLabel = document.getElementById('status');
            const timer = setTimeout(() => {statusLabel.textContent = 'YouTube is taking a while. Try Open in YouTube below.';}, 12000);
            function onYouTubeIframeAPIReady() {
              window.plainPlayerYT = new YT.Player('player', {videoId: '__VIDEO_ID__', playerVars: {
                playsinline:1, origin:location.origin, autoplay:0, start:__START_SECONDS__
              }, events: {
                onReady: () => {clearTimeout(timer); statusLabel.textContent = '';},
                onError: () => {clearTimeout(timer); statusLabel.textContent = 'This video cannot play here. Try Open in YouTube below.';}
              }});
            }
            </script><script src="https://www.youtube.com/iframe_api" async></script></body></html>
            """.replace("__VIDEO_ID__", id).replace("__START_SECONDS__", Integer.toString(Math.max(0, startSeconds)));
    }
}
