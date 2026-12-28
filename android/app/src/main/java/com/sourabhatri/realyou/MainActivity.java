package com.sourabhatri.realyou;

import android.os.Bundle;
import android.content.Intent;

import com.getcapacitor.BridgeActivity;
import androidx.core.app.NotificationManagerCompat;

public class MainActivity extends BridgeActivity {
    @Override
    public void onCreate(Bundle savedInstanceState) {
        registerPlugin(RealUNativePlugin.class);
        super.onCreate(savedInstanceState);
        stopAlarmAudio(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        stopAlarmAudio(intent);
    }

    private void stopAlarmAudio(Intent intent) {
        if (intent != null && intent.hasExtra("questionnaireId")) {
            String id = intent.getStringExtra("questionnaireId");
            NotificationManagerCompat.from(this).cancel(AlarmScheduler.requestCode(this, id));
            stopService(new Intent(this, AlarmAudioService.class).setAction(AlarmAudioService.ACTION_STOP));
        }
    }
}
