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
import android.os.Build;
import android.os.IBinder;

/** خدمة أمامية بتشغّل الأذان بصوت عالي (ستريم المنبّه) وبتقفل لوحدها لما يخلص */
public class AdhanService extends Service {

    private MediaPlayer player;
    private static final String CHANNEL = "adhan";

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && "stop".equals(intent.getAction())) { stopSelf(); return START_NOT_STICKY; }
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
            } else {
                stopSelf();
            }
        } catch (Exception e) {
            stopSelf();
        }
        return START_NOT_STICKY;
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
