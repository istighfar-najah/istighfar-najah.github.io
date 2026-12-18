package io.github.istighfar_najah.app;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Calendar;

/**
 * تنبيهات الأذكار وآية/حديث اليوم وتذكير الورد والختمة — بتتجدول في أندرويد نفسه،
 * فبتشتغل والتطبيق مقفول، وبتعيد جدولة نفسها بعد كل تنبيه.
 */
public class Reminders {

    private static final String PREFS = "najah_native";
    private static final String KEY_JSON = "reminders_json";

    public static class Item {
        public String key = "";
        public String title = "";
        public String body = "";
        public String hm = "";        /* "20:00" بالساعة المحلية */
    }

    public static void save(Context ctx, String json) {
        SharedPreferences sp = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        sp.edit().putString(KEY_JSON, json == null ? "" : json).apply();
    }

    public static String raw(Context ctx) {
        return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_JSON, "");
    }

    public static Item[] items(Context ctx) {
        try {
            JSONObject o = new JSONObject(raw(ctx));
            JSONArray arr = o.optJSONArray("items");
            if (arr == null) return new Item[0];
            Item[] out = new Item[arr.length()];
            for (int i = 0; i < arr.length(); i++) {
                JSONObject it = arr.getJSONObject(i);
                Item x = new Item();
                x.key = it.optString("key", "");
                x.title = it.optString("title", "");
                x.body = it.optString("body", "");
                x.hm = it.optString("hm", "");
                out[i] = x;
            }
            return out;
        } catch (Exception e) {
            return new Item[0];
        }
    }

    private static int code(String key) {
        int h = 2000 + Math.abs(key.hashCode() % 900);
        return h;
    }

    private static PendingIntent pending(Context ctx, Item it) {
        Intent i = new Intent(ctx, ReminderReceiver.class);
        i.setAction("io.github.istighfar_najah.REMINDER");
        i.putExtra("key", it.key);
        i.putExtra("title", it.title);
        i.putExtra("body", it.body);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) flags |= PendingIntent.FLAG_IMMUTABLE;
        return PendingIntent.getBroadcast(ctx, code(it.key), i, flags);
    }

    /** الوقت الجاي للتنبيه ده، وإحنا فين دلوقتي */
    public static long nextAt(String hm) {
        try {
            String[] p = hm.split(":");
            int h = Integer.parseInt(p[0].trim());
            int m = Integer.parseInt(p[1].trim());
            Calendar c = Calendar.getInstance();
            c.set(Calendar.HOUR_OF_DAY, h);
            c.set(Calendar.MINUTE, m);
            c.set(Calendar.SECOND, 0);
            c.set(Calendar.MILLISECOND, 0);
            if (c.getTimeInMillis() <= System.currentTimeMillis() + 30000L) c.add(Calendar.DAY_OF_YEAR, 1);
            return c.getTimeInMillis();
        } catch (Exception e) {
            return 0L;
        }
    }

    public static void scheduleAll(Context ctx) {
        AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        Item[] items = items(ctx);
        boolean exact = Scheduler.canExact(ctx);
        for (int i = 0; i < items.length; i++) {
            Item it = items[i];
            long at = nextAt(it.hm);
            if (at <= 0) continue;
            PendingIntent pi = pending(ctx, it);
            try {
                if (exact) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                        am.setAlarmClock(new AlarmManager.AlarmClockInfo(at, pi), pi);
                    } else {
                        am.setExact(AlarmManager.RTC_WAKEUP, at, pi);
                    }
                } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
                } else {
                    am.setExact(AlarmManager.RTC_WAKEUP, at, pi);
                }
            } catch (SecurityException se) {
                try { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi); } catch (Exception ignored) { }
            } catch (Exception ignored) { }
        }
    }

    public static void cancelAll(Context ctx) {
        AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        Item[] items = items(ctx);
        for (int i = 0; i < items.length; i++) {
            try { am.cancel(pending(ctx, items[i])); } catch (Exception ignored) { }
        }
    }
}
