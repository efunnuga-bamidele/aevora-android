package org.aevora.pocket.tools;

import java.util.List;
import java.util.Map;

/**
 * Base for every tool. {@link #execute} captures immutable arguments, redeems the Guardian grant,
 * and only then checks the schema and runs the action with the same arguments.
 */
public abstract class Tool {
    public final ToolSpec spec;

    protected Tool(ToolSpec spec) { this.spec = spec; }

    public final ToolResult execute(ToolContext ctx, Map<String, Object> args) throws ToolException {
        if (ctx == null) throw new ToolException(ToolException.GRANT_INVALID, "No grant was supplied");
        Map<String, Object> snapshot;
        try {
            snapshot = ToolArguments.snapshot(args);
        } catch (IllegalArgumentException error) {
            throw new ToolException(ToolException.INVALID_INPUT, error.getMessage());
        }
        ctx.redeemer.redeem(ctx.grant, spec.name, snapshot);
        List<String> errors = spec.check(snapshot);
        if (!errors.isEmpty()) return ToolResult.failure(ToolException.INVALID_INPUT, String.join("; ", errors));
        return perform(snapshot);
    }

    /** Runs the action with arguments that already passed the grant and the checks. */
    protected abstract ToolResult perform(Map<String, Object> args);
}
