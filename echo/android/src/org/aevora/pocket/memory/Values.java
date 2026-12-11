package org.aevora.pocket.memory;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Validation and copying helpers for the immutable value types. */
final class Values {
    private Values() {}

    static String required(String value, String what) {
        if (value == null || value.trim().isEmpty()) throw new IllegalArgumentException(what + " is required");
        return value;
    }

    static <T> List<T> list(Collection<T> items) {
        return items == null ? Collections.<T>emptyList() : Collections.unmodifiableList(new ArrayList<T>(items));
    }

    static Set<String> set(Collection<String> items) {
        return items == null ? Collections.<String>emptySet()
            : Collections.unmodifiableSet(new LinkedHashSet<String>(items));
    }

    static float importance(float value) {
        if (Float.isNaN(value) || value < 0f || value > 1f) {
            throw new IllegalArgumentException("Importance must be between 0 and 1");
        }
        return value;
    }
}
