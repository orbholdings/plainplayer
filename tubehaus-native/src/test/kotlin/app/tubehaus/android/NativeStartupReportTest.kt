package app.tubehaus.android

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NativeStartupReportTest {
    @Test fun reportIncludesCodeLocationButNotExceptionMessage() {
        val error = IllegalStateException("example-account-token-and-private-url")
        error.stackTrace = arrayOf(StackTraceElement("app.tubehaus.android.PlaybackService", "onCreate", "PlaybackService.kt", 29))
        val report = NativeStartupReport.summarize("Start TubeHaus media session", error)
        assertTrue(report.contains("IllegalStateException"))
        assertTrue(report.contains("PlaybackService.onCreate:29"))
        assertFalse(report.contains("example-account-token-and-private-url"))
    }
}
