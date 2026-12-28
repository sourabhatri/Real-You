package com.sourabhatri.realyou;

import android.Manifest;
import android.app.AlarmManager;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import android.provider.Settings;

import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;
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
    public void checkExactAlarmPermission(PluginCall call) {
        boolean granted = Build.VERSION.SDK_INT < Build.VERSION_CODES.S
            || ((AlarmManager) getContext().getSystemService(Context.ALARM_SERVICE)).canScheduleExactAlarms();
        JSObject result = new JSObject();
        result.put("granted", granted);
        call.resolve(result);
    }

    @PluginMethod
    public void requestExactAlarmPermission(PluginCall call) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Intent settings = new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                Uri.parse("package:" + getContext().getPackageName()));
            settings.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            getActivity().startActivity(settings);
        }
        JSObject result = new JSObject();
        result.put("openedSettings", true);
        call.resolve(result);
    }

    @PluginMethod
    public void requestNotificationPermission(PluginCall call) {
        if (Build.VERSION.SDK_INT < 33 || getPermissionState("notifications").toString().equals("granted")) {
            JSObject result = new JSObject();
            result.put("granted", true);
            call.resolve(result);
            return;
        }
        requestPermissionForAlias("notifications", call, "notificationPermissionCallback");
    }

    @PermissionCallback
    private void notificationPermissionCallback(PluginCall call) {
        JSObject result = new JSObject();
        result.put("granted", getPermissionState("notifications").toString().equals("granted"));
        call.resolve(result);
    }

    @PluginMethod
    public void syncAlarms(PluginCall call) {
        AlarmManager manager = (AlarmManager) getContext().getSystemService(Context.ALARM_SERVICE);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !manager.canScheduleExactAlarms()) {
            call.reject("Exact alarm access is not enabled.");
            return;
        }
        try {
            JSONObject payload = new JSONObject(call.getString("payload", "{}"));
            JSONArray questionnaires = payload.optJSONArray("questionnaires");
            if (questionnaires == null) questionnaires = new JSONArray();

            Context context = getContext();
            SharedPreferences prefs = context.getSharedPreferences(AlarmScheduler.PREFS, Context.MODE_PRIVATE);
            Set<String> oldIds = new HashSet<>(prefs.getStringSet(AlarmScheduler.IDS, new HashSet<>()));
            for (String id : oldIds) AlarmScheduler.cancel(context, id);

            SharedPreferences.Editor editor = prefs.edit().clear();
            HashSet<String> ids = new HashSet<>();
            long now = System.currentTimeMillis();
            int scheduled = 0;
            for (int i = 0; i < questionnaires.length(); i++) {
                JSONObject q = questionnaires.optJSONObject(i);
                if (q == null || q.optBoolean("paused", false)) continue;
                JSONObject reminder = q.optJSONObject("reminder");
                String id = q.optString("id", "");
                if (id.isEmpty() || reminder == null || !reminder.optBoolean("enabled", false)) continue;
                editor.putString(AlarmScheduler.scheduleKey(id), q.toString());
                ids.add(id);
                if (AlarmScheduler.scheduleQuestionnaire(context, q, now)) scheduled++;
            }
            editor.putStringSet(AlarmScheduler.IDS, ids).apply();

            JSObject result = new JSObject();
            result.put("scheduled", scheduled);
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
