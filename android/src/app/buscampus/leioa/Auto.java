package app.buscampus.leioa;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.SystemClock;
import android.util.Log;


public class Auto extends BroadcastReceiver {
    static final long BEAT = 900000;

    static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences("auto", 0);
    }

    static boolean on(Context context) {
        return prefs(context).getBoolean("on", true);
    }

    static boolean allowed(Context context) {
        return context.checkSelfPermission("android.permission.ACCESS_FINE_LOCATION") == 0;
    }

    static void set(Context context, boolean z) {
        prefs(context).edit().putBoolean("on", z).commit();
        if (z) {
            keep(context);
        } else {
            schedule(context);
            context.stopService(new Intent(context, (Class<?>) TripService.class));
        }
    }

    private static void schedule(Context context) {
        AlarmManager alarmManager = (AlarmManager) context.getSystemService(AlarmManager.class);
        PendingIntent broadcast = PendingIntent.getBroadcast(context, 0, new Intent(context, (Class<?>) Auto.class).setAction("go"), 201326592);
        alarmManager.cancel(broadcast);
        if (on(context)) {
            long elapsedRealtime = SystemClock.elapsedRealtime() + BEAT;
            if (Build.VERSION.SDK_INT < 31 || alarmManager.canScheduleExactAlarms()) {
                alarmManager.setExactAndAllowWhileIdle(2, elapsedRealtime, broadcast);
            } else {
                alarmManager.setAndAllowWhileIdle(2, elapsedRealtime, broadcast);
            }
        }
    }

    static void keep(Context context) {
        schedule(context);
        if (on(context) && allowed(context)) {
            if (TripService.live != null) {
                TripService.live.beat();
                return;
            }
            try {
                context.startForegroundService(new Intent(context, (Class<?>) TripService.class));
            } catch (RuntimeException e) {
                Log.e("Llegada", "arranque", e);
                TripService.warn(context);
            }
        }
    }

    @Override // android.content.BroadcastReceiver
    public void onReceive(Context context, Intent intent) {
        keep(context);
    }
}
