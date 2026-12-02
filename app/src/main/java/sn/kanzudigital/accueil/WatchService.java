package sn.kanzudigital.accueil;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Build;
import android.os.IBinder;

/** Reste actif en arrière-plan pour rouvrir la page quand la TV sort de veille. */
public class WatchService extends Service {
    private static final String CH = "kanzu_watch";
    private BroadcastReceiver screenOn, screenOff;

    static void start(Context c) {
        Intent i = new Intent(c, WatchService.class);
        try {
            if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i); else c.startService(i);
        } catch (Exception ignored) {}
    }

    static void stop(Context c) {
        try { c.stopService(new Intent(c, WatchService.class)); } catch (Exception ignored) {}
    }

    @Override
    public void onCreate() {
        super.onCreate();
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (nm != null) nm.createNotificationChannel(new NotificationChannel(CH, "Kanzu Accueil", NotificationManager.IMPORTANCE_MIN));
            Notification n = new Notification.Builder(this, CH)
                    .setContentTitle("Kanzu Accueil")
                    .setSmallIcon(android.R.drawable.ic_menu_info_details)
                    .build();
            startForeground(1, n);
        }
        screenOn = new BroadcastReceiver() {
            @Override
            public void onReceive(Context c, Intent intent) {
                if (Cfg.autostart(c)) Cfg.launchMain(c);
            }
        };
        registerReceiver(screenOn, new IntentFilter(Intent.ACTION_SCREEN_ON));
        // À la mise en veille : l'appli repasse devant, pour que la TV la reprenne comme « dernière source » au rallumage.
        screenOff = new BroadcastReceiver() {
            @Override
            public void onReceive(Context c, Intent intent) {
                if (Cfg.autostart(c)) Cfg.launchMain(c);
            }
        };
        registerReceiver(screenOff, new IntentFilter(Intent.ACTION_SCREEN_OFF));
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (!Cfg.autostart(this)) { stopSelf(); return START_NOT_STICKY; }
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        try { unregisterReceiver(screenOn); } catch (Exception ignored) {}
        try { unregisterReceiver(screenOff); } catch (Exception ignored) {}
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) { return null; }
}
