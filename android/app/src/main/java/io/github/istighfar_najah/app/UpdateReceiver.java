package io.github.istighfar_najah.app;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** فحص يومي في الخلفية: لو فيه نسخة أحدث بيعمل إشعار */
public class UpdateReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context ctx, Intent intent) {
        final PendingResult pr = goAsync();
        new Thread(new Runnable() {
            public void run() {
                try { UpdateChecker.checkSilently(ctx); }
                catch (Exception ignored) {}
                finally { pr.finish(); }
            }
        }).start();
    }
}
