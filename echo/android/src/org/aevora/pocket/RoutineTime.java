package org.aevora.pocket;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;

/** One absolute instant or a weekly wall time using Monday through Sunday bits. */
final class RoutineTime {
    static final int EVERY_DAY = 127;
    final int minute, days;
    final long onceAt;

    RoutineTime(int minute, int days) {
        if (minute < 0 || minute >= 1440 || days <= 0 || days > EVERY_DAY)
            throw new IllegalArgumentException("Invalid routine reminder time");
        this.minute = minute;
        this.days = days;
        this.onceAt = -1;
    }

    private RoutineTime(long onceAt) {
        if (onceAt <= 0) throw new IllegalArgumentException("Invalid routine reminder time");
        this.minute = 0;
        this.days = 0;
        this.onceAt = onceAt;
    }

    static RoutineTime once(long instant) { return new RoutineTime(instant); }

    static RoutineTime once(LocalDate day, int minute, ZonedDateTime now) {
        LocalDateTime local = day.atTime(LocalTime.of(minute / 60, minute % 60));
        if (now.getZone().getRules().getValidOffsets(local).size() != 1)
            throw new IllegalArgumentException("Choose an unambiguous time outside the clock change.");
        long instant = local.atZone(now.getZone()).toInstant().toEpochMilli();
        if (instant <= now.toInstant().toEpochMilli())
            throw new IllegalArgumentException("Choose a date and time in the future.");
        return once(instant);
    }

    boolean isOnce() { return onceAt > 0; }

    boolean includes(LocalDate day) { return (days & (1 << (day.getDayOfWeek().getValue() - 1))) != 0; }

    ZonedDateTime at(LocalDate day, ZoneId zone) {
        return day.atTime(LocalTime.of(minute / 60, minute % 60)).atZone(zone);
    }

    boolean matchesWeeklyDelivery(LocalDate day, ZoneId zone, long when) {
        return !isOnce() && includes(day) && at(day, zone).toInstant().toEpochMilli() == when;
    }

    ZonedDateTime next(ZonedDateTime now, long lastDay) {
        LocalDate day = now.toLocalDate();
        if (lastDay >= day.toEpochDay()) day = LocalDate.ofEpochDay(lastDay + 1);
        for (; ; day = day.plusDays(1)) {
            if (includes(day)) {
                ZonedDateTime candidate = at(day, now.getZone());
                if (candidate.isAfter(now)) return candidate;
            }
        }
    }
}
