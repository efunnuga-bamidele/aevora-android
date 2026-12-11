package org.aevora.pocket.guardian;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.crypto.spec.SecretKeySpec;

final class DownloadGateTests {
    private static final String DIGEST = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa";
    private static final String SOURCE = "https://registry.ollama.ai/v2/library/test/blobs/sha256:" + DIGEST;

    static void bindsReviewedCatalogueDownloads() throws Exception {
        StopEpoch epoch = new StopEpoch();
        RuleStore rules = new RuleStore();
        List<String> audit = new ArrayList<>();
        LocalTools guardian = new LocalTools(new ActionGrants(new SecretKeySpec(new byte[32], "HmacSHA256"), epoch, () -> 5),
            epoch, rules, null, (id, category, status, destination, details) -> audit.add(category.name() + " " + status + " " + destination));
        AtomicBoolean allowed = new AtomicBoolean(true);
        List<String> calls = new ArrayList<>();
        ModelDownloadTool tool = new ModelDownloadTool("Test", SOURCE, "test.gguf", 4_000_000_000L, DIGEST, allowed::get,
            (url, filename) -> { calls.add(url); calls.add(filename); });

        LocalTools.HandoffApproval review = guardian.reviewModelDownload(tool, epoch.current());
        Check.equal("registry.ollama.ai", review.destination, "exact reviewed origin");
        Check.equal(0, calls.size(), "review does not start the download");
        Check.that(review.approve().ok, "queue after approval");
        Check.equal(SOURCE, calls.get(0), "the transport uses the exact URL");
        Check.equal(tool.arguments.get("stagingFile"), calls.get(1), "the transport uses the exact staging file");
        Check.equal(DIGEST, tool.arguments.get("sha256"), "bind expected digest");
        Check.equal(4_000_000_000L, tool.arguments.get("bytes"), "bind exact size");
        Check.that(!review.approve().ok, "review is single use");
        Check.that(audit.contains("WEB COMPLETED registry.ollama.ai"), "audit records the origin");

        LocalTools.HandoffApproval cancelled = guardian.reviewModelDownload(tool, epoch.current());
        cancelled.dismiss();
        Check.that(!cancelled.approve().ok, "dismissed review");
        LocalTools.HandoffApproval stopped = guardian.reviewModelDownload(tool, epoch.current());
        epoch.trigger();
        Check.that(!stopped.approve().ok, "Stop invalidates the review");
        LocalTools.HandoffApproval offline = guardian.reviewModelDownload(tool, epoch.current());
        allowed.set(false);
        Check.that(!offline.approve().ok, "phone-only lock can turn on after review");
        LocalTools.HandoffApproval denied = guardian.reviewModelDownload(tool, epoch.current());
        allowed.set(true);
        rules.put(new Rule("test-block", null, ActionCategory.WEB, null, Effect.BLOCK, RuleDuration.PERMANENT), null);
        Check.that(!denied.approve().ok, "late policy block");
        Check.equal(2, calls.size(), "no extra network handoffs");

        reject(SOURCE.replace("https:", "http:"));
        reject(SOURCE.replace("registry.ollama.ai", "registry.ollama.ai@example.com"));
        reject(SOURCE + "?token=secret");
        reject(SOURCE.replace(DIGEST, DIGEST.replace('a', 'b')));
        reject("https://huggingface.co/team/model/resolve/main/model.gguf");
    }

    private static void reject(String url) {
        try {
            NetGate.prepareDownload(url, "test.gguf", 40L, DIGEST);
            throw new AssertionError("Unpinned download was accepted");
        } catch (IllegalArgumentException expected) { }
    }
}
