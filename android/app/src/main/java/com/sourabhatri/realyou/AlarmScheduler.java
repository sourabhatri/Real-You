package com.sourabhatri.realyou;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Calendar;
import java.util.HashSet;
import java.util.Set;

final class AlarmScheduler {
    static final int SCHEDULE_FAILED = 0;
    static final int SCHEDULE_EXACT = 1;
    static final int SCHEDULE_FALLBACK = 2;
    static final int SCHEDULE_EXACT_PERMISSION_DENIED = 3;
    static final String PREFS = "realyou_alarm_schedules";
    static final String IDS = "questionnaire_ids";

    private AlarmScheduler() {}

    static String scheduleKey(String id) {
        return "questionnaire:" + id;
    }

    static int requestCode(String id) {
        return id.hashCode() & 0x7fffffff;
    }

    static void cancel(Context context, String id) {
        Intent intent = new Intent(context, AlarmReceiver.class);
        PendingIntent pending = PendingIntent.getBroadcast(
            context, requestCode(id), intent,
            PendingIntent.FLAG_NO_CREATE | PendingIntent.FLAG_IMMUTABLE
        );
        AlarmManager alarms = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (pending != null && alarms != null) {
            alarms.cancel(pending);
            pending.cancel();
        }
    }

    static int scheduleQuestionnaire(Context context, JSONObject questionnaire, long afterMillis, boolean allowInexactFallback) {
        JSONObject reminder = questionnaire.optJSONObject("reminder");
        String id = questionnaire.optString("id", "");
        if (id.isEmpty() || reminder == null || !reminder.optBoolean("enabled", false)
            || questionnaire.optBoolean("paused", false)) {
            return SCHEDULE_FAILED;
        }
        long triggerAt = nextTrigger(reminder, afterMillis);
        if (triggerAt <= afterMillis) return SCHEDULE_FAILED;

        AlarmManager alarms = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (alarms == null) return SCHEDULE_FAILED;

        Intent intent = new Intent(context, AlarmReceiver.class);
        intent.putExtra("questionnaireId", id);
        intent.putExtra("questionnaireTitle", questionnaire.optString("title", "RealYou reminder"));
        intent.putExtra("ringDurationSeconds", 30);
        intent.putExtra("ringtoneId", questionnaire.optString("nativeRingtoneId", "gentle_marimba"));
        intent.putExtra("ringtoneUri", questionnaire.optString("nativeRingtoneUri", ""));
        PendingIntent pending = PendingIntent.getBroadcast(
            context, requestCode(id), intent,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );
        boolean canUseExact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarms.canScheduleExactAlarms();
        if (canUseExact) {
            alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pending);
            return SCHEDULE_EXACT;
        }
        if (!allowInexactFallback) return SCHEDULE_EXACT_PERMISSION_DENIED;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pending);
        } else {
            alarms.set(AlarmManager.RTC_WAKEUP, triggerAt, pending);
        }
        return SCHEDULE_FALLBACK;
    }

    static long nextTrigger(JSONObject reminder, long afterMillis) {
        JSONArray days = reminder.optJSONArray("days");
        if (days == null || days.length() == 0) return -1;
        boolean interval = "interval".equalsIgnoreCase(reminder.optString("mode", "fixed"));
        int intervalMinutes = Math.max(1, reminder.optInt("intervalMinutes", 120));

        Calendar today = Calendar.getInstance();
        today.setTimeInMillis(afterMillis);
        for (int offset = 0; offset <= 7; offset++) {
            Calendar day = (Calendar) today.clone();
            day.add(Calendar.DAY_OF_YEAR, offset);
            if (!isActiveDay(days, day.get(Calendar.DAY_OF_WEEK))) continue;

            String startText = interval
                ? reminder.optString("startTime", "09:00")
                : reminder.optString("time", "09:00");
            int[] start = parseTime(startText);
            Calendar first = (Calendar) day.clone();
            first.set(Calendar.HOUR_OF_DAY, start[0]);
            first.set(Calendar.MINUTE, start[1]);
            first.set(Calendar.SECOND, 0);
            first.set(Calendar.MILLISECOND, 0);

            if (!interval) {
                if (first.getTimeInMillis() > afterMillis) return first.getTimeInMillis();
                continue;
            }

            int[] end = parseTime(reminder.optString("endTime", "21:00"));
            Calendar last = (Calendar) day.clone();
            last.set(Calendar.HOUR_OF_DAY, end[0]);
            last.set(Calendar.MINUTE, end[1]);
            last.set(Calendar.SECOND, 0);
            last.set(Calendar.MILLISECOND, 0);
            if (last.getTimeInMillis() <= first.getTimeInMillis()) {
                last.add(Calendar.DAY_OF_YEAR, 1);
            }

            long step = intervalMinutes * 60_000L;
            long candidate = first.getTimeInMillis();
            if (candidate <= afterMillis) {
                candidate += ((afterMillis - candidate) / step + 1) * step;
            }
            if (candidate <= last.getTimeInMillis()) return candidate;
        }
        return -1;
    }

    private static int[] parseTime(String value) {
        try {
            String[] pieces = value.split(":");
            int hour = Math.max(0, Math.min(23, Integer.parseInt(pieces[0])));
            int minute = pieces.length > 1 ? Math.max(0, Math.min(59, Integer.parseInt(pieces[1]))) : 0;
            return new int[] { hour, minute };
        } catch (Exception ignored) {
            return new int[] { 9, 0 };
        }
    }

    private static boolean isActiveDay(JSONArray activeDays, int calendarDay) {
        String shortName;
        switch (calendarDay) {
            case Calendar.MONDAY: shortName = "Mon"; break;
            case Calendar.TUESDAY: shortName = "Tue"; break;
            case Calendar.WEDNESDAY: shortName = "Wed"; break;
            case Calendar.THURSDAY: shortName = "Thu"; break;
            case Calendar.FRIDAY: shortName = "Fri"; break;
            case Calendar.SATURDAY: shortName = "Sat"; break;
            default: shortName = "Sun";
        }
        for (int i = 0; i < activeDays.length(); i++) {
            String value = activeDays.optString(i, "");
            if (shortName.equalsIgnoreCase(value) || shortName.equalsIgnoreCase(value.substring(0, Math.min(3, value.length())))) {
                return true;
            }
        }
        return false;
    }
}
