package io.github.istighfar_najah.app;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.SystemClock;
import android.widget.RemoteViews;

/**
 * ودجت «الصلاة الجاية» على الشاشة الرئيسية.
 * بيقرا نفس جدول الأذان اللي التطبيق بيستخدمه (Schedule)، وبيعرض الصلاة الجاية
 * ووقتها وعدّاد تنازلي حيّ (Chronometer) — العدّاد بيتحرك من غير ما التطبيق يصحى.
 * بيتحدّث بعد كل أذان، وعند أي تغيير في المواقيت، وبعد ريستارت الموبايل.
 */
public class PrayerWidget extends AppWidgetProvider {

    private static final String ACTION_TICK = "io.github.istighfar_najah.WIDGET_TICK";

    /** بيتنادى من أي مكان في التطبيق بعد تغيير الجدول أو بعد أذان */
    public static void update(Context ctx) {
        try {
            AppWidgetManager m = AppWidgetManager.getInstance(ctx);
            if (m == null) return;
            int[] ids = m.getAppWidgetIds(new ComponentName(ctx, PrayerWidget.class));
            if (ids == null || ids.length == 0) return;
            for (int id : ids) m.updateAppWidget(id, build(ctx));
        } catch (Exception ignored) { }
    }

    /** أقرب صلاة جاية من الجدول المحفوظ، أو null لو مفيش جدول */
    static Schedule.Item nextPrayer(Context ctx) {
        try {
            long now = System.currentTimeMillis();
            Schedule.Item best = null;
            for (Schedule.Item it : Schedule.items(ctx)) {
                if (it.at > now && (best == null || it.at < best.at)) best = it;
            }
            return best;
        } catch (Exception e) { return null; }
    }

    /** الصلاة اللي بعد الجاية، للسطر الصغير */
    static Schedule.Item afterNext(Context ctx, Schedule.Item next) {
        try {
            Schedule.Item best = null;
            for (Schedule.Item it : Schedule.items(ctx)) {
                if (next != null && it.at <= next.at) continue;
                if (it.at <= System.currentTimeMillis()) continue;
                if (best == null || it.at < best.at) best = it;
            }
            return best;
        } catch (Exception e) { return null; }
    }

    static String clock(long at) {
        try {
            java.util.Calendar c = java.util.Calendar.getInstance();
            c.setTimeInMillis(at);
            int h = c.get(java.util.Calendar.HOUR_OF_DAY), m = c.get(java.util.Calendar.MINUTE);
            int h12 = h % 12; if (h12 == 0) h12 = 12;
            String ap = h < 12 ? "ص" : "م";
            return h12 + ":" + (m < 10 ? "0" + m : String.valueOf(m)) + " " + ap;
        } catch (Exception e) { return ""; }
    }

    static RemoteViews build(Context ctx) {
        RemoteViews v = new RemoteViews(ctx.getPackageName(), R.layout.widget_prayer);
        Schedule.Item next = nextPrayer(ctx);

        Intent open = new Intent(ctx, MainActivity.class);
        open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) flags |= PendingIntent.FLAG_IMMUTABLE;
        PendingIntent pi = PendingIntent.getActivity(ctx, 21, open, flags);
        v.setOnClickPendingIntent(R.id.w_root, pi);

        if (next == null) {
            v.setTextViewText(R.id.w_label, "الصلاة الجاية");
            v.setTextViewText(R.id.w_time, "افتح التطبيق");
            v.setTextViewText(R.id.w_next, "مفيش مواقيت محفوظة");
            v.setViewVisibility(R.id.w_count, android.view.View.GONE);
            return v;
        }

        v.setTextViewText(R.id.w_label, next.label);
        v.setTextViewText(R.id.w_time, clock(next.at));

        Schedule.Item after = afterNext(ctx, next);
        v.setTextViewText(R.id.w_next, after == null ? "" : ("بعده " + after.label + " " + clock(after.at)));

        long left = Math.max(0, next.at - System.currentTimeMillis());
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            v.setViewVisibility(R.id.w_count, android.view.View.VISIBLE);
            /* العدّاد بيعدّ نازل لوحده في الشاشة الرئيسية، من غير ما التطبيق يشتغل */
            v.setChronometerCountDown(R.id.w_count, true);
            v.setChronometer(R.id.w_count, SystemClock.elapsedRealtime() + left, null, true);
        } else {
            v.setViewVisibility(R.id.w_count, android.view.View.VISIBLE);
            long mins = left / 60000L;
            v.setTextViewText(R.id.w_count, "فاضل " + (mins / 60 > 0 ? (mins / 60) + " س " : "") + (mins % 60) + " د");
        }
        return v;
    }

    @Override
    public void onUpdate(Context ctx, AppWidgetManager mgr, int[] ids) {
        for (int id : ids) {
            try { mgr.updateAppWidget(id, build(ctx)); } catch (Exception ignored) { }
        }
    }

    @Override
    public void onReceive(Context ctx, Intent intent) {
        super.onReceive(ctx, intent);
        if (intent != null && ACTION_TICK.equals(intent.getAction())) update(ctx);
    }

    /** الصفحة بتطلب إضافة الودجت من الإعدادات (أندرويد ٨+) */
    public static boolean requestPin(android.app.Activity act) {
        try {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false;
            AppWidgetManager m = AppWidgetManager.getInstance(act);
            if (m == null || !m.isRequestPinAppWidgetSupported()) return false;
            ComponentName cn = new ComponentName(act, PrayerWidget.class);
            return m.requestPinAppWidget(cn, null, null);
        } catch (Exception e) { return false; }
    }
}
