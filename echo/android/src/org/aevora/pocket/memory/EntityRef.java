package org.aevora.pocket.memory;

/** An entity mentioned by a memory item. The id should be opaque: it is stored unencrypted. */
public final class EntityRef {
    public final String id;
    public final String type;
    public final String name;

    public EntityRef(String id, String type, String name) {
        this.id = Values.required(id, "Entity id");
        this.type = Values.required(type, "Entity type");
        this.name = Values.required(name, "Entity name");
    }

    @Override public boolean equals(Object o) {
        if (!(o instanceof EntityRef)) return false;
        EntityRef e = (EntityRef) o;
        return id.equals(e.id) && type.equals(e.type) && name.equals(e.name);
    }

    @Override public int hashCode() { return (id.hashCode() * 31 + type.hashCode()) * 31 + name.hashCode(); }
}
