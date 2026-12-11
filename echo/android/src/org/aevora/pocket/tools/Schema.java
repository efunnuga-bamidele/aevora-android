package org.aevora.pocket.tools;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * JSON Schema subset: type (object, string, integer, number, boolean, array), properties, required,
 * additionalProperties:false, items, enum, minimum, maximum, minLength, maxLength, maxItems, pattern.
 * Builders return plain maps so a schema serialises with {@link Json#write}.
 */
public final class Schema {
    private Schema() {}

    public static Map<String, Object> string(int minLength, int maxLength) {
        return map("type", "string", "minLength", (long) minLength, "maxLength", (long) maxLength);
    }

    public static Map<String, Object> pattern(String regex, int maxLength) {
        return map("type", "string", "maxLength", (long) maxLength, "pattern", regex);
    }

    public static Map<String, Object> oneOf(String... values) {
        return map("type", "string", "enum", Collections.unmodifiableList(Arrays.asList((Object[]) values)));
    }

    public static Map<String, Object> integer(long min, long max) {
        return map("type", "integer", "minimum", min, "maximum", max);
    }

    public static Map<String, Object> bool() { return map("type", "boolean"); }

    public static Map<String, Object> array(Map<String, Object> items, int maxItems) {
        return map("type", "array", "items", items, "maxItems", (long) maxItems);
    }

    /** Closed object: properties as name/schema pairs; unknown keys are rejected. */
    public static Map<String, Object> object(List<String> required, Object... nameSchemaPairs) {
        return map("type", "object", "properties", map(nameSchemaPairs),
                "required", Collections.unmodifiableList(required), "additionalProperties", Boolean.FALSE);
    }

    public static Map<String, Object> map(Object... pairs) {
        Map<String, Object> m = new LinkedHashMap<String, Object>();
        for (int i = 0; i < pairs.length; i += 2) m.put((String) pairs[i], pairs[i + 1]);
        return Collections.unmodifiableMap(m);
    }

    @SuppressWarnings("unchecked")
    public static void validate(Map<String, Object> schema, Object value, String path, List<String> errors) {
        String type = (String) schema.get("type");
        if (type != null && !hasType(type, value)) {
            errors.add(path + ": must be " + (type.equals("integer") || type.equals("array") || type.equals("object") ? "an " : "a ") + type);
            return;
        }
        List<Object> allowed = (List<Object>) schema.get("enum");
        if (allowed != null && !allowed.contains(value)) errors.add(path + ": must be one of " + allowed);
        if (value instanceof Number) {
            double n = ((Number) value).doubleValue();
            Number min = (Number) schema.get("minimum"), max = (Number) schema.get("maximum");
            if (min != null && n < min.doubleValue()) errors.add(path + ": must be at least " + min);
            if (max != null && n > max.doubleValue()) errors.add(path + ": must be at most " + max);
        }
        if (value instanceof String) {
            String s = (String) value;
            int length = s.codePointCount(0, s.length());
            Number minLength = (Number) schema.get("minLength"), maxLength = (Number) schema.get("maxLength");
            if (minLength != null && length < minLength.longValue()) errors.add(path + ": must have at least " + minLength + " characters");
            if (maxLength != null && length > maxLength.longValue()) errors.add(path + ": must have at most " + maxLength + " characters");
            String regex = (String) schema.get("pattern");
            if (regex != null && !Pattern.compile(regex).matcher(s).find()) errors.add(path + ": has the wrong format");
        }
        if (value instanceof List) {
            List<Object> list = (List<Object>) value;
            Number maxItems = (Number) schema.get("maxItems");
            if (maxItems != null && list.size() > maxItems.longValue()) errors.add(path + ": must have at most " + maxItems + " items");
            Map<String, Object> items = (Map<String, Object>) schema.get("items");
            if (items != null) for (int i = 0; i < list.size(); i++) validate(items, list.get(i), path + "[" + i + "]", errors);
        }
        if (value instanceof Map) {
            Map<String, Object> obj = (Map<String, Object>) value;
            Map<String, Object> props = (Map<String, Object>) schema.get("properties");
            List<Object> required = (List<Object>) schema.get("required");
            if (required != null) for (Object key : required) {
                if (!obj.containsKey(key)) errors.add(path + "." + key + ": is required");
            }
            for (Map.Entry<String, Object> e : obj.entrySet()) {
                Map<String, Object> sub = props == null ? null : (Map<String, Object>) props.get(e.getKey());
                if (sub != null) validate(sub, e.getValue(), path + "." + e.getKey(), errors);
                else if (Boolean.FALSE.equals(schema.get("additionalProperties"))) errors.add(path + "." + e.getKey() + ": is not allowed");
            }
        }
    }

    private static boolean hasType(String type, Object value) {
        switch (type) {
            case "object": return value instanceof Map;
            case "array": return value instanceof List;
            case "string": return value instanceof String;
            case "boolean": return value instanceof Boolean;
            case "integer": return value instanceof Long || value instanceof Integer;
            case "number": return value instanceof Long || value instanceof Integer || value instanceof Double;
            default: throw new IllegalArgumentException("Unsupported schema type " + type);
        }
    }
}
