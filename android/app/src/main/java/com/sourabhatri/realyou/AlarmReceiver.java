package com.sourabhatri.realyou;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.media.AudioAttributes;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;

import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;

import org.json.JSONObject;

public class AlarmReceiver extends BroadcastReceiver {
    static final String CHANNEL_ID = "realyou_reminders_v2";

    @Override
    public void onReceive(Context context, Intent intent) {
        String id = intent.getStringExtra("questionnaireId");
        String title = intent.getStringExtra("questionnaireTitle");
        if (id == null || title == null) return;

        String ringtoneId = intent.getStringExtra("ringtoneId");
        String ringtoneUri = intent.getStringExtra("ringtoneUri");
        String channelId = createChannel(context, ringtoneId, ringtoneUri);
        Intent openApp = new Intent(context, MainActivity.class);
        openApp.setFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent contentIntent = PendingIntent.getActivity(
            context, AlarmScheduler.requestCode(id), openApp,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        Notification notification = new NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("RealYou reminder")
            .setContentText(title)
            .setStyle(new NotificationCompat.BigTextStyle().bigText("It's time to check in: " + title))
            .setContentIntent(contentIntent)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .build();

        try {
            NotificationManagerCompat.from(context).notify(AlarmScheduler.requestCode(id), notification);
        } catch (SecurityException ignored) {
            // Android 13+ can suppress notifications until the user grants permission.
        }

        try {
            String saved = context.getSharedPreferences(AlarmScheduler.PREFS, Context.MODE_PRIVATE)
                .getString(AlarmScheduler.scheduleKey(id), null);
            if (saved != null) {
                JSONObject questionnaire = new JSONObject(saved);
                AlarmScheduler.scheduleQuestionnaire(
                    context, questionnaire, System.currentTimeMillis(),
                    questionnaire.optBoolean("nativeAllowInexactFallback", false)
                );
            }
        } catch (Exception ignored) {}
    }

    private String createChannel(Context context, String ringtoneId, String ringtoneUri) {
        String soundKey = (ringtoneId == null ? "gentle_marimba" : ringtoneId) + "|" + (ringtoneUri == null ? "" : ringtoneUri);
        String channelId = CHANNEL_ID + "_" + Integer.toHexString(soundKey.hashCode());
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return channelId;
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        if (manager == null) return channelId;
        NotificationChannel channel = new NotificationChannel(
            channelId, "RealYou reminders", NotificationManager.IMPORTANCE_HIGH
        );
        channel.setDescription("Questionnaire reminder alarms");
        boolean silent = "silent".equalsIgnoreCase(ringtoneId);
        Uri sound = null;
        if (!silent && ringtoneUri != null && !ringtoneUri.isEmpty()) {
            try {
                Uri candidate = Uri.parse(ringtoneUri);
                if ("android.resource".equals(candidate.getScheme())) {
                    sound = candidate;
                } else if ("content".equals(candidate.getScheme())) {
                    try (android.content.res.AssetFileDescriptor descriptor =
                        context.getContentResolver().openAssetFileDescriptor(candidate, "r")) {
                        if (descriptor != null) sound = candidate;
                    }
                }
            } catch (Exception ignored) {}
        }
        if (!silent && sound == null) sound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM);
        if (!silent && sound == null) sound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION);
        AudioAttributes attributes = new AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build();
        try {
            channel.setSound(sound, attributes);
        } catch (Exception invalidCustomSound) {
            Uri fallbackSound = silent ? null : RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM);
            if (!silent && fallbackSound == null) fallbackSound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION);
            channel.setSound(fallbackSound, attributes);
        }
        channel.enableVibration(!silent);
        if (!silent) channel.setVibrationPattern(new long[] { 0, 500, 300, 500 });
        manager.createNotificationChannel(channel);
        return channelId;
    }
}
