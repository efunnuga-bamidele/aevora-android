package org.aevora.pocket;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Local routine agenda and opt-in, inexact reminders to open it. */
final class DailyBriefing {
    static final String DUE = "org.aevora.pocket.BRIEFING_DUE";
    private static final String OPEN = "org.aevora.pocket.OPEN_BRIEFING";
    private static final String CHANNEL = "daily-briefings";
    private static final String SLOT = "slot", INSTANT = "instant";
    private static final int FLAGS = PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_ONE_SHOT;
    private static final long MAX_DELAY = 2 * 60 * 60 * 1000L;

    enum Slot {
        MORNING("Morning", 8 * 60, 0, 71), EVENING("Evening", 19 * 60, 1, 72);

        final String label;
        final int defaultMinute, daysAhead, id;
        Slot(String label, int defaultMinute, int daysAhead, int id) {
            this.label = label;
            this.defaultMinute = defaultMinute;
            this.daysAhead = daysAhead;
            this.id = id;
        }

        static Slot named(String name) {
            for (Slot slot : values()) if (slot.name().equals(name)) return slot;
            return null;
        }
    }

    static final class Entry {
        final String name;
        final ZonedDateTime time;
        Entry(String name, ZonedDateTime time) { this.name = name; this.time = time; }
    }

    static List<Entry> agenda(List<RoutineStore.Routine> routines, ZonedDateTime now, LocalDate day) {
        ArrayList<Entry> entries = new ArrayList<>();
        for (RoutineStore.Routine routine : routines) {
            if (routine.time == null) continue;
            ZonedDateTime time;
            if (routine.time.isOnce()) time = Instant.ofEpochMilli(routine.time.onceAt).atZone(now.getZone());
            else {
                if (routine.lastDay >= day.toEpochDay() || !routine.time.includes(day)) continue;
                time = routine.time.at(day, now.getZone());
            }
            if (day.equals(time.toLocalDate()) && time.isAfter(now)) entries.add(new Entry(routine.name, time));
        }
        entries.sort(Comparator.comparing(entry -> entry.time.toInstant()));
        return entries;
    }

    private static SharedPreferences settings(Context context) {
        return context.getSharedPreferences("briefing", Context.MODE_PRIVATE);
    }

    static int minute(Context context, Slot slot) { return settings(context).getInt(slot.name(), -1); }

    static synchronized void change(Context context, Slot slot, int minute) {
        if (minute < -1 || minute >= 1440) throw new IllegalArgumentException("Invalid briefing time");
        if (!settings(context).edit().putInt(slot.name(), minute).commit())
            throw new IllegalStateException("Could not save the briefing time.");
        context.getSystemService(NotificationManager.class).cancel(slot.id);
        schedule(context, slot, ZonedDateTime.now());
    }

    static synchronized void reconcile(Context context, boolean replace) {
        for (Slot slot : Slot.values()) {
            if (minute(context, slot) >= 0 && (replace || existing(context, slot) == null))
                schedule(context, slot, ZonedDateTime.now());
        }
    }

    static synchronized void deliver(Context context, Intent intent, ZonedDateTime now) {
        Slot slot = Slot.named(intent.getStringExtra(SLOT));
        if (slot == null || minute(context, slot) < 0) return;
        int minute = minute(context, slot);
        SharedPreferences prefs = settings(context);
        long scheduled = intent.getLongExtra(INSTANT, -1);
        if (scheduled < 0 || scheduled != prefs.getLong(slot.name() + "At", -1)) return;
        LocalDate day = Instant.ofEpochMilli(scheduled).atZone(now.getZone()).toLocalDate();
        try {
            if (isCurrentSlot(minute, scheduled, now)
                    && day.toEpochDay() > prefs.getLong(slot.name() + "Day", Long.MIN_VALUE)
                    && prefs.edit().putLong(slot.name() + "Day", day.toEpochDay()).commit()) post(context, slot);
        } finally { schedule(context, slot, now); }
    }

    static boolean isCurrentSlot(int minute, long scheduled, ZonedDateTime now) {
        long current = now.toInstant().toEpochMilli();
        if (scheduled < 0 || scheduled > current || current - scheduled > MAX_DELAY) return false;
        LocalDate day = now.toLocalDate();
        return new RoutineTime(minute, RoutineTime.EVERY_DAY).matchesWeeklyDelivery(day, now.getZone(), scheduled);
    }

    private static void schedule(Context context, Slot slot, ZonedDateTime now) {
        AlarmManager manager = context.getSystemService(AlarmManager.class);
        PendingIntent previous = existing(context, slot);
        if (previous != null) { manager.cancel(previous); previous.cancel(); }
        SharedPreferences prefs = settings(context);
        int minute = minute(context, slot);
        if (minute < 0) { prefs.edit().remove(slot.name() + "At").apply(); return; }
        long lastDay = prefs.getLong(slot.name() + "Day", Long.MIN_VALUE);
        long instant = new RoutineTime(minute, RoutineTime.EVERY_DAY).next(now, lastDay).toInstant().toEpochMilli();
        if (!prefs.edit().putLong(slot.name() + "At", instant).commit())
            throw new IllegalStateException("Could not schedule the briefing.");
        PendingIntent alarm = PendingIntent.getBroadcast(context, slot.id,
            alarmIntent(context, slot).putExtra(INSTANT, instant), FLAGS);
        try { manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, instant, alarm); }
        catch (RuntimeException error) { alarm.cancel(); throw error; }
    }

    private static Intent alarmIntent(Context context, Slot slot) {
        return new Intent(context, RoutineAlarm.class).setAction(DUE).putExtra(SLOT, slot.name());
    }

    private static PendingIntent existing(Context context, Slot slot) {
        return PendingIntent.getBroadcast(context, slot.id, alarmIntent(context, slot), FLAGS | PendingIntent.FLAG_NO_CREATE);
    }

    private static ComponentName entry(Context context) {
        return new ComponentName(context.getPackageName(), context.getPackageName() + ".BriefingEntry");
    }

    static Slot opening(Context context, Intent intent) {
        return OPEN.equals(intent.getAction()) && entry(context).equals(intent.getComponent())
            ? Slot.named(intent.getStringExtra(SLOT)) : null;
    }

    private static void post(Context context, Slot slot) {
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        manager.createNotificationChannel(new NotificationChannel(CHANNEL, "Daily briefings", NotificationManager.IMPORTANCE_DEFAULT));
        if (!manager.areNotificationsEnabled() || manager.getNotificationChannel(CHANNEL).getImportance() == NotificationManager.IMPORTANCE_NONE) return;
        PendingIntent open = PendingIntent.getActivity(context, slot.id, new Intent(OPEN).setComponent(entry(context))
            .putExtra(SLOT, slot.name()).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification notice = new Notification.Builder(context, CHANNEL).setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(slot.label + " briefing").setContentText("Open ECHO to see your upcoming reminders.")
            .setVisibility(Notification.VISIBILITY_PRIVATE).setAutoCancel(true).setContentIntent(open).build();
        manager.notify(slot.id, notice);
    }
}
