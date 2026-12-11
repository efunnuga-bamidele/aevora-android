package org.aevora.pocket.tools;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Opens one reviewed Calendar draft so the person can decide whether to save it. */
public final class CalendarDraftTool extends Tool {
    public static final String NAME = "phone.calendar.create";
    public static final String PLAN_NAME = "phone.calendar.request";
    public static final int SPECIFICATION_LIMIT = 180;
    public static final ToolSpec PLAN_SPEC = new ToolSpec(PLAN_NAME, "Draft an event in Calendar",
        Schema.object(Collections.singletonList("event"), "event", Schema.string(1, SPECIFICATION_LIMIT)),
        SideEffect.REVERSIBLE, Category.CREATE_EVENT, HandOff.TO_APP, NetworkUse.SENDS_DATA, true,
        args -> String.valueOf(args.get("event")), null);
    private static final DateTimeFormatter TYPED = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm", Locale.ROOT)
        .withResolverStyle(ResolverStyle.STRICT);
    private static final DateTimeFormatter DISPLAY = DateTimeFormatter.ofPattern("d MMM uuuu, HH:mm", Locale.UK);

    public interface Launcher { void open(Draft draft) throws ToolException; }
    public interface Resolver { CalendarDraftTool resolve(String specification) throws ToolException; }

    public static final class Draft {
        public final String title;
        public final long start, end;
        public final String summary;

        private Draft(String title, ZonedDateTime start, ZonedDateTime end) {
            this.title = title;
            this.start = start.toInstant().toEpochMilli();
            this.end = end.toInstant().toEpochMilli();
            this.summary = title + "\n\nStarts · " + DISPLAY.format(start) + "\nEnds · " + DISPLAY.format(end)
                + "\n" + start.getZone().getId();
        }
    }

    public static Draft parse(String title, String date, String minutes, ZoneId zone) {
        String clean = title.trim();
        if (clean.isEmpty() || clean.length() > 120 || clean.matches("(?s).*[\\p{Cc}\\p{Cf}].*"))
            throw new IllegalArgumentException("Enter an event title of up to 120 characters on one line.");
        LocalDateTime local;
        try { local = LocalDateTime.parse(date.trim(), TYPED); }
        catch (DateTimeParseException error) { throw new IllegalArgumentException("Use a date and time such as 2027-01-20 15:30."); }
        if (local.getYear() < 1 || local.getYear() > 9999) throw new IllegalArgumentException("Enter a year from 0001 to 9999.");
        List<ZoneOffset> offsets = zone.getRules().getValidOffsets(local);
        if (offsets.size() != 1) throw new IllegalArgumentException("Choose an unambiguous time outside the clock change.");
        String length = minutes.trim();
        if (!length.matches("[0-9]{1,4}")) throw new IllegalArgumentException("Enter a duration from 1 to 1,440 minutes.");
        int duration = Integer.parseInt(length);
        if (duration < 1 || duration > 1440) throw new IllegalArgumentException("Enter a duration from 1 to 1,440 minutes.");
        ZonedDateTime start = ZonedDateTime.ofLocal(local, zone, offsets.get(0));
        return new Draft(clean, start, start.plusMinutes(duration));
    }

    public static Draft planDraft(String specification, ZoneId zone) throws ToolException {
        String[] parts = specification.split("\\|", -1);
        if (parts.length != 3 || specification.codePoints().anyMatch(c -> Character.isISOControl(c)
                || Character.getType(c) == Character.LINE_SEPARATOR || Character.getType(c) == Character.PARAGRAPH_SEPARATOR))
            throw new ToolException(ToolException.INVALID_INPUT, "Use an event title, local time and duration separated by |.");
        try {
            return parse(parts[0], parts[1], parts[2], zone);
        } catch (IllegalArgumentException error) {
            throw new ToolException(ToolException.INVALID_INPUT, error.getMessage());
        }
    }

    public final String destination, label;
    public final Map<String, Object> arguments;
    private final Draft draft;
    private final Launcher launcher;

    public CalendarDraftTool(Draft draft, String destination, String component, String label, Launcher launcher) {
        super(new ToolSpec(NAME, "Draft an event in Calendar",
            Schema.object(Arrays.asList("title", "start", "end", "component"), "title", Schema.string(1, 120),
                "start", Schema.integer(Long.MIN_VALUE, Long.MAX_VALUE), "end", Schema.integer(Long.MIN_VALUE, Long.MAX_VALUE),
                "component", Schema.string(1, 512)), SideEffect.REVERSIBLE, Category.CREATE_EVENT, HandOff.TO_APP,
            NetworkUse.SENDS_DATA, true, args -> draft.summary, null));
        this.draft = draft;
        this.destination = destination;
        this.label = label;
        this.launcher = launcher;
        this.arguments = ToolArguments.snapshot(Schema.map("title", draft.title, "start", draft.start, "end", draft.end,
            "component", component));
    }

    @Override protected ToolResult perform(Map<String, Object> args) {
        if (!arguments.equals(args)) return ToolResult.failure(ToolException.GRANT_INVALID, "The calendar draft changed.");
        try {
            launcher.open(draft);
            return ToolResult.success("Calendar draft opened. Save it in Calendar when you’re ready.", Collections.emptyMap());
        } catch (ToolException error) {
            return ToolResult.failure(error.code, error.getMessage());
        }
    }
}
