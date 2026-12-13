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
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private String city = "Perth";
    private String cityTimeZone = "Australia/Perth";
    private double latitude = -31.9523, longitude = 115.8613;
    private Weather weather = new Weather();
    private int battery = 100;
    private boolean batteryKnown = false;
    private long lastWeatherFetch = 0;
    private String weatherStatus = "Connecting";
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (dashboard != null) dashboard.invalidate();
            if (System.currentTimeMillis() - lastWeatherFetch > (weather.ready?30L:2L) * 60L * 1000L) fetchWeather();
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
        if (getPreferences(0).getBoolean("weather_ready", false)) {
            weather.ready = true;
            weather.temp = getPreferences(0).getInt("weather_temp", 0);
            weather.code = getPreferences(0).getInt("weather_code", 0);
            weather.todayHigh = getPreferences(0).getInt("weather_high", 0);
            weather.todayLow = getPreferences(0).getInt("weather_low", 0);
            for (int i=0;i<3;i++) {
                weather.high[i] = getPreferences(0).getInt("forecast_high_"+i, 0);
                weather.low[i] = getPreferences(0).getInt("forecast_low_"+i, 0);
                weather.forecastCode[i] = getPreferences(0).getInt("forecast_code_"+i, 0);
            }
            weatherStatus = "Saved forecast";
        }
        latitude = Double.longBitsToDouble(getPreferences(0).getLong("lat", Double.doubleToLongBits(-31.9523)));
        longitude = Double.longBitsToDouble(getPreferences(0).getLong("lon", Double.doubleToLongBits(115.8613)));
        dashboard = new Dashboard(this);
        setContentView(dashboard);
        registerReceiver(batteryReceiver, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        handler.post(tick);
        fetchWeather();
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
        executor.shutdownNow();
        super.onDestroy();
    }

    private HttpURLConnection openConnection(String address) throws Exception {
        URL url = new URL(address);
        HttpURLConnection connection = (HttpURLConnection) url.openConnection();
        if (connection instanceof HttpsURLConnection && Build.VERSION.SDK_INT < 21) {
            try {
                SSLContext tls = SSLContext.getInstance("TLS", org.conscrypt.Conscrypt.newProvider());
                tls.init(null, null, null);
                ((HttpsURLConnection) connection).setSSLSocketFactory(tls.getSocketFactory());
            } catch (Exception | LinkageError error) {
                android.util.Log.w("CremaClock", "Bundled TLS unavailable", error);
            }
        }
        return connection;
    }

    private static class Tls12Factory extends javax.net.ssl.SSLSocketFactory {
        private final javax.net.ssl.SSLSocketFactory delegate;
        Tls12Factory(javax.net.ssl.SSLSocketFactory d){delegate=d;}
        private java.net.Socket enable(java.net.Socket s){if(s instanceof javax.net.ssl.SSLSocket){javax.net.ssl.SSLSocket ssl=(javax.net.ssl.SSLSocket)s;ssl.setEnabledProtocols(new String[]{"TLSv1.2"});}return s;}
        public String[] getDefaultCipherSuites(){return delegate.getDefaultCipherSuites();}
        public String[] getSupportedCipherSuites(){return delegate.getSupportedCipherSuites();}
        public java.net.Socket createSocket() throws java.io.IOException{return enable(delegate.createSocket());}
        public java.net.Socket createSocket(java.net.Socket s,String h,int p,boolean a)throws java.io.IOException{return enable(delegate.createSocket(s,h,p,a));}
        public java.net.Socket createSocket(String h,int p)throws java.io.IOException{return enable(delegate.createSocket(h,p));}
        public java.net.Socket createSocket(String h,int p,java.net.InetAddress l,int q)throws java.io.IOException{return enable(delegate.createSocket(h,p,l,q));}
        public java.net.Socket createSocket(java.net.InetAddress h,int p)throws java.io.IOException{return enable(delegate.createSocket(h,p));}
        public java.net.Socket createSocket(java.net.InetAddress h,int p,java.net.InetAddress l,int q)throws java.io.IOException{return enable(delegate.createSocket(h,p,l,q));}
    }
    private void fetchWeather() {
        lastWeatherFetch = System.currentTimeMillis();
        weatherStatus = "Loading forecast";
        if (dashboard != null) dashboard.invalidate();
        executor.execute(new Runnable() {
            @Override public void run() {
                HttpURLConnection c = null;
                try {
                    String u = "https://api.open-meteo.com/v1/forecast?latitude=" + latitude +
                        "&longitude=" + longitude +
                        "&current=temperature_2m,weather_code&daily=weather_code,temperature_2m_max,temperature_2m_min&timezone=auto&forecast_days=4";
                    c = openConnection(u);
                    c.setConnectTimeout(15000); c.setReadTimeout(15000);
                    c.setRequestProperty("User-Agent", "CremaClock/1.1");
                    int response = c.getResponseCode();
                    if (response < 200 || response >= 300) throw new Exception("HTTP " + response);
                    BufferedReader br = new BufferedReader(new InputStreamReader(c.getInputStream(), "UTF-8"));
                    StringBuilder sb = new StringBuilder(); String line;
                    while ((line = br.readLine()) != null) sb.append(line);
                    br.close();
                    JSONObject root = new JSONObject(sb.toString());
                    JSONObject current = root.getJSONObject("current");
                    JSONObject daily = root.getJSONObject("daily");
                    Weather w = new Weather();
                    w.temp = (int) Math.round(current.getDouble("temperature_2m"));
                    w.todayHigh = (int) Math.round(daily.getJSONArray("temperature_2m_max").getDouble(0));
                    w.todayLow = (int) Math.round(daily.getJSONArray("temperature_2m_min").getDouble(0));
                    w.code = current.getInt("weather_code");
                    JSONArray max = daily.getJSONArray("temperature_2m_max");
                    JSONArray min = daily.getJSONArray("temperature_2m_min");
                    JSONArray codes = daily.getJSONArray("weather_code");
                    for (int i=1; i<4 && i<max.length(); i++) {
                        w.high[i-1] = (int) Math.round(max.getDouble(i));
                        w.low[i-1] = (int) Math.round(min.getDouble(i));
                        w.forecastCode[i-1] = codes.getInt(i);
                    }
                    w.ready = true;
                    weather = w;
                    weatherStatus = "Updated";
                    getPreferences(0).edit()
                        .putBoolean("weather_ready", true)
                        .putInt("weather_temp", w.temp).putInt("weather_code", w.code)
                        .putInt("weather_high", w.todayHigh).putInt("weather_low", w.todayLow)
                        .putInt("forecast_high_0", w.high[0]).putInt("forecast_high_1", w.high[1]).putInt("forecast_high_2", w.high[2])
                        .putInt("forecast_low_0", w.low[0]).putInt("forecast_low_1", w.low[1]).putInt("forecast_low_2", w.low[2])
                        .putInt("forecast_code_0", w.forecastCode[0]).putInt("forecast_code_1", w.forecastCode[1]).putInt("forecast_code_2", w.forecastCode[2]).apply();
                } catch (Exception e) {
                    String message = e.getMessage() == null ? "" : e.getMessage().toLowerCase(Locale.ENGLISH);
                    if (message.contains("ssl") || message.contains("handshake") || message.contains("tls")) weatherStatus = "TLS: " + e.getClass().getSimpleName();
                    else if (message.contains("http")) weatherStatus = "Weather service error";
                    else if(e instanceof java.net.UnknownHostException) weatherStatus = "Network / DNS error - tap to retry";
                    else weatherStatus = "Connection failed - tap to retry";
                } finally {
                    if (c != null) c.disconnect();
                    runOnUiThread(new Runnable() { @Override public void run() { if (dashboard != null) dashboard.invalidate(); }});
                }
            }
        });
    }

    private void showCityPicker() {
        final String[] choices = {"Perth", "Melbourne", "Seoul", "Search another city"};
        new AlertDialog.Builder(this).setTitle("Choose city")
            .setItems(choices, (dialog, which) -> {
                if (which == 0) setCity("Perth", -31.9523, 115.8613, "Australia/Perth");
                else if (which == 1) setCity("Melbourne", -37.8136, 144.9631, "Australia/Melbourne");
                else if (which == 2) setCity("Seoul", 37.5665, 126.9780, "Asia/Seoul");
                else showCustomCity();
            }).show();
    }

    private void showCustomCity() {
        final EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setHint("City name");
        new AlertDialog.Builder(this).setTitle("Search city").setView(input)
            .setPositiveButton("Search", (d, w) -> geocode(input.getText().toString().trim()))
            .setNegativeButton("Cancel", null).show();
    }

    private void geocode(final String query) {
        if (query.length() == 0) return;
        executor.execute(() -> {
            try {
                String u = "https://geocoding-api.open-meteo.com/v1/search?name=" + URLEncoder.encode(query, "UTF-8") + "&count=1&language=en&format=json";
                HttpURLConnection c = openConnection(u);
                c.setConnectTimeout(12000); c.setReadTimeout(12000);
                BufferedReader br = new BufferedReader(new InputStreamReader(c.getInputStream(), "UTF-8"));
                StringBuilder sb = new StringBuilder(); String line;
                while ((line = br.readLine()) != null) sb.append(line);
                br.close(); c.disconnect();
                JSONArray results = new JSONObject(sb.toString()).optJSONArray("results");
                if (results == null || results.length() == 0) throw new Exception("City not found");
                JSONObject place = results.getJSONObject(0);
                final String name = place.getString("name");
                final double lat = place.getDouble("latitude"), lon = place.getDouble("longitude");
                final String zone = place.optString("timezone", cityTimeZone);
                runOnUiThread(() -> setCity(name, lat, lon, zone));
            } catch (Exception e) {
                runOnUiThread(() -> new AlertDialog.Builder(this).setMessage("Could not find that city. Check the spelling and connection.").setPositiveButton("OK", null).show());
            }
        });
    }

    private void setCity(String name, double lat, double lon, String timeZone) {
        city = name; latitude = lat; longitude = lon; cityTimeZone = timeZone;
        getPreferences(0).edit().putString("city", city).putString("city_timezone", cityTimeZone).putLong("lat", Double.doubleToLongBits(lat)).putLong("lon", Double.doubleToLongBits(lon)).apply();
        weather = new Weather();
        dashboard.invalidate();
        fetchWeather();
    }

    private static class Weather {
        boolean ready = false;
        int temp = 0, code = 0, todayHigh = 0, todayLow = 0;
        int[] high = {0,0,0}, low = {0,0,0}, forecastCode = {0,0,0};
    }

    private class Dashboard extends View {
        private final Paint p = new Paint(3);
        private final Calendar cal = Calendar.getInstance();
        private final Calendar shownMonth = Calendar.getInstance();
        private final String[] weekdays = {"SUN","MON","TUE","WED","THU","FRI","SAT"};
        private final String[] months = {"January","February","March","April","May","June","July","August","September","October","November","December"};
        private float sx, sy;
        private boolean focus=false, running=false, dragging=false;
        private int chosen=30; private long remaining=1800000, deadline=0;
        private final Runnable timerTick=new Runnable(){ public void run(){ if(running){remaining=Math.max(0,deadline-android.os.SystemClock.elapsedRealtime()); if(remaining==0){running=false; android.media.ToneGenerator tone=new android.media.ToneGenerator(android.media.AudioManager.STREAM_MUSIC,80); tone.startTone(android.media.ToneGenerator.TONE_PROP_BEEP,500); handler.postDelayed(()->tone.release(),700);} if(focus) invalidate(); if(running) handler.postDelayed(this,Math.max(1,remaining%60000L==0?60000L:remaining%60000L)); } }};
        private void drawFocus(Canvas c){ text(c,"< Clock",78,98,38,false,Paint.Align.LEFT); text(c,"Focus timer",720,98,44,true,Paint.Align.CENTER); float x=720,y=490,r=285; p.setColor(Color.BLACK);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(3);c.drawCircle(x,y,r,p);p.setStyle(Paint.Style.FILL);c.drawArc(new RectF(x-r,y-r,x+r,y+r),-90,360f*(float)Math.ceil(remaining/60000.0)/60f,true,p);p.setColor(Color.WHITE);c.drawCircle(x,y,135,p); for(int i=0;i<12;i++){double a=i*Math.PI/6; text(c,i==0?"60":""+(i*5),x+(float)Math.sin(a)*330,y-(float)Math.cos(a)*330+12,32,false,Paint.Align.CENTER);} long seconds=((remaining+59999)/60000)*60; text(c,String.format(Locale.ENGLISH,"%02d:%02d",seconds/60,seconds%60),x,y+20,70,true,Paint.Align.CENTER);text(c,"Reset",500,980,40,false,Paint.Align.CENTER);text(c,running?"Pause":"Start",940,980,40,true,Paint.Align.CENTER);}
        private void adjustDial(float x,float y){double a=Math.atan2(x-720,490-y);if(a<0)a+=2*Math.PI;chosen=Math.max(5,Math.min(60,(int)Math.round(a*12/(2*Math.PI))*5)); if(a<0.12)chosen=60;remaining=chosen*60000L;invalidate();}
        Dashboard(Context c) { super(c); setLayerType(View.LAYER_TYPE_SOFTWARE, null); }

        private void text(Canvas c, String s, float x, float y, float size, boolean bold, Paint.Align align) {
            p.setColor(Color.BLACK); p.setStyle(Paint.Style.FILL); p.setTextSize(size);
            p.setTypeface(bold ? Typeface.create("sans-serif", Typeface.BOLD) : Typeface.create("sans-serif", Typeface.NORMAL));
            p.setTextAlign(align); c.drawText(s, x, y, p);
        }
        private void line(Canvas c, float x1, float y1, float x2, float y2, float width) {
            p.setColor(Color.BLACK); p.setStrokeWidth(width); p.setStyle(Paint.Style.STROKE); c.drawLine(x1,y1,x2,y2,p); p.setStyle(Paint.Style.FILL);
        }
        private void sun(Canvas c, float x, float y, float r) {
            p.setColor(Color.BLACK); p.setStrokeWidth(Math.max(2, r*.10f)); p.setStrokeCap(Paint.Cap.ROUND);
            for (int i=0;i<8;i++) { double a=Math.PI*i/4; float x1=x+(float)Math.cos(a)*r*1.35f, y1=y+(float)Math.sin(a)*r*1.35f; float x2=x+(float)Math.cos(a)*r*1.75f, y2=y+(float)Math.sin(a)*r*1.75f; c.drawLine(x1,y1,x2,y2,p); }
            p.setStyle(Paint.Style.FILL); c.drawCircle(x,y,r,p);
        }
        private void cloud(Canvas c, float x, float y, float r) {
            p.setColor(Color.BLACK); p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(2,r*.10f));
            RectF a = new RectF(x-r*1.2f,y-r*.15f,x+r*1.2f,y+r*.75f); c.drawRoundRect(a,r*.45f,r*.45f,p);
            p.setStyle(Paint.Style.FILL); c.drawCircle(x-r*.35f,y-r*.05f,r*.48f,p); c.drawCircle(x+r*.25f,y-r*.12f,r*.58f,p);
            p.setColor(Color.WHITE); c.drawRect(x-r*.75f,y+r*.1f,x+r*.8f,y+r*.65f,p);
            p.setColor(Color.BLACK); p.setStyle(Paint.Style.STROKE); c.drawLine(x-r*.75f,y+r*.62f,x+r*.8f,y+r*.62f,p); p.setStyle(Paint.Style.FILL);
        }
        private String condition(int code) {
            if (code==0) return "Sunny";
            if (code<=3) return "Partly cloudy";
            if (code<=48) return "Fog";
            if (code<=67 || (code>=80 && code<=82)) return "Rain";
            if (code>=95) return "Storm";
            return "Cloudy";
        }
        private void icon(Canvas c, int code, float x, float y, float r) {
            if (code==0) sun(c,x,y,r);
            else if (code<=3) { sun(c,x-r*.35f,y-r*.25f,r*.65f); cloud(c,x+r*.25f,y+r*.1f,r*.65f); }
            else cloud(c,x,y,r);
        }
        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float w=getWidth(), h=getHeight();
            float fit=Math.min(w/1440f,h/1080f); sx=fit; sy=fit;
            canvas.save(); canvas.translate((w-1440f*fit)/2f,(h-1080f*fit)/2f); canvas.scale(fit,fit);
            p.setColor(Color.WHITE); canvas.drawColor(Color.WHITE);
            if(focus){drawFocus(canvas);canvas.restore();return;}
            p.setColor(Color.BLACK); p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(4); canvas.drawRoundRect(new RectF(20,20,1420,1060),42,42,p); p.setStyle(Paint.Style.FILL);
            cal.setTimeZone(TimeZone.getTimeZone(cityTimeZone));
            shownMonth.setTimeZone(TimeZone.getTimeZone(cityTimeZone));
            cal.setTimeInMillis(System.currentTimeMillis());
            String date = String.format(Locale.ENGLISH, "%s, %s %d, %d", weekdays[cal.get(Calendar.DAY_OF_WEEK)-1].substring(0,1)+weekdays[cal.get(Calendar.DAY_OF_WEEK)-1].substring(1).toLowerCase(), months[cal.get(Calendar.MONTH)].substring(0,3), cal.get(Calendar.DAY_OF_MONTH), cal.get(Calendar.YEAR));
            text(canvas,date,78,98,42,false,Paint.Align.LEFT);
            if (batteryKnown) {
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(4); canvas.drawRoundRect(new RectF(1200,60,1252,88),4,4,p); canvas.drawRect(1253,68,1259,80,p);
                p.setStyle(Paint.Style.FILL); canvas.drawRect(1205,65,1205+42*battery/100f,83,p);
                text(canvas,battery+"%",1275,84,30,false,Paint.Align.LEFT);
            }
            // Main clock
            String time = String.format(Locale.ENGLISH,"%02d:%02d",cal.get(Calendar.HOUR_OF_DAY),cal.get(Calendar.MINUTE));
            text(canvas,time,78,385,270,true,Paint.Align.LEFT);
            text(canvas,city+"  ›",78,475,40,false,Paint.Align.LEFT);
            // Current weather block
            if (weather.ready) icon(canvas,weather.code,100,563,20);
            text(canvas,weather.ready?weather.temp+"°":"--°",weather.ready?145:78,585,62,true,Paint.Align.LEFT);
            text(canvas,weather.ready?condition(weather.code):"Weather unavailable",weather.ready?310:245,580,29,false,Paint.Align.LEFT);
            text(canvas,weather.ready?"H: "+weather.todayHigh+"°   L: "+weather.todayLow+"°":"Tap to retry",78,635,23,false,Paint.Align.LEFT);
            // Calendar, right side
            int month=shownMonth.get(Calendar.MONTH), year=shownMonth.get(Calendar.YEAR), today=cal.get(Calendar.DAY_OF_MONTH);
            float cx=1115;
            text(canvas,months[month]+" "+year, cx,220,48,true,Paint.Align.CENTER);
            text(canvas,"‹",850,230,54,false,Paint.Align.CENTER); text(canvas,"›",1370,230,54,false,Paint.Align.CENTER);
            float startX=850, cell=76, headY=310, rowY=380, rowH=78;
            for(int i=0;i<7;i++) text(canvas,weekdays[i],startX+i*cell,headY,18,true,Paint.Align.CENTER);
            Calendar first=(Calendar)shownMonth.clone(); first.set(Calendar.DAY_OF_MONTH,1);
            int offset=first.get(Calendar.DAY_OF_WEEK)-1, days=shownMonth.getActualMaximum(Calendar.DAY_OF_MONTH);
            for(int d=1;d<=days;d++) {
                int pos=offset+d-1, col=pos%7, row=pos/7;
                float x=startX+col*cell, y=rowY+row*rowH;
                if(d==today && month==cal.get(Calendar.MONTH) && year==cal.get(Calendar.YEAR)) {
                    p.setColor(Color.BLACK); p.setStyle(Paint.Style.FILL); canvas.drawRoundRect(new RectF(x-33,y-42,x+33,y+17),10,10,p);
                    p.setColor(Color.WHITE); p.setTextSize(39); p.setTypeface(Typeface.DEFAULT_BOLD); p.setTextAlign(Paint.Align.CENTER); canvas.drawText(""+d,x,y,p);
                } else text(canvas,""+d,x,y,39,false,Paint.Align.CENTER);
            }
            // Only one divider above the compact forecast. No decorative vertical separators.
            text(canvas,"Focus timer  >",86,805,34,false,Paint.Align.LEFT);
            line(canvas,75,965,1365,965,2);
            for(int i=0;i<3;i++) {
                Calendar forecastDay = Calendar.getInstance(TimeZone.getTimeZone(cityTimeZone)); forecastDay.add(Calendar.DAY_OF_MONTH, i+1);
                String dayLabel = weekdays[forecastDay.get(Calendar.DAY_OF_WEEK)-1];
                float x=300+i*420;
                text(canvas,dayLabel,x-105,1015,18,true,Paint.Align.CENTER);
                if (weather.ready) icon(canvas,weather.forecastCode[i],x-35,1008,13);
                String temps=weather.ready?weather.high[i]+"° / "+weather.low[i]+"°":"--° / --°";
                text(canvas,temps,x+65,1015,22,false,Paint.Align.CENTER);
            }
            canvas.restore();
        }
        @Override public boolean onTouchEvent(MotionEvent e) {
            if(sx<=0)return true;
            if(focus){float x=(e.getX()-(getWidth()-1440f*sx)/2)/sx,y=(e.getY()-(getHeight()-1080f*sx)/2)/sx;int action=e.getAction();if(action==MotionEvent.ACTION_DOWN&&!running&&Math.abs(Math.hypot(x-720,y-490)-285)<110){dragging=true;adjustDial(x,y);}else if(action==MotionEvent.ACTION_MOVE&&dragging){adjustDial(x,y);}else if(action==MotionEvent.ACTION_UP){if(dragging){dragging=false;}else if(x<300&&y<150){focus=false;invalidate();}else if(y>900&&x<720){running=false;handler.removeCallbacks(timerTick);remaining=chosen*60000L;invalidate();}else if(y>900){if(running){remaining=Math.max(0,deadline-android.os.SystemClock.elapsedRealtime());running=false;handler.removeCallbacks(timerTick);}else{if(remaining==0)remaining=chosen*60000L;deadline=android.os.SystemClock.elapsedRealtime()+remaining;running=true;handler.post(timerTick);}invalidate();}}else if(action==MotionEvent.ACTION_CANCEL)dragging=false;return true;}
            if(e.getAction()==MotionEvent.ACTION_UP) {
                float fit = sx;
                float offsetX = (getWidth() - 1440f * fit) / 2f;
                float offsetY = (getHeight() - 1080f * fit) / 2f;
                float x = (e.getX() - offsetX) / fit;
                float y = (e.getY() - offsetY) / fit;
                if(x<750 && y>520 && y<690){fetchWeather();return true;}
                if(x<600 && y>740 && y<860){focus=true;invalidate();return true;}
                if(x<470 && y>410 && y<520) { showCityPicker(); return true; }
                if(x>800 && y<255) {
                    if (x<1050) shownMonth.add(Calendar.MONTH, -1);
                    else if (x>1280) shownMonth.add(Calendar.MONTH, 1);
                    invalidate(); return true;
                }
            }
            return true;
        }
    }
}
