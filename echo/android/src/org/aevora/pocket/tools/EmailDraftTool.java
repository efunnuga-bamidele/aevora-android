package org.aevora.pocket.tools;

import java.util.Arrays;
import java.util.Collections;
import java.util.Map;

/** Hands one approved, plain-text email draft to an Android composer. */
public final class EmailDraftTool extends Tool {
    public interface Launcher { void open(Draft draft) throws ToolException; }

    public static final class Draft {
        public final String recipient, subject, message;

        private Draft(String recipient, String subject, String message) {
            this.recipient = recipient;
            this.subject = subject;
            this.message = message;
        }
    }

    public static Draft parse(String specification) {
        String[] fields = specification.split("\\|", 3);
        if (fields.length != 3)
            throw new IllegalArgumentException("Use draft email to <address> | <subject> | <message>.");
        return draft(fields[0], fields[1], fields[2]);
    }

    public static Draft draft(String address, String subjectInput, String messageInput) {
        String recipient = address.trim();
        int at = recipient.indexOf('@');
        if (recipient.length() > 254 || at <= 0 || at > 64
                || !recipient.substring(0, at).matches("[A-Za-z0-9_+'-]+(?:\\.[A-Za-z0-9_+'-]+)*")
                || !recipient.substring(at + 1).matches(
                    "[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?(?:\\.[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?)+"))
            throw new IllegalArgumentException("Enter one email address, such as name@example.com.");
        String subject = subjectInput.trim();
        if (subject.isEmpty() || subject.length() > 160 || subjectInput.matches("(?s).*[\\p{Cc}\\p{Cf}].*"))
            throw new IllegalArgumentException("Enter a subject of up to 160 characters on one line.");
        String message = messageInput.trim().replace("\r\n", "\n").replace('\r', '\n');
        if (message.isEmpty() || message.length() > 4_000 || message.matches("(?s).*[\\p{Cc}&&[^\\n\\t]].*"))
            throw new IllegalArgumentException("Enter a plain-text message of up to 4,000 characters.");
        return new Draft(recipient, subject, message);
    }

    public final Draft draft;
    public final String destination, label;
    public final Map<String, Object> arguments;
    private final Launcher launcher;

    public EmailDraftTool(Draft draft, String destination, String component, String label, Launcher launcher) {
        super(new ToolSpec("phone.email.draft", "Open an email draft",
            Schema.object(Arrays.asList("recipient", "subject", "message", "component"),
                "recipient", Schema.string(1, 254), "subject", Schema.string(1, 160), "message", Schema.string(1, 4000),
                "component", Schema.string(1, 512)), SideEffect.REVERSIBLE, Category.DRAFT, HandOff.TO_APP,
            NetworkUse.SENDS_DATA, true, args -> draft.recipient, null));
        this.draft = draft;
        this.destination = destination;
        this.label = label;
        this.launcher = launcher;
        this.arguments = ToolArguments.snapshot(Schema.map("recipient", draft.recipient, "subject", draft.subject,
            "message", draft.message, "component", component));
    }

    @Override protected ToolResult perform(Map<String, Object> args) {
        if (!arguments.equals(args)) return ToolResult.failure(ToolException.GRANT_INVALID, "The reviewed draft changed.");
        try {
            launcher.open(draft);
            return ToolResult.success("Email draft opened. Send it when you’re ready.", Collections.emptyMap());
        } catch (ToolException error) {
            return ToolResult.failure(error.code, error.getMessage());
        }
    }
}
