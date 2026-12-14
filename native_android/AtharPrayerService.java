package com.athar.prayerapp;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import androidx.core.app.NotificationCompat;
import java.util.Calendar;
import java.util.Locale;

public class AtharPrayerService extends Service {
    public static final String CHANNEL_ID = "athar_live_prayer_channel";
    public static final int NOTIF_ID = 1001;
    private Handler handler;
    private Runnable ticker;

    @Override
    public void onCreate() {
        super.onCreate();
        createChannel();
        handler = new Handler(Looper.getMainLooper());
        ticker = new Runnable() {
            @Override
            public void run() {
                updateNotification();
                handler.postDelayed(this, 1000);
            }
        };
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        SharedPreferences prefs = getSharedPreferences("athar_prefs", MODE_PRIVATE);
        if (!prefs.getBoolean("persistentNotif", true)) {
            stopSelf();
            return START_NOT_STICKY;
        }
        startForeground(NOTIF_ID, buildNotification());
        handler.removeCallbacks(ticker);
        handler.post(ticker);
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        if (handler != null && ticker != null) handler.removeCallbacks(ticker);
        super.onDestroy();
    }

    @Override
    public void onTaskRemoved(Intent rootIntent) {
        SharedPreferences prefs = getSharedPreferences("athar_prefs", MODE_PRIVATE);
        if (prefs.getBoolean("persistentNotif", true)) {
            try {
                Intent restart = new Intent(getApplicationContext(), AtharBootReceiver.class);
                PendingIntent pi = PendingIntent.getBroadcast(getApplicationContext(), 9901, restart, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
                AlarmManager am = (AlarmManager) getSystemService(Context.ALARM_SERVICE);
                if (am != null) {
                    long triggerAt = System.currentTimeMillis() + 250;
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                        am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi);
                    } else {
                        am.setExact(AlarmManager.RTC_WAKEUP, triggerAt, pi);
                    }
                }
            } catch (Exception ignored) {}
        }
        super.onTaskRemoved(rootIntent);
    }

    @Override
    public IBinder onBind(Intent intent) { return null; }

    private void createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel ch = new NotificationChannel(CHANNEL_ID, "مواقيت الصلاة الثابت", NotificationManager.IMPORTANCE_LOW);
            ch.setShowBadge(false);
            ch.setSound(null, null);
            ch.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
            NotificationManager nm = getSystemService(NotificationManager.class);
            if (nm != null) nm.createNotificationChannel(ch);
        }
    }

    private void updateNotification() {
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null) nm.notify(NOTIF_ID, buildNotification());
    }

    private String fmtMin(int totalMin, boolean isEn, boolean is24) {
        int h24 = (totalMin / 60) % 24;
        int m = totalMin % 60;
        if (is24) return String.format(Locale.US, "%02d:%02d", h24, m);
        int h12 = h24 % 12 == 0 ? 12 : h24 % 12;
        String suf = isEn ? (h24 >= 12 ? "PM" : "AM") : (h24 >= 12 ? "م" : "ص");
        return String.format(Locale.US, "%02d:%02d %s", h12, m, suf);
    }

    private String fmtHMS(int sec) {
        int h = sec / 3600;
        int m = (sec % 3600) / 60;
        int s = sec % 60;
        return String.format(Locale.US, "%02d:%02d:%02d", h, m, s);
    }

    private Notification buildNotification() {
        SharedPreferences p = getSharedPreferences("athar_prefs", MODE_PRIVATE);
        String city = p.getString("city", "المدينة المنورة");
        String hijri = p.getString("hijri", "");
        boolean isEn = "en".equals(p.getString("lang", "ar"));
        boolean is24 = "24".equals(p.getString("timeFormat", "12"));

        int[] mins = new int[] {
            p.getInt("fajr", 334),
            p.getInt("dhuhr", 736),
            p.getInt("asr", 915),
            p.getInt("maghrib", 1055),
            p.getInt("isha", 1145)
        };
        String[] namesAr = new String[] {"الفجر", "الظهر", "العصر", "المغرب", "العشاء"};
        String[] namesEn = new String[] {"Fajr", "Dhuhr", "Asr", "Maghrib", "Isha"};

        Calendar cal = Calendar.getInstance();
        int nowSec = cal.get(Calendar.HOUR_OF_DAY) * 3600 + cal.get(Calendar.MINUTE) * 60 + cal.get(Calendar.SECOND);

        int nextIdx = -1;
        for (int i = 0; i < 5; i++) {
            if (mins[i] * 60 > nowSec) { nextIdx = i; break; }
        }
        int prevIdx;
        int nextSec;
        int prevSec;
        if (nextIdx == -1) {
            nextIdx = 0; prevIdx = 4;
            nextSec = (mins[0] + 1440) * 60;
            prevSec = mins[4] * 60;
        } else if (nextIdx == 0) {
            prevIdx = 4;
            nextSec = mins[0] * 60;
            prevSec = (mins[4] - 1440) * 60;
        } else {
            prevIdx = nextIdx - 1;
            nextSec = mins[nextIdx] * 60;
            prevSec = mins[prevIdx] * 60;
        }

        int remSec = Math.max(0, nextSec - nowSec);
        int elapsedSec = Math.max(0, nowSec - prevSec);

        String title = hijri.isEmpty() ? city : (city + "  |  " + hijri);
        String nextName = isEn ? namesEn[nextIdx] : namesAr[nextIdx];
        String nextTime = fmtMin(mins[nextIdx], isEn, is24);
        String remStr = "- " + fmtHMS(remSec);
        String prefix = nextName + ", " + nextTime + "   ";
        String fullLine = prefix + remStr;

        if (elapsedSec <= 1800) {
            String prevName = isEn ? namesEn[prevIdx] : namesAr[prevIdx];
            fullLine += "   |   " + prevName + " +" + fmtHMS(elapsedSec);
        }

        SpannableString spannable = new SpannableString(fullLine);
        if (remSec <= 900) {
            spannable.setSpan(new ForegroundColorSpan(Color.parseColor("#EF4444")), prefix.length(), prefix.length() + remStr.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        } else {
            spannable.setSpan(new ForegroundColorSpan(Color.parseColor("#10B981")), prefix.length(), prefix.length() + remStr.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }

        Intent openIntent = new Intent(this, MainActivity.class);
        openIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pi = PendingIntent.getActivity(this, 0, openIntent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        int iconRes = getResources().getIdentifier("ic_stat_athar", "drawable", getPackageName());
        if (iconRes == 0) iconRes = android.R.drawable.ic_lock_idle_alarm;

        Intent voiceIntent = new Intent(this, AtharVoiceActivity.class);
        voiceIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        PendingIntent voicePi = PendingIntent.getActivity(this, 77, voiceIntent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        return new NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(iconRes)
            .setColor(Color.parseColor("#059669"))
            .setContentTitle(title)
            .setContentText(spannable)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(pi)
            .addAction(android.R.drawable.ic_btn_speak_now, isEn ? "Athar Voice" : "مساعد أثر", voicePi)
            .build();
    }
}
