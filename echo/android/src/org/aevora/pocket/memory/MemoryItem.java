package org.aevora.pocket.memory;

import java.util.Collection;
import java.util.List;
import java.util.Set;

/** A stored memory. Label and taint are persisted and always returned with the item. */
public final class MemoryItem {
    public final String id;
    public final MemoryKind kind;
    public final String text;
    public final PrivacyLabel label;
    public final Set<String> taint;
    public final List<EntityRef> entities;
    public final List<Relation> relations;
    public final SourceRef source;
    public final MemoryOrigin origin;
    /** True while an OBSERVED or BRAIN PROFILE/PROCEDURAL item awaits the person's confirmation. */
    public final boolean pending;
    public final float importance;
    public final long createdAt;
    /** Null until the item is first returned by a search. */
    public final Long lastUsedAt;
    public final long version;

    public MemoryItem(String id, MemoryKind kind, String text, PrivacyLabel label, Collection<String> taint,
                      Collection<EntityRef> entities, Collection<Relation> relations, SourceRef source,
                      MemoryOrigin origin, boolean pending, float importance, long createdAt, Long lastUsedAt,
                      long version) {
        if (kind == null || label == null || origin == null) {
            throw new IllegalArgumentException("Kind, label and origin are required");
        }
        if (version < 1) throw new IllegalArgumentException("Version must be positive");
        this.id = Values.required(id, "Memory id");
        this.kind = kind;
        this.text = Values.required(text, "Memory text");
        this.label = label;
        this.taint = Values.set(taint);
        this.entities = Values.list(entities);
        this.relations = Values.list(relations);
        this.source = source;
        this.origin = origin;
        this.pending = pending;
        this.importance = Values.importance(importance);
        this.createdAt = createdAt;
        this.lastUsedAt = lastUsedAt;
        this.version = version;
    }
}
