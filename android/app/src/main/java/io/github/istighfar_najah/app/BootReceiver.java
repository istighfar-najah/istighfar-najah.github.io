package io.github.istighfar_najah.app;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** بعد إعادة التشغيل أو تغيير الوقت/المنطقة: نعيد جدولة الأذان من الجدول المحفوظ */
public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context ctx, Intent intent) {
        /* بنعيد الجدولة، وبعدها بنرجّع الإشعار الدائم والودجت من غير ما التطبيق يتفتح */
        Scheduler.scheduleAll(ctx);
        try { Notifier.updateNextPrayer(ctx); } catch (Exception ignored) { }
        try { PrayerWidget.update(ctx); } catch (Exception ignored) { }
    }
}
