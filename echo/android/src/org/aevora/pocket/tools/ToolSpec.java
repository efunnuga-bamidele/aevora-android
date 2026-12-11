package org.aevora.pocket.tools;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/** Everything the planner, the Guardian and the approval sheet need to know about one tool. */
public final class ToolSpec {
    public interface Summariser { String summarise(Map<String, Object> args); }
    /** Semantic checks beyond the schema; returns error messages. */
    public interface Checker { List<String> check(Map<String, Object> args); }

    public final String name;
    public final String description;
    public final Map<String, Object> argsSchema;
    public final SideEffect effect;
    public final Category category;
    public final HandOff handOff;
    public final NetworkUse network;
    public final boolean brainCallable;
    private final Summariser summariser;
    private final Checker checker;

    public ToolSpec(String name, String description, Map<String, Object> argsSchema, SideEffect effect, Category category,
                    HandOff handOff, NetworkUse network, boolean brainCallable, Summariser summariser, Checker checker) {
        if (name == null || !name.matches("[a-z]+(\\.[a-z]+)+")) throw new IllegalArgumentException("Bad tool name " + name);
        this.name = name;
        this.description = description;
        this.argsSchema = argsSchema;
        this.effect = effect;
        this.category = category;
        this.handOff = handOff;
        this.network = network;
        this.brainCallable = brainCallable;
        this.summariser = summariser;
        this.checker = checker;
    }

    /** The argument schema as a JSON Schema string. */
    public String argsSchemaJson() { return Json.write(argsSchema); }

    /** Schema validation, then the tool's own checks; empty when the arguments are acceptable. */
    public List<String> check(Map<String, Object> args) {
        List<String> errors = new ArrayList<String>();
        Schema.validate(argsSchema, args, "args", errors);
        if (errors.isEmpty() && checker != null) errors.addAll(checker.check(args));
        return Collections.unmodifiableList(errors);
    }

    /** One-line plain-English description of what the call will do, for approval prompts. */
    public String summarise(Map<String, Object> args) { return summariser.summarise(args); }
}
