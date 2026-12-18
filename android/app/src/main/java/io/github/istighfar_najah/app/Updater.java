package io.github.istighfar_najah.app;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;

import androidx.core.content.FileProvider;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/** تنزيل نسخة جديدة من جوه التطبيق وتسليمها لمثبّت أندرويد، برسائل عربي واضحة */
public class Updater {

    public interface Cb {
        /** 0..100، أو -1 لو الحجم مش معروف */
        void progress(int pct, long done, long total);
        /** رسالة للمستخدم، ونجاح/فشل */
        void done(boolean ok, String msg);
    }

    private static volatile boolean running = false;

    public static boolean canInstall(Context c) {
        try {
            if (Build.VERSION.SDK_INT >= 26) return c.getPackageManager().canRequestPackageInstalls();
        } catch (Exception e) { /* تجاهل: نعتبره مسموح ونشوف عند التثبيت */ }
        return true;
    }

    /** شاشة السماح بتثبيت التطبيقات من المصدر ده */
    public static void openInstallPermission(Activity a) {
        try {
            if (Build.VERSION.SDK_INT >= 26) {
                Intent i = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:" + a.getPackageName()));
                a.startActivity(i);
                return;
            }
        } catch (Exception ignored) { }
        try {
            a.startActivity(new Intent(Settings.ACTION_SECURITY_SETTINGS));
        } catch (Exception ignored) { }
    }

    public static boolean isRunning() { return running; }

    /** بينزّل الـ APK في مجلد التطبيق الخاص، وبعدين يفتح المثبّت */
    public static void start(final Activity act, final String url, final Cb cb) {
        if (running) { cb.done(false, "فيه تنزيل شغّال بالفعل، استنى لحد ما يخلص."); return; }
        if (url == null || !url.startsWith("https://")) { cb.done(false, "رابط التحديث غير صالح."); return; }
        running = true;
        new Thread(new Runnable() {
            @Override public void run() {
                File out = null;
                HttpURLConnection con = null;
                try {
                    File dir = act.getExternalFilesDir("Download");
                    if (dir == null) dir = new File(act.getFilesDir(), "Download");
                    if (!dir.exists() && !dir.mkdirs()) throw new Exception("مش قادرين نجهّز مكان التنزيل على الجهاز.");
                    out = new File(dir, "istighfar-najah-update.apk");
                    if (out.exists() && !out.delete()) { /* هنكتب فوقه على أي حال */ }

                    URL u = new URL(url);
                    con = (HttpURLConnection) u.openConnection();
                    con.setConnectTimeout(20000);
                    con.setReadTimeout(30000);
                    con.setInstanceFollowRedirects(true);
                    con.setRequestProperty("User-Agent", "IstighfarNajah/" + UpdateChecker.currentName(act));
                    con.connect();
                    int code = con.getResponseCode();
                    if (code != 200) { finish(act, cb, false, "الخادم رجّع خطأ " + code + " وقت تنزيل النسخة. جرّب تاني بعد شوية."); return; }
                    long total = con.getContentLength();
                    long free = act.getExternalFilesDir(null) != null ? act.getExternalFilesDir(null).getUsableSpace() : act.getFilesDir().getUsableSpace();
                    if (total > 0 && free > 0 && free < total * 2) { finish(act, cb, false, "المساحة على الجهاز مش كفاية للنسخة الجديدة. فضّي شوية مساحة وجرّب تاني."); return; }

                    InputStream in = con.getInputStream();
                    FileOutputStream fos = new FileOutputStream(out);
                    byte[] buf = new byte[64 * 1024];
                    long done = 0; int last = -1; int n;
                    while ((n = in.read(buf)) > 0) {
                        fos.write(buf, 0, n);
                        done += n;
                        int pct = total > 0 ? (int) (done * 100 / total) : -1;
                        if (pct != last) { last = pct; cb.progress(pct, done, total); }
                    }
                    fos.flush(); fos.close(); in.close();

                    if (total > 0 && done < total) { finish(act, cb, false, "التنزيل مكمّلش. اتأكد من النت وجرّب تاني."); return; }
                    if (done < 200 * 1024) { finish(act, cb, false, "الملف اللي نزل مش نسخة صالحة. جرّب تاني."); return; }

                    running = false;
                    cb.progress(100, done, total > 0 ? total : done);
                    install(act, out, cb);
                } catch (Exception e) {
                    finish(act, cb, false, "التنزيل وقف: " + brief(e) + ". جرّب تاني، ولو فضل واقف نزّل النسخة من الموقع.");
                } finally {
                    running = false;
                    try { if (con != null) con.disconnect(); } catch (Exception ignored) { }
                }
            }
        }, "najah-update").start();
    }

    private static void finish(final Activity act, final Cb cb, final boolean ok, final String msg) {
        running = false;
        act.runOnUiThread(new Runnable() { @Override public void run() { cb.done(ok, msg); } });
    }

    private static String brief(Exception e) {
        String m = e.getMessage();
        if (m == null || m.trim().isEmpty()) return e.getClass().getSimpleName();
        return m.length() > 90 ? m.substring(0, 90) : m;
    }

    /** بيسلّم الملف للمثبّت. لو أندرويد رافض، بنشرح السبب ونفتح شاشة السماح */
    public static void install(final Activity act, File apk, final Cb cb) {
        if (!canInstall(act)) {
            openInstallPermission(act);
            cb.done(false, "أندرويد مش سامح للتطبيق يثبّت نسخة جديدة. فتحنا لك شاشة السماح: فعّل «السماح من المصدر ده» وبعدها ارجع واضغط تحديث تاني.");
            return;
        }
        try {
            Uri uri = FileProvider.getUriForFile(act, act.getPackageName() + ".files", apk);
            Intent i = new Intent(Intent.ACTION_VIEW);
            i.setDataAndType(uri, "application/vnd.android.package-archive");
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
            act.startActivity(i);
            cb.done(true, "النسخة نزلت وفتحنا المثبّت. دوس «تثبيت».");
        } catch (Exception e) {
            try {
                Intent i = new Intent(Intent.ACTION_INSTALL_PACKAGE);
                Uri uri = FileProvider.getUriForFile(act, act.getPackageName() + ".files", apk);
                i.setData(uri);
                i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                act.startActivity(i);
                cb.done(true, "النسخة نزلت وفتحنا المثبّت. دوس «تثبيت».");
            } catch (Exception e2) {
                cb.done(false, "نزّلنا النسخة بس أندرويد رفض يفتح المثبّت: " + brief(e2) + ". افتح الملف من مجلد التنزيلات أو نزّله من الموقع.");
            }
        }
    }
}
