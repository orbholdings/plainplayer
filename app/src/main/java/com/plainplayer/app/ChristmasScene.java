package com.plainplayer.app;
import android.content.Context;
import android.graphics.*;
import android.view.View;
/** Lightweight vector winter scene, with no downloads or background animation. */
final class ChristmasScene extends View {
 private final Paint paint=new Paint(3);
 ChristmasScene(Context context) {super(context);setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);}
 @Override protected void onDraw(Canvas canvas) {
  super.onDraw(canvas);float w=getWidth(),h=getHeight();
  paint.setColor(0xffffe4a6);canvas.drawCircle(w*.77f,h*.25f,h*.13f,paint);
  for(int i=0;i<50;i++){float x=((i*73+17)%997)/997f*w,y=((i*41+19)%101)/140f*h;paint.setColor(i%4==0?0xffffda8a:0xff8db9b0);canvas.drawCircle(x,y,i%3+1,paint);}
  paint.setColor(0xff23564b);canvas.drawOval(-w*.2f,h*.7f,w*.8f,h*1.6f,paint);
  paint.setColor(0xff327064);canvas.drawOval(w*.35f,h*.8f,w*1.2f,h*1.7f,paint);
  for(int i=0;i<9;i++) {float x=w*(i+.5f)/9,base=h*.94f,top=h*(i%2==0?.35f:.53f),r=h*.17f;
   Path tree=new Path();tree.moveTo(x,top);tree.lineTo(x-r,base);tree.lineTo(x+r,base);tree.close();paint.setColor(i%2==0?0xff123e35:0xff1b4c40);canvas.drawPath(tree,paint);
   paint.setColor(0xffe8e6cf);canvas.drawCircle(x,top,2,paint);
   paint.setColor(0xffffd684);for(int k=1;k<=3;k++)canvas.drawCircle(x+(k%2==0?-1:1)*r*k/5,top+(base-top)*k/4,2,paint);
  }
 }
}
