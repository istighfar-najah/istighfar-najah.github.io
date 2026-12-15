package io.github.istighfar_najah.app;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

/** بيشتغل في معاد الصلاة: بيشغّل الخدمة اللي بتشغّل الصوت، وبيرجّع يظبط اليوم اللي بعده */
public class AdhanReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context ctx, Intent intent) {
        String label = intent.getStringExtra("label");
        if (label == null) label = "الصلاة";
        Intent svc = new Intent(ctx, AdhanService.class);
        svc.putExtra("label", label);
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) ctx.startForegroundService(svc);
            else ctx.startService(svc);
        } catch (Exception e) {
            /* النظام رفض تشغيل الخدمة من الخلفية: بنطلّع إشعار بدل ما وقت الصلاة يعدّي في صمت */
            Notifier.prayerTimeFallback(ctx, label);
        }
        Scheduler.scheduleAll(ctx);
    }
}
