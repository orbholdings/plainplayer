package com.plainplayer.app;

import android.content.Context;
import android.media.MediaCodecInfo;
import android.media.MediaCodecList;
import android.os.Build;
import android.view.Display;
import android.view.WindowManager;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/** Ranks torrent candidates for the current device instead of assuming the biggest is best. */
final class SourceRanker {
    private static volatile Capabilities cachedCapabilities;

    private SourceRanker() {
    }

    static List<TorBoxClient.DiscoveryResult> rank(
            Context context,
            List<TorBoxClient.DiscoveryResult> input) {
        final Capabilities capabilities = capabilities(context);
        final String profile = new PlayerPreferences(context).qualityProfile();
        List<TorBoxClient.DiscoveryResult> ranked = new ArrayList<>(input);
        Collections.sort(ranked, new Comparator<TorBoxClient.DiscoveryResult>() {
            @Override
            public int compare(
                    TorBoxClient.DiscoveryResult left,
                    TorBoxClient.DiscoveryResult right) {
                int score = Integer.compare(
                        score(right, profile, capabilities),
                        score(left, profile, capabilities));
                if (score != 0) {
                    return score;
                }
                return Integer.compare(right.seeders, left.seeders);
            }
        });
        return ranked;
    }

    static String label(Context context, TorBoxClient.DiscoveryResult result) {
        String lower = result.title == null ? "" : result.title.toLowerCase(Locale.ROOT);
        Capabilities capabilities = capabilities(context);
        if ((containsAny(lower, "av1") && !capabilities.av1)
                || (containsAny(lower, "hevc", "h265", "x265") && !capabilities.hevc)
                || (containsAny(lower, "dolby vision", "dovi", " dv ")
                && !capabilities.dolbyVision)) {
            return "MAY NOT PLAY ON THIS DEVICE";
        }
        if (containsAny(lower, "1080p", "720p", "h264", "x264", "avc")) {
            return "BEST COMPATIBILITY";
        }
        if (containsAny(lower, "2160p", "4k", "uhd")) {
            return capabilities.hdr ? "4K DEVICE MATCH" : "4K • DISPLAY MAY USE SDR";
        }
        return "COMPATIBLE SOURCE";
    }

    private static int score(
            TorBoxClient.DiscoveryResult result,
            String profile,
            Capabilities capabilities) {
        String lower = result.title == null ? "" : result.title.toLowerCase(Locale.ROOT);
        int score = Math.min(80, Math.max(0, result.seeders));
        boolean is4k = containsAny(lower, "2160p", "4k", "uhd");
        boolean is1080 = containsAny(lower, "1080p", "1080i");
        boolean is720 = containsAny(lower, "720p");
        boolean hevc = containsAny(lower, "hevc", "h265", "x265");
        boolean av1 = containsAny(lower, "av1");
        boolean dolbyVision = containsAny(lower, "dolby vision", "dovi", " dv ");
        boolean h264 = containsAny(lower, "h264", "x264", "avc");
        boolean english = containsAny(lower, "english", " eng ", ".eng.", " en ");

        if (PlayerPreferences.QUALITY_BEST.equals(profile)) {
            score += is4k ? 110 : is1080 ? 75 : is720 ? 35 : 0;
        } else if (PlayerPreferences.QUALITY_BALANCED.equals(profile)) {
            score += is1080 ? 100 : is4k ? 55 : is720 ? 50 : 0;
        } else {
            score += is1080 ? 120 : is720 ? 80 : is4k ? 5 : 20;
            score += h264 ? 45 : 0;
        }
        if (english) {
            score += 25;
        }
        if (hevc && !capabilities.hevc) {
            score -= 300;
        }
        if (av1 && !capabilities.av1) {
            score -= 350;
        }
        if (dolbyVision && !capabilities.dolbyVision) {
            score -= 260;
        }
        if (result.sizeBytes > 0L) {
            long gib = result.sizeBytes / (1024L * 1024L * 1024L);
            if (PlayerPreferences.QUALITY_COMPATIBLE.equals(profile) && gib > 12L) {
                score -= (int) Math.min(180L, (gib - 12L) * 12L);
            } else if (PlayerPreferences.QUALITY_BALANCED.equals(profile) && gib > 25L) {
                score -= (int) Math.min(120L, (gib - 25L) * 6L);
            }
        }
        return score;
    }

    private static boolean containsAny(String value, String... needles) {
        for (String needle : needles) {
            if (value.contains(needle)) {
                return true;
            }
        }
        return false;
    }

    private static Capabilities capabilities(Context context) {
        Capabilities value = cachedCapabilities;
        if (value != null) {
            return value;
        }
        synchronized (SourceRanker.class) {
            if (cachedCapabilities == null) {
                cachedCapabilities = new Capabilities(context.getApplicationContext());
            }
            return cachedCapabilities;
        }
    }

    private static final class Capabilities {
        final boolean hevc;
        final boolean av1;
        final boolean dolbyVision;
        final boolean hdr;

        Capabilities(Context context) {
            hevc = hasDecoder("video/hevc");
            av1 = hasDecoder("video/av01");
            dolbyVision = hasDecoder("video/dolby-vision");
            hdr = hasHdrDisplay(context);
        }

        private static boolean hasDecoder(String mime) {
            try {
                MediaCodecInfo[] codecs = new MediaCodecList(
                        MediaCodecList.ALL_CODECS).getCodecInfos();
                for (MediaCodecInfo codec : codecs) {
                    if (codec.isEncoder()) {
                        continue;
                    }
                    for (String type : codec.getSupportedTypes()) {
                        if (mime.equalsIgnoreCase(type)) {
                            return true;
                        }
                    }
                }
            } catch (RuntimeException ignored) {
                // A conservative rank is used on devices with a broken codec registry.
            }
            return false;
        }

        private static boolean hasHdrDisplay(Context context) {
            if (Build.VERSION.SDK_INT < 24) {
                return false;
            }
            try {
                WindowManager windowManager = (WindowManager)
                        context.getSystemService(Context.WINDOW_SERVICE);
                Display display = windowManager == null ? null : windowManager.getDefaultDisplay();
                return display != null
                        && display.getHdrCapabilities().getSupportedHdrTypes().length > 0;
            } catch (RuntimeException ignored) {
                return false;
            }
        }
    }
}
