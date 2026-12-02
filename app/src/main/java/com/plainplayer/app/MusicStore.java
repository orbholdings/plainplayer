package com.plainplayer.app;

import android.Manifest;
import android.content.*;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.*;
import android.provider.*;
import android.util.AtomicFile;
import androidx.media3.common.*;
import org.json.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Device music index; audio files are never copied, changed or deleted. */
final class MusicStore {
 static final class Track {
  final String uri,title,artist,album,albumKey,mime,art; final long duration,added; final int number; final boolean imported;
  Track(String u,String t,String a,String b,String k,String m,String art,long d,int n,long added,boolean imported){uri=u;title=clean(t,"Untitled");artist=clean(a,"Unknown artist");album=clean(b,"Singles & unknown albums");albumKey=k;mime=m==null?"audio/mpeg":m;this.art=art;duration=d;number=n;this.added=added;this.imported=imported;}
  JSONObject json() throws Exception{return new JSONObject().put("uri",uri).put("title",title).put("artist",artist).put("album",album).put("key",albumKey).put("mime",mime).put("art",art).put("duration",duration).put("number",number).put("added",added).put("imported",imported);}
  static Track from(JSONObject o){return new Track(o.optString("uri"),o.optString("title"),o.optString("artist"),o.optString("album"),o.optString("key"),o.optString("mime"),o.optString("art"),o.optLong("duration"),o.optInt("number"),o.optLong("added"),o.optBoolean("imported"));}
  MediaItem item(){Bundle e=new Bundle();e.putBoolean(PlaybackService.EXTRA_REMEMBER,true);e.putString(PlaybackService.EXTRA_SOURCE,"Device music");e.putBoolean("plainplayer_music",true);
   MediaMetadata.Builder meta=new MediaMetadata.Builder().setTitle(title).setArtist(artist).setAlbumTitle(album).setIsPlayable(true).setIsBrowsable(false).setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC).setExtras(e);
   if(art!=null&&!art.isEmpty())meta.setArtworkUri(Uri.parse(art));
   return new MediaItem.Builder().setMediaId(uri).setUri(uri).setMimeType(mime).setMediaMetadata(meta.build()).build();
  }
 }
 final Context context;final SharedPreferences prefs;final AtomicFile index;
 MusicStore(Context c){context=c.getApplicationContext();prefs=c.getSharedPreferences("music_personal_"+new ProfileStore(c).active().id,0);index=new AtomicFile(new File(c.getFilesDir(),"device-music-v1.json"));}
 static String clean(String v,String fallback){return v==null||v.trim().isEmpty()||"<unknown>".equals(v)?fallback:v.trim();}
 static String permission(){return Build.VERSION.SDK_INT>=33?Manifest.permission.READ_MEDIA_AUDIO:Manifest.permission.READ_EXTERNAL_STORAGE;}
 boolean canScan(){return context.checkSelfPermission(permission())==PackageManager.PERMISSION_GRANTED;}
 List<Track> load(){try(InputStream in=index.openRead();ByteArrayOutputStream out=new ByteArrayOutputStream()){byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1)out.write(b,0,n);JSONArray a=new JSONArray(out.toString("UTF-8"));List<Track> tracks=new ArrayList<>();for(int i=0;i<a.length();i++)tracks.add(Track.from(a.getJSONObject(i)));return tracks;}catch(Exception ignored){return new ArrayList<>();}}
 void save(List<Track> tracks) throws Exception {JSONArray a=new JSONArray();for(Track t:tracks)a.put(t.json());FileOutputStream out=null;try{out=index.startWrite();out.write(a.toString().getBytes(StandardCharsets.UTF_8));index.finishWrite(out);}catch(Exception e){if(out!=null)index.failWrite(out);throw e;}}
 List<Track> scan() throws Exception {
  List<Track> old=load();if(!canScan())return old;
  LinkedHashMap<String,Track> tracks=new LinkedHashMap<>();for(Track t:old)if(t.imported)tracks.put(t.uri,t);
  Uri source=MediaStore.Audio.Media.EXTERNAL_CONTENT_URI;
  String[] columns={"_id","title","artist","album","album_id","mime_type","duration","track","date_added"};
  try(Cursor c=context.getContentResolver().query(source,columns,"duration > 0",null,"title COLLATE NOCASE ASC")){
   if(c==null)throw new IOException("Android could not read the music library.");
   while(c.moveToNext()){String uri=ContentUris.withAppendedId(source,c.getLong(0)).toString();long album=c.getLong(4);tracks.put(uri,new Track(uri,c.getString(1),c.getString(2),c.getString(3),"media-album:"+album,c.getString(5),ContentUris.withAppendedId(Uri.parse("content://media/external/audio/albumart"),album).toString(),c.getLong(6),c.getInt(7),c.getLong(8),false));}
  }
  List<Track> result=new ArrayList<>(tracks.values());save(result);return result;
 }
 Track read(Uri uri) throws Exception {
  String filename=clean(uri.getLastPathSegment(),"Audio file");try(Cursor c=context.getContentResolver().query(uri,new String[]{OpenableColumns.DISPLAY_NAME},null,null,null)){if(c!=null&&c.moveToFirst())filename=c.getString(0);}catch(Exception ignored){}
  MediaMetadataRetriever r=new MediaMetadataRetriever();try{r.setDataSource(context,uri);String title=clean(r.extractMetadata(7),filename),artist=clean(r.extractMetadata(2),"Unknown artist"),album=clean(r.extractMetadata(1),"Singles & unknown albums"),albumArtist=clean(r.extractMetadata(13),artist);
   String mime=clean(r.extractMetadata(12),context.getContentResolver().getType(uri));if(mime==null||!mime.startsWith("audio/"))throw new IOException("Not a supported audio file: "+filename);
   return new Track(uri.toString(),title,artist,album,album+"\u0000"+albumArtist,mime,"",parse(r.extractMetadata(9)),(int)parse(r.extractMetadata(0)),System.currentTimeMillis()/1000,true);
  }finally{r.release();}
 }
 static long parse(String v){try{return Long.parseLong(v.split("/")[0]);}catch(Exception ignored){return 0;}}
 List<Track> add(List<Track> extra) throws Exception {LinkedHashMap<String,Track> all=new LinkedHashMap<>();for(Track t:load())all.put(t.uri,t);for(Track t:extra)all.put(t.uri,t);List<Track> result=new ArrayList<>(all.values());save(result);return result;}
 boolean liked(String uri){return prefs.getStringSet("likes",Collections.emptySet()).contains(uri);}
 void toggleLike(String uri){Set<String> s=new HashSet<>(prefs.getStringSet("likes",Collections.emptySet()));if(!s.add(uri))s.remove(uri);prefs.edit().putStringSet("likes",s).apply();}
 JSONObject playlists(){try{return new JSONObject(prefs.getString("playlists","{}"));}catch(Exception e){return new JSONObject();}}
 void writePlaylists(JSONObject o){prefs.edit().putString("playlists",o.toString()).apply();}
 String createPlaylist(String name) throws Exception {JSONObject o=playlists();String id=UUID.randomUUID().toString();o.put(id,new JSONObject().put("name",name).put("tracks",new JSONArray()));writePlaylists(o);return id;}
 void addToPlaylist(String id,String uri) throws Exception {JSONObject o=playlists(),p=o.getJSONObject(id);JSONArray a=p.getJSONArray("tracks");for(int i=0;i<a.length();i++)if(uri.equals(a.getString(i)))return;a.put(uri);writePlaylists(o);}
 List<Track> playlistTracks(String id,List<Track> library){JSONObject p=playlists().optJSONObject(id);List<Track> out=new ArrayList<>();if(p==null)return out;Map<String,Track> map=new HashMap<>();for(Track t:library)map.put(t.uri,t);JSONArray a=p.optJSONArray("tracks");if(a!=null)for(int i=0;i<a.length();i++){Track t=map.get(a.optString(i));if(t!=null)out.add(t);}return out;}
 static List<Track> filter(List<Track> tracks,String q){String query=q.trim().toLowerCase(Locale.ROOT);List<Track> out=new ArrayList<>();for(Track t:tracks)if((t.title+" "+t.artist+" "+t.album).toLowerCase(Locale.ROOT).contains(query))out.add(t);return out;}
 static Map<String,List<Track>> groups(List<Track> tracks,boolean artists){Map<String,List<Track>> out=new LinkedHashMap<>();List<Track> sorted=new ArrayList<>(tracks);sorted.sort(Comparator.comparing(t->(artists?t.artist:t.album).toLowerCase(Locale.ROOT)));for(Track t:sorted)out.computeIfAbsent(artists?t.artist:t.albumKey,k->new ArrayList<>()).add(t);for(List<Track> group:out.values())group.sort(Comparator.comparingInt((Track t)->t.number==0?Integer.MAX_VALUE:t.number).thenComparing(t->t.title));return out;}
}
