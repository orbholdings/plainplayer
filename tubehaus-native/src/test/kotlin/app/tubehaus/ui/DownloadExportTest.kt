package app.tubehaus.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class DownloadExportTest {
    @Test fun keepsVideoContainerAndSanitisesPathCharacters() {
        assertEquals("A_B_C.mp4" to "video/mp4", downloadExport("A/B:C", "mp4", false))
    }

    @Test fun preservesAudioMimeAndContainer() {
        assertEquals("Interview.m4a" to "audio/mp4", downloadExport("Interview", "m4a", true))
        assertEquals("Interview.webm" to "audio/webm", downloadExport("Interview", "webm", true))
    }

    @Test fun preventsEmptyOrUnexpectedExportNames() {
        assertEquals("PlainPlayer download.bin" to "application/octet-stream", downloadExport("  .. ", "../mp4", false))
    }
}
