package com.plainplayer.app;
import org.json.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.regex.*;
/** Public subtitle add-on client. Sends title identity, never the media URL or credentials. */
final class AutoSubtitleClient {
 static final String BASE="https://opensubtitles-v3.strem.io";
 static final class Result {
  final String url,language,name; final boolean forced; final int score;
  Result(String u,String l,String n,boolean f,int s){url=u;language=l;name=n;forced=f;score=s;}
  String label(){return language.toUpperCase(Locale.ROOT)+" • "+name;}
 }
 static String language(String code){
  if(code==null)return "";String v=code.toLowerCase(Locale.ROOT).split("[-_]")[0];if(v.length()==2)return v;
  for(String iso:Locale.getISOLanguages())try{if(new Locale(iso).getISO3Language().equals(v))return iso;}catch(Exception ignored){}return v;
 }
 static String path(String imdb,int season,int episode){
  if(imdb==null||!imdb.matches("tt[0-9]{5,12}"))throw new IllegalArgumentException("No confirmed title ID. Open this video from its film or series details, or choose a subtitle file.");
  if(season>=0&&episode<1)throw new IllegalArgumentException("An exact episode is needed to find subtitles.");
  return "/subtitles/"+(season>=0?"series/"+imdb+":"+season+":"+episode:"movie/"+imdb)+".json";
 }
 List<Result> search(String imdb,int season,int episode,List<String> langs,String release,boolean forced) throws Exception {
  return parse(new JSONObject(new String(get(BASE+path(imdb,season,episode),2*1024*1024),StandardCharsets.UTF_8)),langs,release,forced);
 }
 static List<Result> parse(JSONObject root,List<String> langs,String release,boolean forcedOnly){
  List<Result> out=new ArrayList<>();JSONArray a=root.optJSONArray("subtitles");if(a==null)return out;
  List<String> preferred=new ArrayList<>();for(String l:langs)preferred.add(language(l));if(preferred.isEmpty())preferred.add("en");
  Set<String> seen=new HashSet<>(),tokens=tokens(release);
  for(int i=0;i<a.length();i++){
   JSONObject v=a.optJSONObject(i);if(v==null)continue;String lang=language(v.optString("lang"));int priority=preferred.indexOf(lang);if(priority<0)continue;
   String url=v.optString("url");if(!url.startsWith("https://")||!seen.add(url))continue;
   String name=v.optString("subtitleFileName",v.optString("movieReleaseName",v.optString("id","Subtitle")));
   boolean forced=v.optBoolean("forced",false)||Pattern.compile("(?i)(^|[ ._\\-\\[])forced([ ._\\-\\]]|$)").matcher(name).find();
   if(forcedOnly&&!forced)continue;int score=(preferred.size()-priority)*10000;
   for(String t:tokens(name+" "+v.optString("movieReleaseName")))if(tokens.contains(t))score+=10;
   if(!forcedOnly&&forced)score-=1000;out.add(new Result(url,lang,name,forced,score));
  }
  out.sort((a1,b)->Integer.compare(b.score,a1.score));return out;
 }
 private static Set<String> tokens(String value){Set<String> out=new HashSet<>();if(value!=null)for(String t:value.toLowerCase(Locale.ROOT).split("[^a-z0-9]+"))if(t.length()>2)out.add(t);return out;}
 File download(File cache,Result r,float offset) throws Exception {
  File dir=new File(cache,"automatic_subtitles");if(!dir.exists()&&!dir.mkdirs())throw new IOException("Cannot create subtitle cache.");
  StringBuilder hash=new StringBuilder();for(byte b:MessageDigest.getInstance("SHA-256").digest((r.url+":"+offset).getBytes(StandardCharsets.UTF_8)))hash.append(String.format(Locale.ROOT,"%02x",b&255));
  String key=hash.toString();File dest=new File(dir,key+".srt"),vtt=new File(dir,key+".vtt");if(dest.isFile())return dest;if(vtt.isFile())return vtt;
  String text=new String(get(r.url,8*1024*1024),StandardCharsets.UTF_8).replace("\uFEFF","");
  if(!Pattern.compile("\\d{2,}:\\d{2}:\\d{2}[,.]\\d{3}\\s+-->").matcher(text).find())throw new IOException("No usable SRT/VTT subtitles returned. Try another match.");
  if(text.trim().startsWith("WEBVTT"))dest=vtt;text=shift(text,Math.round(offset*1000));
  File[] old=dir.listFiles();if(old!=null&&old.length>=40){Arrays.sort(old,Comparator.comparingLong(File::lastModified));for(int i=0;i<=old.length-40;i++)old[i].delete();}
  File tmp=File.createTempFile("subtitle-",".part",dir);try{try(FileOutputStream out=new FileOutputStream(tmp)){out.write(text.getBytes(StandardCharsets.UTF_8));}if(!tmp.renameTo(dest))throw new IOException("Cannot save subtitle.");}finally{tmp.delete();}return dest;
 }
 static String shift(String text,long ms){Matcher m=Pattern.compile("(?m)^(\\d{2,}:\\d{2}:\\d{2}[,.]\\d{3})(\\s+-->\\s+)(\\d{2,}:\\d{2}:\\d{2}[,.]\\d{3})").matcher(text);StringBuffer out=new StringBuffer();while(m.find())m.appendReplacement(out,Matcher.quoteReplacement(time(m.group(1),ms)+m.group(2)+time(m.group(3),ms)));m.appendTail(out);return out.toString();}
 private static String time(String s,long shift){String[] v=s.split("[:,.]");long t=Math.max(0,Long.parseLong(v[0])*3600000+Long.parseLong(v[1])*60000+Long.parseLong(v[2])*1000+Long.parseLong(v[3])+shift);return String.format(Locale.ROOT,"%02d:%02d:%02d%c%03d",t/3600000,t/60000%60,t/1000%60,s.charAt(s.length()-4),t%1000);}
 private static byte[] get(String url,int max) throws Exception {
  for(int redirects=0;redirects<4;redirects++){
   URL target=new URL(url);if(!"https".equals(target.getProtocol()))throw new IOException("Subtitle service requires HTTPS.");
   HttpURLConnection c=(HttpURLConnection)target.openConnection();c.setConnectTimeout(10000);c.setReadTimeout(15000);c.setInstanceFollowRedirects(false);c.setRequestProperty("User-Agent","PlainPlayer/3.3.1");
   try{int code=c.getResponseCode();if(code>=300&&code<400){String location=c.getHeaderField("Location");if(location==null)throw new IOException("Invalid subtitle redirect.");url=new URL(target,location).toString();continue;}
    if(code!=200)throw new IOException("Subtitle service unavailable (HTTP "+code+"). Try again later.");
    try(InputStream in=c.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1){if(out.size()+n>max)throw new IOException("Subtitle response too large.");out.write(b,0,n);}return out.toByteArray();}
   }finally{c.disconnect();}
  }throw new IOException("Too many subtitle redirects.");
 }
}
