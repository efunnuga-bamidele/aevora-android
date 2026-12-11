package org.aevora.pocket.tools;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Captures stable JSON arguments for approval, redemption and execution. */
public final class ToolArguments {
    private static final long MAX_EXACT_INTEGER = (1L << 53) - 1;

    private ToolArguments() {}

    @SuppressWarnings("unchecked")
    public static Map<String, Object> snapshot(Map<String, Object> arguments) {
        if (arguments == null) throw new IllegalArgumentException("Missing tool arguments");
        Map<String, Object> copy = (Map<String, Object>) freeze(arguments, 0);
        if (Json.write(copy).length() > Json.MAX_LENGTH) throw new IllegalArgumentException("Tool arguments too large");
        return copy;
    }

    private static Object freeze(Object value, int depth) {
        if (depth > Json.MAX_DEPTH) throw new IllegalArgumentException("Tool arguments too deep");
        if (value == null || value instanceof Boolean) return value;
        if (value instanceof String) {
            if (!StandardCharsets.UTF_8.newEncoder().canEncode((String) value)) {
                throw new IllegalArgumentException("Invalid Unicode in tool arguments");
            }
            return value;
        }
        if (value instanceof Long || value instanceof Integer) {
            long integer = ((Number) value).longValue();
            if (integer < -MAX_EXACT_INTEGER || integer > MAX_EXACT_INTEGER) {
                throw new IllegalArgumentException("Integer requires a string representation in tool arguments");
            }
            return value;
        }
        if (value instanceof Double && Double.isFinite((Double) value)) {
            double number = (Double) value;
            if (Math.abs(number) > MAX_EXACT_INTEGER && Math.rint(number) == number) {
                throw new IllegalArgumentException("Number requires a string representation in tool arguments");
            }
            return number;
        }
        if (value instanceof List) {
            List<Object> copy = new ArrayList<>();
            for (Object item : (List<?>) value) copy.add(freeze(item, depth + 1));
            return java.util.Collections.unmodifiableList(copy);
        }
        if (value instanceof Map) {
            Map<String, Object> copy = new LinkedHashMap<>();
            for (Map.Entry<?, ?> entry : ((Map<?, ?>) value).entrySet()) {
                if (!(entry.getKey() instanceof String)) throw new IllegalArgumentException("Invalid tool argument property");
                String key = (String) freeze(entry.getKey(), depth + 1);
                if (copy.containsKey(key)) throw new IllegalArgumentException("Duplicate tool argument property");
                copy.put(key, freeze(entry.getValue(), depth + 1));
            }
            return java.util.Collections.unmodifiableMap(copy);
        }
        throw new IllegalArgumentException("Unsupported value in tool arguments");
    }
}
