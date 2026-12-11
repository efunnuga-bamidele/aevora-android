package org.aevora.pocket;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.aevora.pocket.guardian.CloudProvider;
import org.aevora.pocket.memory.SourceRef;
import org.json.JSONArray;
import org.json.JSONException;

/** Records context types and source references supplied to inference. */
final class ReplyEvidence {
    static final int ATTACHMENT_TEXT = 1, PHOTO = 2, AUDIO = 4, SCREEN = 8, SAVED_CONTEXT = 16,
        DOCUMENT = 32, EARLIER_CHAT = 64, CALCULATOR = 128, ATTACHMENT_PDF = 8192, PROJECT_INSTRUCTIONS = 16384;
    static final int SCREEN_LABELS = 32768, PROJECT_NOTES = 65536;
    private static final int RECORDED = 256;
    private static final int HOSTED = 512;
    private static final int OPENAI_PREFIX = 1024, GEMINI_PREFIX = 2048, CLAUDE_PREFIX = 4096;
    private static final int SESSION_ONLY = SCREEN | SCREEN_LABELS | DOCUMENT | ATTACHMENT_PDF | PROJECT_NOTES;

    final String producer;
    private final int inputs;
    final List<String> memoryReferences;
    final List<SourceRef> attachedPages;
    final String projectScope;

    private ReplyEvidence(String producer, int inputs) {
        this(producer, inputs, Collections.emptyList(), Collections.emptyList(), null);
    }

    private ReplyEvidence(String producer, int inputs, List<String> memoryReferences, List<SourceRef> attachedPages,
                          String projectScope) {
        this.producer = producer;
        this.inputs = inputs;
        this.memoryReferences = Collections.unmodifiableList(new ArrayList<>(memoryReferences));
        this.attachedPages = Collections.unmodifiableList(new ArrayList<>(attachedPages));
        this.projectScope = projectScope;
    }

    static ReplyEvidence local(ChatModel model, int inputs) {
        String prefix = (inputs & OPENAI_PREFIX) != 0 ? "OpenAI" : (inputs & GEMINI_PREFIX) != 0 ? "Gemini"
            : (inputs & CLAUDE_PREFIX) != 0 ? "Claude" : null;
        return new ReplyEvidence(prefix == null ? "On this phone · " + model.label
            : "Cloud · " + prefix + " → On this phone · " + model.label, inputs);
    }

    static ReplyEvidence continued(ChatModel model, CloudProvider provider) {
        return local(model, provider == CloudProvider.OPENAI ? OPENAI_PREFIX
            : provider == CloudProvider.GEMINI ? GEMINI_PREFIX : CLAUDE_PREFIX);
    }

    static ReplyEvidence hosted(CloudProvider provider) { return hosted(provider.label); }

    static ReplyEvidence hosted(String provider) { return new ReplyEvidence("Cloud · " + provider, HOSTED); }

    static ReplyEvidence calculator() { return new ReplyEvidence("On this phone · Calculator", CALCULATOR); }

    static ReplyEvidence saved(String model, String hostedLabel, int flags, boolean knownLocal, String sourceIds) {
        if (hostedLabel != null) return hosted(hostedLabel);
        if ((flags & CALCULATOR) != 0 && (flags & RECORDED) != 0) return calculator();
        ChatModel matching = ChatModel.named(model);
        if (matching == null || ((flags & RECORDED) == 0 && !knownLocal)) return null;
        return local(matching, flags).withSources(readReferences(sourceIds), Collections.emptyList());
    }

    ReplyEvidence withSources(List<String> references, List<SourceRef> pages) {
        return withSources(references, pages, null);
    }

    ReplyEvidence withSources(List<String> references, List<SourceRef> pages, String projectScope) {
        return new ReplyEvidence(producer, inputs, references, pages, projectScope);
    }

    String storedReferences() {
        if (sessionOnly() || memoryReferences.isEmpty()) return null;
        return new JSONArray(memoryReferences).toString();
    }

    private static List<String> readReferences(String sourceIds) {
        if (sourceIds == null || sourceIds.length() > 4096) return Collections.emptyList();
        try {
            JSONArray stored = new JSONArray(sourceIds);
            if (stored.length() > 32) return Collections.emptyList();
            List<String> references = new ArrayList<>();
            for (int i = 0; i < stored.length(); i++) {
                Object entry = stored.get(i);
                if (!(entry instanceof String)) return Collections.emptyList();
                references.add((String)entry);
            }
            return references;
        } catch (JSONException invalid) { return Collections.emptyList(); }
    }

    int storedFlags() { return (inputs & ~SESSION_ONLY) | RECORDED; }

    boolean sessionOnly() { return (inputs & SESSION_ONLY) != 0; }

    boolean canRetry() {
        return (inputs & (ATTACHMENT_TEXT | ATTACHMENT_PDF | PHOTO | AUDIO | SCREEN | SCREEN_LABELS | DOCUMENT | PROJECT_NOTES | CALCULATOR | HOSTED
            | OPENAI_PREFIX | GEMINI_PREFIX | CLAUDE_PREFIX)) == 0;
    }

    List<String> suppliedContext() {
        List<String> labels = new ArrayList<>();
        add(labels, ATTACHMENT_TEXT, "Text attachment");
        add(labels, ATTACHMENT_PDF, "PDF attachment");
        add(labels, PHOTO, "Photo attachment");
        add(labels, AUDIO, "Audio attachment");
        add(labels, SCREEN, "Approved app-screen frame");
        add(labels, SCREEN_LABELS, "Approved app-screen labels");
        add(labels, SAVED_CONTEXT, "Saved context");
        add(labels, DOCUMENT, projectScope == null ? "Indexed document passages" : "Project document passages");
        add(labels, PROJECT_NOTES, "Project notes");
        add(labels, PROJECT_INSTRUCTIONS, "Project instructions");
        add(labels, EARLIER_CHAT, "Earlier chat or screen turn");
        if ((inputs & (OPENAI_PREFIX | GEMINI_PREFIX | CLAUDE_PREFIX)) != 0) labels.add("Partial cloud reply");
        return labels;
    }

    private void add(List<String> labels, int flag, String label) {
        if ((inputs & flag) != 0) labels.add(label);
    }
}
