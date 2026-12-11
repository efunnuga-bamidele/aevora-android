package org.aevora.pocket.memory;

import java.util.Collection;
import java.util.List;
import java.util.Set;

/** A memory to be written. Importance defaults to {@link #DEFAULT_IMPORTANCE} when null. */
public final class MemoryDraft {
    public static final float DEFAULT_IMPORTANCE = 0.5f;

    public final MemoryKind kind;
    public final String text;
    public final PrivacyLabel label;
    public final Set<String> taint;
    public final List<EntityRef> entities;
    public final List<Relation> relations;
    public final SourceRef source;
    public final MemoryOrigin origin;
    public final float importance;

    public MemoryDraft(MemoryKind kind, String text, PrivacyLabel label, Collection<String> taint,
                       Collection<EntityRef> entities, Collection<Relation> relations, SourceRef source,
                       MemoryOrigin origin, Float importance) {
        if (kind == null || label == null || origin == null) {
            throw new IllegalArgumentException("Kind, label and origin are required");
        }
        this.kind = kind;
        this.text = Values.required(text, "Memory text");
        this.label = label;
        this.taint = Values.set(taint);
        this.entities = Values.list(entities);
        this.relations = Values.list(relations);
        this.source = source;
        this.origin = origin;
        this.importance = Values.importance(importance == null ? DEFAULT_IMPORTANCE : importance);
    }

    /** A plain draft without taint, entities, relations or source. */
    public static MemoryDraft simple(MemoryKind kind, String text, PrivacyLabel label, MemoryOrigin origin) {
        return new MemoryDraft(kind, text, label, null, null, null, null, origin, null);
    }
}
