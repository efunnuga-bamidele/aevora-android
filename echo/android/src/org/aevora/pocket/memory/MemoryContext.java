package org.aevora.pocket.memory;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Memory text ready for a prompt. Every item is wrapped as {@code <<DATA source="…">> … <</DATA>>}
 * and stored text escapes DATA delimiters and model turn markers. {@code label} and {@code taint}
 * cover only the items that fitted the budget.
 */
public final class MemoryContext {
    static final String OPEN = "<<DATA source=\"";
    static final String OPEN_END = "\">> ";
    static final String CLOSE = " <</DATA>>\n";
    private static final Pattern WORD = Pattern.compile("[\\p{L}\\p{N}][\\p{L}\\p{N}'’]*");

    public final String text;
    public final List<SourceRef> sources;
    /** Versioned item identifiers for the blocks actually included in the prompt. */
    public final List<String> references;
    public final Set<String> taint;
    public final PrivacyLabel label;

    public MemoryContext(String text, List<SourceRef> sources, Set<String> taint, PrivacyLabel label) {
        this(text, sources, java.util.Collections.emptyList(), taint, label);
    }

    private MemoryContext(String text, List<SourceRef> sources, List<String> references, Set<String> taint, PrivacyLabel label) {
        if (label == null) throw new IllegalArgumentException("Label is required");
        this.text = text == null ? "" : text;
        this.sources = Values.list(sources);
        this.references = Values.list(references);
        this.taint = Values.set(taint);
        this.label = label;
    }

    /**
     * Wraps {@code items} in order until the next block would pass {@code maxChars}, then stops.
     * Nothing fits when {@code maxChars} is zero or less.
     */
    public static MemoryContext assemble(List<MemoryItem> items, int maxChars) {
        return assemble(items, "", maxChars);
    }

    public static MemoryContext assemble(List<MemoryItem> items, String question, int maxChars) {
        StringBuilder text = new StringBuilder();
        List<SourceRef> sources = new ArrayList<>();
        List<String> references = new ArrayList<>();
        Set<String> taint = new LinkedHashSet<>();
        PrivacyLabel label = PrivacyLabel.PUBLIC;
        for (MemoryItem item : items) {
            String start = OPEN + attribute(item) + OPEN_END;
            int remaining = maxChars - text.length() - start.length() - CLOSE.length();
            boolean document = item.source != null && item.source.kind == SourceKind.FILE;
            String passage = item.text;
            if (passage.length() > remaining) {
                if (!document || remaining < 80) break;
                passage = matchingWindow(passage, question, remaining - 2);
            }
            text.append(start).append(sanitise(passage)).append(CLOSE);
            references.add(reference(item));
            if (item.source != null) sources.add(item.source);
            taint.addAll(item.taint);
            label = PrivacyLabel.max(label, item.label);
        }
        return new MemoryContext(text.toString(), sources, references, taint, label);
    }

    public static String reference(MemoryItem item) { return item.id + ":" + item.version; }

    public static String referenceId(String reference) {
        int separator = reference.lastIndexOf(':');
        return separator > 0 ? reference.substring(0, separator) : "";
    }

    private static String matchingWindow(String text, String question, int limit) {
        Set<String> terms = Tokeniser.termWords(question).keySet();
        Matcher word = WORD.matcher(text);
        int match = 0;
        while (!terms.isEmpty() && word.find()) {
            if (Tokeniser.terms(word.group()).stream().anyMatch(terms::contains)) {
                match = word.start();
                break;
            }
        }
        int start = Math.min(Math.max(0, match - limit / 3), text.length() - limit);
        int end = start + limit;
        if (Character.isLowSurrogate(text.charAt(start))) start++;
        if (end < text.length() && Character.isLowSurrogate(text.charAt(end))) end--;
        return (start > 0 ? "…" : "") + text.substring(start, end) + (end < text.length() ? "…" : "");
    }

    /** Escapes DATA delimiters and bracketed Mistral turn markers. */
    public static String sanitise(String stored) {
        return stored.replace('<', '‹').replace('>', '›')
            .replace("[INST]", "［INST］").replace("[/INST]", "［/INST］")
            .replace("[SYSTEM_PROMPT]", "［SYSTEM_PROMPT］").replace("[/SYSTEM_PROMPT]", "［/SYSTEM_PROMPT］");
    }

    private static String attribute(MemoryItem item) {
        String name;
        if (item.source == null) {
            name = item.kind == MemoryKind.PROFILE ? "profile" : "memory";
        } else {
            name = item.source.title.isEmpty() ? item.source.sourceId : item.source.title;
            if (!item.source.locator.isEmpty()) name += ", " + item.source.locator;
        }
        return sanitise(name).replace('"', '\'');
    }
}
