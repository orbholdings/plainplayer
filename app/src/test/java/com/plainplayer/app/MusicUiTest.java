package com.plainplayer.app;
import android.graphics.*;
import android.view.*;
import android.widget.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import java.io.*;
import java.util.*;
import static org.junit.Assert.*;
@RunWith(RobolectricTestRunner.class) @Config(sdk=34,qualifiers="w393dp-h873dp-port-xhdpi-finger")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class MusicUiTest {
 @Before public void leavePlaybackServiceUnbound() {
  // These tests cover library UI, not the remote Media3 binder. Robolectric
  // otherwise delivers an empty onServiceConnected callback for this service.
  var app=RuntimeEnvironment.getApplication();
  var shadow=org.robolectric.Shadows.shadowOf(app);
  shadow.declareComponentUnbindable(new android.content.ComponentName(app, PlaybackService.class));
  shadow.declareActionUnbindable("androidx.media3.session.MediaLibraryService");
  shadow.declareActionUnbindable("androidx.media3.session.MediaSessionService");
 }
 private TextView find(View v,String label){if(v instanceof TextView && label.equals(((TextView)v).getText().toString()))return (TextView)v;if(v instanceof ViewGroup)for(int i=0;i<((ViewGroup)v).getChildCount();i++){TextView f=find(((ViewGroup)v).getChildAt(i),label);if(f!=null)return f;}return null;}
 @Test public void emptyLibraryOffersScanAndCloudImport(){try(var c=Robolectric.buildActivity(MusicActivity.class).setup()){View root=c.get().getWindow().getDecorView();assertNotNull(find(root,"Find music on this device"));assertNotNull(find(root,"Choose files / import from Drive"));assertNotNull(find(root,"Online Video"));}}
 @Test public void populatedLibraryNavigatesToSongsAndPlaylists() throws Exception {
  MusicStore store=new MusicStore(RuntimeEnvironment.getApplication());List<MusicStore.Track> tracks=new ArrayList<>();
  String[] albums={"Midnight sketches","The long way home","Golden hour","A quieter place"};String[] artists={"North Coast","The Paper Kites","Rose & River","Sunday Club"};
  for(int i=0;i<12;i++)tracks.add(new MusicStore.Track("file:///fixture/"+i+".mp3","Track "+(i+1),artists[i/3],albums[i/3],"album"+(i/3),"audio/mpeg","",180000,i%3+1,0,true));store.save(tracks);
  try(var c=Robolectric.buildActivity(MusicActivity.class).setup()){
   View root=c.get().getWindow().getDecorView();assertNotNull(find(root,"Your record shelf"));
   root.measure(View.MeasureSpec.makeMeasureSpec(786,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(1746,View.MeasureSpec.EXACTLY));root.layout(0,0,786,1746);
   String out=System.getProperty("plainplayer.screenshot.dir");if(out!=null){new File(out).mkdirs();Bitmap b=Bitmap.createBitmap(786,1746,Bitmap.Config.ARGB_8888);root.draw(new Canvas(b));try(FileOutputStream f=new FileOutputStream(new File(out,"Music-home.png"))){b.compress(Bitmap.CompressFormat.PNG,100,f);}}
   find(root,"Songs").performClick();assertNotNull(find(c.get().getWindow().getDecorView(),"All your songs"));
   find(c.get().getWindow().getDecorView(),"Playlists").performClick();assertNotNull(find(c.get().getWindow().getDecorView(),"＋ New playlist"));
  }
 }
}
