package org.aevora.pocket.guardian;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.hardware.biometrics.BiometricManager;
import android.hardware.biometrics.BiometricPrompt;
import android.net.Uri;
import android.os.CancellationSignal;
import android.widget.Toast;

/** Guardian preference shared by the app’s hosted requests and model downloads. */
public final class PhonePrivacy {
    private static final int AUTHENTICATORS = BiometricManager.Authenticators.BIOMETRIC_STRONG
        | BiometricManager.Authenticators.DEVICE_CREDENTIAL;
    private final SharedPreferences preferences;
    private CancellationSignal pending;

    public PhonePrivacy(Context context) { this(context, "echo_privacy"); }

    PhonePrivacy(Context context, String name) {
        preferences = context.getSharedPreferences(name, Context.MODE_PRIVATE);
    }

    public boolean locked() { return preferences.getBoolean("phoneOnly", false); }
    public boolean protectedLock() { return preferences.getBoolean("protected", false); }

    public boolean canProtect(Context context) {
        BiometricManager manager = context.getSystemService(BiometricManager.class);
        return manager != null && manager.canAuthenticate(AUTHENTICATORS) == BiometricManager.BIOMETRIC_SUCCESS;
    }

    public boolean localDocumentAllowed(Uri uri) {
        return !locked() || isLocalDocument(uri);
    }

    public static boolean isLocalDocument(Uri uri) {
        if (uri == null || !"content".equals(uri.getScheme())) return false;
        String authority = uri.getAuthority();
        return "com.android.externalstorage.documents".equals(authority)
            || "com.android.providers.media.documents".equals(authority)
            || "com.android.providers.downloads.documents".equals(authority) || "media".equals(authority);
    }

    private boolean persist(String preference, boolean value) {
        boolean prior = preferences.getBoolean(preference, false);
        if (preferences.edit().putBoolean(preference, value).commit()) return true;
        // Keep the more restrictive in-memory state if Android cannot persist the change.
        preferences.edit().putBoolean(preference, prior || value).apply();
        return false;
    }

    public void setLocked(Activity activity, boolean on, Runnable changed) {
        if (on || !protectedLock()) apply(activity, "phoneOnly", on, changed);
        else authenticate(activity, "Turn off phone-only lock", () -> apply(activity, "phoneOnly", false, changed));
    }

    public void setProtected(Activity activity, boolean on, Runnable changed) {
        if (on) {
            if (canProtect(activity)) apply(activity, "protected", true, changed);
            else Toast.makeText(activity, "Set up a screen lock to protect this setting.", Toast.LENGTH_LONG).show();
        } else if (protectedLock()) {
            authenticate(activity, "Remove lock protection", () -> apply(activity, "protected", false, changed));
        }
    }

    public void cancelAuthentication() {
        CancellationSignal signal = pending;
        pending = null;
        if (signal != null) signal.cancel();
    }

    private void apply(Activity activity, String setting, boolean value, Runnable changed) {
        cancelAuthentication();
        if (!persist(setting, value)) Toast.makeText(activity, "Could not save the privacy setting.", Toast.LENGTH_LONG).show();
        changed.run();
    }

    void authenticate(Activity activity, String title, Runnable approved) {
        if (!canProtect(activity)) {
            Toast.makeText(activity, "Device authentication is unavailable. Protection stays on.", Toast.LENGTH_LONG).show();
            return;
        }
        cancelAuthentication();
        CancellationSignal signal = new CancellationSignal();
        pending = signal;
        BiometricPrompt prompt = new BiometricPrompt.Builder(activity).setTitle(title)
            .setAllowedAuthenticators(AUTHENTICATORS).build();
        try {
            prompt.authenticate(signal, activity.getMainExecutor(), new BiometricPrompt.AuthenticationCallback() {
                @Override public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult result) {
                    if (pending != signal || signal.isCanceled() || activity.isFinishing() || activity.isDestroyed()) return;
                    pending = null;
                    approved.run();
                }
                @Override public void onAuthenticationError(int error, CharSequence message) {
                    if (pending == signal) pending = null;
                }
            });
        } catch (RuntimeException error) {
            cancelAuthentication();
            Toast.makeText(activity, "Could not start device authentication.", Toast.LENGTH_LONG).show();
        }
    }
}
