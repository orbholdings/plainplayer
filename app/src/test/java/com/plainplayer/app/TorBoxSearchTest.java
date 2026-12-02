package com.plainplayer.app;

import static org.junit.Assert.assertTrue;
import static org.junit.Assert.assertEquals;

import java.util.List;
import java.util.ArrayList;
import java.util.Collections;

import org.json.JSONArray;
import org.json.JSONObject;

import org.junit.Test;

public final class TorBoxSearchTest {
    @Test
    public void unresolvedCrossTitleCastClueDoesNotBrowseUnrelatedPopularFilms() throws Exception {
        SmartSearch.Plan plan = SmartSearch.parse(
                "christmas film with the actress from game of thrones", 2026);
        // A private parser cannot prove this cross-title clue from partial cast lists.
        // The UI offers AI or a direct film/actor search instead, without a catalogue call.
        assertTrue(new TorBoxClient().smartSearchTitles(plan).isEmpty());
    }

    @Test
    public void correctAiFilmReachesTheTitleListDespiteUnrequestedFiltersAndSeed() throws Exception {
        JSONObject reply = new JSONObject()
                .put("title_queries", new JSONArray().put("Last Christmas (2019)"))
                .put("similar_to", "Last Christmas")
                .put("min_rating", 9).put("only_in_library", true)
                .put("people", new JSONArray().put("Emilia Clarke"));
        List<String> requests = Collections.synchronizedList(new ArrayList<String>());
        List<TorBoxClient.DiscoveryTitle> cards = fixtureCatalogue(requests).smartSearchTitles(
                aiPlan("christmas film with the actress from game of thrones", reply));
        assertEquals(1, cards.size());
        assertEquals("tt8623904", cards.get(0).imdbId);
        assertEquals("Last Christmas", cards.get(0).title);
        assertEquals(1, requests.size());
        assertTrue(requests.get(0).endsWith("/catalog/movie/top/search=Last%20Christmas.json"));
    }

    @Test
    public void recommendationInExplanationAlsoProducesARealTitleCard() throws Exception {
        JSONObject reply = new JSONObject().put("media_type", "movie")
                .put("title_queries", new JSONArray())
                .put("explanation", "Emilia Clarke stars in Last Christmas (2019).");
        List<TorBoxClient.DiscoveryTitle> cards = fixtureCatalogue(new ArrayList<String>())
                .smartSearchTitles(aiPlan(
                        "christmas film with the actress from game of thrones", reply));
        assertEquals(1, cards.size());
        assertEquals("tt8623904", cards.get(0).imdbId);
    }

    @Test
    public void explicitRatingConstraintCanStillExcludeTheIdentifiedFilm() throws Exception {
        JSONObject reply = new JSONObject().put("titles", new JSONArray().put("Last Christmas (2019)"));
        List<TorBoxClient.DiscoveryTitle> cards = fixtureCatalogue(new ArrayList<String>())
                .smartSearchTitles(aiPlan("find a christmas film rated over 8", reply));
        assertTrue(cards.isEmpty());
    }

    @Test
    public void explicitSimilarityRequestStillExcludesItsSeedFilm() throws Exception {
        JSONObject reply = new JSONObject().put("titles", new JSONArray().put("The Holiday (2006)"));
        List<TorBoxClient.DiscoveryTitle> cards = fixtureCatalogue(new ArrayList<String>())
                .smartSearchTitles(aiPlan("find films similar to Last Christmas", reply));
        assertEquals(1, cards.size());
        assertEquals("The Holiday", cards.get(0).title);
    }

    @Test
    public void broadAiRecommendationsAreSupplementedWithVerifiedCatalogueMatches()
            throws Exception {
        JSONObject reply = new JSONObject()
                .put("titles", new JSONArray().put("Last Christmas (2019)"))
                .put("keywords", new JSONArray().put("christmas"));
        List<String> requests = Collections.synchronizedList(new ArrayList<String>());
        List<TorBoxClient.DiscoveryTitle> cards = fixtureCatalogue(requests)
                .smartSearchTitles(aiPlan("Christmas films", reply));

        assertTrue(cards.size() >= 12);
        assertEquals("Last Christmas", cards.get(0).title);
        assertTrue(requests.toString().contains("search=christmas.json"));
    }

    @Test
    public void exactAiTitleLookupDoesNotOpenIntoARecommendationCatalogue()
            throws Exception {
        JSONObject reply = new JSONObject().put(
                "titles", new JSONArray().put("Last Christmas (2019)"));
        List<String> requests = Collections.synchronizedList(new ArrayList<String>());
        List<TorBoxClient.DiscoveryTitle> cards = fixtureCatalogue(requests)
                .smartSearchTitles(aiPlan("Last Christmas", reply));

        assertEquals(2, cards.size());
        assertEquals(2, requests.size());
        assertTrue(requests.toString().contains("search=Last%20Christmas.json"));
        assertTrue(!requests.toString().contains("search=christmas.json"));
    }

    @Test
    public void directFranchiseTitleSearchCannotBeNarrowedToNewestAiPick()
            throws Exception {
        JSONObject reply = new JSONObject().put(
                "titles", new JSONArray().put("Resident Evil (2026)"));
        List<String> requests = Collections.synchronizedList(new ArrayList<String>());

        List<TorBoxClient.DiscoveryTitle> cards = fixtureCatalogue(requests)
                .smartSearchTitles(aiPlan("resident evil", reply));

        assertTrue(cards.size() >= 8);
        assertTrue(containsTitleYear(cards, "Resident Evil", "2002"));
        assertTrue(containsTitle(cards, "Resident Evil: Apocalypse"));
        assertTrue(containsTitle(cards, "Resident Evil: Extinction"));
        assertTrue(containsTitle(cards, "Resident Evil: Afterlife"));
        assertTrue(containsTitle(cards, "Resident Evil: Retribution"));
        assertTrue(containsTitle(cards, "Resident Evil: The Final Chapter"));
        assertTrue(containsTitle(cards, "Resident Evil: Welcome to Raccoon City"));
        assertTrue(containsTitleYear(cards, "Resident Evil", "2026"));
        assertEquals(2, requests.size());
        assertTrue(requests.toString().contains("search=resident%20evil.json"));
        assertTrue(!requests.toString().contains("search=Resident%20Evil%20%282026%29.json"));
    }

    @Test
    public void franchiseRequestFindsSpinOffsBeyondTheShortAiList() throws Exception {
        JSONObject reply = new JSONObject()
                .put("titles", new JSONArray()
                        .put("The Walking Dead")
                        .put("Fear the Walking Dead")
                        .put("The Walking Dead: Dead City")
                        .put("The Walking Dead: The Ones Who Live"))
                .put("keywords", new JSONArray().put("zombie apocalypse"));
        List<String> requests = Collections.synchronizedList(new ArrayList<String>());

        List<TorBoxClient.DiscoveryTitle> cards = fixtureCatalogue(requests)
                .smartSearchTitles(aiPlan(
                        "all the different walking dead tv shows", reply));

        assertTrue(cards.size() >= 7);
        assertTrue(containsTitle(cards, "The Walking Dead: World Beyond"));
        assertTrue(containsTitle(cards, "Tales of the Walking Dead"));
        assertTrue(containsTitle(cards, "The Walking Dead: Daryl Dixon"));
        assertTrue(requests.toString().contains("search=walking%20dead.json"));
    }

    private static SmartSearch.Plan aiPlan(String query, JSONObject reply) throws Exception {
        JSONObject envelope = new JSONObject().put("choices", new JSONArray().put(
                new JSONObject().put("message", new JSONObject().put("content", reply.toString()))));
        return AiSearchClient.mergePlan(SmartSearch.parse(query, 2026),
                AiSearchClient.responsePlanObject(envelope));
    }

    private static TorBoxClient fixtureCatalogue(List<String> requests) {
        return new TorBoxClient(endpoint -> {
            requests.add(endpoint);
            try {
                if (endpoint.contains("/meta/movie/")) {
                    return new JSONObject().put("meta", new JSONObject()
                            .put("type", "movie").put("name", "Last Christmas")
                            .put("releaseInfo", "2019").put("imdbRating", "6.5")
                            .put("runtime", "103 min").put("genres", new JSONArray().put("Comedy"))
                            .put("cast", new JSONArray().put("Madison Ingoldsby").put("Emma Thompson")));
                }
                if (endpoint.contains("/catalog/movie/top/search=Last%20Christmas.json")) {
                    // Two same-name films: the supplied release year must select 2019.
                    return new JSONObject().put("metas", new JSONArray()
                            .put(title("tt0002015", "Last Christmas", "2015"))
                            .put(title("tt8623904", "Last Christmas", "2019")));
                }
                if (endpoint.contains("/catalog/movie/top/search=The%20Holiday.json")) {
                    return new JSONObject().put("metas", new JSONArray()
                            .put(title("tt0457939", "The Holiday", "2006")));
                }
                if (endpoint.contains("/catalog/movie/top/search=christmas.json")) {
                    JSONArray matches = new JSONArray()
                            .put(title("tt8623904", "Last Christmas", "2019"));
                    for (int index = 0; index < 15; index++) {
                        matches.put(title("tt91" + String.format("%05d", index),
                                "Christmas Choice " + index, "2020"));
                    }
                    return new JSONObject().put("metas", matches);
                }
                if (endpoint.contains("/catalog/movie/top/search=resident%20evil.json")) {
                    return new JSONObject().put("metas", new JSONArray()
                            .put(title("tt35538033", "Resident Evil", "2026"))
                            .put(title("tt0120804", "Resident Evil", "2002"))
                            .put(title("tt0318627", "Resident Evil: Apocalypse", "2004"))
                            .put(title("tt0432021", "Resident Evil: Extinction", "2007"))
                            .put(title("tt1220634", "Resident Evil: Afterlife", "2010"))
                            .put(title("tt1855325", "Resident Evil: Retribution", "2012"))
                            .put(title("tt2592614", "Resident Evil: The Final Chapter", "2016"))
                            .put(title("tt6920084", "Resident Evil: Welcome to Raccoon City", "2021")));
                }
                if (endpoint.contains("/catalog/series/top/search=The%20Walking%20Dead.json")) {
                    return new JSONObject().put("metas", new JSONArray()
                            .put(seriesTitle("tt1520211", "The Walking Dead", "2010-2022")));
                }
                if (endpoint.contains("/catalog/series/top/search=Fear%20the%20Walking%20Dead.json")) {
                    return new JSONObject().put("metas", new JSONArray()
                            .put(seriesTitle("tt3743822", "Fear the Walking Dead", "2015-2023")));
                }
                if (endpoint.contains("/catalog/series/top/search=The%20Walking%20Dead%3A%20Dead%20City.json")) {
                    return new JSONObject().put("metas", new JSONArray()
                            .put(seriesTitle("tt18546730", "The Walking Dead: Dead City", "2023-")));
                }
                if (endpoint.contains("/catalog/series/top/search=The%20Walking%20Dead%3A%20The%20Ones%20Who%20Live.json")) {
                    return new JSONObject().put("metas", new JSONArray()
                            .put(seriesTitle("tt9859436", "The Walking Dead: The Ones Who Live", "2024")));
                }
                if (endpoint.contains("/catalog/series/top/search=walking%20dead.json")) {
                    return new JSONObject().put("metas", new JSONArray()
                            .put(seriesTitle("tt1520211", "The Walking Dead", "2010-2022"))
                            .put(seriesTitle("tt3743822", "Fear the Walking Dead", "2015-2023"))
                            .put(seriesTitle("tt10148174", "The Walking Dead: World Beyond", "2020-2021"))
                            .put(seriesTitle("tt15669534", "Tales of the Walking Dead", "2022"))
                            .put(seriesTitle("tt13062500", "The Walking Dead: Daryl Dixon", "2023-"))
                            .put(seriesTitle("tt18546730", "The Walking Dead: Dead City", "2023-"))
                            .put(seriesTitle("tt9859436", "The Walking Dead: The Ones Who Live", "2024")));
                }
                return new JSONObject().put("metas", new JSONArray());
            } catch (org.json.JSONException error) {
                throw new TorBoxClient.ApiException(error.getMessage());
            }
        });
    }

    private static JSONObject title(String id, String name, String year) throws org.json.JSONException {
        return new JSONObject().put("id", id).put("name", name)
                .put("type", "movie").put("releaseInfo", year);
    }

    private static JSONObject seriesTitle(String id, String name, String year)
            throws org.json.JSONException {
        return new JSONObject().put("id", id).put("name", name)
                .put("type", "series").put("releaseInfo", year);
    }

    private static boolean containsTitle(
            List<TorBoxClient.DiscoveryTitle> titles, String wanted) {
        for (TorBoxClient.DiscoveryTitle title : titles) {
            if (wanted.equals(title.title)) {
                return true;
            }
        }
        return false;
    }

    private static boolean containsTitleYear(
            List<TorBoxClient.DiscoveryTitle> titles, String wanted, String year) {
        for (TorBoxClient.DiscoveryTitle title : titles) {
            if (wanted.equals(title.title) && year.equals(title.year)) {
                return true;
            }
        }
        return false;
    }
}
