package org.aevora.pocket.guardian;

/** A permission that may only be loosened with authentication. Null app or target means "anywhere". */
public final class ProtectedKey {
    public final String app;
    public final ActionCategory category;
    public final Target target;

    public ProtectedKey(String app, ActionCategory category, Target target) {
        if (category == null) throw new IllegalArgumentException("protected key needs a category");
        this.app = app;
        this.category = category;
        this.target = target;
    }

    @Override public boolean equals(Object o) {
        if (!(o instanceof ProtectedKey)) return false;
        ProtectedKey k = (ProtectedKey) o;
        return category == k.category && (app == null ? k.app == null : app.equals(k.app))
                && (target == null ? k.target == null : target.equals(k.target));
    }

    @Override public int hashCode() {
        return category.hashCode() * 31 + (app == null ? 0 : app.hashCode()) + (target == null ? 0 : target.hashCode());
    }
}
