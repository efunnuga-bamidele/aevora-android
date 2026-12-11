package org.aevora.pocket.guardian;

/** Outcome of a decision, declared in rising restrictiveness. */
public enum Effect {
    ALLOW, ASK_FIRST, BLOCK;

    public boolean moreRestrictiveThan(Effect other) {
        return ordinal() > other.ordinal();
    }

    public static Effect mostRestrictive(Effect a, Effect b) {
        return a.ordinal() >= b.ordinal() ? a : b;
    }
}
