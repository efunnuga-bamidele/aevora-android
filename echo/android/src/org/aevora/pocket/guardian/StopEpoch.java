package org.aevora.pocket.guardian;

import java.util.concurrent.atomic.AtomicLong;

/** Stop button state: every request made before the latest trigger is blocked. */
public final class StopEpoch {
    private final AtomicLong epoch = new AtomicLong();

    /** Starts a new epoch and returns it; requests stamped with an older epoch are stopped. */
    public synchronized long trigger() {
        return epoch.incrementAndGet();
    }

    public long current() {
        return epoch.get();
    }
}
