package org.aevora.pocket.memory;

/** Counts from a night-shift consolidation run. {@code complete} is false if the budget ran out. */
public final class ConsolidationReport {
    public final int merged;
    public final int decayed;
    public final int expiredWorking;
    public final boolean vacuumed;
    public final boolean complete;

    public ConsolidationReport(int merged, int decayed, int expiredWorking, boolean vacuumed, boolean complete) {
        this.merged = merged;
        this.decayed = decayed;
        this.expiredWorking = expiredWorking;
        this.vacuumed = vacuumed;
        this.complete = complete;
    }
}
