package org.aevora.pocket.memory;

import java.security.GeneralSecurityException;

/**
 * Authenticated encryption for memory fields. {@code context} is bound as associated data, so a
 * ciphertext copied to another row or column fails to open.
 */
public interface Cipherer {
    byte[] seal(byte[] plaintext, byte[] context) throws GeneralSecurityException;

    byte[] open(byte[] sealed, byte[] context) throws GeneralSecurityException;
}
