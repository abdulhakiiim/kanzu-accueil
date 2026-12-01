package sn.kanzudigital.accueil;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Au démarrage de la TV : ouvre la page d'accueil et lance la surveillance du rallumage (veille). */
public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent intent) {
        if (!Cfg.autostart(c)) return;
        WatchService.start(c);
        String a = intent.getAction();
        if (!Intent.ACTION_MY_PACKAGE_REPLACED.equals(a)) Cfg.launchMain(c);
    }
}
