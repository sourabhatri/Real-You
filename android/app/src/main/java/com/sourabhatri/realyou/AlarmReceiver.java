package com.sourabhatri.realyou;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.PowerManager;

import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;

import org.json.JSONObject;

public class AlarmReceiver extends BroadcastReceiver {
    static final String ACTION_SNOOZE = "com.sourabhatri.realyou.SNOOZE";
    static final String ACTION_DISMISS = "com.sourabhatri.realyou.DISMISS";
    static final String CHANNEL_ID = "realyou_reminders_v3";

    @Override public void onReceive(Context context, Intent intent) {
        String id = intent.getStringExtra("questionnaireId");
        if (id == null) return;
        int notificationId = AlarmScheduler.requestCode(context, id);
        if (ACTION_SNOOZE.equals(intent.getAction())) {
            stopAudio(context, notificationId); dismiss(context, notificationId);
            AlarmScheduler.scheduleSnooze(context, id, intent.getStringExtra("questionnaireTitle"),
                intent.getStringExtra("ringtoneId"), intent.getStringExtra("ringtoneUri"));
            return;
        }
        if (ACTION_DISMISS.equals(intent.getAction())) {
            stopAudio(context, notificationId); dismiss(context, notificationId); return;
        }
        String title = intent.getStringExtra("questionnaireTitle");
        if (title == null) title = "RealYou reminder";
        String ringtoneId = intent.getStringExtra("ringtoneId");
        String ringtoneUri = intent.getStringExtra("ringtoneUri");
        ensureChannel(context);
        Intent openIntent = new Intent(context, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        openIntent.setData(android.net.Uri.parse("realyou://open/" + android.net.Uri.encode(id)));
        openIntent.putExtra("questionnaireId", id).putExtra("openFromAlarm", true);
        PendingIntent openPending = PendingIntent.getActivity(context, notificationId, openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        PendingIntent snoozePending = PendingIntent.getBroadcast(context, notificationId * 3 + 2,
            actionIntent(context, ACTION_SNOOZE, id, title, ringtoneId, ringtoneUri), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        PendingIntent dismissPending = PendingIntent.getBroadcast(context, notificationId * 3 + 3,
            actionIntent(context, ACTION_DISMISS, id, title, ringtoneId, ringtoneUri), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Intent fullScreen = new Intent(context, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        fullScreen.setData(android.net.Uri.parse("realyou://fullscreen/" + android.net.Uri.encode(id)));
        fullScreen.putExtra("questionnaireId", id).putExtra("alarmFullscreen", true);
        PendingIntent fullScreenPending = PendingIntent.getActivity(context, notificationId,
            fullScreen, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification notification = new NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher).setContentTitle("RealYou reminder")
            .setContentText(title).setStyle(new NotificationCompat.BigTextStyle().bigText("It's time to check in: " + title))
            .setContentIntent(openPending).setFullScreenIntent(fullScreenPending, true)
            .setCategory(NotificationCompat.CATEGORY_ALARM).setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC).setAutoCancel(false).setOngoing(true)
            .addAction(0, "Snooze (5 min)", snoozePending).addAction(0, "Dismiss", dismissPending).build();
        try { NotificationManagerCompat.from(context).notify(notificationId, notification); }
        catch (SecurityException ignored) { return; }

        Intent audio = new Intent(context, AlarmAudioService.class).setAction(AlarmAudioService.ACTION_START)
            .putExtra("notificationId", notificationId).putExtra("questionnaireTitle", title)
            .putExtra("ringtoneId", ringtoneId).putExtra("ringtoneUri", ringtoneUri);
        PowerManager.WakeLock wakeLock = null;
        try {
            PowerManager power = (PowerManager) context.getSystemService(Context.POWER_SERVICE);
            if (power != null) {
                wakeLock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "RealYou:AlarmReceiver");
                wakeLock.setReferenceCounted(false);
                wakeLock.acquire(10_000L);
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) context.startForegroundService(audio);
            else context.startService(audio);
        } catch (RuntimeException ignored) {}
        finally { if (wakeLock != null && wakeLock.isHeld()) wakeLock.release(); }

        if (!intent.getBooleanExtra("isSnooze", false)) {
            try {
                String saved = context.getSharedPreferences(AlarmScheduler.PREFS, Context.MODE_PRIVATE)
                    .getString(AlarmScheduler.scheduleKey(id), null);
                if (saved != null) {
                    JSONObject questionnaire = new JSONObject(saved);
                    AlarmScheduler.scheduleQuestionnaire(context, questionnaire, System.currentTimeMillis(),
                        questionnaire.optBoolean("nativeAllowInexactFallback", false));
                }
            } catch (Exception ignored) {}
        }
    }

    private static Intent actionIntent(Context context, String action, String id, String title, String ringtoneId, String ringtoneUri) {
        return new Intent(context, AlarmReceiver.class).setAction(action)
            .setData(android.net.Uri.parse("realyou://action/" + action.substring(action.lastIndexOf('.') + 1) + "/" + android.net.Uri.encode(id)))
            .putExtra("questionnaireId", id).putExtra("questionnaireTitle", title)
            .putExtra("ringtoneId", ringtoneId).putExtra("ringtoneUri", ringtoneUri);
    }

    private static void stopAudio(Context context, int notificationId) {
        context.stopService(new Intent(context, AlarmAudioService.class).setAction(AlarmAudioService.ACTION_STOP).putExtra("notificationId", notificationId));
    }
    private static void dismiss(Context context, int notificationId) { NotificationManagerCompat.from(context).cancel(notificationId); }
    private static void ensureChannel(Context context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationManager manager = context.getSystemService(NotificationManager.class);
            if (manager != null && manager.getNotificationChannel(CHANNEL_ID) == null) {
                NotificationChannel channel = new NotificationChannel(CHANNEL_ID, "Questionnaire reminders", NotificationManager.IMPORTANCE_HIGH);
                channel.setDescription("Audible questionnaire reminder alarms"); channel.setSound(null, null);
                channel.enableVibration(true); manager.createNotificationChannel(channel);
            }
        }
    }
}
