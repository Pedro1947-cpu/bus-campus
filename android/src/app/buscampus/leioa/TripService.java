package app.buscampus.leioa;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.graphics.drawable.Icon;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.util.Log;
import java.util.function.Consumer;


public class TripService extends Service {
    static final float AWAY = 2000.0f;
    static final String CH = "vigila";
    static final String CH_ALERT = "aviso";
    static final long LOST = 90000;
    static final float NEAR = 3000.0f;
    static final String OK = "ok";
    static final int REPEATS = 3;
    static final long STILL = 300000;
    static final double[][] ZONES = {new double[]{43.32941d, -2.96276d, 430.0d}, new double[]{43.33048d, -2.96806d, 350.0d}};
    static TripService live;
    private Alert alert;
    private Location anchor;
    boolean armed;
    boolean arrived;
    long every;
    private long fixAt;
    private int inside;
    private Location last;
    private LocationManager lm;
    private long movedAt;
    private int outside;
    private int said;
    private boolean warned;
    private PowerManager.WakeLock wl;
    float dist = -1.0f;
    String mode = "";
    private final Handler h = new Handler(Looper.getMainLooper());
    private final LocationListener ears = new LocationListener() {
        @Override // android.location.LocationListener
        public void onProviderDisabled(String str) {
        }

        @Override // android.location.LocationListener
        public void onProviderEnabled(String str) {
        }

        @Override // android.location.LocationListener
        public void onStatusChanged(String str, int i, Bundle bundle) {
        }

        @Override // android.location.LocationListener
        public void onLocationChanged(Location location) {
            TripService.this.fix(location);
        }
    };
    private float bound = Float.MAX_VALUE;
    private final Runnable onLost = new Runnable() {
        @Override // java.lang.Runnable
        public final void run() {
            TripService.this.lost();
        }
    };

    @Override // android.app.Service
    public IBinder onBind(Intent intent) {
        return null;
    }

    static long now() {
        return SystemClock.elapsedRealtime();
    }

    @Override // android.app.Service
    public void onCreate() {
        this.lm = (LocationManager) getSystemService(LocationManager.class);
        this.alert = new Alert(this);
        PowerManager.WakeLock newWakeLock = ((PowerManager) getSystemService(PowerManager.class)).newWakeLock(1, "llegada:cerca");
        this.wl = newWakeLock;
        newWakeLock.setReferenceCounted(false);
        // cada día empieza preparada, aunque a las 8 ya estés de camino
        String today = new java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.ROOT).format(new java.util.Date());
        this.armed = Auto.prefs(this).getBoolean("armed", false) || !today.equals(Auto.prefs(this).getString("day", ""));
        Auto.prefs(this).edit().putString("day", today).putBoolean("armed", this.armed).apply();
        channels(this);
    }

    private static void channels(Context context) {
        NotificationManager notificationManager = (NotificationManager) context.getSystemService(NotificationManager.class);
        notificationManager.deleteNotificationChannel("trayecto");
        NotificationChannel notificationChannel = new NotificationChannel(CH, "Encendida", 2);
        notificationChannel.setShowBadge(false);
        notificationManager.createNotificationChannel(notificationChannel);
        NotificationChannel notificationChannel2 = new NotificationChannel(CH_ALERT, "Vamos a llegar", 4);
        notificationChannel2.setSound(null, null);
        notificationManager.createNotificationChannel(notificationChannel2);
    }

    static void warn(Context context) {
        channels(context);
        ((NotificationManager) context.getSystemService(NotificationManager.class)).notify(REPEATS, new Notification.Builder(context, CH_ALERT).setSmallIcon(R.drawable.ic_stat).setContentTitle("Llegada está apagada").setContentText("El móvil la ha cerrado. Ábrela para encenderla.").setAutoCancel(true).setOnlyAlertOnce(true).setContentIntent(open(context)).build());
    }

    @Override // android.app.Service
    public int onStartCommand(Intent intent, int i, int i2) {
        if (intent != null && OK.equals(intent.getAction()) && live != null) {
            hush();
            return 1;
        }
        try {
            startForeground(1, note(), 8);
            ((NotificationManager) getSystemService(NotificationManager.class)).cancel(REPEATS);
            if (!Auto.inWindow()) {
                stopSelf();
                return 2;
            }
            if (live != this) {
                live = this;
                long now = now();
                this.fixAt = now;
                this.movedAt = now;
                plan();
            }
            return 1;
        } catch (RuntimeException e) {
            Log.e("Llegada", "inicio", e);
            warn(this);
            stopSelf();
            return 2;
        }
    }

    
    
    
    
    
    
    public void fix(Location location) {
        if (!Auto.inWindow()) {
            Auto.keep(this);
            return;
        }
        long now = now();
        if (now - (location.getElapsedRealtimeNanos() / 1000000) > 60000 || !location.hasAccuracy() || location.getAccuracy() > NEAR || this.arrived) {
            return;
        }
        float accuracy = location.getAccuracy();
        float[] fArr = new float[1];
        float f = Float.MAX_VALUE;
        for (double[] z0 : ZONES) {
            Location.distanceBetween(location.getLatitude(), location.getLongitude(), z0[0], z0[1], fArr);
            f = Math.min(f, fArr[0] - ((float) z0[2]));
        }
        float f2 = f;
        
        boolean z2 = accuracy <= 100.0f;
        if (z2 || !"gps".equals(this.mode) || this.last == null || now - this.fixAt >= 20000) {
            this.fixAt = now;
            float f3 = 0.0f;
            this.dist = Math.max(0.0f, f2);
            this.bound = f2 - accuracy;
            Location location2 = this.anchor;
            if (location2 == null || location.distanceTo(location2) > 150.0f + accuracy) {
                this.anchor = location;
                this.movedAt = now;
            }
            if (this.bound > AWAY) {
                int i2 = this.outside + 1;
                this.outside = i2;
                if (i2 >= 2) {
                    arm(true);
                }
            } else {
                this.outside = 0;
            }
            if (z2 || this.bound > 0.0f) {
                this.inside = f2 <= 0.0f ? this.inside + 1 : 0;
            }
            float elapsedRealtimeNanos = this.last == null ? 0.0f : (location.getElapsedRealtimeNanos() - this.last.getElapsedRealtimeNanos()) / 1.0E9f;
            if (location.hasSpeed()) {
                f3 = location.getSpeed();
            } else if (elapsedRealtimeNanos >= 10.0f) {
                f3 = (location.distanceTo(this.last) - accuracy) / elapsedRealtimeNanos;
            }
            this.last = location;
            if (this.armed && z2 && this.inside >= 2) {
                if (f3 > 3.0f) {
                    arrive();
                    return;
                } else if (now - this.movedAt > STILL) {
                    arm(false);
                }
            }
            this.h.removeCallbacks(this.onLost);
            plan();
        }
    }

    private void arm(boolean z) {
        if (this.armed == z) {
            return;
        }
        this.armed = z;
        this.warned = false;
        this.inside = 0;
        Auto.prefs(this).edit().putBoolean("armed", z).apply();
        Log.i("Llegada", z ? "preparada" : "en el campus");
    }

    private void plan() {
        long j;
        boolean z = this.armed && this.bound < NEAR;
        boolean z2 = now() - this.movedAt <= STILL;
        if (z && z2) {
            listen("gps", 1000L);
            this.wl.acquire(600000L);
            this.h.postDelayed(this.onLost, LOST);
            return;
        }
        if (this.wl.isHeld()) {
            this.wl.release();
        }
        if (z) {
            j = 60;
        } else {
            if (this.armed) {
                float f = this.bound;
                if (f != Float.MAX_VALUE) {
                    j = (long) Math.max(15.0f, Math.min(300.0f, (f - NEAR) / 50.0f));
                }
            }
            j = this.dist < 0.0f ? 15 : 300;
        }
        listen("red", j * 1000);
    }

    private void listen(String str, long j) {
        String[] strArr;
        String str2 = str;
        if (str.equals("red") && (!this.lm.getAllProviders().contains("network") || !this.lm.isProviderEnabled("network"))) {
            str2 = "solo gps";
        }
        if (!str2.equals(this.mode) || Math.abs(j - this.every) > this.every / 5) {
            this.mode = str2;
            this.every = j;
            Log.i("Llegada", str2 + " cada " + (j / 1000) + " s, a " + Math.round(this.dist) + " m");
            this.lm.removeUpdates(this.ears);
            if (str2.equals("gps")) {
                strArr = new String[]{"gps", "fused"};
            } else {
                String[] strArr2 = new String[2];
                strArr2[0] = str2.equals("red") ? "network" : "gps";
                strArr2[1] = "passive";
                strArr = strArr2;
            }
            try {
                for (String str3 : strArr) {
                    if (this.lm.getAllProviders().contains(str3)) {
                        this.lm.requestLocationUpdates(str3, j, 0.0f, this.ears, Looper.getMainLooper());
                    }
                }
            } catch (SecurityException e) {
                Log.e("Llegada", "permiso", e);
                warn(this);
                stopSelf();
            }
        }
    }

    void beat() {
        if (this.arrived) {
            return;
        }
        ((NotificationManager) getSystemService(NotificationManager.class)).notify(1, note());
        plan();
        if (now() - this.fixAt < 600000 || Build.VERSION.SDK_INT < 30 || !this.lm.isProviderEnabled("gps")) {
            return;
        }
        this.wl.acquire(35000L);
        try {
            this.lm.getCurrentLocation("gps", null, getMainExecutor(), new Consumer() {
                @Override // java.util.function.Consumer
                public final void accept(Object obj) {
                    TripService.this.lambda$beat$0((Location) obj);
                }
            });
        } catch (SecurityException unused) {
        }
    }

    
    public /* synthetic */ void lambda$beat$0(Location location) {
        if (location == null || live != this) {
            return;
        }
        fix(location);
    }

    
    public void lost() {
        Location location;
        if (!this.warned && (location = this.last) != null && location.hasSpeed() && this.last.getSpeed() > 6.0f) {
            this.warned = true;
            this.alert.say(R.raw.gps, true);
        }
        this.movedAt = now() - 300001;
        this.anchor = this.last;
        plan();
    }

    private void arrive() {
        this.arrived = true;
        this.said = 0;
        this.outside = 0;
        this.inside = 0;
        arm(false);
        Log.i("Llegada", CH_ALERT);
        this.lm.removeUpdates(this.ears);
        this.mode = "";
        this.wl.acquire(LOST);
        this.h.removeCallbacksAndMessages(null);
        ((NotificationManager) getSystemService(NotificationManager.class)).notify(1, note());
        speak();
    }

    
    public void speak() {
        this.alert.say(R.raw.llegar, true);
        ((NotificationManager) getSystemService(NotificationManager.class)).notify(2, new Notification.Builder(this, CH_ALERT).setSmallIcon(R.drawable.ic_stat).setContentTitle("Vamos a llegar").setContentText("Facultad de Medicina").setColor(-2605009).setCategory("alarm").setVisibility(1).setOnlyAlertOnce(true).setAutoCancel(true).setContentIntent(open(this)).addAction(new Notification.Action.Builder((Icon) null, "Vale", PendingIntent.getService(this, 1, new Intent(this, (Class<?>) TripService.class).setAction(OK), 67108864)).build()).build());
        Handler handler = this.h;
        int i = this.said + 1;
        this.said = i;
        handler.postDelayed(i < REPEATS ? new Runnable() {
            @Override // java.lang.Runnable
            public final void run() {
                TripService.this.speak();
            }
        } : new Runnable() {
            @Override // java.lang.Runnable
            public final void run() {
                TripService.this.hush();
            }
        }, 20000L);
    }

    void hush() {
        if (this.arrived) {
            this.arrived = false;
            this.h.removeCallbacksAndMessages(null);
            this.alert.stop();
            ((NotificationManager) getSystemService(NotificationManager.class)).cancel(2);
            ((NotificationManager) getSystemService(NotificationManager.class)).notify(1, note());
            this.movedAt = now();
            plan();
        }
    }

    private static PendingIntent open(Context context) {
        return PendingIntent.getActivity(context, 0, new Intent(context, (Class<?>) MainActivity.class), 67108864);
    }

    private Notification note() {
        return new Notification.Builder(this, CH).setSmallIcon(R.drawable.ic_stat).setContentTitle(this.arrived ? "Vamos a llegar" : "Encendida").setContentText(this.lm.isLocationEnabled() ? "Te aviso al entrar en el campus" : "Enciende la ubicación del móvil").setColor(-2605009).setOngoing(true).setOnlyAlertOnce(true).setShowWhen(false).setContentIntent(open(this)).build();
    }

    @Override // android.app.Service
    public void onDestroy() {
        if (live == this) {
            live = null;
        }
        this.h.removeCallbacksAndMessages(null);
        this.lm.removeUpdates(this.ears);
        this.alert.stop();
        ((NotificationManager) getSystemService(NotificationManager.class)).cancel(2);
        if (this.wl.isHeld()) {
            this.wl.release();
        }
    }
}
