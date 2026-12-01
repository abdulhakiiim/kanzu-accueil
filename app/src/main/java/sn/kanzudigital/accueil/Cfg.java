package sn.kanzudigital.accueil;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;
import android.provider.Settings;

/** Réglages de l'appli (adresse de la page, démarrage auto, mode accueil). */
final class Cfg {
    static final String DEFAULT_URL = "https://abdulhakiiim.github.io/darousalam-menu/demo-dior/tv/";
    private static final String P = "kanzu";

    private Cfg() {}

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences(P, Context.MODE_PRIVATE); }

    static String url(Context c) { return prefs(c).getString("url", DEFAULT_URL); }
    static void setUrl(Context c, String u) { prefs(c).edit().putString("url", u).apply(); }

    static boolean autostart(Context c) { return prefs(c).getBoolean("autostart", true); }
    static void setAutostart(Context c, boolean v) { prefs(c).edit().putBoolean("autostart", v).apply(); }

    static boolean setupDone(Context c) { return prefs(c).getBoolean("setupDone", false); }
    static void setSetupDone(Context c) { prefs(c).edit().putBoolean("setupDone", true).apply(); }

    static ComponentName homeAlias(Context c) { return new ComponentName(c.getPackageName(), c.getPackageName() + ".HomeAlias"); }

    static boolean homeMode(Context c) {
        int s = c.getPackageManager().getComponentEnabledSetting(homeAlias(c));
        return s == PackageManager.COMPONENT_ENABLED_STATE_ENABLED;
    }

    static void setHomeMode(Context c, boolean on) {
        c.getPackageManager().setComponentEnabledSetting(homeAlias(c),
                on ? PackageManager.COMPONENT_ENABLED_STATE_ENABLED : PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.DONT_KILL_APP);
    }

    /** Sur Android 10+, ouvrir l'appli au démarrage demande l'autorisation « afficher par-dessus les autres applis ». */
    static boolean canStartFromBackground(Context c) {
        if (Build.VERSION.SDK_INT < 29) return true;
        return Settings.canDrawOverlays(c);
    }

    static void launchMain(Context c) {
        Intent i = new Intent(c, MainActivity.class);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
        try { c.startActivity(i); } catch (Exception ignored) {}
    }
}
