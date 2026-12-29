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
        startAutoRefresh(getApplicationContext());
        return START_STICKY;
    }

    private static Thread auto;

    /**
     * Re-reads the albums in the background: every 10 minutes it looks for albums whose list is older than the
     * auto-refresh time (1, 2 or 4 hours) and fetches those. A failed fetch keeps the old list.
     */
    private static synchronized void startAutoRefresh(final Context c) {
        if (auto != null && auto.isAlive()) return;
        auto = new Thread(() -> {
            while (!Thread.currentThread().isInterrupted()) {
                try {
                    Thread.sleep(10 * 60 * 1000L);
                    Library.refreshAll(c, Config.load(c), false);
                    for (Runnable r : Hub.listeners) r.run();
                } catch (InterruptedException e) {
                    return;
                } catch (Exception ignored) { }
            }
        }, "album-auto-refresh");
        auto.setDaemon(true);
        auto.start();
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
