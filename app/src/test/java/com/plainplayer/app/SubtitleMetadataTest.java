package com.plainplayer.app;
import android.os.Bundle;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;
@RunWith(RobolectricTestRunner.class) @Config(sdk=34)
public class SubtitleMetadataTest {
 @Test public void filmIdentitySurvivesWithoutTriggeringEpisodeAutoplay(){Bundle e=new Bundle();SeriesAutoplay.putMediaIdentity(e,"tt0319343","Elf",-1,0);assertEquals("tt0319343",e.getString(SeriesAutoplay.EXTRA_IMDB_ID));assertFalse(SeriesAutoplay.hasEpisode(e));}
 @Test public void exactEpisodeStillTriggersEpisodeAutoplay(){Bundle e=new Bundle();SeriesAutoplay.putMediaIdentity(e,"tt0944947","Series",0,2);assertTrue(SeriesAutoplay.hasEpisode(e));assertEquals(2,e.getInt(SeriesAutoplay.EXTRA_EPISODE));}
}
