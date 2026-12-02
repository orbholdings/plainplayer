package com.plainplayer.app;

import static org.junit.Assert.*;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

import org.junit.Test;

public final class FilmographyClientTest {
    static FilmographyClient.Person lacey() {
        return new FilmographyClient.Person("22082", "Lacey Chabert", "Acting • Mean Girls");
    }

    static String recordedCredits() throws Exception {
        try (java.io.InputStream input = FilmographyClientTest.class
                .getResourceAsStream("/tmdb-lacey-acting.html")) {
            assertNotNull(input);
            return new String(input.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    static String search(String... names) {
        StringBuilder html = new StringBuilder("<div id='person_results'>");
        int id = 22082;
        for (String name : names) html.append("<div class='item'><a class='result' data-media-type='person' ")
                .append("href='/person/").append(id++).append("-name?language=en-US' title='")
                .append(name).append("'>").append(name).append("</a><p class='sub'>Acting • Mean Girls</p></div>");
        return html.append("</div>").toString();
    }

    static String titlePage() throws IOException {
        try (java.io.InputStream input = FilmographyClientTest.class
                .getResourceAsStream("/tmdb-christmas-quest-title.html")) {
            if (input == null) throw new IOException("Missing recorded title fixture");
            return new String(input.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    @Test public void entireRecordedActingTableIncludesFilmsBeyondTheOldTwentyResultLimit() throws Exception {
        FilmographyClient.Filmography result = FilmographyClient.parseFilmography(lacey(), recordedCredits());
        assertEquals(126, result.count("movie"));
        assertEquals(47, result.count("series"));
        assertEquals(173, result.credits.size());
        assertEquals("The Christmas Quest", result.visible("movie", "christmas quest", false).get(0).title);
        assertEquals("Mean Girls", result.visible("movie", "mean girls", false).get(0).title);
        assertTrue(result.visible("movie", "", false).stream().anyMatch(c -> c.year < 2000));
        assertEquals(1, result.visible("series", "wild thornberrys", false).size());
    }

    @Test public void onlyActingIsIncludedAndRepeatedSeriesAppearOnceWithTheirLatestCreditYear() throws Exception {
        String html = "<table class='credits' data-department='Acting'><tr><td><table class='credit_group'>"
                + row("tv", "12", "A &amp; B", "2023") + row("tv", "12", "A &amp; B", "2024")
                + row("movie", "13", "Zebra", "—") + row("movie", "14", "Apple", "1999")
                + "</table></td></tr></table><table class='credits' data-department='Production'>"
                + "<table class='credit_group'>" + row("movie", "15", "Producer only", "2025") + "</table></table>";
        FilmographyClient.Filmography result = FilmographyClient.parseFilmography(lacey(), html);
        assertEquals(3, result.credits.size());
        assertEquals(2024, result.visible("series", "", false).get(0).year);
        assertEquals("A & B", result.visible("series", "", false).get(0).title);
        assertEquals("Apple", result.visible("movie", "", false).get(0).title);
        assertEquals(0, result.visible("movie", "", false).get(1).year);
        assertTrue(result.visible("movie", "producer", false).isEmpty());
    }

    @Test public void exactNameWinsOverSimilarPeopleAndDuplicateNamesRemainAChoice() throws Exception {
        FilmographyClient client = new FilmographyClient(url -> search("Lacey Chabert", "Lacey Charbert"));
        List<FilmographyClient.Person> people = client.findPeople("Lacey Chabert");
        assertEquals(1, people.size());
        assertEquals("22082", people.get(0).id);
        client = new FilmographyClient(url -> search("Chris Smith", "Chris Smith"));
        assertEquals(2, client.findPeople("Chris Smith").size());
    }

    @Test public void resolvesTheActualExternalImdbIdentityInsteadOfGuessingASameNameFilm() throws Exception {
        FilmographyClient client = new FilmographyClient(url -> titlePage());
        TorBoxClient.DiscoveryTitle title = client.resolve(new FilmographyClient.Credit(
                "1325912", "movie", "The Christmas Quest", 2024, "Stefanie"));
        assertEquals("tt32140747", title.imdbId);
        assertEquals("movie", title.mediaType);
        assertEquals("2024", title.year);
        assertTrue(title.description.startsWith("An archaeologist"));
        assertTrue(title.posterUrl.startsWith("https://"));
        client = new FilmographyClient(url -> "<a href='https://example.com/title/tt32140747'>Not IMDb</a>");
        try { client.resolve(new FilmographyClient.Credit("1", "movie", "Test", 2024, "")); fail(); }
        catch (IOException expected) { assertTrue(expected.getMessage().contains("no IMDb link")); }
    }

    @Test public void ChangedOrBlockedProviderPagesCannotLookLikeAnEmptyCompleteFilmography() throws Exception {
        try { FilmographyClient.parseFilmography(lacey(), "<h1>Access denied</h1>"); fail(); }
        catch (IOException expected) { assertTrue(expected.getMessage().contains("retry")); }
        try { new FilmographyClient(url -> "<h1>Unavailable</h1>").findPeople("Lacey Chabert"); fail(); }
        catch (IOException expected) { assertTrue(expected.getMessage().contains("retry")); }
    }

    private static String row(String type, String id, String name, String year) {
        return "<tr><td class='year'>" + year + "</td><td class='role'><a class='tooltip' href='/"
                + type + "/" + id + "-slug?language=en-US'><bdi>" + name + "</bdi></a>"
                + "<span class='character'>A role</span></td></tr>";
    }
}
