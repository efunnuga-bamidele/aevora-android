package org.aevora.pocket.tools;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Binds numeric routine inputs as operands before Guardian sees the concrete plan. */
public final class RoutineTemplate {
    public enum Type { NUMBER, DURATION }

    static final Pattern SLOT = Pattern.compile("\\{([a-z][a-z0-9_]{0,23})\\}");
    private static final Pattern NUMBER = Pattern.compile("[+-]?[0-9]{1,12}(?:\\.[0-9]{1,8})?");
    private static final int MAX_PARAMETERS = 8;

    private final String sequence;
    public final Map<String, Type> parameters;

    private RoutineTemplate(String sequence, Map<String, Type> parameters) {
        this.sequence = sequence;
        this.parameters = Collections.unmodifiableMap(parameters);
    }

    public static RoutineTemplate parse(String sequence) {
        Map<String, Type> parameters = new LinkedHashMap<>();
        for (String line : sequence.split("\\R")) {
            if (line.indexOf('{') < 0 && line.indexOf('}') < 0) continue;
            String command = line.trim();
            int space = command.indexOf(' ');
            if (space <= 0) throw invalidSlot();
            String verb = command.substring(0, space).toLowerCase(Locale.ROOT);
            String operand = command.substring(space + 1).trim();
            Type type;
            if (verb.equals("calculate") || verb.equals("/calc")) type = Type.NUMBER;
            else if ((verb.equals("timer") || verb.equals("/timer")) && SLOT.matcher(operand).matches()) type = Type.DURATION;
            else throw invalidSlot();

            String remaining = SLOT.matcher(operand).replaceAll("");
            if (remaining.indexOf('{') >= 0 || remaining.indexOf('}') >= 0) throw invalidSlot();
            Matcher slots = SLOT.matcher(operand);
            while (slots.find()) {
                String name = slots.group(1);
                Type earlier = parameters.putIfAbsent(name, type);
                if (earlier != null && earlier != type)
                    throw new IllegalArgumentException("Use different input names for numbers and timer durations.");
                if (parameters.size() > MAX_PARAMETERS) throw new IllegalArgumentException("Use up to eight routine inputs.");
            }
        }
        return new RoutineTemplate(sequence, parameters);
    }

    private static IllegalArgumentException invalidSlot() {
        return new IllegalArgumentException("Use {name} in a calculation or as the whole timer duration. Names use lowercase letters, digits and underscores.");
    }

    public String forStructuralReview() throws ToolException {
        Map<String, String> inputs = new LinkedHashMap<>();
        parameters.forEach((name, type) -> inputs.put(name, type == Type.DURATION ? "1s" : "1"));
        return resolve(inputs);
    }

    public String pinAppDestinations(java.util.List<String> destinations) {
        java.util.Iterator<String> packages = destinations.iterator();
        String[] lines = sequence.split("\\R", -1);
        for (int i = 0; i < lines.length; i++) {
            if (ActionPlan.openAppLine(lines[i].trim())) lines[i] = "open app " + packages.next();
        }
        if (packages.hasNext()) throw new IllegalArgumentException("The reviewed app steps changed.");
        return String.join("\n", lines);
    }

    public String resolve(Map<String, String> inputs) throws ToolException {
        if (!inputs.keySet().equals(parameters.keySet())) throw new IllegalArgumentException("Fill in each routine input.");
        Map<String, String> arguments = new LinkedHashMap<>();
        for (Map.Entry<String, Type> parameter : parameters.entrySet()) {
            String name = parameter.getKey();
            String supplied = inputs.get(name);
            if (supplied == null) throw new IllegalArgumentException("Fill in each routine input.");
            String value = supplied.trim();
            if (parameter.getValue() == Type.DURATION) {
                arguments.put(name, TimerTool.parseSeconds(value) + "s");
            } else {
                if (!NUMBER.matcher(value).matches()) throw new IllegalArgumentException("Enter a number for " + name + ".");
                arguments.put(name, "(" + value + ")");
            }
        }
        Matcher slots = SLOT.matcher(sequence);
        StringBuffer result = new StringBuffer();
        while (slots.find()) slots.appendReplacement(result, Matcher.quoteReplacement(arguments.get(slots.group(1))));
        return slots.appendTail(result).toString();
    }
}
