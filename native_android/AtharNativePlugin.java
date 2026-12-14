package com.athar.prayerapp;

import android.app.Activity;
import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.speech.RecognizerIntent;
import androidx.activity.result.ActivityResult;
import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.ActivityCallback;
import com.getcapacitor.annotation.CapacitorPlugin;
import org.json.JSONObject;
import java.util.ArrayList;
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
        ed.putString("timeFormat", call.getString("timeFormat", "12"));
        boolean persistent = Boolean.TRUE.equals(call.getBoolean("persistentNotif", true));
        ed.putBoolean("persistentNotif", persistent);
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

        scheduleAllAlarms(ctx);
        call.resolve();
    }

    @PluginMethod
    public void listenOnce(PluginCall call) {
        String lang = call.getString("lang", "ar");
        Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en".equals(lang) ? "en-US" : "ar-SA");
        intent.putExtra(RecognizerIntent.EXTRA_PROMPT, "en".equals(lang) ? "Speak your command..." : "تحدث بأمرك الآن...");
        try {
            startActivityForResult(call, intent, "onSpeechResult");
        } catch (Exception e) {
            call.reject("Speech recognizer unavailable");
        }
    }

    @ActivityCallback
    private void onSpeechResult(PluginCall call, ActivityResult result) {
        if (call == null) return;
        if (result.getResultCode() == Activity.RESULT_OK && result.getData() != null) {
            ArrayList<String> matches = result.getData().getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
            if (matches != null && !matches.isEmpty()) {
                JSObject ret = new JSObject();
                ret.put("text", matches.get(0));
                call.resolve(ret);
                return;
            }
        }
        call.resolve(new JSObject());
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
