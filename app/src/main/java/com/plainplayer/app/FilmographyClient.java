package com.plainplayer.app;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.json.JSONArray;
import org.json.JSONObject;
import org.json.JSONTokener;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Reads the complete public acting-credit tables, without a search-result or AI limit. */
final class FilmographyClient {
    static final String BASE = "https://www.themoviedb.org";
    private static final int MAX_PAGE_BYTES = 6 * 1024 * 1024;
    private static final Pattern PERSON_PATH = Pattern.compile("^/person/([0-9]+)(?:-[^/?#]*)?$");
    private static final Pattern CREDIT_PATH = Pattern.compile("^/(movie|tv)/([0-9]+)(?:-[^/?#]*)?$");
    private static final Pattern IMDB_PATH = Pattern.compile("^/title/(tt[0-9]{5,12})(?:/.*)?$");

    interface PageTransport {
        String get(String url) throws IOException;
    }

    static final class Person {
        final String id;
        final String name;
        final String knownFor;

        Person(String id, String name, String knownFor) {
            this.id = id;
            this.name = name;
            this.knownFor = knownFor;
        }

        String url() { return BASE + "/person/" + id + "?language=en-US"; }
    }

    static final class Credit {
        final String id;
        final String mediaType;
        final String title;
        final int year;
        final String character;

        Credit(String id, String mediaType, String title, int year, String character) {
            this.id = id;
            this.mediaType = mediaType;
            this.title = title;
            this.year = year;
            this.character = character;
        }

        String key() { return mediaType + ":" + id; }
        String url() {
            return BASE + ("series".equals(mediaType) ? "/tv/" : "/movie/")
                    + id + "?language=en-US";
        }
    }

    static final class Filmography {
        final Person person;
        final List<Credit> credits;

        Filmography(Person person, List<Credit> credits) {
            this.person = person;
            this.credits = Collections.unmodifiableList(new ArrayList<>(credits));
        }

        List<Credit> visible(String type, String query, boolean alphabetical) {
            String filter = normalise(query);
            List<Credit> matches = new ArrayList<>();
            for (Credit credit : credits) {
                if (credit.mediaType.equals(type)
                        && (filter.isEmpty() || normalise(credit.title).contains(filter))) {
                    matches.add(credit);
                }
            }
            Collections.sort(matches, (left, right) -> {
                int year = Integer.compare(right.year, left.year);
                int name = left.title.compareToIgnoreCase(right.title);
                return alphabetical ? (name != 0 ? name : year)
                        : (year != 0 ? year : name);
            });
            return matches;
        }

        int count(String type) {
            int count = 0;
            for (Credit credit : credits) if (type.equals(credit.mediaType)) count++;
            return count;
        }
    }

    private final PageTransport transport;

    FilmographyClient() { this(FilmographyClient::fetchPage); }
    FilmographyClient(PageTransport transport) { this.transport = transport; }

    List<Person> findPeople(String name) throws IOException {
        String clean = name == null ? "" : name.trim();
        if (clean.isEmpty() || clean.length() > 180) throw new IOException("Choose a cast member first.");
        String url = BASE + "/search/person?query="
                + URLEncoder.encode(clean, "UTF-8") + "&language=en-US";
        Document document = Jsoup.parse(transport.get(url), BASE);
        Element results = document.selectFirst("#person_results");
        if (results == null) throw unavailable();
        Map<String, Person> people = new LinkedHashMap<>();
        for (Element item : results.select(".item")) {
            Element link = item.selectFirst("a.result[data-media-type=person]");
            if (link == null) continue;
            Matcher path = PERSON_PATH.matcher(path(link.attr("href")));
            String personName = link.attr("title").trim();
            if (personName.isEmpty()) personName = link.text().trim();
            if (!path.matches() || personName.isEmpty()) continue;
            Element sub = item.selectFirst("p.sub");
            people.put(path.group(1), new Person(path.group(1), personName,
                    sub == null ? "" : sub.text()));
        }
        List<Person> exact = new ArrayList<>();
        for (Person person : people.values()) {
            if (sameName(person.name, clean)) exact.add(person);
        }
        // An ambiguous name is shown as a choice; never silently select the first person.
        return exact.isEmpty() ? new ArrayList<>(people.values()) : exact;
    }

    Filmography fetch(Person person) throws IOException {
        return parseFilmography(person, transport.get(person.url()));
    }

    static Filmography parseFilmography(Person person, String html) throws IOException {
        Document document = Jsoup.parse(html, BASE);
        Element acting = document.selectFirst("table.credits[data-department=Acting]");
        if (acting == null) throw unavailable();
        Map<String, Credit> credits = new LinkedHashMap<>();
        for (Element row : acting.select("table.credit_group tr")) {
            Element yearCell = row.selectFirst("td.year");
            Element role = row.selectFirst("td.role");
            if (yearCell == null || role == null) continue;
            Element link = role.selectFirst("a.tooltip[href]");
            if (link == null) continue;
            Matcher path = CREDIT_PATH.matcher(path(link.attr("href")));
            if (!path.matches() || link.text().trim().isEmpty()) continue;
            String type = "tv".equals(path.group(1)) ? "series" : "movie";
            int year = 0;
            String text = yearCell.text().trim();
            if (text.matches("[12][0-9]{3}")) year = Integer.parseInt(text);
            Element character = role.selectFirst(".character");
            Credit credit = new Credit(path.group(2), type, link.text().trim(), year,
                    character == null ? "" : character.text().trim());
            Credit previous = credits.get(credit.key());
            if (previous == null || credit.year > previous.year) credits.put(credit.key(), credit);
        }
        return new Filmography(person, new ArrayList<>(credits.values()));
    }

    TorBoxClient.DiscoveryTitle resolve(Credit credit) throws IOException {
        Document document = Jsoup.parse(transport.get(credit.url()), BASE);
        String imdbId = null;
        for (Element link : document.select("a[href]")) {
            imdbId = imdbId(link.absUrl("href"));
            if (imdbId != null) break;
        }
        // Mobile TMDB pages publish external identities in schema.org JSON-LD rather
        // than social-link anchors. Read title-level sameAs, never a cast person's link.
        if (imdbId == null) {
            for (Element script : document.select("script[type=application/ld+json]")) {
                try {
                    imdbId = structuredImdbId(new JSONTokener(script.data()).nextValue(), 0);
                    if (imdbId != null) break;
                } catch (Exception ignored) { }
            }
        }
        if (imdbId == null) {
            throw new IOException("This title has no IMDb link yet. You can still view its credits on TMDB.");
        }
        Element overview = document.selectFirst(".overview p");
        Element poster = document.selectFirst(".poster img, img.poster");
        String posterUrl = poster == null ? null : poster.absUrl("src");
        if (posterUrl != null && !posterUrl.startsWith("https://")) posterUrl = null;
        return new TorBoxClient.DiscoveryTitle(imdbId, credit.mediaType, credit.title,
                credit.year == 0 ? null : Integer.toString(credit.year),
                overview == null ? null : overview.text(), posterUrl, null);
    }

    private static String imdbId(String address) {
        try {
            URL url = new URL(address);
            if (!"imdb.com".equalsIgnoreCase(url.getHost())
                    && !"www.imdb.com".equalsIgnoreCase(url.getHost())) return null;
            Matcher match = IMDB_PATH.matcher(url.getPath());
            return match.matches() ? match.group(1) : null;
        } catch (Exception error) { return null; }
    }

    private static String structuredImdbId(Object data, int depth) {
        if (depth > 6) return null;
        if (data instanceof JSONArray) {
            JSONArray items = (JSONArray) data;
            for (int index = 0; index < items.length(); index++) {
                String id = structuredImdbId(items.opt(index), depth + 1);
                if (id != null) return id;
            }
        } else if (data instanceof JSONObject) {
            JSONObject item = (JSONObject) data;
            String type = item.optString("@type");
            if ("Movie".equals(type) || "TVSeries".equals(type)) {
                Object sameAs = item.opt("sameAs");
                if (sameAs instanceof String) return imdbId((String) sameAs);
                if (sameAs instanceof JSONArray) {
                    JSONArray links = (JSONArray) sameAs;
                    for (int index = 0; index < links.length(); index++) {
                        String id = imdbId(links.optString(index));
                        if (id != null) return id;
                    }
                }
            }
            return structuredImdbId(item.opt("@graph"), depth + 1);
        }
        return null;
    }

    private static String path(String href) {
        try { return new URL(new URL(BASE), href).getPath(); }
        catch (Exception error) { return ""; }
    }

    private static String normalise(String value) {
        return Normalizer.normalize(value == null ? "" : value, Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "").toLowerCase(Locale.ROOT)
                .replaceAll("[^\\p{L}\\p{N}]+", " ").trim();
    }

    static boolean sameName(String left, String right) {
        return normalise(left).equals(normalise(right));
    }

    private static IOException unavailable() {
        return new IOException("The full credits could not be loaded. Please retry in a moment.");
    }

    private static String fetchPage(String address) throws IOException {
        URL url = new URL(address);
        for (int redirect = 0; redirect < 4; redirect++) {
            if (!"https".equals(url.getProtocol())
                    || !("www.themoviedb.org".equals(url.getHost())
                    || "themoviedb.org".equals(url.getHost()))) throw unavailable();
            HttpURLConnection connection = (HttpURLConnection) url.openConnection();
            connection.setConnectTimeout(10_000);
            connection.setReadTimeout(25_000);
            connection.setInstanceFollowRedirects(false);
            connection.setRequestProperty("User-Agent", "PlainPlayer/3.2.10 Android");
            connection.setRequestProperty("Accept", "text/html");
            connection.setRequestProperty("Accept-Language", "en-US,en;q=0.9");
            try {
                int status = connection.getResponseCode();
                if (status >= 300 && status < 400) {
                    String location = connection.getHeaderField("Location");
                    if (location == null) throw unavailable();
                    url = new URL(url, location);
                    continue;
                }
                if (status != 200) throw unavailable();
                try (InputStream input = connection.getInputStream();
                        ByteArrayOutputStream output = new ByteArrayOutputStream()) {
                    byte[] buffer = new byte[8192];
                    int count;
                    while ((count = input.read(buffer)) != -1) {
                        if (output.size() + count > MAX_PAGE_BYTES) throw unavailable();
                        output.write(buffer, 0, count);
                    }
                    return new String(output.toByteArray(), StandardCharsets.UTF_8);
                }
            } finally { connection.disconnect(); }
        }
        throw unavailable();
    }
}
