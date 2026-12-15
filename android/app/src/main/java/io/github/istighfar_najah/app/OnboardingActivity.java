package io.github.istighfar_najah.app;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.AlarmManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.PowerManager;
import android.provider.Settings;
import android.webkit.JavascriptInterface;
import android.webkit.WebSettings;
import android.webkit.WebView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

/** شاشة أول تشغيل: ثلاث خطوات، كل واحدة بزر واحد، وبتتخطى اللي متسمح بيه خلاص */
public class OnboardingActivity extends AppCompatActivity {

    private WebView web;

    @SuppressLint("SetJavaScriptEnabled")
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (getSharedPreferences("najah_native", MODE_PRIVATE).getBoolean("onboarded", false)) {
            startActivity(new Intent(this, MainActivity.class));
            finish();
            return;
        }
        web = new WebView(this);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setAllowFileAccess(true);
        web.addJavascriptInterface(new Bridge(), "NajahOnboarding");
        setContentView(web);
        web.loadUrl("file:///android_asset/onboarding.html");
    }

    private boolean granted(String kind) {
        if ("notifications".equals(kind)) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true;
            return ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED;
        }
        if ("alarm".equals(kind)) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true;
            AlarmManager am = (AlarmManager) getSystemService(Context.ALARM_SERVICE);
            return am != null && am.canScheduleExactAlarms();
        }
        if ("battery".equals(kind)) {
            PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
            return pm != null && pm.isIgnoringBatteryOptimizations(getPackageName());
        }
        return true;
    }

    private class Bridge {
        @JavascriptInterface
        public boolean isGranted(String kind) { return granted(kind); }

        @JavascriptInterface
        public void request(String kind) {
            runOnUiThread(() -> {
                try {
                    if ("notifications".equals(kind) && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        ActivityCompat.requestPermissions(OnboardingActivity.this,
                                new String[]{Manifest.permission.POST_NOTIFICATIONS}, 11);
                    } else if ("alarm".equals(kind) && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        startActivity(new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                                Uri.parse("package:" + getPackageName())));
                    } else if ("battery".equals(kind)) {
                        startActivity(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                                Uri.parse("package:" + getPackageName())));
                    }
                } catch (Exception ignored) {}
            });
        }

        @JavascriptInterface
        public void done() {
            getSharedPreferences("najah_native", MODE_PRIVATE).edit().putBoolean("onboarded", true).apply();
            runOnUiThread(() -> {
                startActivity(new Intent(OnboardingActivity.this, MainActivity.class));
                finish();
            });
        }
    }
}
