package org.aevora.pocket.memory;

import android.content.Context;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.AtomicFile;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.security.SecureRandom;
import java.util.Arrays;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;

/**
 * Memory keys: an AES-256-GCM key held by the Android Keystore, and a random 32-byte HMAC key for
 * the keyword index, sealed with it and kept in app-private files. The Keystore key does not
 * require an unlocked device, so night-shift maintenance can run while the phone is locked.
 */
public final class MemoryKeys {
    static final String ALIAS = "echo.memory.v1";
    static final String INDEX_KEY_FILE = "echo-memory-index.key";
    private static final String KEYSTORE = "AndroidKeyStore";
    private static final byte[] INDEX_KEY_CONTEXT = "echo.memory.index-key.v1".getBytes(StandardCharsets.UTF_8);

    public final Cipherer cipherer;
    public final TokenHasher hasher;

    private MemoryKeys(Cipherer cipherer, TokenHasher hasher) {
        this.cipherer = cipherer;
        this.hasher = hasher;
    }

    /** Loads the keys, creating them on first use. */
    public static synchronized MemoryKeys load(Context context) throws GeneralSecurityException, IOException {
        Cipherer cipherer = new AesGcmCipherer(keystoreKey());
        byte[] indexKey = indexKey(cipherer, new AtomicFile(new File(context.getFilesDir(), INDEX_KEY_FILE)));
        try {
            return new MemoryKeys(cipherer, new TokenHasher(indexKey));
        } finally {
            Arrays.fill(indexKey, (byte) 0);
        }
    }

    private static SecretKey keystoreKey() throws GeneralSecurityException, IOException {
        KeyStore store = KeyStore.getInstance(KEYSTORE);
        store.load(null);
        KeyStore.Entry entry = store.getEntry(ALIAS, null);
        if (entry instanceof KeyStore.SecretKeyEntry) return ((KeyStore.SecretKeyEntry) entry).getSecretKey();
        KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE);
        generator.init(new KeyGenParameterSpec.Builder(ALIAS,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .build());
        return generator.generateKey();
    }

    private static byte[] indexKey(Cipherer cipherer, AtomicFile file) throws GeneralSecurityException, IOException {
        if (file.getBaseFile().exists()) {
            byte[] key = cipherer.open(file.readFully(), INDEX_KEY_CONTEXT);
            if (key.length != TokenHasher.KEY_BYTES) throw new GeneralSecurityException("Memory index key is damaged");
            return key;
        }
        byte[] key = new byte[TokenHasher.KEY_BYTES];
        new SecureRandom().nextBytes(key);
        byte[] sealed = cipherer.seal(key, INDEX_KEY_CONTEXT);
        FileOutputStream out = file.startWrite();
        try {
            out.write(sealed);
            file.finishWrite(out);
        } catch (IOException e) {
            file.failWrite(out);
            throw e;
        }
        return key;
    }
}
