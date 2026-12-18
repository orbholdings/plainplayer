package app.tubehaus.engine

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlaylistContinuationTest {
    private fun token(value: String) = """{"continuationItemViewModel":{"continuationEndpoint":{"token":"$value"}}}"""

    @Test fun choosesVideosInsteadOfOuterRecommendations() {
        val fixture = Json.parseToJsonElement("""{"sectionListRenderer":{"contents":[{"itemSectionRenderer":{"contents":[${token("page-two")}]}},${token("recommendations")}]}}""")
        assertEquals("recommendations", continuationOf(fixture))
        assertEquals("page-two", playlistContinuationOf(fixture))
    }

    @Test fun doesNotOpenRecommendationsWhenPlaylistEnds() {
        val fixture = Json.parseToJsonElement("""{"sectionListRenderer":{"contents":[{"itemSectionRenderer":{"contents":[]}},${token("recommendations")}]}}""")
        assertNull(playlistContinuationOf(fixture))
    }

    @Test fun keepsLegacyDirectContinuation() {
        val fixture = Json.parseToJsonElement("""{"playlistVideoListRenderer":{"contents":[{"continuationItemRenderer":{"continuationEndpoint":{"continuationCommand":{"token":"old-layout"}}}}]}}""")
        assertEquals("old-layout", playlistContinuationOf(fixture))
    }
}
