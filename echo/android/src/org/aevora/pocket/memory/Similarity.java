package org.aevora.pocket.memory;

import java.util.Set;

/** Token-set similarity used by consolidation to find near duplicates. */
public final class Similarity {
    public static final double NEAR_DUPLICATE = 0.85;

    private Similarity() {}

    /** |a ∩ b| / |a ∪ b|; 0 when both are empty. */
    public static double jaccard(Set<String> a, Set<String> b) {
        if (a.isEmpty() && b.isEmpty()) return 0;
        Set<String> small = a.size() <= b.size() ? a : b;
        Set<String> large = small == a ? b : a;
        int shared = 0;
        for (String token : small) if (large.contains(token)) shared++;
        return shared / (double) (a.size() + b.size() - shared);
    }

    public static boolean nearDuplicate(Set<String> a, Set<String> b) { return jaccard(a, b) >= NEAR_DUPLICATE; }

    /** Size test that lets callers skip pairs which cannot reach the threshold. */
    public static boolean sizesCompatible(int smaller, int larger) { return smaller >= NEAR_DUPLICATE * larger; }
}
