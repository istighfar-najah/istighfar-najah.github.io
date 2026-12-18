package io.github.istighfar_najah.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

/** بيستقبل تنبيه الأذكار/الورد والتطبيق مقفول، بيطلّع الإشعار، وبيعيد جدولة بكرة */
public class ReminderReceiver extends BroadcastReceiver {

    private static final String CHANNEL = "reminders";

    @Override
    public void onReceive(Context ctx, Intent intent) {
        String title = intent.getStringExtra("title");
        String body = intent.getStringExtra("body");
        if (title == null || title.trim().isEmpty()) title = "تذكير";
        if (body == null) body = "";

        try {
            NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && nm.getNotificationChannel(CHANNEL) == null) {
                    NotificationChannel ch = new NotificationChannel(CHANNEL, "التذكيرات", NotificationManager.IMPORTANCE_DEFAULT);
                    ch.setDescription("أذكار الصباح والمساء، آية وحديث اليوم، وتذكير الورد والختمة");
                    nm.createNotificationChannel(ch);
                }
                Intent open = new Intent(ctx, MainActivity.class);
                open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                int flags = PendingIntent.FLAG_UPDATE_CURRENT;
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) flags |= PendingIntent.FLAG_IMMUTABLE;
                PendingIntent pi = PendingIntent.getActivity(ctx, 11, open, flags);

                Notification.Builder b = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                        ? new Notification.Builder(ctx, CHANNEL) : new Notification.Builder(ctx);
                b.setContentTitle(title)
                        .setContentText(body)
                        .setStyle(new Notification.BigTextStyle().bigText(body))
                        .setSmallIcon(R.mipmap.ic_launcher)
                        .setContentIntent(pi)
                        .setAutoCancel(true);
                nm.notify(("najah-" + title).hashCode() & 0xFFFFFF, b.build());
            }
        } catch (Exception ignored) { }

        /* نعيد جدولة التنبيه ده بكرة، وباقي التنبيهات كمان */
        try { Reminders.scheduleAll(ctx); } catch (Exception ignored) { }
    }
}
