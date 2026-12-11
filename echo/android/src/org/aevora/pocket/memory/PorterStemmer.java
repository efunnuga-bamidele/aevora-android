package org.aevora.pocket.memory;

/** The Porter (1980) English suffix stripper for lower-case ASCII words; other words pass through. */
public final class PorterStemmer {
    private static final String[][] STEP2 = {
        {"ational", "ate"}, {"tional", "tion"}, {"enci", "ence"}, {"anci", "ance"}, {"izer", "ize"},
        {"abli", "able"}, {"alli", "al"}, {"entli", "ent"}, {"eli", "e"}, {"ousli", "ous"},
        {"ization", "ize"}, {"ation", "ate"}, {"ator", "ate"}, {"alism", "al"}, {"iveness", "ive"},
        {"fulness", "ful"}, {"ousness", "ous"}, {"aliti", "al"}, {"iviti", "ive"}, {"biliti", "ble"},
    };
    private static final String[][] STEP3 = {
        {"icate", "ic"}, {"ative", ""}, {"alize", "al"}, {"iciti", "ic"}, {"ical", "ic"}, {"ful", ""}, {"ness", ""},
    };
    private static final String[] STEP4 = {
        "al", "ance", "ence", "er", "ic", "able", "ible", "ant", "ement", "ment", "ent", "ion", "ou", "ism",
        "ate", "iti", "ous", "ive", "ize",
    };

    private PorterStemmer() {}

    public static String stem(String word) {
        if (word.length() <= 2) return word;
        for (int i = 0; i < word.length(); i++) {
            char c = word.charAt(i);
            if (c < 'a' || c > 'z') return word;
        }
        StringBuilder b = new StringBuilder(word);
        step1a(b);
        step1b(b);
        if (ends(b, "y") && hasVowel(b, b.length() - 1)) b.setCharAt(b.length() - 1, 'i');
        replaceFirst(b, STEP2, 0);
        replaceFirst(b, STEP3, 0);
        step4(b);
        step5(b);
        return b.toString();
    }

    private static void step1a(StringBuilder b) {
        if (ends(b, "sses") || ends(b, "ies")) b.setLength(b.length() - 2);
        else if (!ends(b, "ss") && ends(b, "s")) b.setLength(b.length() - 1);
    }

    private static void step1b(StringBuilder b) {
        if (ends(b, "eed")) {
            if (measure(b, b.length() - 3) > 0) b.setLength(b.length() - 1);
            return;
        }
        int cut = ends(b, "ed") ? 2 : ends(b, "ing") ? 3 : 0;
        if (cut == 0 || !hasVowel(b, b.length() - cut)) return;
        b.setLength(b.length() - cut);
        int n = b.length();
        if (ends(b, "at") || ends(b, "bl") || ends(b, "iz")) {
            b.append('e');
        } else if (doubleConsonant(b, n) && "lsz".indexOf(b.charAt(n - 1)) < 0) {
            b.setLength(n - 1);
        } else if (measure(b, n) == 1 && cvc(b, n)) {
            b.append('e');
        }
    }

    private static void replaceFirst(StringBuilder b, String[][] rules, int minMeasure) {
        for (String[] rule : rules) {
            if (!ends(b, rule[0])) continue;
            int stem = b.length() - rule[0].length();
            if (measure(b, stem) > minMeasure) {
                b.setLength(stem);
                b.append(rule[1]);
            }
            return;
        }
    }

    private static void step4(StringBuilder b) {
        for (String suffix : STEP4) {
            if (!ends(b, suffix)) continue;
            int stem = b.length() - suffix.length();
            boolean allowed = !suffix.equals("ion") || stem > 0 && "st".indexOf(b.charAt(stem - 1)) >= 0;
            if (allowed && measure(b, stem) > 1) b.setLength(stem);
            return;
        }
    }

    private static void step5(StringBuilder b) {
        if (ends(b, "e")) {
            int stem = b.length() - 1;
            int m = measure(b, stem);
            if (m > 1 || m == 1 && !cvc(b, stem)) b.setLength(stem);
        }
        int n = b.length();
        if (ends(b, "ll") && measure(b, n) > 1) b.setLength(n - 1);
    }

    private static boolean ends(StringBuilder b, String suffix) {
        int start = b.length() - suffix.length();
        if (start < 0) return false;
        for (int i = 0; i < suffix.length(); i++) if (b.charAt(start + i) != suffix.charAt(i)) return false;
        return true;
    }

    private static boolean consonant(StringBuilder b, int i) {
        char c = b.charAt(i);
        if ("aeiou".indexOf(c) >= 0) return false;
        if (c == 'y') return i == 0 || !consonant(b, i - 1);
        return true;
    }

    /** Number of vowel-consonant sequences in b[0, end). */
    private static int measure(StringBuilder b, int end) {
        int i = 0;
        int count = 0;
        while (i < end && consonant(b, i)) i++;
        while (i < end) {
            while (i < end && !consonant(b, i)) i++;
            if (i >= end) break;
            while (i < end && consonant(b, i)) i++;
            count++;
        }
        return count;
    }

    private static boolean hasVowel(StringBuilder b, int end) {
        for (int i = 0; i < end; i++) if (!consonant(b, i)) return true;
        return false;
    }

    private static boolean doubleConsonant(StringBuilder b, int end) {
        return end >= 2 && b.charAt(end - 1) == b.charAt(end - 2) && consonant(b, end - 1);
    }

    private static boolean cvc(StringBuilder b, int end) {
        return end >= 3 && consonant(b, end - 3) && !consonant(b, end - 2) && consonant(b, end - 1)
            && "wxy".indexOf(b.charAt(end - 1)) < 0;
    }
}
