package org.aevora.pocket.memory;

import java.security.GeneralSecurityException;
import java.security.Key;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;

/**
 * AES-256-GCM with a fresh provider-generated 96-bit IV per seal. Works with an Android Keystore
 * key (which never leaves secure hardware) and with an ordinary key in PC tests.
 * Sealed layout: format byte (1) || IV (12) || ciphertext and 128-bit tag.
 */
public final class AesGcmCipherer implements Cipherer {
    private static final String TRANSFORMATION = "AES/GCM/NoPadding";
    private static final byte FORMAT = 1;
    private static final int IV_BYTES = 12;
    private static final int TAG_BITS = 128;

    private final Key key;

    public AesGcmCipherer(Key key) {
        if (key == null) throw new IllegalArgumentException("Key is required");
        this.key = key;
    }

    @Override public byte[] seal(byte[] plaintext, byte[] context) throws GeneralSecurityException {
        Cipher cipher = Cipher.getInstance(TRANSFORMATION);
        cipher.init(Cipher.ENCRYPT_MODE, key);
        byte[] iv = cipher.getIV();
        if (iv == null || iv.length != IV_BYTES) throw new GeneralSecurityException("Unexpected GCM IV");
        cipher.updateAAD(context);
        byte[] body = cipher.doFinal(plaintext);
        byte[] out = new byte[1 + IV_BYTES + body.length];
        out[0] = FORMAT;
        System.arraycopy(iv, 0, out, 1, IV_BYTES);
        System.arraycopy(body, 0, out, 1 + IV_BYTES, body.length);
        return out;
    }

    @Override public byte[] open(byte[] sealed, byte[] context) throws GeneralSecurityException {
        if (sealed == null || sealed.length < 1 + IV_BYTES + TAG_BITS / 8 || sealed[0] != FORMAT) {
            throw new GeneralSecurityException("Not a sealed memory value");
        }
        Cipher cipher = Cipher.getInstance(TRANSFORMATION);
        cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, sealed, 1, IV_BYTES));
        cipher.updateAAD(context);
        return cipher.doFinal(sealed, 1 + IV_BYTES, sealed.length - 1 - IV_BYTES);
    }
}
