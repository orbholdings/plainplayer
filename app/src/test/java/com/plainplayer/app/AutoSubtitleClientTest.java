package com.plainplayer.app;
import org.junit.Test;
import org.json.*;
import java.util.*;
import static org.junit.Assert.*;
public class AutoSubtitleClientTest {
 @Test public void usesExactEpisodeIncludingSpecials(){
  assertEquals("/subtitles/movie/tt0319343.json",AutoSubtitleClient.path("tt0319343",-1,0));
  assertEquals("/subtitles/series/tt0944947:0:2.json",AutoSubtitleClient.path("tt0944947",0,2));
  try{AutoSubtitleClient.path("tt0944947",2,0);fail();}catch(IllegalArgumentException expected){}
  try{AutoSubtitleClient.path(null,-1,0);fail();}catch(IllegalArgumentException expected){}
 }
 @Test public void ranksLanguageThenReleaseAndRejectsUnsafeLinks() throws Exception {
  JSONObject root=new JSONObject("{subtitles:[{lang:'eng',url:'https://a/a',subtitleFileName:'Film.DVD.srt'},{lang:'en',url:'https://a/b',subtitleFileName:'Film.1080p.BluRay.GROUP.srt'},{lang:'spa',url:'https://a/c',subtitleFileName:'Film.1080p.BluRay.GROUP.srt'},{lang:'eng',url:'http://a/d'},{lang:'eng',url:'https://a/b'}]}");
  List<AutoSubtitleClient.Result> r=AutoSubtitleClient.parse(root,Arrays.asList("en","es"),"Film.1080p.BluRay.GROUP.mkv",false);
  assertEquals(3,r.size());assertEquals("https://a/b",r.get(0).url);assertEquals("https://a/a",r.get(1).url);
 }
 @Test public void forcedModeNeverPicksFullDialogue() throws Exception {
  JSONObject root=new JSONObject("{subtitles:[{lang:'eng',url:'https://a/a',subtitleFileName:'Movie.srt'},{lang:'eng',url:'https://a/b',subtitleFileName:'Movie.FORCED.srt'}]}");
  List<AutoSubtitleClient.Result> r=AutoSubtitleClient.parse(root,Arrays.asList("en"),"Movie",true);assertEquals(1,r.size());assertTrue(r.get(0).forced);
 }
 @Test public void timingShiftSupportsSrtAndVttWithoutChangingDialogue(){
  assertEquals("1\n00:00:00,000 --> 00:00:02,000\nMeet at 12:30:00,000\n",AutoSubtitleClient.shift("1\n00:00:01,000 --> 00:00:04,000\nMeet at 12:30:00,000\n",-2000));
  assertEquals("WEBVTT\n\n00:00:02.500 --> 00:00:04.500\nHi",AutoSubtitleClient.shift("WEBVTT\n\n00:00:01.000 --> 00:00:03.000\nHi",1500));
 }
 @Test public void languageAliasesMatch(){assertEquals("en",AutoSubtitleClient.language("eng"));assertEquals("pt",AutoSubtitleClient.language("pt-BR"));}
}
