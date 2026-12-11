package org.aevora.pocket.memory;

/** Who produced a memory item (CONTRACTS.md section 9). */
public enum MemoryOrigin {
    USER, USER_CONFIRMED, OBSERVED, BRAIN, SYSTEM;

    /** True when the person wrote or approved the item. */
    public boolean isUserBacked() { return this == USER || this == USER_CONFIRMED; }

    /** OBSERVED or BRAIN items written as PROFILE or PROCEDURAL wait for {@code confirm}. */
    public static boolean needsConfirmation(MemoryKind kind, MemoryOrigin origin) {
        return (kind == MemoryKind.PROFILE || kind == MemoryKind.PROCEDURAL)
            && (origin == OBSERVED || origin == BRAIN);
    }
}
