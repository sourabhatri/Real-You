import './styles/main.css';
import { Capacitor, registerPlugin } from '@capacitor/core';

if (Capacitor.isNativePlatform() && !window.RealUNative) {
  const nativePlugin = registerPlugin('RealUNative');
  window.RealUNative = {
    saveAutoBackup: (payload) => nativePlugin.saveAutoBackup({ payload }),
    consumeAlarmOpen: () => nativePlugin.consumeAlarmOpen(),
    checkAlarmAudioActive: () => nativePlugin.checkAlarmAudioActive(),
    stopAlarmAudio: () => nativePlugin.stopAlarmAudio(),
    syncAlarms: (payload) => nativePlugin.syncAlarms({ payload }),
    checkExactAlarmPermission: () => nativePlugin.checkExactAlarmPermission(),
    checkAlarmPermissions: () => nativePlugin.checkAlarmPermissions(),
    requestExactAlarmPermission: () => nativePlugin.requestExactAlarmPermission(),
    openAlarmPermissionSettings: (permission) => nativePlugin.openAlarmPermissionSettings({ permission }),
    requestNotificationPermission: () => nativePlugin.requestNotificationPermission(),
    previewRingtone: (uri) => nativePlugin.previewRingtone({ uri }),
    stopRingtonePreview: () => nativePlugin.stopRingtonePreview(),
    saveRingtone: (name, base64) => nativePlugin.saveRingtone({ name, base64 }),
    saveDownload: (filename, mimeType, content) => nativePlugin.saveDownload({ filename, mimeType, content })
  };
}

if ('serviceWorker' in navigator && import.meta.env.PROD) {
  window.addEventListener('load', () => {
    navigator.serviceWorker.register('./sw.js').catch((err) => {
      console.warn('Service Worker registration failed:', err);
    });
  });
}
