package org.aevora.pocket;

import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Objects;

public final class RoutineReminderRequestTests {
    public static void recurringRemindersFollowTheNewLocalClock() {
        ZoneId lisbon = ZoneId.of("Europe/Lisbon"), berlin = ZoneId.of("Europe/Berlin");
        Instant start = Instant.parse("2026-12-07T07:00:00Z");
        RoutineTime monday = new RoutineTime(9 * 60, 1);
        ZonedDateTime scheduled = monday.next(start.atZone(lisbon), Long.MIN_VALUE);
        ZonedDateTime rescheduled = monday.next(start.atZone(berlin), Long.MIN_VALUE);
        equal(9, scheduled.getHour(), "original local hour");
        equal(9, rescheduled.getHour(), "new local hour");
        equal(Instant.parse("2026-12-07T08:00:00Z"), rescheduled.toInstant(), "new absolute time");
        long oldDelivery = scheduled.toInstant().toEpochMilli();
        long newDelivery = rescheduled.toInstant().toEpochMilli();
        equal(false, monday.matchesWeeklyDelivery(rescheduled.toLocalDate(), berlin, oldDelivery), "old delivery rejected");
        equal(true, monday.matchesWeeklyDelivery(rescheduled.toLocalDate(), berlin, newDelivery), "new delivery accepted");
        long deliveredDay = rescheduled.toLocalDate().toEpochDay();
        equal(14, monday.next(start.atZone(berlin), deliveredDay).getDayOfMonth(), "already delivered week does not repeat");
        RoutineTime once = RoutineTime.once(scheduled.toLocalDate(), 9 * 60, start.atZone(lisbon));
        equal(oldDelivery, once.onceAt, "one-time reminder keeps its absolute instant");
        equal(false, once.matchesWeeklyDelivery(rescheduled.toLocalDate(), berlin, newDelivery), "one-time reminder is separate");
    }

    public static void acceptsSpecificOneTimeAndWeeklyRequests() {
        ZoneId zone = ZoneId.of("Europe/Lisbon");
        ZonedDateTime now = ZonedDateTime.of(2026, 12, 3, 10, 0, 0, 0, zone);
        RoutineReminderRequest tomorrow = RoutineReminderRequest.read("Remind me to run routine Start work tomorrow at 9 a.m.");
        equal("Start work", tomorrow.name, "name and date stay separate");
        equal(Instant.parse("2026-12-04T09:00:00Z").toEpochMilli(), tomorrow.time(now).onceAt, "one-time tomorrow");
        RoutineReminderRequest absolute = RoutineReminderRequest.read("Set a reminder for routine Open at dawn on 2027-02-18 at noon.");
        equal("Open at dawn", absolute.name, "a routine name can contain at");
        equal(Instant.parse("2027-02-18T12:00:00Z").toEpochMilli(), absolute.time(now).onceAt, "explicit date");

        RoutineTime weekly = RoutineReminderRequest.read("Please remind me to run Start work every Monday, Wednesday, and Friday at 18:05").time(now);
        equal(21, weekly.days, "Monday, Wednesday and Friday");
        equal(1085, weekly.minute, "unchanged local clock time");
        equal(31, RoutineReminderRequest.read("Remind me to run routine Start work weekdays at 12 am").time(now).days, "weekdays");
        equal(null, RoutineReminderRequest.read("Remind me to call Jack tomorrow at 14:00"), "unrelated reminder stays outside this path");

        rejected("Remind me to run Start work today at 9 am", now, "in the future");
        rejected("Remind me to run Start work at 09:00", now, "Add today");
        rejected("Remind me to run Start work tomorrow at 9", now, "Use a time");
        rejected("Remind me to run Start work on 2027-02-30 at 09:00", now, "valid date");
        rejected("Remind me to run Start work every someday at 09:00", now, "full day names");
        ZonedDateTime spring = ZonedDateTime.of(2026, 3, 28, 12, 0, 0, 0, zone);
        rejected("Remind me to run Start work tomorrow at 01:30", spring, "unambiguous");
    }

    private static void rejected(String command, ZonedDateTime now, String expected) {
        try {
            RoutineReminderRequest.read(command).time(now);
            throw new AssertionError("Invalid reminder was accepted");
        } catch (IllegalArgumentException error) {
            if (!error.getMessage().contains(expected)) throw new AssertionError(error.getMessage());
        }
    }

    private static void equal(Object expected, Object actual, String note) {
        if (!Objects.equals(expected, actual)) throw new AssertionError(note + ": expected " + expected + ", got " + actual);
    }
}
