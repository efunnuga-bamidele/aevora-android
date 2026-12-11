package org.aevora.pocket.memory;

import java.security.SecureRandom;
import java.util.Random;
import java.util.function.LongSupplier;

/**
 * ULID generator (48-bit millisecond time + 80 random bits, Crockford base32, 26 characters).
 * Monotonic: within one millisecond, or if the clock steps back, the random part is incremented.
 */
public final class Ulid {
    static final String ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ";
    public static final int LENGTH = 26;
    private static final long MAX_TIME = (1L << 48) - 1;

    private final Random random;
    private final LongSupplier clock;
    private final byte[] lastRandom = new byte[10];
    private long lastTime = -1;

    public Ulid() { this(new SecureRandom(), System::currentTimeMillis); }

    public Ulid(Random random, LongSupplier clock) {
        this.random = random;
        this.clock = clock;
    }

    public synchronized String next() {
        long now = clock.getAsLong();
        if (now < 0 || now > MAX_TIME) throw new IllegalStateException("Clock outside the ULID range");
        if (now <= lastTime) {
            increment();
        } else {
            lastTime = now;
            random.nextBytes(lastRandom);
        }
        return encode(lastTime, lastRandom);
    }

    /** The millisecond timestamp encoded in a ULID. */
    public static long timestamp(String ulid) {
        if (ulid == null || ulid.length() != LENGTH) throw new IllegalArgumentException("Not a ULID");
        long time = 0;
        for (int i = 0; i < 10; i++) {
            int value = ALPHABET.indexOf(ulid.charAt(i));
            if (value < 0) throw new IllegalArgumentException("Not a ULID");
            time = (time << 5) | value;
        }
        return time;
    }

    private void increment() {
        for (int i = lastRandom.length - 1; i >= 0; i--) {
            lastRandom[i]++;
            if (lastRandom[i] != 0) return;
        }
        throw new IllegalStateException("ULID random space exhausted for this millisecond");
    }

    static String encode(long time, byte[] randomBits) {
        char[] out = new char[LENGTH];
        for (int i = 9; i >= 0; i--) {
            out[i] = ALPHABET.charAt((int) (time & 31));
            time >>>= 5;
        }
        for (int i = 0; i < 16; i++) {
            int value = 0;
            for (int bit = i * 5; bit < i * 5 + 5; bit++) {
                value = (value << 1) | ((randomBits[bit / 8] >> (7 - bit % 8)) & 1);
            }
            out[10 + i] = ALPHABET.charAt(value);
        }
        return new String(out);
    }
}
