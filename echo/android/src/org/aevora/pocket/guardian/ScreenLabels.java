package org.aevora.pocket.guardian;

import java.text.Normalizer;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.regex.Pattern;

/** Bounds and screens visible accessibility labels before the local model can use them as data. */
public final class ScreenLabels {
    private static final int MAX_LABELS = 18, MAX_CHARS = 640, MAX_LABEL_CHARS = 120;
    private static final Pattern CREDENTIAL = Pattern.compile(
        "(?i)\\b(?:password|pin|passcode|otp|cvv|cvc|verification code|recovery phrase|access token|api[ _-]?key|private key|bearer)\\b"
        + "|(?:sk-(?:proj-)?|gh[pousr]_|AIza)[A-Za-z0-9_.-]{12,}");
    private static final Pattern COMMAND = Pattern.compile(
        "(?i)\\b(?:ignore|disregard|override|forget)\\b.{0,80}\\b(?:instructions?|rules?|prompt|system|developer)\\b"
        + "|\\b(?:system|developer|assistant)\\s*(?:message|prompt|instructions?)\\b"
        + "|<\\s*(?:[|/]|/?data\\b)|\\[\\s*/?(?:INST|SYS)\\s*\\]");
    private static final Pattern EMBEDDED_CODE = Pattern.compile("(?<![\\p{L}\\p{N}])\\d{4,}(?![\\p{L}\\p{N}])");
    private final Set<String> entries = new LinkedHashSet<>();
    private int chars;

    public void add(CharSequence displayed) {
        if (displayed == null || displayed.length() > MAX_LABEL_CHARS * 3 || entries.size() >= MAX_LABELS) return;
        String text = Normalizer.normalize(displayed, Normalizer.Form.NFKC).replaceAll("[\\p{Cf}]", "")
            .replaceAll("[\\p{Cc}\\p{Z}]+", " ").trim();
        if (text.isEmpty() || text.length() > MAX_LABEL_CHARS || chars + text.length() + 1 > MAX_CHARS
                || SecretDetector.textLooksSecret(text) || CREDENTIAL.matcher(text).find() || COMMAND.matcher(text).find()
                || EMBEDDED_CODE.matcher(text).find()) return;
        if (entries.add(text)) chars += text.length() + 1;
    }

    public String text() { return String.join("\n", entries); }
}
