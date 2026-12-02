package com.plainplayer.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.Collections;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

public final class AiSearchClientTest {
    @Test
    public void parsesFencedJsonFromMessageContent() throws Exception {
        JSONObject response = completion(
                "```json\n{\"title_queries\":[\"Last Christmas\"],"
                        + "\"people\":[\"Emilia Clarke\"]}\n```");

        JSONObject plan = AiSearchClient.responsePlanObject(response);

        assertNotNull(plan);
        assertEquals("Last Christmas", plan.getJSONArray("title_queries").getString(0));
    }

    @Test
    public void parsesMultipartAndWrappedProviderResponse() throws Exception {
        JSONArray content = new JSONArray()
                .put(new JSONObject()
                        .put("type", "output_text")
                        .put("text", "Here is the plan: "))
                .put(new JSONObject()
                        .put("type", "output_text")
                        .put("text", "{\"plan\":{\"titles\":[\"Last Christmas\"]}}"));
        JSONObject response = new JSONObject().put("choices", new JSONArray().put(
                new JSONObject().put("message", new JSONObject().put("content", content))));

        JSONObject plan = AiSearchClient.responsePlanObject(response);

        assertNotNull(plan);
        assertEquals("Last Christmas", plan.getJSONArray("titles").getString(0));
    }

    @Test
    public void fallsBackToReasoningWhenProviderLeavesContentEmpty() throws Exception {
        JSONObject message = new JSONObject()
                .put("content", JSONObject.NULL)
                .put("reasoning", "{\"titleQueries\":[\"Last Christmas\"]}");
        JSONObject response = new JSONObject().put("choices", new JSONArray().put(
                new JSONObject().put("message", message)));

        JSONObject plan = AiSearchClient.responsePlanObject(response);

        assertNotNull(plan);
        assertEquals("Last Christmas", plan.getJSONArray("titleQueries").getString(0));
    }

    @Test
    public void rejectsACompletionWithoutSearchFields() throws Exception {
        assertNull(AiSearchClient.responsePlanObject(completion("{\"answer\":\"hello\"}")));
    }

    @Test
    public void freeRouterRequestSupportsModelsWithMandatoryReasoning() throws Exception {
        AiSearchConfigStore.Config config = new AiSearchConfigStore.Config(
                AiSearchConfigStore.OPENROUTER_ENDPOINT,
                AiSearchConfigStore.OPENROUTER_FREE_MODEL,
                "unused-test-key");

        JSONObject body = AiSearchClient.requestBody("a Christmas film", config);

        assertFalse("Free models may reject disabling reasoning", body.has("reasoning_effort"));
        assertFalse("Leave reasoning defaults to the chosen provider", body.has("reasoning"));
        assertTrue("Budget must allow reasoning and the final search plan",
                body.getInt("max_completion_tokens") >= 4_096);
        assertEquals("openrouter/free", body.getString("model"));
        assertTrue(body.getJSONArray("messages").getJSONObject(0).getString("content")
                .contains("up to 20 strings"));
    }

    @Test
    public void pinnedOpenRouterModelAlsoKeepsProviderReasoningDefaults() throws Exception {
        AiSearchConfigStore.Config config = new AiSearchConfigStore.Config(
                AiSearchConfigStore.OPENROUTER_ENDPOINT,
                "test/model:free", "unused-test-key");
        JSONObject body = AiSearchClient.requestBody("a Christmas film", config);
        assertFalse(body.has("reasoning_effort"));
        assertFalse(body.has("reasoning"));
        assertEquals("test/model:free", body.getString("model"));
    }

    @Test
    public void aiResolvesCastClueWithoutLosingThePrivateFallbackPlan() throws Exception {
        SmartSearch.Plan local = SmartSearch.parse(
                "christmas film with the actress from game of thrones", 2026);
        JSONObject response = new JSONObject()
                .put("title_queries", new JSONArray().put("Last Christmas"))
                .put("people", new JSONArray().put("Emilia Clarke"));

        SmartSearch.Plan resolved = AiSearchClient.mergePlan(local, response);

        assertTrue(resolved.onlineEnhanced);
        assertEquals("Last Christmas", resolved.titleQueries.get(0));
        assertTrue(resolved.people.contains("Emilia Clarke"));
        assertFalse(local.onlineEnhanced);
        assertTrue(local.titleQueries.isEmpty());
    }

    @Test
    public void separatesReleaseYearFromTheCatalogueSearchTitle() throws Exception {
        JSONObject reply = new JSONObject().put("title_queries",
                new JSONArray().put("**Last Christmas** (2019)"));
        SmartSearch.Plan plan = AiSearchClient.mergePlan(
                SmartSearch.parse("a christmas film with the actress from game of thrones"), reply);
        assertEquals("Last Christmas", plan.titleQueries.get(0));
        assertEquals("2019", plan.titleQueryYears.get("last christmas"));
        assertEquals("2019", plan.copy().titleQueryYears.get("last christmas"));
    }

    @Test
    public void aiCannotInventFiltersOrExcludeTheFilmItJustIdentified() throws Exception {
        SmartSearch.Plan local = SmartSearch.parse(
                "christmas film with the actress from game of thrones", 2026);
        JSONObject reply = new JSONObject()
                .put("title_queries", new JSONArray().put("Last Christmas"))
                .put("media_type", "series")
                .put("similar_to", "Last Christmas")
                .put("min_year", 2026).put("max_year", 2026)
                .put("min_rating", 9).put("max_runtime_minutes", 60)
                .put("only_in_library", true)
                .put("excluded_keywords", new JSONArray().put("christmas"));
        SmartSearch.Plan plan = AiSearchClient.mergePlan(local, reply);
        assertEquals("movie", plan.mediaType);
        assertNull(plan.similarTo);
        assertEquals(0, plan.minYear);
        assertEquals(0, plan.maxYear);
        assertEquals(0d, plan.minRating, 0d);
        assertEquals(0, plan.maxRuntimeMinutes);
        assertFalse(plan.onlyLibrary);
        assertTrue(plan.excludedKeywords.isEmpty());
    }

    @Test
    public void explicitUserFiltersRemainAuthoritative() throws Exception {
        SmartSearch.Plan local = SmartSearch.parse(
                "find movies between 1990 and 2020 rated over 8 under 100 minutes in my library", 2026);
        JSONObject reply = new JSONObject().put("min_year", 2019).put("min_rating", 1)
                .put("only_in_library", false);
        SmartSearch.Plan plan = AiSearchClient.mergePlan(local, reply);
        assertEquals(1990, plan.minYear);
        assertEquals(2020, plan.maxYear);
        assertEquals(8d, plan.minRating, 0d);
        assertEquals(100, plan.maxRuntimeMinutes);
        assertTrue(plan.onlyLibrary);
    }

    @Test
    public void unwrapsActualTitlesEvenWhenTheOuterReplyHasOtherPlanFields() throws Exception {
        JSONObject nested = new JSONObject().put("suggestions", new JSONArray().put(
                new JSONObject().put("title", "Last Christmas").put("year", 2019)));
        JSONObject reply = new JSONObject().put("media_type", "movie").put("plan", nested);
        JSONObject parsed = AiSearchClient.responsePlanObject(completion(reply.toString()));
        SmartSearch.Plan plan = AiSearchClient.mergePlan(SmartSearch.parse("a christmas film"), parsed);
        assertEquals("Last Christmas", plan.titleQueries.get(0));
        assertEquals("2019", plan.titleQueryYears.get("last christmas"));
    }

    @Test
    public void recoversARecommendationNamedWithItsYearInTheExplanation() throws Exception {
        JSONObject reply = new JSONObject().put("media_type", "movie")
                .put("title_queries", new JSONArray())
                .put("explanation", "Emilia Clarke known for Game of Thrones; suggest her Christmas-themed films like Last Christmas (2019).");
        SmartSearch.Plan plan = AiSearchClient.mergePlan(SmartSearch.parse(
                "christmas film with the actress from game of thrones"), reply);
        assertEquals("Last Christmas", plan.titleQueries.get(0));
    }

    @Test
    public void explicitSimilarTitleRequestsStillExcludeTheirSeed() throws Exception {
        SmartSearch.Plan local = SmartSearch.parse("find films similar to Last Christmas", 2026);
        SmartSearch.Plan plan = AiSearchClient.mergePlan(local,
                new JSONObject().put("similar_to", "The Holiday")
                        .put("titles", new JSONArray().put("The Holiday (2006)")));
        assertEquals("Last Christmas", plan.similarTo);
    }

    @Test
    public void searchesLaterTitlePartInsteadOfStoppingAtAnEarlierMetadataPart() throws Exception {
        JSONArray parts = new JSONArray()
                .put(new JSONObject().put("text", "{\"media_type\":\"movie\"}"))
                .put(new JSONObject().put("text", "{\"title_queries\":[\"Last Christmas\"]}"));
        JSONObject envelope = new JSONObject().put("choices", new JSONArray().put(
                new JSONObject().put("message", new JSONObject().put("content", parts))));
        JSONObject parsed = AiSearchClient.responsePlanObject(envelope);
        assertEquals("Last Christmas", parsed.getJSONArray("title_queries").getString(0));
    }

    @Test
    public void recoversTheNamedFilmEvenWhenTheExplanationsYearIsTruncated() throws Exception {
        JSONObject reply = new JSONObject().put("people", new JSONArray().put("Emilia Clarke"))
                .put("explanation", "Emilia Clarke known for Game of Thrones; suggest her Christmas-themed films like Last Christmas (201");
        SmartSearch.Plan plan = AiSearchClient.mergePlan(SmartSearch.parse(
                "christmas film with the actress from game of thrones"), reply);
        assertEquals("Last Christmas", plan.titleQueries.get(0));
        assertTrue(plan.titleQueryYears.isEmpty());
    }

    @Test
    public void acceptsUpToTwentyAiRecommendationsAndDropsTheRest() throws Exception {
        JSONArray titles = new JSONArray();
        for (int index = 0; index < 25; index++) {
            titles.put("Recommendation " + index);
        }
        SmartSearch.Plan plan = AiSearchClient.mergePlan(
                SmartSearch.parse("Christmas films", 2026),
                new JSONObject().put("title_queries", titles));
        assertEquals(20, plan.titleQueries.size());
        assertEquals("Recommendation 19", plan.titleQueries.get(19));
    }

    @Test
    public void exactTitleLookupAcceptsOnlyOneAiCandidate() throws Exception {
        SmartSearch.Plan plan = AiSearchClient.mergePlan(
                SmartSearch.parse("The Big Bang Theory", 2026),
                new JSONObject().put("title_queries", new JSONArray()
                        .put("The Big Bang Theory")
                        .put("Young Sheldon")
                        .put("Georgie & Mandy's First Marriage")));
        assertEquals(Collections.singletonList("The Big Bang Theory"), plan.titleQueries);
        assertFalse(plan.broadDiscovery);
    }

    private static JSONObject completion(String content) throws Exception {
        return new JSONObject().put("choices", new JSONArray().put(
                new JSONObject().put("message", new JSONObject().put("content", content))));
    }
}
