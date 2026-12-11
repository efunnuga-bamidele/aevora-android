package org.aevora.pocket.tools;

import java.util.Arrays;
import java.util.Collections;
import java.util.Map;

/** Opens one reviewed dialler or SMS draft in the selected default phone app. */
public final class PhoneDraftTool extends Tool {
    public interface Launcher { void open(Draft draft) throws ToolException; }

    public static final class Draft {
        public final String number;
        public final String message;

        private Draft(String number, String message) {
            this.number = number;
            this.message = message;
        }

        public boolean isSms() { return message != null; }
    }

    public static Draft parse(String specification, boolean sms) {
        String[] parts = sms ? specification.split("\\|", 2) : new String[]{specification};
        if (sms && parts.length != 2) throw new IllegalArgumentException("Use draft SMS to <number> | <message>.");
        return forNumber(parts[0], sms ? parts[1] : null);
    }

    public static Draft forNumber(String numberInput, String messageInput) {
        String raw = numberInput.trim();
        if (raw.length() > 40 || !raw.matches("\\+?[0-9(). -]+")) throw invalidNumber();
        String number = raw.replaceAll("[(). -]", "");
        if (!number.matches("(?:\\+[1-9][0-9]{0,14}|[0-9]{1,15})")) throw invalidNumber();
        return new Draft(number, messageInput == null ? null : smsMessage(messageInput));
    }

    public static String smsMessage(String input) {
        String message = input.trim();
        if (message.isEmpty() || message.length() > 1200 || message.matches("(?s).*[\\p{Cc}&&[^\\n\\r\\t]].*"))
            throw new IllegalArgumentException("Use a plain-text SMS draft of up to 1,200 characters.");
        return message;
    }

    private static IllegalArgumentException invalidNumber() {
        return new IllegalArgumentException("Enter one phone number using digits and an optional + country code.");
    }

    public final Draft draft;
    public final String destination, label;
    public final Map<String, Object> arguments;
    private final Launcher launcher;

    public PhoneDraftTool(Draft draft, String destination, String component, String label, Launcher launcher) {
        super(new ToolSpec(draft.isSms() ? "phone.message.draft" : "phone.call.dial",
            draft.isSms() ? "Open an SMS draft" : "Open the dialler",
            Schema.object(Arrays.asList("number", "message", "component"), "number", Schema.string(1, 16),
                "message", Schema.string(0, 1200), "component", Schema.string(1, 512)), SideEffect.REVERSIBLE,
            draft.isSms() ? Category.DRAFT : Category.CALL, HandOff.TO_APP, NetworkUse.SENDS_DATA, true,
            args -> draft.number, null));
        this.draft = draft;
        this.destination = destination;
        this.label = label;
        this.launcher = launcher;
        this.arguments = ToolArguments.snapshot(Schema.map("number", draft.number,
            "message", draft.isSms() ? draft.message : "", "component", component));
    }

    @Override protected ToolResult perform(Map<String, Object> args) {
        if (!arguments.equals(args)) return ToolResult.failure(ToolException.GRANT_INVALID, "The reviewed draft changed.");
        try {
            launcher.open(draft);
            return ToolResult.success(draft.isSms() ? "SMS draft opened in Messages." : "Number opened in the dialler.",
                Collections.emptyMap());
        } catch (ToolException error) {
            return ToolResult.failure(error.code, error.getMessage());
        }
    }
}
