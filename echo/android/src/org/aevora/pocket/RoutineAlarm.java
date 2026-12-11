package org.aevora.pocket;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.provider.Settings;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.concurrent.Executors;
import java.util.concurrent.Executor;

/** Delivers reminders. Only Chat’s reviewed run path can execute routine actions. */
public final class RoutineAlarm extends BroadcastReceiver {
    static final String REVIEW = "org.aevora.pocket.REVIEW_ROUTINE";
    static final String REVISION = "routineRevision";
    static final String CHANNEL = "routine-reminders";
    private static final String DUE = "org.aevora.pocket.ROUTINE_DUE";
    private static final String DAY = "day";
    private static final String WHEN = "when";
    private static final int ALARM_FLAGS = PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_ONE_SHOT;
    private static final int NOTIFICATION_ID = 61;
    private static final long LATE_WINDOW_MS = 2 * 60 * 60 * 1000L;
    private static final Executor RECEIVER_WORK = Executors.newSingleThreadExecutor();

    @Override public void onReceive(Context context, Intent intent) {
        PendingResult pending = goAsync();
        RECEIVER_WORK.execute(() -> {
            try {
                if (DUE.equals(intent.getAction())) deliver(context, intent);
                else if (DailyBriefing.DUE.equals(intent.getAction())) DailyBriefing.deliver(context, intent, ZonedDateTime.now());
                else {
                    if (Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())) deliverRestart(context, bootCount(context));
                    reconcile(context, true);
                    DailyBriefing.reconcile(context, true);
                }
            } catch (RuntimeException error) {
                android.util.Log.w("RoutineAlarm", "Routine reminder processing failed");
            } finally { pending.finish(); }
        });
    }

    static synchronized void reconcile(Context context, boolean replace) {
        try (RoutineStore store = new RoutineStore(context)) {
            for (RoutineStore.Routine routine : store.list()) {
                if (routine.time == null) continue;
                if (replace || existingAlarm(context, routine.id) == null) schedule(context, store, routine, ZonedDateTime.now());
            }
        }
    }

    static synchronized void changed(Context context, String id) {
        cancelAlarm(context, id);
        context.getSystemService(NotificationManager.class).cancel(id, NOTIFICATION_ID);
        try (RoutineStore store = new RoutineStore(context)) {
            RoutineStore.Routine routine = store.identified(id);
            if (routine != null && routine.time != null) schedule(context, store, routine, ZonedDateTime.now());
        }
    }

    private static void cancelAlarm(Context context, String id) {
        PendingIntent prior = existingAlarm(context, id);
        if (prior != null) {
            context.getSystemService(AlarmManager.class).cancel(prior);
            prior.cancel();
        }
    }

    static boolean notificationsEnabled(Context context) {
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        manager.createNotificationChannel(new NotificationChannel(CHANNEL, "Routine reminders", NotificationManager.IMPORTANCE_DEFAULT));
        return manager.areNotificationsEnabled() && manager.getNotificationChannel(CHANNEL).getImportance() != NotificationManager.IMPORTANCE_NONE;
    }

    static int bootCount(Context context) {
        return Settings.Global.getInt(context.getContentResolver(), Settings.Global.BOOT_COUNT, -1);
    }

    private static synchronized void deliverRestart(Context context, int boot) {
        if (boot < 0) return;
        try (RoutineStore store = new RoutineStore(context)) {
            for (RoutineStore.Routine routine : store.list()) deliverRestart(context, store, routine, boot);
        }
    }

    private static void deliverRestart(Context context, RoutineStore store, RoutineStore.Routine routine, int boot) {
        if (routine.lastBoot >= 0 && boot > routine.lastBoot && store.claimRestartReminder(routine, boot)
                && notificationsEnabled(context)) post(context, routine, "Phone restarted");
    }

    static Uri routineUri(String id) { return new Uri.Builder().scheme("echo-routine").authority("local").appendPath(id).build(); }

    static String routineId(Intent intent) {
        Uri uri = intent.getData();
        if (uri == null || !"echo-routine".equals(uri.getScheme()) || !"local".equals(uri.getAuthority())
                || uri.getPathSegments().size() != 1) return null;
        String id = uri.getLastPathSegment();
        return id != null && id.matches("[a-f0-9]{8}(-[a-f0-9]{4}){3}-[a-f0-9]{12}") ? id : null;
    }

    private static Intent alarmIntent(Context context, String id) {
        return new Intent(context, RoutineAlarm.class).setAction(DUE).setData(routineUri(id));
    }

    private static PendingIntent existingAlarm(Context context, String id) {
        return PendingIntent.getBroadcast(context, 0, alarmIntent(context, id), ALARM_FLAGS | PendingIntent.FLAG_NO_CREATE);
    }

    private static void schedule(Context context, RoutineStore store, RoutineStore.Routine routine, ZonedDateTime now) {
        long current = now.toInstant().toEpochMilli();
        boolean once = routine.time.isOnce();
        ZonedDateTime next = once ? null : routine.time.next(now, routine.lastDay);
        long when = once ? routine.time.onceAt : next.toInstant().toEpochMilli();
        if (once && when < current - LATE_WINDOW_MS) {
            if (store.claimOneTimeReminder(routine, when)) cancelAlarm(context, routine.id);
            return;
        }
        Intent intent = alarmIntent(context, routine.id).putExtra(REVISION, routine.revision)
            .putExtra(DAY, once ? RoutineStore.NO_DAY : next.toLocalDate().toEpochDay()).putExtra(WHEN, when);
        PendingIntent alarm = PendingIntent.getBroadcast(context, 0, intent, ALARM_FLAGS | PendingIntent.FLAG_UPDATE_CURRENT);
        try {
            context.getSystemService(AlarmManager.class).setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, Math.max(when, current), alarm);
        } catch (RuntimeException error) {
            alarm.cancel();
            throw error;
        }
    }

    private static synchronized void deliver(Context context, Intent intent) {
        String id = routineId(intent);
        if (id == null) return;
        try (RoutineStore store = new RoutineStore(context)) {
            RoutineStore.Routine routine = store.identified(id);
            if (routine == null || routine.time == null || routine.revision != intent.getLongExtra(REVISION, -1)) return;
            ZonedDateTime now = ZonedDateTime.now();
            long time = intent.getLongExtra(WHEN, Long.MAX_VALUE);
            long day = intent.getLongExtra(DAY, RoutineStore.NO_DAY);
            long today = now.toLocalDate().toEpochDay();
            long current = now.toInstant().toEpochMilli();
            if (routine.time.isOnce()) {
                if (day != RoutineStore.NO_DAY || time != routine.time.onceAt) return;
                if (time > current) {
                    schedule(context, store, routine, now);
                } else if (store.claimOneTimeReminder(routine, time)) {
                    cancelAlarm(context, id);
                    if (time >= current - LATE_WINDOW_MS && notificationsEnabled(context))
                        post(context, routine, "Routine reminder");
                }
                return;
            }
            if (day >= today - 1 && day <= today && time <= current && time >= current - LATE_WINDOW_MS) {
                LocalDate date = LocalDate.ofEpochDay(day);
                if (routine.time.matchesWeeklyDelivery(date, now.getZone(), time)
                        && store.claimReminder(routine, day) && notificationsEnabled(context)) post(context, routine, "Routine reminder");
            }
            RoutineStore.Routine updated = store.identified(id);
            if (updated != null && updated.time != null) schedule(context, store, updated, now);
        }
    }

    private static void post(Context context, RoutineStore.Routine routine, String title) {
        Intent review = new Intent(context, Chat.class).setAction(REVIEW).setData(routineUri(routine.id))
            .putExtra(REVISION, routine.revision).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent open = PendingIntent.getActivity(context, 0, review,
            PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification notification = new Notification.Builder(context, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm).setContentTitle(title)
            .setContentText("Review " + routine.name + " in ECHO").setVisibility(Notification.VISIBILITY_PRIVATE)
            .setAutoCancel(true).setContentIntent(open).build();
        context.getSystemService(NotificationManager.class).notify(routine.id, NOTIFICATION_ID, notification);
    }
}
