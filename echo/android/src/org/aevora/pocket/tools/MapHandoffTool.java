package org.aevora.pocket.tools;

import java.util.Arrays;
import java.util.Collections;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Opens one explicitly reviewed map search or navigation destination. */
public final class MapHandoffTool extends Tool {
    public interface Launcher { void open() throws ToolException; }
    public interface Resolver { MapHandoffTool resolve(Request request) throws ToolException; }
    public static final String PLAN_NAME = "phone.map.request";
    public static final String DIRECTIONS_NAME = "phone.nav.start";
    public static final String SEARCH_NAME = "phone.map.search";
    public static final int SPECIFICATION_LIMIT = 560;
    public static final ToolSpec PLAN_SPEC = new ToolSpec(PLAN_NAME, "Open a map search or directions",
        Schema.object(Collections.singletonList("request"), "request", Schema.string(1, SPECIFICATION_LIMIT)),
        SideEffect.REVERSIBLE, Category.OPEN, HandOff.TO_APP, NetworkUse.SENDS_DATA, true,
        args -> String.valueOf(args.get("request")), null);

    private static final Pattern SEARCH = Pattern.compile("(?iu)^show map for(?:\\s+(.*))?$");
    private static final Pattern OPEN = Pattern.compile("(?iu)^(?:open|launch)\\s+(?:google\\s+)?maps?$");
    private static final Pattern DIRECTIONS = Pattern.compile("(?iu)^(?:(?:open|launch)\\s+(?:google\\s+)?maps?\\s+and\\s+)?"
        + "(?:(?:(?:get|show|give me)\\s+)?(?:(walking|driving|cycling|transit)\\s+)?directions\\s+(to|from)|navigate\\s+(to))"
        + "(?:\\s+(.*))?$");
    private static final Pattern MODE_SUFFIX = Pattern.compile("(?iu)\\s+by\\s+(car|foot|bike|bicycle|bus|train|"
        + "public transport|walking|driving|cycling|transit)[.!?]*$");
    private static final Pattern TO = Pattern.compile("(?iu)\\s+to\\s+");
    private static final Pattern FROM = Pattern.compile("(?iu)\\s+from\\s+");
    private static final Pattern GO = Pattern.compile("(?iu)^go to(?: this location on)?\\s+(?:google\\s+)?maps?\\s*[:,-]?\\s*(.+)$");
    private static final Pattern GO_SUFFIX = Pattern.compile("(?iu)^go to\\s+(.+?)\\s+(?:in|on)\\s+(?:google\\s+)?maps?$");
    private static final String ENTER_MAP_DESTINATION = "(?iu)^(?:open|launch)\\s+(?:google\\s+)?maps?\\s+and\\s+"
        + "(?:enter|put(?:\\s+in)?|use)\\s+";
    private static final Pattern ENTER = Pattern.compile(ENTER_MAP_DESTINATION
        + "(.+?)(?:\\s+as\\s+(?:the\\s+)?destination)?$");
    private static final Pattern ENTER_POSTCODE_ROUTE = Pattern.compile(ENTER_MAP_DESTINATION
        + "(?:(?:an?|the)\\s+)?(?:directions?|route)\\s+(?:via|using|with)\\s+(.+)$");
    private static final Pattern POSTCODE_PREFIX = Pattern.compile("(?iu)^(?:the\\s+)?(?:post\\s*code|postal\\s+code|zip\\s+code)\\b\\s*[:,-]?\\s*");
    private static final Pattern DIRECTIONS_BY_POSTCODE = Pattern.compile("(?iu)^(?:(?:open|launch)\\s+(?:google\\s+)?maps?\\s+and\\s+)?"
        + "(?:(?:get|show|give me)\\s+)?directions\\s+(?:via|using)\\s+(.+)$");
    private static final Pattern POSTCODE = Pattern.compile("(?iu)^(?:GIR\\s*0AA|[A-Z]{1,2}\\d[A-Z\\d]?\\s*\\d[A-Z]{2}|"
        + "\\d{4}[- ]\\d{3}|\\d{5}(?:-\\d{4})?)$");

    private static final Pattern UK_POSTCODE = Pattern.compile("GIR0AA|[A-Z]{1,2}[0-9][A-Z0-9]?[0-9][A-Z]{2}");
    private static final Pattern PORTUGUESE_POSTCODE = Pattern.compile("[0-9]{4}-[0-9]{3}");
    private static final java.util.List<String> SPOKEN_DIGITS = Arrays.asList(
        "zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine");

    public static final class Request {
        public final String place, origin;
        public final Mode mode;
        public final boolean directions, open;

        private Request(String place, boolean directions, boolean open) {
            this(place, "", null, directions, open);
        }

        private Request(String place, String origin, Mode mode, boolean directions, boolean open) {
            this.place = place;
            this.origin = origin;
            this.mode = mode;
            this.directions = directions;
            this.open = open;
        }

        public Request checked() {
            return new Request(MapHandoffTool.place(place), origin.isEmpty() ? "" : MapHandoffTool.place(origin), mode,
                directions, open);
        }

        public String details() {
            return directions ? "Destination · " + place + "\nStarting point · "
                + (origin.isEmpty() ? "Use or choose in Maps" : origin) + "\nTravel mode · "
                + (mode == null ? "Choose in Maps" : mode.label) : "Search · " + place;
        }
    }

    public enum Mode {
        DRIVING("driving", "Driving"), WALKING("walking", "Walking"),
        BICYCLING("bicycling", "Cycling"), TRANSIT("transit", "Public transport");

        public final String parameter, label;
        Mode(String parameter, String label) { this.parameter = parameter; this.label = label; }

        private static Mode named(String text) {
            if (text == null) return null;
            switch (text.toLowerCase(java.util.Locale.ROOT)) {
                case "car": case "driving": return DRIVING;
                case "foot": case "walking": return WALKING;
                case "bike": case "bicycle": case "cycling": return BICYCLING;
                default: return TRANSIT;
            }
        }
    }

    public static Request request(String text) {
        String command = text.trim().replaceFirst("(?iu)^please\\s+", "");
        if (OPEN.matcher(command).matches()) return new Request("", false, true);
        Matcher search = SEARCH.matcher(command);
        if (search.matches()) return new Request(destination(search.group(1)), false, false);
        Matcher directions = DIRECTIONS.matcher(command);
        if (directions.matches()) {
            String rest = directions.group(4) == null ? "" : directions.group(4);
            Mode mode = Mode.named(directions.group(1));
            Matcher suffix = MODE_SUFFIX.matcher(rest);
            if (suffix.find()) {
                mode = Mode.named(suffix.group(1));
                rest = rest.substring(0, suffix.start());
            }
            if ("from".equalsIgnoreCase(directions.group(2))) {
                String[] endpoints = TO.split(rest, 2);
                return new Request(endpoints.length == 2 ? destination(endpoints[1]) : "", destination(endpoints[0]), mode, true, false);
            }
            String[] endpoints = FROM.split(rest, 2);
            return new Request(destination(endpoints[0]), endpoints.length == 2 ? destination(endpoints[1]) : "", mode, true, false);
        }
        Matcher go = GO.matcher(command);
        if (go.matches()) return new Request(destination(go.group(1)), true, false);
        Matcher suffix = GO_SUFFIX.matcher(command);
        if (suffix.matches()) return new Request(destination(suffix.group(1)), true, false);
        Matcher enterRoute = ENTER_POSTCODE_ROUTE.matcher(command);
        if (enterRoute.matches()) {
            String place = destination(enterRoute.group(1));
            return new Request(POSTCODE.matcher(place).matches() ? place : "", true, false);
        }
        Matcher enter = ENTER.matcher(command);
        if (enter.matches()) return new Request(destination(enter.group(1)), true, false);
        Matcher byPostcode = DIRECTIONS_BY_POSTCODE.matcher(command);
        if (byPostcode.matches() && POSTCODE_PREFIX.matcher(byPostcode.group(1)).find()) {
            String place = destination(byPostcode.group(1));
            if (POSTCODE.matcher(place).matches()) return new Request(place, true, false);
        }
        if (command.regionMatches(true, 0, "go to ", 0, 6)) {
            String place = destination(command.substring(6));
            if (POSTCODE.matcher(place).matches()) return new Request(place, true, false);
        }
        String standalone = destination(command);
        if (POSTCODE.matcher(standalone).matches()
                && (!standalone.matches("\\d{5}") || POSTCODE_PREFIX.matcher(command).find()))
            return new Request(standalone, true, false);
        return null;
    }

    private static String destination(String raw) {
        if (raw == null) return "";
        String value = POSTCODE_PREFIX.matcher(raw.trim()).replaceFirst("");
        String withoutPunctuation = value.replaceFirst("[.!?]+$", "").trim();
        String spoken = spokenPostcode(withoutPunctuation);
        if (spoken != null) return spoken;
        return POSTCODE.matcher(withoutPunctuation).matches() ? withoutPunctuation : value;
    }

    private static String spokenPostcode(String value) {
        if (value.length() > 64 || !value.matches("[A-Za-z0-9 -]+")) return null;
        StringBuilder compact = new StringBuilder();
        for (String token : value.toLowerCase(java.util.Locale.ROOT).split(" +")) {
            int digit = SPOKEN_DIGITS.indexOf(token);
            if (digit >= 0) compact.append(digit);
            else if ("dash".equals(token) || "hyphen".equals(token)) compact.append('-');
            else compact.append(token.toUpperCase(java.util.Locale.ROOT));
        }
        String code = compact.toString();
        if (PORTUGUESE_POSTCODE.matcher(code).matches()) return code;
        if (!UK_POSTCODE.matcher(code).matches()) return null;
        int split = code.length() - 3;
        return code.substring(0, split) + " " + code.substring(split);
    }

    public static String place(String raw) {
        String place = raw.trim();
        if (place.isEmpty() || place.length() > 240 || raw.matches("(?s).*[\\p{Cc}\\p{Cf}].*"))
            throw new IllegalArgumentException("Enter one place or address on a single line, up to 240 characters.");
        return place;
    }

    public static Request planRequest(String value) throws ToolException {
        if (value.codePoints().anyMatch(c -> Character.isISOControl(c)
                || Character.getType(c) == Character.LINE_SEPARATOR || Character.getType(c) == Character.PARAGRAPH_SEPARATOR))
            throw new ToolException(ToolException.INVALID_INPUT, "Use a map request on one line.");
        Request request = request(value);
        if (request == null || request.open)
            throw new ToolException(ToolException.INVALID_INPUT, "Use a map search or directions with a destination.");
        try {
            return request.checked();
        } catch (IllegalArgumentException error) {
            throw new ToolException(ToolException.INVALID_INPUT, error.getMessage());
        }
    }

    public final Map<String, Object> arguments;
    public final String label, destination;
    private final boolean directions;
    private final Launcher launcher;

    public MapHandoffTool(Request request, String destination, String component, String label,
                          Launcher launcher) {
        super(new ToolSpec(request.directions ? DIRECTIONS_NAME : SEARCH_NAME, request.directions ? "Open directions" : "Show a map",
            Schema.object(Arrays.asList("place", "origin", "travelMode", "component"), "place", Schema.string(1, 240),
                "origin", Schema.string(0, 240), "travelMode", Schema.string(0, 16), "component", Schema.string(1, 512)),
            SideEffect.REVERSIBLE, Category.OPEN, HandOff.TO_APP, NetworkUse.SENDS_DATA, true, args -> request.details(), null));
        this.label = label;
        this.destination = destination;
        this.directions = request.directions;
        this.launcher = launcher;
        this.arguments = ToolArguments.snapshot(Schema.map("place", request.place, "origin", request.origin,
            "travelMode", request.mode == null ? "" : request.mode.parameter, "component", component));
    }

    @Override protected ToolResult perform(Map<String, Object> args) {
        if (!arguments.equals(args)) return ToolResult.failure(ToolException.GRANT_INVALID, "The reviewed destination changed.");
        try {
            launcher.open();
            return ToolResult.success(directions ? "Destination opened in Maps." : "Map search opened.", Collections.emptyMap());
        } catch (ToolException error) {
            return ToolResult.failure(error.code, error.getMessage());
        }
    }
}
