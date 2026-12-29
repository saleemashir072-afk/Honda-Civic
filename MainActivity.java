package com.ashir.civic;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.location.*;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.speech.tts.TextToSpeech;
import android.view.*;
import android.widget.*;
import java.util.Locale;

public class MainActivity extends Activity implements LocationListener {
    private TextView speed, status;
    private TextToSpeech tts;
    private boolean ttsReady, welcomePending = true;
    private long leftAt;
    private LocationManager lm;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable lost = () -> { speed.setText("--"); status.setText("GPS signal ka intezar..."); };

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER);
        root.setBackgroundColor(Color.BLACK);
        text(root, "Welcome Ashir", 40, Color.WHITE);
        speed = text(root, "--", 140, Color.rgb(0, 229, 255));
        text(root, "km/h", 28, Color.LTGRAY);
        status = text(root, "Honda Civic 2013", 18, Color.GRAY);
        setContentView(root);

        lm = (LocationManager) getSystemService(LOCATION_SERVICE);
        tts = new TextToSpeech(this, s -> {
            if (s == TextToSpeech.SUCCESS) {
                tts.setLanguage(Locale.US);
                ttsReady = true;
                welcome();
            }
        });
        startForegroundService(new Intent(this, WakeService.class));
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION}, 1);
        } else askOverlay();
    }

    private TextView text(LinearLayout root, String s, int size, int color) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(color);
        t.setGravity(Gravity.CENTER);
        root.addView(t);
        return t;
    }

    // Needed so the app may open itself after boot/wake on Android 10+
    private void askOverlay() {
        if (Build.VERSION.SDK_INT >= 29 && !Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Auto start ke liye 'Display over other apps' ON karein", Toast.LENGTH_LONG).show();
            try {
                startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:" + getPackageName())));
            } catch (Exception ignored) { }
        }
    }

    private void welcome() {
        if (ttsReady && welcomePending) {
            welcomePending = false;
            handler.postDelayed(() -> tts.speak("Welcome Ashir", TextToSpeech.QUEUE_FLUSH, null, "hi"), 1500);
        }
    }

    @Override protected void onStart() {
        super.onStart();
        if (leftAt > 0 && SystemClock.elapsedRealtime() - leftAt > 60000) welcomePending = true;
        welcome();
        startGps();
    }

    @Override protected void onStop() {
        leftAt = SystemClock.elapsedRealtime();
        lm.removeUpdates(this);
        handler.removeCallbacks(lost);
        lost.run();
        super.onStop();
    }

    @Override protected void onDestroy() {
        tts.shutdown();
        super.onDestroy();
    }

    private void startGps() {
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
            try {
                lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 500, 0, this);
            } catch (Exception e) {
                status.setText("GPS available nahi");
            }
        }
    }

    @Override public void onRequestPermissionsResult(int code, String[] p, int[] r) {
        startGps();
        askOverlay();
    }

    @Override public void onLocationChanged(Location l) {
        if (!l.hasSpeed()) return;
        float kmh = l.getSpeed() * 3.6f;
        speed.setText(String.valueOf(kmh < 3 ? 0 : Math.round(kmh)));
        status.setText("Honda Civic 2013");
        handler.removeCallbacks(lost);
        handler.postDelayed(lost, 4000);
    }
    @Override public void onStatusChanged(String p, int s, Bundle e) { }
    @Override public void onProviderEnabled(String p) { }
    @Override public void onProviderDisabled(String p) { status.setText("Location (GPS) ON karein"); }
}
