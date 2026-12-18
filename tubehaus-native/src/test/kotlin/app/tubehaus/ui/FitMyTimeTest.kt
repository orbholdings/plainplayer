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

    @Test fun offersCommutePresetAndKeepsShorterChoices() {
        assertEquals(listOf(5, 10, 15, 20, 30, 60, 90, 120, 180, 210, 240, 360), fitTimePresetsMinutes)
        assertEquals("3 hr 30 min", fitTimePresetLabel(210))
        assertEquals("6 hr", fitTimePresetLabel(360))
        assertEquals("15 min", fitTimePresetLabel(15))
    }

    @Test fun fillsThreeAndAHalfHoursWithoutExceedingTheBudget() {
        val twoHours = Video("two-hours", "Two hours", lengthSec = 7200)
        val justTooLong = Video("too-long", "Too long", lengthSec = 5401)
        val ninetyMinutes = Video("ninety", "Ninety minutes", lengthSec = 5400)
        val budget = fitTimePresetsMinutes.single { it == 210 } * 60
        val fit = videosThatFit(listOf(twoHours, justTooLong, ninetyMinutes, last), budget)
        assertEquals(listOf(twoHours, ninetyMinutes), fit)
        assertEquals(budget, fit.sumOf { it.lengthSec })
    }

    @Test fun emptyOrInsufficientBudgetNeverStartsAnything() {
        assertTrue(videosThatFit(emptyList(), 60).isEmpty())
        assertTrue(videosThatFit(listOf(first), 119).isEmpty())
        assertTrue(videosThatFit(listOf(first), 0).isEmpty())
    }
}
