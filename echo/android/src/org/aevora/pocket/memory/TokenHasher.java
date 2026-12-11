package org.aevora.pocket.memory;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * Keyed HMAC-SHA256 of normalised index tokens, truncated to 128 bits and hex-encoded, so the
 * keyword index can be searched without storing plaintext words.
 */
public final class TokenHasher {
    public static final int KEY_BYTES = 32;
    private static final int OUTPUT_BYTES = 16;
    private static final char[] HEX = "0123456789abcdef".toCharArray();

    private final Mac mac;

    public TokenHasher(byte[] key) throws GeneralSecurityException {
        if (key == null || key.length != KEY_BYTES) throw new IllegalArgumentException("Index key must be 32 bytes");
        mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(key, "HmacSHA256"));
    }

    public synchronized String hash(String token) {
        byte[] digest = mac.doFinal(token.getBytes(StandardCharsets.UTF_8));
        char[] out = new char[OUTPUT_BYTES * 2];
        for (int i = 0; i < OUTPUT_BYTES; i++) {
            out[i * 2] = HEX[(digest[i] >> 4) & 15];
            out[i * 2 + 1] = HEX[digest[i] & 15];
        }
        return new String(out);
    }
}
