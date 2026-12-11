package org.aevora.pocket.memory;

import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** In-memory payload for a portable memory snapshot. It must be sealed before it leaves W4. */
final class MemorySnapshot {
    final List<MemoryItem> items;
    final Map<String, Long> deletions;
    final PrivacyLabel label;

    MemorySnapshot(List<MemoryItem> items, Map<String, Long> deletions) {
        this.items = Values.list(items);
        this.deletions = Collections.unmodifiableMap(new LinkedHashMap<>(deletions));
        Set<String> seen = new HashSet<>();
        PrivacyLabel maximum = this.deletions.isEmpty() ? PrivacyLabel.PUBLIC : PrivacyLabel.PRIVATE;
        for (MemoryItem item : this.items) {
            if (item.label == PrivacyLabel.NEVER_LEAVES || !seen.add(item.id))
                throw new IllegalArgumentException("Ineligible or duplicate memory item");
            if (MemoryOrigin.needsConfirmation(item.kind, item.origin) && !item.pending)
                throw new IllegalArgumentException("Memory item needs confirmation");
            maximum = PrivacyLabel.max(maximum, item.label);
        }
        for (Map.Entry<String, Long> deletion : this.deletions.entrySet()) {
            if (!seen.add(Values.required(deletion.getKey(), "Memory id")) || deletion.getValue() < 1)
                throw new IllegalArgumentException("Invalid memory deletion");
        }
        label = maximum;
    }
}
