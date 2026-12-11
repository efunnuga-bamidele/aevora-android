package org.aevora.pocket.guardian;

import java.util.Locale;
import java.util.regex.Pattern;

/** Heuristics that keep the assistant from typing secrets. False positives are the safe direction. */
public final class SecretDetector {
    // android.text.InputType values, copied as ints so this class stays Android-free.
    static final int TYPE_MASK_CLASS = 0x0000000f;
    static final int TYPE_CLASS_TEXT = 0x00000001;
    static final int TYPE_CLASS_NUMBER = 0x00000002;
    static final int TYPE_MASK_VARIATION = 0x00000ff0;
    static final int TYPE_TEXT_VARIATION_PASSWORD = 0x00000080;
    static final int TYPE_TEXT_VARIATION_VISIBLE_PASSWORD = 0x00000090;
    static final int TYPE_TEXT_VARIATION_WEB_PASSWORD = 0x000000e0;
    static final int TYPE_NUMBER_VARIATION_PASSWORD = 0x00000010;

    private static final Pattern SHORT_CODE = Pattern.compile("\\d{4,8}");
    private static final Pattern CARD_SHAPE = Pattern.compile("\\d[\\d \\-]{11,}\\d");
    private static final Pattern IBAN = Pattern.compile("[A-Z]{2}\\d{2}[A-Z0-9]{11,30}");
    private static final Pattern SECRET_WORD =
            Pattern.compile("(?<![a-z])(pin|password|passcode|otp|code|cvv|cvc|card)(?![a-z])");

    private SecretDetector() {
    }

    /** A 4-8 digit code on its own, a Luhn-valid 13-19 digit card number, or an IBAN. */
    public static boolean textLooksSecret(String text) {
        if (text == null) return false;
        String t = text.trim();
        if (SHORT_CODE.matcher(t).matches()) return true;
        if (CARD_SHAPE.matcher(t).matches()) {
            String digits = t.replaceAll("[ \\-]", "");
            if (digits.length() >= 13 && digits.length() <= 19 && luhn(digits)) return true;
        }
        return IBAN.matcher(t.replace(" ", "").toUpperCase(Locale.ROOT)).matches();
    }

    /**
     * True for password, visible/web password and number-password input types, or a hint or label naming a
     * PIN, password, passcode, OTP, code, CVV/CVC or card. camelCase hints such as "smsOTPCode" are split.
     */
    public static boolean fieldLooksSecret(String hint, String label, boolean isPassword, int inputType) {
        if (isPassword) return true;
        int cls = inputType & TYPE_MASK_CLASS;
        int variation = inputType & TYPE_MASK_VARIATION;
        if (cls == TYPE_CLASS_TEXT && (variation == TYPE_TEXT_VARIATION_PASSWORD
                || variation == TYPE_TEXT_VARIATION_VISIBLE_PASSWORD || variation == TYPE_TEXT_VARIATION_WEB_PASSWORD)) {
            return true;
        }
        if (cls == TYPE_CLASS_NUMBER && variation == TYPE_NUMBER_VARIATION_PASSWORD) return true;
        return namesSecret(hint) || namesSecret(label);
    }

    private static boolean namesSecret(String words) {
        if (words == null) return false;
        String split = words.replaceAll("(?<=[a-z])(?=[A-Z])", " ").replaceAll("(?<=[A-Z])(?=[A-Z][a-z])", " ");
        return SECRET_WORD.matcher(split.toLowerCase(Locale.ROOT)).find();
    }

    static boolean luhn(String digits) {
        int sum = 0;
        boolean dbl = false;
        for (int i = digits.length() - 1; i >= 0; i--) {
            int d = digits.charAt(i) - '0';
            if (dbl) {
                d *= 2;
                if (d > 9) d -= 9;
            }
            sum += d;
            dbl = !dbl;
        }
        return sum % 10 == 0;
    }
}
