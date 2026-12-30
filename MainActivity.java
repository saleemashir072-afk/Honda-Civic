package com.ashir.car;
import android.Manifest;
import android.app.*;
import android.bluetooth.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.location.*;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.speech.tts.TextToSpeech;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.*;

public class MainActivity extends Activity implements LocationListener {
    private Gauge speed, rpm;
    private TextView info, status;
    private SharedPreferences sp;
    private TextToSpeech tts;
    private boolean ready, pending;
    private Location last;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private TextView clock, engine;
    private long fixAt, warnAt;
    private float odo;
    private int limit;
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            clock.setText(new java.text.SimpleDateFormat("EEE, d MMM   h:mm a", Locale.US).format(new Date()));
            if (fixAt != 0 && SystemClock.elapsedRealtime() - fixAt > 5000) { speed.set(0, false); last = null; }
            ui.postDelayed(this, 1000);
        }
    };
    private long leftAt, movingMs;
    private float trip, top;
    private volatile Thread obd;
    private volatile BluetoothSocket socket;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        sp = getSharedPreferences("car", 0);
        trip = sp.getFloat("trip", 0); top = sp.getFloat("top", 0); movingMs = sp.getLong("time", 0);
        odo = sp.getFloat("odo", 0); limit = sp.getInt("limit", 120);

        LinearLayout root = column(); root.setBackgroundColor(0xFF0B0D11);
        int logo = getResources().getIdentifier("honda_logo", "drawable", getPackageName());
        if (logo != 0) {
            ImageView im = new ImageView(this); im.setImageResource(logo);
            root.addView(im, new LinearLayout.LayoutParams(-1, 0, 1.3f));
        }
        root.addView(text("Welcome Ashir Saleem", 30, Color.WHITE));
        clock = text("", 16, Color.GRAY); root.addView(clock);
        LinearLayout gauges = new LinearLayout(this);
        speed = new Gauge(this, "km/h", 220); rpm = new Gauge(this, "RPM", 8000);
        gauges.addView(speed, new LinearLayout.LayoutParams(0, -1, 1));
        gauges.addView(rpm, new LinearLayout.LayoutParams(0, -1, 1));
        root.addView(gauges, new LinearLayout.LayoutParams(-1, 0, 5));
        info = text("", 20, Color.WHITE); root.addView(info);
        engine = text("TEMP --    BATTERY --    LOAD --", 18, 0xFF00C8FF); root.addView(engine);
        status = text("OBD: not connected", 13, Color.GRAY); root.addView(status);

        LinearLayout buttons = new LinearLayout(this); buttons.setGravity(Gravity.CENTER);
        button(buttons, "Trip reset", v -> { trip = 0; top = 0; movingMs = 0; save(); show(); });
        button(buttons, "OBD connect", v -> pickAdapter());
        button(buttons, "Auto start", v -> {
            if (Build.VERSION.SDK_INT >= 23 && !Settings.canDrawOverlays(this))
                startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:" + getPackageName())));
            else toast("Auto start permission OK");
        });
        button(buttons, "Speed limit", v -> {
            limit = limit >= 140 ? 60 : limit + 20;
            sp.edit().putInt("limit", limit).apply(); show(); toast("Speed warning: " + limit + " km/h");
        });
        button(buttons, "Maps", v -> open(new Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q="))));
        button(buttons, "Music", v -> open(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MUSIC)));
        root.addView(buttons);
        setContentView(root);
        show();

        tts = new TextToSpeech(this, s -> {
            if (s != TextToSpeech.SUCCESS) return;
            tts.setLanguage(Locale.US); tts.setPitch(0.85f); tts.setSpeechRate(0.9f);
            ready = true;
            if (pending) speak();
        });
        welcome();
        String mac = sp.getString("mac", null);
        BluetoothAdapter ad = BluetoothAdapter.getDefaultAdapter();
        if (mac != null && ad != null) startObd(ad.getRemoteDevice(mac));
        if (Build.VERSION.SDK_INT >= 23 && checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)
                != PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION}, 1);
    }

    private LinearLayout column() {
        LinearLayout l = new LinearLayout(this); l.setOrientation(LinearLayout.VERTICAL); return l;
    }
    private TextView text(String s, int size, int color) {
        TextView t = new TextView(this); t.setText(s); t.setTextSize(size); t.setTextColor(color);
        t.setGravity(Gravity.CENTER); return t;
    }
    private void button(ViewGroup g, String s, View.OnClickListener l) {
        Button b = new Button(this); b.setText(s); b.setOnClickListener(l); g.addView(b);
    }
    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_LONG).show(); }

    private void open(Intent i) {
        try { startActivity(i); } catch (ActivityNotFoundException e) { toast("App nahi mili"); }
    }
    @SuppressWarnings("deprecation")
    private void say(String words) { if (ready) tts.speak(words, TextToSpeech.QUEUE_FLUSH, null); }

    private void welcome() {
        int id = getResources().getIdentifier("welcome", "raw", getPackageName());
        if (id != 0) {
            MediaPlayer m = MediaPlayer.create(this, id);
            if (m != null) { m.setOnCompletionListener(MediaPlayer::release); m.start(); return; }
        }
        if (ready) speak(); else pending = true;
    }
    @SuppressWarnings("deprecation")
    private void speak() {
        pending = false;
        tts.speak("Welcome, Ashir Saleem. Have a safe drive.", TextToSpeech.QUEUE_FLUSH, null);
    }

    @Override protected void onStart() {
        super.onStart();
        if (leftAt != 0 && SystemClock.elapsedRealtime() - leftAt > 60000) welcome();
    }
    @Override protected void onResume() {
        super.onResume();
        ui.removeCallbacks(tick); tick.run();
        startGps();
    }
    private void startGps() {
        try {
            ((LocationManager) getSystemService(LOCATION_SERVICE))
                    .requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000, 0, this);
        } catch (SecurityException | IllegalArgumentException e) { status.setText("GPS permission/GPS check karein"); }
    }
    @Override public void onRequestPermissionsResult(int c, String[] p, int[] r) { startGps(); }
    @Override protected void onPause() {
        super.onPause();
        ui.removeCallbacks(tick);
        ((LocationManager) getSystemService(LOCATION_SERVICE)).removeUpdates(this);
        last = null; save();
    }
    @Override protected void onStop() { super.onStop(); leftAt = SystemClock.elapsedRealtime(); }
    @Override protected void onDestroy() { stopObd(); if (tts != null) tts.shutdown(); super.onDestroy(); }

    @Override public void onLocationChanged(Location l) {
        if (l.getAccuracy() > 30) return;
        float kmh = l.hasSpeed() ? l.getSpeed() * 3.6f : 0;
        if (kmh < 3) kmh = 0;
        if (last != null && kmh > 0) {
            long dt = l.getTime() - last.getTime();
            if (dt < 10000) { float km = last.distanceTo(l) / 1000f; trip += km; odo += km; movingMs += dt; }
        }
        long now = SystemClock.elapsedRealtime(); fixAt = now;
        if (kmh > limit && now - warnAt > 30000) { warnAt = now; say("Ashir, please slow down."); }
        last = l; top = Math.max(top, kmh);
        speed.set(kmh, true); show(); save();
    }
    @Override public void onStatusChanged(String p, int s, Bundle e) {}
    @Override public void onProviderEnabled(String p) {}
    @Override public void onProviderDisabled(String p) { speed.set(0, false); }

    private void show() {
        long m = movingMs / 60000;
        float avg = movingMs > 0 ? trip / (movingMs / 3600000f) : 0;
        info.setText(String.format(Locale.US, "TRIP %.1f km    TIME %d:%02d    AVG %.0f    MAX %.0f\nTOTAL %.0f km    LIMIT %d km/h",
                trip, m / 60, m % 60, avg, top, odo, limit));
    }
    private void save() {
        sp.edit().putFloat("trip", trip).putFloat("top", top).putLong("time", movingMs).putFloat("odo", odo).apply();
    }

    private void pickAdapter() {
        BluetoothAdapter a = BluetoothAdapter.getDefaultAdapter();
        if (a == null || !a.isEnabled()) { toast("Bluetooth on karein"); return; }
        List<BluetoothDevice> list = new ArrayList<>(a.getBondedDevices());
        if (list.isEmpty()) { toast("Pehle Bluetooth settings mein OBD adapter pair karein"); return; }
        String[] names = new String[list.size()];
        for (int i = 0; i < names.length; i++) names[i] = list.get(i).getName();
        new AlertDialog.Builder(this).setTitle("OBD adapter")
                .setItems(names, (d, i) -> { sp.edit().putString("mac", list.get(i).getAddress()).apply(); startObd(list.get(i)); }).show();
    }
    private void stopObd() {
        obd = null;
        try { if (socket != null) socket.close(); } catch (IOException ignored) {}
    }
    private void startObd(BluetoothDevice device) {
        stopObd();
        status.setText("OBD: connecting...");
        obd = new Thread(() -> {
            Thread me = Thread.currentThread();
            while (obd == me) {
                try (BluetoothSocket s = device.createRfcommSocketToServiceRecord(
                        UUID.fromString("00001101-0000-1000-8000-00805F9B34FB"))) {
                    socket = s; s.connect();
                    for (String cmd : new String[]{"ATZ", "ATE0", "ATSP0"}) ask(s, cmd);
                    String temp = "--", volt = "--", load = "--";
                    long hotAt = 0;
                    for (int n = 0; obd == me; n++) {
                        int raw = pid(s, "0C", 2);
                        if (n % 20 == 0) {
                            int t = pid(s, "05", 1), l = pid(s, "04", 1);
                            temp = t < 0 ? "--" : (t - 40) + " °C";
                            load = l < 0 ? "--" : (l * 100 / 255) + "%";
                            volt = ask(s, "ATRV").trim();
                            if (t - 40 > 105 && SystemClock.elapsedRealtime() - hotAt > 60000) {
                                hotAt = SystemClock.elapsedRealtime();
                                runOnUiThread(() -> say("Warning. Engine temperature is high."));
                            }
                        }
                        String line = "TEMP " + temp + "    BATTERY " + volt + "    LOAD " + load;
                        runOnUiThread(() -> {
                            if (obd != me) return;
                            rpm.set(raw / 4f, raw >= 0); engine.setText(line);
                            status.setText(raw >= 0 ? "OBD: connected" : "OBD: ignition check karein");
                        });
                        Thread.sleep(250);
                    }
                } catch (Exception e) {
                    runOnUiThread(() -> { if (obd == me) { rpm.set(0, false); status.setText("OBD: dobara connect ho raha hai..."); } });
                    SystemClock.sleep(5000);
                }
            }
        });
        obd.start();
    }
    private int pid(BluetoothSocket s, String code, int bytes) throws IOException {
        String r = ask(s, "01" + code).replaceAll("[^0-9A-F]", "");
        int i = r.indexOf("41" + code), end = i + 4 + bytes * 2;
        return i >= 0 && r.length() >= end ? Integer.parseInt(r.substring(i + 4, end), 16) : -1;
    }
    private String ask(BluetoothSocket s, String cmd) throws IOException {
        s.getOutputStream().write((cmd + "\r").getBytes());
        StringBuilder b = new StringBuilder();
        int ch;
        while ((ch = s.getInputStream().read()) != -1 && ch != '>') b.append((char) ch);
        if (ch == -1) throw new IOException("closed");
        return b.toString();
    }
}
