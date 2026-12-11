package org.aevora.pocket.guardian;

import android.os.SystemClock;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import java.io.IOException;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;

/** Android owner of the key used by the Guardian action grant ledger. */
public final class ActionGrantKeys {
    private static final String ALIAS = "echo.guardian.action.v1";
    private static final String PROVIDER = "AndroidKeyStore";

    private ActionGrantKeys() {}

    public static LocalTools localTools(StopEpoch stop, org.aevora.pocket.tools.TimerTool timer, GuardianSettings settings)
            throws GeneralSecurityException, IOException {
        return localTools(stop, timer, settings, null, null, null, null);
    }

    public static LocalTools localTools(StopEpoch stop, org.aevora.pocket.tools.TimerTool timer, GuardianSettings settings,
                                        org.aevora.pocket.tools.OpenAppTool.Resolver apps,
                                        org.aevora.pocket.tools.AlarmTool.Resolver alarms,
                                        org.aevora.pocket.tools.MapHandoffTool.Resolver maps,
                                        org.aevora.pocket.tools.CalendarDraftTool.Resolver calendars)
            throws GeneralSecurityException, IOException {
        return new LocalTools(open(stop), stop, settings.rules(), timer, (id, category, status, destination, details) -> {
            try (GuardianActivity activity = settings.activity()) {
                activity.append(id, category, status, destination, details);
            }
        }, apps, alarms, maps, calendars);
    }

    static ActionGrants open(StopEpoch stop) throws GeneralSecurityException, IOException {
        return open(ALIAS, stop);
    }

    static synchronized ActionGrants open(String alias, StopEpoch stop) throws GeneralSecurityException, IOException {
        KeyStore store = KeyStore.getInstance(PROVIDER);
        store.load(null);
        KeyStore.Entry entry = store.getEntry(alias, null);
        SecretKey key;
        if (entry == null) {
            KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_HMAC_SHA256, PROVIDER);
            generator.init(new KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_SIGN)
                .setDigests(KeyProperties.DIGEST_SHA256)
                .setKeySize(256)
                .build());
            key = generator.generateKey();
        } else if (entry instanceof KeyStore.SecretKeyEntry) {
            key = ((KeyStore.SecretKeyEntry) entry).getSecretKey();
        } else {
            throw new GeneralSecurityException("Unexpected Android Keystore entry for Guardian");
        }
        return new ActionGrants(key, stop, SystemClock::elapsedRealtime);
    }
}
