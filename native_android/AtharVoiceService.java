package com.athar.prayerapp;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import androidx.core.app.NotificationCompat;
import java.util.ArrayList;

public class AtharVoiceService extends Service {
    public static final String CHANNEL_ID = "athar_voice_channel";
    public static final int NOTIF_ID = 2026;
    private Handler handler;
    private SpeechRecognizer recognizer;
    private boolean running = false;
    private boolean awaitingCommand = false;
    private PowerManager.WakeLock wakeLock;

    @Override
    public void onCreate() {
        super.onCreate();
        handler = new Handler(Looper.getMainLooper());
        createChannel();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        SharedPreferences p = getSharedPreferences("athar_prefs", MODE_PRIVATE);
        if (!p.getBoolean("bgVoiceWakeEnabled", false)) {
            stopSelf();
            return START_NOT_STICKY;
        }
        boolean isEn = "en".equals(p.getString("lang", "ar"));
        startForeground(NOTIF_ID, buildNotification(isEn));
        if (!running) {
            running = true;
            try {
                PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
                if (pm != null && (wakeLock == null || !wakeLock.isHeld())) {
                    wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Athar::VoiceWake");
                    wakeLock.acquire(12 * 60 * 60 * 1000L);
                }
            } catch (Exception ignored) {}
            handler.postDelayed(this::startListening, 300);
        }
        return START_STICKY;
    }

    private void startListening() {
        if (!running) return;
        SharedPreferences p = getSharedPreferences("athar_prefs", MODE_PRIVATE);
        if (!p.getBoolean("bgVoiceWakeEnabled", false)) {
            stopSelf();
            return;
        }
        boolean isEn = "en".equals(p.getString("lang", "ar"));
        try {
            if (recognizer != null) {
                recognizer.destroy();
            }
            if (!SpeechRecognizer.isRecognitionAvailable(this)) return;
            recognizer = SpeechRecognizer.createSpeechRecognizer(this);
            recognizer.setRecognitionListener(new RecognitionListener() {
                @Override public void onReadyForSpeech(Bundle params) {}
                @Override public void onBeginningOfSpeech() {}
                @Override public void onRmsChanged(float rmsdB) {}
                @Override public void onBufferReceived(byte[] buffer) {}
                @Override public void onEndOfSpeech() {}
                @Override public void onPartialResults(Bundle partialResults) {}
                @Override public void onEvent(int eventType, Bundle params) {}

                @Override
                public void onError(int error) {
                    if (running) handler.postDelayed(AtharVoiceService.this::startListening, 700);
                }

                @Override
                public void onResults(Bundle results) {
                    ArrayList<String> list = results != null ? results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION) : null;
                    if (list != null && !list.isEmpty()) {
                        handleSpokenText(list.get(0));
                    }
                    if (running) handler.postDelayed(AtharVoiceService.this::startListening, 450);
                }
            });
            Intent recIntent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            recIntent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
            recIntent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, isEn ? "en-US" : "ar-SA");
            recIntent.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1);
            recognizer.startListening(recIntent);
        } catch (Exception e) {
            if (running) handler.postDelayed(this::startListening, 1500);
        }
    }

    private void handleSpokenText(String raw) {
        if (raw == null) return;
        String text = raw.trim();
        String lower = text.toLowerCase();
        boolean hasWake = lower.contains("أثر") || lower.contains("اثر") || lower.contains("athar");

        if (awaitingCommand) {
            awaitingCommand = false;
            String cmd = text.replace("يا أثر", "").replace("أثر", "").replace("اثر", "").replaceAll("(?i)athar", "").trim();
            if (!cmd.isEmpty()) launchWithCommand(cmd);
            return;
        }

        if (hasWake) {
            String cmd = text.replace("يا أثر", "").replace("أثر", "").replace("اثر", "").replaceAll("(?i)athar", "").trim();
            if (cmd.length() >= 3) {
                launchWithCommand(cmd);
            } else {
                awaitingCommand = true;
                try {
                    ToneGenerator tg = new ToneGenerator(AudioManager.STREAM_NOTIFICATION, 75);
                    tg.startTone(ToneGenerator.TONE_PROP_BEEP, 180);
                } catch (Exception ignored) {}
            }
        }
    }

    private void launchWithCommand(String cmd) {
        try {
            PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
            if (pm != null) {
                PowerManager.WakeLock wl = pm.newWakeLock(PowerManager.FULL_WAKE_LOCK | PowerManager.ACQUIRE_CAUSES_WAKEUP | PowerManager.ON_AFTER_RELEASE, "Athar::VoiceLaunch");
                wl.acquire(5000);
            }
        } catch (Exception ignored) {}
        Intent launch = new Intent(this, MainActivity.class);
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        launch.putExtra("athar_voice_cmd", cmd);
        startActivity(launch);
    }

    private Notification buildNotification(boolean isEn) {
        Intent openIntent = new Intent(this, MainActivity.class);
        PendingIntent pi = PendingIntent.getActivity(this, 0, openIntent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        return new NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_athar)
                .setContentTitle(isEn ? "Athar Voice Assistant" : "مساعد أثر الصوتي")
                .setContentText(isEn ? "Listening for \"Athar\" in background" : "يستمع في الخلفية لكلمة «أثر»")
                .setOngoing(true)
                .setSilent(true)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setContentIntent(pi)
                .build();
    }

    private void createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel ch = new NotificationChannel(CHANNEL_ID, "Athar Voice Assistant", NotificationManager.IMPORTANCE_LOW);
            ch.setShowBadge(false);
            NotificationManager nm = getSystemService(NotificationManager.class);
            if (nm != null) nm.createNotificationChannel(ch);
        }
    }

    @Override
    public void onDestroy() {
        running = false;
        if (handler != null) handler.removeCallbacksAndMessages(null);
        if (recognizer != null) { try { recognizer.destroy(); } catch (Exception ignored) {} }
        if (wakeLock != null && wakeLock.isHeld()) { try { wakeLock.release(); } catch (Exception ignored) {} }
        super.onDestroy();
    }

    @Override
    public void onTaskRemoved(Intent rootIntent) {
        SharedPreferences p = getSharedPreferences("athar_prefs", MODE_PRIVATE);
        if (p.getBoolean("bgVoiceWakeEnabled", false)) {
            Intent restart = new Intent(getApplicationContext(), AtharVoiceService.class);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                getApplicationContext().startForegroundService(restart);
            } else {
                getApplicationContext().startService(restart);
            }
        }
        super.onTaskRemoved(rootIntent);
    }

    @Override
    public IBinder onBind(Intent intent) { return null; }
}
