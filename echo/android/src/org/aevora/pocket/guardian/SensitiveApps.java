package org.aevora.pocket.guardian;

import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/** Apps whose screens the assistant may never read, tap or type into. */
public final class SensitiveApps {
    /**
     * Starting list. TODO(Dele): check these package names and add your own bank, wallet and password apps;
     * the name heuristic below catches most others.
     */
    public static final Set<String> DEFAULT_PACKAGES = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
            "com.google.android.apps.walletnfcrel",   // Google Wallet
            "com.google.android.apps.authenticator2", // Google Authenticator
            "com.azure.authenticator",                // Microsoft Authenticator
            "com.paypal.android.p2pmobile",           // PayPal
            "com.x8bit.bitwarden",                    // Bitwarden
            "com.agilebits.onepassword",              // 1Password
            "com.lastpass.lpandroid",                 // LastPass
            "com.revolut.revolut",                    // Revolut
            "com.coinbase.android"                    // Coinbase
    )));

    /** Package-name words that mark an app sensitive. "pay" also matches e.g. "display": safe direction. */
    private static final Pattern NAME_HEURISTIC = Pattern.compile("bank|wallet|pay|authenticator|password|vault");

    private final Set<String> packages;

    public SensitiveApps(Collection<String> packages) {
        this.packages = Collections.unmodifiableSet(new HashSet<>(packages));
    }

    public static SensitiveApps defaults() {
        return new SensitiveApps(DEFAULT_PACKAGES);
    }

    public boolean isSensitive(String packageName) {
        if (packageName == null) return false;
        return packages.contains(packageName) || NAME_HEURISTIC.matcher(packageName.toLowerCase(Locale.ROOT)).find();
    }

    public Set<String> packages() {
        return packages;
    }
}
