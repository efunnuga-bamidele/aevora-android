package org.aevora.pocket;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.time.format.DateTimeParseException;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.aevora.pocket.tools.AlarmTool;

/** Parses requested routine reminder times without asking a model to infer a date. */
final class RoutineReminderRequest {
    private static final Pattern COMMAND = Pattern.compile("(?i)^(?:please +)?"
        + "(?:remind me to run(?: routine)?|set a reminder for routine)(?: +(.+))?$");
    private static final Pattern NAME_AND_DAYS = Pattern.compile("(?i)^(.+) +"
        + "(today|tomorrow|[0-9]{4}-[0-9]{2}-[0-9]{2}|every +.+|daily|weekdays|weekends)$");
    private static final Pattern NAME_AND_DATE = Pattern.compile("(?i)^(.+) +(on +[0-9]{4}-[0-9]{2}-[0-9]{2})$");
    private static final Pattern CLOCK_SEPARATOR = Pattern.compile("(?i) +at +");
    private static final int WEEKDAYS = 31, WEEKENDS = RoutineTime.EVERY_DAY ^ WEEKDAYS;
    private static final String WHEN_HINT = "Add today, tomorrow, a date like 2027-02-18, or a repeat like every Monday, followed by a time.";

    final String name;
    private final String days, clock;

    private RoutineReminderRequest(String name, String days, String clock) {
        this.name = name;
        this.days = days;
        this.clock = clock;
    }

    static RoutineReminderRequest read(String text) {
        String cleaned = text.trim().replaceAll("[ \\t]+", " ").replaceFirst("[.!?]+$", "");
        Matcher intent = COMMAND.matcher(cleaned);
        if (!intent.matches()) return null;
        String rest = intent.group(1) == null ? "" : intent.group(1).trim();
        Matcher separator = CLOCK_SEPARATOR.matcher(rest);
        int split = -1, timeStart = -1;
        while (separator.find()) {
            split = separator.start();
            timeStart = separator.end();
        }
        String beforeTime = split < 0 ? rest : rest.substring(0, split);
        Matcher schedule = NAME_AND_DATE.matcher(beforeTime);
        if (!schedule.matches()) {
            schedule = NAME_AND_DAYS.matcher(beforeTime);
            if (!schedule.matches()) return new RoutineReminderRequest(beforeTime, "", "");
        }
        return new RoutineReminderRequest(schedule.group(1), schedule.group(2).toLowerCase(Locale.ROOT),
            timeStart < 0 ? "" : rest.substring(timeStart));
    }

    RoutineTime time(ZonedDateTime now) {
        if (days.isEmpty() || clock.isEmpty()) throw new IllegalArgumentException(WHEN_HINT);
        LocalTime parsed = AlarmTool.parseTime(clock);
        int minute = parsed.getHour() * 60 + parsed.getMinute();
        switch (days) {
            case "today": return RoutineTime.once(now.toLocalDate(), minute, now);
            case "tomorrow": return RoutineTime.once(now.toLocalDate().plusDays(1), minute, now);
            case "daily": case "every day": return new RoutineTime(minute, RoutineTime.EVERY_DAY);
            case "weekdays": case "every weekday": return new RoutineTime(minute, WEEKDAYS);
            case "weekends": case "every weekend": return new RoutineTime(minute, WEEKENDS);
            default:
                if (days.startsWith("every ")) return new RoutineTime(minute, dayMask(days.substring("every ".length())));
                try { return RoutineTime.once(LocalDate.parse(days.replaceFirst("^on +", "")), minute, now); }
                catch (DateTimeParseException error) { throw new IllegalArgumentException("Use a valid date such as 2027-02-18."); }
        }
    }

    private static int dayMask(String names) {
        int mask = 0;
        for (String item : names.replaceAll(",? +and +", ",").split(",", -1)) {
            try { mask |= 1 << (DayOfWeek.valueOf(item.trim().toUpperCase(Locale.ROOT)).getValue() - 1); }
            catch (IllegalArgumentException error) {
                throw new IllegalArgumentException("Use full day names, such as every Monday and Wednesday.");
            }
        }
        return mask;
    }
}
