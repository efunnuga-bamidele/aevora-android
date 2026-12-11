package org.aevora.pocket.memory;

/** Counts from a bundle import. */
public final class MergeReport {
    public final int applied;
    public final int skipped;

    public MergeReport(int applied, int skipped) {
        this.applied = applied;
        this.skipped = skipped;
    }
}
