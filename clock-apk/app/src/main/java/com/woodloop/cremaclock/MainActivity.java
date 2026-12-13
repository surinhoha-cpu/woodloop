package com.woodloop.cremaclock;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Bundle;
import android.os.Handler;
import android.os.Build;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.BroadcastReceiver;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.RectF;
import android.graphics.Color;
import android.view.View;
import android.view.WindowManager;
import android.view.MotionEvent;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.text.InputType;
import org.json.JSONObject;
import org.json.JSONArray;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.Calendar;
import java.util.Locale;
import java.util.TimeZone;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLContext;

public class MainActivity extends Activity {
    private Dashboard dashboard;
    private final Handler handler = new Handler();
    private String city = "Perth";
    private String cityTimeZone = "Australia/Perth";
    private double latitude = -31.9523, longitude = 115.8613;
    private int battery = 100;
    private boolean batteryKnown = false;
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (dashboard != null) dashboard.invalidate();
            handler.postDelayed(this, 60000);
        }
    };

    private final BroadcastReceiver batteryReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            int level = intent.getIntExtra("level", -1);
            int scale = intent.getIntExtra("scale", 100);
            if (level >= 0 && scale > 0) {
                battery = Math.round(level * 100f / scale);
                batteryKnown = true;
                if (dashboard != null) dashboard.invalidate();
            }
        }
    };

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON | WindowManager.LayoutParams.FLAG_FULLSCREEN);
        hideSystemUi();
        city = getPreferences(0).getString("city", "Perth");
        cityTimeZone = getPreferences(0).getString("city_timezone", "Australia/Perth");
        latitude = Double.longBitsToDouble(getPreferences(0).getLong("lat", Double.doubleToLongBits(-31.9523)));
        longitude = Double.longBitsToDouble(getPreferences(0).getLong("lon", Double.doubleToLongBits(115.8613)));
        dashboard = new Dashboard(this);
        setContentView(dashboard);
        registerReceiver(batteryReceiver, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        handler.post(tick);
    }

    private void hideSystemUi() {
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
    }

    @Override public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) hideSystemUi();
    }

    @Override protected void onDestroy() {
        handler.removeCallbacks(tick);
        if(dashboard!=null) handler.removeCallbacks(dashboard.timerTick);
        try { unregisterReceiver(batteryReceiver); } catch (Exception ignored) {}
        super.onDestroy();
    }

    private void showCityPicker() {
        final String[] choices = {"Perth", "Melbourne", "Seoul"};
        new AlertDialog.Builder(this).setTitle("Choose city")
            .setItems(choices, (dialog, which) -> {
                if (which == 0) setCity("Perth", -31.9523, 115.8613, "Australia/Perth");
                else if (which == 1) setCity("Melbourne", -37.8136, 144.9631, "Australia/Melbourne");
                else if (which == 2) setCity("Seoul", 37.5665, 126.9780, "Asia/Seoul");
            }).show();
    }

    private void setCity(String name, double lat, double lon, String timeZone) {
        city = name; latitude = lat; longitude = lon; cityTimeZone = timeZone;
        getPreferences(0).edit().putString("city", city).putString("city_timezone", cityTimeZone).putLong("lat", Double.doubleToLongBits(lat)).putLong("lon", Double.doubleToLongBits(lon)).apply();
        dashboard.invalidate();
    }

    private class Dashboard extends View {
        private final Paint p = new Paint(3);
        private final Calendar cal = Calendar.getInstance();
        private final Calendar shownMonth = Calendar.getInstance();
        private final String[] weekdays = {"SUN","MON","TUE","WED","THU","FRI","SAT"};
        private final String[] months = {"January","February","March","April","May","June","July","August","September","October","November","December"};
        private float sx, sy;
        private boolean completed=false, running=false, dragging=false;
        private int chosen=30; private long remaining=1800000, deadline=0;
        private final Runnable timerTick=new Runnable(){ public void run(){ if(running){remaining=Math.max(0,deadline-android.os.SystemClock.elapsedRealtime()); if(remaining==0){running=false; completed=true; android.media.ToneGenerator tone=new android.media.ToneGenerator(android.media.AudioManager.STREAM_MUSIC,80); tone.startTone(android.media.ToneGenerator.TONE_PROP_BEEP,500); handler.postDelayed(()->tone.release(),700);} invalidate(); if(running) handler.postDelayed(this,Math.max(1,remaining%1000L==0?1000L:remaining%1000L)); } }};
        private void drawFocus(Canvas c){
            float x=1092,y=816,r=113;
            if(completed){
                p.setColor(Color.BLACK);p.setStyle(Paint.Style.FILL);c.drawRoundRect(new RectF(840,590,1344,1008),19,19,p);
                p.setColor(Color.WHITE);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(4);c.drawCircle(x,686,40,p);c.drawLine(x-18,686,x-4,700,p);c.drawLine(x-4,700,x+22,672,p);p.setStyle(Paint.Style.FILL);
                whiteText(c,"Time's up!",x,785,53,true);whiteText(c,"Focus session complete",x,835,29,false);
                p.setColor(Color.WHITE);c.drawRoundRect(new RectF(940,890,1244,967),10,10,p);text(c,"Done",x,941,34,true,Paint.Align.CENTER);return;
            }
            text(c,"Focus timer",x,634,38,true,Paint.Align.CENTER);
            p.setColor(Color.BLACK);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(3);c.drawCircle(x,y,r,p);p.setStyle(Paint.Style.FILL);
            c.drawArc(new RectF(x-r,y-r,x+r,y+r),-90,360f*(float)Math.ceil(remaining/60000.0)/60f,true,p);
            p.setColor(Color.WHITE);c.drawCircle(x,y,67,p);
            for(int i=0;i<12;i++){double a=i*Math.PI/6;text(c,i==0?"60":""+(i*5),x+(float)Math.sin(a)*142,y-(float)Math.cos(a)*142+8,23,false,Paint.Align.CENTER);}
            long seconds=(remaining+999)/1000;text(c,String.format(Locale.ENGLISH,"%02d:%02d",seconds/60,seconds%60),x,y+14,40,true,Paint.Align.CENTER);
            text(c,"Reset",989,986,32,false,Paint.Align.CENTER);text(c,running?"Pause":"Start",1195,986,34,true,Paint.Align.CENTER);
        }
        private void whiteText(Canvas c,String s,float x,float y,float size,boolean bold){p.setColor(Color.WHITE);p.setStyle(Paint.Style.FILL);p.setTextSize(size);p.setTypeface(Typeface.create("sans-serif",bold?Typeface.BOLD:Typeface.NORMAL));p.setTextAlign(Paint.Align.CENTER);c.drawText(s,x,y,p);}
        private void adjustDial(float x,float y){double a=Math.atan2(x-1092,816-y);if(a<0)a+=2*Math.PI;chosen=Math.max(5,Math.min(60,(int)Math.round(a*12/(2*Math.PI))*5));if(a<0.12)chosen=60;remaining=chosen*60000L;invalidate();}
        Dashboard(Context c) { super(c); setLayerType(View.LAYER_TYPE_SOFTWARE, null); }

        private void text(Canvas c, String s, float x, float y, float size, boolean bold, Paint.Align align) {
            p.setColor(Color.BLACK); p.setStyle(Paint.Style.FILL); p.setTextSize(size);
            p.setTypeface(bold ? Typeface.create("sans-serif", Typeface.BOLD) : Typeface.create("sans-serif", Typeface.NORMAL));
            p.setTextAlign(align); c.drawText(s, x, y, p);
        }
        private void line(Canvas c, float x1, float y1, float x2, float y2, float width) {
            p.setColor(Color.BLACK); p.setStrokeWidth(width); p.setStyle(Paint.Style.STROKE); c.drawLine(x1,y1,x2,y2,p); p.setStyle(Paint.Style.FILL);
        }
        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float w=getWidth(), h=getHeight();
            float fit=Math.min(w/1440f,h/1080f); sx=fit; sy=fit;
            canvas.save(); canvas.translate((w-1440f*fit)/2f,(h-1080f*fit)/2f); canvas.scale(fit,fit);
            p.setColor(Color.WHITE); canvas.drawColor(Color.WHITE);
            p.setColor(Color.BLACK); p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(4); canvas.drawRoundRect(new RectF(20,20,1420,1060),42,42,p); p.setStyle(Paint.Style.FILL);
            cal.setTimeZone(TimeZone.getTimeZone(cityTimeZone));
            shownMonth.setTimeZone(TimeZone.getTimeZone(cityTimeZone));
            cal.setTimeInMillis(System.currentTimeMillis());
            String date = new java.text.SimpleDateFormat("EEEE, MMMM d",Locale.ENGLISH) {{ setTimeZone(TimeZone.getTimeZone(cityTimeZone)); }}.format(cal.getTime());
            text(canvas,date,720,115,36,false,Paint.Align.CENTER);
            if (batteryKnown) {
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(4); canvas.drawRoundRect(new RectF(1200,60,1252,88),4,4,p); canvas.drawRect(1253,68,1259,80,p);
                p.setStyle(Paint.Style.FILL); canvas.drawRect(1205,65,1205+42*battery/100f,83,p);
                text(canvas,battery+"%",1275,84,30,false,Paint.Align.LEFT);
            }
            // Main clock
            String time = String.format(Locale.ENGLISH,"%02d:%02d",cal.get(Calendar.HOUR_OF_DAY),cal.get(Calendar.MINUTE));
            text(canvas,time.substring(0,2),665,434,350,true,Paint.Align.RIGHT);
            text(canvas,time.substring(3),775,434,350,true,Paint.Align.LEFT);
            p.setColor(Color.BLACK);canvas.drawCircle(720,266,21,p);canvas.drawCircle(720,357,21,p);
            text(canvas,city+"  ›",720,497,32,false,Paint.Align.CENTER);
            // Calendar, right side
            int month=shownMonth.get(Calendar.MONTH), year=shownMonth.get(Calendar.YEAR), today=cal.get(Calendar.DAY_OF_MONTH);
            float cx=398;
            text(canvas,months[month]+" "+year, cx,634,38,true,Paint.Align.CENTER);
            text(canvas,"‹",103,634,45,false,Paint.Align.CENTER); text(canvas,"›",693,634,45,false,Paint.Align.CENTER);
            float startX=110, cell=96, headY=703, rowY=756, rowH=46;
            line(canvas,74,665,722,665,1);
            for(int i=0;i<7;i++) text(canvas,weekdays[i],startX+i*cell,headY,18,true,Paint.Align.CENTER);
            Calendar first=(Calendar)shownMonth.clone(); first.set(Calendar.DAY_OF_MONTH,1);
            int offset=first.get(Calendar.DAY_OF_WEEK)-1, days=shownMonth.getActualMaximum(Calendar.DAY_OF_MONTH);
            for(int d=1;d<=days;d++) {
                int pos=offset+d-1, col=pos%7, row=pos/7;
                float x=startX+col*cell, y=rowY+row*rowH;
                if(d==today && month==cal.get(Calendar.MONTH) && year==cal.get(Calendar.YEAR)) {
                    p.setColor(Color.BLACK); p.setStyle(Paint.Style.FILL); canvas.drawRoundRect(new RectF(x-29,y-33,x+29,y+9),10,10,p);
                    p.setColor(Color.WHITE); p.setTextSize(34); p.setTypeface(Typeface.DEFAULT_BOLD); p.setTextAlign(Paint.Align.CENTER); canvas.drawText(""+d,x,y,p);
                } else text(canvas,""+d,x,y,34,false,Paint.Align.CENTER);
            }
            drawFocus(canvas);
            canvas.restore();
        }
        @Override public boolean onTouchEvent(MotionEvent e){
            if(sx<=0)return true;
            float x=(e.getX()-(getWidth()-1440f*sx)/2)/sx,y=(e.getY()-(getHeight()-1080f*sx)/2)/sx;
            int a=e.getAction();
            if(a==MotionEvent.ACTION_DOWN && !completed && !running && Math.abs(Math.hypot(x-1092,y-816)-113)<65){dragging=true;adjustDial(x,y);return true;}
            if(a==MotionEvent.ACTION_MOVE && dragging){adjustDial(x,y);return true;}
            if(a==MotionEvent.ACTION_CANCEL){dragging=false;return true;}
            if(a!=MotionEvent.ACTION_UP)return true;
            if(dragging){dragging=false;return true;}
            if(x>540&&x<900&&y>450&&y<535){showCityPicker();return true;}
            if(y>585&&y<660&&x<750){if(x<180)shownMonth.add(Calendar.MONTH,-1);else if(x>620)shownMonth.add(Calendar.MONTH,1);invalidate();return true;}
            if(completed){if(x>940&&x<1244&&y>890&&y<967){completed=false;remaining=chosen*60000L;invalidate();}return true;}
            if(y>945&&y<1030&&x>880&&x<1300){
                if(x<1092){running=false;handler.removeCallbacks(timerTick);remaining=chosen*60000L;}
                else if(running){remaining=Math.max(0,deadline-android.os.SystemClock.elapsedRealtime());running=false;handler.removeCallbacks(timerTick);if(remaining==0)completed=true;}
                else{if(remaining==0)remaining=chosen*60000L;deadline=android.os.SystemClock.elapsedRealtime()+remaining;running=true;handler.post(timerTick);}
                invalidate();
            }
            return true;
        }
    }
}
