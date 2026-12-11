package org.aevora.pocket.memory;

import java.util.ArrayList;
import java.util.List;

/**
 * Splits a document into passages of at most {@code target} characters, preferring sentence and
 * then word boundaries, with roughly {@code overlap} characters repeated between neighbours.
 * Whitespace is collapsed to single spaces first.
 */
public final class PassageSplitter {
    public static final int TARGET = 800;
    public static final int OVERLAP = 150;

    private PassageSplitter() {}

    public static List<String> split(String text) { return split(text, TARGET, OVERLAP); }

    public static List<String> split(String text, int target, int overlap) {
        if (target < 50 || overlap < 0 || overlap >= target / 2) {
            throw new IllegalArgumentException("Overlap must be under half of a target of at least 50");
        }
        List<String> passages = new ArrayList<>();
        String clean = text == null ? "" : text.replaceAll("\\s+", " ").trim();
        int length = clean.length();
        int start = 0;
        while (start < length) {
            int end = Math.min(length, start + target);
            if (end < length) end = boundary(clean, start + target / 2, end);
            String passage = clean.substring(start, end).trim();
            if (!passage.isEmpty()) passages.add(passage);
            if (end >= length) break;
            int next = Math.max(start + 1, end - overlap);
            while (next < end && clean.charAt(next - 1) != ' ') next++;
            start = next;
        }
        return passages;
    }

    /** Best cut in (min, max]: after a sentence end, else at a space, else a hard cut at max. */
    private static int boundary(String text, int min, int max) {
        for (int i = max; i > min; i--) {
            char before = text.charAt(i - 1);
            if (text.charAt(i) == ' ' && (before == '.' || before == '!' || before == '?')) return i;
        }
        for (int i = max; i > min; i--) if (text.charAt(i) == ' ') return i;
        return max;
    }
}
