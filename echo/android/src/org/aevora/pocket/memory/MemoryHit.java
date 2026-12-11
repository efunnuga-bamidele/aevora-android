package org.aevora.pocket.memory;

/** A search result with its score and a short explanation of why it matched. */
public final class MemoryHit {
    public final MemoryItem item;
    public final double score;
    public final String why;

    public MemoryHit(MemoryItem item, double score, String why) {
        this.item = item;
        this.score = score;
        this.why = why;
    }
}
