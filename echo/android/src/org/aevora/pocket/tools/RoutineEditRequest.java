package org.aevora.pocket.tools;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Stages routine edits in the editor. The saved definition still needs review. */
public final class RoutineEditRequest {
    private enum Change { OPEN, ADD, REMOVE, MOVE }

    private static final String STEP = "(?:the +)?(?:step +)?([0-9]{1,2}(?:st|nd|rd|th)?|[a-z]+)(?: +step)?";
    private static final Pattern EDIT = Pattern.compile("^edit\\s+routine(?:\\s+(.*))?$", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private static final Pattern ADD = Pattern.compile("^add\\s+(.+?)\\s+to\\s+routine(?:\\s+(.*))?$", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private static final Pattern REMOVE = Pattern.compile("(?i)^remove +" + STEP + " +from +routine(?: +(.*))?$");
    private static final Pattern MOVE = Pattern.compile("(?i)^move +" + STEP + " +to +(?:position +)?" + STEP + " +in +routine(?: +(.*))?$");
    private static final List<String> ORDINALS = Arrays.asList("first", "second", "third", "fourth", "fifth",
        "sixth", "seventh", "eighth", "ninth", "tenth", "eleventh", "twelfth", "thirteenth", "fourteenth",
        "fifteenth", "sixteenth", "seventeenth", "eighteenth", "nineteenth", "twentieth");
    private static final List<String> SPOKEN_NUMBERS = Arrays.asList("one", "two", "three", "four", "five",
        "six", "seven", "eight", "nine", "ten", "eleven", "twelve", "thirteen", "fourteen",
        "fifteen", "sixteen", "seventeen", "eighteen", "nineteen", "twenty");

    public final String name, addition;
    private final Change change;
    private final String source, destination;

    private RoutineEditRequest(Change change, String name, String addition, String source, String destination) {
        this.change = change;
        this.name = name == null ? "" : name.trim();
        this.addition = addition;
        this.source = source;
        this.destination = destination;
    }

    public static RoutineEditRequest read(String text) {
        String command = text.trim().replaceFirst("(?i)^please\\s+", "");
        Matcher edit = EDIT.matcher(command);
        if (edit.matches()) return new RoutineEditRequest(Change.OPEN, edit.group(1), "", null, null);
        Matcher add = ADD.matcher(command);
        if (add.matches()) return new RoutineEditRequest(Change.ADD, add.group(2), add.group(1).trim(), null, null);
        command = command.replaceAll("[ \\t]+", " ");
        Matcher remove = REMOVE.matcher(command);
        if (remove.matches()) return new RoutineEditRequest(Change.REMOVE, remove.group(2), "", remove.group(1), null);
        Matcher move = MOVE.matcher(command);
        return move.matches() ? new RoutineEditRequest(Change.MOVE, move.group(3), "", move.group(1), move.group(2)) : null;
    }

    public String preview(String sequence) {
        if (change == Change.OPEN || change == Change.ADD) return sequence;
        List<String> steps = new ArrayList<>();
        for (String line : sequence.split("\\R")) if (!line.trim().isEmpty()) steps.add(line);
        int from = position(source, steps.size());
        if (change == Change.REMOVE) {
            if (steps.size() == 1) throw new IllegalArgumentException("Keep at least one step in a routine.");
            steps.remove(from);
        } else {
            int to = position(destination, steps.size());
            if (from != to) steps.add(to, steps.remove(from));
        }
        return String.join("\n", steps);
    }

    private static int position(String reference, int count) {
        String word = reference.toLowerCase(Locale.ROOT);
        int position = "last".equals(word) ? count : ORDINALS.indexOf(word) + 1;
        if (position == 0) position = SPOKEN_NUMBERS.indexOf(word) + 1;
        if (position == 0 && Character.isDigit(word.charAt(0)))
            position = Integer.parseInt(word.replaceFirst("(?:st|nd|rd|th)$", ""));
        if (position < 1 || position > count)
            throw new IllegalArgumentException("Choose a step from 1 to " + count + ".");
        return position - 1;
    }
}
