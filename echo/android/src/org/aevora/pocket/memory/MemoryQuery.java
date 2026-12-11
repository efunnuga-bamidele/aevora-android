package org.aevora.pocket.memory;

import java.util.Collection;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/** A memory search. Times are epoch milliseconds on {@code createdAt}; null means unbounded. */
public final class MemoryQuery {
    public static final int DEFAULT_LIMIT = 8;

    public final String text;
    public final Set<MemoryKind> kinds;
    public final List<String> entities;
    public final Long from;
    public final Long to;
    public final int limit;

    public MemoryQuery(String text, Collection<MemoryKind> kinds, Collection<String> entities,
                       Long from, Long to, int limit) {
        if (limit < 1) throw new IllegalArgumentException("Limit must be positive");
        this.text = text == null ? "" : text;
        this.kinds = kinds == null || kinds.isEmpty() ? EnumSet.allOf(MemoryKind.class) : EnumSet.copyOf(kinds);
        this.entities = Values.list(entities);
        this.from = from;
        this.to = to;
        this.limit = limit;
    }

    /** All kinds, no entity or time filters, default limit. */
    public static MemoryQuery of(String text) { return new MemoryQuery(text, null, null, null, null, DEFAULT_LIMIT); }
}
