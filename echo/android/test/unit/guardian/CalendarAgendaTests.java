package org.aevora.pocket.guardian;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import org.aevora.pocket.tools.CalendarAgenda;

final class CalendarAgendaTests {
    static void filtersTimedAndAllDayEvents() {
        ZoneId zone = ZoneId.of("America/Los_Angeles");
        CalendarAgenda.Day sunday = new CalendarAgenda.Day(LocalDate.of(2026, 3, 8), zone);
        long start = millis("2026-03-08T08:00:00Z");
        long end = millis("2026-03-09T07:00:00Z");
        long utcStart = millis("2026-03-08T00:00:00Z");
        long utcEnd = millis("2026-03-09T00:00:00Z");
        Check.equal(utcStart, sunday.queryStart(), "include UTC all-day rows");
        Check.equal(end, sunday.queryEnd(), "spring DST ends the local day after 23 hours");
        Check.equal(null, sunday.event("Ends at dawn", start - 60_000, start, false), "previous events are excluded");
        Check.equal(null, sunday.event("Next day", end, end + 60_000, false), "next midnight is excluded");
        Check.equal(null, sunday.event("Invalid event", start + 60_000, start, false), "invalid range is excluded");
        Check.that(sunday.event("Spans midnight", start - 60_000, start + 60_000, false).startedEarlier, "spanning event");
        Check.equal("03:00", sunday.event("Breakfast", start + 7_200_000, start + 9_000_000, false)
            .start.toLocalTime().toString(), "display the local time after the DST switch");
        Check.that(sunday.event("All day", utcStart, utcEnd, true).allDay, "provider's UTC all-day instance");
        Check.equal(null, sunday.event("Next all-day event", utcEnd, utcEnd + 86_400_000, true), "UTC next day is excluded");
        Check.equal(null, sunday.event("Previous all-day event", utcStart - 86_400_000, utcStart, true), "UTC previous day is excluded");
        Check.equal("Untitled event", sunday.event(null, start, start, false).title, "instant event starts inside the day");
        Check.equal("Team sync today", sunday.event(" Team\nsync\u202e today ", start, end, false).title, "strip invisible title controls");
    }

    private static long millis(String instant) { return Instant.parse(instant).toEpochMilli(); }
}
