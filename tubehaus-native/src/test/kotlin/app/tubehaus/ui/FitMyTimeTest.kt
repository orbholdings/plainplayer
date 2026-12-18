package app.tubehaus.ui

import app.tubehaus.engine.Video
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FitMyTimeTest {
    private val first = Video("first", "First", lengthSec = 120)
    private val last = Video("last", "Last", lengthSec = 60)

    @Test fun skipsOverlongEntriesAndKeepsListOrder() {
        val videos = listOf(first, Video("long", "Long", lengthSec = 400), last)
        assertEquals(listOf(first, last), videosThatFit(videos, 180))
    }

    @Test fun skipsUnknownLiveShortAndDuplicateEntries() {
        val videos = listOf(Video("unknown", "Unknown"), first, first,
            Video("live", "Live", lengthSec = 15, live = true),
            Video("short", "Short", lengthSec = 30, short = true), last)
        assertEquals(listOf(first, last), videosThatFit(videos, 500))
    }

    @Test fun emptyOrInsufficientBudgetNeverStartsAnything() {
        assertTrue(videosThatFit(emptyList(), 60).isEmpty())
        assertTrue(videosThatFit(listOf(first), 119).isEmpty())
        assertTrue(videosThatFit(listOf(first), 0).isEmpty())
    }
}
