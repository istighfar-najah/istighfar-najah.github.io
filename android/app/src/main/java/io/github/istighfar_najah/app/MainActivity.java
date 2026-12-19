package io.github.istighfar_najah.app;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.AlarmManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.ActivityNotFoundException;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.PowerManager;
import android.provider.Settings;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

/** غلاف بسيط حوالين الموقع، ومعاه جسر بياخد مواقيت الصلاة من الصفحة نفسها */
public class MainActivity extends AppCompatActivity {

    /* الصفحة بتيجي من build.gradle: الموقع الرسمي افتراضيًا، وصفحة الاختبار في بناء المراجعة */
    private static final String START_URL = BuildConfig.START_URL;
    private WebView web;

    @SuppressLint("SetJavaScriptEnabled")
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        web = new WebView(this);
        setContentView(web);

        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setCacheMode(WebSettings.LOAD_CACHE_ELSE_NETWORK);
        /* عشان window.open و target=_blank يوصلوا لـ onCreateWindow بدل ما يتجاهلهم الويب فيو */
        s.setSupportMultipleWindows(true);
        s.setJavaScriptCanOpenWindowsAutomatically(true);
        s.setUserAgentString(s.getUserAgentString() + " IstighfarNajah/" + UpdateChecker.currentName(this));

        web.setDownloadListener((url, ua, cd, mime, len) -> openExternally(url));
        web.setWebViewClient(new WebViewClient(){
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, android.webkit.WebResourceRequest req) {
                Uri u = req != null ? req.getUrl() : null;
                if (u == null) return false;
                String scheme = u.getScheme() == null ? "" : u.getScheme().toLowerCase();
                String host = u.getHost() == null ? "" : u.getHost().toLowerCase();
                boolean ours = host.endsWith("istighfar-najah.github.io");
                if ("http".equals(scheme) || "https".equals(scheme)) {
                    boolean isDownloadPage = ours && u.getPath() != null && u.getPath().startsWith("/get.html");
                    boolean isApk = u.getPath() != null && u.getPath().endsWith(".apk");
                    if (!ours || isDownloadPage || isApk) { openExternally(u.toString()); return true; }
                    return false;
                }
                /* أي scheme تاني (whatsapp: / intent: / tel: / mailto: / market: / sms:) بيتسلّم للأندرويد */
                if (openExternally(u.toString())) return true;
                if (scheme.startsWith("whatsapp")) {
                    String text = u.getQueryParameter("text");
                    openExternally("https://wa.me/?text=" + Uri.encode(text == null ? "" : text));
                    return true;
                }
                Toast.makeText(MainActivity.this, "مفيش تطبيق على الموبايل يفتح الرابط ده", Toast.LENGTH_SHORT).show();
                return true;
            }

            @Override
            public void onReceivedError(WebView view, android.webkit.WebResourceRequest req, android.webkit.WebResourceError err) {
                if (req != null && req.isForMainFrame()) {
                    view.loadUrl("file:///android_asset/offline.html");
                }
            }
        });
        web.setWebChromeClient(new WebChromeClient(){
            /** منتقي الملفات (استيراد النسخة الاحتياطية) — من غيره زرار الاستيراد مش بيعمل حاجة جوه التطبيق */
            @Override
            public boolean onShowFileChooser(WebView view, android.webkit.ValueCallback<Uri[]> cb,
                                             android.webkit.WebChromeClient.FileChooserParams params) {
                if (filePathCallback != null) { try { filePathCallback.onReceiveValue(null); } catch (Exception ignored) {} }
                filePathCallback = cb;
                try {
                    Intent i = new Intent(Intent.ACTION_GET_CONTENT);
                    i.addCategory(Intent.CATEGORY_OPENABLE);
                    i.setType("*/*");
                    startActivityForResult(Intent.createChooser(i, "اختار ملف النسخة الاحتياطية"), REQ_FILE);
                    return true;
                } catch (Exception e) {
                    filePathCallback = null;
                    return false;
                }
            }

            /** window.open / target=_blank: بنفتح اللينك بره الويب فيو بدل ما يضيع */
            @Override
            public boolean onCreateWindow(WebView view, boolean isDialog, boolean isUserGesture, android.os.Message resultMsg) {
                final WebView tmp = new WebView(MainActivity.this);
                tmp.setWebViewClient(new WebViewClient(){
                    @Override
                    public boolean shouldOverrideUrlLoading(WebView v, android.webkit.WebResourceRequest req) {
                        Uri u = req == null ? null : req.getUrl();
                        if (u != null) {
                            String sch = u.getScheme() == null ? "" : u.getScheme().toLowerCase();
                            if (!("http".equals(sch) || "https".equals(sch)) || openExternally(u.toString())) {
                                /* اتفتح بره، أو scheme مش مدعوم: بنجرّب البديل */
                            } else {
                                Toast.makeText(MainActivity.this, "مفيش تطبيق يفتح الرابط ده", Toast.LENGTH_SHORT).show();
                            }
                        }
                        try { v.destroy(); } catch (Exception ignored) {}
                        return true;
                    }
                });
                try {
                    ((WebView.WebViewTransport) resultMsg.obj).setWebView(tmp);
                    resultMsg.sendToTarget();
                } catch (Exception e) {
                    try { tmp.destroy(); } catch (Exception ignored) {}
                    return false;
                }
                return true;
            }
        });
        web.addJavascriptInterface(new Bridge(), "NajahAndroid");
        web.loadUrl(START_URL);

        askNotifications();
        Scheduler.scheduleAll(this);

        UpdateChecker.scheduleDaily(this);
        /* فحص النسخة الجديدة بعد ما الصفحة تظهر، ولو المستخدم جه من إشعار التحديث نكمّل على طول */
        web.postDelayed(() -> {
            String apk = getIntent() == null ? null : getIntent().getStringExtra("update");
            /* المستخدم داس على إشعار التحديث: بننزّل جوه التطبيق على طول، مش في المتصفح */
            if (apk != null && apk.startsWith("https://")) UpdateChecker.startInApp(this, apk);
            else UpdateChecker.check(this, false);
        }, 2500);

        /* أول تشغيل: نطلب صلاحية المنبهات الدقيقة وتوفير البطارية مرة واحدة،
           من غيرها أندرويد بيمدّد وقت الأذان. */
        try {
            boolean asked = getSharedPreferences("najah_native", 0).getBoolean("perms_asked", false);
            if (!asked) {
                getSharedPreferences("najah_native", 0).edit().putBoolean("perms_asked", true).apply();
                web.postDelayed(() -> { askExactAlarm(); }, 6000);
                web.postDelayed(() -> { askBattery(); }, 9000);
            }
        } catch (Exception ignored) {}
    }


    private void js(final String code) {
        runOnUiThread(new Runnable() { @Override public void run() {
            try { if (web != null) web.evaluateJavascript(code, null); } catch (Exception ignored) { }
        }});
    }
    private static String jsStr(String t) {
        if (t == null) return "''";
        return "'" + t.replace("\\", "\\\\").replace("'", "\\'").replace("\n", " ") + "'";
    }

    /** بيفتح الرابط بره الويب فيو (متصفح/واتساب/تليفون)، وبيرجّع false لو مفيش تطبيق */
    private boolean openExternally(String url) {
        try {
            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
            return true;
        } catch (ActivityNotFoundException e) {
            return false;
        } catch (Exception e) {
            return false;
        }
    }


    private static final int REQ_FILE = 501;
    private android.webkit.ValueCallback<Uri[]> filePathCallback;

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        if (requestCode == REQ_FILE) {
            Uri[] res = null;
            if (resultCode == RESULT_OK && data != null) {
                if (data.getData() != null) res = new Uri[]{ data.getData() };
                else if (data.getClipData() != null) {
                    int n = data.getClipData().getItemCount();
                    res = new Uri[n];
                    for (int i = 0; i < n; i++) res[i] = data.getClipData().getItemAt(i).getUri();
                }
            }
            if (filePathCallback != null) { try { filePathCallback.onReceiveValue(res); } catch (Exception ignored) {} }
            filePathCallback = null;
            return;
        }
        super.onActivityResult(requestCode, resultCode, data);
    }

    @Override
    protected void onResume() {
        super.onResume();
        Notifier.updateNextPrayer(this);
        UpdateChecker.checkSilently(this);     /* فحص صامت، بحد أقصى كل ٢٠ ساعة */
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
    }

    /** والتطبيق مفتوح: خفض الصوت بيوقف الأذان على طول */
    @Override
    public boolean dispatchKeyEvent(android.view.KeyEvent e) {
        if (e != null && e.getKeyCode() == android.view.KeyEvent.KEYCODE_VOLUME_DOWN
                && e.getAction() == android.view.KeyEvent.ACTION_DOWN && AdhanService.playing) {
            try {
                Intent svc = new Intent(this, AdhanService.class);
                svc.setAction("stop");
                startService(svc);
                Toast.makeText(this, "اتوقف الأذان", Toast.LENGTH_SHORT).show();
            } catch (Exception ignored) {}
            return true;
        }
        return super.dispatchKeyEvent(e);
    }

    @Override
    public void onBackPressed() {
        /* زرار/إيماءة الرجوع تتنفذ زي سهم الرجوع جوه التطبيق، ولو مفيش صفحة قبلها يخرج */
        if (web == null) { super.onBackPressed(); return; }
        web.evaluateJavascript("(window.__navBack? window.__navBack() : false)", value -> {
            if (!"true".equals(value)) finish();
        });
    }

    private void askNotifications() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                    != PackageManager.PERMISSION_GRANTED) {
                ActivityCompat.requestPermissions(this, new String[]{Manifest.permission.POST_NOTIFICATIONS}, 11);
            }
        }
    }

    private void askExactAlarm() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            AlarmManager am = (AlarmManager) getSystemService(Context.ALARM_SERVICE);
            if (am != null && !am.canScheduleExactAlarms()) {
                try {
                    startActivity(new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                            Uri.parse("package:" + getPackageName())));
                } catch (Exception ignored) {}
            }
        }
    }

    private void askBattery() {
        try {
            PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
            if (pm != null && !pm.isIgnoringBatteryOptimizations(getPackageName())) {
                Intent i = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                        Uri.parse("package:" + getPackageName()));
                startActivity(i);
            }
        } catch (Exception ignored) {}
    }

    /** الجسر اللي الصفحة بتنادي عليه */
    private class Bridge {
        /** الصفحة بتطلب تحديث النسخة: ننزّل ونسلّم للمثبّت، وبنبلّغ التقدّم للصفحة */
        @JavascriptInterface
        public void updateApp(final String url) {
            runOnUiThread(new Runnable() { @Override public void run() {
                /* الرابط اللي الصفحة بعتته هو الأساس — مش شرط إن التطبيق يكون سجّل رابط بنفسه */
                final String link = (url != null && url.startsWith("https://")) ? url : UpdateChecker.latestApk;
                if (link == null || link.isEmpty()) {
                    js("window.__upd && window.__upd({ok:false,msg:'مفيش رابط تحديث معروف دلوقتي. اضغط «مراجعة التحديث» الأول.'})");
                    return;
                }
                js("window.__upd && window.__upd({start:true})");
                Updater.start(MainActivity.this, link, new Updater.Cb() {
                    @Override public void progress(int pct, long done, long total) {
                        js("window.__upd && window.__upd({pct:" + pct + ",done:" + done + ",total:" + total + "})");
                    }
                    @Override public void done(boolean ok, String msg) {
                        js("window.__upd && window.__upd({ok:" + ok + ",msg:" + jsStr(msg) + "})");
                    }
                });
            }});
        }

        @JavascriptInterface
        public boolean canInstallApps() { return Updater.canInstall(MainActivity.this); }

        /** الصفحة بتبعث التنبيهات المفعّلة (أذكار/يومي/ورد) ومواعيدها، وإحنا بنجدولها في أندرويد */
        @JavascriptInterface
        public void setReminders(String json) {
            Reminders.save(MainActivity.this, json);
            Reminders.scheduleAll(MainActivity.this);
        }

        @JavascriptInterface
        public void setSchedule(String json) {
            Schedule.save(MainActivity.this, json);
            Scheduler.scheduleAll(MainActivity.this);
            Notifier.updateNextPrayer(MainActivity.this);
        }

        @JavascriptInterface
        public void setAdhanVolume(float v) {
            Schedule.setVolume(MainActivity.this, v);
        }

        @JavascriptInterface
        public float getAdhanVolume() { return Schedule.volume(MainActivity.this); }

        @JavascriptInterface
        public void setPlayOnSilent(boolean v) {
            Schedule.setPlayOnSilent(MainActivity.this, v);
        }

        @JavascriptInterface
        public boolean getPlayOnSilent() { return Schedule.playOnSilent(MainActivity.this); }

        @JavascriptInterface
        public void setNextNotification(boolean v) {
            Schedule.setNextNotification(MainActivity.this, v);
            Notifier.updateNextPrayer(MainActivity.this);
        }

        @JavascriptInterface
        public boolean getNextNotification() { return Schedule.nextNotification(MainActivity.this); }

        /** بيرجّع true لو قائمة المشاركة اتفتحت فعلاً، عشان الصفحة تعرف تعمل بديل لو فشلت */
        @JavascriptInterface
        public boolean share(String text, String url) {
            String body = (text == null ? "" : text) + "\n" + (url == null ? "" : url);
            try {
                Intent i = new Intent(Intent.ACTION_SEND);
                i.setType("text/plain");
                i.putExtra(Intent.EXTRA_TEXT, body);
                Intent chooser = Intent.createChooser(i, "مشاركة");
                chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(chooser);
                return true;
            } catch (Exception e) {
                return false;
            }
        }

        @JavascriptInterface
        public void copy(String text) {
            if (text == null) return;
            runOnUiThread(() -> {
                try {
                    android.content.ClipboardManager cm =
                            (android.content.ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                    if (cm != null) {
                        cm.setPrimaryClip(android.content.ClipData.newPlainText("الاستغفار نجاة", text));
                        Toast.makeText(MainActivity.this, "الرابط اتنسخ ✓", Toast.LENGTH_SHORT).show();
                    } else {
                        Toast.makeText(MainActivity.this, text, Toast.LENGTH_LONG).show();
                    }
                } catch (Exception e) {
                    Toast.makeText(MainActivity.this, text, Toast.LENGTH_LONG).show();
                }
            });
        }

        @JavascriptInterface
        public void stopAdhan() {
            Intent svc = new Intent(MainActivity.this, AdhanService.class);
            svc.setAction("stop");
            startService(svc);
        }

        @JavascriptInterface
        public void checkUpdate(boolean manual) {
            runOnUiThread(() -> UpdateChecker.check(MainActivity.this, manual));
        }

        @JavascriptInterface
        public int appVersionCode() { return UpdateChecker.currentCode(MainActivity.this); }

        @JavascriptInterface
        public void downloadUpdate() {
            runOnUiThread(() -> UpdateChecker.startInApp(MainActivity.this, UpdateChecker.APK_URL));
        }

        /** نسخة المراجعة ولا نسخة الناس؟ الصفحة بتختار ملف النسخ على أساسها */
        @JavascriptInterface
        public boolean isReview() { return UpdateChecker.isReview(); }

        /** صف «مراجعة التحديث» بينادي الدالة دي بالرابط اللي في version.json */
        @JavascriptInterface
        public void openUpdatePage(String url) {
            /* نفس المسار الجديد: تنزيل وتثبيت جوه التطبيق. المتصفح آخر حل بس. */
            runOnUiThread(() -> UpdateChecker.startInApp(MainActivity.this, url));
        }

        @JavascriptInterface
        public String appVersion() {
            try { return getPackageManager().getPackageInfo(getPackageName(), 0).versionName; }
            catch (Exception e) { return ""; }
        }

        @JavascriptInterface
        public void askPermissions() {
            runOnUiThread(() -> {
                askNotifications();
                askExactAlarm();
                askBattery();
            });
        }

        @JavascriptInterface
        public void toast(String msg) {
            runOnUiThread(() -> Toast.makeText(MainActivity.this, msg, Toast.LENGTH_SHORT).show());
        }

        @JavascriptInterface
        public boolean isNative() { return true; }

        @JavascriptInterface
        public void testAdhan() {
            Intent svc = new Intent(MainActivity.this, AdhanService.class);
            svc.putExtra("label", "تجربة");
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(svc);
            else startService(svc);
        }

        /** الصفحة بتطلب إضافة ودجت الصلاة الجاية للشاشة الرئيسية */
        @JavascriptInterface
        public boolean addWidget() { return PrayerWidget.requestPin(MainActivity.this); }

        @JavascriptInterface
        public String nextAlarm() {
            return Scheduler.nextAlarmJson(MainActivity.this);
        }
    }
}
