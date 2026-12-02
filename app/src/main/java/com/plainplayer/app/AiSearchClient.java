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
import java.net.SocketTimeoutException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Optional OpenAI-compatible query interpreter. It receives only the user's search phrase. */
final class AiSearchClient {
    private static final int CONNECT_TIMEOUT_MS = 8_000;
    private static final int READ_TIMEOUT_MS = 20_000;
    private static final int MAX_RESPONSE_BYTES = 256 * 1024;
    private static final String USER_AGENT = "PlainPlayer/3.2.7 Android";
    private static final String[] TITLE_KEYS = {
            "title_queries", "titleQueries", "titles", "recommendations", "suggestions",
            "search_queries", "queries", "movies", "films", "title_query", "title"
    };
    private static final Pattern TITLE_WITH_YEAR = Pattern.compile(
            "^(.+?)\\s*(?:\\(|\\[)((?:18|19|20)\\d{2})(?:\\s+(?:film|movie|series))?[)\\]]"
                    + "(?:\\s*[–—:-].*)?$", Pattern.CASE_INSENSITIVE);
    private static final Pattern EXPLAINED_TITLE = Pattern.compile(
            "(?i)\\b(?:like|such as|including|called|titled|try|watch|stars? in|appears? in|"
                    + "the film is|the movie is|the title is)\\s+[\\\"“]?"
                    + "([^\\n;,.]{2,90}?)\\s*\\(((?:18|19|20)\\d{1,2})(?:\\)|$)");

    interface ConnectionOpener {
        HttpURLConnection open(String endpoint) throws IOException;
    }

    private final ConnectionOpener connections;

    AiSearchClient() {
        this(endpoint -> (HttpURLConnection) new URL(endpoint).openConnection());
    }

    AiSearchClient(ConnectionOpener connections) {
        this.connections = connections;
    }

    static final class AiSearchException extends Exception {
        AiSearchException(String message) {
            super(message);
        }
    }

    SmartSearch.Plan enhance(
            String query,
            SmartSearch.Plan localPlan,
            AiSearchConfigStore.Config config) throws AiSearchException {
        if (config == null) {
            return localPlan;
        }
        HttpURLConnection connection = null;
        try {
            connection = connections.open(config.endpoint);
            connection.setConnectTimeout(CONNECT_TIMEOUT_MS);
            connection.setReadTimeout(READ_TIMEOUT_MS);
            connection.setRequestMethod("POST");
            connection.setDoOutput(true);
            connection.setInstanceFollowRedirects(false);
            connection.setRequestProperty("Accept", "application/json");
            connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            connection.setRequestProperty("Authorization", "Bearer " + config.apiKey);
            connection.setRequestProperty("User-Agent", USER_AGENT);
            if (config.endpoint.startsWith("https://openrouter.ai/")) {
                connection.setRequestProperty("X-Title", "PlainPlayer Smart Search");
            }

            byte[] body = requestBody(query, config).toString()
                    .getBytes(StandardCharsets.UTF_8);
            connection.setFixedLengthStreamingMode(body.length);
            try (OutputStream output = connection.getOutputStream()) {
                output.write(body);
            }

            int status = connection.getResponseCode();
            InputStream responseStream = status >= 200 && status < 300
                    ? connection.getInputStream() : connection.getErrorStream();
            String responseBody = responseStream == null ? "" : readUtf8(responseStream);
            if (status < 200 || status >= 300) {
                throw new AiSearchException(providerError(status, responseBody));
            }
            JSONObject response = new JSONObject(responseBody);
            String completionError = completionError(response);
            if (completionError != null) {
                throw new AiSearchException("AI provider: " + completionError);
            }
            JSONObject searchPlan = responsePlanObject(response);
            if (searchPlan == null) {
                throw new AiSearchException("The AI model returned no search plan.");
            }
            SmartSearch.Plan enhanced = mergePlan(localPlan, searchPlan);
            if (enhanced.castFromTitle != null && enhanced.titleQueries.isEmpty()
                    && enhanced.similarTo == null) {
                throw new AiSearchException(
                        "The AI recognised the clue but supplied no searchable film title. Please retry Search.");
            }
            return enhanced;
        } catch (AiSearchException error) {
            throw error;
        } catch (SocketTimeoutException error) {
            throw new AiSearchException(
                    "OpenRouter took longer than 20 seconds. Private Smart Search was used.");
        } catch (IOException error) {
            throw new AiSearchException(
                    "Could not reach the AI provider. Private Smart Search will be used instead.");
        } catch (JSONException error) {
            throw new AiSearchException(
                    "The AI response was not usable. Private Smart Search will be used instead.");
        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
    }

    static JSONObject requestBody(
            String query,
            AiSearchConfigStore.Config config) throws JSONException {
        JSONObject body = new JSONObject();
        body.put("model", config.model);
        body.put("temperature", 0.1d);
        // The free router can choose a model with mandatory reasoning. Leave its
        // reasoning settings at provider defaults and budget for thinking plus JSON.
        body.put("max_completion_tokens",
                config.endpoint.startsWith("https://openrouter.ai/") ? 4_096 : 1_000);
        body.put("response_format", new JSONObject().put("type", "json_object"));
        JSONArray messages = new JSONArray();
        messages.put(new JSONObject()
                .put("role", "system")
                .put("content", systemPrompt()));
        messages.put(new JSONObject()
                .put("role", "user")
                .put("content", SmartSearch.cleanQuery(query)));
        body.put("messages", messages);
        return body;
    }

    private static String systemPrompt() {
        return "You convert a film/TV request into a conservative search plan for PlainPlayer. "
                + "Return only one JSON object. Never return torrent links, magnets, URLs, or "
                + "instructions to obtain copyrighted content. Suggest real, correctly spelled "
                + "film or series titles that Cinemeta is likely to resolve. Schema: "
                + "{title_queries:[up to 20 strings],media_type:'movie'|'series'|'any',"
                + "genres:[strings],keywords:[strings],excluded_keywords:[strings],"
                + "people:[strings],similar_to:string|null,min_year:int|null,max_year:int|null,"
                + "min_rating:number|null,max_runtime_minutes:int|null,only_in_library:boolean,"
                + "explanation:string}. The explanation must be under 100 characters. "
                + "Always put each suggested title in title_queries; naming it only in explanation "
                + "is insufficient. Use bare titles without years or commentary. Do not invent "
                + "rating, year, runtime or library-only constraints. similar_to must be null unless "
                + "the user explicitly asks for alternatives to a named film or show. Identifying "
                + "a film from an actor clue is not a similar-to request. "
                + "If the request asks for broad recommendations, return 12 to 20 distinct real "
                + "candidates when enough good matches exist. For an exact-title lookup, return "
                + "only the matching title. Put useful topic terms in keywords so the verified "
                + "catalogue can supplement a short list. Resolve actor, character, plot, era, and similar-"
                + "title clues into likely real titles. Example: a Christmas film with the actress "
                + "who played Daenerys should include Last Christmas in title_queries and Emilia "
                + "Clarke in people. Do not claim that any candidate is in TorBox; the app verifies "
                + "that separately.";
    }

    static SmartSearch.Plan mergePlan(
            SmartSearch.Plan local,
            JSONObject object) {
        SmartSearch.Plan plan = local.copy();
        JSONArray titleQueries = firstArray(object, TITLE_KEYS);
        int titleLimit = local.directTitleSearch && !local.broadDiscovery
                ? 1 : SmartSearch.MAX_TITLE_QUERIES;
        if (titleQueries != null) {
            if (plan.similarTo == null) {
                plan.titleQueries.clear();
                plan.titleQueryYears.clear();
                plan.directTitleSearch = false;
            }
            for (int index = 0;
                    index < titleQueries.length()
                            && plan.titleQueries.size() < titleLimit;
                    index++) {
                Object titleValue = titleQueries.opt(index);
                if (titleValue instanceof JSONObject) {
                    JSONObject titleObject = (JSONObject) titleValue;
                    addAiTitle(plan, firstString(
                            titleObject, "title", "name", "query", "title_query"),
                            safeInteger(titleObject, new String[]{"year", "release_year"},
                                    0, 1880, 2200));
                } else {
                    addAiTitle(plan, titleQueries.optString(index, null), 0);
                }
            }
        }
        if (plan.titleQueries.isEmpty()) {
            String explanation = firstString(object, "explanation", "reason");
            if (explanation != null) {
                Matcher explainedTitle = EXPLAINED_TITLE.matcher(explanation);
                while (explainedTitle.find()
                        && plan.titleQueries.size() < titleLimit) {
                    addAiTitle(plan, explainedTitle.group(1),
                            Integer.parseInt(explainedTitle.group(2)));
                }
            }
        }
        String mediaType = cleanEnum(firstString(object, "media_type", "mediaType", "type"));
        if (local.mediaType == null && ("movie".equals(mediaType) || "series".equals(mediaType))) {
            plan.mediaType = mediaType;
        }
        appendGenres(plan, firstArray(object, "genres", "genre"));
        appendTerms(plan.keywords, firstArray(object, "keywords", "themes"), 10);
        if (plan.originalQuery.toLowerCase(Locale.ROOT).matches(
                "(?s).*\\b(?:not|without|excluding|exclude|avoid|no)\\b.*")) {
            appendTerms(plan.excludedKeywords,
                    firstArray(object, "excluded_keywords", "excludedKeywords", "exclude"), 8);
        }
        appendTerms(plan.people, firstArray(object, "people", "cast", "actors"), 6);
        String similar = cleanText(firstString(object, "similar_to", "similarTo"), 90);
        if (local.similarTo == null && similar != null && !"null".equalsIgnoreCase(similar)
                && plan.originalQuery.toLowerCase(Locale.ROOT).matches(
                        "(?s).*\\b(?:like|similar to|along the lines of)\\b.*")) {
            plan.similarTo = similar;
        }
        // User-entered filters stay authoritative. The AI's guessed release year,
        // quality threshold or availability must not silently hide its own recommendation.
        String explanation = cleanText(firstString(object, "explanation", "reason"), 100);
        if (explanation != null && !"null".equalsIgnoreCase(explanation)) {
            plan.explanation = explanation;
        }
        // AI enrichment must not change an exact user-entered title into a recommendation
        // request. The catalogue resolver uses this flag to retain every matching edition.
        plan.directTitleSearch = local.directTitleSearch;
        plan.conversational = true;
        plan.onlineEnhanced = true;
        return plan;
    }

    private static void addAiTitle(SmartSearch.Plan plan, String rawTitle, int yearHint) {
        String title = cleanText(rawTitle, 150);
        if (title == null || "null".equalsIgnoreCase(title)) {
            return;
        }
        Matcher withYear = TITLE_WITH_YEAR.matcher(title);
        if (withYear.matches()) {
            title = withYear.group(1).trim();
            yearHint = Integer.parseInt(withYear.group(2));
        }
        title = title.replaceAll("^[`*\\\"'“”]+|[`*\\\"'“”]+$", "").trim();
        if (plan.castFromTitle != null
                && SmartSearch.normalize(title).equals(SmartSearch.normalize(plan.castFromTitle))) {
            return;
        }
        plan.addTitleQuery(title);
        if (yearHint >= 1880 && yearHint <= 2200) {
            plan.titleQueryYears.put(SmartSearch.normalize(title), Integer.toString(yearHint));
        }
    }

    private static void appendGenres(SmartSearch.Plan plan, JSONArray values) {
        if (values == null) {
            return;
        }
        for (int index = 0; index < values.length() && plan.genres.size() < 6; index++) {
            String genre = SmartSearch.canonicalGenre(values.optString(index, null));
            if (genre != null) {
                plan.genres.add(genre);
            }
        }
    }

    private static void appendTerms(
            java.util.Set<String> output,
            JSONArray values,
            int limit) {
        if (values == null) {
            return;
        }
        for (int index = 0; index < values.length() && output.size() < limit; index++) {
            String value = cleanText(values.optString(index, null), 60);
            if (value != null) {
                output.add(value);
            }
        }
    }

    private static int safeInteger(
            JSONObject object,
            String[] keys,
            int fallback,
            int minimum,
            int maximum) {
        for (String key : keys) {
            if (!object.has(key) || object.isNull(key)) {
                continue;
            }
            int value = object.optInt(key, fallback);
            return value >= minimum && value <= maximum ? value : fallback;
        }
        return fallback;
    }

    static JSONObject parseJsonObject(String content) throws JSONException {
        String cleaned = content.trim();
        if (cleaned.startsWith("```")) {
            cleaned = cleaned.replaceFirst("(?s)^```(?:json)?\\s*", "")
                    .replaceFirst("(?s)\\s*```$", "").trim();
        }
        try {
            return new JSONObject(cleaned);
        } catch (JSONException ignored) {
            // Some models surround the JSON with a sentence or another fenced block.
        }
        for (int start = cleaned.indexOf('{'); start >= 0;
             start = cleaned.indexOf('{', start + 1)) {
            int end = balancedObjectEnd(cleaned, start);
            if (end <= start) {
                continue;
            }
            try {
                return new JSONObject(cleaned.substring(start, end + 1));
            } catch (JSONException ignored) {
                // Try the next object in the response.
            }
        }
        throw new JSONException("No JSON object");
    }

    static JSONObject responsePlanObject(JSONObject response) {
        List<String> primary = new ArrayList<>();
        List<String> reasoningFallback = new ArrayList<>();
        appendText(primary, response.opt("output_text"));
        appendText(primary, response.opt("output"));

        JSONArray choices = response.optJSONArray("choices");
        if (choices != null) {
            for (int choiceIndex = 0; choiceIndex < choices.length(); choiceIndex++) {
                JSONObject choice = choices.optJSONObject(choiceIndex);
                if (choice == null) {
                    continue;
                }
                appendText(primary, choice.opt("text"));
                JSONObject message = choice.optJSONObject("message");
                if (message == null) {
                    message = choice.optJSONObject("delta");
                }
                if (message == null) {
                    continue;
                }
                appendText(primary, message.opt("content"));
                appendToolArguments(primary, message.optJSONArray("tool_calls"));
                appendText(reasoningFallback, message.opt("reasoning"));
                appendText(reasoningFallback, message.opt("reasoning_details"));
            }
        }

        JSONObject parsed = firstSearchPlan(primary);
        return parsed == null ? firstSearchPlan(reasoningFallback) : parsed;
    }

    private static JSONObject firstSearchPlan(List<String> candidates) {
        JSONObject fallback = null;
        for (String candidate : candidates) {
            try {
                JSONObject object = unwrapPlan(parseJsonObject(candidate));
                if (object != null && hasPlanFields(object)) {
                    if (firstArray(object, TITLE_KEYS) != null) {
                        return object;
                    }
                    if (fallback == null) {
                        fallback = object;
                    }
                }
            } catch (JSONException ignored) {
                // Continue through all provider response variants.
            }
        }
        return fallback;
    }

    private static void appendText(List<String> output, Object raw) {
        if (raw instanceof String) {
            String text = ((String) raw).trim();
            if (!text.isEmpty()) {
                output.add(text);
            }
            return;
        }
        if (raw instanceof JSONArray) {
            JSONArray parts = (JSONArray) raw;
            for (int index = 0; index < parts.length(); index++) {
                appendText(output, parts.opt(index));
            }
            return;
        }
        if (!(raw instanceof JSONObject)) {
            return;
        }
        JSONObject object = (JSONObject) raw;
        if (hasPlanFields(object)) {
            output.add(object.toString());
            return;
        }
        appendText(output, object.opt("text"));
        appendText(output, object.opt("value"));
        appendText(output, object.opt("content"));
        appendText(output, object.opt("output_text"));
        appendText(output, object.opt("arguments"));
    }

    private static void appendToolArguments(List<String> output, JSONArray toolCalls) {
        if (toolCalls == null) {
            return;
        }
        for (int index = 0; index < toolCalls.length(); index++) {
            JSONObject call = toolCalls.optJSONObject(index);
            JSONObject function = call == null ? null : call.optJSONObject("function");
            if (function != null) {
                appendText(output, function.opt("arguments"));
            }
        }
    }

    private static JSONObject unwrapPlan(JSONObject object) {
        if (object == null || firstArray(object, TITLE_KEYS) != null) {
            return object;
        }
        String[] wrapperKeys = {"search_plan", "searchPlan", "plan", "result", "output"};
        for (String key : wrapperKeys) {
            Object wrapped = object.opt(key);
            if (wrapped instanceof JSONObject) {
                JSONObject plan = unwrapPlan((JSONObject) wrapped);
                if (plan != null && hasPlanFields(plan)) {
                    return plan;
                }
            } else if (wrapped instanceof String) {
                try {
                    JSONObject plan = unwrapPlan(parseJsonObject((String) wrapped));
                    if (plan != null && hasPlanFields(plan)) {
                        return plan;
                    }
                } catch (JSONException ignored) {
                    // Continue through wrapper aliases.
                }
            }
        }
        return hasPlanFields(object) ? object : null;
    }

    private static boolean hasPlanFields(JSONObject object) {
        String[] keys = {
                "title_queries", "titleQueries", "titles", "recommendations", "suggestions",
                "search_queries", "queries", "movies", "films", "title_query", "title",
                "media_type", "mediaType", "genres", "genre", "keywords", "themes",
                "excluded_keywords", "excludedKeywords", "people", "cast", "actors",
                "similar_to", "similarTo", "min_year", "minYear", "max_year", "maxYear",
                "min_rating", "minRating", "max_runtime_minutes", "maxRuntimeMinutes",
                "only_in_library", "onlyInLibrary"
        };
        for (String key : keys) {
            if (object.has(key)) {
                return true;
            }
        }
        return false;
    }

    private static int balancedObjectEnd(String value, int start) {
        int depth = 0;
        boolean quoted = false;
        boolean escaped = false;
        for (int index = start; index < value.length(); index++) {
            char character = value.charAt(index);
            if (quoted) {
                if (escaped) {
                    escaped = false;
                } else if (character == '\\') {
                    escaped = true;
                } else if (character == '"') {
                    quoted = false;
                }
                continue;
            }
            if (character == '"') {
                quoted = true;
            } else if (character == '{') {
                depth++;
            } else if (character == '}' && --depth == 0) {
                return index;
            }
        }
        return -1;
    }

    private static JSONArray firstArray(JSONObject object, String... keys) {
        for (String key : keys) {
            Object value = object.opt(key);
            if (value instanceof JSONArray) {
                if (((JSONArray) value).length() > 0) {
                    return (JSONArray) value;
                }
                continue;
            }
            if (value instanceof JSONObject) {
                return new JSONArray().put(value);
            }
            if (value instanceof String && !((String) value).trim().isEmpty()) {
                return new JSONArray().put(value);
            }
        }
        return null;
    }

    private static String firstString(JSONObject object, String... keys) {
        for (String key : keys) {
            String value = object.optString(key, null);
            if (value != null && !value.trim().isEmpty() && !"null".equalsIgnoreCase(value)) {
                return value;
            }
        }
        return null;
    }

    private static String completionError(JSONObject response) {
        JSONObject error = response.optJSONObject("error");
        String message = error == null ? null : cleanText(error.optString("message", null), 160);
        if (message != null) {
            return message;
        }
        JSONArray choices = response.optJSONArray("choices");
        JSONObject choice = choices == null ? null : choices.optJSONObject(0);
        JSONObject choiceError = choice == null ? null : choice.optJSONObject("error");
        return choiceError == null
                ? null : cleanText(choiceError.optString("message", null), 160);
    }

    private static String providerError(int status, String body) {
        String detail = null;
        try {
            JSONObject response = new JSONObject(body);
            Object errorValue = response.opt("error");
            if (errorValue instanceof JSONObject) {
                detail = ((JSONObject) errorValue).optString("message", null);
            } else if (errorValue instanceof String) {
                detail = (String) errorValue;
            }
        } catch (JSONException ignored) {
            // Use a safe generic message below.
        }
        if (status == 401 || status == 403) {
            return "The AI provider rejected this API key. Check AI settings.";
        }
        if (status == 402) {
            return "The selected AI model is not free or the provider account needs credit.";
        }
        if (status == 429) {
            return "The free AI limit has been reached. Private Smart Search will be used.";
        }
        String cleaned = cleanText(detail, 160);
        return cleaned == null
                ? "The AI provider failed (HTTP " + status + "). Private Smart Search will be used."
                : "AI provider: " + cleaned;
    }

    private static String readUtf8(InputStream raw) throws IOException, AiSearchException {
        try (InputStream input = new BufferedInputStream(raw);
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096];
            int total = 0;
            int count;
            while ((count = input.read(buffer)) != -1) {
                total += count;
                if (total > MAX_RESPONSE_BYTES) {
                    throw new AiSearchException("The AI response was unexpectedly large.");
                }
                output.write(buffer, 0, count);
            }
            return output.toString(StandardCharsets.UTF_8.name());
        }
    }

    private static String cleanEnum(String value) {
        return value == null ? null : value.trim().toLowerCase(Locale.ROOT);
    }

    private static String cleanText(String value, int limit) {
        if (value == null) {
            return null;
        }
        String cleaned = value.replace('\n', ' ').replace('\r', ' ')
                .replaceAll("\\s+", " ").trim();
        if (cleaned.isEmpty() || "null".equalsIgnoreCase(cleaned)) {
            return null;
        }
        return cleaned.length() > limit ? cleaned.substring(0, limit).trim() : cleaned;
    }
}
