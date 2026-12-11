package org.aevora.pocket.tools;

import java.util.Arrays;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Opens one reviewed launcher component with no data or extras. */
public final class OpenAppTool extends Tool {
    public static final String NAME = "phone.app.open";
    private static final Pattern APP_REQUEST = Pattern.compile(
        "(?iu)^(?:(?:please|(?:can|could|would) you(?: please)?) )?(open|launch|find) (.+)$");
    private static final Pattern APP_NAME = Pattern.compile("[\\p{L}\\p{N}][\\p{L}\\p{M}\\p{N} ._&'+’()-]{0,254}");
    private static final Pattern REQUEST_END = Pattern.compile("(?iu)(?:[.!?]+| (?:for me|please))$");
    private static final Pattern APP_PREFIX = Pattern.compile("(?iu)^(?:the )?app(?= |$) *");
    private static final Pattern APP_SUFFIX = Pattern.compile("(?iu) app$");
    public static final ToolSpec PLAN_SPEC = new ToolSpec(NAME, "Open an installed app",
        Schema.object(java.util.Collections.singletonList("app"), "app", Schema.string(1, 255)),
        SideEffect.REVERSIBLE, Category.OPEN, HandOff.TO_APP, NetworkUse.NONE, true, args -> "Open " + args.get("app") + ".", null);
    public interface Resolver { OpenAppTool resolve(String name) throws ToolException; }
    public interface Launcher { void open() throws ToolException; }

    public final String destination;
    public final String label;
    public final Map<String, Object> arguments;
    private final Launcher launcher;

    public static String requestedApp(String question) {
        String text = question.trim();
        if (text.indexOf('\n') >= 0 || text.indexOf('\r') >= 0) return null;
        Matcher request = APP_REQUEST.matcher(text.replaceAll("\\s+", " "));
        if (!request.matches()) return null;
        String action = request.group(1), name = request.group(2);
        name = REQUEST_END.matcher(name).replaceFirst("");
        name = REQUEST_END.matcher(name).replaceFirst("");
        if (name.equalsIgnoreCase("an app") || name.equalsIgnoreCase("one of my apps")) return "";
        Matcher prefix = APP_PREFIX.matcher(name);
        boolean explicit = prefix.find();
        if (explicit) name = name.substring(prefix.end());
        else {
            Matcher suffix = APP_SUFFIX.matcher(name);
            explicit = suffix.find();
            if (explicit) name = name.substring(0, suffix.start()).replaceFirst("(?iu)^the ", "");
        }
        if (action.equalsIgnoreCase("find") && !explicit) return null;
        if (explicit) return name;
        if (!explicit && name.matches("(?iu)^(?:a|an|this|that|my|your) .*")) return null;
        return APP_NAME.matcher(name).matches() ? name : null;
    }

    public OpenAppTool(String destination, String component, String label, Launcher launcher) {
        super(new ToolSpec(NAME, "Open an installed app",
            Schema.object(Arrays.asList("package", "component"), "package", Schema.string(1, 255),
                "component", Schema.string(1, 512)), SideEffect.REVERSIBLE, Category.OPEN, HandOff.TO_APP,
            NetworkUse.NONE, true, args -> "Open " + label + ".", null));
        this.destination = destination;
        this.label = label;
        this.arguments = ToolArguments.snapshot(Schema.map("package", destination, "component", component));
        this.launcher = launcher;
    }

    @Override protected ToolResult perform(Map<String, Object> args) {
        if (!arguments.equals(args)) return ToolResult.failure(ToolException.GRANT_INVALID, "The selected app changed.");
        try {
            launcher.open();
            return ToolResult.success("Opened " + label + ".", arguments);
        } catch (ToolException error) {
            return ToolResult.failure(error.code, error.getMessage());
        }
    }
}
