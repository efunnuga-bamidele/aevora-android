package org.aevora.pocket.tools;

import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.util.Collections;
import java.util.Map;

/** Builds one exact Google Play search or listing handoff. */
public final class PlayStoreTool extends Tool {
    public static final String DESTINATION = "com.android.vending";
    public interface Launcher { void open(String url) throws ToolException; }

    public final String url;
    public final String lookup;
    public final boolean listing;
    public final Map<String, Object> arguments;
    private final Launcher launcher;

    public PlayStoreTool(String input, boolean listing, Launcher launcher) {
        super(new ToolSpec("phone.play.lookup", "Look up an app on Google Play",
            Schema.object(Collections.singletonList("url"), "url", Schema.string(1, 2048)),
            SideEffect.REVERSIBLE, Category.WEB, HandOff.TO_APP, NetworkUse.SENDS_DATA, true,
            args -> "Open " + args.get("url") + " in Google Play.", null));
        this.lookup = input.trim();
        this.listing = listing;
        this.url = playUrl(lookup, listing);
        this.arguments = Collections.singletonMap("url", url);
        this.launcher = launcher;
    }

    private static String playUrl(String input, boolean listing) {
        String root = "https://play.google.com/store/";
        if (listing) {
            if (input.length() > 255 || !input.matches("[a-zA-Z][a-zA-Z0-9_]*(\\.[a-zA-Z][a-zA-Z0-9_]*)+"))
                throw new IllegalArgumentException("Use the exact Android package name for a Google Play listing.");
            return root + "apps/details?id=" + input;
        }
        if (input.isEmpty() || input.length() > 120 || input.matches("(?s).*[\\p{Cc}\\p{Cf}].*"))
            throw new IllegalArgumentException("Enter a Google Play search using 1 to 120 characters on one line.");
        try {
            return root + "search?q=" + URLEncoder.encode(input, "UTF-8").replace("+", "%20") + "&c=apps";
        } catch (UnsupportedEncodingException error) {
            throw new IllegalStateException("UTF-8 unavailable", error);
        }
    }

    @Override protected ToolResult perform(Map<String, Object> args) {
        if (!arguments.equals(args)) return ToolResult.failure(ToolException.GRANT_INVALID, "The approved Google Play link changed.");
        try {
            launcher.open(url);
            return ToolResult.success("Opened Google Play.", Collections.emptyMap());
        } catch (ToolException error) {
            return ToolResult.failure(error.code, error.getMessage());
        }
    }
}
