package org.aevora.pocket.memory;

/** A typed link between two entity ids. Stored unencrypted, so ids and types should be opaque. */
public final class Relation {
    public final String from;
    public final String type;
    public final String to;

    public Relation(String from, String type, String to) {
        this.from = Values.required(from, "Relation source");
        this.type = Values.required(type, "Relation type");
        this.to = Values.required(to, "Relation target");
    }

    @Override public boolean equals(Object o) {
        if (!(o instanceof Relation)) return false;
        Relation r = (Relation) o;
        return from.equals(r.from) && type.equals(r.type) && to.equals(r.to);
    }

    @Override public int hashCode() { return (from.hashCode() * 31 + type.hashCode()) * 31 + to.hashCode(); }
}
