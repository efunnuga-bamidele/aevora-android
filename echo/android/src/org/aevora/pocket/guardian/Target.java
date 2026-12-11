package org.aevora.pocket.guardian;

import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/**
 * Who an action is aimed at: one contact or a contact group. A request's contact target may carry the
 * groups the contact belongs to, so a group rule matches it; the groups are not part of identity.
 */
public final class Target {
    public enum Kind { CONTACT, GROUP }

    public final Kind kind;
    public final String id;
    /** Groups a CONTACT request target belongs to; always empty for rule targets and groups. */
    public final Set<String> groups;

    private Target(Kind kind, String id, Set<String> groups) {
        if (kind == null || id == null || id.isEmpty()) throw new IllegalArgumentException("target needs a kind and id");
        this.kind = kind;
        this.id = id;
        this.groups = Collections.unmodifiableSet(new HashSet<>(groups));
    }

    public static Target contact(String id, String... groups) {
        Set<String> set = new HashSet<>();
        Collections.addAll(set, groups);
        return new Target(Kind.CONTACT, id, set);
    }

    public static Target group(String id) {
        return new Target(Kind.GROUP, id, Collections.<String>emptySet());
    }

    /** True when a rule aimed at {@code ruleTarget} covers this request target. */
    boolean coveredBy(Target ruleTarget) {
        if (ruleTarget.kind == kind && ruleTarget.id.equals(id)) return true;
        return kind == Kind.CONTACT && ruleTarget.kind == Kind.GROUP && groups.contains(ruleTarget.id);
    }

    /** Identity without the groups, so a rule target and a request target compare by kind and id. */
    @Override public boolean equals(Object o) {
        if (!(o instanceof Target)) return false;
        Target t = (Target) o;
        return kind == t.kind && id.equals(t.id);
    }

    @Override public int hashCode() {
        return kind.hashCode() * 31 + id.hashCode();
    }

    @Override public String toString() {
        return kind + ":" + id;
    }
}
