package org.aevora.pocket.memory;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Lower-cases, drops punctuation (apostrophes join, everything else splits), removes a short list
 * of English stop words and single letters, then stems with {@link PorterStemmer}.
 */
public final class Tokeniser {
    static final Set<String> STOP_WORDS = Collections.unmodifiableSet(new HashSet<String>(Arrays.asList(
        "a", "an", "and", "are", "as", "at", "be", "but", "by", "for", "from", "has", "have", "he", "her",
        "his", "i", "if", "in", "into", "is", "it", "its", "of", "on", "or", "our", "she", "so", "than",
        "that", "the", "their", "them", "then", "there", "these", "they", "this", "to", "was", "we", "were",
        "what", "when", "which", "who", "will", "with", "you", "your")));

    private Tokeniser() {}

    /** Normalised words, without stemming. */
    public static List<String> words(String text) {
        List<String> words = new ArrayList<>();
        if (text == null) return words;
        String lower = text.toLowerCase(Locale.ROOT);
        StringBuilder word = new StringBuilder();
        for (int i = 0; i < lower.length(); ) {
            int cp = lower.codePointAt(i);
            i += Character.charCount(cp);
            if (Character.isLetterOrDigit(cp)) word.appendCodePoint(cp);
            else if (cp != '\'' && cp != '’') flush(word, words);
        }
        flush(word, words);
        return words;
    }

    /** Stemmed index terms, in order, with repeats. */
    public static List<String> terms(String text) {
        List<String> terms = new ArrayList<>();
        for (String word : words(text)) terms.add(PorterStemmer.stem(word));
        return terms;
    }

    /** Each distinct term mapped to the first word that produced it (for "why" explanations). */
    public static Map<String, String> termWords(String text) {
        Map<String, String> map = new LinkedHashMap<>();
        for (String word : words(text)) {
            String term = PorterStemmer.stem(word);
            if (!map.containsKey(term)) map.put(term, word);
        }
        return map;
    }

    /** Term frequencies, in first-seen order. */
    public static Map<String, Integer> frequencies(String text) {
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (String term : terms(text)) {
            Integer seen = counts.get(term);
            counts.put(term, seen == null ? 1 : seen + 1);
        }
        return counts;
    }

    private static void flush(StringBuilder word, List<String> out) {
        if (word.length() == 0) return;
        String w = word.toString();
        word.setLength(0);
        boolean singleLetter = w.codePointCount(0, w.length()) == 1 && !Character.isDigit(w.codePointAt(0));
        if (!singleLetter && !STOP_WORDS.contains(w)) out.add(w);
    }
}
