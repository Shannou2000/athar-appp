package com.athar.prayerapp;

import android.Manifest;
import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;
import org.json.JSONObject;
import java.util.Calendar;

@CapacitorPlugin(name = "AtharNative")
public class AtharNativePlugin extends Plugin {
    @PluginMethod
    public void syncState(PluginCall call) {
        Context ctx = getContext();
        SharedPreferences.Editor ed = ctx.getSharedPreferences("athar_prefs", Context.MODE_PRIVATE).edit();
        ed.putString("city", call.getString("city", "المدينة المنورة"));
        ed.putString("hijri", call.getString("hijri", ""));
        ed.putString("lang", call.getString("lang", "ar"));
        boolean persistent = Boolean.TRUE.equals(call.getBoolean("persistentNotif", false));
        boolean bgVoice = Boolean.TRUE.equals(call.getBoolean("bgVoiceWakeEnabled", false));
        ed.putBoolean("persistentNotif", persistent);
        ed.putBoolean("bgVoiceWakeEnabled", bgVoice);
        ed.putBoolean("qiyamEnabled", Boolean.TRUE.equals(call.getBoolean("qiyamEnabled", false)));
        ed.putInt("qiyamMin", call.getInt("qiyamMin", -1));
        ed.putInt("fajr", call.getInt("fajr", 334));
        ed.putInt("dhuhr", call.getInt("dhuhr", 736));
        ed.putInt("asr", call.getInt("asr", 915));
        ed.putInt("maghrib", call.getInt("maghrib", 1055));
        ed.putInt("isha", call.getInt("isha", 1145));
        ed.putString("alarmsJson", call.getString("alarmsJson", "{}"));
        ed.apply();

        Intent svc = new Intent(ctx, AtharPrayerService.class);
        if (persistent) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                ctx.startForegroundService(svc);
            } else {
                ctx.startService(svc);
            }
        } else {
            ctx.stopService(svc);
        }

        Intent voiceSvc = new Intent(ctx, AtharVoiceService.class);
        if (bgVoice) {
            if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                if (getActivity() != null) {
                    ActivityCompat.requestPermissions(getActivity(), new String[]{Manifest.permission.RECORD_AUDIO}, 4401);
                }
            } else {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    ctx.startForegroundService(voiceSvc);
                } else {
                    ctx.startService(voiceSvc);
                }
            }
        } else {
            ctx.stopService(voiceSvc);
        }

        scheduleAllAlarms(ctx);
        call.resolve();
    }

    public static void scheduleAllAlarms(Context ctx) {
        SharedPreferences p = ctx.getSharedPreferences("athar_prefs", Context.MODE_PRIVATE);
        AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        boolean isEn = "en".equals(p.getString("lang", "ar"));
        String city = p.getString("city", "");
        JSONObject alarms = new JSONObject();
        try { alarms = new JSONObject(p.getString("alarmsJson", "{}")); } catch (Exception ignored) {}

        String[] keys = new String[] {"fajr", "dhuhr", "asr", "maghrib", "isha"};
        String[] namesAr = new String[] {"الفجر", "الظهر", "العصر", "المغرب", "العشاء"};
        String[] namesEn = new String[] {"Fajr", "Dhuhr", "Asr", "Maghrib", "Isha"};

        long now = System.currentTimeMillis();
        for (int i = 0; i < 5; i++) {
            int reqCode = 3100 + i;
            Intent intent = new Intent(ctx, AtharAlarmReceiver.class);
            intent.putExtra("prayerName", isEn ? namesEn[i] : namesAr[i]);
            intent.putExtra("city", city);
            intent.putExtra("isEn", isEn);
            PendingIntent pi = PendingIntent.getBroadcast(ctx, reqCode, intent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            if (!alarms.optBoolean(keys[i], true)) {
                am.cancel(pi);
                continue;
            }
            int totalMin = p.getInt(keys[i], 0);
            Calendar c = Calendar.getInstance();
            c.set(Calendar.HOUR_OF_DAY, (totalMin / 60) % 24);
            c.set(Calendar.MINUTE, totalMin % 60);
            c.set(Calendar.SECOND, 0);
            c.set(Calendar.MILLISECOND, 0);
            if (c.getTimeInMillis() <= now) c.add(Calendar.DAY_OF_YEAR, 1);

            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, c.getTimeInMillis(), pi);
                } else {
                    am.setExact(AlarmManager.RTC_WAKEUP, c.getTimeInMillis(), pi);
                }
            } catch (Exception ignored) {}
        }
    }
}
