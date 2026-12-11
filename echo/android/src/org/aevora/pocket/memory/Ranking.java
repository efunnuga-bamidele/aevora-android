package org.aevora.pocket.memory;

import java.util.List;
import java.util.Locale;

/** BM25 term scoring plus the importance, recency and entity boosts used by memory search. */
public final class Ranking {
    public static final double K1 = 1.2;
    public static final double B = 0.75;
    public static final long HALF_LIFE_MILLIS = 30L * 24 * 60 * 60 * 1000;
    public static final double ENTITY_WEIGHT = 1.5;
    private static final long DAY_MILLIS = 24L * 60 * 60 * 1000;

    private Ranking() {}

    /** BM25 inverse document frequency (non-negative form). */
    public static double idf(int docCount, int docFreq) {
        return Math.log(1 + (docCount - docFreq + 0.5) / (docFreq + 0.5));
    }

    /** One query term's BM25 contribution to one document. */
    public static double bm25(int tf, int docLength, double avgDocLength, int docCount, int docFreq) {
        if (tf <= 0 || docFreq <= 0) return 0;
        double avg = avgDocLength > 0 ? avgDocLength : Math.max(1, docLength);
        double norm = tf * (K1 + 1) / (tf + K1 * (1 - B + B * docLength / avg));
        return idf(docCount, docFreq) * norm;
    }

    /** 1.0 for brand new, 0.5 after one half-life (30 days). */
    public static double recency(long ageMillis) {
        return Math.pow(0.5, Math.max(0, ageMillis) / (double) HALF_LIFE_MILLIS);
    }

    /**
     * Final score: (BM25 + entity bonus) scaled by importance (0.5x to 1.5x) and recency (0.5x to 1x).
     */
    public static double combine(double bm25, float importance, long ageMillis, int entityMatches) {
        double base = bm25 + ENTITY_WEIGHT * entityMatches;
        return base * (0.5 + importance) * (0.5 + 0.5 * recency(ageMillis));
    }

    /** A short UK English explanation, for example: Matched “tea”; entity Sam; importance 0.8; last used 3 days ago. */
    public static String why(List<String> matchedWords, List<String> matchedEntities, float importance, long ageMillis) {
        StringBuilder out = new StringBuilder();
        if (!matchedWords.isEmpty()) out.append("Matched ").append(quoted(matchedWords));
        if (!matchedEntities.isEmpty()) {
            if (out.length() > 0) out.append("; ");
            out.append(matchedEntities.size() == 1 ? "entity " : "entities ").append(String.join(", ", matchedEntities));
        }
        if (out.length() > 0) out.append("; ");
        out.append(String.format(Locale.UK, "importance %.1f; ", importance));
        long days = Math.max(0, ageMillis) / DAY_MILLIS;
        out.append(days == 0 ? "used or added today" : days == 1 ? "last used 1 day ago" : "last used " + days + " days ago");
        return out.toString();
    }

    private static String quoted(List<String> words) {
        StringBuilder out = new StringBuilder();
        for (String word : words) {
            if (out.length() > 0) out.append(", ");
            out.append('“').append(word).append('”');
        }
        return out.toString();
    }
}
