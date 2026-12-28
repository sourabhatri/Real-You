package com.sourabhatri.realyou;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;

import org.json.JSONObject;

public class AlarmReceiver extends BroadcastReceiver {
    static final String CHANNEL_ID = "realyou_reminders";

    @Override
    public void onReceive(Context context, Intent intent) {
        String id = intent.getStringExtra("questionnaireId");
        String title = intent.getStringExtra("questionnaireTitle");
        if (id == null || title == null) return;

        createChannel(context);
        Intent openApp = new Intent(context, MainActivity.class);
        openApp.setFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent contentIntent = PendingIntent.getActivity(
            context, AlarmScheduler.requestCode(id), openApp,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        Notification notification = new NotificationCompat.Builder(context, CHANNEL_ID)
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
                AlarmScheduler.scheduleQuestionnaire(context, new JSONObject(saved), System.currentTimeMillis());
            }
        } catch (Exception ignored) {}
    }

    private void createChannel(Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return;
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        if (manager == null) return;
        NotificationChannel channel = new NotificationChannel(
            CHANNEL_ID, "RealYou reminders", NotificationManager.IMPORTANCE_HIGH
        );
        channel.setDescription("Questionnaire reminder alarms");
        manager.createNotificationChannel(channel);
    }
}
