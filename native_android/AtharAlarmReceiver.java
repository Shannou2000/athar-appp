package com.athar.prayerapp;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.os.Build;
import android.os.PowerManager;
import androidx.core.app.NotificationCompat;

public class AtharAlarmReceiver extends BroadcastReceiver {
    public static final String ACTION_MUTE = "com.athar.prayerapp.ACTION_MUTE_ADHAN";
    public static final String ADHAN_CHANNEL = "athar_adhan_heads_up";
    public static MediaPlayer activePlayer;

    @Override
    public void onReceive(Context context, Intent intent) {
        if (ACTION_MUTE.equals(intent.getAction())) {
            stopAdhan();
            NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) nm.cancel(2001);
            return;
        }

        String prayerName = intent.getStringExtra("prayerName");
        String city = intent.getStringExtra("city");
        boolean isEn = intent.getBooleanExtra("isEn", false);
        if (prayerName == null) prayerName = isEn ? "Prayer" : "الصلاة";
        if (city == null) city = "";

        PowerManager pm = (PowerManager) context.getSystemService(Context.POWER_SERVICE);
        if (pm != null) {
            PowerManager.WakeLock wl = pm.newWakeLock(PowerManager.SCREEN_BRIGHT_WAKE_LOCK | PowerManager.ACQUIRE_CAUSES_WAKEUP, "Athar:AdhanWake");
            wl.acquire(10000);
        }

        playBundledAdhan(context);

        NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel ch = new NotificationChannel(ADHAN_CHANNEL, "تنبيه الأذان", NotificationManager.IMPORTANCE_HIGH);
            ch.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
            ch.enableVibration(true);
            ch.setSound(null, null); // MediaPlayer plays bundled Adhan cleanly so Mute button stops it instantly
            nm.createNotificationChannel(ch);
        }

        Intent openIntent = new Intent(context, MainActivity.class);
        openIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent fullPi = PendingIntent.getActivity(context, 10, openIntent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Intent muteIntent = new Intent(context, AtharAlarmReceiver.class);
        muteIntent.setAction(ACTION_MUTE);
        PendingIntent mutePi = PendingIntent.getBroadcast(context, 11, muteIntent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        int iconRes = context.getResources().getIdentifier("ic_stat_athar", "drawable", context.getPackageName());
        if (iconRes == 0) iconRes = android.R.drawable.ic_lock_idle_alarm;

        String title = isEn ? ("Athar • " + prayerName + " Adhan") : ("أثر • حان الآن موعد أذان " + prayerName);
        String muteTxt = isEn ? "Mute Adhan" : "كتم الأذان";

        Notification notif = new NotificationCompat.Builder(context, ADHAN_CHANNEL)
            .setSmallIcon(iconRes)
            .setColor(Color.parseColor("#059669"))
            .setContentTitle(title)
            .setContentText(city)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setAutoCancel(true)
            .setContentIntent(fullPi)
            .setFullScreenIntent(fullPi, true)
            .addAction(0, muteTxt, mutePi)
            .build();

        if (nm != null) nm.notify(2001, notif);
    }

    private void playBundledAdhan(Context context) {
        try {
            stopAdhan();
            int rawId = context.getResources().getIdentifier("adhan", "raw", context.getPackageName());
            if (rawId == 0) return;
            activePlayer = MediaPlayer.create(context, rawId);
            if (activePlayer != null) {
                activePlayer.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build());
                activePlayer.setOnCompletionListener(mp -> stopAdhan());
                activePlayer.start();
            }
        } catch (Exception ignored) {}
    }

    public static void stopAdhan() {
        try {
            if (activePlayer != null) {
                if (activePlayer.isPlaying()) activePlayer.stop();
                activePlayer.release();
                activePlayer = null;
            }
        } catch (Exception ignored) {}
    }
}
