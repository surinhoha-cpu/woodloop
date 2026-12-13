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
        final java.util.Set<String> fav=new java.util.HashSet<>(getPreferences(0).getStringSet("favorite_zones",new java.util.HashSet<String>()));
        final java.util.ArrayList<String> zones=new java.util.ArrayList<>();
        for(String id:TimeZone.getAvailableIDs()) if(id.contains("/")&&!id.startsWith("Etc/")) zones.add(id);
        java.util.Collections.sort(zones);
        LinearLayout layout=new LinearLayout(this);layout.setOrientation(1);
        EditText search=new EditText(this);search.setSingleLine(true);search.setHint("Search city or region");layout.addView(search);
        android.widget.ListView list=new android.widget.ListView(this);layout.addView(list,new LinearLayout.LayoutParams(-1,0,1));
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Choose city").setView(layout).setNegativeButton("Close",null).create();
        java.util.ArrayList<String> visible=new java.util.ArrayList<>();
        android.widget.BaseAdapter adapter=new android.widget.BaseAdapter(){
            public int getCount(){return visible.size();}
            public Object getItem(int i){return visible.get(i);}
            public long getItemId(int i){return i;}
            public View getView(int i,View old,android.view.ViewGroup parent){
                String zone=visible.get(i);
                LinearLayout row=new LinearLayout(MainActivity.this);row.setGravity(android.view.Gravity.CENTER_VERTICAL);
                TextView label=new TextView(new android.view.ContextThemeWrapper(MainActivity.this,android.R.style.Theme_Holo_Light));label.setTextSize(18);label.setPadding(16,12,8,12);
                label.setText((zone.equals(cityTimeZone)?"✓  ":"")+zone.replace('_',' '));row.addView(label,new LinearLayout.LayoutParams(0,-2,1));
                android.widget.Button star=new android.widget.Button(new android.view.ContextThemeWrapper(MainActivity.this,android.R.style.Theme_Holo_Light));star.setText(fav.contains(zone)?"★":"☆");row.addView(star,new LinearLayout.LayoutParams(64,-2));
                label.setOnClickListener(v->{setCity(zone.substring(zone.lastIndexOf('/')+1).replace('_',' '),0,0,zone);dialog.dismiss();});
                star.setOnClickListener(v->{if(!fav.add(zone))fav.remove(zone);getPreferences(0).edit().putStringSet("favorite_zones",new java.util.HashSet<>(fav)).apply();refresh();});
                return row;
            }
            private void refresh(){visible.clear();String q=search.getText().toString().toLowerCase(Locale.ROOT);for(int pass=0;pass<2;pass++)for(String z:zones)if(fav.contains(z)==(pass==0)&&z.replace('_',' ').toLowerCase(Locale.ROOT).contains(q))visible.add(z);notifyDataSetChanged();}
        };
        Runnable refresh=()->{visible.clear();String q=search.getText().toString().toLowerCase(Locale.ROOT);for(int pass=0;pass<2;pass++)for(String z:zones)if(fav.contains(z)==(pass==0)&&z.replace('_',' ').toLowerCase(Locale.ROOT).contains(q))visible.add(z);adapter.notifyDataSetChanged();};
        list.setAdapter(adapter);refresh.run();
        search.addTextChangedListener(new android.text.TextWatcher(){public void beforeTextChanged(CharSequence q,int st,int count,int after){}public void onTextChanged(CharSequence q,int st,int before,int count){refresh.run();}public void afterTextChanged(android.text.Editable e){}});
        dialog.show();dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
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
        private int page=0;
        private final Calendar progressMonth=Calendar.getInstance(TimeZone.getTimeZone(cityTimeZone));
        private final Calendar habitMonth=Calendar.getInstance(TimeZone.getTimeZone(cityTimeZone));
        private boolean completed=false, running=false, dragging=false;
        private int chosen=30; private long remaining=1800000, deadline=0;
        private final Runnable timerTick=new Runnable(){ public void run(){ if(running){remaining=Math.max(0,deadline-android.os.SystemClock.elapsedRealtime()); if(remaining==0){running=false; completed=true; android.media.ToneGenerator tone=new android.media.ToneGenerator(android.media.AudioManager.STREAM_MUSIC,80); tone.startTone(android.media.ToneGenerator.TONE_PROP_BEEP,500); handler.postDelayed(()->tone.release(),700);} if(page==1 || completed) invalidate(); if(running) handler.postDelayed(this,Math.max(1,remaining%1000L==0?1000L:remaining%1000L)); } }};
        private void drawFocus(Canvas c){
            float x=698,y=535,r=270;
            if(completed){
                p.setColor(Color.BLACK);p.setStyle(Paint.Style.FILL);c.drawRoundRect(new RectF(278,220,1118,950),19,19,p);
                p.setColor(Color.WHITE);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(4);c.drawCircle(x,390,40,p);c.drawLine(x-18,390,x-4,404,p);c.drawLine(x-4,404,x+22,376,p);p.setStyle(Paint.Style.FILL);
                whiteText(c,"Time's up!",x,550,70,true);whiteText(c,"Focus session complete",x,620,38,false);
                p.setColor(Color.WHITE);c.drawRoundRect(new RectF(508,740,888,850),10,10,p);text(c,"Done",x,810,42,true,Paint.Align.CENTER);return;
            }
            text(c,"Focus timer",x,140,55,true,Paint.Align.CENTER);
            p.setColor(Color.BLACK);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(3);c.drawCircle(x,y,r,p);p.setStyle(Paint.Style.FILL);
            c.drawArc(new RectF(x-r,y-r,x+r,y+r),-90,360f*(float)Math.ceil(remaining/60000.0)/60f,true,p);
            p.setColor(Color.WHITE);c.drawCircle(x,y,185,p);
            for(int i=0;i<12;i++){double a=i*Math.PI/6;text(c,i==0?"60":""+(i*5),x+(float)Math.sin(a)*310,y-(float)Math.cos(a)*310+8,23,false,Paint.Align.CENTER);}
            long seconds=(remaining+999)/1000;text(c,String.format(Locale.ENGLISH,"%02d:%02d",seconds/60,seconds%60),x,y+28,90,true,Paint.Align.CENTER);
            text(c,"Reset",478,960,48,false,Paint.Align.CENTER);text(c,running?"Pause":"Start",918,960,48,true,Paint.Align.CENTER);
        }
        private void whiteText(Canvas c,String s,float x,float y,float size,boolean bold){p.setColor(Color.WHITE);p.setStyle(Paint.Style.FILL);p.setTextSize(size);p.setTypeface(Typeface.create("sans-serif",bold?Typeface.BOLD:Typeface.NORMAL));p.setTextAlign(Paint.Align.CENTER);c.drawText(s,x,y,p);}
        private void adjustDial(float x,float y){double a=Math.atan2(x-698,535-y);if(a<0)a+=2*Math.PI;chosen=Math.max(5,Math.min(60,(int)Math.round(a*12/(2*Math.PI))*5));if(a<0.12)chosen=60;remaining=chosen*60000L;invalidate();}
        Dashboard(Context c) { super(c); setLayerType(View.LAYER_TYPE_SOFTWARE, null); page=Math.max(0,Math.min(3,getPreferences(0).getInt("last_page",0))); migrate(); }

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
            p.setColor(Color.BLACK); p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(4); p.setColor(0xff999999);p.setStrokeWidth(2);canvas.drawLine(1356,98,1356,1080,p); p.setStyle(Paint.Style.FILL);
            cal.setTimeZone(TimeZone.getTimeZone(cityTimeZone));
            shownMonth.setTimeZone(TimeZone.getTimeZone(cityTimeZone));
            cal.setTimeInMillis(System.currentTimeMillis());
            String date = new java.text.SimpleDateFormat("EEEE, MMMM d",Locale.ENGLISH) {{ setTimeZone(TimeZone.getTimeZone(cityTimeZone)); }}.format(cal.getTime());
            text(canvas,date,75,85,32,false,Paint.Align.LEFT);
            if (batteryKnown) {
                p.setColor(Color.BLACK); p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(3.2f); canvas.drawRoundRect(new RectF(1215,63,1257,85),3,3,p); canvas.drawRect(1258,69,1263,79,p);
                p.setStyle(Paint.Style.FILL); canvas.drawRect(1219,67,1219+34*battery/100f,81,p);
                text(canvas,battery+"%",1332,82,24,false,Paint.Align.RIGHT);
            }
            drawTabs(canvas);
            if(page==1){drawFocus(canvas);canvas.restore();return;}
            if(page==2){drawHabits(canvas);canvas.restore();return;}
            if(page==3){drawProgress(canvas);canvas.restore();return;}
            // Main clock
            String time = String.format(Locale.ENGLISH,"%02d:%02d",cal.get(Calendar.HOUR_OF_DAY),cal.get(Calendar.MINUTE));
            // Fixed digit cells, symmetric about the colon; preserve font and size.
            p.setTypeface(Typeface.create("sans-serif",Typeface.BOLD));
            p.setTextSize(390);
            float digitWidth=0;
            for(int d=0;d<10;d++) digitWidth=Math.max(digitWidth,p.measureText(String.valueOf(d)));
            float colonHalf=p.measureText(":")/2f;
            float inner=colonHalf+digitWidth/2f;
            text(canvas,time.substring(0,1),698-inner-digitWidth,490,390,true,Paint.Align.CENTER);
            text(canvas,time.substring(1,2),698-inner,490,390,true,Paint.Align.CENTER);
            p.setTypeface(Typeface.create("sans-serif",Typeface.BOLD));p.setTextSize(390);android.graphics.Rect digitBounds=new android.graphics.Rect();p.getTextBounds("0",0,1,digitBounds);float colonY=490+(digitBounds.top+digitBounds.bottom)/2f;float dot=48,colonOffset=75;p.setColor(Color.BLACK);p.setStyle(Paint.Style.FILL);for(int sign=-1;sign<=1;sign+=2){float yy=colonY+sign*colonOffset;canvas.drawRect(698-dot/2,yy-dot/2,698+dot/2,yy+dot/2,p);}
            text(canvas,time.substring(3,4),698+inner,490,390,true,Paint.Align.CENTER);
            text(canvas,time.substring(4,5),698+inner+digitWidth,490,390,true,Paint.Align.CENTER);
            text(canvas,city+"  ›",698,555,34,false,Paint.Align.CENTER);
            // Calendar, right side
            int month=shownMonth.get(Calendar.MONTH), year=shownMonth.get(Calendar.YEAR), today=cal.get(Calendar.DAY_OF_MONTH);
            float cx=698;
            text(canvas,months[month]+" "+year, cx,690,34,true,Paint.Align.CENTER);
            text(canvas,"‹",468,690,42,false,Paint.Align.CENTER); text(canvas,"›",928,690,42,false,Paint.Align.CENTER);
            float startX=428, cell=90, headY=745, rowY=790, rowH=43;

            for(int i=0;i<7;i++) text(canvas,weekdays[i],startX+i*cell,headY,18,true,Paint.Align.CENTER);
            Calendar first=(Calendar)shownMonth.clone(); first.set(Calendar.DAY_OF_MONTH,1);
            int offset=first.get(Calendar.DAY_OF_WEEK)-1, days=shownMonth.getActualMaximum(Calendar.DAY_OF_MONTH);
            for(int d=1;d<=days;d++) {
                int pos=offset+d-1, col=pos%7, row=pos/7;
                float x=startX+col*cell, y=rowY+row*rowH;
                if(d==today && month==cal.get(Calendar.MONTH) && year==cal.get(Calendar.YEAR)) {
                    p.setColor(Color.BLACK); p.setStyle(Paint.Style.FILL); canvas.drawRoundRect(new RectF(x-25,y-29,x+25,y+7),10,10,p);
                    p.setColor(Color.WHITE); p.setTextSize(34); p.setTypeface(Typeface.DEFAULT_BOLD); p.setTextAlign(Paint.Align.CENTER); canvas.drawText(""+d,x,y,p);
                } else text(canvas,""+d,x,y,34,false,Paint.Align.CENTER);
            }
            canvas.restore();
        }

        private void drawTabs(Canvas c){
            for(int i=0;i<4;i++){
                float y=98+i*140;
                p.setColor(page==i?Color.BLACK:Color.WHITE);
                c.drawRoundRect(new RectF(1356,y,1440,y+140),5,5,p); if(page!=i){p.setColor(0xff999999);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(2);c.drawRoundRect(new RectF(1356,y,1440,y+140),5,5,p);p.setStyle(Paint.Style.FILL);}
                p.setColor(page==i?Color.WHITE:Color.BLACK);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(5);
                float x=1398,m=y+70;
                if(i==0){c.drawCircle(x,m,23,p);c.drawLine(x,m,x,m-15,p);c.drawLine(x,m,x+12,m+7,p);}
                else if(i==1){c.drawCircle(x,m,21,p);c.drawLine(x,m-21,x,m-29,p);c.drawLine(x-8,m-29,x+8,m-29,p);p.setStyle(Paint.Style.FILL);c.drawArc(new RectF(x-21,m-21,x+21,m+21),-90,90,true,p);}
                else {int cols=i==2?4:5,rows=i==2?3:4;float step=i==2?12:10;for(int j=0;j<rows;j++)for(int d=0;d<cols;d++){p.setStyle(d<(i==2?new int[]{4,3,0}[j]:new int[]{5,3,4,2}[j])?Paint.Style.FILL:Paint.Style.STROKE);p.setStrokeWidth(2);c.drawCircle(x+(d-(cols-1)/2f)*step,m+(j-(rows-1)/2f)*step,i==2?4:3,p);}}
                p.setStyle(Paint.Style.FILL);
            }
        }
        private String habitKey(int r,int d){return "habit_"+habitMonth.get(Calendar.YEAR)+"_"+habitMonth.get(Calendar.MONTH)+"_"+r+"_"+d;}
        private String monthKey(Calendar m){return m.get(Calendar.YEAR)+"_"+m.get(Calendar.MONTH);}
        private String nameKey(Calendar m,int r){return "monthly_name_"+monthKey(m)+"_"+r;}
        private String iconKey(Calendar m,int r){return "monthly_icon_"+monthKey(m)+"_"+r;}
        private String habitName(int r){return getPreferences(0).getString(nameKey(habitMonth,r),"");}
        private void migrate(){android.content.SharedPreferences prefs=getPreferences(0);if(prefs.getBoolean("monthly_migrated",false))return;android.content.SharedPreferences.Editor ed=prefs.edit();java.util.HashSet<String> found=new java.util.HashSet<>();for(String key:prefs.getAll().keySet())if(key.matches("habit_[0-9]+_[0-9]+_[0-3]_[0-9]+")&&Boolean.TRUE.equals(prefs.getAll().get(key))){String[] z=key.split("_");found.add(z[1]+"_"+z[2]+"_"+z[3]);}for(int r=0;r<4;r++)if(prefs.contains("habit_name_"+r))found.add(monthKey(habitMonth)+"_"+r);for(String k:found){int r=Integer.parseInt(k.substring(k.lastIndexOf('_')+1));ed.putString("monthly_name_"+k,prefs.getString("habit_name_"+r,"Habit "+(r+1)));ed.putInt("monthly_icon_"+k,prefs.getInt("habit_icon_"+r,0));}ed.putBoolean("monthly_migrated",true).apply();}
        private int elapsed(Calendar m){Calendar now=Calendar.getInstance(TimeZone.getTimeZone(cityTimeZone));int diff=(m.get(Calendar.YEAR)-now.get(Calendar.YEAR))*12+m.get(Calendar.MONTH)-now.get(Calendar.MONTH);return diff>0?0:diff==0?now.get(Calendar.DAY_OF_MONTH):m.getActualMaximum(Calendar.DAY_OF_MONTH);}
        private int rate(Calendar m,int r){int days=elapsed(m),done=0;for(int d=1;d<=days;d++)if(getPreferences(0).getBoolean("habit_"+monthKey(m)+"_"+r+"_"+d,false))done++;return days==0?0:Math.round(100f*done/days);}
        private void drawProgress(Canvas c){text(c,"Habit progress",698,158,45,true,Paint.Align.CENTER);int start=progressMonth.get(Calendar.MONTH)/6*6;int year=progressMonth.get(Calendar.YEAR);text(c,months[start].substring(0,3)+" – "+months[start+5].substring(0,3)+" "+year,698,220,32,false,Paint.Align.CENTER);text(c,"‹",448,220,48,false,Paint.Align.CENTER);text(c,"›",948,220,48,false,Paint.Align.CENTER);for(int i=0;i<6;i++){Calendar m=(Calendar)progressMonth.clone();m.set(Calendar.DAY_OF_MONTH,1);m.set(Calendar.MONTH,start+i);float x=114+(i%2)*652,y=299+(i/2)*263;String label=months[start+i].substring(0,3).toUpperCase(Locale.ENGLISH);if(monthKey(m).equals(monthKey(cal))){p.setTypeface(Typeface.create("sans-serif",Typeface.BOLD));p.setTextSize(36);float labelWidth=p.measureText(label);p.setColor(Color.BLACK);p.setStyle(Paint.Style.FILL);c.drawRoundRect(new RectF(x-8,y-35,x+labelWidth+8,y+8),6,6,p);whiteText(c,label,x+labelWidth/2,y,36,true);}else text(c,label,x,y,36,true,Paint.Align.LEFT);int count=0,sum=0;for(int r=0;r<4;r++){String n=getPreferences(0).getString(nameKey(m,r),"");if(n.isEmpty())continue;int v=rate(m,r);sum+=v;float yy=y+65+count*43;count++;if(n.length()>14)n=n.substring(0,13)+"…";text(c,n,x,yy,25,false,Paint.Align.LEFT);if(elapsed(m)>0){for(int d=0;d<10;d++){p.setColor(d<Math.round(v/10f)?Color.BLACK:0xffaaaaaa);p.setStyle(d<Math.round(v/10f)?Paint.Style.FILL:Paint.Style.STROKE);p.setStrokeWidth(2.3f);c.drawCircle(x+198+d*24.5f,yy-9,7.2f,p);}p.setStyle(Paint.Style.FILL);text(c,v+"%",x+510,yy,25,false,Paint.Align.RIGHT);}}if(elapsed(m)>0){if(count>0)text(c,Math.round((float)sum/count)+"%",x+510,y,32,false,Paint.Align.RIGHT);else text(c,"No data",x,y+65,25,false,Paint.Align.LEFT);}}}
        private void copyPrevious(){Calendar prev=(Calendar)habitMonth.clone();prev.set(Calendar.DAY_OF_MONTH,1);prev.add(Calendar.MONTH,-1);new AlertDialog.Builder(MainActivity.this, AlertDialog.THEME_HOLO_LIGHT).setTitle("Copy previous month?").setMessage("Only empty habit slots will be filled. Records stay unchanged.").setNegativeButton("Cancel",null).setPositiveButton("Copy",(a,b)->{android.content.SharedPreferences prefs=getPreferences(0);android.content.SharedPreferences.Editor ed=prefs.edit();for(int r=0;r<4;r++)if(habitName(r).isEmpty()){String n=prefs.getString(nameKey(prev,r),"");if(!n.isEmpty())ed.putString(nameKey(habitMonth,r),n).putInt(iconKey(habitMonth,r),prefs.getInt(iconKey(prev,r),0));}ed.apply();invalidate();}).show();}
        private void backup(){final EditText e=new EditText(new android.view.ContextThemeWrapper(MainActivity.this,android.R.style.Theme_Holo_Light));e.setTextColor(Color.BLACK);e.setHintTextColor(0xff666666);e.setMinLines(5);JSONObject j=new JSONObject();try{for(java.util.Map.Entry<String,?> item:getPreferences(0).getAll().entrySet())if(item.getKey().startsWith("habit_")||item.getKey().startsWith("monthly_"))j.put(item.getKey(),item.getValue());}catch(Exception ignored){}e.setText(j.toString());new AlertDialog.Builder(MainActivity.this, AlertDialog.THEME_HOLO_LIGHT).setTitle("Habit backup / restore").setView(e).setNeutralButton("Copy",(a,b)->{android.content.ClipboardManager cm=(android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE);cm.setPrimaryClip(android.content.ClipData.newPlainText("Habit backup",e.getText().toString()));}).setNegativeButton("Close",null).setPositiveButton("Restore",(a,b)->{try{JSONObject data=new JSONObject(e.getText().toString());android.content.SharedPreferences.Editor ed=getPreferences(0).edit();java.util.Iterator<String> keys=data.keys();while(keys.hasNext()){String k=keys.next();Object v=data.get(k);if(!(k.startsWith("habit_")||k.startsWith("monthly_")))continue;if(v instanceof Boolean)ed.putBoolean(k,(Boolean)v);else if(v instanceof Integer)ed.putInt(k,(Integer)v);else if(v instanceof String)ed.putString(k,(String)v);}new AlertDialog.Builder(MainActivity.this, AlertDialog.THEME_HOLO_LIGHT).setTitle("Merge backup into current records?").setNegativeButton("Cancel",null).setPositiveButton("Restore",(d,f)->{ed.apply();invalidate();}).show();}catch(Exception ex){new AlertDialog.Builder(MainActivity.this, AlertDialog.THEME_HOLO_LIGHT).setMessage("Invalid backup").setPositiveButton("OK",null).show();}}).show();}
        private void editHabit(int r){
            EditText e=new EditText(new android.view.ContextThemeWrapper(MainActivity.this,android.R.style.Theme_Holo_Light));e.setTextColor(Color.BLACK);e.setHintTextColor(0xff666666);e.setSingleLine(true);e.setText(habitName(r));e.setSelectAllOnFocus(true);
            LinearLayout layout=new LinearLayout(MainActivity.this);layout.setOrientation(1);layout.addView(e);
            String[] names={"None","Book","Exercise","Study","Walking","Water","Coffee","Sleep","Heart","Meal","Vitamins","Savings","Morning","Night","Language"};
            final int[] selected={getPreferences(0).getInt(iconKey(habitMonth,r),0)};
            TextView label=new TextView(new android.view.ContextThemeWrapper(MainActivity.this,android.R.style.Theme_Holo_Light));label.setText("Choose icon");layout.addView(label);
            android.widget.Button choose=new android.widget.Button(new android.view.ContextThemeWrapper(MainActivity.this,android.R.style.Theme_Holo_Light));choose.setText(names[selected[0]]+"  >");layout.addView(choose);
            choose.setOnClickListener(v->new AlertDialog.Builder(MainActivity.this, AlertDialog.THEME_HOLO_LIGHT).setTitle("Choose icon").setSingleChoiceItems(names,selected[0],(d,i)->{selected[0]=i;choose.setText(names[i]+"  >");d.dismiss();}).setNegativeButton("Cancel",null).show());
            new AlertDialog.Builder(MainActivity.this, AlertDialog.THEME_HOLO_LIGHT).setTitle("Edit habit").setView(layout).setNegativeButton("Cancel",null).setPositiveButton("Save",(a,b)->{getPreferences(0).edit().putString(nameKey(habitMonth,r),e.getText().toString().trim()).putInt(iconKey(habitMonth,r),selected[0]).apply();invalidate();}).show();
        }
        private void drawHabitIcon(Canvas c,int id,float x,float y){
            c.save();c.translate(x,y);p.setColor(Color.BLACK);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(3);
            android.graphics.Path q=new android.graphics.Path();
            switch(id){
                case 1:c.drawRect(-18,-15,0,15,p);c.drawRect(0,-15,18,15,p);break;
                case 2:c.drawLine(-20,0,20,0,p);c.drawRect(-19,-12,-12,12,p);c.drawRect(12,-12,19,12,p);break;
                case 3:q.moveTo(-16,16);q.lineTo(-10,0);q.lineTo(12,-20);q.lineTo(20,-12);q.lineTo(0,10);q.close();c.drawPath(q,p);break;
                case 4:c.drawCircle(0,-16,5,p);c.drawLine(0,-10,-3,5,p);c.drawLine(-3,5,-14,19,p);c.drawLine(-3,5,12,19,p);c.drawLine(0,-7,14,2,p);break;
                case 5:q.moveTo(0,-20);q.cubicTo(-30,12,-10,24,0,22);q.cubicTo(10,24,30,12,0,-20);c.drawPath(q,p);break;
                case 6:c.drawRect(-18,-10,12,13,p);c.drawOval(new RectF(12,-8,23,7),p);c.drawLine(-22,18,22,18,p);break;
                case 7:c.drawRect(-20,-5,20,12,p);c.drawLine(-20,-16,-20,20,p);c.drawLine(20,12,20,20,p);break;
                case 8:q.moveTo(0,19);q.cubicTo(-38,-5,-14,-30,0,-10);q.cubicTo(14,-30,38,-5,0,19);c.drawPath(q,p);break;
                case 9:c.drawLine(-12,-19,-12,19,p);c.drawLine(-20,-19,-20,-7,p);c.drawLine(-4,-19,-4,-7,p);c.drawLine(-20,-7,-4,-7,p);c.drawLine(12,-19,12,19,p);c.drawLine(12,-19,20,0,p);c.drawLine(20,0,12,0,p);break;
                case 10:c.save();c.rotate(45);c.drawRoundRect(new RectF(-9,-20,9,20),9,9,p);c.drawLine(-9,0,9,0,p);c.restore();break;
                case 11:c.drawRoundRect(new RectF(-20,-13,20,14),4,4,p);c.drawRect(6,-5,20,6,p);c.drawCircle(11,0,1,p);break;
                case 12:c.drawCircle(0,0,9,p);for(int j=0;j<8;j++){double a=j*Math.PI/4;c.drawLine((float)Math.cos(a)*13,(float)Math.sin(a)*13,(float)Math.cos(a)*20,(float)Math.sin(a)*20,p);}break;
                case 13:q.moveTo(6,-19);q.cubicTo(-30,-18,-25,25,12,17);q.cubicTo(-5,10,-10,-8,6,-19);c.drawPath(q,p);break;
                case 14:c.drawRoundRect(new RectF(-20,-17,12,8),4,4,p);c.drawLine(-12,8,-16,15,p);c.drawLine(-16,15,-4,8,p);c.drawLine(-13,-8,5,-8,p);c.drawLine(-13,-1,1,-1,p);c.drawLine(16,-8,20,-8,p);c.drawLine(20,-8,20,16,p);c.drawLine(20,16,0,16,p);break;
            }p.setStyle(Paint.Style.FILL);c.restore();
        }
        private void drawHabits(Canvas c){
            text(c,"Habit tracker",698,140,43,true,Paint.Align.CENTER);p.setColor(0xff777777);for(int j=0;j<3;j++)c.drawCircle(1250+j*14,135,3.5f,p);
            text(c,months[habitMonth.get(Calendar.MONTH)]+" "+habitMonth.get(Calendar.YEAR),698,205,38,false,Paint.Align.CENTER);
            text(c,"‹",448,205,48,false,Paint.Align.CENTER);text(c,"›",948,205,48,false,Paint.Align.CENTER);
            int days=habitMonth.getActualMaximum(Calendar.DAY_OF_MONTH);
            for(int r=0;r<4;r++){
                float x=120+(r%2)*620,y=285+(r/2)*420;
                String name=habitName(r);if(name.isEmpty())name="+ Add habit";if(name.length()>24)name=name.substring(0,24)+"…";
                int icon=getPreferences(0).getInt(iconKey(habitMonth,r),0); if(icon>0)drawHabitIcon(c,icon,x+20,y-15); text(c,name,x+(icon>0?55:0),y,38,true,Paint.Align.LEFT);
                for(int d=1;d<=days;d++){
                    float cx=x+30+(d-1)%8*68,cy=y+68+(d-1)/8*66;
                    boolean checked=getPreferences(0).getBoolean(habitKey(r,d),false);boolean missed=getPreferences(0).getBoolean("habit_missed_"+habitKey(r,d),false);
                    p.setColor(Color.BLACK);p.setStyle(checked?Paint.Style.FILL:Paint.Style.STROKE);p.setStrokeWidth(3);c.drawCircle(cx,cy,25,p);p.setStyle(Paint.Style.FILL);
                    if(checked)whiteText(c,""+d,cx,cy+9,25,false);else text(c,""+d,cx,cy+9,25,true,Paint.Align.CENTER);if(missed){line(c,cx-15,cy-15,cx+15,cy+15,2);line(c,cx-15,cy+15,cx+15,cy-15,2);}if(monthKey(habitMonth).equals(monthKey(cal))&&d==cal.get(Calendar.DAY_OF_MONTH)){p.setColor(Color.BLACK);c.drawCircle(cx,cy+32,5,p);}
                }
            }
        }
        @Override public boolean onTouchEvent(MotionEvent e){
            if(sx<=0)return true;
            float x=(e.getX()-(getWidth()-1440f*sx)/2)/sx,y=(e.getY()-(getHeight()-1080f*sx)/2)/sx;
            int a=e.getAction();

            if(a==MotionEvent.ACTION_DOWN && page==1 && !completed && !running && Math.abs(Math.hypot(x-698,y-535)-270)<100){dragging=true;adjustDial(x,y);return true;}
            if(a==MotionEvent.ACTION_MOVE && dragging){adjustDial(x,y);return true;}
            if(a==MotionEvent.ACTION_CANCEL){dragging=false;return true;}
            if(a!=MotionEvent.ACTION_UP)return true;
            if(dragging){dragging=false;return true;}
            if(x>=1356&&y>=98&&y<658){page=(int)((y-98)/140);getPreferences(0).edit().putInt("last_page",page).apply();invalidate();return true;}
            if(x<700&&y<105){shownMonth.setTimeInMillis(System.currentTimeMillis());habitMonth.setTimeInMillis(System.currentTimeMillis());progressMonth.setTimeInMillis(System.currentTimeMillis());invalidate();return true;}
            if(page==3){if(y>170&&y<255){progressMonth.set(Calendar.DAY_OF_MONTH,1);if(x>378&&x<518)progressMonth.add(Calendar.MONTH,-6);else if(x>878&&x<1018)progressMonth.add(Calendar.MONTH,6);invalidate();}return true;}
            if(page==0){
                if(x>350&&x<990&&y>510&&y<600)showCityPicker();
                else if(y>640&&y<725){if(x>398&&x<538)shownMonth.add(Calendar.MONTH,-1);else if(x>858&&x<998)shownMonth.add(Calendar.MONTH,1);invalidate();}
            }else if(page==1){
                if(completed){if(y>740&&y<850&&x>508&&x<888){completed=false;remaining=chosen*60000L;invalidate();}return true;}
                if(y>890&&y<1030&&x>270&&x<1110){
                    if(x<698){running=false;handler.removeCallbacks(timerTick);remaining=chosen*60000L;}
                    else if(running){remaining=Math.max(0,deadline-android.os.SystemClock.elapsedRealtime());running=false;handler.removeCallbacks(timerTick);if(remaining==0)completed=true;}
                    else{if(remaining==0)remaining=chosen*60000L;deadline=android.os.SystemClock.elapsedRealtime()+remaining;running=true;handler.post(timerTick);}
                    invalidate();
                }
            }else{
                if(x>1190&&y>100&&y<165){new AlertDialog.Builder(MainActivity.this,AlertDialog.THEME_HOLO_LIGHT).setItems(new String[]{"Copy previous month","Backup / Restore"},(dialog,i)->{if(i==0)copyPrevious();else backup();}).show();return true;}
                if(y>160&&y<245){habitMonth.set(Calendar.DAY_OF_MONTH,1);if(x>378&&x<518)habitMonth.add(Calendar.MONTH,-1);else if(x>878&&x<1018)habitMonth.add(Calendar.MONTH,1);invalidate();return true;}
                for(int r=0;r<4;r++){
                    float bx=120+(r%2)*620,by=285+(r/2)*420;
                    if(x>=bx&&x<=bx+540&&y>=by-50&&y<=by+20){editHabit(r);return true;}
                    for(int d=1;d<=habitMonth.getActualMaximum(Calendar.DAY_OF_MONTH);d++){
                        float cx=bx+30+(d-1)%8*68,cy=by+68+(d-1)/8*66;
                        if(Math.hypot(x-cx,y-cy)<34){
                            Calendar date=(Calendar)habitMonth.clone();date.set(Calendar.DAY_OF_MONTH,d);
                            Calendar now=Calendar.getInstance(TimeZone.getTimeZone(cityTimeZone));
                            if(date.get(Calendar.YEAR)*1000+date.get(Calendar.DAY_OF_YEAR)<=now.get(Calendar.YEAR)*1000+now.get(Calendar.DAY_OF_YEAR)){
                                if(habitName(r).isEmpty()){editHabit(r);return true;}String key=habitKey(r,d),miss="habit_missed_"+key;android.content.SharedPreferences prefs=getPreferences(0);boolean done=prefs.getBoolean(key,false),failed=prefs.getBoolean(miss,false);prefs.edit().putBoolean(key,!done&&!failed).putBoolean(miss,done).apply();invalidate();
                            }return true;
                        }
                    }
                }
            }
            return true;
        }
    }
}
