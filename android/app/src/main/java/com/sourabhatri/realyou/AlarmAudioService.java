package com.sourabhatri.realyou;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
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

import androidx.core.app.NotificationCompat;

public class AlarmAudioService extends Service {
    static final String ACTION_START = "com.sourabhatri.realyou.ALARM_AUDIO_START";
    static final String ACTION_STOP = "com.sourabhatri.realyou.ALARM_AUDIO_STOP";
    static final String CHANNEL = "realyou_alarm_audio_v2";
    private final Handler handler = new Handler(Looper.getMainLooper());
    private MediaPlayer player;
    private ToneGenerator tone;
    private AudioManager audioManager;
    private AudioFocusRequest focusRequest;
    private int notificationId;
    private final Runnable stopTask = this::stopSelf;
    private Runnable toneLoop;
    private final AudioManager.OnAudioFocusChangeListener focusListener = change -> {
        if (change <= AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) stopPlayback();
    };

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent == null || ACTION_STOP.equals(intent.getAction())) {
            stopSelf();
            return START_NOT_STICKY;
        }
        notificationId = intent.getIntExtra("notificationId", 701);
        ensureChannel();
        Notification ongoing = new NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.mipmap.ic_launcher).setContentTitle("RealYou reminder")
            .setContentText(intent.getStringExtra("questionnaireTitle"))
            .setCategory(NotificationCompat.CATEGORY_ALARM).setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC).setOngoing(true).build();
        startForeground(notificationId ^ 0x40000000, ongoing);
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
        try {
            if (ringtoneId != null && "silent".equalsIgnoreCase(ringtoneId)) return;
            if (ringtoneUri != null && (ringtoneUri.startsWith("content://") || ringtoneUri.startsWith("android.resource://"))) {
                player = new MediaPlayer();
                player.setAudioAttributes(attributes);
                player.setDataSource(this, Uri.parse(ringtoneUri));
                player.setLooping(true);
                player.setOnPreparedListener(MediaPlayer::start);
                player.setOnErrorListener((mp, what, extra) -> { stopPlayback(); playFallback(); return true; });
                player.prepareAsync();
            } else {
                playFallback();
            }
        } catch (Exception invalidUri) { stopPlayback(); playFallback(); }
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
        if (player != null) { try { player.stop(); } catch (Exception ignored) {} player.release(); player = null; }
        if (tone != null) { tone.stopTone(); tone.release(); tone = null; }
        if (audioManager != null) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && focusRequest != null) audioManager.abandonAudioFocusRequest(focusRequest);
            else audioManager.abandonAudioFocus(focusListener);
        }
    }

    private void ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationManager manager = getSystemService(NotificationManager.class);
            if (manager != null && manager.getNotificationChannel(CHANNEL) == null) {
                NotificationChannel channel = new NotificationChannel(CHANNEL, "Active RealYou alarms", NotificationManager.IMPORTANCE_HIGH);
                channel.setSound(null, null);
                channel.enableVibration(false);
                manager.createNotificationChannel(channel);
            }
        }
    }

    @Override public void onDestroy() {
        handler.removeCallbacksAndMessages(null); stopPlayback(); super.onDestroy();
    }
    @Override public IBinder onBind(Intent intent) { return null; }
}
