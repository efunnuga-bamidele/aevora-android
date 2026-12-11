package org.aevora.pocket.guardian;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;

/** Recent measurements used for automatic cloud selection. Each sample is an actual approved attempt. */
final class CloudRouting {
    private static final long FRESH_MS = 86_400_000L;
    private static final int MAX_SAMPLES = 8;

    static CloudProvider choose(Set<CloudProvider> available, String transport, long now,
                                java.util.function.Function<CloudProvider, String> history) {
        if (transport == null) return null;
        CloudProvider best = null;
        long bestScore = Long.MAX_VALUE;
        for (CloudProvider provider : CloudProvider.values()) {
            if (!available.contains(provider)) continue;
            List<Long> all = recent(history.apply(provider), now);
            List<Long> successful = new ArrayList<>();
            for (long duration : all) if (duration > 0) successful.add(duration);
            if (successful.isEmpty() || successful.size() * 3 < all.size() * 2) continue;
            Collections.sort(successful);
            long median = (successful.get((successful.size() - 1) / 2) + successful.get(successful.size() / 2)) / 2;
            long score = (median * all.size()) / successful.size();
            if (score < bestScore) {
                best = provider;
                bestScore = score;
            }
        }
        return best;
    }

    static String record(String previous, long now, long duration) {
        StringBuilder history = new StringBuilder().append(now).append(':').append(duration);
        String[] entries = previous.split(",", MAX_SAMPLES + 1);
        for (int i = 0; i < entries.length && i < MAX_SAMPLES - 1; i++) {
            if (!entries[i].isEmpty()) history.append(',').append(entries[i]);
        }
        return history.toString();
    }

    private static List<Long> recent(String history, long now) {
        List<Long> samples = new ArrayList<>();
        String[] entries = history.split(",", MAX_SAMPLES + 1);
        for (int i = 0; i < entries.length && i < MAX_SAMPLES; i++) {
            int separator = entries[i].indexOf(':');
            if (separator < 1) continue;
            try {
                long when = Long.parseLong(entries[i].substring(0, separator));
                long duration = Long.parseLong(entries[i].substring(separator + 1));
                if (when <= now && when > now - FRESH_MS && duration >= 0 && duration <= 120_000) samples.add(duration);
            } catch (NumberFormatException invalid) {
                // Ignore an invalid sample, including values from a damaged preferences file.
            }
        }
        return samples;
    }
}
