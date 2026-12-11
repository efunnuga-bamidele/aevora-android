package org.aevora.pocket;

/** Android-free rules for showing a reply while it streams: block splitting, pacing and ending notes. */
final class ReplyStream {
    /** At most 20 screen updates a second while a reply streams. */
    static final long MIN_FRAME_MILLIS = 50;

    enum Ending { STOPPED, FAILED }

    private ReplyStream() {}

    /**
     * Length of the leading part of {@code text} made of finished blocks: everything up to and including
     * the last blank line that is outside an open code fence. That part can be styled once and reused.
     */
    static int stableEnd(String text) {
        int stable = 0;
        boolean fenced = false;
        int lineStart = 0;
        while (lineStart < text.length()) {
            int newline = text.indexOf('\n', lineStart);
            if (newline < 0) break;
            String line = text.substring(lineStart, newline).trim();
            if (line.startsWith("```") || line.startsWith("~~~")) {
                fenced = !fenced;
                if (!fenced) {
                    int next = newline + 1;
                    if (next < text.length() && text.charAt(next) == '\n') stable = next + 1;
                }
            } else if (!fenced && line.isEmpty() && lineStart > 0) {
                stable = newline + 1;
            }
            lineStart = newline + 1;
        }
        return stable;
    }

    /** Milliseconds to wait before the next screen update, given when the last one was shown. */
    static long delayBeforeNextFrame(long lastFrameMillis, long nowMillis) {
        if (lastFrameMillis <= 0 || nowMillis < lastFrameMillis) return 0;
        return Math.max(0, MIN_FRAME_MILLIS - (nowMillis - lastFrameMillis));
    }

    /** The text shown when a reply ends early, keeping any words already written. */
    static String ending(Ending ending, String partial, String failure) {
        boolean written = partial != null && !partial.trim().isEmpty();
        if (ending == Ending.STOPPED) return written ? partial + "\n\nReply stopped before it finished." : "Stopped";
        String reason = failure == null || failure.trim().isEmpty() ? "The model could not finish the reply." : failure.trim();
        return written ? partial + "\n\nReply failed before it finished. " + reason : reason;
    }
}
