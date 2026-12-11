package org.aevora.pocket.memory;

/**
 * Conflict rule for bundle import: the higher version wins and ties keep the local copy.
 * A deletion is a tombstone whose version is one above the deleted item's, so it beats that
 * item everywhere but loses to a later edit.
 */
public final class BundleMerge {
    public enum Decision { APPLY, SKIP }

    private BundleMerge() {}

    /**
     * @param localVersion version of the local item or tombstone with the same id, 0 if none
     * @param incomingVersion version of the incoming item or tombstone
     */
    public static Decision decide(long localVersion, long incomingVersion) {
        if (incomingVersion < 1) throw new IllegalArgumentException("Bundle entry version must be positive");
        return incomingVersion > localVersion ? Decision.APPLY : Decision.SKIP;
    }

    public static long tombstoneVersion(long deletedItemVersion) { return Math.addExact(deletedItemVersion, 1); }
}
