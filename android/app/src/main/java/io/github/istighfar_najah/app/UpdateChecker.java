package io.github.istighfar_najah.app;

import android.app.Activity;
import android.app.AlarmManager;
import android.app.DownloadManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.Settings;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.core.content.FileProvider;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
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
            URL u = new URL(VERSION_URL + "?t=" + System.currentTimeMillis());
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

    /* ---------- الرسالة ---------- */

    private static void showDialog(final Activity a, final Info i) {
        if (a.isFinishing()) return;
        String msg = "نسخة " + (i.name.isEmpty() ? String.valueOf(i.code) : i.name) + " نزلت."
                + (i.notes.isEmpty() ? "" : "\n" + i.notes)
                + "\n\nالتحديث بيتم في ثواني، وكل حاجة محفوظة عندك (العدّاد والإعدادات) بتفضل زي ما هي.";
        new AlertDialog.Builder(a)
                .setTitle("في نسخة جديدة")
                .setMessage(msg)
                .setPositiveButton("حدّث", (d, w) -> startDownload(a, i.apk))
                .setNegativeButton("بعدين", (d, w) -> { })
                .setCancelable(true)
                .show();
    }

    /* ---------- التنزيل والتثبيت ---------- */

    public static void startDownload(Context c, String url) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                && !c.getPackageManager().canRequestPackageInstalls()) {
            c.getSharedPreferences(PREFS, 0).edit().putString("pending_url", url).apply();
            toast(c, "اسمح للتطبيق إنه يثبّت التحديث، وبعدين ارجع للتطبيق وهيكمّل لوحده");
            try {
                Intent s = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:" + c.getPackageName()));
                s.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                c.startActivity(s);
            } catch (Exception ignored) {}
            return;
        }
        try {
            DownloadManager dm = (DownloadManager) c.getSystemService(Context.DOWNLOAD_SERVICE);
            if (dm == null) { toast(c, "التحميل مش متاح على الجهاز ده"); return; }
            File f = apkFile(c);
            if (f.exists()) f.delete();
            DownloadManager.Request r = new DownloadManager.Request(Uri.parse(url));
            r.setTitle("الاستغفار نجاة — نسخة جديدة");
            r.setDescription("بينزل التحديث…");
            r.setMimeType("application/vnd.android.package-archive");
            r.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
            r.setDestinationInExternalFilesDir(c, Environment.DIRECTORY_DOWNLOADS, APK_NAME);
            long id = dm.enqueue(r);
            c.getSharedPreferences(PREFS, 0).edit()
                    .putLong("dl_id", id).putString("pending_url", "").apply();
            toast(c, "التحديث بينزل، وهنفتح المثبّت لوحده أول ما يخلص");
        } catch (Exception e) {
            toast(c, "مش قادرين ننزّل التحديث، جرّب من الصفحة");
        }
    }

    static File apkFile(Context c) {
        File dir = c.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
        return new File(dir, APK_NAME);
    }

    /** بيفتح مثبّت الأندرويد على الملف اللي نزل. */
    public static boolean installDownloaded(Context c) {
        File f = apkFile(c);
        if (!f.exists() || f.length() < 1000000) {
            toast(c, "ملف التحديث مش مكتمل، جرّب تنزّله تاني");
            return false;
        }
        try {
            Uri u = FileProvider.getUriForFile(c, c.getPackageName() + ".fileprovider", f);
            Intent i = new Intent(Intent.ACTION_VIEW);
            i.setDataAndType(u, "application/vnd.android.package-archive");
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
            c.startActivity(i);
            return true;
        } catch (Exception e) {
            toast(c, "مش قادرين نفتح المثبّت، افتح التحديث من صفحة التحميل");
            return false;
        }
    }

    /** لو المستخدم راح سمح بالتثبيت ورجع، نكمّل التنزيل أو التثبيت. */
    public static void resumeIfPending(Context c) {
        String url = c.getSharedPreferences(PREFS, 0).getString("pending_url", "");
        if (url != null && url.length() > 0) {
            c.getSharedPreferences(PREFS, 0).edit().putString("pending_url", "").apply();
            startDownload(c, url);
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

    /** مستقبل تنزيل التحديث: أول ما يخلص بيفتح المثبّت. */
    public static class DownloadDone extends BroadcastReceiver {
        @Override public void onReceive(Context ctx, Intent intent) {
            try {
                long id = intent.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1);
                long mine = ctx.getSharedPreferences(PREFS, 0).getLong("dl_id", -2);
                if (id != mine) return;
                DownloadManager dm = (DownloadManager) ctx.getSystemService(Context.DOWNLOAD_SERVICE);
                if (dm == null) return;
                DownloadManager.Query q = new DownloadManager.Query().setFilterById(id);
                android.database.Cursor cur = dm.query(q);
                boolean ok = false;
                if (cur != null) {
                    if (cur.moveToFirst()) {
                        int st = cur.getInt(cur.getColumnIndex(DownloadManager.COLUMN_STATUS));
                        ok = st == DownloadManager.STATUS_SUCCESSFUL;
                    }
                    cur.close();
                }
                if (ok) installDownloaded(ctx);
            } catch (Exception ignored) {}
        }
    }

    /* ---------- مساعدات ---------- */

    private static void toast(Context c, String m) {
        try { Toast.makeText(c, m, Toast.LENGTH_LONG).show(); } catch (Exception ignored) {}
    }

    private static void toastOn(final Activity a, final String m) {
        a.runOnUiThread(new Runnable() { public void run() { toast(a, m); } });
    }
}
