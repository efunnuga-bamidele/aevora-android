package org.aevora.pocket.tools;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Strict RFC 8259 JSON reader and writer with no Android dependency, so plans and schemas can be
 * checked on a PC. Objects become insertion-ordered unmodifiable maps, arrays unmodifiable lists,
 * integers {@link Long}, other numbers {@link Double}. Duplicate keys are rejected so that every
 * reader of a plan sees the same arguments.
 */
public final class Json {
    public static final int MAX_DEPTH = 32;
    public static final int MAX_LENGTH = 65536;

    public static final class ParseException extends Exception {
        public ParseException(String message) { super(message); }
    }

    private final String text;
    private int pos;

    private Json(String text) { this.text = text; }

    public static Object parse(String text) throws ParseException {
        if (text == null) throw new ParseException("No JSON was given");
        if (text.length() > MAX_LENGTH) throw new ParseException("JSON is longer than " + MAX_LENGTH + " characters");
        Json reader = new Json(text);
        reader.skipWhitespace();
        Object value = reader.readValue(0);
        reader.skipWhitespace();
        if (reader.pos != text.length()) throw reader.error("Unexpected content after the JSON value");
        return value;
    }

    private ParseException error(String message) {
        return new ParseException(message + " at character " + (pos + 1));
    }

    private void skipWhitespace() {
        while (pos < text.length()) {
            char c = text.charAt(pos);
            if (c != ' ' && c != '\t' && c != '\n' && c != '\r') return;
            pos++;
        }
    }

    private Object readValue(int depth) throws ParseException {
        if (depth > MAX_DEPTH) throw error("JSON is nested more than " + MAX_DEPTH + " levels deep");
        if (pos >= text.length()) throw error("JSON ends unexpectedly");
        char c = text.charAt(pos);
        switch (c) {
            case '{': return readObject(depth);
            case '[': return readArray(depth);
            case '"': return readString();
            case 't': expectWord("true"); return Boolean.TRUE;
            case 'f': expectWord("false"); return Boolean.FALSE;
            case 'n': expectWord("null"); return null;
            default:
                if (c == '-' || (c >= '0' && c <= '9')) return readNumber();
                throw error("Unexpected character '" + c + "'");
        }
    }

    private void expectWord(String word) throws ParseException {
        if (!text.startsWith(word, pos)) throw error("Expected " + word);
        pos += word.length();
    }

    private Map<String, Object> readObject(int depth) throws ParseException {
        pos++;
        Map<String, Object> map = new LinkedHashMap<String, Object>();
        skipWhitespace();
        if (pos < text.length() && text.charAt(pos) == '}') { pos++; return Collections.unmodifiableMap(map); }
        while (true) {
            skipWhitespace();
            if (pos >= text.length() || text.charAt(pos) != '"') throw error("Expected a quoted key");
            String key = readString();
            if (map.containsKey(key)) throw error("Duplicate key \"" + key + "\"");
            skipWhitespace();
            if (pos >= text.length() || text.charAt(pos) != ':') throw error("Expected ':'");
            pos++;
            skipWhitespace();
            map.put(key, readValue(depth + 1));
            skipWhitespace();
            if (pos >= text.length()) throw error("JSON ends unexpectedly");
            char c = text.charAt(pos++);
            if (c == '}') return Collections.unmodifiableMap(map);
            if (c != ',') { pos--; throw error("Expected ',' or '}'"); }
        }
    }

    private List<Object> readArray(int depth) throws ParseException {
        pos++;
        List<Object> list = new ArrayList<Object>();
        skipWhitespace();
        if (pos < text.length() && text.charAt(pos) == ']') { pos++; return Collections.unmodifiableList(list); }
        while (true) {
            skipWhitespace();
            list.add(readValue(depth + 1));
            skipWhitespace();
            if (pos >= text.length()) throw error("JSON ends unexpectedly");
            char c = text.charAt(pos++);
            if (c == ']') return Collections.unmodifiableList(list);
            if (c != ',') { pos--; throw error("Expected ',' or ']'"); }
        }
    }

    private String readString() throws ParseException {
        pos++;
        StringBuilder out = new StringBuilder();
        while (true) {
            if (pos >= text.length()) throw error("Unterminated string");
            char c = text.charAt(pos++);
            if (c == '"') return out.toString();
            if (c < 0x20) { pos--; throw error("Control character in string"); }
            if (c != '\\') { out.append(c); continue; }
            if (pos >= text.length()) throw error("Unterminated escape");
            char e = text.charAt(pos++);
            switch (e) {
                case '"': out.append('"'); break;
                case '\\': out.append('\\'); break;
                case '/': out.append('/'); break;
                case 'b': out.append('\b'); break;
                case 'f': out.append('\f'); break;
                case 'n': out.append('\n'); break;
                case 'r': out.append('\r'); break;
                case 't': out.append('\t'); break;
                case 'u':
                    if (pos + 4 > text.length()) throw error("Short \\u escape");
                    int code = 0;
                    for (int i = 0; i < 4; i++) {
                        int digit = Character.digit(text.charAt(pos++), 16);
                        if (digit < 0) throw error("Invalid \\u escape");
                        code = code * 16 + digit;
                    }
                    out.append((char) code);
                    break;
                default:
                    pos--;
                    throw error("Invalid escape \\" + e);
            }
        }
    }

    private Object readNumber() throws ParseException {
        int start = pos;
        if (text.charAt(pos) == '-') pos++;
        if (pos >= text.length()) throw error("Incomplete number");
        if (text.charAt(pos) == '0') pos++;
        else if (!digitsFrom()) throw error("Invalid number");
        boolean integral = true;
        if (pos < text.length() && text.charAt(pos) == '.') {
            pos++;
            integral = false;
            if (!digitsFrom()) throw error("Expected digits after '.'");
        }
        if (pos < text.length() && (text.charAt(pos) == 'e' || text.charAt(pos) == 'E')) {
            pos++;
            integral = false;
            if (pos < text.length() && (text.charAt(pos) == '+' || text.charAt(pos) == '-')) pos++;
            if (!digitsFrom()) throw error("Expected digits in exponent");
        }
        String literal = text.substring(start, pos);
        if (integral) {
            try { return Long.valueOf(literal); }
            catch (NumberFormatException tooBig) { pos = start; throw error("Integer out of range"); }
        }
        double value = Double.parseDouble(literal);
        if (Double.isInfinite(value)) { pos = start; throw error("Number out of range"); }
        return value;
    }

    private boolean digitsFrom() {
        int start = pos;
        while (pos < text.length() && text.charAt(pos) >= '0' && text.charAt(pos) <= '9') pos++;
        return pos > start;
    }

    /** Serialises maps, lists, strings, numbers, booleans and null as compact JSON. */
    public static String write(Object value) {
        StringBuilder out = new StringBuilder();
        write(value, out);
        return out.toString();
    }

    private static void write(Object value, StringBuilder out) {
        if (value == null) { out.append("null"); return; }
        if (value instanceof String) { quote((String) value, out); return; }
        if (value instanceof Boolean || value instanceof Long || value instanceof Integer) { out.append(value); return; }
        if (value instanceof Double) {
            double d = (Double) value;
            if (Double.isNaN(d) || Double.isInfinite(d)) throw new IllegalArgumentException("JSON cannot hold " + d);
            out.append(value);
            return;
        }
        if (value instanceof Map) {
            out.append('{');
            boolean first = true;
            for (Map.Entry<?, ?> entry : ((Map<?, ?>) value).entrySet()) {
                if (!first) out.append(',');
                first = false;
                quote(String.valueOf(entry.getKey()), out);
                out.append(':');
                write(entry.getValue(), out);
            }
            out.append('}');
            return;
        }
        if (value instanceof List) {
            out.append('[');
            boolean first = true;
            for (Object item : (List<?>) value) {
                if (!first) out.append(',');
                first = false;
                write(item, out);
            }
            out.append(']');
            return;
        }
        throw new IllegalArgumentException("JSON cannot hold " + value.getClass().getName());
    }

    public static String quote(String s) {
        StringBuilder out = new StringBuilder();
        quote(s, out);
        return out.toString();
    }

    private static void quote(String s, StringBuilder out) {
        out.append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"': out.append("\\\""); break;
                case '\\': out.append("\\\\"); break;
                case '\n': out.append("\\n"); break;
                case '\r': out.append("\\r"); break;
                case '\t': out.append("\\t"); break;
                default:
                    if (c < 0x20) out.append(String.format("\\u%04x", (int) c));
                    else out.append(c);
            }
        }
        out.append('"');
    }
}
