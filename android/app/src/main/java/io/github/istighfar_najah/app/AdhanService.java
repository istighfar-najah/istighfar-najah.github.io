package io.github.istighfar_najah.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.app.NotificationManager;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.content.BroadcastReceiver;
import android.content.ContentResolver;
import android.content.Context;
import android.content.IntentFilter;
import android.database.ContentObserver;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.provider.Settings;

/** خدمة أمامية بتشغّل الأذان بصوت عالي (ستريم المنبّه) وبتقفل لوحدها لما يخلص */
public class AdhanService extends Service {

    private MediaPlayer player;
    private static final String CHANNEL = "adhan";

    /** بتقول للأكتيفيتي إن فيه أذان شغال دلوقتي (عشان زرار خفض الصوت) */
    public static volatile boolean playing = false;

    private ContentObserver volObserver;
    private BroadcastReceiver volReceiver;
    private int startVolume = -1;
    private long lastSelfChange = 0L;

    @Override
    /** يمنع الأذان مرتين: نفس الصلاة في أقل من ١٢٠ ثانية تتجاهل */
    private static String lastLabel = null;
    private static long lastAt = 0L;

    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && "stop".equals(intent.getAction())) { stopSelf(); return START_NOT_STICKY; }
        String dupLabel = intent != null ? intent.getStringExtra("label") : null;
        long nowMs = System.currentTimeMillis();
        if (dupLabel != null && dupLabel.equals(lastLabel) && (nowMs - lastAt) < 120000L) {
            stopSelf();
            return START_NOT_STICKY;
        }
        lastLabel = dupLabel;
        lastAt = nowMs;
        String label = intent != null ? intent.getStringExtra("label") : null;
        if (label == null) label = "الصلاة";
        createChannel();
        startForeground(42, buildNotification(label));

        if (shouldStaySilent()) {
            postSilentNotice(label);
            stopSelf();
            return START_NOT_STICKY;
        }
        int res = pickRaw();
        if (res == 0) { stopSelf(); return START_NOT_STICKY; }
        try {
            player = MediaPlayer.create(this, res);
            if (player != null) {
                player.setAudioAttributes(new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build());
                player.setOnCompletionListener(mp -> stopSelf());
                float vol = Schedule.volume(this);
                player.setVolume(vol, vol);
                player.start();
                playing = true;
                watchVolume();
            } else {
                stopSelf();
            }
        } catch (Exception e) {
            stopSelf();
        }
        return START_NOT_STICKY;
    }

    /**
     * الأذان بيتشغّل على ستريم المنبّه (USAGE_ALARM)، فمفتاح الصوت بيتحكم في STREAM_ALARM.
     * بنراقب الستريم ده، وأول ما ينزل عن مستواه وقت بدء التشغيل بنقفل الأذان.
     * لو كان على الصفر أصلاً مفيش تغيير يحصل، وساعتها زرار الإيقاف في الإشعار هو البديل.
     */
    private void watchVolume() {
        AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
        if (am == null) return;
        try { startVolume = am.getStreamVolume(AudioManager.STREAM_ALARM); } catch (Exception e) { startVolume = -1; }
        if (startVolume <= 0) return;
        try {
            volObserver = new ContentObserver(new Handler(Looper.getMainLooper())) {
                @Override public void onChange(boolean selfChange) { checkVolume(); }
            };
            ContentResolver cr = getContentResolver();
            cr.registerContentObserver(Settings.System.CONTENT_URI, true, volObserver);
        } catch (Exception ignored) {}
        try {
            volReceiver = new BroadcastReceiver() {
                @Override public void onReceive(Context ctx, Intent it) {
                    int stream = it.getIntExtra("android.media.EXTRA_VOLUME_STREAM_TYPE", -1);
                    if (stream == AudioManager.STREAM_ALARM) checkVolume();
                }
            };
            IntentFilter f = new IntentFilter("android.media.VOLUME_CHANGED_ACTION");
            if (Build.VERSION.SDK_INT >= 33) registerReceiver(volReceiver, f, Context.RECEIVER_EXPORTED);
            else registerReceiver(volReceiver, f);
        } catch (Exception ignored) {}
    }

    private void checkVolume() {
        if (System.currentTimeMillis() - lastSelfChange < 700) return;   /* تغيير جاي من عندنا */
        AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
        if (am == null || startVolume < 0) return;
        try {
            int now = am.getStreamVolume(AudioManager.STREAM_ALARM);
            if (now < startVolume) {
                lastSelfChange = System.currentTimeMillis();
                stopSelf();
            }
        } catch (Exception ignored) {}
    }

    private void unwatchVolume() {
        try { if (volObserver != null) getContentResolver().unregisterContentObserver(volObserver); } catch (Exception ignored) {}
        volObserver = null;
        try { if (volReceiver != null) unregisterReceiver(volReceiver); } catch (Exception ignored) {}
        volReceiver = null;
    }

    /** لو الموبايل صامت أو في وضع عدم الإزعاج، والاختيار إننا نحترم ده، يبقى إشعار بس */
    private boolean shouldStaySilent() {
        try {
            if (Schedule.playOnSilent(this)) return false;
            AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
            boolean ringerSilent = am != null && am.getRingerMode() != AudioManager.RINGER_MODE_NORMAL;
            boolean dnd = false;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
                dnd = nm != null && nm.getCurrentInterruptionFilter() != NotificationManager.INTERRUPTION_FILTER_ALL;
            }
            return ringerSilent || dnd;
        } catch (Exception e) { return false; }
    }

    private void postSilentNotice(String label) {
        try {
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            Notification.Builder b = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                    ? new Notification.Builder(this, CHANNEL) : new Notification.Builder(this);
            b.setContentTitle("حان وقت صلاة " + label)
                    .setContentText("الموبايل صامت، والأذان مش هيشتغل حسب اختيارك.")
                    .setSmallIcon(R.mipmap.ic_launcher)
                    .setAutoCancel(true);
            if (nm != null) nm.notify(43, b.build());
        } catch (Exception ignored) {}
    }

    private int pickRaw() {
        String mode = Schedule.mode(this);
        String rec = Schedule.reciter(this);
        if ("mn".equals(rec)) {
            return "short".equals(mode) ? R.raw.adhan_mn_short : R.raw.adhan_mn_full;
        }
        return "short".equals(mode) ? R.raw.adhan_tb_short : R.raw.adhan_tb_full;
    }

    private void createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationManager nm = getSystemService(NotificationManager.class);
            if (nm != null && nm.getNotificationChannel(CHANNEL) == null) {
                NotificationChannel ch = new NotificationChannel(CHANNEL, "الأذان", NotificationManager.IMPORTANCE_HIGH);
                ch.setSound(null, null);
                ch.enableVibration(false);
                nm.createNotificationChannel(ch);
            }
        }
    }

    private Notification buildNotification(String label) {
        Intent open = new Intent(this, MainActivity.class);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) flags |= PendingIntent.FLAG_IMMUTABLE;
        PendingIntent pi = PendingIntent.getActivity(this, 1, open, flags);

        Intent stop = new Intent(this, AdhanService.class);
        stop.setAction("stop");
        PendingIntent sp = PendingIntent.getService(this, 2, stop, flags);

        Notification.Builder b = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? new Notification.Builder(this, CHANNEL)
                : new Notification.Builder(this);
        b.setContentTitle("أذان " + label)
                .setContentText("الاستغفار نجاة")
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentIntent(pi)
                .setOngoing(true)
                .addAction(new Notification.Action.Builder(null, "إيقاف الأذان", sp).build());
        return b.build();
    }

    @Override
    public void onDestroy() {
        playing = false;
        unwatchVolume();
        if (player != null) {
            try { if (player.isPlaying()) player.stop(); } catch (Exception ignored) {}
            player.release();
            player = null;
        }
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) { return null; }
}
