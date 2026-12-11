package org.aevora.pocket.guardian;

import java.util.Locale;

/** Counts deliberate, bounded Stop gestures without changing normal key behaviour. */
public final class StopShortcuts {
    private static final long VOLUME_GAP_MS = 500, VOLUME_BURST_MS = 950;
    private static final long SHAKE_GAP_MS = 520, SHAKE_BURST_MS = 1_000, SHAKE_REFRACTORY_MS = 75;
    private static final float SHAKE_PEAK = 12f;
    private long lastKey = -1, firstKey;
    private int keyCount;
    private long lastPeak = -1, firstPeak;
    private int peakCount;
    private float lastX, lastY, lastZ;

    public boolean volumeDown(long eventTime) {
        if (eventTime <= lastKey) return false;
        if (keyCount == 0 || eventTime - lastKey > VOLUME_GAP_MS || eventTime - firstKey > VOLUME_BURST_MS) {
            firstKey = eventTime;
            keyCount = 0;
        }
        lastKey = eventTime;
        if (++keyCount < 3) return false;
        keyCount = 0;
        return true;
    }

    /** Samples linear acceleration in metres per second squared. A shake must visibly reverse direction. */
    public boolean acceleration(float x, float y, float z, long eventTime) {
        float squared = x * x + y * y + z * z;
        if (!Float.isFinite(squared) || squared < SHAKE_PEAK * SHAKE_PEAK
                || (lastPeak >= 0 && eventTime - lastPeak < SHAKE_REFRACTORY_MS)) return false;
        if (peakCount == 0 || eventTime - lastPeak > SHAKE_GAP_MS || eventTime - firstPeak > SHAKE_BURST_MS) {
            firstPeak = eventTime;
            peakCount = 0;
        } else {
            float dot = lastX * x + lastY * y + lastZ * z;
            float previousSquared = lastX * lastX + lastY * lastY + lastZ * lastZ;
            if (dot >= -0.25 * Math.sqrt(previousSquared * squared)) return false;
        }
        lastPeak = eventTime;
        lastX = x;
        lastY = y;
        lastZ = z;
        if (++peakCount < 3) return false;
        peakCount = 0;
        return true;
    }

    public void reset() {
        keyCount = peakCount = 0;
        lastKey = lastPeak = -1;
    }

    public static boolean spokenStop(String transcript, boolean conversation) {
        String words = transcript.toLowerCase(Locale.ROOT).replaceAll("[,.!?]+", " ").trim().replaceAll("\\s+", " ");
        return "echo stop".equals(words) || "stop echo".equals(words) || (conversation && "stop listening".equals(words));
    }
}
