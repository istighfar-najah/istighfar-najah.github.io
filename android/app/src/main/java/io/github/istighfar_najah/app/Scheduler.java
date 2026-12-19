package io.github.istighfar_najah.app;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.util.Log;

/** جدولة الأذان بألم نظام دقيق، وإعادة الجدولة بعد كل أذان */
public class Scheduler {

    private static final String TAG = "NajahScheduler";

    public static boolean canExact(Context ctx) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
            return am != null && am.canScheduleExactAlarms();
        }
        return true;
    }

    public static void scheduleAll(Context ctx) {
        if ("off".equals(Schedule.mode(ctx))) { cancelAll(ctx); return; }
        AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        long now = System.currentTimeMillis();
        Schedule.Item[] items = Schedule.items(ctx);
        boolean exact = canExact(ctx);
        java.util.HashSet<String> seen = new java.util.HashSet<>();
        for (int i = 0; i < items.length; i++) {
            Schedule.Item it = items[i];
            if (it.at <= now + 2000L) continue;
            /* نفس الصلاة بنفس الوقت ما تتجدولش مرتين */
            if (!seen.add(it.key + "@" + it.at)) continue;
            PendingIntent pi = pending(ctx, it, i);
            try {
                if (exact) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                        am.setAlarmClock(new AlarmManager.AlarmClockInfo(it.at, pi), pi);
                    } else {
                        am.setExact(AlarmManager.RTC_WAKEUP, it.at, pi);
                    }
                } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, it.at, pi);
                } else {
                    am.setExact(AlarmManager.RTC_WAKEUP, it.at, pi);
                }
                Log.i(TAG, "scheduled " + it.label + " at " + it.at);
            } catch (SecurityException se) {
                Log.w(TAG, "exact alarm not permitted, falling back", se);
                try { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, it.at, pi); } catch (Exception ignored) {}
            } catch (Exception e) {
                Log.w(TAG, "schedule failed for " + it.label, e);
            }
        }
        /* الودجت بيتحدّث مع كل جدولة: بعد أذان، بعد ريستارت، وأول ما المواقيت تتغير */
        try { PrayerWidget.update(ctx); } catch (Exception ignored) { }
    }

    /** أقرب أذان جاي، بصيغة JSON للصفحة */
    public static String nextAlarmJson(Context ctx) {
        try {
            long now = System.currentTimeMillis();
            Schedule.Item best = null;
            for (Schedule.Item it : Schedule.items(ctx)) {
                if (it.at > now && (best == null || it.at < best.at)) best = it;
            }
            if (best == null) return "{}";
            return "{\"label\":\"" + best.label + "\",\"at\":" + best.at + ",\"exact\":" + canExact(ctx) + "}";
        } catch (Exception e) { return "{}"; }
    }

    public static void cancelAll(Context ctx) {
        AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        Schedule.Item[] items = Schedule.items(ctx);
        for (int i = 0; i < items.length; i++) {
            am.cancel(pending(ctx, items[i], i));
        }
    }

    private static PendingIntent pending(Context ctx, Schedule.Item it, int idx) {
        Intent i = new Intent(ctx, AdhanReceiver.class);
        i.setAction("io.github.istighfar_najah.ADHAN");
        i.putExtra("label", it.label);
        i.putExtra("key", it.key);
        int code = 1000 + idx + Math.abs((it.key + it.at).hashCode() % 1000);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) flags |= PendingIntent.FLAG_IMMUTABLE;
        return PendingIntent.getBroadcast(ctx, code, i, flags);
    }
}
