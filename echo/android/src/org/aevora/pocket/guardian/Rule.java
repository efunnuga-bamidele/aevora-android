package org.aevora.pocket.guardian;

/** One immutable permission rule. A null app or target means "any". */
public final class Rule {
    public final String id;
    public final String app;
    public final ActionCategory category;
    public final Target target;
    public final Effect effect;
    public final RuleDuration duration;

    public Rule(String id, String app, ActionCategory category, Target target, Effect effect, RuleDuration duration) {
        if (id == null || id.isEmpty() || category == null || effect == null || duration == null) {
            throw new IllegalArgumentException("rule needs an id, category, effect and duration");
        }
        if (target != null && !target.groups.isEmpty()) throw new IllegalArgumentException("rule targets carry no groups");
        this.id = id;
        this.app = app;
        this.category = category;
        this.target = target;
        this.effect = effect;
        this.duration = duration;
    }

    /** app+target 3, app 2, target 1, all 0. */
    int specificity() {
        return (app != null ? 2 : 0) + (target != null ? 1 : 0);
    }

    public boolean isTemporary() {
        return duration.isTemporary();
    }

    @Override public boolean equals(Object o) {
        if (!(o instanceof Rule)) return false;
        Rule r = (Rule) o;
        return id.equals(r.id) && (app == null ? r.app == null : app.equals(r.app)) && category == r.category
                && (target == null ? r.target == null : target.equals(r.target)) && effect == r.effect
                && duration.equals(r.duration);
    }

    @Override public int hashCode() {
        return id.hashCode();
    }

    @Override public String toString() {
        return id + "[" + app + " " + category + " " + target + " " + effect + " " + duration.kind + "]";
    }
}
