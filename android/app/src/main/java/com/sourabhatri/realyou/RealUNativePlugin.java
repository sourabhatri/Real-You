package com.sourabhatri.realyou;

import android.Manifest;
import android.app.AlarmManager;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.provider.Settings;

import androidx.activity.result.ActivityResult;
import androidx.core.app.NotificationManagerCompat;

import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;
import com.getcapacitor.annotation.ActivityCallback;
import com.getcapacitor.annotation.Permission;
import com.getcapacitor.annotation.PermissionCallback;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Set;

@CapacitorPlugin(
    name = "RealUNative",
    permissions = {
        @Permission(alias = "notifications", strings = { Manifest.permission.POST_NOTIFICATIONS })
    }
)
public class RealUNativePlugin extends Plugin {
    private final Handler previewHandler = new Handler(Looper.getMainLooper());
    private MediaPlayer previewPlayer;
    private AudioManager audioManager;
    private AudioFocusRequest audioFocusRequest;
    private Runnable stopPreviewTask;
    private final AudioManager.OnAudioFocusChangeListener audioFocusListener = change -> {
        if (change <= AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) releasePreviewPlayer();
    };

    @PluginMethod
    public void saveAutoBackup(PluginCall call) {
        String payload = call.getString("payload", "{}");
        boolean saved = false;
        try {
            saved = writeAutoBackup(getContext(), payload);
        } catch (Exception ignored) {}
        JSObject result = new JSObject();
        result.put("saved", saved);
        call.resolve(result);
    }

    @PluginMethod
    public void saveRingtone(PluginCall call) {
        try {
            String encoded = call.getString("base64", "");
            String name = call.getString("name", "realyou-ringtone").replaceAll("[^A-Za-z0-9._-]", "_");
            int comma = encoded.indexOf(',');
            if (comma >= 0) encoded = encoded.substring(comma + 1);
            byte[] bytes = android.util.Base64.decode(encoded, android.util.Base64.DEFAULT);
            File directory = new File(getContext().getFilesDir(), "ringtones");
            if (!directory.exists() && !directory.mkdirs()) throw new IllegalStateException("Ringtone storage unavailable.");
            File file = new File(directory, Integer.toHexString(name.hashCode()) + "_" + name);
            try (FileOutputStream stream = new FileOutputStream(file, false)) { stream.write(bytes); }
            JSObject result = new JSObject();
            result.put("uri", Uri.fromFile(file).toString());
            call.resolve(result);
        } catch (Exception error) { call.reject("Could not keep the selected ringtone on this device.", error); }
    }

    @PluginMethod
    public void consumeAlarmOpen(PluginCall call) {
        SharedPreferences prefs = getContext().getSharedPreferences(AlarmScheduler.PREFS, Context.MODE_PRIVATE);
        String id = prefs.getString("pending_open_questionnaire", "");
        if (!id.isEmpty()) prefs.edit().remove("pending_open_questionnaire").apply();
        JSObject result = new JSObject();
        result.put("questionnaireId", id);
        call.resolve(result);
    }

    @PluginMethod
    public void stopAlarmAudio(PluginCall call) {
        try {
            AlarmAudioService.requestStop(getContext());
            JSObject result = new JSObject();
            result.put("stopped", true);
            call.resolve(result);
        } catch (Exception error) {
            call.reject("Could not stop the active reminder sound.", error);
        }
    }

    @PluginMethod
    public void checkAlarmAudioActive(PluginCall call) {
        JSObject result = new JSObject();
        result.put("active", AlarmAudioService.isActive(getContext()));
        call.resolve(result);
    }

    @PluginMethod
    public void checkExactAlarmPermission(PluginCall call) {
        AlarmManager manager = (AlarmManager) getContext().getSystemService(Context.ALARM_SERVICE);
        boolean granted = Build.VERSION.SDK_INT < Build.VERSION_CODES.S
            || (manager != null && manager.canScheduleExactAlarms());
        JSObject result = new JSObject();
        result.put("granted", granted);
        call.resolve(result);
    }

    @PluginMethod
    public void checkAlarmPermissions(PluginCall call) {
        AlarmManager manager = (AlarmManager) getContext().getSystemService(Context.ALARM_SERVICE);
        boolean exactGranted = Build.VERSION.SDK_INT < Build.VERSION_CODES.S
            || (manager != null && manager.canScheduleExactAlarms());
        boolean notificationsGranted = Build.VERSION.SDK_INT < 33
            || NotificationManagerCompat.from(getContext()).areNotificationsEnabled();
        JSObject result = new JSObject();
        result.put("exactAlarmGranted", exactGranted);
        result.put("notificationsGranted", notificationsGranted);
        result.put("apiLevel", Build.VERSION.SDK_INT);
        call.resolve(result);
    }

    @PluginMethod
    public void openAlarmPermissionSettings(PluginCall call) {
        String permission = call.getString("permission", "exactAlarm");
        Intent settings;
        if ("notifications".equals(permission)) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                settings = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS);
                settings.putExtra("android.provider.extra.APP_PACKAGE", getContext().getPackageName());
            } else {
                settings = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:" + getContext().getPackageName()));
            }
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            settings = new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                Uri.parse("package:" + getContext().getPackageName()));
        } else {
            JSObject result = new JSObject();
            result.put("openedSettings", false);
            call.resolve(result);
            return;
        }
        try {
            getActivity().startActivity(settings);
            JSObject result = new JSObject();
            result.put("openedSettings", true);
            call.resolve(result);
        } catch (Exception error) {
            call.reject("Could not open Android permission settings.", error);
        }
    }

    @PluginMethod
    public void requestExactAlarmPermission(PluginCall call) {
        try {
            boolean opened = false;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                Intent settings = new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                    Uri.parse("package:" + getContext().getPackageName()));
                getActivity().startActivity(settings);
                opened = true;
            }
            JSObject result = new JSObject();
            result.put("openedSettings", opened);
            result.put("granted", hasExactAlarmAccess());
            call.resolve(result);
        } catch (Exception error) {
            call.reject("Could not open Alarms & reminders settings.", error);
        }
    }

    @PluginMethod
    public void saveDownload(PluginCall call) {
        String requestedName = call.getString("filename", "realyou-backup.json");
        String mimeType = call.getString("mimeType", "application/json");
        String content = call.getString("content", "");
        String filename = sanitizeFilename(requestedName);
        if (filename.isEmpty()) {
            call.reject("A valid backup filename is required.");
            return;
        }
        try {
            String path = writeDownload(getContext(), filename, mimeType, content);
            JSObject result = new JSObject();
            result.put("saved", true);
            result.put("path", path);
            result.put("fallback", false);
            call.resolve(result);
        } catch (Exception error) {
            try {
                call.getData().put("downloadsWriteError", error.getMessage());
                Intent createDocument = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                createDocument.addCategory(Intent.CATEGORY_OPENABLE);
                createDocument.setType(mimeType);
                createDocument.putExtra(Intent.EXTRA_TITLE, filename);
                startActivityForResult(call, createDocument, "saveDownloadFallbackCallback");
            } catch (Exception fallbackError) {
                call.reject(
                    "Downloads save failed: " + error.getMessage() + ". Android save picker failed: " + fallbackError.getMessage(),
                    fallbackError
                );
            }
        }
    }

    @ActivityCallback
    private void saveDownloadFallbackCallback(PluginCall call, ActivityResult result) {
        if (call == null) return;
        if (result.getResultCode() != android.app.Activity.RESULT_OK || result.getData() == null
            || result.getData().getData() == null) {
            String reason = call.getString("downloadsWriteError", "Downloads access was unavailable.");
            call.reject("File was not saved. Downloads failed (" + reason + ") and the Android save picker was cancelled.");
            return;
        }
        Uri destination = result.getData().getData();
        String content = call.getString("content", "");
        try (OutputStream stream = getContext().getContentResolver().openOutputStream(destination, "wt")) {
            if (stream == null) throw new IllegalStateException("Selected file location could not be opened.");
            stream.write(content.getBytes(StandardCharsets.UTF_8));
            JSObject saved = new JSObject();
            saved.put("saved", true);
            saved.put("fallback", true);
            saved.put("path", destination.toString());
            call.resolve(saved);
        } catch (Exception error) {
            call.reject("Could not save to the selected location: " + error.getMessage(), error);
        }
    }

    @PluginMethod
    public void requestNotificationPermission(PluginCall call) {
        if (Build.VERSION.SDK_INT < 33) {
            JSObject result = new JSObject();
            result.put("granted", NotificationManagerCompat.from(getContext()).areNotificationsEnabled());
            call.resolve(result);
            return;
        }
        try {
            if (getPermissionState("notifications").toString().equals("granted")) {
                JSObject result = new JSObject();
                result.put("granted", NotificationManagerCompat.from(getContext()).areNotificationsEnabled());
                call.resolve(result);
                return;
            }
            requestPermissionForAlias("notifications", call, "notificationPermissionCallback");
        } catch (Exception error) {
            call.reject("Could not request Android notification permission.", error);
        }
    }

    @PluginMethod
    public void previewRingtone(PluginCall call) {
        String source = call.getString("uri", "");
        if (source.isEmpty()) {
            call.reject("No ringtone file was selected.");
            return;
        }
        releasePreviewPlayer();
        try {
            audioManager = (AudioManager) getContext().getSystemService(Context.AUDIO_SERVICE);
            if (audioManager == null || !requestAudioFocus()) {
                call.reject("Audio focus is unavailable.");
                return;
            }
            MediaPlayer player = new MediaPlayer();
            previewPlayer = player;
            player.setAudioAttributes(new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .build());
            player.setDataSource(getContext(), Uri.parse(source));
            player.setOnPreparedListener(prepared -> {
                try {
                    prepared.start();
                    stopPreviewTask = this::releasePreviewPlayer;
                    previewHandler.postDelayed(stopPreviewTask, 4000);
                    call.resolve();
                } catch (Exception error) {
                    releasePreviewPlayer();
                    call.reject("Could not play the selected ringtone.", error);
                }
            });
            player.setOnErrorListener((failed, what, extra) -> {
                releasePreviewPlayer();
                call.reject("Could not play the selected ringtone.");
                return true;
            });
            player.setOnCompletionListener(ignored -> releasePreviewPlayer());
            player.prepareAsync();
        } catch (Exception error) {
            releasePreviewPlayer();
            call.reject("Could not open the selected ringtone.", error);
        }
    }

    @PluginMethod
    public void stopRingtonePreview(PluginCall call) {
        releasePreviewPlayer();
        call.resolve();
    }

    private boolean requestAudioFocus() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            AudioAttributes attributes = new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .build();
            audioFocusRequest = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                .setAudioAttributes(attributes)
                .setOnAudioFocusChangeListener(audioFocusListener)
                .build();
            return audioManager.requestAudioFocus(audioFocusRequest) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
        }
        return audioManager.requestAudioFocus(
            audioFocusListener, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK
        ) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
    }

    private synchronized void releasePreviewPlayer() {
        if (stopPreviewTask != null) previewHandler.removeCallbacks(stopPreviewTask);
        stopPreviewTask = null;
        if (previewPlayer != null) {
            try { if (previewPlayer.isPlaying()) previewPlayer.stop(); } catch (Exception ignored) {}
            try { previewPlayer.reset(); previewPlayer.release(); } catch (Exception ignored) {}
            previewPlayer = null;
        }
        if (audioManager != null) {
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && audioFocusRequest != null) {
                    audioManager.abandonAudioFocusRequest(audioFocusRequest);
                } else {
                    audioManager.abandonAudioFocus(audioFocusListener);
                }
            } catch (Exception ignored) {}
        }
        audioFocusRequest = null;
    }

    @Override
    protected void handleOnDestroy() {
        releasePreviewPlayer();
        super.handleOnDestroy();
    }

    private String sanitizeFilename(String filename) {
        String safe = filename == null ? "" : filename.trim()
            .replaceAll("[\\\\/:*?\\\"<>|\\p{Cntrl}]", "_");
        while (safe.startsWith(".")) safe = safe.substring(1);
        return safe;
    }

    private String writeDownload(Context context, String filename, String mimeType, String content) throws Exception {
        byte[] data = content.getBytes(StandardCharsets.UTF_8);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ContentResolver resolver = context.getContentResolver();
            Uri collection = MediaStore.Files.getContentUri("external");
            String relativePath = Environment.DIRECTORY_DOWNLOADS + "/";
            Uri target = null;
            try (android.database.Cursor cursor = resolver.query(
                collection,
                new String[] { MediaStore.MediaColumns._ID },
                MediaStore.MediaColumns.DISPLAY_NAME + "=? AND " + MediaStore.MediaColumns.RELATIVE_PATH + "=?",
                new String[] { filename, relativePath },
                null
            )) {
                if (cursor != null && cursor.moveToFirst()) {
                    target = Uri.withAppendedPath(collection, cursor.getString(0));
                }
            }
            ContentValues values = new ContentValues();
            values.put(MediaStore.MediaColumns.DISPLAY_NAME, filename);
            values.put(MediaStore.MediaColumns.MIME_TYPE, mimeType);
            values.put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath);
            values.put(MediaStore.MediaColumns.IS_PENDING, 1);
            if (target == null) target = resolver.insert(collection, values);
            else resolver.update(target, values, null, null);
            if (target == null) throw new IllegalStateException("Downloads did not accept the file.");
            try (OutputStream stream = resolver.openOutputStream(target, "wt")) {
                if (stream == null) throw new IllegalStateException("Downloads file stream is unavailable.");
                stream.write(data);
            }
            ContentValues complete = new ContentValues();
            complete.put(MediaStore.MediaColumns.IS_PENDING, 0);
            resolver.update(target, complete, null, null);
            return "Downloads/" + filename;
        }

        File directory = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
        if (!directory.exists() && !directory.mkdirs()) throw new IllegalStateException("Downloads folder is unavailable.");
        File target = new File(directory, filename);
        try (FileOutputStream stream = new FileOutputStream(target, false)) {
            stream.write(data);
        }
        return target.getAbsolutePath();
    }

    @PermissionCallback
    private void notificationPermissionCallback(PluginCall call) {
        JSObject result = new JSObject();
        boolean runtimeGranted = getPermissionState("notifications").toString().equals("granted");
        result.put("granted", runtimeGranted && NotificationManagerCompat.from(getContext()).areNotificationsEnabled());
        result.put("runtimeGranted", runtimeGranted);
        call.resolve(result);
    }

    private boolean hasExactAlarmAccess() {
        AlarmManager manager = (AlarmManager) getContext().getSystemService(Context.ALARM_SERVICE);
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.S || (manager != null && manager.canScheduleExactAlarms());
    }

    @PluginMethod
    public void syncAlarms(PluginCall call) {
        try {
            JSONObject payload = new JSONObject(call.getString("payload", "{}"));
            boolean notificationsGranted = Build.VERSION.SDK_INT < 33
                || NotificationManagerCompat.from(getContext()).areNotificationsEnabled();
            if (!notificationsGranted) {
                call.reject("Notification permission is required to show reminder alerts.", "POST_NOTIFICATIONS_REQUIRED");
                return;
            }
            AlarmManager manager = (AlarmManager) getContext().getSystemService(Context.ALARM_SERVICE);
            boolean exactGranted = Build.VERSION.SDK_INT < Build.VERSION_CODES.S
                || (manager != null && manager.canScheduleExactAlarms());
            boolean allowInexactFallback = payload.optBoolean("allowInexactFallback", false);
            if (!exactGranted && !allowInexactFallback) {
                call.reject("Exact alarm access is required for precise reminder times.", "EXACT_ALARM_PERMISSION_REQUIRED");
                return;
            }
            JSONArray questionnaires = payload.optJSONArray("questionnaires");
            if (questionnaires == null) questionnaires = new JSONArray();

            String ringtoneId = payload.optString("ringtoneId", "gentle_marimba");
            JSONObject customRingtone = payload.optJSONObject("customRingtone");
            String ringtoneUri = customRingtone == null ? "" : customRingtone.optString(
                "nativeUri", customRingtone.optString("contentUri", customRingtone.optString("uri", customRingtone.optString("fileUri", customRingtone.optString("previewUrl", ""))))
            );
            if (!ringtoneUri.startsWith("content://") && !ringtoneUri.startsWith("android.resource://") && !ringtoneUri.startsWith("file://")) ringtoneUri = "";
            Context context = getContext();
            if (ringtoneUri.startsWith("content://")) {
                try { context.getContentResolver().takePersistableUriPermission(Uri.parse(ringtoneUri), Intent.FLAG_GRANT_READ_URI_PERMISSION); }
                catch (SecurityException ignored) { /* The app-owned ringtone copy remains the normal path. */ }
            }

            SharedPreferences prefs = context.getSharedPreferences(AlarmScheduler.PREFS, Context.MODE_PRIVATE);
            Set<String> oldIds = new HashSet<>(prefs.getStringSet(AlarmScheduler.IDS, new HashSet<>()));
            for (String id : oldIds) AlarmScheduler.cancel(context, id);

            SharedPreferences.Editor editor = prefs.edit();
            for (String oldId : oldIds) editor.remove(AlarmScheduler.scheduleKey(oldId));
            HashSet<String> ids = new HashSet<>();
            long now = System.currentTimeMillis();
            int scheduledExact = 0;
            int scheduledFallback = 0;
            long nextTriggerAt = Long.MAX_VALUE;
            for (int i = 0; i < questionnaires.length(); i++) {
                JSONObject q = questionnaires.optJSONObject(i);
                if (q == null || q.optBoolean("paused", false)) continue;
                JSONObject reminder = q.optJSONObject("reminder");
                String id = q.optString("id", "");
                if (id.isEmpty() || reminder == null || !reminder.optBoolean("enabled", false)) continue;
                q.put("nativeRingtoneId", ringtoneId);
                q.put("nativeRingtoneUri", ringtoneUri);
                q.put("nativeAllowInexactFallback", allowInexactFallback);
                editor.putString(AlarmScheduler.scheduleKey(id), q.toString());
                ids.add(id);
                int scheduleMode = AlarmScheduler.scheduleQuestionnaire(context, q, now, allowInexactFallback);
                if (scheduleMode == AlarmScheduler.SCHEDULE_EXACT) scheduledExact++;
                else if (scheduleMode == AlarmScheduler.SCHEDULE_FALLBACK) scheduledFallback++;
                if (scheduleMode == AlarmScheduler.SCHEDULE_EXACT || scheduleMode == AlarmScheduler.SCHEDULE_FALLBACK) {
                    nextTriggerAt = Math.min(nextTriggerAt, AlarmScheduler.nextTrigger(reminder, now));
                }
            }
            editor.putStringSet(AlarmScheduler.IDS, ids).apply();

            JSObject result = new JSObject();
            result.put("scheduled", scheduledExact + scheduledFallback);
            result.put("scheduledExact", scheduledExact);
            result.put("scheduledFallback", scheduledFallback);
            if (nextTriggerAt != Long.MAX_VALUE) result.put("nextTriggerAt", nextTriggerAt);
            call.resolve(result);
        } catch (Exception error) {
            call.reject("Could not synchronize reminder alarms.", error);
        }
    }

    private boolean writeAutoBackup(Context context, String payload) throws Exception {
        byte[] data = payload.getBytes(StandardCharsets.UTF_8);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ContentResolver resolver = context.getContentResolver();
            String relativePath = Environment.DIRECTORY_DOCUMENTS + "/RealYou/";
            Uri collection = MediaStore.Files.getContentUri("external");
            Uri existing = null;
            String[] projection = { MediaStore.MediaColumns._ID };
            String selection = MediaStore.MediaColumns.DISPLAY_NAME + "=? AND "
                + MediaStore.MediaColumns.RELATIVE_PATH + "=?";
            try (android.database.Cursor cursor = resolver.query(
                collection, projection, selection,
                new String[] { "realyou_auto_backup.json", relativePath }, null
            )) {
                if (cursor != null && cursor.moveToFirst()) {
                    existing = Uri.withAppendedPath(collection, cursor.getString(0));
                }
            }

            ContentValues values = new ContentValues();
            values.put(MediaStore.MediaColumns.DISPLAY_NAME, "realyou_auto_backup.json");
            values.put(MediaStore.MediaColumns.MIME_TYPE, "application/json");
            values.put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath);
            values.put(MediaStore.MediaColumns.IS_PENDING, 1);
            Uri target = existing == null ? resolver.insert(collection, values) : existing;
            if (target == null) return false;
            if (existing != null) resolver.update(target, values, null, null);
            try (OutputStream stream = resolver.openOutputStream(target, "wt")) {
                if (stream == null) return false;
                stream.write(data);
            }
            ContentValues done = new ContentValues();
            done.put(MediaStore.MediaColumns.IS_PENDING, 0);
            resolver.update(target, done, null, null);
            return true;
        }

        File directory = new File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS), "RealYou"
        );
        if (!directory.exists() && !directory.mkdirs()) return false;
        File target = new File(directory, "realyou_auto_backup.json");
        try (FileOutputStream stream = new FileOutputStream(target, false)) {
            stream.write(data);
        }
        return true;
    }
}
