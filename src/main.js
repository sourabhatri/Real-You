import './styles/main.css';
import { Capacitor, registerPlugin } from '@capacitor/core';

if (Capacitor.isNativePlatform() && !window.RealUNative) {
  const nativePlugin = registerPlugin('RealUNative');
  const splashScreen = registerPlugin('SplashScreen');
  window.RealUNative = {
    saveAutoBackup: (payload) => nativePlugin.saveAutoBackup({ payload }),
    syncAlarms: (payload) => nativePlugin.syncAlarms({ payload }),
    checkExactAlarmPermission: () => nativePlugin.checkExactAlarmPermission(),
    checkAlarmPermissions: () => nativePlugin.checkAlarmPermissions(),
    requestExactAlarmPermission: () => nativePlugin.requestExactAlarmPermission(),
    openAlarmPermissionSettings: (permission) => nativePlugin.openAlarmPermissionSettings({ permission }),
    requestNotificationPermission: () => nativePlugin.requestNotificationPermission(),
    previewRingtone: (uri) => nativePlugin.previewRingtone({ uri }),
    stopRingtonePreview: () => nativePlugin.stopRingtonePreview(),
    saveDownload: (filename, mimeType, content) => nativePlugin.saveDownload({ filename, mimeType, content })
  };
  window.addEventListener('DOMContentLoaded', () => {
    requestAnimationFrame(() => requestAnimationFrame(() => {
      splashScreen.hide().catch(() => {});
    }));
  });
}

if ('serviceWorker' in navigator && import.meta.env.PROD) {
  window.addEventListener('load', () => {
    navigator.serviceWorker.register('./sw.js').catch((err) => {
      console.warn('Service Worker registration failed:', err);
    });
  });
}
