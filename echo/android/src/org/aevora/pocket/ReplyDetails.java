package org.aevora.pocket;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

/** Android-free wording for the reply Details sheet. */
final class ReplyDetails {
    static final String UNKNOWN_PRODUCER = "Model not recorded for this reply";
    static final String NO_INPUTS = "No attachments, memory or other context";

    private ReplyDetails() {}

    static String producer(String recorded) {
        return recorded == null || recorded.trim().isEmpty() ? UNKNOWN_PRODUCER : recorded;
    }

    /** "Replied today at 14:05", "Replied 2 Dec 2026 at 09:30", or a not-recorded note for older replies. */
    static String time(long repliedAt, long now, TimeZone zone) {
        if (repliedAt <= 0) return "Reply time not recorded";
        SimpleDateFormat day = format("d MMM yyyy", zone), clock = format("HH:mm", zone);
        Date replied = new Date(repliedAt);
        String date = day.format(replied).equals(day.format(new Date(now))) ? "today" : day.format(replied);
        return "Replied " + date + " at " + clock.format(replied);
    }

    /** One line naming every input kind, so the sheet reads the same for live and restored replies. */
    static String inputs(List<String> context, int attachmentPages, int memorySources) {
        StringBuilder used = new StringBuilder();
        for (String kind : context) append(used, kind);
        if (attachmentPages > 0) append(used, count(attachmentPages, "attachment page"));
        if (memorySources > 0) append(used, count(memorySources, "memory source"));
        return used.length() == 0 ? NO_INPUTS : used.toString();
    }

    private static void append(StringBuilder used, String item) {
        if (used.length() > 0) used.append(" · ");
        used.append(item);
    }

    private static String count(int amount, String noun) {
        return amount + " " + noun + (amount == 1 ? "" : "s");
    }

    private static SimpleDateFormat format(String pattern, TimeZone zone) {
        SimpleDateFormat format = new SimpleDateFormat(pattern, Locale.UK);
        format.setTimeZone(zone);
        return format;
    }
}
