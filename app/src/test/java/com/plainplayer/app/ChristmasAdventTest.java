package com.plainplayer.app;
import org.junit.Test;
import static org.junit.Assert.*;
import java.time.LocalDate;
import java.util.HashSet;
public class ChristmasAdventTest {
 @Test public void calendarBoundaries() {
  assertEquals(0,ChristmasAdvent.unlocked(LocalDate.of(2026,11,30)));
  assertEquals(1,ChristmasAdvent.unlocked(LocalDate.of(2026,12,1)));
  assertEquals(24,ChristmasAdvent.unlocked(LocalDate.of(2026,12,24)));
  assertEquals(25,ChristmasAdvent.unlocked(LocalDate.of(2026,12,25)));
  assertEquals(25,ChristmasAdvent.unlocked(LocalDate.of(2026,12,31)));
  assertEquals(0,ChristmasAdvent.unlocked(LocalDate.of(2027,1,1)));
 }
 @Test public void distinctFilmsAndProfileYearIsolation() {
  assertEquals(25,ChristmasAdvent.FILMS.length);
  HashSet<String> ids=new HashSet<>();
  for(ChristmasAdvent.Film film:ChristmasAdvent.FILMS) {assertTrue(film.imdb.matches("tt[0-9]{7,9}"));assertTrue(ids.add(film.imdb));}
  LocalDate date=LocalDate.of(2026,12,1);
  assertNotEquals(ChristmasAdvent.key(date,1,"a"),ChristmasAdvent.key(date,1,"b"));
  assertNotEquals(ChristmasAdvent.key(date,1,"a"),ChristmasAdvent.key(date.plusYears(1),1,"a"));
 }
}
