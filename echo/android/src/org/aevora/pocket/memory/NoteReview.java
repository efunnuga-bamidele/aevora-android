package org.aevora.pocket.memory;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Exact duplicate notes within one bounded review. */
public final class NoteReview {
    public static final int SCAN_LIMIT = 256;

    public static final class Pair {
        public final MemoryItem keep, duplicate;
        Pair(MemoryItem keep, MemoryItem duplicate) { this.keep = keep; this.duplicate = duplicate; }
    }

    public final List<Pair> duplicates;
    public final int scanned;
    public final boolean bounded;

    NoteReview(List<Pair> duplicates, int scanned, boolean bounded) {
        this.duplicates = Collections.unmodifiableList(new ArrayList<>(duplicates));
        this.scanned = scanned;
        this.bounded = bounded;
    }
}
