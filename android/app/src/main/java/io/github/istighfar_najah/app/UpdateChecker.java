package io.github.istighfar_najah.app;

import android.app.Activity;
import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * فحص نسخة جديدة من التطبيق وتنزيلها وتثبيتها.
 * الويب بيتحدث لوحده (service worker)، لكن الأندرويد مش بيقدر يستبدل التطبيق لوحده،
 * فالتطبيق بيسأل على version.json ويوري رسالة واضحة فيها زر تحديث واحد.
 */
public class UpdateChecker {

    public static final String VERSION_URL = "https://istighfar-najah.github.io/version.json";
    /** نسخة المراجعة بتقرا ملف نسخ المراجعة، عشان التجربة ماتلمسش نسخة الناس */
    public static final String VERSION_URL_REVIEW = "https://istighfar-najah.github.io/version-review.json";

    /** البناء ده بيشاور على preview3؟ يبقى نسخة مراجعة */
    public static boolean isReview() {
        try { return BuildConfig.START_URL != null && BuildConfig.START_URL.contains("preview3"); }
        catch (Exception e) { return false; }
    }

    public static String versionUrl() { return isReview() ? VERSION_URL_REVIEW : VERSION_URL; }
    /** آخر رابط نسخة أحدث اتلقى في الفحص، الصفحة بتستخدمه في زر التحديث */
    public static volatile String latestApk = null;

    public static final String APK_URL =
            "https://github.com/istighfar-najah/istighfar-najah.github.io/releases/download/android-latest/istighfar-najah.apk";

    private static final String PREFS = "najah_update";
    private static final String APK_NAME = "istighfar-najah-update.apk";
    private static final String CHANNEL = "updates";
    private static final int NOTIF_ID = 77;
    private static final long CHECK_EVERY = 6L * 60L * 60L * 1000L;   /* مانعملش طلب شبكة أكتر من كل ٦ ساعات */
    private static final long DIALOG_EVERY = 6L * 60L * 60L * 1000L;  /* نفس الرسالة ماتتكررش كل فتحة */

    private static final ExecutorService EX = Executors.newSingleThreadExecutor();

    public static class Info {
        public int code;
        public String name = "";
        public String apk = APK_URL;
        public String notes = "";
    }

    /* ---------- النسخة الحالية ---------- */

    public static int currentCode(Context c) {
        try { return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionCode; }
        catch (Exception e) { return 0; }
    }

    public static String currentName(Context c) {
        try { return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName; }
        catch (Exception e) { return ""; }
    }

    /* ---------- قراءة version.json ---------- */

    static Info fetch() {
        HttpURLConnection c = null;
        try {
            URL u = new URL(versionUrl() + "?t=" + System.currentTimeMillis());
            c = (HttpURLConnection) u.openConnection();
            c.setConnectTimeout(8000);
            c.setReadTimeout(8000);
            c.setUseCaches(false);
            c.setRequestProperty("Cache-Control", "no-cache");
            c.setRequestProperty("Accept", "application/json");
            if (c.getResponseCode() != 200) return null;
            InputStream in = c.getInputStream();
            BufferedReader r = new BufferedReader(new InputStreamReader(in, "UTF-8"));
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = r.readLine()) != null) sb.append(line);
            r.close();
            JSONObject o = new JSONObject(sb.toString());
            Info i = new Info();
            i.code = o.optInt("versionCode", 0);
            i.name = o.optString("versionName", "");
            String apk = o.optString("apk", "");
            if (apk.startsWith("https://")) i.apk = apk;
            i.notes = o.optString("notes", "");
            return i.code > 0 ? i : null;
        } catch (Exception e) {
            return null;
        } finally {
            if (c != null) c.disconnect();
        }
    }

    /* ---------- الفحص ---------- */

    /** manual=true معناها المستخدم ضغط بنفسه: منعملش throttle ومنقولوش «آخر نسخة» إلا لو فعلاً كده. */
    public static void check(final Activity a, final boolean manual) {
        final long now = System.currentTimeMillis();
        final long last = a.getSharedPreferences(PREFS, 0).getLong("last_check", 0);
        if (!manual && now - last < CHECK_EVERY) return;
        a.getSharedPreferences(PREFS, 0).edit().putLong("last_check", now).apply();

        if (manual) toast(a, "بنتحقق من النسخ…");
        EX.execute(new Runnable() {
            public void run() {
                final Info i = fetch();
                final int cur = currentCode(a);
                if (i == null) {
                    if (manual) toastOn(a, "مش قادرين نوصل للسيرفر، جرّب تاني بعد شوية");
                    return;
                }
                if (i.code <= cur) {
                    if (manual) toastOn(a, "التطبيق على آخر نسخة (" + currentName(a) + ")");
                    return;
                }
                latestApk = i.apk;      /* زر التحديث في الصفحة بيستخدم الرابط ده */
                if (!manual) {
                    long shown = a.getSharedPreferences(PREFS, 0).getLong("shown_" + i.code, 0);
                    if (now - shown < DIALOG_EVERY) return;
                }
                a.getSharedPreferences(PREFS, 0).edit().putLong("shown_" + i.code, now).apply();
                a.runOnUiThread(new Runnable() {
                    public void run() { showDialog(a, i); }
                });
            }
        });
    }

    /** فحص صامت (بيتنادى من الإشعار اليومي أو من onResume) — لو فيه نسخة أحدث بيطلع إشعار. */
    public static void checkSilently(final Context ctx) {
        final long now = System.currentTimeMillis();
        long last = ctx.getSharedPreferences(PREFS, 0).getLong("last_bg", 0);
        if (now - last < 20L * 60L * 60L) return;
        ctx.getSharedPreferences(PREFS, 0).edit().putLong("last_bg", now).apply();
        EX.execute(new Runnable() {
            public void run() {
                Info i = fetch();
                if (i == null || i.code <= currentCode(ctx)) return;
                notifyUpdate(ctx, i);
            }
        });
    }

    /** التحديث من جوه التطبيق: تنزيل بتقدّم، وبعدين مثبّت أندرويد — من غير متصفح */
    public static void startInApp(final Activity a, final String url) {
        String link = (url != null && url.startsWith("https://")) ? url : APK_URL;
        latestApk = link;
        Updater.start(a, link, new Updater.Cb() {
            @Override public void progress(int pct, long done, long total) {
                if (pct >= 0) toastOn(a, "التنزيل " + pct + "%");
            }
            @Override public void done(boolean ok, String msg) { toastOn(a, msg); }
        });
    }

    /** التحديث من جوه التطبيق: تنزيل بتقدّم، وبعدين مثبّت أندرويد */
    public static void startUpdate(final Activity a, final String url) {
        latestApk = url;
        toastOn(a, "بننزّل النسخة الجديدة…");
        Updater.start(a, url, new Updater.Cb() {
            @Override public void progress(int pct, long done, long total) {
                if (pct >= 0 && pct % 20 == 0) toastOn(a, "التنزيل " + pct + "%");
            }
            @Override public void done(boolean ok, String msg) { toastOn(a, msg); }
        });
    }

    /* ---------- الرسالة ---------- */

    private static void showDialog(final Activity a, final Info i) {
        if (a.isFinishing()) return;
        String msg = "نسخة " + (i.name.isEmpty() ? String.valueOf(i.code) : i.name) + " نزلت."
                + (i.notes.isEmpty() ? "" : "\n" + i.notes)
                + "\n\nالتحديث بيتم في ثواني، وكل حاجة محفوظة عندك (العدّاد والإعدادات) بتفضل زي ما هي.";
        new AlertDialog.Builder(a)
                .setTitle("في نسخة جديدة")
                .setMessage(msg)
                .setPositiveButton("حدّث", (d, w) -> startUpdate(a, i.apk))
                .setNegativeButton("بعدين", (d, w) -> { })
                .setCancelable(true)
                .show();
    }

    /* ---------- التنزيل والتثبيت: في المتصفح، مش في التطبيق ---------- */

    /** بنفتح رابط الـAPK في المتصفح: هو اللي بينزّل ويثبّت.
     *  التطبيق نفسه ما بيثبّتش أي حاجة، وعشان كده إذن REQUEST_INSTALL_PACKAGES اتشال خالص. */
    public static void openInBrowser(Context c, String url) {
        if (url == null || !url.startsWith("https://")) {
            toast(c, "رابط التحديث مش صح");
            return;
        }
        try {
            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            c.startActivity(i);
            toast(c, "فتحنا صفحة التنزيل في المتصفح — نزّل الملف وثبّته من هناك");
        } catch (Exception e) {
            toast(c, "مش قادرين نفتح المتصفح. افتح الرابط ده: " + url);
        }
    }

    /* ---------- إشعار يومي ---------- */

    public static void scheduleDaily(Context c) {
        try {
            AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
            if (am == null) return;
            Intent i = new Intent(c, UpdateReceiver.class);
            int flags = PendingIntent.FLAG_UPDATE_CURRENT;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) flags |= PendingIntent.FLAG_IMMUTABLE;
            PendingIntent pi = PendingIntent.getBroadcast(c, 9, i, flags);
            long start = System.currentTimeMillis() + 60L * 60L * 1000L;
            am.setInexactRepeating(AlarmManager.RTC, start, AlarmManager.INTERVAL_DAY, pi);
        } catch (Exception ignored) {}
    }

    static void notifyUpdate(Context ctx, Info i) {
        NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && nm.getNotificationChannel(CHANNEL) == null) {
            NotificationChannel ch = new NotificationChannel(CHANNEL, "تحديث التطبيق", NotificationManager.IMPORTANCE_HIGH);
            ch.setShowBadge(true);
            nm.createNotificationChannel(ch);
        }
        Intent open = new Intent(ctx, MainActivity.class);
        open.putExtra("update", i.apk);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) flags |= PendingIntent.FLAG_IMMUTABLE;
        PendingIntent pi = PendingIntent.getActivity(ctx, 10, open, flags);
        Notification.Builder b = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? new Notification.Builder(ctx, CHANNEL) : new Notification.Builder(ctx);
        b.setContentTitle("في نسخة جديدة من الاستغفار نجاة")
                .setContentText("اضغط عشان تحدّث" + (i.name.isEmpty() ? "" : " لنسخة " + i.name))
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentIntent(pi)
                .setAutoCancel(true);
        nm.notify(NOTIF_ID, b.build());
    }

    /* ---------- مساعدات ---------- */

    private static void toast(Context c, String m) {
        try { Toast.makeText(c, m, Toast.LENGTH_LONG).show(); } catch (Exception ignored) {}
    }

    private static void toastOn(final Activity a, final String m) {
        a.runOnUiThread(new Runnable() { public void run() { toast(a, m); } });
    }
}
