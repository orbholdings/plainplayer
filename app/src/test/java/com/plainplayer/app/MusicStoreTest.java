package com.plainplayer.app;
import android.content.Context;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import java.util.*;
import static org.junit.Assert.*;
@RunWith(RobolectricTestRunner.class) @Config(sdk=34)
public class MusicStoreTest {
 MusicStore.Track t(String uri,String title,String artist,String album,String key,int number){return new MusicStore.Track(uri,title,artist,album,key,"audio/mpeg","",120000,number,0,true);}
 @Test public void libraryRoundTripAndDuplicateImport() throws Exception {
  MusicStore store=new MusicStore(RuntimeEnvironment.getApplication());MusicStore.Track a=t("file:///a.mp3","A","Artist","Album","one",1);
  store.add(Arrays.asList(a,a));assertEquals(1,store.load().size());assertEquals("Artist",store.load().get(0).artist);
  assertTrue(store.load().get(0).item().mediaMetadata.extras.getBoolean("plainplayer_music"));
 }
 @Test public void playlistOrderDedupeAndMissingTracks() throws Exception {
  MusicStore store=new MusicStore(RuntimeEnvironment.getApplication());MusicStore.Track a=t("file:///a.mp3","A","Artist","Album","one",1),b=t("file:///b.mp3","B","Artist","Album","one",2);
  String id=store.createPlaylist("Test");store.addToPlaylist(id,b.uri);store.addToPlaylist(id,a.uri);store.addToPlaylist(id,b.uri);store.addToPlaylist(id,"file:///missing.mp3");
  List<MusicStore.Track> list=store.playlistTracks(id,Arrays.asList(a,b));assertEquals(2,list.size());assertEquals(b.uri,list.get(0).uri);
 }
 @Test public void groupingKeepsSameNameAlbumsSeparateAndSortsTracks(){
  List<MusicStore.Track> list=Arrays.asList(t("file:///2","Second","A","Greatest hits","one",2),t("file:///1","First","A","Greatest hits","one",1),t("file:///3","Other","B","Greatest hits","two",1));
  Map<String,List<MusicStore.Track>> groups=MusicStore.groups(list,false);assertEquals(2,groups.size());assertEquals("First",groups.get("one").get(0).title);assertEquals(2,MusicStore.groups(list,true).size());assertEquals(1,MusicStore.filter(list," FIRST ").size());
 }
 @Test public void favouritesToggleAndEmptyMetadata(){MusicStore store=new MusicStore(RuntimeEnvironment.getApplication());store.toggleLike("song");assertTrue(store.liked("song"));store.toggleLike("song");assertFalse(store.liked("song"));assertEquals("Unknown artist",t("file:///a","Title","<unknown>","Album","x",1).artist);}
}
