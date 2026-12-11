package org.aevora.pocket.tools;

import java.time.DayOfWeek;
import java.time.LocalTime;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Hands one explicitly reviewed alarm to Clock. */
public final class AlarmTool extends Tool {
    public static final String NAME = "phone.alarm.set";
    public static final int SPECIFICATION_LIMIT = 180;
    public static final ToolSpec PLAN_SPEC = new ToolSpec(NAME, "Set an alarm in Clock",
        Schema.object(Collections.singletonList("alarm"), "alarm", Schema.string(1, SPECIFICATION_LIMIT)),
        SideEffect.REVERSIBLE, Category.CREATE_EVENT, HandOff.TO_APP, NetworkUse.NONE, true,
        args -> String.valueOf(args.get("alarm")), null);
    private static final Pattern TIME = Pattern.compile("(?i)([0-9]{1,2})(?::([0-9]{2}))?\\s*([ap]\\.?m\\.?)?");
    private static final String TIME_HINT = "Use a time such as 07:30, 7:30 am or noon.";

    public interface Launcher { void open(Alarm alarm) throws ToolException; }
    public interface Resolver { AlarmTool resolve(Alarm alarm) throws ToolException; }

    public static final class Alarm {
        public final int hour, minute;
        public final List<Integer> days;
        public final String label, summary;

        private Alarm(LocalTime time, List<Integer> days, String repeat, String label) {
            this.hour = time.getHour();
            this.minute = time.getMinute();
            this.days = Collections.unmodifiableList(new ArrayList<>(days));
            this.label = label;
            this.summary = String.format(Locale.ROOT, "%02d:%02d · %s", hour, minute, repeat)
                + (label.isEmpty() ? "" : "\nLabel · " + label);
        }
    }

    public static Alarm parse(String text) {
        String[] labelled = text.trim().split("(?i)\\s+called\\s+", 2);
        String name = labelled.length == 2 ? labelled[1].trim() : "";
        if (name.length() > 80 || name.matches("(?s).*[\\p{Cc}\\p{Cf}].*"))
            throw new IllegalArgumentException("Use an alarm label of up to 80 characters on one line.");
        String[] repeating = labelled[0].split("(?i)\\s+on\\s+", 2);
        LocalTime time = parseTime(repeating[0].trim());
        String repeat = repeating.length == 1 ? "" : repeating[1].trim().toLowerCase(Locale.ROOT);
        if (repeat.isEmpty()) return new Alarm(time, Collections.emptyList(), "One-time alarm", name);
        if (repeat.equals("weekdays")) return new Alarm(time, Arrays.asList(2, 3, 4, 5, 6), "Weekdays", name);
        if (repeat.equals("weekends")) return new Alarm(time, Arrays.asList(1, 7), "Weekends", name);
        if (repeat.equals("daily") || repeat.equals("every day"))
            return new Alarm(time, Arrays.asList(1, 2, 3, 4, 5, 6, 7), "Every day", name);
        LinkedHashSet<DayOfWeek> days = new LinkedHashSet<>();
        try {
            for (String day : repeat.split(",", -1)) days.add(DayOfWeek.valueOf(day.trim().toUpperCase(Locale.ROOT)));
        } catch (IllegalArgumentException error) {
            throw new IllegalArgumentException("Use weekdays, weekends, daily, or comma-separated day names.");
        }
        List<Integer> calendarDays = new ArrayList<>();
        List<String> names = new ArrayList<>();
        for (DayOfWeek day : days) {
            calendarDays.add(day.getValue() % 7 + 1);
            names.add(day.getDisplayName(TextStyle.FULL, Locale.UK));
        }
        return new Alarm(time, calendarDays, String.join(", ", names), name);
    }

    public static LocalTime parseTime(String text) {
        if (text.equalsIgnoreCase("noon")) return LocalTime.NOON;
        if (text.equalsIgnoreCase("midnight")) return LocalTime.MIDNIGHT;
        Matcher match = TIME.matcher(text);
        if (!match.matches() || match.group(2) == null && match.group(3) == null)
            throw new IllegalArgumentException(TIME_HINT);
        int hour = Integer.parseInt(match.group(1));
        int minute = match.group(2) == null ? 0 : Integer.parseInt(match.group(2));
        if (match.group(3) != null) {
            if (hour < 1 || hour > 12) throw new IllegalArgumentException(TIME_HINT);
            hour = hour % 12 + (Character.toLowerCase(match.group(3).charAt(0)) == 'p' ? 12 : 0);
        }
        if (hour > 23 || minute > 59) throw new IllegalArgumentException(TIME_HINT);
        return LocalTime.of(hour, minute);
    }

    public final String destination, label;
    public final Map<String, Object> arguments;
    private final Alarm alarm;
    private final Launcher launcher;

    public AlarmTool(String destination, String component, String label, Alarm alarm, Launcher launcher) {
        super(new ToolSpec(NAME, "Set an alarm in Clock",
            Schema.object(Arrays.asList("hour", "minute", "days", "label", "component"), "hour", Schema.integer(0, 23),
                "minute", Schema.integer(0, 59), "days", Schema.array(Schema.integer(1, 7), 7),
                "label", Schema.string(0, 80), "component", Schema.string(1, 512)), SideEffect.REVERSIBLE,
            Category.CREATE_EVENT, HandOff.TO_APP, NetworkUse.NONE, true, args -> alarm.summary, null));
        this.destination = destination;
        this.label = label;
        this.alarm = alarm;
        this.launcher = launcher;
        this.arguments = ToolArguments.snapshot(Schema.map("hour", alarm.hour, "minute", alarm.minute, "days", alarm.days,
            "label", alarm.label, "component", component));
    }

    @Override protected ToolResult perform(Map<String, Object> args) {
        if (!arguments.equals(args)) return ToolResult.failure(ToolException.GRANT_INVALID, "The reviewed alarm changed.");
        try {
            launcher.open(alarm);
            return ToolResult.success("Alarm request sent to " + label + ".", Collections.emptyMap());
        } catch (ToolException error) {
            return ToolResult.failure(error.code, error.getMessage());
        }
    }
}
