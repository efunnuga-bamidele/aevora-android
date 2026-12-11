package org.aevora.pocket.tools;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/** Outcome of a tool call: success flag, plain-English summary, structured data and, on failure, an error code. */
public final class ToolResult {
    public final boolean ok;
    public final String summary;
    public final Map<String, Object> data;
    public final String errorCode;

    private ToolResult(boolean ok, String summary, Map<String, Object> data, String errorCode) {
        this.ok = ok;
        this.summary = summary;
        this.data = Collections.unmodifiableMap(new LinkedHashMap<String, Object>(data));
        this.errorCode = errorCode;
    }

    public static ToolResult success(String summary, Map<String, Object> data) {
        return new ToolResult(true, summary, data, null);
    }

    public static ToolResult failure(String code, String message) {
        return new ToolResult(false, message, Collections.<String, Object>emptyMap(), code);
    }
}
