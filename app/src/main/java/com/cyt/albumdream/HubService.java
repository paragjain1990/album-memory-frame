package com.cyt.albumdream;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.IBinder;

/** Keeps the setup server and the TV announcement alive in the background, and starts them after a reboot. */
public class HubService extends Service {
    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        try {
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            Notification.Builder nb;
            if (Build.VERSION.SDK_INT >= 26) {
                nm.createNotificationChannel(new NotificationChannel("hub", "Phone setup", NotificationManager.IMPORTANCE_MIN));
                nb = new Notification.Builder(this, "hub");
            } else {
                nb = new Notification.Builder(this);
            }
            startForeground(1, nb.setSmallIcon(R.drawable.ic_picture).setContentTitle("Memory Frame is reachable from your phone").build());
        } catch (Exception ignored) { }
        Hub.ensure(this);
        return START_STICKY;
    }

    @Override public IBinder onBind(Intent i) { return null; }

    static void start(Context c) {
        try {
            Intent i = new Intent(c, HubService.class);
            if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i); else c.startService(i);
        } catch (Exception ignored) { }
    }

    public static class Boot extends BroadcastReceiver {
        @Override public void onReceive(Context c, Intent i) { start(c); }
    }
}
