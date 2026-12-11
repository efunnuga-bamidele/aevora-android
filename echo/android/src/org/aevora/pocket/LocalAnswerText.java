package org.aevora.pocket;

final class LocalAnswerText {
    private static final String THINK = "<think>", THOUGHT = "<|channel>thought", FOOTER = "[end of text]";

    static String visible(String text, boolean streaming) {
        String answer = text.trim();
        while (answer.startsWith(THINK) || answer.startsWith(THOUGHT)) {
            String close = answer.startsWith(THINK) ? "</think>" : "<channel|>";
            int end = answer.indexOf(close);
            if (end < 0) return "";
            answer = answer.substring(end + close.length()).trim();
        }
        if (streaming && (THINK.startsWith(answer) || THOUGHT.startsWith(answer))) return "";
        if (answer.endsWith(FOOTER)) return answer.substring(0, answer.length() - FOOTER.length()).trim();
        if (streaming) {
            int length = Math.min(answer.length(), FOOTER.length() - 1);
            for (; length > 0; length--) {
                if (answer.regionMatches(answer.length() - length, FOOTER, 0, length))
                    return answer.substring(0, answer.length() - length).trim();
            }
        }
        return answer;
    }
}
