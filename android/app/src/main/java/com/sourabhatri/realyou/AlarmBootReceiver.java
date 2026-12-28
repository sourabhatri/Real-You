package com.sourabhatri.realyou;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import org.json.JSONObject;

import java.util.HashSet;
import java.util.Set;

public class AlarmBootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (!Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())) return;
        android.content.SharedPreferences prefs =
            context.getSharedPreferences(AlarmScheduler.PREFS, Context.MODE_PRIVATE);
        Set<String> ids = prefs.getStringSet(AlarmScheduler.IDS, new HashSet<>());
        for (String id : new HashSet<>(ids)) {
            try {
                String saved = prefs.getString(AlarmScheduler.scheduleKey(id), null);
                if (saved != null) {
                    JSONObject questionnaire = new JSONObject(saved);
                    AlarmScheduler.scheduleQuestionnaire(
                        context, questionnaire, System.currentTimeMillis(),
                        questionnaire.optBoolean("nativeAllowInexactFallback", false)
                    );
                }
            } catch (Exception ignored) {}
        }
    }
}
