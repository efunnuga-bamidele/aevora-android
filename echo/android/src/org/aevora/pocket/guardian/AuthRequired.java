package org.aevora.pocket.guardian;

/** A rule change would loosen a protected key and no valid {@link AuthProof} came with it. */
public final class AuthRequired extends Exception {
    /** The hash a proof for this exact change must carry. */
    public final String operationHash;

    AuthRequired(String operationHash) {
        super("This change loosens a protected permission and needs authentication");
        this.operationHash = operationHash;
    }
}
