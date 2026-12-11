package org.aevora.pocket.tools;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Immutable ECHO-Plan v1 for the registered local tools. */
public final class ActionPlan {
    public static final int MAX_STEPS = 20;
    private static final Set<String> ROOT_KEYS = keys("echoPlan", "planId", "goal", "steps");
    private static final Set<String> STEP_KEYS = keys("id", "tool", "args", "dependsOn", "expect");
    private static final Set<String> EXPECT_KEYS = keys("type", "field", "equals");

    public final String id;
    public final String goal;
    /** Dependency order, stable among independent steps ready at the same time. */
    public final List<Step> steps;

    private ActionPlan(String id, String goal, List<Step> steps) {
        this.id = id;
        this.goal = goal;
        this.steps = Collections.unmodifiableList(new ArrayList<>(steps));
    }

    public static final class Step {
        public final String id, tool;
        public final Map<String, Object> args;
        public final List<String> dependencies;
        public final Expectation expect;
        private Step(String id, String tool, Map<String, Object> args, List<String> dependencies, Expectation expect) {
            this.id = id;
            this.tool = tool;
            this.args = args;
            this.dependencies = Collections.unmodifiableList(dependencies);
            this.expect = expect;
        }
    }

    public static final class Expectation {
        public final String field, value;
        private Expectation(String field, String value) { this.field = field; this.value = value; }
        public boolean matches(ToolResult result) { return result.ok && value.equals(result.data.get(field)); }
    }

    public static ActionPlan parse(String raw, ToolRegistry registry) throws ToolException {
        try {
            return validate(object(Json.parse(raw), "Plan"), registry);
        } catch (Json.ParseException | IllegalArgumentException error) {
            throw invalid(error.getMessage());
        }
    }

    /** Converts explicit command lines into a reviewed plan before any tool can run. */
    public static ActionPlan fromLines(String raw, ToolRegistry registry) throws ToolException {
        List<Object> steps = new ArrayList<>();
        for (String line : raw.split("\\R")) {
            String command = line.trim();
            if (command.isEmpty()) continue;
            int space = command.indexOf(' ');
            String name = (space < 0 ? command : command.substring(0, space)).toLowerCase(java.util.Locale.ROOT);
            String value = space < 0 ? "" : command.substring(space + 1).trim();
            String tool;
            Map<String, Object> args;
            if (openAppLine(command)) {
                tool = OpenAppTool.NAME;
                args = Collections.singletonMap("app", command.substring("open app".length()).trim());
            } else if (name.equals("calculate") || name.equals("/calc")) {
                tool = CalculateTool.NAME;
                args = Collections.singletonMap("expression", value);
            } else if (name.equals("timer") || name.equals("/timer")) {
                tool = TimerTool.NAME;
                args = Collections.singletonMap("seconds", TimerTool.parseSeconds(value));
            } else if (name.equals("alarm") || name.equals("/alarm")) {
                tool = AlarmTool.NAME;
                args = Collections.singletonMap("alarm", value);
            } else if (name.equals("map") || name.equals("/map")) {
                tool = MapHandoffTool.PLAN_NAME;
                args = Collections.singletonMap("request", value);
            } else if (name.equals("calendar")) {
                tool = CalendarDraftTool.PLAN_NAME;
                args = Collections.singletonMap("event", value);
            } else {
                throw invalid("Use calculate, timer, alarm, map, calendar or open app for each sequence line.");
            }
            addOrderedStep(steps, tool, args);
            if (steps.size() > MAX_STEPS) throw invalid("A plan can contain up to 20 steps.");
        }
        return validate(draftRoot("Run your sequence", steps), registry);
    }

    public static ActionPlan fromDraft(String output, String request, ToolRegistry registry) throws ToolException {
        List<Object> steps = new ArrayList<>();
        List<?> source = draftSteps(output);
        for (Object value : source) {
            Map<String, Object> step = draftStep(value);
            if (step.containsKey("calculate")) {
                String expression = draftExpression(step.get("calculate"), false);
                addOrderedStep(steps, CalculateTool.NAME, Collections.singletonMap("expression", expression));
            } else if (step.get("timerSeconds") instanceof Long) {
                if (steps.size() + 1 != source.size()) throw invalid("Put the Clock handoff last.");
                addOrderedStep(steps, TimerTool.NAME, Collections.singletonMap("seconds", step.get("timerSeconds")));
            } else {
                throw invalid("Unknown action in the draft.");
            }
        }
        return validate(draftRoot(request, steps), registry);
    }

    public static String routineDraft(String output, String request, ToolRegistry registry) throws ToolException {
        List<String> lines = new ArrayList<>();
        for (Object value : draftSteps(output)) {
            Map<String, Object> step = draftStep(value);
            if (step.containsKey("calculate")) {
                lines.add("calculate " + draftExpression(step.get("calculate"), true));
            } else if (step.get("timerSeconds") instanceof Long) {
                lines.add("timer " + step.get("timerSeconds") + "s");
            } else if (step.containsKey("timerInput")) {
                String slot = "{" + text(step.get("timerInput"), 24, "Timer input") + "}";
                if (!RoutineTemplate.SLOT.matcher(slot).matches()) throw invalid("Use a valid timer input name.");
                lines.add("timer " + slot);
            } else if (step.containsKey("openApp")) {
                lines.add("open app " + draftLine(step.get("openApp"), 100, "App name"));
            } else if (step.containsKey("alarm")) {
                lines.add("alarm " + draftLine(step.get("alarm"), AlarmTool.SPECIFICATION_LIMIT, "Alarm"));
            } else if (step.containsKey("map")) {
                lines.add("map " + draftLine(step.get("map"), MapHandoffTool.SPECIFICATION_LIMIT, "Map request"));
            } else if (step.containsKey("calendar")) {
                String event = draftLine(step.get("calendar"), CalendarDraftTool.SPECIFICATION_LIMIT, "Calendar event");
                String title = CalendarDraftTool.planDraft(event, java.time.ZoneOffset.UTC).title;
                if (!request.contains(title)) throw invalid("The draft changed the event title. Name it explicitly or enter it in the routine editor.");
                lines.add("calendar " + event);
            } else {
                throw invalid("Unknown action in the draft.");
            }
        }
        String sequence = String.join("\n", lines);
        try {
            fromLines(RoutineTemplate.parse(sequence).forStructuralReview(), registry);
        } catch (IllegalArgumentException error) {
            throw invalid(error.getMessage());
        }
        return sequence;
    }

    private static String draftLine(Object value, int limit, String field) throws ToolException {
        String text = text(value, limit, field).trim();
        if (text.isEmpty() || text.codePoints().anyMatch(c -> Character.isISOControl(c)
                || Character.getType(c) == Character.LINE_SEPARATOR || Character.getType(c) == Character.PARAGRAPH_SEPARATOR)
                || text.contains("{") || text.contains("}"))
            throw invalid(field + " must be on one line.");
        return text;
    }

    static boolean openAppLine(String line) {
        int length = "open app".length();
        return line.regionMatches(true, 0, "open app", 0, length)
            && (line.length() == length || Character.isWhitespace(line.charAt(length)));
    }

    private static List<?> draftSteps(String output) throws ToolException {
        if (output == null || output.length() > 2_000) throw invalid("The model did not return a valid action draft.");
        Map<String, Object> draft;
        try {
            draft = object(Json.parse(output), "Draft");
        } catch (Json.ParseException error) {
            throw invalid("The model did not return a valid action draft.");
        }
        if (draft.equals(Collections.singletonMap("unsupported", true))) {
            throw new ToolException("UNSUPPORTED_REQUEST", "ECHO could not draft those actions. Try explicit calculations or one timer with a duration.");
        }
        if (draft.size() != 1 || !(draft.get("steps") instanceof List))
            throw invalid("The model did not return a valid action draft.");
        List<?> source = (List<?>)draft.get("steps");
        if (source.isEmpty() || source.size() > PlanDraft.MAX_STEPS)
            throw invalid("A draft needs between 1 and " + PlanDraft.MAX_STEPS + " steps.");
        return source;
    }

    private static Map<String, Object> draftStep(Object value) throws ToolException {
        Map<String, Object> step = object(value, "Draft step");
        if (step.size() != 1) throw invalid("Each draft step must contain exactly one action.");
        return step;
    }

    private static String draftExpression(Object value, boolean routine) throws ToolException {
        String expression = text(value, PlanDraft.EXPRESSION_LIMIT, "Expression").trim();
        String operands = routine ? RoutineTemplate.SLOT.matcher(expression).replaceAll("(0)") : expression;
        if (!operands.matches("[0-9+*/().^% -]+") || !operands.matches(".*[0-9].*"))
            throw invalid("A drafted calculation needs numbers or named routine inputs.");
        return expression;
    }

    private static Map<String, Object> draftRoot(String goal, List<Object> steps) {
        return Schema.map("echoPlan", 1L, "planId", UUID.randomUUID().toString(), "goal", goal, "steps", steps);
    }

    private static void addOrderedStep(List<Object> steps, String tool, Map<String, Object> args) {
        int number = steps.size() + 1;
        List<String> dependencies = number > 1 ? Collections.singletonList("s" + (number - 1)) : Collections.emptyList();
        steps.add(Schema.map("id", "s" + number, "tool", tool, "args", args, "dependsOn", dependencies));
    }

    private static ActionPlan validate(Map<String, Object> root, ToolRegistry registry) throws ToolException {
        checkKeys(root, ROOT_KEYS, "Plan");
        if (!Long.valueOf(1).equals(root.get("echoPlan"))) throw invalid("This ECHO-Plan version is unsupported.");
        String id = identifier(root.get("planId"), "Plan ID");
        String goal = text(root.get("goal"), 240, "Plan goal");
        Object raw = root.get("steps");
        if (!(raw instanceof List) || ((List<?>)raw).isEmpty() || ((List<?>)raw).size() > MAX_STEPS)
            throw invalid("A plan needs between 1 and 20 steps.");
        Map<String, Step> byId = new LinkedHashMap<>();
        for (Object item : (List<?>)raw) {
            Map<String, Object> entry = object(item, "Step");
            checkKeys(entry, STEP_KEYS, "Step");
            String stepId = identifier(entry.get("id"), "Step ID");
            String tool = text(entry.get("tool"), 64, "Tool name");
            ToolSpec spec = registry.spec(tool);
            if (spec == null || !spec.brainCallable) throw invalid("Unavailable tool: " + tool);
            Map<String, Object> args = ToolArguments.snapshot(object(entry.get("args"), "Arguments"));
            List<String> errors = spec.check(args);
            if (!errors.isEmpty()) throw invalid(stepId + ": " + String.join(", ", errors));
            if (AlarmTool.NAME.equals(tool)) parseAlarm((String)args.get("alarm"));
            if (MapHandoffTool.PLAN_NAME.equals(tool)) MapHandoffTool.planRequest((String)args.get("request"));
            if (CalendarDraftTool.PLAN_NAME.equals(tool))
                CalendarDraftTool.planDraft((String)args.get("event"), java.time.ZoneOffset.UTC);
            List<String> dependencies = dependencies(entry.get("dependsOn"));
            Expectation expect = expectation(entry.get("expect"));
            if (expect != null && spec.handOff != HandOff.NONE)
                throw invalid("An Android handoff cannot verify an expectation.");
            if (byId.put(stepId, new Step(stepId, tool, args, dependencies, expect)) != null)
                throw invalid("Duplicate step ID: " + stepId);
        }
        for (Step step : byId.values())
            for (String dep : step.dependencies)
                if (!byId.containsKey(dep)) throw invalid("Unknown dependency: " + dep);
        return new ActionPlan(id, goal, order(byId));
    }

    public static AlarmTool.Alarm parseAlarm(String value) throws ToolException {
        try {
            return AlarmTool.parse(value);
        } catch (IllegalArgumentException error) {
            throw invalid(error.getMessage());
        }
    }

    private static List<Step> order(Map<String, Step> steps) throws ToolException {
        List<Step> result = new ArrayList<>();
        Set<String> ready = new HashSet<>();
        while (result.size() < steps.size()) {
            int count = result.size();
            for (Step step : steps.values()) {
                if (!ready.contains(step.id) && ready.containsAll(step.dependencies)) {
                    result.add(step);
                    ready.add(step.id);
                }
            }
            if (result.size() == count) throw invalid("Plan dependencies form a cycle.");
        }
        return result;
    }

    private static List<String> dependencies(Object raw) throws ToolException {
        if (!(raw instanceof List) || ((List<?>)raw).size() > MAX_STEPS) throw invalid("Invalid dependsOn list.");
        Set<String> unique = new LinkedHashSet<>();
        for (Object item : (List<?>)raw) {
            if (!unique.add(identifier(item, "Dependency ID"))) throw invalid("Repeated dependency.");
        }
        return new ArrayList<>(unique);
    }

    private static Expectation expectation(Object raw) throws ToolException {
        if (raw == null) return null;
        Map<String, Object> expected = object(raw, "Expectation");
        checkKeys(expected, EXPECT_KEYS, "Expectation");
        if (!"tool_returned".equals(expected.get("type"))) throw invalid("This plan expectation is unsupported.");
        return new Expectation(identifier(expected.get("field"), "Expected result field"),
            text(expected.get("equals"), 200, "Expected result value"));
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> object(Object value, String label) throws ToolException {
        if (!(value instanceof Map)) throw invalid(label + " must be a JSON object.");
        return (Map<String, Object>)value;
    }

    private static void checkKeys(Map<String, Object> map, Set<String> keys, String label) throws ToolException {
        if (!keys.containsAll(map.keySet())) throw invalid(label + " contains unexpected properties.");
    }

    private static Set<String> keys(String... names) { return new HashSet<>(Arrays.asList(names)); }

    private static String text(Object value, int limit, String label) throws ToolException {
        if (!(value instanceof String) || ((String)value).trim().isEmpty() || ((String)value).length() > limit)
            throw invalid("Invalid " + label.toLowerCase(java.util.Locale.ROOT) + ".");
        return (String)value;
    }

    private static String identifier(Object value, String label) throws ToolException {
        String text = text(value, 64, label);
        if (!text.matches("[A-Za-z0-9_\\-]{1,64}")) throw invalid("Invalid " + label.toLowerCase(java.util.Locale.ROOT) + ".");
        return text;
    }

    private static ToolException invalid(String detail) {
        return new ToolException(ToolException.INVALID_INPUT, detail);
    }
}
