package sn.kanzudigital.accueil;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.media.tv.TvContract;
import android.media.tv.TvInputInfo;
import android.media.tv.TvInputManager;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;

/**
 * Kanzu Accueil : affiche la page d'accueil de l'hôtel en plein écran sur la TV.
 * Touche Retour : le client revient aux programmes TV.
 * Menu admin : appuyer 5 fois sur « 0 » (ou 3 fois sur Menu) sur la télécommande.
 */
public class MainActivity extends Activity {

    private WebView web;
    private TextView hint, status;
    private final Handler h = new Handler(Looper.getMainLooper());
    private boolean loadError = false;
    private boolean fromCache = false;   // page affichée depuis la mémoire en attendant le réseau
    private int zeroCount = 0, menuCount = 0;
    private long lastKeyAt = 0;
    private boolean longOkFired = false;

    private final Runnable hideHint = new Runnable() { public void run() { hint.setVisibility(View.GONE); } };
    private final Runnable retry = new Runnable() { public void run() { if (loadError) load(); } };
    /** Au démarrage, le Wi-Fi n'est pas encore là : on affiche la page en mémoire, puis on recharge dès que le réseau revient. */
    private final Runnable waitNet = new Runnable() { public void run() {
        if (!fromCache) return;
        if (online()) load(); else h.postDelayed(this, 2000);
    } };

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON | WindowManager.LayoutParams.FLAG_FULLSCREEN);

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);

        web = new WebView(this);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setUseWideViewPort(true);
        s.setLoadWithOverviewMode(true);
        s.setCacheMode(WebSettings.LOAD_DEFAULT);
        web.setBackgroundColor(Color.BLACK);
        web.setFocusable(true);
        web.setFocusableInTouchMode(true);
        web.addJavascriptInterface(new Bridge(), "KanzuTV");
        web.setWebChromeClient(new WebChromeClient());
        web.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageFinished(WebView v, String url) {
                if (!loadError) status.setVisibility(View.GONE);
                web.requestFocus();
            }
            @Override
            public void onReceivedError(WebView v, WebResourceRequest req, WebResourceError err) {
                if (Build.VERSION.SDK_INT >= 21 && req.isForMainFrame()) onLoadError();
            }
            @SuppressWarnings("deprecation")
            @Override
            public void onReceivedError(WebView v, int code, String desc, String failingUrl) {
                onLoadError();
            }
        });
        root.addView(web, new FrameLayout.LayoutParams(-1, -1));

        status = label(20);
        status.setText("Connexion en cours…  ·  Connecting…");
        root.addView(status, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));

        hint = label(15);
        hint.setText("◀ Retour : télévision  ·  Back: TV  ·  Zurück: Fernsehen");
        FrameLayout.LayoutParams hp = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.START);
        hp.setMargins(dp(24), 0, 0, dp(20));
        root.addView(hint, hp);

        setContentView(root);
        handleExtras(getIntent());
        if (Cfg.autostart(this)) WatchService.start(this);
        askWifiPermission();
        load();
        maybeAdmin(getIntent());
        if (!Cfg.setupDone(this)) h.postDelayed(new Runnable() { public void run() { firstRun(); } }, 1500);
    }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        if (handleExtras(i)) load();
        maybeAdmin(i);
    }

    @Override
    protected void onResume() {
        super.onResume();
        immersive();
        hint.setVisibility(View.VISIBLE);
        h.removeCallbacks(hideHint);
        h.postDelayed(hideHint, 15000);
        web.requestFocus();
    }

    private boolean online() {
        try {
            ConnectivityManager cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
            NetworkInfo n = cm == null ? null : cm.getActiveNetworkInfo();
            return n != null && n.isConnected();
        } catch (Exception e) { return true; }
    }

    private void load() {
        loadError = false;
        h.removeCallbacks(waitNet);
        String last = getSharedPreferences("kanzu", MODE_PRIVATE).getString("lastUrl", "");
        if (!online() && !last.isEmpty()) {
            fromCache = true;
            web.getSettings().setCacheMode(WebSettings.LOAD_CACHE_ELSE_NETWORK);
            status.setVisibility(View.GONE);
            web.loadUrl(last);
            h.postDelayed(waitNet, 2000);
            return;
        }
        fromCache = false;
        web.getSettings().setCacheMode(WebSettings.LOAD_DEFAULT);
        status.setVisibility(View.VISIBLE);
        String u = Cfg.url(this);
        String code = tvCode();
        if (!code.isEmpty() && !u.contains("tv=")) u += (u.contains("?") ? "&" : "?") + "tv=" + code;
        String ssid = wifiName();
        if (!ssid.isEmpty() && !u.contains("wifi=")) u += (u.contains("?") ? "&" : "?") + "wifi=" + Uri.encode(ssid);
        getSharedPreferences("kanzu", MODE_PRIVATE).edit().putString("lastUrl", u).apply();
        web.loadUrl(u);
    }

    private void onLoadError() {
        if (fromCache) return;   // pas de copie en mémoire : on attend le réseau (waitNet)
        loadError = true;
        status.setText("Connexion à Internet…  ·  Waiting for Internet…");
        status.setVisibility(View.VISIBLE);
        h.removeCallbacks(retry);
        h.postDelayed(retry, 3000);
    }

    /** Lancée depuis la tuile « Kanzu Réglages » : ouvrir le menu admin. */
    private void maybeAdmin(Intent i) {
        if (i != null && i.getComponent() != null && i.getComponent().getClassName().endsWith("AdminAlias")) {
            Cfg.setSetupDone(this);
            h.postDelayed(new Runnable() { public void run() { adminMenu(); } }, 600);
        }
    }

    /** Réglages envoyés par le script d'installation (adb am start … --es url … --es home on). */
    private boolean handleExtras(Intent i) {
        if (i == null) return false;
        boolean changed = false;
        String u = i.getStringExtra("url");
        if (u != null && u.startsWith("http")) { Cfg.setUrl(this, u); changed = true; }
        String home = i.getStringExtra("home");
        if (home != null) Cfg.setHomeMode(this, "on".equals(home));
        String auto = i.getStringExtra("autostart");
        if (auto != null) {
            Cfg.setAutostart(this, "on".equals(auto));
            if ("on".equals(auto)) WatchService.start(this); else WatchService.stop(this);
        }
        if (i.hasExtra("url") || home != null || auto != null) Cfg.setSetupDone(this);
        return changed;
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        int k = e.getKeyCode();
        if (e.getAction() == KeyEvent.ACTION_DOWN) {
            long now = System.currentTimeMillis();
            if (now - lastKeyAt > 3000) { zeroCount = 0; menuCount = 0; }
            lastKeyAt = now;
            // Appui long (3 s) sur OK : menu admin, quelle que soit la télécommande
            if ((k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER) && e.getRepeatCount() > 0) {
                if (!longOkFired && e.getEventTime() - e.getDownTime() > 3000) { longOkFired = true; adminMenu(); }
                return true;
            }
            if (e.getRepeatCount() == 0) longOkFired = false;
            if (k == KeyEvent.KEYCODE_0 || k == KeyEvent.KEYCODE_NUMPAD_0) { if (++zeroCount >= 5) { zeroCount = 0; adminMenu(); return true; } }
            else zeroCount = 0;
            if (k == KeyEvent.KEYCODE_MENU) { if (++menuCount >= 3) { menuCount = 0; adminMenu(); } return true; }
        }
        if (k == KeyEvent.KEYCODE_BACK) {
            if (e.getAction() == KeyEvent.ACTION_UP) {
                if (web.canGoBack()) web.goBack(); else openTv();
            }
            return true;
        }
        return super.dispatchKeyEvent(e);
    }

    /** Laisse le client revenir à la TV : lanceur d'origine en mode accueil, sinon simple fermeture. */
    private void openTv() {
        if (openTvSource()) return;
        if (Cfg.homeMode(this)) {
            Intent q = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
            List<ResolveInfo> list = getPackageManager().queryIntentActivities(q, 0);
            for (ResolveInfo ri : list) {
                if (ri.activityInfo == null || getPackageName().equals(ri.activityInfo.packageName)) continue;
                if (ri.activityInfo.packageName.contains("fallbackhome") || ri.activityInfo.name.contains("FallbackHome")) continue;
                Intent l = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                        .setComponent(new ComponentName(ri.activityInfo.packageName, ri.activityInfo.name))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                try { startActivity(l); return; } catch (Exception ignored) {}
            }
        }
        finish();
    }

    /** Bascule sur la source branchée (décodeur en AV ou HDMI) pour regarder les chaînes. */
    private boolean openTvSource() {
        if (Build.VERSION.SDK_INT < 21) return false;
        try {
            TvInputManager tim = (TvInputManager) getSystemService(TV_INPUT_SERVICE);
            if (tim == null) return false;
            String best = null; int bestScore = -1;
            for (TvInputInfo in : tim.getTvInputList()) {
                if (!in.isPassthroughInput()) continue;
                int st = tim.getInputState(in.getId());
                int score = (st == TvInputManager.INPUT_STATE_CONNECTED) ? 10 : (st == TvInputManager.INPUT_STATE_CONNECTED_STANDBY ? 2 : 0);
                if (score == 0) continue;
                if (in.getType() == TvInputInfo.TYPE_HDMI) score += 1;
                if (score > bestScore) { bestScore = score; best = in.getId(); }
            }
            if (best == null || bestScore < 10) return false;
            Intent i = new Intent(Intent.ACTION_VIEW, TvContract.buildChannelUriForPassthroughInput(best));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
            return true;
        } catch (Exception e) { return false; }
    }

    // ---------- Menu admin ----------

    private void firstRun() {
        Cfg.setSetupDone(this);
        if (Cfg.canStartFromBackground(this)) return;
        new AlertDialog.Builder(this)
                .setTitle("Kanzu Accueil · installation")
                .setMessage("Pour que la page s'ouvre toute seule à l'allumage de la TV, autorisez « Kanzu Accueil » à s'afficher par-dessus les autres applis.\n\nMenu admin plus tard : appuyez 5 fois sur 0.")
                .setPositiveButton("Autoriser", (d, w) -> openOverlaySettings())
                .setNegativeButton("Plus tard", null)
                .show();
    }

    private void adminMenu() {
        final String[] items = {
                "Recharger la page",
                "Adresse de la page : " + Cfg.url(this),
                "Ouverture à l'allumage : " + (Cfg.autostart(this) ? "OUI" : "NON"),
                "Autorisation d'ouverture auto : " + (Cfg.canStartFromBackground(this) ? "accordée" : "À ACCORDER"),
                "Mode accueil (touche Home) : " + (Cfg.homeMode(this) ? "OUI" : "NON"),
                "Paramètres Android",
                "Options pour les développeurs",
                "À propos de l'appareil (7 clics sur Build)",
                "Quitter l'appli"
        };
        new AlertDialog.Builder(this)
                .setTitle("Kanzu Accueil · admin  (v" + version() + " · code TV " + tvCode() + " · Wi-Fi " + (wifiName().isEmpty() ? "?" : wifiName()) + ")")
                .setItems(items, (d, w) -> {
                    switch (w) {
                        case 0: load(); break;
                        case 1: askUrl(); break;
                        case 2:
                            boolean a = !Cfg.autostart(this);
                            Cfg.setAutostart(this, a);
                            if (a) WatchService.start(this); else WatchService.stop(this);
                            toast("Ouverture à l'allumage : " + (a ? "OUI" : "NON"));
                            break;
                        case 3: openOverlaySettings(); break;
                        case 4:
                            boolean hm = !Cfg.homeMode(this);
                            Cfg.setHomeMode(this, hm);
                            toast("Mode accueil : " + (hm ? "OUI. Appuyez sur Home et choisissez Kanzu Accueil « Toujours »." : "NON"));
                            if (hm) open(new Intent(Settings.ACTION_HOME_SETTINGS));
                            break;
                        case 5: openSettings(); break;
                        case 6: open(new Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)); break;
                        case 7: open(new Intent(Settings.ACTION_DEVICE_INFO_SETTINGS)); break;
                        case 8: finish(); break;
                    }
                })
                .show();
    }

    private void askUrl() {
        final EditText et = new EditText(this);
        et.setSingleLine(true);
        et.setText(Cfg.url(this));
        new AlertDialog.Builder(this)
                .setTitle("Adresse de la page d'accueil")
                .setView(et)
                .setPositiveButton("Enregistrer", (d, w) -> {
                    String u = et.getText().toString().trim();
                    if (u.startsWith("http")) { Cfg.setUrl(this, u); load(); } else toast("Adresse invalide");
                })
                .setNeutralButton("Par défaut", (d, w) -> { Cfg.setUrl(this, Cfg.DEFAULT_URL); load(); })
                .setNegativeButton("Annuler", null)
                .show();
    }

    private void openOverlaySettings() {
        if (Build.VERSION.SDK_INT >= 23) {
            if (open(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName())))) return;
            if (open(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION))) return;
        }
        if (!open(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName()))))
            toast("Écran d'autorisation introuvable sur cette TV : utiliser le script d'installation (adb).");
    }

    private void openSettings() {
        if (open(new Intent(Settings.ACTION_SETTINGS))) return;
        Intent i = new Intent(Intent.ACTION_MAIN).setComponent(new ComponentName("com.android.tv.settings", "com.android.tv.settings.MainSettings"));
        if (open(i)) return;
        open(new Intent(Intent.ACTION_MAIN).setComponent(new ComponentName("com.android.settings", "com.android.settings.Settings")));
    }

    private boolean open(Intent i) {
        try { i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); startActivity(i); return true; }
        catch (Exception e) { return false; }
    }

    // ---------- Utilitaires ----------

    private TextView label(int sp) {
        TextView t = new TextView(this);
        t.setTextColor(Color.WHITE);
        t.setTextSize(sp);
        t.setBackgroundColor(0xAA000000);
        t.setPadding(dp(16), dp(8), dp(16), dp(8));
        return t;
    }

    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    private void toast(String m) { Toast.makeText(this, m, Toast.LENGTH_LONG).show(); }

    private static final int REQ_LOC = 7;

    /** Demande une fois l'autorisation qui permet de lire le nom du Wi-Fi. */
    private void askWifiPermission() {
        if (Build.VERSION.SDK_INT < 23) return;
        if (checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) return;
        if (Cfg.prefs(this).getBoolean("askedLoc", false)) return;
        Cfg.prefs(this).edit().putBoolean("askedLoc", true).apply();
        try { requestPermissions(new String[]{android.Manifest.permission.ACCESS_FINE_LOCATION, android.Manifest.permission.ACCESS_COARSE_LOCATION}, REQ_LOC); }
        catch (Exception ignored) {}
    }

    @Override
    public void onRequestPermissionsResult(int req, String[] perms, int[] res) {
        super.onRequestPermissionsResult(req, perms, res);
        if (req == REQ_LOC) load();
    }

    /** Nom du réseau Wi-Fi auquel la TV est connectée ("" si inconnu ou en câble). */
    private String wifiName() {
        try {
            WifiManager wm = (WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE);
            if (wm == null) return "";
            WifiInfo info = wm.getConnectionInfo();
            if (info == null) return "";
            String s = info.getSSID();
            if (s == null) return "";
            if (s.length() > 1 && s.startsWith("\"") && s.endsWith("\"")) s = s.substring(1, s.length() - 1);
            if (s.isEmpty() || s.contains("unknown ssid") || s.startsWith("0x")) return "";
            return s;
        } catch (Exception e) { return ""; }
    }

    /** Code court et stable propre à chaque TV : sert à retrouver le nom de la chambre dans le tableau de l'hôtel. */
    private String tvCode() {
        try {
            String id = Settings.Secure.getString(getContentResolver(), Settings.Secure.ANDROID_ID);
            if (id != null && id.length() >= 6) return id.substring(0, 6).toUpperCase();
        } catch (Exception ignored) {}
        return "";
    }

    private String version() {
        try { return getPackageManager().getPackageInfo(getPackageName(), 0).versionName; } catch (Exception e) { return "?"; }
    }

    @SuppressWarnings("deprecation")
    private void immersive() {
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
    }

    /** Accessible depuis la page : KanzuTV.openTv() pour un bouton « Regarder la TV ». */
    private class Bridge {
        @JavascriptInterface public void openTv() { runOnUiThread(MainActivity.this::openTv); }
        @JavascriptInterface public String version() { return MainActivity.this.version(); }
    }
}
