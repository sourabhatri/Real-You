package com.sourabhatri.realyou;

import android.app.Notification;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.media.ToneGenerator;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;

public class AlarmAudioService extends Service {
    static final String ACTION_START = "com.sourabhatri.realyou.ALARM_AUDIO_START";
    static final String ACTION_STOP = "com.sourabhatri.realyou.ALARM_AUDIO_STOP";
    private final Handler handler = new Handler(Looper.getMainLooper());
    private MediaPlayer player;
    private ToneGenerator tone;
    private AudioManager audioManager;
    private AudioFocusRequest focusRequest;
    private int notificationId;
    private PowerManager.WakeLock wakeLock;
    private final Runnable stopTask = this::stopAfterTimeout;
    private Runnable toneLoop;
    private final AudioManager.OnAudioFocusChangeListener focusListener = change -> {
        if (change <= AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
            stopPlaybackAndDetach();
            stopSelf();
        }
    };

    static void requestStop(Context context) {
        Intent stop = new Intent(context, AlarmAudioService.class).setAction(ACTION_STOP);
        try { context.startService(stop); }
        catch (RuntimeException blocked) { context.stopService(stop); }
    }

    static boolean isActive(Context context) {
        return context.getSharedPreferences(AlarmScheduler.PREFS, Context.MODE_PRIVATE)
            .getBoolean("alarm_audio_active", false);
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent == null || ACTION_STOP.equals(intent.getAction())) {
            stopPlaybackAndDetach();
            stopSelf();
            return START_NOT_STICKY;
        }
        notificationId = intent.getIntExtra("notificationId", 701);
        Notification notification = (Notification) intent.getParcelableExtra("alarmNotification");
        if (notification == null) {
            stopSelf();
            return START_NOT_STICKY;
        }
        startForeground(notificationId, notification);
        getSharedPreferences(AlarmScheduler.PREFS, MODE_PRIVATE).edit().putBoolean("alarm_audio_active", true).apply();
        if ("silent".equalsIgnoreCase(intent.getStringExtra("ringtoneId"))) {
            stopPlaybackAndDetach();
            stopSelf();
            return START_NOT_STICKY;
        }
        play(intent.getStringExtra("ringtoneId"), intent.getStringExtra("ringtoneUri"));
        handler.removeCallbacks(stopTask);
        handler.postDelayed(stopTask, 120_000L);
        return START_NOT_STICKY;
    }

    private void play(String ringtoneId, String ringtoneUri) {
        stopPlayback();
        audioManager = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        if (audioManager == null) return;
        AudioAttributes attributes = new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            focusRequest = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                .setAudioAttributes(attributes).setOnAudioFocusChangeListener(focusListener).build();
            if (audioManager.requestAudioFocus(focusRequest) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) return;
        } else if (audioManager.requestAudioFocus(focusListener, AudioManager.STREAM_ALARM,
            AudioManager.AUDIOFOCUS_GAIN_TRANSIENT) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) return;
        acquireWakeLock();
        try {
            if (ringtoneId != null && "silent".equalsIgnoreCase(ringtoneId)) return;
            if (ringtoneUri != null && (ringtoneUri.startsWith("content://") || ringtoneUri.startsWith("android.resource://") || ringtoneUri.startsWith("file://"))) {
                player = new MediaPlayer();
                player.setAudioAttributes(attributes);
                player.setDataSource(this, Uri.parse(ringtoneUri));
                player.setLooping(true);
                player.setOnPreparedListener(MediaPlayer::start);
                player.setOnErrorListener((mp, what, extra) -> { releasePlayer(); playFallback(); return true; });
                player.prepareAsync();
            } else {
                playFallback();
            }
        } catch (Exception invalidUri) { releasePlayer(); playFallback(); }
    }

    private void playFallback() {
        try {
            if (tone == null) tone = new ToneGenerator(AudioManager.STREAM_ALARM, 55);
            tone.startTone(ToneGenerator.TONE_PROP_BEEP2, 900);
            toneLoop = new Runnable() {
                @Override public void run() {
                    if (tone == null) return;
                    tone.startTone(ToneGenerator.TONE_PROP_BEEP2, 900);
                    handler.postDelayed(this, 1_200L);
                }
            };
            handler.postDelayed(toneLoop, 1_200L);
        } catch (Exception ignored) {}
    }

    private void stopPlayback() {
        if (toneLoop != null) handler.removeCallbacks(toneLoop);
        toneLoop = null;
        releasePlayer();
        if (tone != null) { tone.stopTone(); tone.release(); tone = null; }
        if (audioManager != null) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && focusRequest != null) audioManager.abandonAudioFocusRequest(focusRequest);
            else audioManager.abandonAudioFocus(focusListener);
            audioManager = null;
        }
        if (wakeLock != null && wakeLock.isHeld()) wakeLock.release();
        wakeLock = null;
    }

    private void releasePlayer() {
        if (player != null) {
            try { if (player.isPlaying()) player.stop(); } catch (Exception ignored) {}
            try { player.release(); } catch (Exception ignored) {}
            player = null;
        }
    }

    private void acquireWakeLock() {
        try {
            PowerManager power = (PowerManager) getSystemService(POWER_SERVICE);
            if (power != null) {
                wakeLock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "RealYou:AlarmAudio");
                wakeLock.setReferenceCounted(false);
                wakeLock.acquire(120_000L);
            }
        } catch (RuntimeException ignored) { wakeLock = null; }
    }

    private void stopPlaybackAndDetach() {
        handler.removeCallbacksAndMessages(null);
        stopPlayback();
        getSharedPreferences(AlarmScheduler.PREFS, MODE_PRIVATE).edit().putBoolean("alarm_audio_active", false).apply();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) stopForeground(STOP_FOREGROUND_DETACH);
        else stopForeground(false);
    }

    private void stopAfterTimeout() {
        stopPlaybackAndDetach();
        stopSelf();
    }

    @Override public void onTaskRemoved(Intent rootIntent) {
        stopPlaybackAndDetach();
        stopSelf();
        super.onTaskRemoved(rootIntent);
    }

    @Override public void onDestroy() {
        stopPlaybackAndDetach();
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent intent) { return null; }
}
