package org.aevora.pocket.guardian;

import java.util.Collections;
import java.util.Map;
import org.aevora.pocket.tools.Schema;

/** Fixed provider endpoints and request schemas. Credentials are injected by the connection. */
public enum CloudProvider {
    OPENAI("OpenAI", "/cloud", "api.openai.com", "gpt-6.1-terra", "/v1/responses", "Authorization", "Bearer ", "", ""),
    GEMINI("Gemini", "/gemini", "generativelanguage.googleapis.com", "gemini-4-hydrogen", "/v1beta/interactions?alt=sse",
        "x-goog-api-key", "", "Api-Revision", "2026-05-20"),
    CLAUDE("Claude", "/claude", "api.anthropic.com", "claude-haiku-5-5", "/v1/messages",
        "Authorization", "Bearer ", "anthropic-version", "2026-10-21");

    static final long MAX_OUTPUT_TOKENS = 512;
    public final String label, command, host, model;
    final String path, keyHeader, keyPrefix, revisionHeader, revision;

    CloudProvider(String label, String command, String host, String model, String path, String keyHeader, String keyPrefix,
                  String revisionHeader, String revision) {
        this.label = label;
        this.command = command;
        this.host = host;
        this.model = model;
        this.path = path;
        this.keyHeader = keyHeader;
        this.keyPrefix = keyPrefix;
        this.revisionHeader = revisionHeader;
        this.revision = revision;
    }

    Map<String, Object> payload(String text) {
        switch (this) {
            case OPENAI: return Schema.map("model", model, "input", text, "store", false, "stream", true,
                "max_output_tokens", MAX_OUTPUT_TOKENS);
            case GEMINI: return Schema.map("model", model, "input", text, "store", false, "stream", true,
                "generation_config", Schema.map("max_output_tokens", MAX_OUTPUT_TOKENS));
            case CLAUDE: return Schema.map("model", model, "max_tokens", MAX_OUTPUT_TOKENS, "stream", true,
                "messages", Collections.singletonList(Schema.map("role", "user", "content", text)));
            default: throw new AssertionError(this);
        }
    }
}
