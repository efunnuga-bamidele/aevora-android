package org.aevora.pocket;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Android-free wording for inline action cards: the title, detail lines, single-verb button and next-step text. */
final class ActionCardText {
    static final String APP_NOT_INSTALLED = "APP_NOT_INSTALLED", GRANT_INVALID = "GRANT_INVALID", PHONE_ONLY = "PHONE_ONLY";

    enum Kind {
        MAP_SEARCH("Open map search"), DIRECTIONS("Open directions"), CALENDAR("Add to calendar"), ALARM("Set alarm"),
        DIAL("Open dialler"), SMS("Open message"), EMAIL("Open email draft");

        final String verb;
        Kind(String verb) { this.verb = verb; }
    }

    static final class Summary {
        final Kind kind;
        final String title;
        final List<String> lines;

        Summary(Kind kind, String title, List<String> lines) {
            this.kind = kind;
            this.title = title;
            this.lines = Collections.unmodifiableList(new ArrayList<>(lines));
        }

        Summary withTargetPackage(String packageName) {
            List<String> fields = new ArrayList<>(lines);
            fields.add("Android app · " + packageName);
            return new Summary(kind, title, fields);
        }

        String verb() { return kind.verb; }

        /** Announces purpose and destination. TalkBack reads each detail as its own element. */
        String spoken() { return kind.verb + ". " + title; }
    }

    private ActionCardText() {}

    static Summary map(String place, String origin, String mode, boolean directions, String app) {
        List<String> lines = new ArrayList<>();
        if (directions) {
            lines.add("From · " + (blank(origin) ? "Your location or choose in Maps" : origin.trim()));
            lines.add("Travel mode · " + (blank(mode) ? "Choose in Maps" : mode.trim()));
        }
        lines.add("Opens in " + app);
        return new Summary(directions ? Kind.DIRECTIONS : Kind.MAP_SEARCH,
            (directions ? "Directions to " : "Map search for ") + place.trim(), lines);
    }

    /** {@code summary} is the calendar draft summary: title, blank line, then "Starts · …", "Ends · …" and the zone. */
    static Summary calendar(String title, String summary, String app) {
        List<String> lines = new ArrayList<>();
        String starts = "";
        String[] rows = summary.split("\n");
        for (int i = 1; i < rows.length; i++) {
            String row = rows[i].trim();
            if (row.isEmpty()) continue;
            if (starts.isEmpty() && row.startsWith("Starts · ")) starts = row.substring("Starts · ".length());
            else lines.add(row);
        }
        lines.add("Opens in " + app + " to edit and save");
        return new Summary(Kind.CALENDAR, title.trim() + (starts.isEmpty() ? "" : " · " + starts), lines);
    }

    /** {@code summary} is the alarm summary: "HH:MM · repeat" with an optional "Label · …" line. */
    static Summary alarm(String summary, String app) {
        String[] rows = summary.split("\n");
        List<String> lines = new ArrayList<>();
        for (int i = 1; i < rows.length; i++) if (!rows[i].trim().isEmpty()) lines.add(rows[i].trim());
        lines.add("Opens in " + app);
        return new Summary(Kind.ALARM, "Alarm at " + rows[0].trim(), lines);
    }

    static Summary phone(String number, String message, boolean sms, String app) {
        List<String> lines = new ArrayList<>();
        if (sms) lines.add("Message · " + message);
        lines.add("Opens in " + app);
        return new Summary(sms ? Kind.SMS : Kind.DIAL, (sms ? "Message to " : "Call ") + number, lines);
    }

    static Summary email(String recipient, String subject, String message, String app) {
        List<String> lines = new ArrayList<>();
        lines.add("Subject · " + (blank(subject) ? "(none)" : subject));
        if (!blank(message)) lines.add("Message · " + message);
        lines.add("Opens in " + app + " for you to send");
        return new Summary(Kind.EMAIL, "Email to " + recipient, lines);
    }

    /** What the person can do after a failed handoff, given the tool's error code and message. */
    static String nextStep(Kind kind, String code, String message) {
        if (APP_NOT_INSTALLED.equals(code)) {
            switch (kind) {
                case MAP_SEARCH: case DIRECTIONS:
                    return "No maps app can open this — install Google Maps or choose another app.";
                case CALENDAR: return "No calendar app can open this — install or enable a calendar app, then ask again.";
                case ALARM: return "No Clock app can set this alarm — install or enable a Clock app, then ask again.";
                case DIAL: return "No dialler can open this — choose a default phone app in Android settings.";
                case SMS: return "No messaging app can open this — choose a default SMS app in Android settings.";
                default: return "No email app can open this — install an email app or choose another one.";
            }
        }
        if (PHONE_ONLY.equals(code)) return "Phone-only lock is on — turn it off, then ask again.";
        if (GRANT_INVALID.equals(code)) return "This approval ended — make the request again.";
        String reason = blank(message) ? "The app did not open." : message.trim();
        return reason + (reason.endsWith(".") ? "" : ".") + " Ask again, or open the app yourself.";
    }

    private static boolean blank(String text) { return text == null || text.trim().isEmpty(); }
}
