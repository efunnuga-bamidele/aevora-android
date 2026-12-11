package org.aevora.pocket.memory;

/** Counts from a forget call. Index entries are keyword-index rows. */
public final class ForgetReport {
    public final int removedItems;
    public final int removedIndexEntries;

    public ForgetReport(int removedItems, int removedIndexEntries) {
        this.removedItems = removedItems;
        this.removedIndexEntries = removedIndexEntries;
    }
}
