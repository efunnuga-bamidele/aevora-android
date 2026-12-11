package org.aevora.pocket;

/** PC tests for the Android-free streaming rules in {@link ReplyStream}. */
public final class ReplyStreamTests {
    private static int passed;

    public static void main(String[] args) {
        stableEndCoversFinishedParagraphsOnly();
        stableEndWaitsForOpenCodeFence();
        stableEndIncludesClosedCodeFence();
        throttleCapsUpdatesAtTwentyASecond();
        endingsAreDistinct();
        System.out.println(passed + " reply stream checks passed");
    }

    private static void stableEndCoversFinishedParagraphsOnly() {
        equal(0, ReplyStream.stableEnd(""), "empty reply has no finished block");
        equal(0, ReplyStream.stableEnd("One line still being written"), "unfinished first paragraph");
        equal(0, ReplyStream.stableEnd("First line\nsecond line"), "single newline does not end a block");
        String text = "First paragraph.\n\nSecond, unfinished";
        equal("First paragraph.\n\n".length(), ReplyStream.stableEnd(text), "blank line ends a block");
        String two = "A\n\nB\n\nC is still";
        equal("A\n\nB\n\n".length(), ReplyStream.stableEnd(two), "last finished block wins");
    }

    private static void stableEndWaitsForOpenCodeFence() {
        String open = "Intro.\n\n```\nline one\n\nline two";
        equal("Intro.\n\n".length(), ReplyStream.stableEnd(open), "blank line inside an open fence is not a boundary");
    }

    private static void stableEndIncludesClosedCodeFence() {
        String closed = "```\ncode\n\nmore\n```\n\nAfter";
        equal("```\ncode\n\nmore\n```\n\n".length(), ReplyStream.stableEnd(closed), "closed fence becomes stable");
    }

    private static void throttleCapsUpdatesAtTwentyASecond() {
        equal(0L, ReplyStream.delayBeforeNextFrame(0, 1_000), "first frame is immediate");
        equal(50L, ReplyStream.delayBeforeNextFrame(1_000, 1_000), "same instant waits a full frame");
        equal(30L, ReplyStream.delayBeforeNextFrame(1_000, 1_020), "partial wait");
        equal(0L, ReplyStream.delayBeforeNextFrame(1_000, 1_050), "frame interval reached");
        int frames = 0;
        long last = 0;
        for (long now = 1; now <= 1_000; now++) {
            if (ReplyStream.delayBeforeNextFrame(last, now) == 0) { frames++; last = now; }
        }
        that(frames <= 20, "at most 20 frames a second, got " + frames);
        that(frames >= 19, "throttle still updates steadily, got " + frames);
    }

    private static void endingsAreDistinct() {
        String stopped = ReplyStream.ending(ReplyStream.Ending.STOPPED, "Half", null);
        String failed = ReplyStream.ending(ReplyStream.Ending.FAILED, "Half", "Engine error.");
        equal("Half\n\nReply stopped before it finished.", stopped, "stopped keeps written words");
        equal("Half\n\nReply failed before it finished. Engine error.", failed, "failure keeps written words");
        equal("Stopped", ReplyStream.ending(ReplyStream.Ending.STOPPED, null, null), "stopped before any words");
        equal("The model could not finish the reply.", ReplyStream.ending(ReplyStream.Ending.FAILED, " ", ""),
            "failure without detail");
        that(!stopped.equals(failed), "stopped and failed read differently");
    }

    private static void that(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
        passed++;
    }

    private static void equal(Object expected, Object actual, String what) {
        that(expected.equals(actual), what + ": expected " + expected + " but was " + actual);
    }
}
