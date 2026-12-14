package com.athar.prayerapp;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;

public class AtharBootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        SharedPreferences p = context.getSharedPreferences("athar_prefs", Context.MODE_PRIVATE);
        if (p.getBoolean("persistentNotif", false)) {
            Intent svc = new Intent(context, AtharPrayerService.class);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(svc);
            } else {
                context.startService(svc);
            }
        }
        if (p.getBoolean("bgVoiceWakeEnabled", false)) {
            Intent vsvc = new Intent(context, AtharVoiceService.class);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(vsvc);
            } else {
                context.startService(vsvc);
            }
        }
        AtharNativePlugin.scheduleAllAlarms(context);
    }
}
