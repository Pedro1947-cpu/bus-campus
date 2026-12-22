package app.buscampus.leioa;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.net.Uri;
import android.provider.Settings;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import org.json.JSONObject;

/** Actualizaciones desde el repositorio público: las pantallas se cambian solas; el APK pide un toque. */
final class Updater {
    static final String REPO = "https://raw.githubusercontent.com/Pedro1947-cpu/bus-campus/main/";
    static final String INSTALL = "app.buscampus.leioa.INSTALL";
    private static final String[] WEB = {"index.html", "llegada.html"};
    private static volatile boolean busy;
    private static long last;
    private static AlertDialog dialog;

    private static File dir(Context c) { return new File(c.getFilesDir(), "web"); }

    private static int bundled(Context c) {
        try (InputStream in = c.getAssets().open("version.json")) {
            return new JSONObject(new String(read(in), "UTF-8")).getInt("web");
        } catch (Exception e) { return 0; }
    }

    private static int downloaded(Context c) {
        try (InputStream in = new FileInputStream(new File(dir(c), "version.json"))) {
            return new JSONObject(new String(read(in), "UTF-8")).getInt("web");
        } catch (Exception e) { return 0; }
    }

    /** La pantalla descargada si es más nueva que la que trae el APK; si no, la del APK. */
    static InputStream open(Context c, String name) throws IOException {
        File f = new File(dir(c), name);
        if (f.isFile() && downloaded(c) > bundled(c)) return new FileInputStream(f);
        return c.getAssets().open(name);
    }

    static void check(Activity a, Runnable reload) {
        if (busy || System.currentTimeMillis() - last < 600000) return;
        busy = true;
        new Thread(() -> {
            try {
                JSONObject v = new JSONObject(new String(get(REPO + "version.json"), "UTF-8"));
                last = System.currentTimeMillis();
                int web = v.getInt("web");
                if (web > Math.max(bundled(a), downloaded(a))) {
                    File d = dir(a);
                    d.mkdirs();
                    for (String n : WEB) {
                        byte[] b = get(REPO + n);
                        if (!sha(b).equals(v.getJSONObject("files").getString(n))) throw new IOException("descarga incompleta");
                        write(new File(d, n + ".new"), b);
                    }
                    new File(d, "version.json").delete();
                    for (String n : WEB) if (!new File(d, n + ".new").renameTo(new File(d, n))) throw new IOException("no se pudo guardar");
                    write(new File(d, "version.json"), v.toString().getBytes("UTF-8"));
                    a.runOnUiThread(reload);
                }
                int code = a.getPackageManager().getPackageInfo(a.getPackageName(), 0).versionCode;
                if (v.getInt("apk") > code) {
                    byte[] apk = get(REPO + "bus-campus.apk");
                    if (!sha(apk).equals(v.getString("apkSha"))) throw new IOException("descarga incompleta");
                    a.runOnUiThread(() -> offer(a, apk));
                }
            } catch (Exception e) {
                // sin conexión o repositorio vacío: se intenta la próxima vez
            } finally {
                busy = false;
            }
        }).start();
    }

    private static void offer(Activity a, byte[] apk) {
        if (a.isFinishing() || a.isDestroyed() || (dialog != null && dialog.isShowing())) return;
        dialog = new AlertDialog.Builder(a)
                .setTitle("Nueva versión")
                .setPositiveButton("Instalar", (d, w) -> install(a, apk))
                .setNegativeButton("Luego", null)
                .show();
    }

    private static void install(Activity a, byte[] apk) {
        try {
            if (!a.getPackageManager().canRequestPackageInstalls()) {
                // primera vez: Android pide permitir que la app instale; al volver se ofrece de nuevo
                last = 0;
                a.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:" + a.getPackageName())));
                return;
            }
            PackageInstaller pi = a.getPackageManager().getPackageInstaller();
            PackageInstaller.SessionParams p = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
            p.setAppPackageName(a.getPackageName());
            int id = pi.createSession(p);
            try (PackageInstaller.Session s = pi.openSession(id)) {
                try (OutputStream o = s.openWrite("app", 0, apk.length)) {
                    o.write(apk);
                    s.fsync(o);
                }
                Intent i = new Intent(a, MainActivity.class).setAction(INSTALL);
                int flags = PendingIntent.FLAG_UPDATE_CURRENT | (android.os.Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0);
                s.commit(PendingIntent.getActivity(a, id, i, flags).getIntentSender());
            }
        } catch (Exception e) {
            browser(a);
        }
    }

    /** Respuesta del instalador de Android. */
    static void result(Activity a, Intent i) {
        int status = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            Intent ask = i.getParcelableExtra(Intent.EXTRA_INTENT);
            if (ask != null) a.startActivity(ask);
        } else if (status != PackageInstaller.STATUS_SUCCESS && status != PackageInstaller.STATUS_FAILURE_ABORTED) {
            browser(a);
        }
    }

    private static void browser(Activity a) {
        try { a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(REPO + "bus-campus.apk"))); } catch (Exception e) {}
    }

    private static byte[] get(String url) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(10000);
        c.setReadTimeout(20000);
        c.setUseCaches(false);
        if (c.getResponseCode() != 200) throw new IOException("HTTP " + c.getResponseCode());
        try (InputStream in = c.getInputStream()) { return read(in); }
    }

    static byte[] read(InputStream in) throws IOException {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        byte[] buf = new byte[16384];
        int n;
        while ((n = in.read(buf)) > 0) o.write(buf, 0, n);
        return o.toByteArray();
    }

    private static void write(File f, byte[] b) throws IOException {
        try (FileOutputStream o = new FileOutputStream(f)) { o.write(b); }
    }

    private static String sha(byte[] b) throws Exception {
        StringBuilder s = new StringBuilder();
        for (byte x : MessageDigest.getInstance("SHA-256").digest(b)) s.append(String.format("%02x", x & 255));
        return s.toString();
    }
}
