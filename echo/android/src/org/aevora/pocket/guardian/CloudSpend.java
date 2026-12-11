package org.aevora.pocket.guardian;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.function.LongSupplier;

/** Device-local guard for estimated cloud charges, in whole millionths of a US dollar. */
final class CloudSpend {
    private static final Object LOCK = new Object();
    private static final long UNCAPPED = -1;
    interface Storage {
        long read(String key, long fallback) throws IOException;
        void write(String key, long amount) throws IOException;
    }

    final class Reservation {
        private final String period;
        private final long reserved;
        private boolean settled;

        private Reservation(String period, long reserved) {
            this.period = period;
            this.reserved = reserved;
        }

        void settle(long amount) throws IOException {
            synchronized (LOCK) {
                if (settled || amount < 0) return;
                long total = used(period);
                if (total < reserved) throw new IOException("ECHO’s spending record is unavailable.");
                storage.write(period, Math.addExact(total - reserved, amount));
                settled = true;
            }
        }
    }

    private final Storage storage;
    private final LongSupplier time;

    CloudSpend(Storage storage, LongSupplier time) {
        this.storage = storage;
        this.time = time;
    }

    Long cap(CloudProvider provider) throws IOException {
        long value = storage.read("cap." + provider.name(), UNCAPPED);
        if (value < UNCAPPED) throw new IOException("ECHO’s spending limit is unavailable.");
        return value == UNCAPPED ? null : value;
    }

    void setCap(CloudProvider provider, Long amount) throws IOException {
        if (amount != null && amount < 0) throw new IllegalArgumentException("Negative spending limit");
        synchronized (LOCK) {
            storage.write("cap." + provider.name(), amount == null ? UNCAPPED : amount);
        }
    }

    long used(CloudProvider provider) throws IOException {
        synchronized (LOCK) { return used(period(provider)); }
    }

    boolean fits(CloudProvider provider, long estimate) throws IOException {
        synchronized (LOCK) { return fits(provider, estimate, used(period(provider))); }
    }

    Reservation reserve(CloudProvider provider, long estimate) throws IOException {
        synchronized (LOCK) {
            String period = period(provider);
            long used = used(period);
            if (!fits(provider, estimate, used)) throw limitReached(provider);
            storage.write(period, Math.addExact(used, estimate));
            return new Reservation(period, estimate);
        }
    }

    static IOException limitReached(CloudProvider provider) {
        return new IOException(provider.label + "’s monthly spending limit has been reached for this request.");
    }

    private boolean fits(CloudProvider provider, long estimate, long used) throws IOException {
        Long cap = cap(provider);
        return cap == null || estimate <= cap - used;
    }

    private String period(CloudProvider provider) {
        return "used." + provider.name() + "." + YearMonth.from(Instant.ofEpochMilli(time.getAsLong()).atOffset(ZoneOffset.UTC));
    }

    private long used(String period) throws IOException {
        long amount = storage.read(period, 0);
        if (amount < 0) throw new IOException("ECHO’s spending record is unavailable.");
        return amount;
    }

    static long estimate(CloudProvider provider, String prompt) {
        // Use UTF-8 byte length with framing allowance and the full configured output limit.
        long input = prompt.getBytes(StandardCharsets.UTF_8).length + 128L;
        long estimate = cost(provider, input, CloudProvider.MAX_OUTPUT_TOKENS);
        if (provider == CloudProvider.OPENAI) return estimate + openAiCachePremium(input);
        if (provider == CloudProvider.CLAUDE) return cost(provider, input * 2, CloudProvider.MAX_OUTPUT_TOKENS);
        return estimate;
    }

    static long reported(CloudProvider provider, Map<?, ?> response) {
        Object value = response.get("usage");
        if (!(value instanceof Map)) return -1;
        Map<?, ?> usage = (Map<?, ?>)value;
        boolean gemini = provider == CloudProvider.GEMINI;
        long input = tokens(usage.get(gemini ? "total_input_tokens" : "input_tokens"));
        long output = tokens(usage.get(gemini ? "total_output_tokens" : "output_tokens"));
        if (input < 0 || output < 0 || input + output == 0) return -1;
        if (gemini) {
            long thought = optionalTokens(usage, "total_thought_tokens");
            if (thought < 0) return -1;
            output += thought;
        } else if (provider == CloudProvider.CLAUDE) {
            long cacheRead = optionalTokens(usage, "cache_read_input_tokens");
            long cacheWrite = optionalTokens(usage, "cache_creation_input_tokens");
            if (cacheRead < 0 || cacheWrite < 0) return -1;
            input += cacheRead + 2 * cacheWrite;
        } else {
            Object details = usage.get("input_tokens_details");
            if (details != null && !(details instanceof Map)) return -1;
            long writes = details == null ? 0 : optionalTokens((Map<?, ?>)details, "cache_write_tokens");
            if (writes < 0 || writes > input) return -1;
            return cost(provider, input, output) + openAiCachePremium(writes);
        }
        return cost(provider, input, output);
    }

    private static long openAiCachePremium(long tokens) {
        // Include up to the published 12-hour cache-write premium above the text input rate.
        return (3 * tokens + 1) / 2;
    }

    private static long optionalTokens(Map<?, ?> usage, String field) {
        return usage.get(field) == null ? 0 : tokens(usage.get(field));
    }

    private static long tokens(Object value) {
        if (!(value instanceof Long)) return -1;
        long count = (Long)value;
        return count >= 0 && count <= 2_000_000 ? count : -1;
    }

    private static long cost(CloudProvider provider, long input, long output) {
        // Standard published short-context text rates, 2 December 2026. No credits or cache discounts.
        switch (provider) {
            case OPENAI: return input + 5 * output;
            case GEMINI: return (15 * input + 75 * output + 9) / 10;
            case CLAUDE: return (input + 5 * output + 9) / 10;
            default: throw new AssertionError(provider);
        }
    }
}
