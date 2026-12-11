package org.aevora.pocket.memory;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Builds the memory part of a prompt: confirmed profile lines first, then the best search hits. */
public final class MemoryPrompt {
    private MemoryPrompt() {}

    /** See {@link MemoryContext#assemble} for the wrapping, sanitising and budget rules. */
    public static MemoryContext build(MemoryStore store, String userText, int maxChars) {
        List<MemoryItem> items = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (MemoryItem item : store.profileForPrompt()) {
            if (seen.add(item.id)) items.add(item);
        }
        if (userText != null && !userText.trim().isEmpty()) {
            for (MemoryHit hit : store.search(MemoryQuery.of(userText))) {
                if (seen.add(hit.item.id)) items.add(hit.item);
            }
        }
        return MemoryContext.assemble(items, userText, maxChars);
    }
}
