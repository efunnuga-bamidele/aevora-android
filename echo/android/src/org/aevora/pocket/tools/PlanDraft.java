package org.aevora.pocket.tools;

/** Prompt and constrained response format for the on-device action planner. */
public final class PlanDraft {
    public static final int REQUEST_LIMIT = 240;
    static final int MAX_STEPS = 5, EXPRESSION_LIMIT = 96;
    private static final java.util.regex.Pattern EXPLICIT_CALENDAR = java.util.regex.Pattern.compile(
        "(?iu)^(?:(?:draft|add|create|make|prepare)\\s+)?(?:a\\s+)?calendar\\s+(?:draft|event)\\s+"
            + "(?:called|named|titled)\\s+(.+?)\\s+(?:for|on)\\s+([0-9]{4}-[0-9]{2}-[0-9]{2})"
            + "(?:\\s+at)?\\s+([0-9]{2}:[0-9]{2})\\s+for\\s+([0-9]{1,4})\\s*(?:minutes?|mins?)[.!]?$");

    public static String grammar(boolean routine) {
        return "root ::= ws (draft | unsupported) ws\n"
        + "draft ::= \"{\" ws \"\\\"steps\\\"\" ws \":\" ws \"[\" ws sequence ws \"]\" ws \"}\"\n"
        + "unsupported ::= \"{\" ws \"\\\"unsupported\\\"\" ws \":\" ws \"true\" ws \"}\"\n"
        + (routine ? "sequence ::= step (ws \",\" ws step){0," + (MAX_STEPS - 1) + "}\n"
            + "step ::= calc | handoff\n"
            : "sequence ::= handoff | calc (ws \",\" ws calc){0," + (MAX_STEPS - 2) + "} (ws \",\" ws (calc | handoff))?\n")
        + "handoff ::= timer" + (routine ? " | app | alarm | map | calendar" : "") + "\n"
        + "calc ::= \"{\" ws \"\\\"calculate\\\"\" ws \":\" ws \"\\\"\" "
            + (routine ? "([0-9+*/().^% -] | \"{\" name \"}\")" : "[0-9+*/().^% -]")
            + "{1," + EXPRESSION_LIMIT + "} \"\\\"\" ws \"}\"\n"
        + "timer ::= \"{\" ws (\"\\\"timerSeconds\\\"\" ws \":\" ws [1-9] [0-9]{0,4}"
            + (routine ? " | \"\\\"timerInput\\\"\" ws \":\" ws \"\\\"\" name \"\\\"\"" : "")
            + ") ws \"}\"\n"
        + (routine ? "name ::= [a-z] [a-z0-9_]{0,23}\n"
            + "app ::= \"{\" ws \"\\\"openApp\\\"\" ws \":\" ws \"\\\"\" [^\"\\x00-\\x1f\\\\]{1,100} \"\\\"\" ws \"}\"\n"
            + "alarm ::= \"{\" ws \"\\\"alarm\\\"\" ws \":\" ws \"\\\"\" [^\"\\x00-\\x1f\\\\]{1,"
            + AlarmTool.SPECIFICATION_LIMIT + "} \"\\\"\" ws \"}\"\n"
            + "map ::= \"{\" ws \"\\\"map\\\"\" ws \":\" ws \"\\\"\" [^\"\\x00-\\x1f\\\\]{1,"
            + MapHandoffTool.SPECIFICATION_LIMIT + "} \"\\\"\" ws \"}\"\n"
            + "calendar ::= \"{\" ws \"\\\"calendar\\\"\" ws \":\" ws \"\\\"\" [^\"\\x00-\\x1f\\\\]{1,"
            + CalendarDraftTool.SPECIFICATION_LIMIT + "} \"\\\"\" ws \"}\"\n" : "")
        + "ws ::= [ \\t\\n\\r]{0,2}\n";
    }

    private PlanDraft() {}

    public static String explicitCalendar(String request) {
        java.util.regex.Matcher match = EXPLICIT_CALENDAR.matcher(request.trim());
        if (!match.matches()) return null;
        String title = match.group(1).trim();
        if (title.length() > 1 && title.startsWith("\"") && title.endsWith("\""))
            title = title.substring(1, title.length() - 1);
        String event = title + " | " + match.group(2) + " " + match.group(3) + " | " + match.group(4);
        return "{\"steps\":[{\"calendar\":" + Json.quote(event) + "}]}";
    }

    public static String instructions(boolean clockAvailable, boolean alarmAvailable, boolean mapsAvailable,
                                      boolean calendarAvailable, boolean routine) {
        return "Translate the user request into a JSON draft for an action review. Output only the JSON. "
            + "Use up to " + MAX_STEPS + " ordered steps. The only supported steps are arithmetic calculations"
            + (routine ? " and opening installed apps"
                + (clockAvailable ? ", starting Clock timers" : "")
                + (alarmAvailable ? ", setting Clock alarms" : "")
                + (mapsAvailable ? ", map searches or directions" : "")
                + (calendarAvailable ? ", and drafting Calendar events." : ".")
                : clockAvailable ? " and at most one timer as the final step." : ".")
            + " Convert arithmetic words to symbols. Copy the operands exactly and do not compute the answer in advance. "
            + (clockAvailable ? "Convert an explicit timer duration to integer seconds. Use 1 to 86400 seconds. " : "")
            + (routine ? "When the user explicitly wants to enter a value during a run, make it an input. Preserve the requested input name using lowercase and underscores. In calculate, put each requested input inside braces. "
                + "Example: 'Ask for copies and multiply copies by 7' gives {\"steps\":[{\"calculate\":\"{copies}*7\"}]}. "
                + "To open an installed app, copy its exact name into openApp. Example: 'Open Calendar' gives {\"steps\":[{\"openApp\":\"Calendar\"}]}. "
                + (alarmAvailable ? "For an alarm use a 24-hour time, optional 'on weekdays', 'on weekends', 'on daily' or 'on Monday, Friday', and optional 'called label'. "
                    + "Example: 'Set a weekday alarm for 6:45 am named Gym' gives {\"steps\":[{\"alarm\":\"06:45 on weekdays called Gym\"}]}. "
                    + "Do not infer an ambiguous morning or evening time or convert a date into a day repeat. " : "")
                + (mapsAvailable ? "For a map search use {\"map\":\"show map for [place]\"}. For directions use {\"map\":\"[mode] directions from [origin] to [destination]\"}. "
                    + "Omit the mode or origin when absent. Copy all supplied place names and postcodes, and only use walking, driving, cycling or transit for mode. " : "")
                + (calendarAvailable ? "For a Calendar draft, copy the exact title the user supplied. Use {\"calendar\":\"TITLE | YYYY-MM-DD HH:MM | MINUTES\"}, replacing every placeholder. "
                    + "Use the supplied date, 24-hour time and duration in minutes. Require all fields. Do not guess missing or relative dates. " : "")
                + (clockAvailable ? "For a timer whose duration is asked for at each run, use {\"timerInput\":\"duration\"}. " : "") : "")
            + "If any requested action is unsupported, an essential unprovided number is required, or a step needs an earlier result as input, output {\"unsupported\":true}. "
            + "Never invent steps or numbers. "
            + "Example: 'Multiply 7 by 8, then find 50 minus 3' gives {\"steps\":[{\"calculate\":\"7*8\"},{\"calculate\":\"50-3\"}]}. "
            + (clockAvailable ? "Example: 'Calculate 18 divided by 3, then set a three minute timer' gives "
                + "{\"steps\":[{\"calculate\":\"18/3\"},{\"timerSeconds\":180}]}. " : "");
    }
}
