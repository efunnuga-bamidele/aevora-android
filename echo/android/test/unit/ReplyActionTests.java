package org.aevora.pocket;

import java.util.Arrays;
import java.util.Collections;
import java.util.TimeZone;

/** PC tests for the reply action row: flow row breaking, Details wording and the unreadable-attachment message. */
public final class ReplyActionTests {
    private static int passed;
    private static final TimeZone LONDON = TimeZone.getTimeZone("Europe/London");

    public static void main(String[] args) {
        rowsKeepOrderAndFitWhenTheyCan();
        rowsWrapAtLargeFontScale();
        oversizedItemTakesItsOwnRow();
        emptyRowHasNoLines();
        detailsNameProducerOrSayItIsMissing();
        detailsFormatReplyTime();
        detailsListEveryInputKind();
        unreadableAttachmentNamesCapabilityAndFix();
        System.out.println(passed + " reply action checks passed");
    }

    private static void rowsKeepOrderAndFitWhenTheyCan() {
        int[] rows = FlowBreaks.rows(new int[]{80, 100, 90, 62}, 360, 8);
        equal("[0, 0, 0, 0]", Arrays.toString(rows), "four buttons fit one 360 px row");
        equal(1, FlowBreaks.rowCount(rows), "one row");
        equal("[0, 1, 2]", Arrays.toString(FlowBreaks.rows(new int[]{100, 100, 100}, 207, 8)),
            "gap counts towards the width");
        equal("[0, 0]", Arrays.toString(FlowBreaks.rows(new int[]{100, 100}, 208, 8)), "exact fit stays on the row");
    }

    private static void rowsWrapAtLargeFontScale() {
        // Copy, Read aloud, Try again, Details at 200% font scale on a 360 dp phone.
        int[] rows = FlowBreaks.rows(new int[]{150, 220, 210, 170}, 344, 8);
        equal("[0, 1, 2, 3]", Arrays.toString(rows), "each wide label wraps onto its own row");
        equal(4, FlowBreaks.rowCount(rows), "four rows");
        equal("[0, 0, 1, 1]", Arrays.toString(FlowBreaks.rows(new int[]{150, 180, 160, 170}, 344, 8)),
            "pairs share rows when they fit");
    }

    private static void oversizedItemTakesItsOwnRow() {
        equal("[0, 1, 2]", Arrays.toString(FlowBreaks.rows(new int[]{60, 900, 60}, 300, 8)),
            "a too-wide item is clamped onto a row of its own");
    }

    private static void emptyRowHasNoLines() {
        equal(0, FlowBreaks.rowCount(FlowBreaks.rows(new int[0], 300, 8)), "no buttons, no rows");
    }

    private static void detailsNameProducerOrSayItIsMissing() {
        equal("On this phone · Qwen3.5 4B", ReplyDetails.producer("On this phone · Qwen3.5 4B"), "recorded producer");
        equal(ReplyDetails.UNKNOWN_PRODUCER, ReplyDetails.producer(null), "older reply without provenance");
        equal(ReplyDetails.UNKNOWN_PRODUCER, ReplyDetails.producer(" "), "blank producer");
    }

    private static void detailsFormatReplyTime() {
        long replied = 1_796_306_700_000L; // 3 Dec 2026 14:05 UTC
        long sameDay = replied + 3_600_000L, nextWeek = replied + 7 * 86_400_000L;
        equal("Replied today at 14:05", ReplyDetails.time(replied, sameDay, LONDON), "same day says today");
        equal("Replied 3 Dec 2026 at 14:05", ReplyDetails.time(replied, nextWeek, LONDON), "older reply shows the date");
        long summer = 1_782_900_000_000L; // 1 Jul 2026 10:00 UTC, 11:00 in London
        equal("Replied 1 Jul 2026 at 11:00", ReplyDetails.time(summer, nextWeek, LONDON), "uses the local zone");
        equal("Reply time not recorded", ReplyDetails.time(0, sameDay, LONDON), "missing time");
    }

    private static void detailsListEveryInputKind() {
        equal(ReplyDetails.NO_INPUTS, ReplyDetails.inputs(Collections.<String>emptyList(), 0, 0), "nothing supplied");
        equal("Photo attachment · Saved context · 2 attachment pages · 1 memory source",
            ReplyDetails.inputs(Arrays.asList("Photo attachment", "Saved context"), 2, 1), "kinds then counts");
        equal("3 memory sources", ReplyDetails.inputs(Collections.<String>emptyList(), 0, 3), "memory only");
    }

    private static void unreadableAttachmentNamesCapabilityAndFix() {
        String swap = UnreadableAttachment.message(false, "Gemma 4 E2B", null);
        that(swap.startsWith("The active model cannot read this image. It needs a model with image input."), swap);
        that(swap.contains("Gemma 4 E2B on this phone can read it") && swap.contains("kept"), "offers the installed model");
        String component = UnreadableAttachment.message(true, null, "Gemma 4 E4B");
        that(component.contains("audio input") && component.contains("Add the audio component for Gemma 4 E4B"),
            component);
        String none = UnreadableAttachment.message(true, null, null);
        that(none.endsWith("Install a model with audio input in Model settings."), none);
        that(!none.equals("Activate a model and its compatible media component in Model settings."),
            "distinct from the generic setup message");
    }

    private static void equal(Object expected, Object actual, String what) {
        that(expected.equals(actual), what + ": expected <" + expected + "> but was <" + actual + ">");
    }

    private static void that(boolean condition, String what) {
        if (!condition) throw new AssertionError(what);
        passed++;
    }
}
