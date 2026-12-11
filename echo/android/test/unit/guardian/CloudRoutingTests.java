package org.aevora.pocket.guardian;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;

final class CloudRoutingTests {
    static void prefersObservedReliableProviders() {
        long now = 120_000_000L;
        Map<CloudProvider, String> histories = new EnumMap<>(CloudProvider.class);
        EnumSet<CloudProvider> available = EnumSet.allOf(CloudProvider.class);
        Check.equal(null, CloudRouting.choose(available, null, now, provider -> ""), "offline stays local");
        Check.equal(null, CloudRouting.choose(available, "WIFI", now, provider -> ""), "unmeasured stays local");
        histories.put(CloudProvider.OPENAI, CloudRouting.record("", now - 86_400_000, 50));
        histories.put(CloudProvider.GEMINI, CloudRouting.record("", now - 1, 400));
        histories.put(CloudProvider.CLAUDE, CloudRouting.record("", now - 2, 1200));
        Check.equal(CloudProvider.GEMINI, choose(available, histories, now), "fastest recent response");
        histories.put(CloudProvider.GEMINI, CloudRouting.record(histories.get(CloudProvider.GEMINI), now, 0));
        Check.equal(CloudProvider.CLAUDE, choose(available, histories, now), "failure rate excludes unreliable provider");
        available.remove(CloudProvider.CLAUDE);
        Check.equal(null, choose(available, histories, now), "provider without a key is excluded");
    }

    static void boundsHistoryAndPenalisesFailures() {
        long now = 120_000_000L;
        EnumSet<CloudProvider> available = EnumSet.allOf(CloudProvider.class);
        Map<CloudProvider, String> histories = new EnumMap<>(CloudProvider.class);
        String repeated = "bad";
        for (int i = 0; i < 12; i++) repeated = CloudRouting.record(repeated, now - 10, 210);
        Check.equal(8, repeated.split(",").length, "bounded history");
        histories.put(CloudProvider.OPENAI, repeated + "," + now + ":0");
        String gemini = CloudRouting.record("", now - 3, 150);
        gemini = CloudRouting.record(gemini, now - 2, 150);
        gemini = CloudRouting.record(gemini, now - 1, 0);
        histories.put(CloudProvider.GEMINI, gemini);
        histories.put(CloudProvider.CLAUDE, CloudRouting.record("", now + 10_000, 100));
        Check.equal(CloudProvider.OPENAI, choose(available, histories, now), "median adjusted for failures and future samples ignored");
    }

    private static CloudProvider choose(EnumSet<CloudProvider> available, Map<CloudProvider, String> histories, long now) {
        return CloudRouting.choose(available, "WIFI", now, key -> histories.getOrDefault(key, ""));
    }
}
