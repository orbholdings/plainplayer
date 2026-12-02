package com.plainplayer.app;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowAlertDialog;
import java.time.LocalDate;
import java.io.File;
import java.io.FileOutputStream;
import static org.junit.Assert.*;
@RunWith(RobolectricTestRunner.class)
@Config(sdk=34,qualifiers="w393dp-h873dp-port-xhdpi-finger")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class ChristmasUiTest {
 private View find(View v,String description) {
  if(description.contentEquals(v.getContentDescription()==null?"":v.getContentDescription()))return v;
  if(v instanceof ViewGroup)for(int i=0;i<((ViewGroup)v).getChildCount();i++){View f=find(((ViewGroup)v).getChildAt(i),description);if(f!=null)return f;}
  return null;
 }
 @Test @Config(qualifiers="w960dp-h540dp-land-television-notouch")
 public void futureDoorsStayLockedOnTv() {
  try(var controller=Robolectric.buildActivity(ChristmasActivity.class).setup()) {
   int unlocked=ChristmasAdvent.unlocked(LocalDate.now());
   if(unlocked<25) {
    int next=unlocked+1;
    View door=find(controller.get().getWindow().getDecorView(),"December "+next+", locked until December "+next);
    assertNotNull(door);assertTrue(door.isFocusable());door.performClick();
    assertNull(Shadows.shadowOf(controller.get()).getNextStartedActivity());
    assertEquals("This door opens on "+next+" December",org.robolectric.shadows.ShadowToast.getTextOfLatestToast());
   }
  }
 }
 @Test public void revealedFilmOpensExistingWatchScreen() throws Exception {
  try(var controller=Robolectric.buildActivity(ChristmasActivity.class).setup()) {
   ChristmasActivity a=controller.get(); View root=a.getWindow().getDecorView();
   int unlocked=ChristmasAdvent.unlocked(LocalDate.now());
   if(unlocked>0) {
    View door=find(root,"December 1, "+(unlocked==1?"OPEN TODAY":"Reveal film"));assertNotNull(door);door.performClick();
    AlertDialog dialog=ShadowAlertDialog.getLatestAlertDialog();assertNotNull(dialog);
    dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
    Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
    Intent intent=Shadows.shadowOf(a).getNextStartedActivity();assertEquals(TorBoxActivity.class.getName(),intent.getComponent().getClassName());assertEquals("tt0319343",intent.getStringExtra(TorBoxActivity.EXTRA_OPEN_IMDB_ID));
   }
   root.measure(View.MeasureSpec.makeMeasureSpec(786,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(1746,View.MeasureSpec.EXACTLY));root.layout(0,0,786,1746);
   String output=System.getProperty("plainplayer.screenshot.dir");
   if(output!=null){new File(output).mkdirs();Bitmap bitmap=Bitmap.createBitmap(786,1746,Bitmap.Config.ARGB_8888);root.draw(new Canvas(bitmap));try(FileOutputStream f=new FileOutputStream(new File(output,"Christmas-calendar.png"))){bitmap.compress(Bitmap.CompressFormat.PNG,100,f);}}
  }
 }
}
