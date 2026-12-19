package io.github.istighfar_najah.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import org.json.JSONObject;

/** إشعار دائم (اختياري) بالصلاة الجاية والوقت الفاضل */
public class Notifier {

    private static final String CHANNEL = "next_prayer";
    private static final int ID = 41;

    public static void updateNextPrayer(Context ctx) {
        NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        if (!Schedule.nextNotification(ctx)) { nm.cancel(ID); return; }
        String json = Scheduler.nextAlarmJson(ctx);
        String title = "الصلاة الجاية";
        String body = "مفيش أذان متظبط";
        long at = 0L;
        try {
            JSONObject o = new JSONObject(json);
            if (o.has("at")) {
                at = o.getLong("at");
                java.util.Calendar c = java.util.Calendar.getInstance();
                c.setTimeInMillis(at);
                int h = c.get(java.util.Calendar.HOUR_OF_DAY), m = c.get(java.util.Calendar.MINUTE);
                int h12 = h % 12; if (h12 == 0) h12 = 12;
                String ap = h < 12 ? "ص" : "م";
                body = o.optString("label", "") + " " + h12 + ":" + (m < 10 ? "0" + m : m) + " " + ap;
            }
        } catch (Exception ignored) {}

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && nm.getNotificationChannel(CHANNEL) == null) {
            NotificationChannel ch = new NotificationChannel(CHANNEL, "الصلاة الجاية", NotificationManager.IMPORTANCE_LOW);
            ch.setShowBadge(false);
            nm.createNotificationChannel(ch);
        }
        Intent open = new Intent(ctx, MainActivity.class);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) flags |= PendingIntent.FLAG_IMMUTABLE;
        PendingIntent pi = PendingIntent.getActivity(ctx, 3, open, flags);

        Notification.Builder b = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? new Notification.Builder(ctx, CHANNEL) : new Notification.Builder(ctx);
        b.setContentTitle(title).setContentText(body)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentIntent(pi)
                .setOngoing(true)
                .setOnlyAlertOnce(true);
        /* العدّاد التنازلي بيتحرك في الإشعار نفسه من غير ما التطبيق يشتغل،
           فمابيقفش على رقم قديم والتطبيق مقفول. */
        if (at > System.currentTimeMillis()) {
            b.setUsesChronometer(true);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) b.setChronometerCountDown(true);
            b.setWhen(at);
        }
        nm.notify(ID, b.build());
    }

    /* لو تشغيل خدمة الأذان فشل (أندرويد بيمنع تشغيل الخدمة من الخلفية في حالات)،
       الإشعار ده بيمنع إن وقت الصلاة يعدّي في صمت — مش معتمد على الخدمة خالص. */
    public static void prayerTimeFallback(Context ctx, String label) {
        NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        final String CH = "adhan_fallback";
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && nm.getNotificationChannel(CH) == null) {
            NotificationChannel ch = new NotificationChannel(CH, "وقت الصلاة", NotificationManager.IMPORTANCE_HIGH);
            ch.setDescription("بيظهر لو التطبيق مش قادر يشغّل صوت الأذان في الخلفية");
            ch.enableVibration(true);
            nm.createNotificationChannel(ch);
        }
        Intent open = new Intent(ctx, MainActivity.class);
        open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) flags |= PendingIntent.FLAG_IMMUTABLE;
        PendingIntent pi = PendingIntent.getActivity(ctx, 7, open, flags);
        Notification.Builder b = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? new Notification.Builder(ctx, CH) : new Notification.Builder(ctx);
        b.setContentTitle("وقت الصلاة — " + (label == null ? "الصلاة" : label))
                .setContentText("اضغط لتشغيل الأذان. الجهاز ماسمحش للصوت يشتغل لوحده في الخلفية.")
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentIntent(pi)
                .setAutoCancel(true)
                .setPriority(Notification.PRIORITY_HIGH);
        try { nm.notify(43, b.build()); } catch (Exception ignored) {}
    }
}
