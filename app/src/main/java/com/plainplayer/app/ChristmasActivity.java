package com.plainplayer.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import java.time.LocalDate;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.WindowCompat;

/** Offline calendar; film selection uses the existing PlainPlayer source picker. */
public final class ChristmasActivity extends Activity {
    private final int gold=0xffffd98a, cream=0xfffff5de;
    private int selectedDay;
    private String profile;
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        profile=new ProfileStore(this).active().id;
        if(state!=null) selectedDay=state.getInt("selectedDay");
        WindowCompat.setDecorFitsSystemWindows(getWindow(),false);
        getWindow().setStatusBarColor(0xff081c1c);
        getWindow().setNavigationBarColor(0xff081c1c);
    }
    @Override protected void onResume() { super.onResume(); render(); }
    @Override protected void onSaveInstanceState(Bundle state) { super.onSaveInstanceState(state); state.putInt("selectedDay",selectedDay); }
    private int dp(int n) { return (int)(n*getResources().getDisplayMetrics().density+.5f); }
    private TextView text(String s,int size,int color) {
        TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);t.setGravity(Gravity.CENTER);t.setPadding(dp(8),dp(8),dp(8),dp(8));return t;
    }
    static GradientDrawable background(int a,int b) {
        GradientDrawable d=new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{a,b});d.setCornerRadius(24);d.setStroke(2,0xffcda967);return d;
    }
    private CharSequence doorLabel(int day,String status) {
        String number=(day==25?"★ ":"")+day;
        android.text.SpannableString label=new android.text.SpannableString(number+"\n"+status);
        label.setSpan(new android.text.style.AbsoluteSizeSpan(30,true),0,number.length(),0);
        return label;
    }
    private void render() {
        LocalDate now=LocalDate.now(); int unlocked=ChristmasAdvent.unlocked(now);
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);scroll.setBackgroundColor(0xff081c1c);
        LinearLayout page=new LinearLayout(this);page.setOrientation(1);page.setPadding(dp(20),dp(12),dp(20),dp(28));
        scroll.addView(page);setContentView(scroll);
        ViewCompat.setOnApplyWindowInsetsListener(scroll,(v,insets)->{ Insets i=insets.getInsets(WindowInsetsCompat.Type.systemBars());v.setPadding(i.left,i.top,i.right,i.bottom);return insets; });
        TextView back=text("‹  Back to PlainPlayer",14,gold);back.setGravity(Gravity.LEFT|Gravity.CENTER_VERTICAL);back.setFocusable(true);back.setOnClickListener(v->finish());page.addView(back);DeviceUi.addRemoteFocusStyle(back);
        page.addView(text("✦  PLAINPLAYER CHRISTMAS  ✦",12,gold));
        TextView heading=text("A little Christmas\nEvery night.",34,cream);heading.setTypeface(Typeface.SERIF,Typeface.BOLD);page.addView(heading);
        page.addView(text("25 doors. 25 festive films. One cosy countdown.",14,cream));
        page.addView(text(unlocked==0 ? "Your first door opens on 1 December" : unlocked==25 ? "Merry Christmas — every door is open!" : "December "+unlocked+" • Your next film is waiting",15,gold));
        page.addView(new ChristmasScene(this),new LinearLayout.LayoutParams(-1,dp(110)));
        int cols=DeviceUi.isTelevision(this)||getResources().getConfiguration().screenWidthDp>=600?5:3;
        TextView initial=null;
        for(int start=1;start<=25;start+=cols) {
            LinearLayout row=new LinearLayout(this);page.addView(row,new LinearLayout.LayoutParams(-1,-2));
            for(int c=0;c<cols;c++) {
                final int day=start+c;
                LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(112),1);lp.setMargins(dp(5),dp(5),dp(5),dp(5));
                if(day>25){row.addView(new View(this),lp);continue;}
                boolean open=day<=unlocked;
                boolean seen=getSharedPreferences("christmas_advent",0).getBoolean(ChristmasAdvent.key(now,day,profile),false);
                String status=open?(seen?"Open again":day==unlocked?"OPEN TODAY":"Reveal film"):"DECEMBER";
                TextView door=text("",12,open?cream:0xffa6b5ac);
                door.setText(doorLabel(day,status));
                door.setContentDescription("December "+day+", "+(open?status:"locked until December "+day));
                door.setTypeface(Typeface.DEFAULT,Typeface.BOLD);door.setBackground(background(open?(day%2==0?0xff7b2437:0xff165647):0xff192e30,0xff102725));
                door.setFocusable(true);row.addView(door,lp);
                door.setOnFocusChangeListener((v,focus)->{door.setBackground(background(focus?0xffac7933:open?(day%2==0?0xff7b2437:0xff165647):0xff192e30,0xff102725));});
                door.setOnClickListener(v->{selectedDay=day;if(day>ChristmasAdvent.unlocked(LocalDate.now())) {Toast.makeText(this,"This door opens on "+day+" December",Toast.LENGTH_SHORT).show();return;}reveal(day,door);});
                if(day==(selectedDay>0?selectedDay:Math.max(1,unlocked)))initial=door;
            }
        }
        page.addView(text("Missed a night? Earlier doors stay open throughout December.\nFilms open in your usual PlainPlayer watch screen.",12,0xffa6b5ac));
        if(initial!=null&&DeviceUi.isTelevision(this))initial.requestFocus();
    }
    private void reveal(int day,TextView door) {
        ChristmasAdvent.Film film=ChristmasAdvent.FILMS[day-1];
        getSharedPreferences("christmas_advent",0).edit().putBoolean(ChristmasAdvent.key(LocalDate.now(),day,profile),true).apply();
        door.setText(doorLabel(day,"Open again"));
        LinearLayout box=new LinearLayout(this);box.setOrientation(1);box.setPadding(dp(24),dp(20),dp(24),dp(20));box.setBackground(background(0xff194d3f,0xff091e20));
        box.addView(text("✦  DECEMBER "+day+"  ✦",14,gold));box.addView(text("Tonight’s Christmas film",16,cream));
        TextView name=text(film.title,30,cream);name.setTypeface(Typeface.SERIF,Typeface.BOLD);box.addView(name);box.addView(text(film.year,16,gold));
        box.addView(text("Get cosy, grab a blanket and enjoy a little Christmas.",15,cream));
        new AlertDialog.Builder(this).setView(box).setPositiveButton("Find & watch",(d,w)->startActivity(new Intent(this,TorBoxActivity.class)
            .putExtra(TorBoxActivity.EXTRA_RETURN_TO_CALLER,true).putExtra(TorBoxActivity.EXTRA_OPEN_YEAR,film.year)
            .putExtra(TorBoxActivity.EXTRA_OPEN_IMDB_ID,film.imdb).putExtra(TorBoxActivity.EXTRA_OPEN_MEDIA_TYPE,"movie").putExtra(TorBoxActivity.EXTRA_OPEN_TITLE,film.title)))
            .setNegativeButton("Back to calendar",null).show();
    }
}
