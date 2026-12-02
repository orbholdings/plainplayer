package com.plainplayer.app;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Converts TorBox release/file names into a compact title-first media catalog. */
final class LibraryCatalog {
    private static final Pattern YEAR_PATTERN = Pattern.compile("(?<![0-9])(19[0-9]{2}|20[0-9]{2})(?![0-9])");
    private static final Pattern EPISODE_PATTERN = Pattern.compile(
            "(?i)(?:\\bS([0-9]{1,3})[ ._-]*E([0-9]{1,4})\\b"
                    + "|\\b([0-9]{1,3})x([0-9]{1,4})\\b)");
    private static final Pattern SEASON_PATTERN = Pattern.compile(
            "(?i)\\b(?:season[ ._-]*[0-9]{1,3}|S[0-9]{1,3})(?:\\b|[ ._-])");
    private static final Pattern TECH_PATTERN = Pattern.compile(
            "(?i)\\b(?:360p|480p|576p|720p|1080[pi]?|1440p|2160p|4320p|4k|8k|uhd|hdr10?"
                    + "|dolby[ ._-]*vision|dv|bluray|blu[ ._-]*ray|bdrip|brrip|web[ ._-]*dl"
                    + "|webrip|webcap|hdtv|pdtv|dvdrip|remux|camrip|telesync|proper|repack"
                    + "|xvid|x26[45]|h[ ._-]*26[45]|hevc|av1|mpeg[24]?|aac(?:[ ._-]*[257]\\.?1)?"
                    + "|ac3|eac3|ddp?|dts(?:[ ._-]*hd)?|atmos|flac|opus|10bit|8bit|multi"
                    + "|dual[ ._-]*audio|extended|unrated|complete)\\b");
    private static final Pattern TRAILING_RELEASE_PATTERN = Pattern.compile(
            "(?i)(?:\\s+(?:readnfo|internal|limited|remastered)|-[a-z0-9]{2,18})+$");

    static final class TitleGroup {
        final String key;
        final String searchTitle;
        final String year;
        final boolean series;
        final List<TorBoxClient.MediaFile> files = new ArrayList<>();
        boolean audioOnly;
        TorBoxClient.DiscoveryTitle metadata;

        TitleGroup(String key, String searchTitle, String year, boolean series, boolean audioOnly) {
            this.key = key;
            this.searchTitle = searchTitle;
            this.year = year;
            this.series = series;
            this.audioOnly = audioOnly;
        }

        String displayTitle() {
            return metadata == null ? searchTitle : metadata.title;
        }

        String displayYear() {
            return metadata != null && metadata.year != null ? metadata.year : year;
        }

        String posterUrl() {
            return metadata == null ? null : metadata.posterUrl;
        }

        String description() {
            return metadata == null ? null : metadata.description;
        }

        String typeLabel() {
            if (audioOnly) {
                return files.size() == 1 ? "AUDIO" : "AUDIO COLLECTION";
            }
            return series ? "SERIES" : "MOVIE";
        }
    }

    static final class EpisodeNumber {
        final int season;
        final int episode;

        EpisodeNumber(int season, int episode) {
            this.season = season;
            this.episode = episode;
        }
    }

    private static final class Descriptor {
        final String title;
        final String year;
        final boolean series;
        final boolean audio;

        Descriptor(String title, String year, boolean series, boolean audio) {
            this.title = title;
            this.year = year;
            this.series = series;
            this.audio = audio;
        }
    }

    private LibraryCatalog() {
    }

    static List<TitleGroup> group(List<TorBoxClient.MediaFile> mediaFiles) {
        Map<String, TitleGroup> groups = new LinkedHashMap<>();
        for (TorBoxClient.MediaFile file : mediaFiles) {
            Descriptor descriptor = describe(file);
            String normalizedTitle = normalizeKey(descriptor.title);
            // A season pack often carries that season's release year rather than the show's
            // premiere year. Including it in a series key split one programme into several
            // posters (for example, later Clarkson's Farm seasons). Series are therefore
            // grouped by their normalized programme title; movie years remain significant.
            String groupingYear = descriptor.series ? "" : descriptor.year == null
                    ? "" : descriptor.year;
            String key = (descriptor.audio ? "audio:" : descriptor.series ? "series:" : "movie:")
                    + normalizedTitle + ":" + groupingYear;
            TitleGroup group = groups.get(key);
            if (group == null) {
                group = new TitleGroup(
                        key,
                        descriptor.title,
                        descriptor.year,
                        descriptor.series,
                        descriptor.audio);
                groups.put(key, group);
            }
            group.files.add(file);
            group.audioOnly = group.audioOnly && descriptor.audio;
        }

        List<TitleGroup> result = new ArrayList<>(groups.values());
        for (TitleGroup group : result) {
            Collections.sort(group.files, new Comparator<TorBoxClient.MediaFile>() {
                @Override
                public int compare(TorBoxClient.MediaFile left, TorBoxClient.MediaFile right) {
                    long leftEpisode = episodeSortValue(left.name);
                    long rightEpisode = episodeSortValue(right.name);
                    if (leftEpisode != rightEpisode) {
                        return Long.compare(leftEpisode, rightEpisode);
                    }
                    return left.name.compareToIgnoreCase(right.name);
                }
            });
        }
        Collections.sort(result, new Comparator<TitleGroup>() {
            @Override
            public int compare(TitleGroup left, TitleGroup right) {
                return left.searchTitle.compareToIgnoreCase(right.searchTitle);
            }
        });
        return result;
    }

    static boolean matches(TitleGroup group, String query) {
        if (contains(group.searchTitle, query)
                || contains(group.displayTitle(), query)
                || contains(group.year, query)
                || contains(group.typeLabel(), query)) {
            return true;
        }
        for (TorBoxClient.MediaFile file : group.files) {
            if (contains(file.name, query)
                    || contains(file.parentName, query)
                    || contains(file.source.label, query)) {
                return true;
            }
        }
        return false;
    }

    static String episodeLabel(TorBoxClient.MediaFile file) {
        EpisodeNumber number = episodeNumber(file);
        if (number != null) {
            return String.format(
                    Locale.getDefault(),
                    "S%02d  •  E%02d",
                    number.season,
                    number.episode);
        }
        return file.mimeType != null && file.mimeType.startsWith("audio/") ? "AUDIO" : "VIDEO";
    }

    static EpisodeNumber episodeNumber(TorBoxClient.MediaFile file) {
        if (file == null) {
            return null;
        }
        EpisodeNumber number = episodeNumber(file.name);
        return number == null ? episodeNumber(file.parentName) : number;
    }

    private static EpisodeNumber episodeNumber(String value) {
        Matcher matcher = EPISODE_PATTERN.matcher(safe(value));
        if (!matcher.find()) {
            return null;
        }
        String season = matcher.group(1) != null ? matcher.group(1) : matcher.group(3);
        String episode = matcher.group(2) != null ? matcher.group(2) : matcher.group(4);
        try {
            return new EpisodeNumber(Integer.parseInt(season), Integer.parseInt(episode));
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private static Descriptor describe(TorBoxClient.MediaFile file) {
        boolean audio = file.mimeType != null && file.mimeType.startsWith("audio/");
        String combined = safe(file.parentName) + " " + safe(file.name);
        boolean series = !audio
                && (EPISODE_PATTERN.matcher(combined).find()
                || SEASON_PATTERN.matcher(combined).find());

        String raw = safe(file.parentName).trim();
        if (raw.length() < 2 || raw.equalsIgnoreCase(file.source.label)) {
            raw = safe(file.name);
        }
        raw = raw.replace('\\', '/');
        int slash = raw.lastIndexOf('/');
        if (slash >= 0 && slash < raw.length() - 1) {
            raw = raw.substring(slash + 1);
        }
        raw = raw.replaceAll("(?i)\\.(mkv|mp4|m4v|avi|mov|wmv|webm|mp3|m4a|aac|flac|ogg|opus)$", "");

        Matcher yearMatcher = YEAR_PATTERN.matcher(raw);
        String year = yearMatcher.find() ? yearMatcher.group(1) : null;
        String cleaned = raw.replace('.', ' ').replace('_', ' ');
        cleaned = cleaned.replaceAll("\\[[^]]{1,80}]", " ");

        Matcher episodeMatcher = EPISODE_PATTERN.matcher(cleaned);
        Matcher seasonMatcher = SEASON_PATTERN.matcher(cleaned);
        Matcher techMatcher = TECH_PATTERN.matcher(cleaned);
        int cut = cleaned.length();
        if (episodeMatcher.find()) {
            cut = Math.min(cut, episodeMatcher.start());
        }
        if (seasonMatcher.find()) {
            cut = Math.min(cut, seasonMatcher.start());
        }
        if (techMatcher.find()) {
            cut = Math.min(cut, techMatcher.start());
        }
        cleaned = cleaned.substring(0, cut);
        if (year != null) {
            cleaned = cleaned.replaceAll("(?<![0-9])" + year + "(?![0-9])", " ");
        }
        cleaned = cleaned.replaceAll("[(){}\\[\\]]", " ")
                .replaceAll("[-–—]+$", " ")
                .replaceAll("\\s+", " ")
                .trim();
        cleaned = TRAILING_RELEASE_PATTERN.matcher(cleaned).replaceAll("").trim();
        if (cleaned.length() < 2) {
            cleaned = raw.replace('.', ' ').replace('_', ' ')
                    .replaceAll("\\s+", " ")
                    .trim();
        }
        if (cleaned.length() > 70) {
            cleaned = cleaned.substring(0, 70).trim();
        }
        cleaned = readableCase(cleaned);
        return new Descriptor(cleaned, year, series, audio);
    }

    private static long episodeSortValue(String value) {
        Matcher matcher = EPISODE_PATTERN.matcher(value);
        if (!matcher.find()) {
            return Long.MAX_VALUE;
        }
        String season = matcher.group(1) != null ? matcher.group(1) : matcher.group(3);
        String episode = matcher.group(2) != null ? matcher.group(2) : matcher.group(4);
        try {
            return Integer.parseInt(season) * 100_000L + Integer.parseInt(episode);
        } catch (NumberFormatException ignored) {
            return Long.MAX_VALUE;
        }
    }

    private static String normalizeKey(String value) {
        return value.toLowerCase(Locale.ROOT)
                .replace("'", "")
                .replace("’", "")
                .replace('&', ' ')
                .replaceAll("[^a-z0-9]+", " ")
                .replaceAll("\\s+", " ")
                .trim();
    }

    private static String readableCase(String value) {
        boolean hasLower = !value.equals(value.toUpperCase(Locale.ROOT));
        boolean hasUpper = !value.equals(value.toLowerCase(Locale.ROOT));
        if (hasLower && hasUpper) {
            return value;
        }
        StringBuilder result = new StringBuilder(value.length());
        boolean capitalize = true;
        for (int index = 0; index < value.length(); index++) {
            char character = value.charAt(index);
            if (Character.isWhitespace(character)) {
                capitalize = true;
                result.append(character);
            } else {
                result.append(capitalize
                        ? Character.toUpperCase(character)
                        : Character.toLowerCase(character));
                capitalize = false;
            }
        }
        return result.toString();
    }

    private static boolean contains(String value, String query) {
        return value != null && value.toLowerCase(Locale.ROOT).contains(query);
    }

    private static String safe(String value) {
        return value == null ? "" : value;
    }
}
