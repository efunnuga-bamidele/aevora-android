package org.aevora.pocket.tools;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Lookup of tool specs (and, when built from tools, their implementations) by name. */
public final class ToolRegistry {
    private final Map<String, ToolSpec> specs = new LinkedHashMap<String, ToolSpec>();
    private final Map<String, Tool> tools = new LinkedHashMap<String, Tool>();

    /** Spec-only registry, used for plan validation, grammars and approvals. */
    public ToolRegistry(List<ToolSpec> specs) {
        for (ToolSpec s : specs) {
            if (this.specs.put(s.name, s) != null) throw new IllegalArgumentException("Duplicate tool " + s.name);
        }
    }

    public static ToolRegistry withTools(List<Tool> tools) {
        List<ToolSpec> specs = new ArrayList<ToolSpec>();
        for (Tool t : tools) specs.add(t.spec);
        ToolRegistry registry = new ToolRegistry(specs);
        for (Tool t : tools) registry.tools.put(t.spec.name, t);
        return registry;
    }

    /** Null when no tool has this name (UNKNOWN_TOOL). */
    public ToolSpec spec(String name) { return specs.get(name); }

    /** Null when the tool is unknown or this registry holds specs only. */
    public Tool tool(String name) { return tools.get(name); }

    public List<ToolSpec> all() { return Collections.unmodifiableList(new ArrayList<ToolSpec>(specs.values())); }

    public List<String> names() { return Collections.unmodifiableList(new ArrayList<String>(specs.keySet())); }
}
