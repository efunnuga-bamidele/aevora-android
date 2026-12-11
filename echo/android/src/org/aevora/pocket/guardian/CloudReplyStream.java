package org.aevora.pocket.guardian;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import org.aevora.pocket.tools.Json;
import org.aevora.pocket.tools.Schema;

/** Decodes displayable text and final usage from the providers' bounded SSE streams. */
final class CloudReplyStream {
    private static final int MAX_STREAM_CHARS = 512 * 1024;
    private static final int MAX_EVENT_CHARS = 64 * 1024;

    private final CloudProvider provider;
    private final Consumer<String> textDelta;
    private final TreeMap<Long, StringBuilder> parts = new TreeMap<>();
    private final Map<Long, StringBuilder> activeParts = new HashMap<>();
    private final Map<Object, Object> usage = new HashMap<>();
    private boolean started;
    private boolean hasVisibleText;

    private CloudReplyStream(CloudProvider provider, Consumer<String> textDelta) {
        this.provider = provider;
        this.textDelta = textDelta;
    }

    static String read(CloudProvider provider, InputStream input, BooleanSupplier allowed, Consumer<String> textDelta) throws IOException {
        return new CloudReplyStream(provider, textDelta).read(input, allowed);
    }

    private String read(InputStream input, BooleanSupplier allowed) throws IOException {
        BufferedReader reader = new BufferedReader(new InputStreamReader(input, StandardCharsets.UTF_8));
        StringBuilder line = new StringBuilder();
        StringBuilder data = new StringBuilder();
        boolean skipLineFeed = false;
        for (int count = 0; count < MAX_STREAM_CHARS; count++) {
            if (count % 512 == 0) CloudConnection.check(allowed);
            int unit = reader.read();
            if (unit == -1) throw new IOException(provider.label + " closed the stream before finishing the reply.");
            if (skipLineFeed && unit == '\n' || count == 0 && unit == '\ufeff') {
                skipLineFeed = false;
                continue;
            }
            skipLineFeed = unit == '\r';
            if (unit != '\r' && unit != '\n') {
                if (line.length() + data.length() >= MAX_EVENT_CHARS) throw tooLarge();
                line.append((char)unit);
                continue;
            }
            if (line.length() == 0 && data.length() > 0) {
                CloudConnection.check(allowed);
                String response = dispatch(data.toString());
                if (response != null) return response;
                data.setLength(0);
            } else if (line.indexOf("data:") == 0) {
                int start = line.length() > 5 && line.charAt(5) == ' ' ? 6 : 5;
                if (data.length() > 0) data.append('\n');
                data.append(line, start, line.length());
            }
            line.setLength(0);
        }
        throw tooLarge();
    }

    private String dispatch(String data) throws IOException {
        Map<?, ?> event;
        try {
            Object value = Json.parse(data);
            if (!(value instanceof Map)) throw unreadable();
            event = (Map<?, ?>)value;
        } catch (Json.ParseException error) { throw unreadable(); }
        switch (provider) {
            case GEMINI: return gemini(event);
            case CLAUDE: return claude(event);
            default: return openAi(event);
        }
    }

    private String openAi(Map<?, ?> event) throws IOException {
        Object type = event.get("type");
        if ("response.output_text.delta".equals(type) || "response.refusal.delta".equals(type)) {
            Object delta = event.get("delta");
            if (!(delta instanceof String)) throw unreadable();
            if (!((String)delta).isEmpty()) textDelta.accept((String)delta);
        } else if ("response.completed".equals(type)) {
            if (!(event.get("response") instanceof Map)) throw unreadable();
            return Json.write(event.get("response"));
        } else if ("response.failed".equals(type) || "response.incomplete".equals(type) || "error".equals(type)) {
            throw unfinished();
        }
        return null;
    }

    private String gemini(Map<?, ?> event) throws IOException {
        Object type = event.get("event_type");
        if ("interaction.created".equals(type)) started = true;
        else if ("step.start".equals(type) && "model_output".equals(map(event.get("step")).get("type"))) {
            beginPart(event);
        } else if ("step.delta".equals(type)) {
            Map<?, ?> delta = map(event.get("delta"));
            if ("text".equals(delta.get("type"))) append(event, delta.get("text"));
        } else if ("step.stop".equals(type)) activeParts.remove(event.get("index"));
        else if ("interaction.completed".equals(type)) {
            Map<?, ?> finalInteraction = map(event.get("interaction"));
            if (!started || !activeParts.isEmpty() || !"completed".equals(finalInteraction.get("status"))) throw unfinished();
            return Json.write(Schema.map("usage", map(finalInteraction.get("usage")), "steps",
                Collections.singletonList(Schema.map("type", "model_output", "content", content()))));
        } else if ("error".equals(type) || "interaction.failed".equals(type)) throw unfinished();
        return null;
    }

    private String claude(Map<?, ?> event) throws IOException {
        Object type = event.get("type");
        if ("message_start".equals(type)) {
            Map<?, ?> message = map(event.get("message"));
            started = "assistant".equals(message.get("role"));
            usage.putAll(map(message.get("usage")));
        } else if ("content_block_start".equals(type)) {
            Map<?, ?> block = map(event.get("content_block"));
            if ("text".equals(block.get("type"))) {
                beginPart(event);
                append(event, block.get("text"));
            }
        } else if ("content_block_delta".equals(type)) {
            Map<?, ?> delta = map(event.get("delta"));
            if ("text_delta".equals(delta.get("type"))) append(event, delta.get("text"));
        } else if ("content_block_stop".equals(type)) activeParts.remove(event.get("index"));
        else if ("message_delta".equals(type)) usage.putAll(map(event.get("usage")));
        else if ("message_stop".equals(type)) {
            if (!started || !activeParts.isEmpty()) throw unfinished();
            return Json.write(Schema.map("type", "message", "role", "assistant", "usage", usage, "content", content()));
        } else if ("error".equals(type)) throw unfinished();
        return null;
    }

    private void beginPart(Map<?, ?> event) throws IOException {
        Object index = event.get("index");
        if (!started || !(index instanceof Long) || (Long)index < 0 || parts.containsKey(index)) throw unreadable();
        StringBuilder part = new StringBuilder();
        parts.put((Long)index, part);
        activeParts.put((Long)index, part);
    }

    private void append(Map<?, ?> event, Object value) {
        StringBuilder part = activeParts.get(event.get("index"));
        if (part == null || !(value instanceof String) || ((String)value).isEmpty()) return;
        String separator = hasVisibleText && part.length() == 0 ? "\n" : "";
        part.append((String)value);
        hasVisibleText = true;
        textDelta.accept(separator + value);
    }

    private List<Map<String, Object>> content() {
        List<Map<String, Object>> content = new ArrayList<>();
        for (StringBuilder part : parts.values()) if (part.length() > 0)
            content.add(Schema.map("type", "text", "text", part.toString()));
        return content;
    }

    private static Map<?, ?> map(Object value) { return value instanceof Map ? (Map<?, ?>)value : Collections.emptyMap(); }
    private IOException unreadable() { return new IOException(provider.label + " returned an unreadable stream event."); }
    private IOException tooLarge() { return new IOException(provider.label + " exceeded ECHO’s response limit."); }
    private IOException unfinished() { return new IOException(provider.label + " ended the reply before it was complete."); }
}
