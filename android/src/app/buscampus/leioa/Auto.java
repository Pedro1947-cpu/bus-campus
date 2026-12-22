package app.buscampus.leioa;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.util.Log;
import java.util.Calendar;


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

    // Llegada solo vigila de 8:00 a 10:00
    static final int FROM = 8, TO = 10;

    static long next(long now, int hour) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(now);
        c.set(Calendar.HOUR_OF_DAY, hour);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        if (c.getTimeInMillis() <= now) c.add(Calendar.DAY_OF_MONTH, 1);
        return c.getTimeInMillis();
    }

    static boolean inWindow() {
        int h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        return h >= FROM && h < TO;
    }

    private static void schedule(Context context) {
        AlarmManager alarmManager = (AlarmManager) context.getSystemService(AlarmManager.class);
        PendingIntent broadcast = PendingIntent.getBroadcast(context, 0, new Intent(context, (Class<?>) Auto.class).setAction("go"), 201326592);
        alarmManager.cancel(broadcast);
        if (on(context)) {
            long now = System.currentTimeMillis();
            // dentro del horario, un latido cada 15 min (y uno a las 10 en punto para apagar); fuera, despertar a las 8
            long at = inWindow() ? Math.min(now + BEAT, next(now, TO)) : next(now, FROM);
            if (Build.VERSION.SDK_INT < 31 || alarmManager.canScheduleExactAlarms()) {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, broadcast);
            } else {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, broadcast);
            }
        }
    }

    static void keep(Context context) {
        schedule(context);
        if (!inWindow()) {
            context.stopService(new Intent(context, (Class<?>) TripService.class));
            return;
        }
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
