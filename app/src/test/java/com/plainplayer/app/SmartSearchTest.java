package com.plainplayer.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.Collections;

import org.junit.Test;

public final class SmartSearchTest {
    @Test
    public void separatesCastSourceFromTheRequestedFilmTheme() {
        SmartSearch.Plan plan = SmartSearch.parse(
                "christmas film with the actress from game of thrones", 2026);

        assertEquals("movie", plan.mediaType);
        assertEquals("game of thrones", plan.castFromTitle);
        assertTrue(plan.people.isEmpty());
        assertFalse(plan.directTitleSearch);
        assertTrue(plan.shouldUseOnlineAi());
        assertEquals(Collections.singletonList("christmas"), SmartSearch.catalogueQueries(plan));
        assertEquals("game of thrones", plan.copy().castFromTitle);
    }

    @Test
    public void quotedCastSourceIsNotSearchedAsTheTargetMovie() {
        SmartSearch.Plan plan = SmartSearch.parse(
                "christmas film with an actress from \"Game of Thrones\"", 2026);
        assertEquals("Game of Thrones", plan.castFromTitle);
        assertTrue(plan.titleQueries.isEmpty());
        assertEquals(Collections.singletonList("christmas"), SmartSearch.catalogueQueries(plan));
    }

    @Test
    public void castAndThemeEvidenceKeepsLastChristmasAndRejectsUnrelatedFilms() {
        SmartSearch.Plan plan = SmartSearch.parse(
                "christmas film with the actress from game of thrones", 2026);
        // Cast is supplied by real metadata for the source show, never by a title shortcut.
        plan.people.addAll(Arrays.asList("Emilia Clarke", "Peter Dinklage", "Kit Harington"));

        assertTrue(score(plan, "Last Christmas", "A Christmas romance.", "Emilia Clarke")
                > Integer.MIN_VALUE);
        assertEquals(Integer.MIN_VALUE,
                score(plan, "In the Grey", "A covert team of operatives.", "Henry Cavill"));
        assertEquals(Integer.MIN_VALUE,
                score(plan, "Christmas with the Kranks", "A Christmas comedy.", "Tim Allen"));
        assertEquals(Integer.MIN_VALUE,
                score(plan, "Me Before You", "A romance.", "Emilia Clarke"));
        assertEquals(Integer.MIN_VALUE,
                score(plan, "Last Christmas", "A Christmas romance."));
    }

    @Test
    public void keywordDoesNotMatchPartOfAnUnrelatedWord() {
        SmartSearch.Plan plan = SmartSearch.parse("find me a film about art", 2026);
        assertEquals(Integer.MIN_VALUE,
                score(plan, "Party Time", "A party in a garden."));
        assertTrue(score(plan, "Art School", "An art student learns to paint.")
                > Integer.MIN_VALUE);
    }

    @Test
    public void plainTitlesAndFilteredGenreBrowsingRemainAvailable() {
        SmartSearch.Plan title = SmartSearch.parse("Last Christmas", 2026);
        assertTrue(title.directTitleSearch);
        assertTrue(SmartSearch.catalogueQueries(title).isEmpty());

        SmartSearch.Plan genre = SmartSearch.parse("recommend a sci-fi movie from the 1990s", 2026);
        assertTrue(SmartSearch.catalogueQueries(genre).isEmpty());
        assertTrue(SmartSearch.score(genre, "The Matrix", "1999", "A hacker discovers a simulation.",
                "movie", Collections.singletonList("Sci-Fi"), Collections.<String>emptyList(),
                "136 min", "8.7") > Integer.MIN_VALUE);
    }

    @Test
    public void pluralRecommendationSearchesBroadenWithoutChangingExactTitles() {
        SmartSearch.Plan recommendations = SmartSearch.parse("Christmas films", 2026);
        assertFalse(recommendations.directTitleSearch);
        assertTrue(recommendations.broadDiscovery);
        assertEquals(Collections.singletonList("christmas"),
                SmartSearch.catalogueQueries(recommendations));
        recommendations.onlineEnhanced = true;
        assertTrue(SmartSearch.shouldBroadenRecommendations(recommendations));
        assertEquals(Collections.singletonList("christmas"),
                SmartSearch.supplementalCatalogueQueries(recommendations));

        SmartSearch.Plan exact = SmartSearch.parse("The Big Bang Theory", 2026);
        exact.onlineEnhanced = true;
        assertTrue(exact.directTitleSearch);
        assertFalse(SmartSearch.shouldBroadenRecommendations(exact));
        assertTrue(SmartSearch.supplementalCatalogueQueries(exact).isEmpty());
    }

    @Test
    public void planKeepsTwentyDistinctAiTitleCandidates() {
        SmartSearch.Plan plan = new SmartSearch.Plan("Christmas films");
        for (int index = 0; index < 25; index++) {
            plan.addTitleQuery("Christmas choice " + index);
        }
        assertEquals(20, plan.titleQueries.size());
        assertEquals("Christmas choice 19", plan.titleQueries.get(19));
    }

    @Test
    public void franchiseSearchKeepsTheUsefulMultiwordTitlePhrase() {
        SmartSearch.Plan plan = SmartSearch.parse(
                "all the different walking dead tv shows", 2026);
        assertEquals("series", plan.mediaType);
        assertTrue(plan.broadDiscovery);
        assertEquals(Arrays.asList("walking", "dead"),
                Arrays.asList(plan.keywords.toArray(new String[0])));

        plan.onlineEnhanced = true;
        assertEquals(Arrays.asList("walking dead", "walking", "dead"),
                SmartSearch.supplementalCatalogueQueries(plan));
    }

    @Test
    public void similarTitleAndTimeConstraintsDoNotBecomeThemeKeywords() {
        SmartSearch.Plan similar = SmartSearch.parse("show me something like Breaking Bad", 2026);
        assertEquals("Breaking Bad", similar.similarTo);
        assertTrue(similar.keywords.isEmpty());

        SmartSearch.Plan recent = SmartSearch.parse("sci-fi series from the last 5 years", 2026);
        assertEquals(2022, recent.minYear);
        assertTrue(recent.keywords.isEmpty());
        assertTrue(SmartSearch.catalogueQueries(recent).isEmpty());
    }

    private static int score(SmartSearch.Plan plan, String title, String description, String... cast) {
        return SmartSearch.score(plan, title, "2019", description, "movie",
                Collections.<String>emptyList(), Arrays.asList(cast), null, null);
    }
}
