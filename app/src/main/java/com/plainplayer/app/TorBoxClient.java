package com.plainplayer.app;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLConnection;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Small Android-native client for the TorBox v1 media endpoints used by PlainPlayer. */
final class TorBoxClient {
    static final String API_DOCS_URL = "https://api-docs.torbox.app/";
    static final String TYPESCRIPT_SDK_URL =
            "https://github.com/TorBox-App/torbox-sdk-js";
    static final String PYTHON_SDK_URL =
            "https://github.com/TorBox-App/torbox-sdk-py";
    static final String CINEMETA_URL = "https://v3-cinemeta.strem.io/manifest.json";
    static final String TORRENTIO_LITE_URL =
            "https://torrentio.strem.fun/lite/manifest.json";

    private static final String API_BASE = "https://api.torbox.app/v1/api/";
    private static final String CINEMETA_BASE = "https://v3-cinemeta.strem.io/";
    private static final String TORRENTIO_LITE_BASE = "https://torrentio.strem.fun/lite/";
    private static final String USER_AGENT = "PlainPlayer/3.2.10 Android";
    private static final int CONNECT_TIMEOUT_MS = 15_000;
    private static final int READ_TIMEOUT_MS = 30_000;
    private static final int PUBLIC_CONNECT_TIMEOUT_MS = 8_000;
    private static final int PUBLIC_READ_TIMEOUT_MS = 20_000;
    private static final int SMART_LOOKUP_TIMEOUT_MS = 22_000;
    private static final int SMART_BROADEN_THRESHOLD = 30;
    private static final int SMART_DETAIL_LIMIT = 8;
    private static final int MAX_RESPONSE_BYTES = 8 * 1024 * 1024;
    private static final int LIBRARY_PAGE_SIZE = 1000;
    private static final Pattern IMDB_PATTERN = Pattern.compile("(?i)(tt[0-9]{5,12})");
    private static final Pattern SEEDERS_PATTERN = Pattern.compile(
            "(?i)(?:\\uD83D\\uDC64|seed(?:er)?s?\\s*[:=]?)[^0-9]{0,6}([0-9][0-9,]*)");

    interface CatalogueTransport {
        JSONObject get(String endpoint) throws IOException, ApiException;
    }

    private final CatalogueTransport catalogue;

    TorBoxClient() {
        this(endpoint -> requestPublicObject(endpoint, "Cinemeta"));
    }

    TorBoxClient(CatalogueTransport catalogue) {
        this.catalogue = catalogue;
    }

    enum Source {
        TORRENTS("Torrents", "torrents", "torrent_id"),
        USENET("Usenet", "usenet", "usenet_id"),
        WEB_DOWNLOADS("Web downloads", "webdl", "web_id");

        final String label;
        final String route;
        final String parentIdParameter;

        Source(String label, String route, String parentIdParameter) {
            this.label = label;
            this.route = route;
            this.parentIdParameter = parentIdParameter;
        }
    }

    static final class MediaFile {
        final Source source;
        final String parentId;
        final String fileId;
        final String parentName;
        final String name;
        final String mimeType;
        final long sizeBytes;

        MediaFile(
                Source source,
                String parentId,
                String fileId,
                String parentName,
                String name,
                String mimeType,
                long sizeBytes) {
            this.source = source;
            this.parentId = parentId;
            this.fileId = fileId;
            this.parentName = parentName;
            this.name = name;
            this.mimeType = mimeType;
            this.sizeBytes = sizeBytes;
        }
    }

    static final class DiscoveryTitle {
        final String imdbId;
        final String mediaType;
        final String title;
        final String year;
        final String description;
        final String posterUrl;
        final String backgroundUrl;
        final String smartReason;

        DiscoveryTitle(
                String imdbId,
                String mediaType,
                String title,
                String year,
                String description,
                String posterUrl,
                String backgroundUrl) {
            this(imdbId, mediaType, title, year, description, posterUrl, backgroundUrl, null);
        }

        DiscoveryTitle(
                String imdbId,
                String mediaType,
                String title,
                String year,
                String description,
                String posterUrl,
                String backgroundUrl,
                String smartReason) {
            this.imdbId = imdbId;
            this.mediaType = mediaType;
            this.title = title;
            this.year = year;
            this.description = description;
            this.posterUrl = posterUrl;
            this.backgroundUrl = backgroundUrl;
            this.smartReason = smartReason;
        }

        boolean isSeries() {
            return "series".equals(mediaType);
        }

        String typeLabel() {
            return isSeries() ? "SERIES" : "MOVIE";
        }

        DiscoveryTitle withSmartReason(String reason) {
            return new DiscoveryTitle(
                    imdbId,
                    mediaType,
                    title,
                    year,
                    description,
                    posterUrl,
                    backgroundUrl,
                    reason);
        }
    }

    private static final class SmartCandidate {
        final DiscoveryTitle summary;
        final LinkedHashSet<String> impliedGenres = new LinkedHashSet<>();
        TitleDetails details;
        int score;

        SmartCandidate(DiscoveryTitle summary) {
            this.summary = summary;
        }
    }

    private static final class SmartLookup {
        final int queryIndex;
        final String query;
        final List<DiscoveryTitle> matches;

        SmartLookup(int queryIndex, String query, List<DiscoveryTitle> matches) {
            this.queryIndex = queryIndex;
            this.query = query;
            this.matches = matches;
        }
    }

    static final class EpisodeMetadata {
        final String id;
        final int season;
        final int episode;
        final String title;
        final String overview;
        final String thumbnailUrl;
        final String released;

        EpisodeMetadata(
                String id,
                int season,
                int episode,
                String title,
                String overview,
                String thumbnailUrl,
                String released) {
            this.id = id;
            this.season = season;
            this.episode = episode;
            this.title = title;
            this.overview = overview;
            this.thumbnailUrl = thumbnailUrl;
            this.released = released;
        }
    }

    static final class TitleDetails {
        final DiscoveryTitle title;
        final String logoUrl;
        final String runtime;
        final String imdbRating;
        final List<String> genres;
        final List<String> cast;
        final List<EpisodeMetadata> episodes;

        TitleDetails(
                DiscoveryTitle title,
                String logoUrl,
                String runtime,
                String imdbRating,
                List<String> genres,
                List<String> cast,
                List<EpisodeMetadata> episodes) {
            this.title = title;
            this.logoUrl = logoUrl;
            this.runtime = runtime;
            this.imdbRating = imdbRating;
            this.genres = Collections.unmodifiableList(new ArrayList<>(genres));
            this.cast = Collections.unmodifiableList(new ArrayList<>(cast));
            this.episodes = Collections.unmodifiableList(new ArrayList<>(episodes));
        }
    }

    static final class DiscoveryResult {
        final String title;
        final String magnet;
        final String infoHash;
        final long sizeBytes;
        final int seeders;
        final String sourceLabel;
        boolean added;
        boolean preparing;
        AddedTorrent addedTorrent;
        MediaFile readyFile;

        DiscoveryResult(
                String title,
                String magnet,
                String infoHash,
                long sizeBytes,
                int seeders,
                String sourceLabel) {
            this.title = title;
            this.magnet = magnet;
            this.infoHash = infoHash;
            this.sizeBytes = sizeBytes;
            this.seeders = seeders;
            this.sourceLabel = sourceLabel;
        }
    }

    static final class AddedTorrent {
        final String torrentId;
        final String hash;
        final boolean queued;

        AddedTorrent(String torrentId, String hash, boolean queued) {
            this.torrentId = torrentId;
            this.hash = hash;
            this.queued = queued;
        }
    }

    static final class TorrentStatus {
        final boolean found;
        final boolean ready;
        final String state;
        final List<MediaFile> files;

        TorrentStatus(boolean found, boolean ready, String state, List<MediaFile> files) {
            this.found = found;
            this.ready = ready;
            this.state = state;
            this.files = Collections.unmodifiableList(new ArrayList<>(files));
        }
    }

    static final class ApiException extends Exception {
        ApiException(String message) {
            super(message);
        }
    }

    List<MediaFile> fetchMediaFiles(String token, Source source)
            throws IOException, ApiException {
        requireToken(token);
        List<MediaFile> files = new ArrayList<>();
        Set<String> seenJobIds = new HashSet<>();
        int offset = 0;
        while (true) {
            HttpResult result = request(
                    API_BASE + source.route + "/mylist?offset=" + offset
                            + "&limit=" + LIBRARY_PAGE_SIZE,
                    token,
                    true,
                    true);
            JSONObject response = parseObject(result.body);
            requireSuccess(response, result.statusCode);

            Object data = response.opt("data");
            JSONArray jobs = new JSONArray();
            if (data instanceof JSONArray) {
                jobs = (JSONArray) data;
            } else if (data instanceof JSONObject) {
                jobs.put(data);
            } else if (data == null || data == JSONObject.NULL) {
                break;
            } else {
                throw new ApiException("TorBox returned an unexpected library format.");
            }

            int newJobCount = 0;
            for (int jobIndex = 0; jobIndex < jobs.length(); jobIndex++) {
                JSONObject job = jobs.optJSONObject(jobIndex);
                if (job == null) {
                    continue;
                }

                String parentId = numberString(first(job, "id"));
                if (parentId == null || !seenJobIds.add(parentId)) {
                    continue;
                }
                newJobCount++;
                if (!isAvailable(job)) {
                    continue;
                }

                String parentName = text(job, "name", "short_name", "shortName");
                if (parentName == null) {
                    parentName = source.label;
                }

                JSONArray jobFiles = array(job, "files");
                if (jobFiles == null) {
                    continue;
                }
                for (int fileIndex = 0; fileIndex < jobFiles.length(); fileIndex++) {
                    JSONObject file = jobFiles.optJSONObject(fileIndex);
                    if (file == null) {
                        continue;
                    }
                    String fileId = numberString(first(file, "id"));
                    String name = text(file, "name", "short_name", "shortName");
                    if (fileId == null || name == null || name.trim().isEmpty()) {
                        continue;
                    }

                    String mime = text(file, "mimetype", "mime_type", "mimeType");
                    if (mime == null || mime.trim().isEmpty()) {
                        mime = URLConnection.guessContentTypeFromName(name);
                    }
                    if (!isPlayableMedia(name, mime)) {
                        continue;
                    }
                    if (mime == null || mime.trim().isEmpty()) {
                        mime = guessMediaMime(name);
                    }

                    files.add(new MediaFile(
                            source,
                            parentId,
                            fileId,
                            parentName,
                            name,
                            mime,
                            longValue(first(file, "size"))));
                }
            }

            if (jobs.length() < LIBRARY_PAGE_SIZE || newJobCount == 0) {
                break;
            }
            offset += jobs.length();
        }

        Collections.sort(files, new Comparator<MediaFile>() {
            @Override
            public int compare(MediaFile left, MediaFile right) {
                int parent = left.parentName.compareToIgnoreCase(right.parentName);
                return parent != 0 ? parent : left.name.compareToIgnoreCase(right.name);
            }
        });
        return files;
    }

    String requestDownloadUrl(String token, MediaFile mediaFile)
            throws IOException, ApiException {
        requireToken(token);
        String endpoint = API_BASE + mediaFile.source.route + "/requestdl"
                + "?token=" + encode(token)
                + "&" + mediaFile.source.parentIdParameter + "=" + encode(mediaFile.parentId)
                + "&file_id=" + encode(mediaFile.fileId)
                + "&redirect=false";

        HttpResult result = request(endpoint, token, false, false);
        String location = result.location;
        if (location != null && !location.trim().isEmpty()) {
            return requireHttpsUrl(location);
        }

        String trimmed = result.body == null ? "" : result.body.trim();
        if (trimmed.startsWith("https://")) {
            return requireHttpsUrl(trimmed);
        }

        JSONObject response = parseObject(trimmed);
        requireSuccess(response, result.statusCode);
        String url = extractUrl(response.opt("data"));
        if (url == null) {
            url = extractUrl(response);
        }
        if (url == null) {
            throw new ApiException("TorBox did not return a playable download link.");
        }
        return requireHttpsUrl(url);
    }

    List<DiscoveryTitle> searchTitles(String query) throws ApiException {
        String cleanedQuery = query == null ? "" : query.trim();
        if (cleanedQuery.length() < 2) {
            throw new ApiException("Enter at least two characters to search titles.");
        }
        if (cleanedQuery.length() > 180) {
            throw new ApiException("That search is too long.");
        }
        String lowered = cleanedQuery.toLowerCase(Locale.ROOT);
        if (lowered.contains("themoviedb.org") || lowered.startsWith("tmdb:")) {
            throw new ApiException(
                    "TMDB IDs need a TMDB-to-IMDb mapping key. Search by title or paste an IMDb tt ID.");
        }

        Matcher imdbMatcher = IMDB_PATTERN.matcher(cleanedQuery);
        if (imdbMatcher.find()) {
            String imdbId = imdbMatcher.group(1).toLowerCase(Locale.ROOT);
            List<DiscoveryTitle> direct = new ArrayList<>();
            direct.add(new DiscoveryTitle(imdbId, "movie", imdbId, null,
                    "Direct IMDb match. Choose Movie if this title is a film.", null, null));
            direct.add(new DiscoveryTitle(imdbId, "series", imdbId, null,
                    "Direct IMDb match. Choose Series to select a season and episode.",
                    null,
                    null));
            return direct;
        }

        List<DiscoveryTitle> titles = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        ApiException firstFailure = null;
        int successfulRequests = 0;
        for (String mediaType : new String[]{"series", "movie"}) {
            try {
                String endpoint = CINEMETA_BASE + "catalog/" + mediaType
                        + "/top/search=" + encodePath(cleanedQuery) + ".json";
                JSONObject response = catalogue.get(endpoint);
                successfulRequests++;
                JSONArray metas = array(response, "metas");
                if (metas != null) {
                    appendDiscoveryTitles(titles, seen, metas, mediaType);
                }
            } catch (ApiException error) {
                if (firstFailure == null) {
                    firstFailure = error;
                }
            } catch (IOException error) {
                if (firstFailure == null) {
                    firstFailure = providerNetworkError("Cinemeta", error);
                }
            }
        }
        if (successfulRequests == 0 && firstFailure != null) {
            throw firstFailure;
        }
        return titles;
    }

    List<DiscoveryTitle> fetchTopTitles(String mediaType) throws ApiException {
        String type = "series".equals(mediaType) ? "series" : "movie";
        try {
            JSONObject response = catalogue.get(
                    CINEMETA_BASE + "catalog/" + type + "/top.json");
            List<DiscoveryTitle> titles = new ArrayList<>();
            JSONArray metas = array(response, "metas");
            if (metas != null) {
                appendDiscoveryTitles(titles, new HashSet<String>(), metas, type);
            }
            return titles;
        } catch (IOException error) {
            throw providerNetworkError("Cinemeta", error);
        }
    }

    List<DiscoveryTitle> browseTitles(String mediaType, String genre, int year) throws ApiException {
        String type = "series".equals(mediaType) ? "series" : "movie";
        String endpoint = CINEMETA_BASE + "catalog/" + type + "/top";
        if (genre != null) endpoint += "/genre=" + encodePath(genre);
        endpoint += ".json";
        try {
            JSONObject response = catalogue.get(endpoint);
            List<DiscoveryTitle> titles = new ArrayList<>();
            JSONArray metas = array(response, "metas");
            if (metas != null) appendDiscoveryTitles(titles, new HashSet<String>(), metas, type);
            List<DiscoveryTitle> selected = new ArrayList<>();
            for (DiscoveryTitle title : titles) {
                if (year > 0 && (title.year == null || !title.year.startsWith(Integer.toString(year)))) continue;
                selected.add(title);
                if (selected.size() >= 24) break;
            }
            return selected;
        } catch (IOException error) { throw providerNetworkError("Cinemeta", error); }
    }

    /**
     * Resolves a natural-language plan against real Cinemeta catalogue data. The optional AI
     * provider is only an interpreter: every item returned here has been independently resolved
     * to an IMDb-backed Cinemeta title.
     */
    List<DiscoveryTitle> smartSearchTitles(SmartSearch.Plan requestedPlan) throws ApiException {
        if (requestedPlan == null || requestedPlan.originalQuery.trim().length() < 2) {
            throw new ApiException("Enter at least two characters to search titles.");
        }
        // A plain title is already an exact catalogue query. Never let an optional AI reply
        // replace Cinemeta's complete match list with one guessed edition or remake.
        if (requestedPlan.directTitleSearch) {
            return searchTitles(requestedPlan.originalQuery);
        }

        SmartSearch.Plan plan = requestedPlan.copy();
        // Cross-title cast clues need semantic interpretation. Cinemeta exposes partial
        // casts, so their absence cannot safely prove or disprove a candidate. Keep this
        // fallback explicit instead of presenting popular titles as verified matches.
        if (!plan.onlineEnhanced && plan.castFromTitle != null) {
            return new ArrayList<>();
        }
        LinkedHashMap<String, SmartCandidate> candidates = new LinkedHashMap<>();
        ApiException firstFailure = null;
        int successfulRequests = 0;
        String similarTitleKey = null;

        if (plan.similarTo != null) {
            try {
                DiscoveryTitle similar = findBestTitle(
                        plan.similarTo,
                        "series".equals(plan.mediaType),
                        null);
                successfulRequests++;
                if (similar != null) {
                    similarTitleKey = smartKey(similar);
                    try {
                        TitleDetails details = fetchTitleDetails(similar);
                        if (plan.genres.isEmpty()) {
                            for (String genre : details.genres) {
                                String canonical = SmartSearch.canonicalGenre(genre);
                                if (canonical != null) {
                                    plan.genres.add(canonical);
                                }
                                if (plan.genres.size() >= 3) {
                                    break;
                                }
                            }
                        }
                    } catch (ApiException ignored) {
                        // Title recommendations still work if the seed's extended metadata fails.
                    }
                }
            } catch (ApiException error) {
                firstFailure = error;
            }
        }

        if (!plan.titleQueries.isEmpty()) {
            try {
                successfulRequests += resolveSmartTitleQueries(plan, candidates);
            } catch (ApiException error) {
                if (firstFailure == null) {
                    firstFailure = error;
                }
            }
        }

        List<String> topicQueries = SmartSearch.catalogueQueries(plan);
        if (!topicQueries.isEmpty()) {
            try {
                successfulRequests += resolveSmartQueries(plan, topicQueries, true, candidates);
            } catch (ApiException error) {
                if (firstFailure == null) {
                    firstFailure = error;
                }
            }
        }

        boolean broadenRecommendations = SmartSearch.shouldBroadenRecommendations(plan);
        List<String> supplementalQueries = new ArrayList<>();
        if (broadenRecommendations && candidates.size() < SMART_BROADEN_THRESHOLD) {
            Set<String> existingQueries = new HashSet<>();
            for (String query : plan.titleQueries) {
                existingQueries.add(SmartSearch.normalize(query));
            }
            for (String query : topicQueries) {
                existingQueries.add(SmartSearch.normalize(query));
            }
            for (String query : SmartSearch.supplementalCatalogueQueries(plan)) {
                if (existingQueries.add(SmartSearch.normalize(query))) {
                    supplementalQueries.add(query);
                }
            }
            if (!supplementalQueries.isEmpty()) {
                try {
                    successfulRequests += resolveSmartQueries(
                            plan, supplementalQueries, true, candidates);
                } catch (ApiException error) {
                    if (firstFailure == null) {
                        firstFailure = error;
                    }
                }
            }
        }

        List<String> catalogueGenres = new ArrayList<>(plan.genres);
        if (catalogueGenres.size() > 3) {
            catalogueGenres = catalogueGenres.subList(0, 3);
        }
        boolean resolvedAiPicks = plan.onlineEnhanced && !candidates.isEmpty()
                && !broadenRecommendations;
        boolean browseTop = catalogueGenres.isEmpty()
                && ((candidates.isEmpty() && topicQueries.isEmpty()
                        && plan.titleQueries.isEmpty())
                        || (broadenRecommendations && supplementalQueries.isEmpty()));
        List<String> mediaTypes = new ArrayList<>();
        if (plan.mediaType != null) {
            mediaTypes.add(plan.mediaType);
        } else {
            mediaTypes.add("series");
            mediaTypes.add("movie");
        }
        for (String mediaType : resolvedAiPicks
                ? Collections.<String>emptyList() : mediaTypes) {
            if (browseTop) {
                try {
                    appendSmartCatalogue(candidates, mediaType, null);
                    successfulRequests++;
                } catch (ApiException error) {
                    if (firstFailure == null) {
                        firstFailure = error;
                    }
                }
            } else {
                for (String genre : catalogueGenres) {
                    try {
                        appendSmartCatalogue(candidates, mediaType, genre);
                        successfulRequests++;
                    } catch (ApiException error) {
                        if (firstFailure == null) {
                            firstFailure = error;
                        }
                    }
                }
            }
        }

        if (similarTitleKey != null) {
            candidates.remove(similarTitleKey);
        }
        if (candidates.isEmpty()) {
            if (successfulRequests == 0 && firstFailure != null) {
                throw firstFailure;
            }
            return new ArrayList<>();
        }

        boolean requiresExtendedDetails = plan.minRating > 0d
                || plan.maxRuntimeMinutes > 0
                || (!plan.onlineEnhanced && (!plan.people.isEmpty()
                || !plan.excludedKeywords.isEmpty()));
        if (requiresExtendedDetails) {
            populateSmartDetails(
                    new ArrayList<>(candidates.values()),
                    Math.min(SMART_DETAIL_LIMIT, candidates.size()));
        }
        List<SmartCandidate> ranked = new ArrayList<>();
        for (SmartCandidate candidate : candidates.values()) {
            DiscoveryTitle title = candidate.details == null
                    ? candidate.summary : candidate.details.title;
            List<String> genres = candidate.details == null
                    ? new ArrayList<>(candidate.impliedGenres) : candidate.details.genres;
            List<String> cast = candidate.details == null
                    ? Collections.<String>emptyList() : candidate.details.cast;
            String runtime = candidate.details == null ? null : candidate.details.runtime;
            String rating = candidate.details == null ? null : candidate.details.imdbRating;
            candidate.score = SmartSearch.score(
                    plan,
                    title.title,
                    title.year,
                    title.description,
                    title.mediaType,
                    genres,
                    cast,
                    runtime,
                    rating);
            if (candidate.score != Integer.MIN_VALUE) {
                ranked.add(candidate);
            }
        }
        Collections.sort(ranked, new Comparator<SmartCandidate>() {
            @Override
            public int compare(SmartCandidate left, SmartCandidate right) {
                int scoreOrder = Integer.compare(right.score, left.score);
                if (scoreOrder != 0) {
                    return scoreOrder;
                }
                return left.summary.title.compareToIgnoreCase(right.summary.title);
            }
        });

        List<DiscoveryTitle> results = new ArrayList<>();
        for (SmartCandidate candidate : ranked) {
            DiscoveryTitle title = candidate.details == null
                    ? candidate.summary : candidate.details.title;
            List<String> genres = candidate.details == null
                    ? new ArrayList<>(candidate.impliedGenres) : candidate.details.genres;
            String runtime = candidate.details == null ? null : candidate.details.runtime;
            String rating = candidate.details == null ? null : candidate.details.imdbRating;
            results.add(title.withSmartReason(
                    SmartSearch.matchReason(plan, title.year, genres, runtime, rating)));
            if (results.size() >= 50) {
                break;
            }
        }
        return results;
    }

    private int resolveSmartTitleQueries(
            final SmartSearch.Plan plan,
            Map<String, SmartCandidate> candidates) throws ApiException {
        final List<String> queries = new ArrayList<>();
        for (String query : plan.titleQueries) {
            queries.add(query);
            if (queries.size() >= SmartSearch.MAX_TITLE_QUERIES) {
                break;
            }
        }
        return resolveSmartQueries(plan, queries, false, candidates);
    }

    private int resolveSmartQueries(
            final SmartSearch.Plan plan,
            final List<String> queries,
            boolean allMatches,
            Map<String, SmartCandidate> candidates) throws ApiException {
        final List<String> mediaTypes = plan.mediaType == null
                ? java.util.Arrays.asList("series", "movie")
                : Collections.singletonList(plan.mediaType);
        List<Callable<SmartLookup>> tasks = new ArrayList<>();
        for (int queryIndex = 0; queryIndex < queries.size(); queryIndex++) {
            final int taskQueryIndex = queryIndex;
            final String taskQuery = queries.get(queryIndex);
            for (String mediaType : mediaTypes) {
                final String taskMediaType = mediaType;
                tasks.add(new Callable<SmartLookup>() {
                    @Override
                    public SmartLookup call() throws Exception {
                        return new SmartLookup(
                                taskQueryIndex,
                                taskQuery,
                                searchTitlesForType(taskQuery, taskMediaType));
                    }
                });
            }
        }
        if (tasks.isEmpty()) {
            return 0;
        }

        ExecutorService lookupPool = Executors.newFixedThreadPool(
                Math.min(8, tasks.size()));
        List<Future<SmartLookup>> futures;
        try {
            futures = lookupPool.invokeAll(
                    tasks, SMART_LOOKUP_TIMEOUT_MS, TimeUnit.MILLISECONDS);
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
            throw new ApiException("Smart Search was interrupted. Please try again.");
        } finally {
            lookupPool.shutdownNow();
        }

        Map<Integer, List<DiscoveryTitle>> matchesByQuery = new LinkedHashMap<>();
        ApiException firstFailure = null;
        int successfulRequests = 0;
        for (Future<SmartLookup> future : futures) {
            if (future.isCancelled()) {
                if (firstFailure == null) {
                    firstFailure = new ApiException(
                            "Cinemeta took too long to match the AI recommendations.");
                }
                continue;
            }
            try {
                SmartLookup lookup = future.get();
                successfulRequests++;
                List<DiscoveryTitle> matches = matchesByQuery.get(lookup.queryIndex);
                if (matches == null) {
                    matches = new ArrayList<>();
                    matchesByQuery.put(lookup.queryIndex, matches);
                }
                matches.addAll(lookup.matches);
            } catch (InterruptedException error) {
                Thread.currentThread().interrupt();
                throw new ApiException("Smart Search was interrupted. Please try again.");
            } catch (ExecutionException error) {
                Throwable cause = error.getCause();
                if (firstFailure == null) {
                    firstFailure = cause instanceof ApiException
                            ? (ApiException) cause
                            : new ApiException("Cinemeta could not match an AI recommendation.");
                }
            }
        }

        String preferredType = plan.mediaType == null ? "movie" : plan.mediaType;
        for (int queryIndex = 0; queryIndex < queries.size(); queryIndex++) {
            List<DiscoveryTitle> matches = matchesByQuery.get(queryIndex);
            if (matches == null || matches.isEmpty()) {
                continue;
            }
            if (allMatches) {
                for (DiscoveryTitle match : matches) {
                    if (candidates.size() >= 100) {
                        break;
                    }
                    addSmartCandidate(candidates, match, null);
                }
                continue;
            }
            DiscoveryTitle best = bestTitleMatch(
                    matches,
                    queries.get(queryIndex),
                    plan.titleQueryYears.get(SmartSearch.normalize(queries.get(queryIndex))),
                    preferredType);
            if (best != null) {
                addSmartCandidate(candidates, best, null);
            }
        }
        if (successfulRequests == 0 && firstFailure != null) {
            throw firstFailure;
        }
        return successfulRequests;
    }

    private List<DiscoveryTitle> searchTitlesForType(
            String query,
            String mediaType) throws ApiException {
        final JSONObject response;
        try {
            String endpoint = CINEMETA_BASE + "catalog/" + mediaType
                    + "/top/search=" + encodePath(query) + ".json";
            response = catalogue.get(endpoint);
        } catch (IOException error) {
            throw providerNetworkError("Cinemeta", error);
        }
        List<DiscoveryTitle> titles = new ArrayList<>();
        JSONArray metas = array(response, "metas");
        if (metas != null) {
            appendDiscoveryTitles(titles, new HashSet<String>(), metas, mediaType);
        }
        return titles;
    }

    private void populateSmartDetails(List<SmartCandidate> candidates, int limit) {
        if (limit <= 0 || candidates.isEmpty()) {
            return;
        }
        final List<SmartCandidate> selected = new ArrayList<>(
                candidates.subList(0, Math.min(limit, candidates.size())));
        List<Callable<TitleDetails>> tasks = new ArrayList<>();
        for (final SmartCandidate candidate : selected) {
            tasks.add(new Callable<TitleDetails>() {
                @Override
                public TitleDetails call() throws Exception {
                    return fetchTitleDetails(candidate.summary);
                }
            });
        }
        ExecutorService detailPool = Executors.newFixedThreadPool(Math.min(6, tasks.size()));
        try {
            List<Future<TitleDetails>> futures = detailPool.invokeAll(
                    tasks, SMART_LOOKUP_TIMEOUT_MS, TimeUnit.MILLISECONDS);
            for (int index = 0; index < futures.size(); index++) {
                Future<TitleDetails> future = futures.get(index);
                if (future.isCancelled()) {
                    continue;
                }
                try {
                    selected.get(index).details = future.get();
                } catch (ExecutionException ignored) {
                    // Strict filters naturally omit a result whose details could not be loaded.
                }
            }
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
        } finally {
            detailPool.shutdownNow();
        }
    }

    DiscoveryTitle findBestTitle(String query, boolean preferSeries, String expectedYear)
            throws ApiException {
        String cleanedQuery = query == null ? "" : query.trim();
        if (cleanedQuery.length() < 2 || cleanedQuery.length() > 180) {
            return null;
        }

        ApiException firstFailure = null;
        int successfulRequests = 0;
        String preferredType = preferSeries ? "series" : "movie";
        for (String mediaType : new String[]{preferredType,
                preferSeries ? "movie" : "series"}) {
            try {
                String endpoint = CINEMETA_BASE + "catalog/" + mediaType
                        + "/top/search=" + encodePath(cleanedQuery) + ".json";
                JSONObject response = catalogue.get(endpoint);
                successfulRequests++;
                JSONArray metas = array(response, "metas");
                if (metas == null) {
                    continue;
                }
                List<DiscoveryTitle> candidates = new ArrayList<>();
                appendDiscoveryTitles(candidates, new HashSet<String>(), metas, mediaType);
                DiscoveryTitle best = bestTitleMatch(
                        candidates,
                        cleanedQuery,
                        expectedYear,
                        preferredType);
                if (best != null) {
                    return best;
                }
            } catch (ApiException error) {
                if (firstFailure == null) {
                    firstFailure = error;
                }
            } catch (IOException error) {
                if (firstFailure == null) {
                    firstFailure = providerNetworkError("Cinemeta", error);
                }
            }
        }
        if (successfulRequests == 0 && firstFailure != null) {
            throw firstFailure;
        }
        return null;
    }

    TitleDetails fetchTitleDetails(DiscoveryTitle summary) throws ApiException {
        if (summary == null || !isValidImdbId(summary.imdbId)
                || (!"movie".equals(summary.mediaType) && !"series".equals(summary.mediaType))) {
            throw new ApiException("PlainPlayer could not identify this title for its episode guide.");
        }

        final JSONObject response;
        try {
            String endpoint = CINEMETA_BASE + "meta/" + summary.mediaType + "/"
                    + encodePath(summary.imdbId) + ".json";
            response = catalogue.get(endpoint);
        } catch (IOException error) {
            throw providerNetworkError("Cinemeta", error);
        }

        JSONObject meta = response.optJSONObject("meta");
        if (meta == null) {
            throw new ApiException("Cinemeta returned no detailed metadata for this title.");
        }

        String mediaType = text(meta, "type");
        if (!"movie".equals(mediaType) && !"series".equals(mediaType)) {
            mediaType = summary.mediaType;
        }
        String titleText = text(meta, "name", "title");
        if (titleText == null) {
            titleText = summary.title;
        }
        String releaseInfo = text(meta, "releaseInfo", "year");
        if (releaseInfo == null) {
            releaseInfo = summary.year;
        }
        String description = cleanMessage(first(meta, "description"), summary.description);
        String poster = text(meta, "poster");
        if (poster == null) {
            poster = summary.posterUrl;
        }
        String background = text(meta, "background");
        if (background == null) {
            background = summary.backgroundUrl;
        }
        DiscoveryTitle resolvedTitle = new DiscoveryTitle(
                summary.imdbId.toLowerCase(Locale.ROOT),
                mediaType,
                titleText,
                releaseInfo,
                description,
                poster,
                background,
                summary.smartReason);

        LinkedHashSet<String> genres = new LinkedHashSet<>(stringValues(meta, "genres"));
        LinkedHashSet<String> cast = new LinkedHashSet<>(stringValues(meta, "cast"));
        JSONArray links = array(meta, "links");
        if (links != null) {
            for (int index = 0; index < links.length(); index++) {
                JSONObject link = links.optJSONObject(index);
                if (link == null) {
                    continue;
                }
                String category = text(link, "category");
                String name = text(link, "name");
                if (category == null || name == null) {
                    continue;
                }
                if ("genre".equalsIgnoreCase(category)) {
                    genres.add(name);
                } else if ("actor".equalsIgnoreCase(category)
                        || "cast".equalsIgnoreCase(category)) {
                    cast.add(name);
                }
            }
        }

        List<EpisodeMetadata> episodes = new ArrayList<>();
        Set<String> seenEpisodes = new HashSet<>();
        JSONArray videos = array(meta, "videos");
        if (videos != null) {
            for (int index = 0; index < videos.length() && episodes.size() < 5000; index++) {
                JSONObject video = videos.optJSONObject(index);
                if (video == null) {
                    continue;
                }
                String id = text(video, "id");
                int season = intValue(first(video, "season"));
                int episode = intValue(first(video, "episode"));
                if ((season < 0 || episode < 1) && id != null) {
                    String[] idParts = id.split(":");
                    if (idParts.length >= 3) {
                        season = intValue(idParts[idParts.length - 2]);
                        episode = intValue(idParts[idParts.length - 1]);
                    }
                }
                if (season < 0 || episode < 1 || episode > 9999) {
                    continue;
                }
                String episodeKey = season + ":" + episode;
                if (!seenEpisodes.add(episodeKey)) {
                    continue;
                }
                String episodeTitle = text(video, "title", "name");
                if (episodeTitle == null) {
                    episodeTitle = "Episode " + episode;
                }
                episodes.add(new EpisodeMetadata(
                        id == null ? summary.imdbId + ":" + season + ":" + episode : id,
                        season,
                        episode,
                        episodeTitle,
                        cleanMessage(first(video, "overview", "description"), null),
                        text(video, "thumbnail"),
                        text(video, "released")));
            }
        }
        Collections.sort(episodes, new Comparator<EpisodeMetadata>() {
            @Override
            public int compare(EpisodeMetadata left, EpisodeMetadata right) {
                int seasonOrder = Integer.compare(left.season, right.season);
                return seasonOrder != 0
                        ? seasonOrder : Integer.compare(left.episode, right.episode);
            }
        });

        return new TitleDetails(
                resolvedTitle,
                text(meta, "logo"),
                text(meta, "runtime"),
                text(meta, "imdbRating"),
                new ArrayList<>(genres),
                new ArrayList<>(cast),
                episodes);
    }

    List<DiscoveryResult> searchTorrents(
            DiscoveryTitle selectedTitle,
            int season,
            int episode) throws ApiException {
        if (selectedTitle == null || !isValidImdbId(selectedTitle.imdbId)) {
            throw new ApiException("Choose a valid IMDb title first.");
        }
        String videoId = selectedTitle.imdbId;
        if (selectedTitle.isSeries()) {
            if (season < 1 || episode < 1 || season > 999 || episode > 9999) {
                throw new ApiException("Enter a valid season and episode number.");
            }
            videoId += ":" + season + ":" + episode;
        }

        final JSONObject response;
        try {
            String endpoint = TORRENTIO_LITE_BASE + "stream/" + selectedTitle.mediaType
                    + "/" + encodePath(videoId) + ".json";
            response = requestPublicObject(endpoint, "Torrentio Lite");
        } catch (IOException error) {
            throw providerNetworkError("Torrentio Lite", error);
        }

        JSONArray streams = array(response, "streams");
        if (streams == null) {
            throw new ApiException("Torrentio Lite returned an unexpected stream format.");
        }
        List<DiscoveryResult> results = new ArrayList<>();
        Set<String> seenHashes = new HashSet<>();
        for (int index = 0; index < streams.length() && results.size() < 150; index++) {
            JSONObject stream = streams.optJSONObject(index);
            if (stream == null) {
                continue;
            }
            String infoHash = text(stream, "infoHash");
            if (!isValidInfoHash(infoHash)) {
                continue;
            }
            String canonicalHash = infoHash.toLowerCase(Locale.ROOT);
            if (!seenHashes.add(canonicalHash)) {
                continue;
            }
            JSONObject behaviorHints = stream.optJSONObject("behaviorHints");
            String filename = behaviorHints == null ? null : text(behaviorHints, "filename");
            long size = behaviorHints == null
                    ? 0L
                    : longValue(first(behaviorHints, "videoSize"));
            String displayTitle = cleanStreamTitle(text(stream, "title"));
            if (displayTitle == null) {
                displayTitle = filename;
            }
            if (displayTitle == null) {
                displayTitle = cleanStreamTitle(text(stream, "name"));
            }
            if (displayTitle == null) {
                displayTitle = selectedTitle.title;
            }
            String magnet = buildMagnet(canonicalHash, filename, array(stream, "sources"));
            if (!isSafeMagnet(magnet)) {
                continue;
            }
            String sourceLabel = cleanStreamTitle(text(stream, "name"));
            results.add(new DiscoveryResult(
                    displayTitle,
                    magnet,
                    canonicalHash,
                    size,
                    parseSeeders(text(stream, "title")),
                    sourceLabel == null ? "Torrentio Lite" : sourceLabel));
        }

        Collections.sort(results, new Comparator<DiscoveryResult>() {
            @Override
            public int compare(DiscoveryResult left, DiscoveryResult right) {
                int seeders = Integer.compare(right.seeders, left.seeders);
                if (seeders != 0) {
                    return seeders;
                }
                return Long.compare(right.sizeBytes, left.sizeBytes);
            }
        });
        return results;
    }

    AddedTorrent addTorrent(String token, DiscoveryResult discoveryResult)
            throws IOException, ApiException {
        requireToken(token);
        if (discoveryResult == null || !isSafeMagnet(discoveryResult.magnet)) {
            throw new ApiException("This discovery result does not contain a valid magnet link.");
        }

        HttpResult result = postMagnet(
                API_BASE + "torrents/createtorrent",
                token,
                discoveryResult.magnet.trim());
        JSONObject response = parseObject(result.body);
        requireSuccess(response, result.statusCode);
        JSONObject data = response.optJSONObject("data");
        String torrentId = data == null
                ? null : numberString(first(data, "torrent_id", "torrentId"));
        String queuedId = data == null
                ? null : numberString(first(data, "queued_id", "queuedId"));
        String hash = data == null ? null : text(data, "hash");
        if (hash == null) {
            hash = discoveryResult.infoHash;
        }
        return new AddedTorrent(torrentId, hash, torrentId == null && queuedId != null);
    }

    TorrentStatus fetchTorrentStatus(String token, AddedTorrent addedTorrent)
            throws IOException, ApiException {
        requireToken(token);
        if (addedTorrent == null
                || (addedTorrent.torrentId == null && addedTorrent.hash == null)) {
            throw new ApiException("TorBox did not identify the torrent it added.");
        }

        StringBuilder endpoint = new StringBuilder(API_BASE)
                .append("torrents/mylist?bypass_cache=true");
        if (addedTorrent.torrentId != null) {
            endpoint.append("&id=").append(encode(addedTorrent.torrentId));
        } else {
            endpoint.append("&offset=0&limit=100");
        }
        HttpResult result = request(endpoint.toString(), token, true, true);
        JSONObject response = parseObject(result.body);
        requireSuccess(response, result.statusCode);

        Object data = response.opt("data");
        List<JSONObject> jobs = new ArrayList<>();
        if (data instanceof JSONObject) {
            jobs.add((JSONObject) data);
        } else if (data instanceof JSONArray) {
            JSONArray array = (JSONArray) data;
            for (int index = 0; index < array.length(); index++) {
                JSONObject job = array.optJSONObject(index);
                if (job != null) {
                    jobs.add(job);
                }
            }
        }

        JSONObject matched = null;
        for (JSONObject job : jobs) {
            String id = numberString(first(job, "id"));
            String hash = text(job, "hash");
            if ((addedTorrent.torrentId != null
                    && addedTorrent.torrentId.equals(id))
                    || (addedTorrent.hash != null && hash != null
                    && addedTorrent.hash.equalsIgnoreCase(hash))) {
                matched = job;
                break;
            }
        }
        if (matched == null) {
            return new TorrentStatus(
                    false,
                    false,
                    addedTorrent.queued ? "queued" : "preparing",
                    Collections.<MediaFile>emptyList());
        }

        boolean ready = isAvailable(matched);
        String state = text(matched, "download_state", "downloadState");
        if (state == null) {
            state = ready ? "ready" : "preparing";
        }
        List<MediaFile> files = ready
                ? playableTorrentFiles(matched)
                : Collections.<MediaFile>emptyList();
        return new TorrentStatus(true, ready, state, files);
    }

    private static List<MediaFile> playableTorrentFiles(JSONObject job) {
        List<MediaFile> files = new ArrayList<>();
        String parentId = numberString(first(job, "id"));
        if (parentId == null) {
            return files;
        }
        String parentName = text(job, "name", "short_name", "shortName");
        if (parentName == null) {
            parentName = Source.TORRENTS.label;
        }
        JSONArray jobFiles = array(job, "files");
        if (jobFiles == null) {
            return files;
        }
        for (int index = 0; index < jobFiles.length(); index++) {
            JSONObject file = jobFiles.optJSONObject(index);
            if (file == null) {
                continue;
            }
            String fileId = numberString(first(file, "id"));
            String name = text(file, "name", "short_name", "shortName");
            if (fileId == null || name == null || name.trim().isEmpty()) {
                continue;
            }
            String mime = text(file, "mimetype", "mime_type", "mimeType");
            if (mime == null || mime.trim().isEmpty()) {
                mime = URLConnection.guessContentTypeFromName(name);
            }
            if (!isPlayableMedia(name, mime)) {
                continue;
            }
            if (mime == null || mime.trim().isEmpty()) {
                mime = guessMediaMime(name);
            }
            files.add(new MediaFile(
                    Source.TORRENTS,
                    parentId,
                    fileId,
                    parentName,
                    name,
                    mime,
                    longValue(first(file, "size"))));
        }
        return files;
    }

    private static HttpResult request(
            String urlValue,
            String token,
            boolean expectJson,
            boolean followRedirects) throws IOException, ApiException {
        PlainVpnManager.requireProtectedNetwork();
        HttpURLConnection connection = (HttpURLConnection) new URL(urlValue).openConnection();
        connection.setConnectTimeout(CONNECT_TIMEOUT_MS);
        connection.setReadTimeout(READ_TIMEOUT_MS);
        connection.setRequestMethod("GET");
        connection.setInstanceFollowRedirects(followRedirects);
        connection.setRequestProperty("Accept", expectJson ? "application/json" : "*/*");
        connection.setRequestProperty("Authorization", "Bearer " + token);
        connection.setRequestProperty("User-Agent", USER_AGENT);

        try {
            int status = connection.getResponseCode();
            String location = connection.getHeaderField("Location");
            if (status >= 300 && status < 400 && location != null) {
                return new HttpResult(status, "", location);
            }

            InputStream stream = status >= 200 && status < 400
                    ? connection.getInputStream()
                    : connection.getErrorStream();
            String body = stream == null ? "" : readUtf8(stream);
            if (status == HttpURLConnection.HTTP_UNAUTHORIZED
                    || status == HttpURLConnection.HTTP_FORBIDDEN) {
                throw new ApiException("TorBox rejected this API token.");
            }
            if (status < 200 || status >= 400) {
                String detail = extractError(body);
                throw new ApiException(detail == null
                        ? "TorBox request failed (HTTP " + status + ")."
                        : detail);
            }
            return new HttpResult(status, body, location);
        } finally {
            connection.disconnect();
        }
    }

    private static HttpResult postMagnet(String urlValue, String token, String magnet)
            throws IOException, ApiException {
        PlainVpnManager.requireProtectedNetwork();
        String boundary = "----PlainPlayer" + Long.toHexString(System.nanoTime());
        String bodyText = "--" + boundary + "\r\n"
                + "Content-Disposition: form-data; name=\"magnet\"\r\n\r\n"
                + magnet + "\r\n"
                + "--" + boundary + "--\r\n";
        byte[] body = bodyText.getBytes(StandardCharsets.UTF_8);

        HttpURLConnection connection = (HttpURLConnection) new URL(urlValue).openConnection();
        connection.setConnectTimeout(CONNECT_TIMEOUT_MS);
        connection.setReadTimeout(READ_TIMEOUT_MS);
        connection.setRequestMethod("POST");
        connection.setDoOutput(true);
        connection.setInstanceFollowRedirects(true);
        connection.setFixedLengthStreamingMode(body.length);
        connection.setRequestProperty("Accept", "application/json");
        connection.setRequestProperty("Authorization", "Bearer " + token);
        connection.setRequestProperty("Content-Type", "multipart/form-data; boundary=" + boundary);
        connection.setRequestProperty("User-Agent", USER_AGENT);

        try {
            try (OutputStream output = connection.getOutputStream()) {
                output.write(body);
            }
            int status = connection.getResponseCode();
            InputStream stream = status >= 200 && status < 400
                    ? connection.getInputStream()
                    : connection.getErrorStream();
            String responseBody = stream == null ? "" : readUtf8(stream);
            if (status == HttpURLConnection.HTTP_UNAUTHORIZED
                    || status == HttpURLConnection.HTTP_FORBIDDEN) {
                throw new ApiException("TorBox rejected this API token.");
            }
            if (status < 200 || status >= 400) {
                String detail = extractError(responseBody);
                throw new ApiException(detail == null
                        ? "TorBox request failed (HTTP " + status + ")."
                        : detail);
            }
            return new HttpResult(status, responseBody, null);
        } finally {
            connection.disconnect();
        }
    }

    private static JSONObject requestPublicObject(String urlValue, String provider)
            throws IOException, ApiException {
        PlainVpnManager.requireProtectedNetwork();
        HttpURLConnection connection = (HttpURLConnection) new URL(urlValue).openConnection();
        connection.setConnectTimeout(PUBLIC_CONNECT_TIMEOUT_MS);
        connection.setReadTimeout(PUBLIC_READ_TIMEOUT_MS);
        connection.setRequestMethod("GET");
        connection.setInstanceFollowRedirects(true);
        connection.setRequestProperty("Accept", "application/json");
        connection.setRequestProperty("User-Agent", USER_AGENT);

        try {
            int status = connection.getResponseCode();
            InputStream stream = status >= 200 && status < 400
                    ? connection.getInputStream()
                    : connection.getErrorStream();
            String body = stream == null ? "" : readUtf8(stream, provider);
            if (status < 200 || status >= 400) {
                String detail = extractError(body);
                throw new ApiException(detail == null
                        ? provider + " request failed (HTTP " + status + ")."
                        : provider + ": " + detail);
            }
            if (body.trim().isEmpty()) {
                throw new ApiException(provider + " returned an empty response.");
            }
            try {
                return new JSONObject(body);
            } catch (JSONException error) {
                throw new ApiException(provider + " returned an unreadable response.");
            }
        } finally {
            connection.disconnect();
        }
    }

    private static ApiException providerNetworkError(String provider, IOException error) {
        String message = error.getMessage();
        String detail = message == null || message.trim().isEmpty()
                ? ""
                : " (" + cleanMessage(message, "") + ")";
        return new ApiException(
                "Could not reach " + provider + ". Check your connection, VPN, or Private DNS"
                        + detail + ".");
    }

    private void appendSmartCatalogue(
            Map<String, SmartCandidate> candidates,
            String mediaType,
            String genre) throws ApiException {
        String endpoint = CINEMETA_BASE + "catalog/" + mediaType + "/top";
        if (genre != null && !genre.trim().isEmpty()) {
            endpoint += "/genre=" + encodePath(genre.trim());
        }
        endpoint += ".json";
        final JSONObject response;
        try {
            response = catalogue.get(endpoint);
        } catch (IOException error) {
            throw providerNetworkError("Cinemeta", error);
        }
        JSONArray metas = array(response, "metas");
        if (metas == null) {
            return;
        }
        List<DiscoveryTitle> titles = new ArrayList<>();
        appendDiscoveryTitles(titles, new HashSet<String>(), metas, mediaType);
        for (DiscoveryTitle title : titles) {
            addSmartCandidate(candidates, title, genre);
            if (candidates.size() >= 100) {
                return;
            }
        }
    }

    private static void addSmartCandidate(
            Map<String, SmartCandidate> candidates,
            DiscoveryTitle title,
            String impliedGenre) {
        if (title == null || candidates.size() >= 100) {
            return;
        }
        String key = smartKey(title);
        SmartCandidate candidate = candidates.get(key);
        if (candidate == null) {
            candidate = new SmartCandidate(title);
            candidates.put(key, candidate);
        }
        if (impliedGenre != null && !impliedGenre.trim().isEmpty()) {
            candidate.impliedGenres.add(impliedGenre.trim());
        }
    }

    private static String smartKey(DiscoveryTitle title) {
        return title.mediaType.toLowerCase(Locale.ROOT) + ":"
                + title.imdbId.toLowerCase(Locale.ROOT);
    }

    private static void appendDiscoveryTitles(
            List<DiscoveryTitle> output,
            Set<String> seen,
            JSONArray metas,
            String fallbackType) {
        for (int index = 0; index < metas.length() && output.size() < 60; index++) {
            JSONObject meta = metas.optJSONObject(index);
            if (meta == null) {
                continue;
            }
            String imdbId = text(meta, "id", "imdb_id", "imdbId");
            String mediaType = text(meta, "type");
            if (mediaType == null) {
                mediaType = fallbackType;
            }
            mediaType = mediaType.toLowerCase(Locale.ROOT);
            if (!isValidImdbId(imdbId)
                    || (!"movie".equals(mediaType) && !"series".equals(mediaType))) {
                continue;
            }
            String key = mediaType + ":" + imdbId.toLowerCase(Locale.ROOT);
            if (!seen.add(key)) {
                continue;
            }
            String name = text(meta, "name", "title");
            if (name == null) {
                name = imdbId;
            }
            output.add(new DiscoveryTitle(
                    imdbId.toLowerCase(Locale.ROOT),
                    mediaType,
                    name,
                    text(meta, "releaseInfo", "year"),
                    cleanMessage(first(meta, "description"), null),
                    text(meta, "poster"),
                    text(meta, "background")));
        }
    }

    private static DiscoveryTitle bestTitleMatch(
            List<DiscoveryTitle> candidates,
            String query,
            String expectedYear,
            String preferredType) {
        String normalizedQuery = normalizeMatchTitle(query);
        DiscoveryTitle best = null;
        int bestScore = Integer.MIN_VALUE;
        for (int index = 0; index < candidates.size(); index++) {
            DiscoveryTitle candidate = candidates.get(index);
            String normalizedCandidate = normalizeMatchTitle(candidate.title);
            boolean exactTitle = normalizedCandidate.equals(normalizedQuery);
            boolean relatedTitle = exactTitle
                    || normalizedCandidate.contains(normalizedQuery)
                    || normalizedQuery.contains(normalizedCandidate);
            if (!relatedTitle) {
                continue;
            }
            int score = Math.max(0, 24 - index);
            if (exactTitle) {
                score += 100;
            } else {
                score += 45;
            }
            if (preferredType.equals(candidate.mediaType)) {
                score += 12;
            }
            if (expectedYear != null && candidate.year != null) {
                if (candidate.year.contains(expectedYear)) {
                    score += 28;
                } else {
                    score -= 12;
                }
            }
            if (score > bestScore) {
                bestScore = score;
                best = candidate;
            }
        }
        return bestScore >= 30 ? best : null;
    }

    private static String normalizeMatchTitle(String value) {
        if (value == null) {
            return "";
        }
        return value.toLowerCase(Locale.ROOT)
                .replace("'", "")
                .replace("’", "")
                .replace('&', ' ')
                .replaceAll("[^a-z0-9]+", " ")
                .replaceAll("\\s+", " ")
                .trim();
    }

    private static boolean isValidImdbId(String value) {
        return value != null && IMDB_PATTERN.matcher(value.trim()).matches();
    }

    private static boolean isValidInfoHash(String value) {
        if (value == null) {
            return false;
        }
        String cleaned = value.trim();
        return cleaned.matches("(?i)[0-9a-f]{40}")
                || cleaned.matches("(?i)[a-z2-7]{32}");
    }

    private static String buildMagnet(String infoHash, String filename, JSONArray sources) {
        StringBuilder magnet = new StringBuilder("magnet:?xt=urn:btih:").append(infoHash);
        if (filename != null && !filename.trim().isEmpty()) {
            magnet.append("&dn=").append(encode(filename.trim()));
        }
        Set<String> trackers = new HashSet<>();
        if (sources != null) {
            for (int index = 0; index < sources.length() && trackers.size() < 30; index++) {
                String source = sources.optString(index, "").trim();
                if (!source.toLowerCase(Locale.ROOT).startsWith("tracker:")) {
                    continue;
                }
                String tracker = source.substring("tracker:".length()).trim();
                String lowered = tracker.toLowerCase(Locale.ROOT);
                if ((lowered.startsWith("https://")
                        || lowered.startsWith("http://")
                        || lowered.startsWith("udp://"))
                        && trackers.add(tracker)) {
                    magnet.append("&tr=").append(encode(tracker));
                }
            }
        }
        return magnet.toString();
    }

    private static int parseSeeders(String value) {
        if (value == null) {
            return -1;
        }
        Matcher matcher = SEEDERS_PATTERN.matcher(value);
        if (!matcher.find()) {
            return -1;
        }
        try {
            long seeders = Long.parseLong(matcher.group(1).replace(",", ""));
            return seeders > Integer.MAX_VALUE ? Integer.MAX_VALUE : (int) seeders;
        } catch (NumberFormatException ignored) {
            return -1;
        }
    }

    private static String cleanStreamTitle(String value) {
        if (value == null) {
            return null;
        }
        String cleaned = value.replace('\n', ' ')
                .replace('\r', ' ')
                .replaceAll("\\s+", " ")
                .trim();
        if (cleaned.isEmpty()) {
            return null;
        }
        return cleaned.length() > 320 ? cleaned.substring(0, 320) + "…" : cleaned;
    }

    private static boolean isAvailable(JSONObject job) {
        boolean hasFinished = has(job, "download_finished", "downloadFinished");
        boolean hasPresent = has(job, "download_present", "downloadPresent");
        if (!hasFinished && !hasPresent) {
            return true;
        }
        return booleanValue(first(job, "download_finished", "downloadFinished"))
                || booleanValue(first(job, "download_present", "downloadPresent"));
    }

    private static void requireSuccess(JSONObject response, int statusCode) throws ApiException {
        if (response.has("success") && !response.optBoolean("success", false)) {
            Object detail = first(response, "detail", "error", "message");
            throw new ApiException(cleanMessage(detail, "TorBox could not complete the request."));
        }
        if (statusCode < 200 || statusCode >= 400) {
            throw new ApiException("TorBox request failed (HTTP " + statusCode + ").");
        }
    }

    private static JSONObject parseObject(String body) throws ApiException {
        if (body == null || body.trim().isEmpty()) {
            throw new ApiException("TorBox returned an empty response.");
        }
        try {
            return new JSONObject(body);
        } catch (JSONException error) {
            throw new ApiException("TorBox returned an unreadable response.");
        }
    }

    private static String extractError(String body) {
        if (body == null || body.trim().isEmpty()) {
            return null;
        }
        try {
            JSONObject response = new JSONObject(body);
            return cleanMessage(first(response, "detail", "error", "message"), null);
        } catch (JSONException ignored) {
            return null;
        }
    }

    private static String extractUrl(Object value) {
        if (value == null || value == JSONObject.NULL) {
            return null;
        }
        if (value instanceof String) {
            String text = ((String) value).trim();
            return text.startsWith("https://") ? text : null;
        }
        if (value instanceof JSONObject) {
            JSONObject object = (JSONObject) value;
            for (String key : new String[]{"url", "download_link", "downloadLink", "link"}) {
                String candidate = text(object, key);
                if (candidate != null && candidate.startsWith("https://")) {
                    return candidate;
                }
            }
        }
        return null;
    }

    private static String requireHttpsUrl(String value) throws ApiException {
        try {
            URL url = new URL(value.trim());
            if (!"https".equalsIgnoreCase(url.getProtocol())) {
                throw new ApiException("TorBox returned an insecure download link.");
            }
            return url.toString();
        } catch (IOException error) {
            throw new ApiException("TorBox returned an invalid download link.");
        }
    }

    private static String readUtf8(InputStream rawStream) throws IOException, ApiException {
        return readUtf8(rawStream, "TorBox");
    }

    private static String readUtf8(InputStream rawStream, String provider)
            throws IOException, ApiException {
        try (InputStream stream = new BufferedInputStream(rawStream);
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            int total = 0;
            int count;
            while ((count = stream.read(buffer)) != -1) {
                total += count;
                if (total > MAX_RESPONSE_BYTES) {
                    throw new ApiException(provider + " returned a response that is too large.");
                }
                output.write(buffer, 0, count);
            }
            return output.toString(StandardCharsets.UTF_8.name());
        }
    }

    private static boolean isPlayableMedia(String name, String mime) {
        if (mime != null) {
            String loweredMime = mime.toLowerCase(Locale.ROOT);
            if (loweredMime.startsWith("audio/") || loweredMime.startsWith("video/")) {
                return true;
            }
        }
        String lower = name.toLowerCase(Locale.ROOT);
        for (String extension : new String[]{
                ".mp3", ".m4a", ".aac", ".flac", ".wav", ".ogg", ".opus", ".wma",
                ".mp4", ".m4v", ".mkv", ".webm", ".avi", ".mov", ".ts", ".mpeg",
                ".mpg", ".3gp", ".flv"}) {
            if (lower.endsWith(extension)) {
                return true;
            }
        }
        return false;
    }

    private static String guessMediaMime(String name) {
        String lower = name.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".mkv")) return "video/x-matroska";
        if (lower.endsWith(".webm")) return "video/webm";
        if (lower.endsWith(".mp4") || lower.endsWith(".m4v")) return "video/mp4";
        if (lower.endsWith(".mp3")) return "audio/mpeg";
        if (lower.endsWith(".m4a") || lower.endsWith(".aac")) return "audio/mp4";
        if (lower.endsWith(".flac")) return "audio/flac";
        if (lower.endsWith(".wav")) return "audio/wav";
        if (lower.endsWith(".ogg") || lower.endsWith(".opus")) return "audio/ogg";
        return "application/octet-stream";
    }

    private static String encode(String value) {
        try {
            return URLEncoder.encode(value, StandardCharsets.UTF_8.name());
        } catch (IOException impossible) {
            throw new IllegalStateException("UTF-8 is unavailable.", impossible);
        }
    }

    private static String encodePath(String value) {
        return encode(value).replace("+", "%20");
    }

    private static boolean isSafeMagnet(String value) {
        if (value == null) {
            return false;
        }
        String trimmed = value.trim();
        String lowered = trimmed.toLowerCase(Locale.ROOT);
        return trimmed.length() <= 16_384
                && lowered.startsWith("magnet:?")
                && (lowered.contains("xt=urn:btih:")
                        || lowered.contains("xt=urn:btmh:"))
                && trimmed.indexOf('\r') < 0
                && trimmed.indexOf('\n') < 0;
    }

    private static void requireToken(String token) throws ApiException {
        if (token == null || token.trim().isEmpty()) {
            throw new ApiException("Enter a TorBox API token first.");
        }
    }

    private static Object first(JSONObject object, String... keys) {
        for (String key : keys) {
            if (object.has(key) && !object.isNull(key)) {
                return object.opt(key);
            }
        }
        return null;
    }

    private static boolean has(JSONObject object, String... keys) {
        return first(object, keys) != null;
    }

    private static JSONArray array(JSONObject object, String... keys) {
        Object value = first(object, keys);
        return value instanceof JSONArray ? (JSONArray) value : null;
    }

    private static List<String> stringValues(JSONObject object, String... keys) {
        List<String> values = new ArrayList<>();
        JSONArray array = array(object, keys);
        if (array == null) {
            return values;
        }
        for (int index = 0; index < array.length(); index++) {
            Object raw = array.opt(index);
            if (raw == null || raw == JSONObject.NULL) {
                continue;
            }
            String value = String.valueOf(raw).trim();
            if (!value.isEmpty() && !"null".equalsIgnoreCase(value)) {
                values.add(value.length() > 100 ? value.substring(0, 100) : value);
            }
        }
        return values;
    }

    private static String text(JSONObject object, String... keys) {
        Object value = first(object, keys);
        if (value == null) {
            return null;
        }
        String result = String.valueOf(value).trim();
        return result.isEmpty() || "null".equalsIgnoreCase(result) ? null : result;
    }

    private static String numberString(Object value) {
        if (value instanceof Number) {
            return String.valueOf(((Number) value).longValue());
        }
        if (value instanceof String) {
            String result = ((String) value).trim();
            if (result.endsWith(".0")) {
                result = result.substring(0, result.length() - 2);
            }
            return result.isEmpty() ? null : result;
        }
        return null;
    }

    private static long longValue(Object value) {
        if (value instanceof Number) {
            return Math.max(0L, ((Number) value).longValue());
        }
        if (value instanceof String) {
            try {
                return Math.max(0L, Long.parseLong((String) value));
            } catch (NumberFormatException ignored) {
                return 0L;
            }
        }
        return 0L;
    }

    private static int intValue(Object value) {
        long parsed = longValue(value);
        return parsed > Integer.MAX_VALUE ? Integer.MAX_VALUE : (int) parsed;
    }

    private static boolean booleanValue(Object value) {
        if (value instanceof Boolean) {
            return (Boolean) value;
        }
        if (value instanceof Number) {
            return ((Number) value).intValue() != 0;
        }
        return value != null && Boolean.parseBoolean(String.valueOf(value));
    }

    private static String cleanMessage(Object value, String fallback) {
        if (value == null || value == JSONObject.NULL) {
            return fallback;
        }
        String message = String.valueOf(value).replace('\n', ' ').replace('\r', ' ').trim();
        if (message.isEmpty() || "null".equalsIgnoreCase(message)) {
            return fallback;
        }
        return message.length() > 240 ? message.substring(0, 240) + "…" : message;
    }

    private static final class HttpResult {
        final int statusCode;
        final String body;
        final String location;

        HttpResult(int statusCode, String body, String location) {
            this.statusCode = statusCode;
            this.body = body;
            this.location = location;
        }
    }
}
