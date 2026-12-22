package app.buscampus.leioa;

import android.Manifest;
import android.app.Activity;
import org.json.JSONObject;
import org.json.JSONException;
import java.util.ArrayList;
import android.webkit.JavascriptInterface;
import android.os.PowerManager;
import android.os.Build;
import android.location.LocationManager;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.view.Window;
import android.webkit.GeolocationPermissions;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;

public class MainActivity extends Activity {
    private static final String BASE = "https://appassets.androidplatform.net/";
    private static final String GPS_URL = "https://ctb-siri.s3.eu-south-2.amazonaws.com/bizkaibus-vehicle-positions.xml";
    private WebView web;
    private GeolocationPermissions.Callback pendingCb;
    private String pendingOrigin;
    static final String BACK = "android.permission.ACCESS_BACKGROUND_LOCATION";
    static final String FINE = "android.permission.ACCESS_FINE_LOCATION";
    private boolean asked, askedBack, askedNotif, asking;
    private Alert test;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        web = new WebView(this);
        web.setBackgroundColor(Color.TRANSPARENT);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setGeolocationEnabled(true);
        s.setAllowFileAccess(false);
        s.setUserAgentString(s.getUserAgentString() + " BusCampusLeioa/2.5");
        web.setWebViewClient(new WebViewClient() {
            // GPS de los autobuses: el servidor de Bizkaibus no permite pedirlo desde la página, lo pide la app
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
                String u = r.getUrl().toString();
                if (u.startsWith(BASE) && (u.endsWith("/llegada.html") || u.endsWith(".woff2"))) {
                    try {
                        return new WebResourceResponse(u.endsWith(".html") ? "text/html" : "font/woff2", "utf-8",
                                r.getUrl().toString().endsWith(".html") ? Updater.open(MainActivity.this, r.getUrl().getLastPathSegment())
                                        : getAssets().open(r.getUrl().getLastPathSegment()));
                    } catch (Exception e) { return null; }
                }
                if (!r.getUrl().toString().startsWith(BASE + "rt/")) return null;
                try {
                    HttpURLConnection c = (HttpURLConnection) new URL(GPS_URL).openConnection();
                    c.setConnectTimeout(8000);
                    c.setReadTimeout(8000);
                    return new WebResourceResponse("application/xml", "utf-8", c.getInputStream());
                } catch (Exception e) {
                    return new WebResourceResponse("text/plain", "utf-8", 503, "Sin conexion",
                            null, new ByteArrayInputStream(new byte[0]));
                }
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                Uri u = r.getUrl();
                if (u.toString().startsWith(BASE)) return false;
                try { startActivity(new Intent(Intent.ACTION_VIEW, u)); } catch (Exception e) {}
                return true;
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onGeolocationPermissionsShowPrompt(String origin, GeolocationPermissions.Callback cb) {
                if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
                    cb.invoke(origin, true, true);
                } else {
                    pendingCb = cb; pendingOrigin = origin;
                    requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION}, 1);
                }
            }
        });
        web.addJavascriptInterface(new Bridge(), "Android");
        test = new Alert(this);
        setContentView(web);
        web.loadDataWithBaseURL(BASE, readAsset("index.html"), "text/html", "utf-8", null);
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] res) {
        if (code != 1) {
            if (code == 13) {
                if (asking) setup();
                return;
            }
            if (asking) {
                if (has(code == 11 ? FINE : BACK)) setup();
                else {
                    asking = false;
                    toast(code == 11 ? "Hace falta la ubicación precisa" : "Elige «Permitir siempre» en Ubicación");
                }
            }
            return;
        }
        if (pendingCb != null) {
            boolean ok = res.length > 0 && res[0] == PackageManager.PERMISSION_GRANTED;
            pendingCb.invoke(pendingOrigin, ok, ok);
            pendingCb = null;
        }
    }

    class Bridge {
        @JavascriptInterface public void setup() { ui(() -> { asking = true; MainActivity.this.setup(); }); }
        @JavascriptInterface public void turn(boolean on) { ui(() -> Auto.set(MainActivity.this, on)); }
        @JavascriptInterface public void ok() { ui(() -> { if (TripService.live != null) TripService.live.hush(); }); }
        @JavascriptInterface public void test() { ui(() -> test.say(R.raw.llegar, true)); }
        @JavascriptInterface public boolean xiaomi() { return Build.MANUFACTURER.equalsIgnoreCase("Xiaomi"); }
        @JavascriptInterface public void autostart() {
            ui(() -> miui(new Intent().setClassName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity")));
        }
        @JavascriptInterface public void battery() {
            ui(() -> miui(new Intent().setClassName("com.miui.powerkeeper", "com.miui.powerkeeper.ui.HiddenAppsConfigActivity")
                    .putExtra("package_name", getPackageName()).putExtra("package_label", "Bus campus")));
        }
        @JavascriptInterface public void state() {
            ui(() -> {
                TripService t = TripService.live;
                JSONObject o = new JSONObject();
                try {
                    o.put("on", Auto.on(MainActivity.this)).put("ready", has(FINE) && has(BACK)).put("live", t != null).put("active", Auto.inWindow())
                            .put("gps", ((LocationManager) getSystemService(LocationManager.class)).isLocationEnabled());
                    if (t != null) o.put("dist", t.dist).put("arrived", t.arrived);
                } catch (JSONException ignored) {}
                js("onState(" + o + ")");
            });
        }
    }

    private void ui(Runnable r) { runOnUiThread(r); }

    @Override
    protected void onResume() {
        super.onResume();
        if (has(FINE) && has(BACK)) Auto.keep(this);
        Updater.check(this, () -> { if (web != null) web.loadDataWithBaseURL(BASE, readAsset("index.html"), "text/html", "utf-8", null); });
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (Updater.INSTALL.equals(intent.getAction())) Updater.result(this, intent);
    }

    @Override
    protected void onDestroy() {
        test.stop();
        super.onDestroy();
    }

    
    public void js(String str) {
        WebView webView = this.web;
        if (webView != null) {
            webView.evaluateJavascript("window.onState&&" + str, null);
        }
    }

    private void toast(String str) {
        js("toast(" + JSONObject.quote(str) + ")");
    }

    
    public void miui(Intent intent) {
        try {
            startActivity(intent);
        } catch (RuntimeException unused) {
            startActivity(new Intent("android.settings.APPLICATION_DETAILS_SETTINGS", Uri.parse("package:" + getPackageName())));
        }
    }

    
    public boolean has(String str) {
        return checkSelfPermission(str) == 0;
    }

    
    public void setup() {
        if (!has(FINE)) {
            ask();
            return;
        }
        // la ubicación puede venir ya concedida desde los buses: el permiso de notificaciones se pide aparte
        if (Build.VERSION.SDK_INT >= 33 && !askedNotif && !has("android.permission.POST_NOTIFICATIONS")) {
            askedNotif = true;
            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 13);
            return;
        }
        if (!has(BACK)) {
            if (this.askedBack && !shouldShowRequestPermissionRationale(BACK)) {
                details();
                return;
            } else {
                this.askedBack = true;
                requestPermissions(new String[]{BACK}, 12);
                return;
            }
        }
        this.asking = false;
        Auto.set(this, true);
        battery();
    }

    private void details() {
        startActivity(new Intent("android.settings.APPLICATION_DETAILS_SETTINGS", Uri.parse("package:" + getPackageName())));
    }

    private void battery() {
        if (((PowerManager) getSystemService(PowerManager.class)).isIgnoringBatteryOptimizations(getPackageName()) || getPreferences(0).getBoolean("bateria", false)) {
            return;
        }
        getPreferences(0).edit().putBoolean("bateria", true).apply();
        try {
            startActivity(new Intent("android.settings.REQUEST_IGNORE_BATTERY_OPTIMIZATIONS", Uri.parse("package:" + getPackageName())));
        } catch (RuntimeException unused) {
        }
    }

    private void ask() {
        if (this.asked && !shouldShowRequestPermissionRationale(FINE)) {
            this.asking = false;
            startActivity(new Intent("android.settings.APPLICATION_DETAILS_SETTINGS", Uri.parse("package:" + getPackageName())));
            return;
        }
        this.asked = true;
        ArrayList<String> arrayList = new ArrayList<>();
        arrayList.add(FINE);
        arrayList.add("android.permission.ACCESS_COARSE_LOCATION");
        if (Build.VERSION.SDK_INT >= 33) {
            arrayList.add("android.permission.POST_NOTIFICATIONS");
        }
        requestPermissions(arrayList.toArray(new String[0]), 11);
    }

    private String readAsset(String name) {
        try (InputStream in = Updater.open(this, name)) {
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            byte[] buf = new byte[8192]; int n;
            while ((n = in.read(buf)) > 0) o.write(buf, 0, n);
            return o.toString("UTF-8");
        } catch (Exception e) { return "<p>Error</p>"; }
    }
}
