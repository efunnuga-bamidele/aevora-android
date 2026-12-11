package org.aevora.pocket.guardian;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import javax.crypto.spec.SecretKeySpec;
import org.aevora.pocket.tools.Json;

final class CloudEgressTests {
    private final AtomicLong clock = new AtomicLong(50);
    private final AtomicBoolean enabled = new AtomicBoolean(true);
    private final StopEpoch stop = new StopEpoch();
    private final CloudSpend spending = spend(clock);
    private int sent, audits, failed, cancelledReviews, stoppedReviews;
    private final java.util.List<ActionAudit.Reason> unsent = new java.util.ArrayList<>();
    private byte[] recordedBody;
    private CloudProvider recordedProvider;
    private String recordedHost, recordedModel;
    private boolean refuseAudit;
    private final CloudEgress gate = new CloudEgress(new ActionGrants(
        new SecretKeySpec(new byte[32], "HmacSHA256"), stop, clock::get), stop, clock::get, enabled::get,
        new CloudEgress.Audit() {
            @Override public void record(String request, String host, String model, int bytes) throws IOException {
                if (refuseAudit) throw new IOException("Audit unavailable");
                recordedHost = host;
                recordedModel = model;
                Check.that(bytes > 0, "content size recorded");
                audits++;
            }
            @Override public void outcome(String request, String host, boolean complete) {
                if (!complete) failed++;
            }
            @Override public void unsent(String request, String host, ActionAudit.Reason reason) {
                unsent.add(reason);
                outcome(request, host, false);
            }
            @Override public void closed(String request, String host, boolean stopped) {
                if (stopped) stoppedReviews++; else cancelledReviews++;
            }
        }, new NetGate.Transport() {
            @Override public String send(CloudProvider provider, byte[] body, BooleanSupplier allowed, Consumer<String> delta) {
                Check.that(allowed.getAsBoolean() && audits == sent + 1, "audit precedes the transport");
                sent++;
                recordedBody = body.clone();
                recordedProvider = provider;
                if (provider == CloudProvider.CLAUDE) {
                    return "{\"type\":\"message\",\"role\":\"assistant\",\"content\":["
                        + "{\"type\":\"thinking\",\"text\":\"Hidden\"},{\"type\":\"tool_use\",\"text\":\"/timer 2m\"},"
                        + "{\"type\":\"text\",\"text\":\"Claude answer\"}]}";
                }
                if (provider == CloudProvider.GEMINI) {
                    return "{\"steps\":[{\"type\":\"thought\",\"content\":[{\"type\":\"text\",\"text\":\"Hidden\"}]},"
                        + "{\"type\":\"function_call\",\"arguments\":\"/timer 2m\"},"
                        + "{\"type\":\"model_output\",\"content\":[{\"type\":\"text\",\"text\":\"Gemini answer\"}]}]}";
                }
                return "{\"usage\":{\"input_tokens\":20,\"output_tokens\":12},\"output\":[{\"type\":\"function_call\",\"arguments\":\"/timer 2m\"},"
                    + "{\"type\":\"message\",\"role\":\"assistant\",\"content\":[{\"type\":\"output_text\",\"text\":\"Answer\"}]}]}";
            }
            @Override public void cancel() {}
        }, provider -> (success, duration) -> {}, spending);

    static void approvalBindsExactText() throws Exception {
        CloudEgressTests test = new CloudEgressTests();
        String prompt = "Write \"hello\"\nOlá";
        CloudEgress.Preview preview = test.prepare(prompt, 0);
        Check.equal(prompt, preview.text, "exact preview text");
        Check.equal(0, test.sent, "review does not compose a network request");
        Check.equal("Answer", test.gate.sendApproved(preview), "only display text decoded");
        Check.equal(CloudProvider.OPENAI, test.recordedProvider, "original provider delivered");
        Check.equal(CloudProvider.OPENAI.host, test.recordedHost, "approved host");
        Check.equal(CloudProvider.OPENAI.model, test.recordedModel, "approved model");
        Map<?, ?> payload = (Map<?, ?>)Json.parse(new String(test.recordedBody, StandardCharsets.UTF_8));
        Check.equal(prompt, payload.get("input"), "exact approved text in body");
        Check.equal(false, payload.get("store"), "storage request disabled");
        Check.equal(true, payload.get("stream"), "streaming mode is bound to the reviewed payload");
        Check.that(!payload.containsKey("tools"), "provider has no tool definitions");
        reject(() -> test.gate.sendApproved(preview));
        Check.equal(1, test.sent, "single use");
    }

    static void geminiScope() throws Exception {
        CloudEgressTests test = new CloudEgressTests();
        String prompt = "Olá, Gemini";
        CloudEgress.Preview preview = test.gate.prepare(CloudProvider.GEMINI, prompt, 0);
        Check.equal(CloudProvider.GEMINI, preview.provider, "provider in preview");
        Check.equal("Gemini answer", test.gate.sendApproved(preview), "thought and tool output excluded");
        Check.equal(CloudProvider.GEMINI, test.recordedProvider, "provider in transport");
        Check.equal(CloudProvider.GEMINI.host, test.recordedHost, "Gemini destination audited");
        Check.equal(CloudProvider.GEMINI.model, test.recordedModel, "Gemini model audited");
        Check.equal("x-goog-api-key", test.recordedProvider.keyHeader, "key header");
        Check.equal("/v1beta/interactions?alt=sse", test.recordedProvider.path, "exact streaming endpoint");
        java.net.URL url = new java.net.URL("https", test.recordedProvider.host, test.recordedProvider.path);
        Check.equal("alt=sse", url.getQuery(), "streaming query is sent on the fixed URL");
        Map<?, ?> payload = (Map<?, ?>)Json.parse(new String(test.recordedBody, StandardCharsets.UTF_8));
        Check.equal(prompt, payload.get("input"), "exact approved text in Gemini body");
        Check.equal(false, payload.get("store"), "storage request disabled");
        Check.equal(true, payload.get("stream"), "Gemini streams the reviewed request");
        Check.equal(512L, ((Map<?, ?>)payload.get("generation_config")).get("max_output_tokens"), "output bound");
        Check.that(!payload.containsKey("tools") && !payload.containsKey("previous_interaction_id"), "standalone text request");
    }

    static void claudeScope() throws Exception {
        CloudEgressTests test = new CloudEgressTests();
        String prompt = "Olá, Claude";
        CloudEgress.Preview preview = test.gate.prepare(CloudProvider.CLAUDE, prompt, 0);
        Check.equal(CloudProvider.CLAUDE, preview.provider, "provider in preview");
        Check.equal("Claude answer", test.gate.sendApproved(preview), "only model text returned");
        Check.equal(CloudProvider.CLAUDE, test.recordedProvider, "provider in transport");
        Check.equal("api.anthropic.com", test.recordedHost, "Claude destination audited");
        Check.equal("/v1/messages", test.recordedProvider.path, "Messages path");
        Check.equal("anthropic-version", test.recordedProvider.revisionHeader, "version header");
        Check.equal("2026-10-21", test.recordedProvider.revision, "version value");
        Map<?, ?> body = (Map<?, ?>)Json.parse(new String(test.recordedBody, StandardCharsets.UTF_8));
        Check.equal(test.recordedModel, body.get("model"), "same approved model");
        Check.equal(512L, body.get("max_tokens"), "output bound");
        Check.equal(true, body.get("stream"), "Claude streams the reviewed request");
        Check.equal(java.util.Collections.singletonList(org.aevora.pocket.tools.Schema.map("role", "user", "content", prompt)),
            body.get("messages"), "exact prompt as the only message");
        Check.that(!body.containsKey("tools"), "standalone text request");
    }

    static void failsClosed() throws Exception {
        CloudEgressTests test = new CloudEgressTests();
        CloudEgress.Preview cancelled = test.prepare("Test prompt", 0);
        cancelled.dismiss();
        reject(() -> test.gate.sendApproved(cancelled));
        CloudEgress.Preview networkChanged = test.prepare("Test prompt", 0);
        reject(() -> test.gate.sendApproved(networkChanged, () -> false));
        reject(() -> test.prepare("password=example-word", 0));
        CloudEgress.Preview expired = test.prepare("Test prompt", 0);
        test.clock.addAndGet(60_000);
        reject(() -> test.gate.sendApproved(expired));
        CloudEgress.Preview disabled = test.prepare("Test prompt", 0);
        test.enabled.set(false);
        reject(() -> test.gate.sendApproved(disabled));
        reject(() -> test.prepare("Test prompt", 0));
        test.enabled.set(true);
        CloudEgress.Preview stopped = test.prepare("Test prompt", 0);
        test.stop.trigger();
        reject(() -> test.gate.sendApproved(stopped));
        CloudEgress.Preview unaudited = test.prepare("Test prompt", 1);
        test.refuseAudit = true;
        reject(() -> test.gate.sendApproved(unaudited));
        expired.dismiss();
        reject(() -> test.gate.sendApproved(expired));
        Check.equal(0, test.sent, "all refused before transport");
        Check.equal(4, test.failed, "network change, expiry, disabled and failed audit each close the review once");
        Check.equal(java.util.Arrays.asList(ActionAudit.Reason.CLOUD_CONNECTION_CHANGED, ActionAudit.Reason.EXPIRED,
            ActionAudit.Reason.CLOUD_DISABLED, ActionAudit.Reason.FAILED), test.unsent, "specific reasons before transport");
        Check.equal(1, test.cancelledReviews, "cancelled review stays cancelled");
        Check.equal(1, test.stoppedReviews, "stopped review closes once");
    }

    static void measuresApprovedProviderAttemptsOnly() throws Exception {
        AtomicLong clock = new AtomicLong(100);
        StopEpoch stop = new StopEpoch();
        AtomicBoolean failure = new AtomicBoolean();
        java.util.List<String> samples = new java.util.ArrayList<>();
        CloudEgress gate = new CloudEgress(new ActionGrants(new SecretKeySpec(new byte[32], "HmacSHA256"),
            stop, clock::get), stop, clock::get, () -> true, (request, host, model, bytes) -> clock.addAndGet(50),
            new NetGate.Transport() {
                @Override public String send(CloudProvider provider, byte[] body, BooleanSupplier allowed, Consumer<String> delta)
                        throws IOException {
                    clock.addAndGet(400);
                    if (failure.get()) throw new IOException("Fixture timeout");
                    return "{\"steps\":[{\"type\":\"model_output\",\"content\":[{\"type\":\"text\",\"text\":\"Reply\"}]}]}";
                }
                @Override public void cancel() {}
            }, provider -> (success, duration) -> samples.add(provider.name() + ":" + success + ":" + duration), spend(clock));
        CloudEgress.Preview dismissed = gate.prepare(CloudProvider.GEMINI, "Example", 0);
        dismissed.dismiss();
        reject(() -> gate.sendApproved(dismissed));
        Check.that(samples.isEmpty(), "dismissed preview adds no sample");
        Check.equal("Reply", gate.sendApproved(gate.prepare(CloudProvider.GEMINI, "Example", 0)), "fixture reply");
        failure.set(true);
        reject(() -> gate.sendApproved(gate.prepare(CloudProvider.OPENAI, "Example", 0)));
        Check.equal(java.util.Arrays.asList("GEMINI:true:400", "OPENAI:false:400"), samples,
            "success and failure measured after Guardian audit");
    }

    static void networkPermitIsBoundAndExpires() throws Exception {
        AtomicLong clock = new AtomicLong(100);
        StopEpoch stop = new StopEpoch();
        AtomicLong calls = new AtomicLong();
        AtomicLong auditedBytes = new AtomicLong();
        NetGate net = new NetGate(new ActionGrants(new SecretKeySpec(new byte[32], "HmacSHA256"), stop, clock::get),
            stop, new NetGate.Transport() {
                @Override public String send(CloudProvider provider, byte[] body, BooleanSupplier allowed, Consumer<String> delta)
                        throws IOException {
                    Check.equal(CloudProvider.GEMINI, provider, "reviewed provider");
                    Check.equal((long)body.length, auditedBytes.get(), "audited exact byte length");
                    Check.equal(Json.write(provider.payload("São João\n\"reviewed\"")),
                        new String(body, StandardCharsets.UTF_8), "reviewed UTF-8 bytes");
                    calls.incrementAndGet();
                    return "reply";
                }
                @Override public void cancel() {}
            }, (request, host, model, bytes) -> auditedBytes.set(bytes));
        NetGate.Packet packet = NetGate.prepareText(CloudProvider.GEMINI, "São João\n\"reviewed\"");
        try (NetGate.Permit expired = net.authorise(packet, "expired-review", 0, () -> true)) {
            clock.addAndGet(10_000);
            reject(() -> expired.send(ignored -> {}));
            Check.that(!expired.attempted(), "expired grant never reached transport");
        }
        try (NetGate.Permit valid = net.authorise(packet, "valid-review", 0, () -> true)) {
            Check.equal("reply", valid.send(ignored -> {}), "approved transport result");
            reject(() -> valid.send(ignored -> {}));
        }
        try (NetGate.Permit stopped = net.authorise(packet, "stopped-review", 0, () -> true)) {
            stop.trigger();
            reject(() -> stopped.send(ignored -> {}));
        }
        Check.equal(1L, calls.get(), "only the current permit reached transport");
    }

    static void openAiStreamingFrames() throws Exception {
        String first = ": heartbeat\r\nevent: response.output_text.delta\r\n"
            + "data: {\"type\":\"response.output_text.delta\",\r\ndata: \"delta\":\"Olá\"}\r\n\r\n";
        String ignored = "data: {\"type\":\"response.reasoning_text.delta\",\"delta\":\"hidden\"}\n\n"
            + "data: {\"type\":\"response.function_call_arguments.delta\",\"delta\":\"hidden\"}\n\n";
        String second = "data:{\"type\":\"response.output_text.delta\",\"delta\":\"!\"}\n\n";
        String complete = "data: {\"type\":\"response.completed\",\"response\":{\"id\":\"final\"}}\n\n";
        StringBuilder visible = new StringBuilder();
        String envelope = CloudReplyStream.read(CloudProvider.OPENAI, stream(first + ignored + second + complete), () -> true, visible::append);
        Check.equal("Olá!", visible.toString(), "only visible text is streamed in order");
        Check.equal("final", ((Map<?, ?>)Json.parse(envelope)).get("id"), "the final object is returned to the approved send");

        AtomicBoolean allowed = new AtomicBoolean(true);
        visible.setLength(0);
        reject(() -> CloudReplyStream.read(CloudProvider.OPENAI, stream(first + second + complete), allowed::get, text -> {
            visible.append(text);
            allowed.set(false);
        }));
        Check.equal("Olá", visible.toString(), "no more text after Stop");
        reject(() -> CloudReplyStream.read(CloudProvider.OPENAI, stream(first + second), () -> true, ignoredText -> {}));
        reject(() -> CloudReplyStream.read(CloudProvider.OPENAI, stream("data: {\"type\":\"response.incomplete\"}\n\n"), () -> true, ignoredText -> {}));
        char[] oversized = new char[64 * 1024];
        java.util.Arrays.fill(oversized, 'a');
        reject(() -> CloudReplyStream.read(CloudProvider.OPENAI, stream("data: " + new String(oversized)), () -> true, ignoredText -> {}));
    }

    static void geminiStreamingFrames() throws Exception {
        String body = event("event_type", "interaction.created", "interaction", map("status", "in_progress"))
            + event("event_type", "step.start", "index", 0L, "step", map("type", "thought"))
            + event("event_type", "step.delta", "index", 0L, "delta", map("type", "text", "text", "private"))
            + event("event_type", "step.stop", "index", 0L)
            + event("event_type", "step.start", "index", 1L, "step", map("type", "model_output"))
            + event("event_type", "step.delta", "index", 1L, "delta", map("type", "text", "text", "Olá"))
            + event("event_type", "step.delta", "index", 1L, "delta", map("type", "text", "text", "!"))
            + event("event_type", "step.stop", "index", 1L);
        String done = event("event_type", "interaction.completed", "interaction", map("status", "completed", "usage", map("total_tokens", 21L)));
        StringBuilder visible = new StringBuilder();
        String result = CloudReplyStream.read(CloudProvider.GEMINI, stream(body + done), () -> true, visible::append);
        Check.equal("Olá!", visible.toString(), "only Gemini model output reaches chat");
        Check.equal(map("steps", list(map("type", "model_output", "content", list(map("type", "text", "text", "Olá!")))),
            "usage", map("total_tokens", 21L)), Json.parse(result), "Gemini final text and usage");
        reject(() -> CloudReplyStream.read(CloudProvider.GEMINI, stream(body), () -> true, ignored -> {}));
    }

    static void claudeStreamingFrames() throws Exception {
        String body = event("type", "message_start", "message", map("role", "assistant", "usage", map("input_tokens", 8L)))
            + event("type", "content_block_start", "index", 0L, "content_block", map("type", "tool_use"))
            + event("type", "content_block_delta", "index", 0L, "delta", map("type", "text_delta", "text", "private"))
            + event("type", "content_block_stop", "index", 0L)
            + event("type", "content_block_start", "index", 1L, "content_block", map("type", "text", "text", "Hello"))
            + event("type", "content_block_delta", "index", 1L, "delta", map("type", "text_delta", "text", "!"))
            + event("type", "content_block_stop", "index", 1L)
            + event("type", "message_delta", "usage", map("output_tokens", 12L));
        StringBuilder visible = new StringBuilder();
        String result = CloudReplyStream.read(CloudProvider.CLAUDE, stream(body + event("type", "message_stop")), () -> true, visible::append);
        Check.equal("Hello!", visible.toString(), "only Claude text blocks reach chat");
        Check.equal(map("type", "message", "role", "assistant", "usage", map("input_tokens", 8L, "output_tokens", 12L),
            "content", list(map("type", "text", "text", "Hello!"))), Json.parse(result), "Claude final text and merged usage");
        reject(() -> CloudReplyStream.read(CloudProvider.CLAUDE, stream(body + event("type", "error")), () -> true, ignored -> {}));
    }

    static void stalledStreamDisconnects() throws Exception {
        java.util.concurrent.CountDownLatch disconnected = new java.util.concurrent.CountDownLatch(1);
        javax.net.ssl.HttpsURLConnection connection = new javax.net.ssl.HttpsURLConnection(new java.net.URL("https://example.com")) {
            @Override public void disconnect() { disconnected.countDown(); }
            @Override public boolean usingProxy() { return false; }
            @Override public void connect() {}
            @Override public String getCipherSuite() { return null; }
            @Override public java.security.cert.Certificate[] getLocalCertificates() { return null; }
            @Override public java.security.cert.Certificate[] getServerCertificates() { return null; }
        };
        byte[] first = event("type", "response.output_text.delta", "delta", "An unfinished answer").getBytes(StandardCharsets.UTF_8);
        java.io.InputStream input = new java.io.InputStream() {
            private boolean started;
            @Override public int read() { throw new AssertionError("Expected a buffered read"); }
            @Override public int read(byte[] buffer, int offset, int length) throws IOException {
                if (!started) {
                    started = true;
                    System.arraycopy(first, 0, buffer, offset, first.length);
                    return first.length;
                }
                try {
                    if (!disconnected.await(8, java.util.concurrent.TimeUnit.SECONDS))
                        throw new AssertionError("The idle stream was never disconnected");
                    return -1;
                } catch (InterruptedException error) {
                    Thread.currentThread().interrupt();
                    throw new IOException(error);
                }
            }
        };
        StringBuilder visible = new StringBuilder();
        reject(() -> CloudConnection.streamReply(CloudProvider.OPENAI, connection, input, () -> true, visible::append));
        Check.equal("An unfinished answer", visible.toString(), "displayed text remains available for offline continuation");
        Check.equal(0L, disconnected.getCount(), "the stalled socket was closed");
    }

    private static String event(Object... pairs) { return "data: " + Json.write(map(pairs)) + "\n\n"; }
    private static Map<String, Object> map(Object... pairs) { return org.aevora.pocket.tools.Schema.map(pairs); }
    private static java.util.List<?> list(Object value) { return java.util.Collections.singletonList(value); }

    private static ByteArrayInputStream stream(String source) {
        return new ByteArrayInputStream(source.getBytes(StandardCharsets.UTF_8));
    }

    static void capsBeforeTransportAndSettlesUsage() throws Exception {
        CloudEgressTests test = new CloudEgressTests();
        CloudProvider provider = CloudProvider.OPENAI;
        String prompt = "What is a pulley?";
        CloudEgress.Preview old = test.prepare(prompt, 0);
        test.spending.setCap(provider, 0L);
        reject(() -> test.gate.sendApproved(old));
        reject(() -> test.prepare(prompt, 0));
        Check.equal(0, test.sent, "cap blocks both new and previously reviewed prompts");
        Check.equal(0, test.audits, "a capped send does not enter the egress audit");

        test.spending.setCap(provider, old.estimatedMicroUsd);
        CloudEgress.Preview review = test.prepare(prompt, 0);
        test.refuseAudit = true;
        reject(() -> test.gate.sendApproved(review));
        Check.equal(0L, test.spending.used(provider), "released before transport when the audit failed");
        test.refuseAudit = false;
        Check.equal("Answer", test.gate.sendApproved(test.prepare(prompt, 0)), "one allowed send");
        Check.equal(80L, test.spending.used(provider), "provider usage settles the reservation");
        reject(() -> test.prepare(prompt, 0));
        Check.equal(0L, test.spending.used(CloudProvider.CLAUDE), "usage is provider specific");
        test.clock.set(java.time.Instant.parse("1970-02-01T00:00:00Z").toEpochMilli());
        Check.equal(0L, test.spending.used(provider), "next UTC month has a fresh balance");
        Check.equal(old.estimatedMicroUsd, test.spending.cap(provider), "the configured cap carries forward");
    }

    static void providerTokenAccounting() throws Exception {
        Map<?, ?> gemini = (Map<?, ?>)Json.parse("{\"usage\":{\"total_input_tokens\":7,\"total_output_tokens\":23,\"total_thought_tokens\":49}}");
        Check.equal(551L, CloudSpend.reported(CloudProvider.GEMINI, gemini), "Google includes separately reported thoughts");
        Map<?, ?> claude = (Map<?, ?>)Json.parse("{\"usage\":{\"input_tokens\":10,\"output_tokens\":5,"
            + "\"cache_read_input_tokens\":10,\"cache_creation_input_tokens\":10}}");
        Check.equal(7L, CloudSpend.reported(CloudProvider.CLAUDE, claude), "Claude cache usage is counted");
        Map<?, ?> invalid = (Map<?, ?>)Json.parse("{\"usage\":{\"input_tokens\":-1,\"output_tokens\":5}}");
        Check.equal(-1L, CloudSpend.reported(CloudProvider.OPENAI, invalid), "invalid usage cannot release a reservation");
    }

    private static CloudSpend spend(AtomicLong now) {
        Map<String, Long> records = new java.util.HashMap<>();
        return new CloudSpend(new CloudSpend.Storage() {
            @Override public long read(String key, long fallback) { return records.getOrDefault(key, fallback); }
            @Override public void write(String key, long amount) { records.put(key, amount); }
        }, now::get);
    }

    private CloudEgress.Preview prepare(String text, long epoch) throws IOException {
        return gate.prepare(CloudProvider.OPENAI, text, epoch);
    }

    private interface Operation { void run() throws Exception; }
    private static void reject(Operation operation) throws Exception {
        try { operation.run(); }
        catch (IOException expected) { return; }
        throw new AssertionError("Expected rejected cloud request");
    }
}
