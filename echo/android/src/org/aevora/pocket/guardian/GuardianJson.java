package org.aevora.pocket.guardian;

import java.time.DayOfWeek;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Minimal JSON for the rule store only: objects, arrays, strings, integers, booleans, null. */
final class GuardianJson {
    private GuardianJson() {
    }

    static String storeToJson(List<Rule> rules, Set<ProtectedKey> keys) {
        List<Object> ruleList = new ArrayList<>();
        for (Rule r : rules) ruleList.add(ruleToMap(r));
        List<Object> keyList = new ArrayList<>();
        for (ProtectedKey k : keys) keyList.add(keyToMap(k));
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("version", 1L);
        root.put("rules", ruleList);
        root.put("protectedKeys", keyList);
        return write(root);
    }

    static List<Rule> rulesFromStore(String json) {
        List<Rule> rules = new ArrayList<>();
        for (Object o : (List<?>) ((Map<?, ?>) read(json)).get("rules")) rules.add(ruleFromMap((Map<?, ?>) o));
        return rules;
    }

    static Set<ProtectedKey> keysFromStore(String json) {
        Set<ProtectedKey> keys = new LinkedHashSet<>();
        for (Object o : (List<?>) ((Map<?, ?>) read(json)).get("protectedKeys")) {
            Map<?, ?> m = (Map<?, ?>) o;
            keys.add(new ProtectedKey((String) m.get("app"), ActionCategory.valueOf((String) m.get("category")),
                    targetFromMap((Map<?, ?>) m.get("target"))));
        }
        return keys;
    }

    static Map<String, Object> ruleToMap(Rule r) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", r.id);
        m.put("app", r.app);
        m.put("category", r.category.name());
        m.put("target", targetToMap(r.target));
        m.put("effect", r.effect.name());
        Map<String, Object> d = new LinkedHashMap<>();
        d.put("kind", r.duration.kind.name());
        if (r.duration.kind == RuleDuration.Kind.UNTIL) d.put("untilMs", r.duration.untilMs);
        if (r.duration.kind == RuleDuration.Kind.SCHEDULE) {
            List<Object> days = new ArrayList<>();
            for (DayOfWeek day : r.duration.days) days.add(day.name());
            d.put("days", days);
            d.put("startMinute", (long) r.duration.startMinute);
            d.put("endMinute", (long) r.duration.endMinute);
            d.put("zone", r.duration.zoneId);
        }
        m.put("duration", d);
        return m;
    }

    static Map<String, Object> keyToMap(ProtectedKey k) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("app", k.app);
        m.put("category", k.category.name());
        m.put("target", targetToMap(k.target));
        return m;
    }

    private static Rule ruleFromMap(Map<?, ?> m) {
        Map<?, ?> d = (Map<?, ?>) m.get("duration");
        RuleDuration.Kind kind = RuleDuration.Kind.valueOf((String) d.get("kind"));
        RuleDuration duration;
        if (kind == RuleDuration.Kind.PERMANENT) {
            duration = RuleDuration.PERMANENT;
        } else if (kind == RuleDuration.Kind.ONE_USE) {
            duration = RuleDuration.oneUse();
        } else if (kind == RuleDuration.Kind.UNTIL) {
            duration = RuleDuration.until((Long) d.get("untilMs"));
        } else {
            Set<DayOfWeek> days = EnumSet.noneOf(DayOfWeek.class);
            for (Object day : (List<?>) d.get("days")) days.add(DayOfWeek.valueOf((String) day));
            duration = RuleDuration.schedule(days, ((Long) d.get("startMinute")).intValue(),
                    ((Long) d.get("endMinute")).intValue(), (String) d.get("zone"));
        }
        return new Rule((String) m.get("id"), (String) m.get("app"), ActionCategory.valueOf((String) m.get("category")),
                targetFromMap((Map<?, ?>) m.get("target")), Effect.valueOf((String) m.get("effect")), duration);
    }

    private static Map<String, Object> targetToMap(Target t) {
        if (t == null) return null;
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("kind", t.kind.name());
        m.put("id", t.id);
        return m;
    }

    private static Target targetFromMap(Map<?, ?> m) {
        if (m == null) return null;
        String id = (String) m.get("id");
        return Target.Kind.valueOf((String) m.get("kind")) == Target.Kind.GROUP ? Target.group(id) : Target.contact(id);
    }

    static String write(Object value) {
        StringBuilder out = new StringBuilder();
        write(value, out);
        return out.toString();
    }

    private static void write(Object v, StringBuilder out) {
        if (v == null) {
            out.append("null");
        } else if (v instanceof String) {
            writeString((String) v, out);
        } else if (v instanceof Long || v instanceof Boolean) {
            out.append(v);
        } else if (v instanceof Map) {
            out.append('{');
            boolean first = true;
            for (Map.Entry<?, ?> e : ((Map<?, ?>) v).entrySet()) {
                if (!first) out.append(',');
                first = false;
                writeString((String) e.getKey(), out);
                out.append(':');
                write(e.getValue(), out);
            }
            out.append('}');
        } else if (v instanceof List) {
            out.append('[');
            boolean first = true;
            for (Object item : (List<?>) v) {
                if (!first) out.append(',');
                first = false;
                write(item, out);
            }
            out.append(']');
        } else {
            throw new IllegalArgumentException("cannot write " + v.getClass());
        }
    }

    private static void writeString(String s, StringBuilder out) {
        out.append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '"' || c == '\\') out.append('\\').append(c);
            else if (c < 0x20) out.append(String.format("\\u%04x", (int) c));
            else out.append(c);
        }
        out.append('"');
    }

    static Object read(String json) {
        Reader r = new Reader(json);
        Object v = r.value();
        r.skipSpace();
        if (r.pos != json.length()) throw r.error("trailing text");
        return v;
    }

    private static final class Reader {
        private final String s;
        private int pos;

        Reader(String s) {
            this.s = s;
        }

        Object value() {
            skipSpace();
            if (pos >= s.length()) throw error("unexpected end");
            char c = s.charAt(pos);
            if (c == '{') return object();
            if (c == '[') return array();
            if (c == '"') return string();
            if (s.startsWith("null", pos)) { pos += 4; return null; }
            if (s.startsWith("true", pos)) { pos += 4; return Boolean.TRUE; }
            if (s.startsWith("false", pos)) { pos += 5; return Boolean.FALSE; }
            int start = pos;
            if (c == '-') pos++;
            while (pos < s.length() && Character.isDigit(s.charAt(pos))) pos++;
            if (start == pos || (c == '-' && pos == start + 1)) throw error("unexpected character");
            return Long.parseLong(s.substring(start, pos));
        }

        private Map<String, Object> object() {
            Map<String, Object> m = new LinkedHashMap<>();
            pos++;
            skipSpace();
            if (peek('}')) return m;
            do {
                skipSpace();
                String key = string();
                skipSpace();
                expect(':');
                m.put(key, value());
                skipSpace();
            } while (peek(','));
            expect('}');
            return m;
        }

        private List<Object> array() {
            List<Object> list = new ArrayList<>();
            pos++;
            skipSpace();
            if (peek(']')) return list;
            do {
                list.add(value());
                skipSpace();
            } while (peek(','));
            expect(']');
            return list;
        }

        private String string() {
            expect('"');
            StringBuilder out = new StringBuilder();
            while (true) {
                if (pos >= s.length()) throw error("unterminated string");
                char c = s.charAt(pos++);
                if (c == '"') return out.toString();
                if (c != '\\') { out.append(c); continue; }
                char e = s.charAt(pos++);
                switch (e) {
                    case 'n': out.append('\n'); break;
                    case 't': out.append('\t'); break;
                    case 'r': out.append('\r'); break;
                    case 'b': out.append('\b'); break;
                    case 'f': out.append('\f'); break;
                    case 'u': out.append((char) Integer.parseInt(s.substring(pos, pos + 4), 16)); pos += 4; break;
                    default: out.append(e);
                }
            }
        }

        private boolean peek(char c) {
            if (pos < s.length() && s.charAt(pos) == c) { pos++; return true; }
            return false;
        }

        private void expect(char c) {
            if (!peek(c)) throw error("expected " + c);
        }

        void skipSpace() {
            while (pos < s.length() && Character.isWhitespace(s.charAt(pos))) pos++;
        }

        IllegalArgumentException error(String what) {
            return new IllegalArgumentException("rule store JSON: " + what + " at " + pos);
        }
    }
}
