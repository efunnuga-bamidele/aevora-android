package org.aevora.pocket.guardian;

import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.SystemClock;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.util.Arrays;
import java.util.EnumSet;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/** Device-local credential and audit storage for the Guardian cloud path. */
public final class CloudSettings {
    private static final String KEY_ALIAS = "echo.openai.credentials.v1";
    private static final String ANDROID_KEYSTORE = "AndroidKeyStore";
    private final SharedPreferences preferences;
    private final Context context;
    private final String alias;
    private final PhonePrivacy privacy;
    private final GuardianSettings guardian;
    private final CloudSpend spending;

    public CloudSettings(Context context, PhonePrivacy privacy, GuardianSettings guardian) {
        this(context, "cloud", KEY_ALIAS, privacy, guardian);
    }

    CloudSettings(Context context, String preferencesName, String alias, PhonePrivacy privacy, GuardianSettings guardian) {
        this.context = context.getApplicationContext();
        this.alias = alias;
        this.privacy = privacy;
        this.guardian = guardian;
        preferences = context.getSharedPreferences(preferencesName, Context.MODE_PRIVATE);
        spending = new CloudSpend(new CloudSpend.Storage() {
            @Override public long read(String key, long fallback) throws IOException {
                try { return preferences.getLong("spending." + key, fallback); }
                catch (ClassCastException invalid) { throw new IOException("ECHO’s spending record is unavailable."); }
            }

            @Override public void write(String key, long amount) throws IOException {
                String storageKey = "spending." + key;
                long prior = read(key, Long.MIN_VALUE);
                if (preferences.edit().putLong(storageKey, amount).commit()) return;
                SharedPreferences.Editor restore = preferences.edit();
                if (prior == Long.MIN_VALUE) restore.remove(storageKey);
                else restore.putLong(storageKey, prior);
                restore.apply();
                throw new IOException("Could not save ECHO’s spending record.");
            }
        }, System::currentTimeMillis);
    }

    public boolean enabled() { return preferences.getBoolean("enabled", false); }
    private boolean networkEnabled() { return enabled() && !privacy.locked() && guardian.effect(ActionCategory.SEND) != Effect.BLOCK; }
    public boolean hasKey(CloudProvider provider) { return preferences.contains(credential(provider)); }
    public Long spendingCap(CloudProvider provider) throws IOException { return spending.cap(provider); }
    public long estimatedSpend(CloudProvider provider) throws IOException { return spending.used(provider); }
    public void setSpendingCap(CloudProvider provider, Long cap) throws IOException { spending.setCap(provider, cap); }

    public void enabled(boolean value) { preferences.edit().putBoolean("enabled", value).apply(); }

    public void removeKey(CloudProvider provider) throws IOException {
        if (!forgetMeasurements(preferences.edit().remove(credential(provider)), provider).commit())
            throw new IOException("Could not remove the API key.");
    }

    public void saveKey(CloudProvider provider, char[] value) throws IOException, GeneralSecurityException {
        if (value.length < 20 || value.length > 512) throw new IOException("Enter a valid API key.");
        byte[] key = new byte[value.length];
        try {
            for (int i = 0; i < value.length; i++) {
                char ch = value[i];
                if (!(ch >= 'A' && ch <= 'Z' || ch >= 'a' && ch <= 'z' || ch >= '0' && ch <= '9' || ch == '-' || ch == '_'
                        || provider == CloudProvider.GEMINI && ch == '.'))
                    throw new IOException("Enter the API key without spaces or punctuation.");
                key[i] = (byte) ch;
            }
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, keystoreKey(alias(provider), true));
            cipher.updateAAD(aad(provider));
            byte[] encrypted = cipher.doFinal(key);
            byte[] nonce = cipher.getIV();
            if (nonce.length != 12) throw new GeneralSecurityException("Unexpected encryption IV");
            byte[] record = ByteBuffer.allocate(nonce.length + encrypted.length).put(nonce).put(encrypted).array();
            if (!forgetMeasurements(preferences.edit().putString(credential(provider), Base64.encodeToString(record, Base64.NO_WRAP)), provider).commit())
                throw new IOException("Could not save the API key.");
        } finally { Arrays.fill(key, (byte)0); }
    }

    private byte[] loadKey(CloudProvider provider) throws IOException, GeneralSecurityException {
        String value = preferences.getString(credential(provider), null);
        if (value == null) throw new IOException("Add the provider’s API key in Options → Cloud.");
        byte[] record = Base64.decode(value, Base64.NO_WRAP);
        if (record.length < 48 || record.length > 540) throw new GeneralSecurityException("Invalid credential record");
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, keystoreKey(alias(provider), false), new GCMParameterSpec(128, record, 0, 12));
        cipher.updateAAD(aad(provider));
        return cipher.doFinal(record, 12, record.length - 12);
    }

    private static String credential(CloudProvider provider) {
        return provider.name().toLowerCase(java.util.Locale.ROOT) + "Encrypted";
    }

    private static byte[] aad(CloudProvider provider) {
        return ("echo:" + provider.name().toLowerCase(java.util.Locale.ROOT) + "-api-key:v1")
            .getBytes(StandardCharsets.UTF_8);
    }

    private String alias(CloudProvider provider) {
        return provider == CloudProvider.OPENAI ? alias : alias + "." + provider.name().toLowerCase(java.util.Locale.ROOT);
    }

    private static synchronized SecretKey keystoreKey(String alias, boolean create) throws IOException, GeneralSecurityException {
        KeyStore store = KeyStore.getInstance(ANDROID_KEYSTORE);
        store.load(null);
        KeyStore.Entry entry = store.getEntry(alias, null);
        if (entry instanceof KeyStore.SecretKeyEntry) return ((KeyStore.SecretKeyEntry)entry).getSecretKey();
        if (entry != null || !create) throw new GeneralSecurityException("Credential key is unavailable");
        KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE);
        generator.init(new KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256).build());
        return generator.generateKey();
    }

    public CloudEgress gate(StopEpoch stop) throws IOException, GeneralSecurityException {
        return new CloudEgress(ActionGrantKeys.open(stop), stop, SystemClock::elapsedRealtime,
            this::networkEnabled, new CloudEgress.Audit() {
                @Override public void record(String request, String host, String model, int bytes) throws IOException {
                    audit(request, host, model, bytes);
                    recordActivity(request, host, ActionAudit.Status.APPROVED, ActionAudit.Details.cloudBytes(bytes));
                }

                @Override public void review(String request, String host) throws IOException {
                    recordActivity(request, host, ActionAudit.Status.REVIEW, ActionAudit.Details.reason(ActionAudit.Reason.REVIEW_REQUIRED));
                }

                @Override public void outcome(String request, String host, boolean complete) {
                    recordCloudOutcome(request, host, complete ? ActionAudit.Status.COMPLETED : ActionAudit.Status.FAILED,
                        complete ? ActionAudit.Reason.COMPLETED : ActionAudit.Reason.FAILED);
                }

                @Override public void unsent(String request, String host, ActionAudit.Reason reason) {
                    recordCloudOutcome(request, host, ActionAudit.Status.FAILED, reason);
                }

                @Override public void closed(String request, String host, boolean stopped) {
                    recordCloudOutcome(request, host, stopped ? ActionAudit.Status.STOPPED : ActionAudit.Status.CANCELLED,
                        stopped ? ActionAudit.Reason.STOPPED : ActionAudit.Reason.CANCELLED);
                }
            }, new CloudConnection(this::loadKey), this::measure, spending);
    }

    public void logBlocked(CloudProvider provider) {
        recordCloudOutcome(java.util.UUID.randomUUID().toString(), provider.host, ActionAudit.Status.BLOCKED, ActionAudit.Reason.CLOUD_BLOCKED);
    }

    private void recordCloudOutcome(String request, String host, ActionAudit.Status status, ActionAudit.Reason reason) {
        try { recordActivity(request, host, status, ActionAudit.Details.reason(reason)); }
        catch (IOException unavailable) { /* The preceding audit record and policy remain in effect. */ }
    }

    private void recordActivity(String request, String host, ActionAudit.Status status, ActionAudit.Details details) throws IOException {
        try (GuardianActivity activity = guardian.activity()) {
            activity.append(request, ActionCategory.SEND, status, host, details);
        }
    }

    public CloudProvider recommendedProvider(String prompt) {
        if (!networkEnabled()) return null;
        Link link = currentLink();
        if (link == null) return null;
        EnumSet<CloudProvider> available = EnumSet.noneOf(CloudProvider.class);
        for (CloudProvider provider : CloudProvider.values()) {
            if (!hasKey(provider)) continue;
            try {
                if (spending.fits(provider, CloudSpend.estimate(provider, prompt))) available.add(provider);
            } catch (IOException invalid) {
                // A provider with unusable spending data cannot be recommended.
            }
        }
        return CloudRouting.choose(available, link.kind.name(), System.currentTimeMillis(),
            provider -> measurementHistory(measurementKey(provider, link.kind)));
    }

    public boolean adaptiveNetworkAvailable() { return networkEnabled() && currentLink() != null; }

    private String measurementHistory(String key) {
        try { return preferences.getString(key, ""); }
        catch (ClassCastException invalid) { return ""; }
    }

    private CloudEgress.Measurement measure(CloudProvider provider) {
        Link initial = currentLink();
        return (success, duration) -> {
            if (initial == null) return;
            Link end = currentLink();
            if (end == null || end.kind != initial.kind || !end.network.equals(initial.network)) return;
            String key = measurementKey(provider, initial.kind);
            preferences.edit().putString(key, CloudRouting.record(measurementHistory(key),
                System.currentTimeMillis(), success ? duration : 0)).apply();
        };
    }

    private enum LinkKind { WIFI, CELLULAR, ETHERNET, OTHER }
    private static final class Link {
        final Network network;
        final LinkKind kind;
        Link(Network network, LinkKind kind) { this.network = network; this.kind = kind; }
    }

    private Link currentLink() {
        try {
            ConnectivityManager connectivity = context.getSystemService(ConnectivityManager.class);
            Network network = connectivity.getActiveNetwork();
            if (network == null) return null;
            NetworkCapabilities caps = connectivity.getNetworkCapabilities(network);
            if (caps == null || !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
                    || !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
                    || !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_ROAMING)) return null;
            LinkKind kind = caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) ? LinkKind.OTHER
                : caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ? LinkKind.WIFI
                : caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ? LinkKind.CELLULAR
                : caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) ? LinkKind.ETHERNET : LinkKind.OTHER;
            return new Link(network, kind);
        } catch (RuntimeException error) { return null; }
    }

    private static String measurementKey(CloudProvider provider, LinkKind kind) {
        return "timing." + provider.name() + "." + kind.name();
    }

    private static SharedPreferences.Editor forgetMeasurements(SharedPreferences.Editor editor, CloudProvider provider) {
        for (LinkKind kind : LinkKind.values()) editor.remove(measurementKey(provider, kind));
        return editor;
    }

    private void audit(String request, String host, String model, int bytes) throws IOException {
        try (AuditStore store = new AuditStore(context)) {
            ContentValues entry = new ContentValues();
            entry.put("request", request);
            entry.put("instant", System.currentTimeMillis());
            entry.put("host", host);
            entry.put("model", model);
            entry.put("bytes", bytes);
            entry.put("label", "PRIVATE");
            store.getWritableDatabase().insertOrThrow("egress", null, entry);
        } catch (RuntimeException error) { throw new IOException("Could not record the cloud approval. Nothing was sent."); }
    }

    private static final class AuditStore extends SQLiteOpenHelper {
        AuditStore(Context context) { super(context, "cloud-audit.db", null, 1); }
        @Override public void onCreate(SQLiteDatabase db) {
            db.execSQL("CREATE TABLE egress (request TEXT PRIMARY KEY NOT NULL, instant INTEGER NOT NULL,"
                + " host TEXT NOT NULL, model TEXT NOT NULL, bytes INTEGER NOT NULL, label TEXT NOT NULL)");
        }
        @Override public void onUpgrade(SQLiteDatabase db, int before, int after) {
            throw new IllegalStateException("Unsupported cloud audit migration");
        }
    }
}
