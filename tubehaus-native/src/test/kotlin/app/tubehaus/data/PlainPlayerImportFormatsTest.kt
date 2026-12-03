package app.tubehaus.data

import org.junit.Assert.assertEquals
import org.junit.Test

class PlainPlayerImportFormatsTest {
    private val channel = "UC" + "A".repeat(22)

    @Test fun importsSubscriptionFormatsFromTheEmbeddedOnboarding() {
        val cases = mapOf(
            "csv" to "Channel Id,Channel Url,Channel Title\n$channel,https://www.youtube.com/channel/$channel,Example",
            "newpipe" to """{"subscriptions":[{"service_id":0,"url":"https://www.youtube.com/channel/$channel","name":"Example"}]}""",
            "freetube" to """{"subscriptions":[{"id":"$channel","name":"Example"}]}""",
            "invidious" to """{"subscriptions":["$channel"],"watch_history":[]}""",
            "tubehaus" to """{"format":"tubehaus-backup","subs":{"$channel":{"name":"Example"}}}""",
            "opml" to """<opml><body><outline text="Example" xmlUrl="https://www.youtube.com/feeds/videos.xml?channel_id=$channel"/></body></opml>"""
        )
        cases.forEach { (expected, file) ->
            val parsed = Transfer.parse(file)
            assertEquals(expected, parsed.format)
            assertEquals(setOf(channel), parsed.subs.keys)
        }
    }

    @Test fun importsWatchLaterFromLocalTubeHausBackup() {
        val id = "M7lc1UVf-VE"
        val parsed = Transfer.parse("""{"format":"tubehaus-backup","wl":[{"id":"$id","title":"Example"}]}""")
        assertEquals(listOf(id), parsed.wl.map { it.id })
    }
}
