package org.aevora.pocket.guardian;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.LongSupplier;
import javax.crypto.Mac;
import javax.crypto.SecretKey;

/** Guardian-internal grant lifecycle. The caller may issue only after Guardian authorisation. */
final class ActionGrants {
    static final long MAX_LIFETIME_MS = 120_000;
    private static final int MAX_ACTIVE = 128;

    enum Result { REDEEMED, BAD_SIGNATURE, STOPPED, EXPIRED, SCOPE, USED, CLOSED }

    static final class Grant {
        final UUID id;
        final String request, step;
        final long epoch, expiry;
        final ActionCategory category;
        private final byte[] binding, signature;

        private Grant(UUID id, String request, String step, long epoch, long expiry,
                      ActionCategory category, byte[] binding, byte[] signature) {
            this.id = id;
            this.request = request;
            this.step = step;
            this.epoch = epoch;
            this.expiry = expiry;
            this.category = category;
            this.binding = binding;
            this.signature = signature;
        }
    }

    private static final class Entry {
        final Grant grant;
        boolean used;

        Entry(Grant grant) { this.grant = grant; }
    }

    private final SecretKey key;
    private final StopEpoch stop;
    private final LongSupplier clock;
    private final Map<UUID, Entry> entries = new HashMap<>();

    ActionGrants(SecretKey key, StopEpoch stop, LongSupplier monotonicClock) {
        this.key = Objects.requireNonNull(key);
        this.stop = Objects.requireNonNull(stop);
        this.clock = Objects.requireNonNull(monotonicClock);
    }

    Grant issue(String request, String step, long requestEpoch, long lifetimeMs,
                ActionCategory category, String tool, Map<String, Object> args, String app,
                Set<Target> targets) throws IOException, GeneralSecurityException {
        if (request == null || request.isEmpty() || request.length() > 256
                || (step != null && step.length() > 256) || category == null
                || lifetimeMs < 1 || lifetimeMs > MAX_LIFETIME_MS) {
            throw new IllegalArgumentException("Invalid grant metadata");
        }
        byte[] binding = IntentBinding.digest(tool, args, app, targets);
        synchronized (stop) {
            if (requestEpoch != stop.current()) throw new IllegalStateException("Request has stopped");
            long now = clock.getAsLong();
            entries.values().removeIf(entry -> entry.grant.epoch != requestEpoch || entry.grant.expiry <= now);
            if (entries.size() >= MAX_ACTIVE) throw new IllegalStateException("Too many active grants");
            UUID id = UUID.randomUUID();
            long expiry = Math.addExact(now, lifetimeMs);
            byte[] signature = sign(id, request, step, requestEpoch, expiry, category, binding);
            Grant grant = new Grant(id, request, step, requestEpoch, expiry, category, binding, signature);
            entries.put(id, new Entry(grant));
            return grant;
        }
    }

    Result redeem(Grant grant, String request, String step, String tool, Map<String, Object> args, String app,
                  Set<Target> targets) throws IOException, GeneralSecurityException {
        if (grant == null || !MessageDigest.isEqual(grant.signature,
                sign(grant.id, grant.request, grant.step, grant.epoch, grant.expiry, grant.category, grant.binding))) {
            return Result.BAD_SIGNATURE;
        }
        byte[] binding = IntentBinding.digest(tool, args, app, targets);
        synchronized (stop) {
            if (grant.epoch != stop.current()) return Result.STOPPED;
            if (grant.expiry <= clock.getAsLong()) return Result.EXPIRED;
            if (!grant.request.equals(request) || !Objects.equals(grant.step, step)
                    || !MessageDigest.isEqual(grant.binding, binding)) return Result.SCOPE;
            Entry entry = entries.get(grant.id);
            if (entry == null || entry.grant != grant) return Result.CLOSED;
            if (entry.used) return Result.USED;
            entry.used = true;
            return Result.REDEEMED;
        }
    }

    void close(Grant grant) {
        if (grant == null) return;
        synchronized (stop) {
            Entry entry = entries.get(grant.id);
            if (entry != null && entry.grant == grant) entries.remove(grant.id);
        }
    }

    private byte[] sign(UUID id, String request, String step, long epoch, long expiry,
                        ActionCategory category, byte[] binding) throws GeneralSecurityException, IOException {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(buffer)) {
            out.writeUTF("echo.guardian.action.v1");
            out.writeLong(id.getMostSignificantBits());
            out.writeLong(id.getLeastSignificantBits());
            out.writeUTF(request);
            out.writeBoolean(step != null);
            if (step != null) out.writeUTF(step);
            out.writeLong(epoch);
            out.writeLong(expiry);
            out.writeUTF(category.name());
            out.write(binding);
        }
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(key);
        return mac.doFinal(buffer.toByteArray());
    }
}
