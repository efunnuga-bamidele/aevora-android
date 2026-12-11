package org.aevora.pocket.guardian;

/**
 * Evidence that the user authenticated (biometric or device credential) for one specific rule change.
 * Valid for 60 seconds and once only.
 */
public final class AuthProof {
    public static final long MAX_AGE_MS = 60_000;

    public final String operationHash;
    public final long issuedAtMs;
    private boolean used;

    /** Package-private: only the biometric adapter may issue proofs. */
    AuthProof(String operationHash, long issuedAtMs) {
        this.operationHash = operationHash;
        this.issuedAtMs = issuedAtMs;
    }

    /** Marks the proof used if it is fresh, unused and for {@code hash}; false otherwise. */
    synchronized boolean redeem(String hash, long nowMs) {
        long age = nowMs - issuedAtMs;
        if (used || !operationHash.equals(hash) || age < 0 || age > MAX_AGE_MS) return false;
        used = true;
        return true;
    }
}
