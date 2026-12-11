package org.aevora.pocket.memory;

/** Mirrors {@code PrivacyLabel} in CONTRACTS.md section 2.4. */
public enum PrivacyLabel {
    PUBLIC(0), PERSONAL(1), PRIVATE(2), NEVER_LEAVES(3);

    public final int rank;

    PrivacyLabel(int rank) { this.rank = rank; }

    /** Labels only grow: the higher-ranked of the two. */
    public static PrivacyLabel max(PrivacyLabel a, PrivacyLabel b) { return a.rank >= b.rank ? a : b; }
}
