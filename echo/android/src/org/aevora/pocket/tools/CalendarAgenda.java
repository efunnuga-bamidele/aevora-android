package org.aevora.pocket.tools;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;

/** One local calendar day. Android stores all-day events against UTC dates. */
public final class CalendarAgenda {
    public static final class Day {
        private final ZoneId zone;
        private final long localStart, localEnd, utcStart, utcEnd;

        public Day(LocalDate day, ZoneId zone) {
            LocalDate next = day.plusDays(1);
            this.zone = zone;
            localStart = startOfDay(day, zone);
            localEnd = startOfDay(next, zone);
            utcStart = startOfDay(day, ZoneOffset.UTC);
            utcEnd = startOfDay(next, ZoneOffset.UTC);
        }

        public long queryStart() { return Math.min(localStart, utcStart); }
        public long queryEnd() { return Math.max(localEnd, utcEnd); }

        public Event event(String title, long start, long end, boolean allDay) {
            long first = allDay ? utcStart : localStart;
            long next = allDay ? utcEnd : localEnd;
            if (first >= next || end < start || start >= next || (start < first && end <= first)) return null;
            String safe = title == null ? "" : title.replaceAll("[\\p{Cc}\\p{Cf}]", " ").replaceAll("\\s+", " ").trim();
            if (safe.isEmpty()) safe = "Untitled event";
            if (safe.codePointCount(0, safe.length()) > 160) safe = safe.substring(0, safe.offsetByCodePoints(0, 159)) + "…";
            return new Event(safe, allDay, start < first, Instant.ofEpochMilli(start).atZone(zone));
        }
    }

    public static final class Event {
        public final String title;
        public final boolean allDay, startedEarlier;
        public final ZonedDateTime start;

        Event(String title, boolean allDay, boolean startedEarlier, ZonedDateTime start) {
            this.title = title;
            this.allDay = allDay;
            this.startedEarlier = startedEarlier;
            this.start = start;
        }
    }

    private CalendarAgenda() {}

    private static long startOfDay(LocalDate day, ZoneId zone) {
        return day.atStartOfDay(zone).toInstant().toEpochMilli();
    }
}
