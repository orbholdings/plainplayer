package com.plainplayer.app;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Private, deterministic natural-language parser and ranker used before optional online AI. */
final class SmartSearch {
    static final int MAX_TITLE_QUERIES = 20;
    private static final int MAX_SUPPLEMENTAL_QUERIES = 3;
    private static final Pattern QUOTED = Pattern.compile("[\\\"“”']([^\\\"“”']{2,80})[\\\"“”']");
    private static final Pattern DECADE = Pattern.compile("(?i)\\b((?:19|20)\\d)0s\\b");
    private static final Pattern SHORT_DECADE = Pattern.compile("(?i)\\b([2-9]0)s\\b");
    private static final Pattern FROM_YEAR = Pattern.compile(
            "(?i)\\b(from|since|after|newer than)\\s+((?:19|20)\\d{2})\\b");
    private static final Pattern BEFORE_YEAR = Pattern.compile(
            "(?i)\\b(before|older than|up to)\\s+((?:19|20)\\d{2})\\b");
    private static final Pattern BETWEEN_YEARS = Pattern.compile(
            "(?i)\\b(?:between|from)\\s+((?:19|20)\\d{2})\\s+(?:and|to|-)\\s+((?:19|20)\\d{2})\\b");
    private static final Pattern LAST_YEARS = Pattern.compile(
            "(?i)\\b(?:last|past)\\s+(\\d{1,2})\\s+years?\\b");
    private static final Pattern RATING = Pattern.compile(
            "(?i)\\b(?:rated|rating|imdb)?\\s*(?:over|above|at least|>=|more than)\\s*([0-9](?:\\.[0-9])?)\\b");
    private static final Pattern RUNTIME = Pattern.compile(
            "(?i)\\b(?:under|below|less than|max(?:imum)?|no more than)\\s*(\\d{2,3})\\s*(?:minutes?|mins?|min)\\b");
    private static final Pattern LIKE = Pattern.compile(
            "(?i)\\b(?:(?:something|more)\\s+like|similar to)\\s+(.{2,90})$");
    private static final Pattern PERSON = Pattern.compile(
            "(?i)\\b(?:starring|featuring|with)\\s+([a-z][a-z .'-]{2,60}?)(?=\\s+(?:from|after|before|under|over|but|and not)\\b|[,;]|$)");
    private static final Pattern CAST_FROM = Pattern.compile(
            "(?i)\\b(?:actor|actress|actors|actresses|cast|star|stars)\\s+(?:from|in|of)\\s+(.{2,90})$");

    private static final Map<String, String[]> GENRE_TERMS;
    private static final Set<String> STOP_WORDS;

    static {
        Map<String, String[]> genres = new LinkedHashMap<>();
        genres.put("Comedy", new String[]{"comedy", "comedies", "funny", "laugh", "lighthearted", "sitcom"});
        genres.put("Sci-Fi", new String[]{"sci fi", "sci-fi", "science fiction", "space", "futuristic"});
        genres.put("Horror", new String[]{"horror", "scary", "frightening", "creepy"});
        genres.put("Thriller", new String[]{"thriller", "suspense", "tense", "edge of my seat"});
        genres.put("Action", new String[]{"action", "explosions", "fight scenes"});
        genres.put("Adventure", new String[]{"adventure", "quest", "epic journey"});
        genres.put("Drama", new String[]{"drama", "dramatic", "emotional"});
        genres.put("Romance", new String[]{"romance", "romantic", "love story", "date night"});
        genres.put("Fantasy", new String[]{"fantasy", "magic", "magical", "dragons"});
        genres.put("Animation", new String[]{"animation", "animated", "cartoon"});
        genres.put("Family", new String[]{"family", "family friendly", "for the kids", "children"});
        genres.put("Crime", new String[]{"crime", "gangster", "mafia", "police", "detective"});
        genres.put("Mystery", new String[]{"mystery", "whodunit", "murder mystery"});
        genres.put("Documentary", new String[]{"documentary", "true story", "real life", "non fiction", "non-fiction"});
        genres.put("Western", new String[]{"western", "cowboy", "wild west"});
        genres.put("War", new String[]{"war", "military", "army", "soldiers"});
        genres.put("History", new String[]{"history", "historical", "period piece"});
        genres.put("Music", new String[]{"music", "musical", "concert"});
        genres.put("Sport", new String[]{"sport", "sports", "football", "racing"});
        genres.put("Reality-TV", new String[]{"reality", "reality tv", "reality-tv"});
        genres.put("Anime", new String[]{"anime", "manga"});
        GENRE_TERMS = Collections.unmodifiableMap(genres);

        Set<String> stops = new LinkedHashSet<>();
        Collections.addAll(stops,
                "a", "an", "and", "any", "anything", "about", "be", "can", "could",
                "do", "for", "from", "give", "good", "have", "i", "in", "is", "it",
                "me", "movie", "movies", "film", "films", "my", "of", "on", "or", "please", "recommend",
                "recommendation", "series", "show", "shows", "something", "that", "the",
                "to", "tv", "want", "watch", "with", "would", "you", "actor", "actress",
                "actors", "actresses", "cast", "star", "stars", "find", "looking",
                "last", "past", "between", "short", "not", "too", "long", "quick",
                "less", "than", "no", "more", "maximum", "max", "least", "at",
                "great", "reviews", "critically", "acclaimed", "only", "just", "now",
                "some", "one", "best", "popular", "top", "trending", "all", "different",
                "every", "each", "various", "kind", "kinds", "franchise", "franchises",
                "universe", "spin", "off", "offs", "spinoff", "spinoffs");
        STOP_WORDS = Collections.unmodifiableSet(stops);
    }

    static final class Plan {
        final String originalQuery;
        final List<String> titleQueries = new ArrayList<>();
        final Map<String, String> titleQueryYears = new LinkedHashMap<>();
        final LinkedHashSet<String> genres = new LinkedHashSet<>();
        final LinkedHashSet<String> keywords = new LinkedHashSet<>();
        final LinkedHashSet<String> excludedKeywords = new LinkedHashSet<>();
        final LinkedHashSet<String> people = new LinkedHashSet<>();
        String mediaType;
        String similarTo;
        String castFromTitle;
        int minYear;
        int maxYear;
        double minRating;
        int maxRuntimeMinutes;
        boolean onlyLibrary;
        boolean directTitleSearch;
        boolean conversational;
        boolean broadDiscovery;
        boolean onlineEnhanced;
        String explanation;

        Plan(String originalQuery) {
            this.originalQuery = cleanQuery(originalQuery);
        }

        Plan copy() {
            Plan copy = new Plan(originalQuery);
            copy.titleQueries.addAll(titleQueries);
            copy.titleQueryYears.putAll(titleQueryYears);
            copy.genres.addAll(genres);
            copy.keywords.addAll(keywords);
            copy.excludedKeywords.addAll(excludedKeywords);
            copy.people.addAll(people);
            copy.mediaType = mediaType;
            copy.similarTo = similarTo;
            copy.castFromTitle = castFromTitle;
            copy.minYear = minYear;
            copy.maxYear = maxYear;
            copy.minRating = minRating;
            copy.maxRuntimeMinutes = maxRuntimeMinutes;
            copy.onlyLibrary = onlyLibrary;
            copy.directTitleSearch = directTitleSearch;
            copy.conversational = conversational;
            copy.broadDiscovery = broadDiscovery;
            copy.onlineEnhanced = onlineEnhanced;
            copy.explanation = explanation;
            return copy;
        }

        boolean shouldUseOnlineAi() {
            return conversational || similarTo != null || !genres.isEmpty()
                    || !people.isEmpty() || minYear > 0 || maxYear > 0
                    || minRating > 0d || maxRuntimeMinutes > 0 || onlyLibrary;
        }

        boolean needsDetails() {
            return similarTo != null || !genres.isEmpty() || !people.isEmpty()
                    || !keywords.isEmpty() || !excludedKeywords.isEmpty()
                    || minRating > 0d || maxRuntimeMinutes > 0;
        }

        void addTitleQuery(String value) {
            String cleaned = cleanPhrase(value, 90);
            if (cleaned == null) {
                return;
            }
            for (String existing : titleQueries) {
                if (existing.equalsIgnoreCase(cleaned)) {
                    return;
                }
            }
            if (titleQueries.size() < MAX_TITLE_QUERIES) {
                titleQueries.add(cleaned);
            }
        }
    }

    private SmartSearch() {
    }

    static String cleanQuery(String value) {
        return value == null ? "" : Normalizer.normalize(value, Normalizer.Form.NFKC)
                .replaceAll("\\p{Cf}", "")
                .replaceAll("[\\p{Z}\\s]+", " ").trim();
    }

    static Plan parse(String query) {
        return parse(query, Calendar.getInstance().get(Calendar.YEAR));
    }

    static Plan parse(String query, int currentYear) {
        Plan plan = new Plan(query);
        String original = plan.originalQuery;
        String lowered = normalize(original);
        if (lowered.isEmpty()) {
            return plan;
        }

        boolean naturalCue = containsAny(lowered,
                "show me", "find me", "recommend", "something", "i want", "i feel like",
                "what should", "any good", "similar to", " like ", "in my library",
                "ready now", "highly rated", "short movie", "short film", "popular",
                "movies", "films", "tv shows", "franchise", "franchises", "spin off",
                "spin offs", "spinoff", "spinoffs");

        if (containsAny(lowered, "tv series", "series", "tv show", "tv shows",
                "episode", "episodes", "sitcom", "sitcoms")) {
            plan.mediaType = "series";
        } else if (containsAny(lowered, "movie", "movies", "film", "films", "cinema")) {
            plan.mediaType = "movie";
        }

        for (Map.Entry<String, String[]> entry : GENRE_TERMS.entrySet()) {
            for (String term : entry.getValue()) {
                if (containsPhrase(lowered, term)) {
                    plan.genres.add(entry.getKey());
                    naturalCue = true;
                    break;
                }
            }
        }

        Matcher range = BETWEEN_YEARS.matcher(lowered);
        if (range.find()) {
            plan.minYear = parseInt(range.group(1));
            plan.maxYear = parseInt(range.group(2));
            if (plan.minYear > plan.maxYear) {
                int swap = plan.minYear;
                plan.minYear = plan.maxYear;
                plan.maxYear = swap;
            }
            naturalCue = true;
        } else {
            Matcher from = FROM_YEAR.matcher(lowered);
            if (from.find()) {
                plan.minYear = parseInt(from.group(2));
                if ("after".equals(from.group(1)) || "newer than".equals(from.group(1))) {
                    plan.minYear++;
                }
                naturalCue = true;
            }
            Matcher before = BEFORE_YEAR.matcher(lowered);
            if (before.find()) {
                plan.maxYear = parseInt(before.group(2));
                if ("before".equals(before.group(1)) || "older than".equals(before.group(1))) {
                    plan.maxYear--;
                }
                naturalCue = true;
            }
        }

        Matcher decade = DECADE.matcher(lowered);
        if (decade.find()) {
            int start = parseInt(decade.group(1)) * 10;
            plan.minYear = start;
            plan.maxYear = start + 9;
            naturalCue = true;
        } else {
            Matcher shortDecade = SHORT_DECADE.matcher(lowered);
            if (shortDecade.find()) {
                int shortYear = parseInt(shortDecade.group(1));
                int start = shortYear >= 30 ? 1900 + shortYear : 2000 + shortYear;
                plan.minYear = start;
                plan.maxYear = start + 9;
                naturalCue = true;
            }
        }

        Matcher lastYears = LAST_YEARS.matcher(lowered);
        if (lastYears.find()) {
            int years = Math.min(50, Math.max(1, parseInt(lastYears.group(1))));
            plan.minYear = currentYear - years + 1;
            plan.maxYear = currentYear;
            naturalCue = true;
        } else if (containsAny(lowered, "recent", "new release", "newer", "latest")) {
            plan.minYear = currentYear - 5;
            plan.maxYear = currentYear + 1;
            naturalCue = true;
        }

        Matcher rating = RATING.matcher(lowered);
        if (rating.find()) {
            plan.minRating = clampDouble(parseDouble(rating.group(1)), 0d, 10d);
            naturalCue = true;
        } else if (containsAny(lowered, "highly rated", "great reviews", "critically acclaimed")) {
            plan.minRating = 7.5d;
            naturalCue = true;
        }

        Matcher runtime = RUNTIME.matcher(lowered);
        if (runtime.find()) {
            plan.maxRuntimeMinutes = Math.min(600, Math.max(20, parseInt(runtime.group(1))));
            naturalCue = true;
        } else if (containsAny(lowered, "short movie", "short film", "not too long", "quick watch")) {
            plan.maxRuntimeMinutes = 105;
            naturalCue = true;
        }

        plan.onlyLibrary = containsAny(lowered,
                "in my library", "already in torbox", "ready now", "already have",
                "already downloaded", "from my torbox");
        naturalCue |= plan.onlyLibrary;

        Matcher like = LIKE.matcher(original);
        if (like.find()) {
            plan.similarTo = trimAtClause(like.group(1));
            plan.addTitleQuery(plan.similarTo);
            naturalCue = true;
        }

        Matcher person = PERSON.matcher(original);
        while (person.find() && plan.people.size() < 4) {
            String name = cleanPhrase(person.group(1), 60);
            if (name != null && !name.toLowerCase(Locale.ROOT).matches(
                    "(?:(?:the|an?|any) )?(?:actor|actress|actors|actresses|cast|star|stars)(?: .*)?")) {
                plan.people.add(name);
                naturalCue = true;
            }
        }

        Matcher castFrom = CAST_FROM.matcher(original);
        if (castFrom.find()) {
            plan.castFromTitle = trimAtClause(castFrom.group(1));
            naturalCue = true;
        }

        Matcher quoted = QUOTED.matcher(original);
        if (quoted.find()) {
            if (plan.castFromTitle == null
                    || !normalize(plan.castFromTitle).equals(normalize(quoted.group(1)))) {
                plan.addTitleQuery(quoted.group(1));
                plan.directTitleSearch = !naturalCue;
            }
        }

        plan.conversational = naturalCue;
        plan.broadDiscovery = naturalCue;
        if (plan.titleQueries.isEmpty() && !naturalCue) {
            plan.addTitleQuery(original);
            plan.directTitleSearch = true;
        }

        if (naturalCue) {
            collectKeywords(plan, lowered);
        }
        plan.explanation = localExplanation(plan);
        return plan;
    }

    static String canonicalGenre(String value) {
        String normalized = normalize(value);
        if (normalized.isEmpty()) {
            return null;
        }
        for (Map.Entry<String, String[]> entry : GENRE_TERMS.entrySet()) {
            if (normalize(entry.getKey()).equals(normalized)) {
                return entry.getKey();
            }
            for (String term : entry.getValue()) {
                if (normalize(term).equals(normalized)) {
                    return entry.getKey();
                }
            }
        }
        return cleanPhrase(value, 40);
    }

    static List<String> catalogueQueries(Plan plan) {
        List<String> queries = new ArrayList<>();
        if (!plan.onlineEnhanced && plan.titleQueries.isEmpty() && plan.similarTo == null) {
            for (String keyword : plan.keywords) {
                queries.add(keyword);
                if (queries.size() >= 2) {
                    break;
                }
            }
        }
        return queries;
    }

    static boolean shouldBroadenRecommendations(Plan plan) {
        return plan != null
                && plan.onlineEnhanced
                && plan.broadDiscovery
                && plan.similarTo == null
                && plan.castFromTitle == null
                && plan.people.isEmpty();
    }

    static List<String> supplementalCatalogueQueries(Plan plan) {
        if (!shouldBroadenRecommendations(plan)) {
            return Collections.emptyList();
        }
        LinkedHashSet<String> queries = new LinkedHashSet<>();
        List<String> topics = new ArrayList<>();
        for (String keyword : plan.keywords) {
            String cleaned = cleanPhrase(keyword, 60);
            if (cleaned != null) {
                topics.add(cleaned);
            }
            if (topics.size() >= 4) {
                break;
            }
        }
        if (topics.size() > 1) {
            queries.add(joinList(topics.subList(0, Math.min(2, topics.size())))
                    .replace(", ", " "));
        }
        if (topics.size() > 2) {
            queries.add(joinList(topics).replace(", ", " "));
        }
        queries.addAll(topics);
        List<String> selected = new ArrayList<>();
        for (String query : queries) {
            selected.add(query);
            if (selected.size() >= MAX_SUPPLEMENTAL_QUERIES) {
                break;
            }
        }
        return selected;
    }

    static int score(
            Plan plan,
            String title,
            String year,
            String description,
            String mediaType,
            List<String> genres,
            List<String> cast,
            String runtime,
            String rating) {
        int score = 100;
        String searchable = normalize(join(title, year, description, joinList(genres), joinList(cast)));
        int candidateYear = firstYear(year);
        if (plan.mediaType != null) {
            if (!plan.mediaType.equalsIgnoreCase(mediaType)) {
                return Integer.MIN_VALUE;
            }
            score += 12;
        }
        if (plan.minYear > 0 && (candidateYear <= 0 || candidateYear < plan.minYear)) {
            return Integer.MIN_VALUE;
        }
        if (plan.maxYear > 0 && (candidateYear <= 0 || candidateYear > plan.maxYear)) {
            return Integer.MIN_VALUE;
        }
        if ((plan.minYear > 0 || plan.maxYear > 0) && candidateYear > 0) {
            score += 18;
        }

        double candidateRating = parseDouble(rating);
        if (plan.minRating > 0d && candidateRating + 0.001d < plan.minRating) {
            return Integer.MIN_VALUE;
        }
        if (candidateRating > 0d) {
            score += Math.min(20, (int) Math.round(candidateRating * 2d));
        }

        int runtimeMinutes = runtimeMinutes(runtime);
        if (plan.maxRuntimeMinutes > 0
                && (runtimeMinutes <= 0 || runtimeMinutes > plan.maxRuntimeMinutes)) {
            return Integer.MIN_VALUE;
        }
        if (plan.maxRuntimeMinutes > 0 && runtimeMinutes > 0) {
            score += 12;
        }

        String genreText = normalize(joinList(genres));
        boolean genreMatch = false;
        for (String wanted : plan.genres) {
            if (genreText.contains(normalize(wanted))) {
                genreMatch = true;
                score += 30;
            } else if (genres != null && !genres.isEmpty()) {
                score -= 16;
            }
        }
        boolean personMatch = false;
        String castText = normalize(joinList(cast));
        for (String person : plan.people) {
            if (containsPhrase(castText, person)) {
                personMatch = true;
                score += 35;
            } else if (cast != null && !cast.isEmpty()) {
                score -= 12;
            }
        }
        boolean keywordMatch = false;
        for (String keyword : plan.keywords) {
            if (containsPhrase(searchable, keyword)) {
                keywordMatch = true;
                score += 9;
            }
        }
        for (String excluded : plan.excludedKeywords) {
            if (searchable.contains(normalize(excluded))) {
                return Integer.MIN_VALUE;
            }
        }
        boolean titleMatch = false;
        for (String query : plan.titleQueries) {
            String normalizedQuery = normalize(query);
            String normalizedTitle = normalize(title);
            if (normalizedTitle.equals(normalizedQuery)) {
                titleMatch = true;
                score += 120;
            } else if (normalizedTitle.contains(normalizedQuery)
                    || normalizedQuery.contains(normalizedTitle)) {
                titleMatch = true;
                score += 55;
            }
        }
        if (!plan.onlineEnhanced) {
            // Catalogue popularity alone is not evidence that a description matched.
            // Missing cast details cannot satisfy an explicit cast constraint.
            if (!plan.people.isEmpty() && !personMatch) {
                return Integer.MIN_VALUE;
            }
            if (!plan.keywords.isEmpty() && !keywordMatch && !titleMatch) {
                return Integer.MIN_VALUE;
            }
            if (!plan.genres.isEmpty() && !genreMatch && !titleMatch) {
                return Integer.MIN_VALUE;
            }
        }
        return score;
    }

    static String matchReason(
            Plan plan,
            String year,
            List<String> genres,
            String runtime,
            String rating) {
        List<String> reasons = new ArrayList<>();
        if (plan.onlineEnhanced) {
            reasons.add("AI PICK");
        } else if (plan.similarTo != null) {
            reasons.add("SIMILAR MATCH");
        } else {
            reasons.add("SMART MATCH");
        }
        for (String wanted : plan.genres) {
            if (containsIgnoreCase(genres, wanted)) {
                reasons.add(wanted);
                break;
            }
        }
        double parsedRating = parseDouble(rating);
        if (parsedRating > 0d) {
            reasons.add(formatRating(parsedRating) + " IMDb");
        } else if (year != null && !year.trim().isEmpty()) {
            reasons.add(year.trim());
        }
        int minutes = runtimeMinutes(runtime);
        if (minutes > 0 && reasons.size() < 4) {
            reasons.add(minutes + " min");
        }
        StringBuilder result = new StringBuilder();
        for (String reason : reasons) {
            if (result.length() > 0) {
                result.append("  •  ");
            }
            result.append(reason);
        }
        return result.toString();
    }

    static String normalize(String value) {
        if (value == null) {
            return "";
        }
        return value.toLowerCase(Locale.ROOT)
                .replace('’', '\'')
                .replaceAll("[^a-z0-9]+", " ")
                .trim()
                .replaceAll("\\s+", " ");
    }

    static int runtimeMinutes(String value) {
        if (value == null) {
            return 0;
        }
        String lowered = value.toLowerCase(Locale.ROOT);
        Matcher hours = Pattern.compile("(\\d+)\\s*h").matcher(lowered);
        Matcher minutes = Pattern.compile("(\\d+)\\s*m").matcher(lowered);
        int total = 0;
        if (hours.find()) {
            total += parseInt(hours.group(1)) * 60;
        }
        if (minutes.find()) {
            total += parseInt(minutes.group(1));
        }
        if (total > 0) {
            return total;
        }
        Matcher number = Pattern.compile("(\\d{1,3})").matcher(lowered);
        return number.find() ? parseInt(number.group(1)) : 0;
    }

    private static void collectKeywords(Plan plan, String lowered) {
        String cleaned = lowered;
        if (plan.castFromTitle != null) {
            cleaned = cleaned.replace(normalize(plan.castFromTitle), " ");
        }
        if (plan.similarTo != null) {
            cleaned = cleaned.replace(normalize(plan.similarTo), " ");
        }
        for (String person : plan.people) {
            cleaned = cleaned.replace(normalize(person), " ");
        }
        for (String[] terms : GENRE_TERMS.values()) {
            for (String term : terms) {
                cleaned = cleaned.replace(normalize(term), " ");
            }
        }
        cleaned = cleaned.replaceAll("\\b(?:19|20)\\d{2}s?\\b", " ")
                .replaceAll("\\b\\d{1,3}\\b", " ")
                .replaceAll("\\b(?:under|over|above|below|after|before|since|from|years?|minutes?|mins?|rated|rating|imdb|highly|latest|recent|newer|older|library|torbox|ready|already|similar|like|starring|featuring)\\b", " ")
                .replaceAll("\\s+", " ").trim();
        for (String term : cleaned.split(" ")) {
            if (term.length() >= 3 && !STOP_WORDS.contains(term) && plan.keywords.size() < 8) {
                plan.keywords.add(term);
            }
        }
    }

    private static String localExplanation(Plan plan) {
        List<String> parts = new ArrayList<>();
        if (plan.mediaType != null) {
            parts.add("movie".equals(plan.mediaType) ? "movies" : "series");
        }
        if (!plan.genres.isEmpty()) {
            parts.add(joinList(new ArrayList<>(plan.genres)));
        }
        if (plan.minYear > 0 || plan.maxYear > 0) {
            parts.add(yearRange(plan.minYear, plan.maxYear));
        }
        if (plan.minRating > 0d) {
            parts.add("IMDb " + formatRating(plan.minRating) + "+");
        }
        if (plan.maxRuntimeMinutes > 0) {
            parts.add("under " + plan.maxRuntimeMinutes + " min");
        }
        if (plan.onlyLibrary) {
            parts.add("already in TorBox");
        }
        if (plan.similarTo != null) {
            parts.add("like " + plan.similarTo);
        }
        if (plan.castFromTitle != null) {
            parts.add("cast from " + plan.castFromTitle);
        }
        if (parts.isEmpty()) {
            return plan.directTitleSearch ? "Title search" : "Private smart search";
        }
        return "Looking for " + joinList(parts);
    }

    private static String yearRange(int min, int max) {
        if (min > 0 && max > 0) {
            return min + "–" + max;
        }
        if (min > 0) {
            return min + " onwards";
        }
        return "up to " + max;
    }

    private static String trimAtClause(String value) {
        String cleaned = cleanPhrase(value, 90);
        if (cleaned == null) {
            return null;
        }
        return cleaned.replaceFirst(
                "(?i)\\s+(?:but|from|after|before|under|over|that is|which is)\\s+.*$", "")
                .trim();
    }

    private static String cleanPhrase(String value, int maximumLength) {
        if (value == null) {
            return null;
        }
        String cleaned = value.replaceAll("\\s+", " ").trim();
        cleaned = cleaned.replaceAll("^[\\\"'“”]+|[\\\"'“”.,;:!?]+$", "").trim();
        if (cleaned.length() < 2) {
            return null;
        }
        return cleaned.length() > maximumLength
                ? cleaned.substring(0, maximumLength).trim() : cleaned;
    }

    private static boolean containsPhrase(String text, String phrase) {
        String normalizedText = " " + normalize(text) + " ";
        String normalizedPhrase = " " + normalize(phrase) + " ";
        return normalizedText.contains(normalizedPhrase);
    }

    private static boolean containsAny(String text, String... phrases) {
        for (String phrase : phrases) {
            if (containsPhrase(text, phrase)) {
                return true;
            }
        }
        return false;
    }

    private static boolean containsIgnoreCase(List<String> values, String wanted) {
        if (values == null || wanted == null) {
            return false;
        }
        String normalizedWanted = normalize(wanted);
        for (String value : values) {
            if (normalize(value).contains(normalizedWanted)) {
                return true;
            }
        }
        return false;
    }

    private static String join(String... values) {
        StringBuilder result = new StringBuilder();
        for (String value : values) {
            if (value == null || value.trim().isEmpty()) {
                continue;
            }
            if (result.length() > 0) {
                result.append(' ');
            }
            result.append(value);
        }
        return result.toString();
    }

    private static String joinList(List<String> values) {
        if (values == null || values.isEmpty()) {
            return "";
        }
        StringBuilder result = new StringBuilder();
        for (String value : values) {
            if (value == null || value.trim().isEmpty()) {
                continue;
            }
            if (result.length() > 0) {
                result.append(", ");
            }
            result.append(value.trim());
        }
        return result.toString();
    }

    private static int firstYear(String value) {
        if (value == null) {
            return 0;
        }
        Matcher matcher = Pattern.compile("(?:19|20)\\d{2}").matcher(value);
        return matcher.find() ? parseInt(matcher.group()) : 0;
    }

    private static int parseInt(String value) {
        try {
            return Integer.parseInt(value);
        } catch (Exception ignored) {
            return 0;
        }
    }

    private static double parseDouble(String value) {
        try {
            return value == null ? 0d : Double.parseDouble(value.trim());
        } catch (Exception ignored) {
            return 0d;
        }
    }

    private static double clampDouble(double value, double minimum, double maximum) {
        return Math.max(minimum, Math.min(maximum, value));
    }

    private static String formatRating(double value) {
        return String.format(Locale.ROOT, "%.1f", value);
    }
}
