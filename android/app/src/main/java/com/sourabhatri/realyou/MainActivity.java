package com.sourabhatri.realyou;

import android.os.Bundle;
import android.content.Intent;
import androidx.activity.OnBackPressedCallback;

import com.getcapacitor.BridgeActivity;
import androidx.core.app.NotificationManagerCompat;

public class MainActivity extends BridgeActivity {
    @Override
    public void onCreate(Bundle savedInstanceState) {
        registerPlugin(RealUNativePlugin.class);
        super.onCreate(savedInstanceState);
        handleAlarmIntent(getIntent());
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override public void handleOnBackPressed() {
                if (getBridge() == null || getBridge().getWebView() == null) return;
                getBridge().getWebView().evaluateJavascript(
                    "(window.__realyouHandleNativeBack ? window.__realyouHandleNativeBack() : false)",
                    handled -> { if ("false".equals(handled)) finish(); }
                );
            }
        });
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleAlarmIntent(intent);
    }

    private void handleAlarmIntent(Intent intent) {
        if (intent != null && intent.hasExtra("questionnaireId")) {
            String id = intent.getStringExtra("questionnaireId");
            getSharedPreferences("realyou_alarm_schedules", MODE_PRIVATE).edit()
                .putString("pending_open_questionnaire", id).apply();
            if (intent.getBooleanExtra("openFromAlarm", false)) {
                NotificationManagerCompat.from(this).cancel(AlarmScheduler.requestCode(this, id));
                AlarmAudioService.requestStop(this);
            }
            if (getBridge() != null && getBridge().getWebView() != null) {
                String js = "(window.__realyouOpenQuestionnaireFromAlarm ? window.__realyouOpenQuestionnaireFromAlarm(" + org.json.JSONObject.quote(id) + ") : false)";
                getBridge().getWebView().evaluateJavascript(js, opened -> {
                    if ("true".equals(opened)) getSharedPreferences("realyou_alarm_schedules", MODE_PRIVATE).edit()
                        .remove("pending_open_questionnaire").apply();
                });
            }
        }
    }
}
