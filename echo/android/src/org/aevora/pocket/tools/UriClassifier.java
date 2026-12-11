package org.aevora.pocket.tools;

import java.util.Locale;

/** Classifies a deep link by scheme so the Guardian can apply the stricter of this and the tool's base category. */
public final class UriClassifier {
    public enum Kind { KNOWN, UNKNOWN, BLOCKED, INVALID }

    public static final class Result {
        public final Kind kind;
        public final String scheme;
        /** Null unless kind is KNOWN. */
        public final Category category;
        public final HandOff handOff;
        public final NetworkUse network;

        Result(Kind kind, String scheme, Category category, HandOff handOff, NetworkUse network) {
            this.kind = kind;
            this.scheme = scheme;
            this.category = category;
            this.handOff = handOff;
            this.network = network;
        }
    }

    private UriClassifier() {}

    public static Result classify(String uri) {
        int colon = uri == null ? -1 : uri.indexOf(':');
        if (colon <= 0 || !uri.substring(0, colon).matches("[A-Za-z][A-Za-z0-9+.-]*") || hasControlOrSpace(uri)) {
            return new Result(Kind.INVALID, null, null, HandOff.NONE, NetworkUse.NONE);
        }
        String scheme = uri.substring(0, colon).toLowerCase(Locale.ROOT);
        switch (scheme) {
            case "tel": return known(scheme, Category.CALL, HandOff.TO_APP, NetworkUse.NONE);
            case "sms": case "smsto": case "mailto": return known(scheme, Category.DRAFT, HandOff.TO_APP, NetworkUse.NONE);
            case "http": case "https": return known(scheme, Category.WEB, HandOff.TO_APP, NetworkUse.SENDS_DATA);
            case "market": return known(scheme, Category.OPEN, HandOff.TO_APP, NetworkUse.SENDS_DATA);
            case "geo": return known(scheme, Category.OPEN, HandOff.TO_APP, NetworkUse.NONE);
            // Local-file, component-launching and script schemes are never valid plan targets.
            case "file": case "content": case "intent": case "javascript": case "data": case "android-app":
                return new Result(Kind.BLOCKED, scheme, null, HandOff.TO_APP, NetworkUse.NONE);
            default: return new Result(Kind.UNKNOWN, scheme, null, HandOff.TO_APP, NetworkUse.SENDS_DATA);
        }
    }

    private static Result known(String scheme, Category c, HandOff h, NetworkUse n) {
        return new Result(Kind.KNOWN, scheme, c, h, n);
    }

    private static boolean hasControlOrSpace(String s) {
        for (int i = 0; i < s.length(); i++) if (s.charAt(i) <= ' ' || s.charAt(i) == 0x7f) return true;
        return false;
    }
}
