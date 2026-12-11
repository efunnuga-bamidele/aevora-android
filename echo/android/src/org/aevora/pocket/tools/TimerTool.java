package org.aevora.pocket.tools;

import java.util.Collections;
import java.util.Map;

/** Hands an explicitly approved timer to a pinned local Clock component. */
public final class TimerTool extends Tool {
    public static final String NAME = "phone.timer.set";
    public interface ClockHandoff {
        void open(int seconds) throws ToolException;
    }

    public final String destinationPackage;
    public final String destinationLabel;
    private final ClockHandoff clock;

    public TimerTool(String destinationPackage, String destinationLabel, ClockHandoff clock) {
        super(new ToolSpec(NAME, "Set a timer in Clock",
            Schema.object(Collections.singletonList("seconds"), "seconds", Schema.integer(1, 86_400)),
            SideEffect.REVERSIBLE, Category.CREATE_EVENT, HandOff.TO_APP, NetworkUse.NONE, true,
            args -> "Open " + destinationLabel + " with a timer for "
                + duration(((Number)args.get("seconds")).intValue()) + ".", null));
        this.destinationPackage = java.util.Objects.requireNonNull(destinationPackage);
        this.destinationLabel = java.util.Objects.requireNonNull(destinationLabel);
        this.clock = java.util.Objects.requireNonNull(clock);
    }

    public static int parseSeconds(String input) throws ToolException {
        java.util.regex.Matcher match = java.util.regex.Pattern
            .compile("(?i)^([0-9]{1,5})\\s*(s|sec(?:ond)?s?|m|min(?:ute)?s?|h|hr?s?|hours?)?[.!]?$")
            .matcher(input.trim());
        if (match.matches()) {
            int value = Integer.parseInt(match.group(1));
            String unit = match.group(2);
            char initial = unit == null ? 's' : Character.toLowerCase(unit.charAt(0));
            long seconds = (long)value * (initial == 'h' ? 3600 : initial == 'm' ? 60 : 1);
            if (seconds >= 1 && seconds <= 86_400) return (int)seconds;
        }
        throw new ToolException(ToolException.INVALID_INPUT,
            "Use a timer from 1 second to 24 hours, such as /timer 5m.");
    }

    static String duration(int seconds) {
        int minutes = seconds / 60;
        int remainder = seconds % 60;
        String result = minutes == 0 ? "" : minutes + (minutes == 1 ? " minute" : " minutes");
        if (remainder == 0) return result;
        if (minutes != 0) result += " ";
        return result + remainder + (remainder == 1 ? " second" : " seconds");
    }

    @Override protected ToolResult perform(Map<String, Object> args) {
        try {
            clock.open(((Number)args.get("seconds")).intValue());
            return ToolResult.success("Timer sent to " + destinationLabel + ".",
                Collections.singletonMap("seconds", args.get("seconds")));
        } catch (ToolException error) {
            return ToolResult.failure(error.code, error.getMessage());
        }
    }
}
