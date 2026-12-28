import './styles/main.css';
import { Capacitor, registerPlugin } from '@capacitor/core';

if (Capacitor.isNativePlatform() && !window.RealUNative) {
  const nativePlugin = registerPlugin('RealUNative');
  window.RealUNative = {
    saveAutoBackup: (payload) => nativePlugin.saveAutoBackup({ payload }),
    syncAlarms: (payload) => nativePlugin.syncAlarms({ payload }),
    checkExactAlarmPermission: () => nativePlugin.checkExactAlarmPermission(),
    requestExactAlarmPermission: () => nativePlugin.requestExactAlarmPermission(),
    requestNotificationPermission: () => nativePlugin.requestNotificationPermission()
  };
}

if ('serviceWorker' in navigator && import.meta.env.PROD) {
  window.addEventListener('load', () => {
    navigator.serviceWorker.register('./sw.js').catch((err) => {
      console.warn('Service Worker registration failed:', err);
    });
  });
}
