package org.aevora.pocket;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Keeps unsent text in this activity, indexed by the chat it belongs to. */
final class ConversationDrafts {
    private static final int MAX_DRAFTS = 20;
    private final Map<String, String> saved = new LinkedHashMap<>();

    void remember(String id, String text) {
        saved.remove(id);
        if (text.trim().isEmpty()) return;
        saved.put(id, text);
        if (saved.size() > MAX_DRAFTS) saved.remove(saved.keySet().iterator().next());
    }

    String take(String id) {
        String text = saved.remove(id);
        return text == null ? "" : text;
    }

    List<Map.Entry<String, String>> newestFirst() {
        List<Map.Entry<String, String>> ordered = new ArrayList<>();
        for (Map.Entry<String, String> item : saved.entrySet())
            ordered.add(new java.util.AbstractMap.SimpleImmutableEntry<>(item));
        Collections.reverse(ordered);
        return ordered;
    }
}
