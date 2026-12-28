# Real You — Complete Project Context, Folder Map & Modification Guide

## 1. App Identity & Core Philosophy
- **App Name:** Real You
- **Tagline:** "Actual habits, not guesses"
- **Version:** `v1.0.0`
- **Core Purpose:** 100% offline-first habit tracker, daily reflection journal, reminder/alarm scheduler, and date-wise to-do planner.
- **No Cloud / No Login Rule:** Never add Firebase, user accounts, or external APIs. Everything runs locally on the user's device.

---

## 2. Non-Negotiable Technical Rules (Never Break These)
1. **100% Offline UI (Zero CDNs):**
   - Never load `cdn.tailwindcss.com`, Google Fonts, or any `http://` / `https://` assets at runtime.
   - Tailwind CSS must be compiled locally into `src/styles/main.css` and fonts/icons must be bundled locally inside `public/` so turning off internet/Wi-Fi never breaks the design.
2. **Local Storage Key & Backward Compatibility:**
   - Primary app state lives in `localStorage` under the exact key: `'realyou_v1_state'`.
   - Core top-level state properties that must never be renamed:
     - `activeTab`, `calendarView`, `currentMonthYear`, `selectedDate`
     - `questionnaires` (array of questionnaire groups & their questions/reminders)
     - `logs` (array of saved check-in responses)
     - `missedSlots` (array of missed reminder slots)
     - `todos` (array of date-wise tasks)
     - `appearance` (`compactCards`, `fontScale`, `lightMode`, `ringtoneId`, `customRingtone`, `notificationStyle`)
     - Filter states (`responsesGroupFilter`, `responsesQuestionFilter`, `responsesDateFilter`, `responsesDateToFilter`, `responsesViewMode`, `responsesTodoStatusFilter`, `exportRange`, `exportGroupFilter`, `exportQuestionFilter`, `exportScopeMode`, `exportActiveAction`)
3. **Dual-Layer Uninstall Data Recovery (Without Cloud Login):**
   - **Layer 1 (Android System Auto-Backup):** `android/app/src/main/AndroidManifest.xml` must keep `android:allowBackup="true"` and `android:fullBackupContent="true"`.
   - **Layer 2 (Shared Storage Silent Auto-Save):** Every time `saveState()` runs (on saving a check-in, creating/editing a questionnaire, or updating a to-do), silently write an updated **data-only** JSON copy via `window.RealUNative.saveAutoBackup(...)` to public shared storage: `Documents/RealYou/realyou_auto_backup.json`.
   - **Data-Only Backup Schema (`schemaVersion: 1`):**
     - Applies to manual **JSON Backup**, **JSON Import**, and `realyou_auto_backup.json`.
     - **Included fields ONLY:** `schemaVersion`, `exportedAt` (ISO-8601 timestamp), `questionnaires` (including each questionnaire's `reminder`/alarm config), `logs`, `missedSlots`, and `todos`.
     - **Explicitly excluded (never exported or overwritten on import):** `activeTab`, `calendarView`, `currentMonthYear`, `selectedDate`, `editingQuestionnaireId`, all `responses*` / `export*` filter and action states, and `appearance` / theme settings.
     - **Import rule:** `applyBackupPayload()` validates `questionnaires` and `logs` arrays, ignores any legacy UI/view/filter/appearance keys if present, and preserves the app's current UI state and theme intact.
   - **Plain-Text (`.txt`) Export Confirmation:** Tapping **Download .txt** opens a confirmation popup requiring **OK** before triggering the file download.
   - **JSON Backup Confirmation:** Tapping **JSON Backup** opens a Cancel / OK confirmation popup; **OK** downloads the data-only JSON file. No password, recovery key, or encryption/decryption prompt is used for JSON Backup or JSON Import.
   - **JSON Import:** Imports only the data-only schema fields listed above, preserving all UI, view, filter, and appearance state. Imported files are not decrypted or processed through Web Crypto.
   - **Unblocked Silent Auto-Backup:** `Documents/RealYou/realyou_auto_backup.json` (written via `window.RealUNative.saveAutoBackup(...)` inside `saveState()`) always stays unblocked and writes the data-only schema so reinstall recovery works automatically.
   - **Re-Install Recovery Flow:** On fresh app launch when `localStorage['realyou_v1_state']` is empty:
     1. First attempt to silently read `Documents/RealYou/realyou_auto_backup.json` and restore user data via `applyBackupPayload()`.
     2. If Android 11+ Scoped Storage blocks automatic read after re-install, show a clean one-tap **"Restore Previous Backup"** prompt/button on startup (and in Menu/Export) that lets the user pick/grant access to `Documents/RealYou/realyou_auto_backup.json` to immediately restore all questionnaires, logs, missed slots, and to-dos.
4. **Native Alarm & Notification System (`window.RealUNative`):**
   - **Sleep / Lock-Screen Wake:** Alarms must wake the device using Android `AlarmManager` (`setAlarmClock` / `setExactAndAllowWhileIdle`) + Foreground Service so it works even when the app is closed or the phone is asleep.
   - **30-Second Ringtone Playback:** Plays the user's selected built-in or custom phone audio file (`ringtoneId` / `customRingtone` URI) at alarm volume for **30 seconds** (`ringDurationSeconds: 30`), then stops ringing automatically while keeping the notification visible.
   - **Direct App Open:** Tapping the alarm screen or notification opens **Real You** directly (optionally straight to that questionnaire's check-in screen).
   - **5-Min & 15-Min Snooze Buttons (Silent Tray Hold):**
     - The ringing alarm/notification must show **"5 mins"** and **"15 mins"** action buttons.
     - Tapping either button **stops the ringing sound immediately**, does **NOT** ring again after 5 or 15 minutes, and **keeps the silent notification pinned/visible in the user's notification tray** as a visual reminder until tapped or dismissed.
   - **Notification Display Style Toggle (`appearance.notificationStyle`):**
     - Inside **Menu → Settings → Notifications**, provide a clear toggle between:
       - `'fullscreen'`: Full-screen alarm UI when ringing.
       - `'popup'`: Compact top heads-up banner pop-up notification (no full-screen takeover).
     - Both styles must display the **exact questionnaire title/details** for which the alarm was triggered.

---

## 3. Folder Architecture & Where Everything Lives

```text
real-you/
├── PROJECT_CONTEXT.md                  # THIS FILE: Master guide & rules for owner + AntiGravity
├── index.html                          # Main HTML shell, top header, 5-item bottom nav, #modal-root
├── manifest.json                       # Offline PWA metadata & app icons
├── sw.js                               # Offline cache-first Service Worker
├── package.json                        # Build dependencies (Vite, Tailwind CSS, Capacitor)
├── capacitor.config.json               # Capacitor native Android wrapper config
├── public/
│   └── fonts/                          # Locally bundled Inter font files (no Google Fonts CDN)
├── src/
│   ├── styles/
│   │   └── main.css                    # Tailwind CSS + Daylight (html.light) & Dark overrides + font-scale CSS
│   ├── state/
│   │   ├── storage.js                  # STORAGE_KEY, DEFAULT_STATE, loadState(), saveState(), auto-backup sync
│   │   ├── native-bridge.js            # Wrapper for window.RealUNative (alarms, ringtone picker, Documents backup)
│   │   └── date-utils.js               # YMD date math, DD/MM/YYYY segmented input helpers, 12h time formatters
│   ├── tabs/
│   │   ├── calendar.js                 # Tab 1: Calendar (Month/Year grids, swipe, Quick Actions, day entries)
│   │   ├── questionnaires.js           # Tab 2: Questions (Cards, direct check-in screen, create/edit/delete, MCQ)
│   │   ├── reminder.js                 # Tab 3: Reminder (Fixed Time & Interval schedules, active days, Sync Alarms)
│   │   ├── responses.js                # Tab 4: Responses (Group view, Questions view, read-only To-Dos view, filters)
│   │   └── export.js                   # Export & .txt screen (Days filter, Questionnaire filter, .txt & JSON I/O)
│   ├── modals/
│   │   ├── todos.js                    # Date-Wise To-Do List modal, batch add, inline edit, Header Tasks modal
│   │   └── menu-settings.js            # Menu sheet, Settings, Dark Mode, Ringtones, Notifications, Guide, Ideas, Text Size
│   └── app.js                          # Main router (switchTab, renderApp), toast banner, modal-root controller
└── android/                            # Native Android project generated by Capacitor (for Cloud APK build)
    └── app/src/main/
        ├── AndroidManifest.xml         # Permissions (EXACT_ALARM, USE_FULL_SCREEN_INTENT, allowBackup="true")
        └── java/.../
            ├── MainActivity.java       # Registers RealUNative JavascriptInterface bridge
            ├── AlarmReceiver.java      # Wakes phone on sleep, triggers 30s ringtone & popup/fullscreen UI
            └── AlarmActionReceiver.java# Handles "5 mins" / "15 mins" snooze (stops ringtone, keeps notification)
