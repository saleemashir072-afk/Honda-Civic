package com.ashir.civic;

import android.app.*;
import android.content.*;
import android.os.*;

// Stays alive to reopen the app when the panel wakes from sleep
public class WakeService extends Service {
    private final BroadcastReceiver wake = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            c.startActivity(new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        }
    };
    @Override public void onCreate() {
        super.onCreate();
        Notification.Builder n;
        if (Build.VERSION.SDK_INT >= 26) {
            getSystemService(NotificationManager.class).createNotificationChannel(
                    new NotificationChannel("wake", "Auto start", NotificationManager.IMPORTANCE_LOW));
            n = new Notification.Builder(this, "wake");
        } else n = new Notification.Builder(this);
        startForeground(1, n.setContentTitle("Civic Welcome")
                .setSmallIcon(android.R.drawable.ic_menu_compass).build());
        registerReceiver(wake, new IntentFilter(Intent.ACTION_SCREEN_ON));
    }
    @Override public int onStartCommand(Intent i, int f, int id) { return START_STICKY; }
    @Override public void onDestroy() { unregisterReceiver(wake); super.onDestroy(); }
    @Override public IBinder onBind(Intent i) { return null; }
}
