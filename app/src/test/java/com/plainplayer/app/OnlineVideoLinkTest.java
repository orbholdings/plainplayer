package com.plainplayer.app;

import org.junit.Test;
import static org.junit.Assert.*;

public class OnlineVideoLinkTest {
    private static final String ID = "M7lc1UVf-VE";

    @Test public void normalizesSupportedShareAndWatchLinks() {
        assertEquals(ID, OnlineVideoLink.extractId(" https://youtu.be/" + ID + "?si=example "));
        assertEquals(ID, OnlineVideoLink.extractId("https://www.youtube.com/watch?list=abc&v=" + ID));
        assertEquals(ID, OnlineVideoLink.extractId("https://music.youtube.com/watch?v=" + ID));
        for (String path : new String[]{"shorts", "embed", "live"})
            assertEquals(ID, OnlineVideoLink.extractId("https://m.youtube.com/" + path + "/" + ID));
        assertEquals("https://www.youtube.com/watch?v=" + ID, OnlineVideoLink.watchUrl(ID));
    }

    @Test public void rejectsAmbiguousAndExternalInput() {
        for (String url : new String[]{
                "https://www.youtube.com.example.org/watch?v=" + ID,
                "https://example.org@youtube.com/watch?v=" + ID,
                "http://youtu.be/" + ID,
                "https://www.youtube.com:443/watch?v=" + ID,
                "https://www.youtube.com/watch?v=" + ID + "&v=" + ID,
                "https://youtu.be/" + ID + "/other",
                "https://youtube.com/watch?v=M7lc1UVf%2DVE",
                "https://youtube.com/playlist?list=anything",
                "javascript:alert(1)", "no link", ""})
            assertNull(url, OnlineVideoLink.extractId(url));
    }

    @Test public void importsVideoIdsAndLinksButNotAWatchLaterPageOrLookalike() {
        String second = "JJdBnDCNzdU";
        String contents = "Video ID,Time Added\r\n\"" + ID + "\",2026-12-02\n" +
                "Watch this https://youtu.be/" + second + "?si=example).\n" +
                "https://www.youtube.com/watch?v=" + ID + "\n" +
                "https://www.youtube.com/playlist?list=WL\n" +
                "https://youtube.com.example.org/watch?v=" + second;
        assertEquals(java.util.Arrays.asList(ID, second), OnlineVideoLink.importedIds(contents));
    }

    @Test public void usesOfficialPlayerWithNoAutoplayAndStrictVideoId() {
        String page = OnlineVideoLink.playerHtml(ID);
        assertTrue(page.contains("https://www.youtube.com/iframe_api"));
        assertTrue(page.contains("videoId: '" + ID + "'"));
        assertTrue(page.contains("autoplay:0"));
        assertTrue(OnlineVideoLink.playerHtml(ID, 97).contains("start:97"));
        assertThrows(IllegalArgumentException.class, () -> OnlineVideoLink.playerHtml("';alert(1)"));
    }
}
