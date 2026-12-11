package org.aevora.pocket.tools;

import java.util.Collections;
import java.util.Map;

/** Deterministic on-device arithmetic registered as calc.evaluate. */
public final class CalculateTool extends Tool {
    public static final String NAME = "calc.evaluate";

    public CalculateTool() {
        super(new ToolSpec(NAME, "Evaluate arithmetic", Schema.object(
            Collections.singletonList("expression"), "expression", Schema.string(1, Calculator.MAX_LENGTH)),
            SideEffect.NONE, Category.COMPUTE, HandOff.NONE, NetworkUse.NONE, true,
            args -> "Calculate " + args.get("expression"), null));
    }

    @Override protected ToolResult perform(Map<String, Object> args) {
        try {
            String answer = Calculator.format(Calculator.evaluate((String)args.get("expression")));
            return ToolResult.success(answer, Collections.singletonMap("result", answer));
        } catch (Calculator.CalcException error) {
            return ToolResult.failure(ToolException.INVALID_INPUT, error.getMessage());
        }
    }
}
