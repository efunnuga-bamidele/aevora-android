package org.aevora.pocket.guardian;

import org.aevora.pocket.tools.Json;
import java.io.IOException;
import java.security.GeneralSecurityException;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.LongSupplier;
import java.util.regex.Pattern;

/** One explicit, user-authored text request. Cloud replies are displayed as text only. */
public final class CloudEgress {
    private static final long REVIEW_MS = 60_000;
    private static final Pattern CREDENTIAL = Pattern.compile(
        "(?i)(?:\\b(?:sk-(?:proj-)?|gh[pousr]_|AIza|AQ\\.)[A-Za-z0-9_.-]{16,}|-----BEGIN [A-Z ]*PRIVATE KEY-----|"
        + "\\b(?:password|passcode|api[ _-]?key|client[ _-]?secret|otp|cvv)\\s*[:=]\\s*\\S+)");

    public static final class Preview {
        public final String text;
        public final CloudProvider provider;
        public final long estimatedMicroUsd;
        private final CloudEgress owner;
        private final NetGate.Packet packet;
        private final String request = UUID.randomUUID().toString();
        private final long epoch, expires;
        private final AtomicBoolean closed = new AtomicBoolean();
        private Preview(CloudEgress owner, CloudProvider provider, String text, long epoch, long expires, long estimatedMicroUsd) {
            this.owner = owner;
            this.text = text;
            this.provider = provider;
            this.packet = NetGate.prepareText(provider, text);
            this.epoch = epoch;
            this.expires = expires;
            this.estimatedMicroUsd = estimatedMicroUsd;
        }
        public void dismiss() {
            if (closed.compareAndSet(false, true)) owner.audit.closed(request, provider.host, epoch != owner.stop.current());
        }
    }

    interface Audit {
        void record(String request, String host, String model, int bytes) throws IOException;
        default void review(String request, String host) throws IOException {}
        default void outcome(String request, String host, boolean complete) {}
        default void unsent(String request, String host, ActionAudit.Reason reason) { outcome(request, host, false); }
        default void closed(String request, String host, boolean stopped) {}
    }
    interface Measurement { void complete(boolean success, long durationMs); }

    private final StopEpoch stop;
    private final LongSupplier clock;
    private final BooleanSupplier enabled;
    private final Audit audit;
    private final NetGate network;
    private final CloudSpend spending;
    private final java.util.function.Function<CloudProvider, Measurement> measurements;

    CloudEgress(ActionGrants grants, StopEpoch stop, LongSupplier clock, BooleanSupplier enabled, Audit audit, NetGate.Transport transport,
                java.util.function.Function<CloudProvider, Measurement> measurements, CloudSpend spending) {
        this.stop = stop;
        this.clock = clock;
        this.enabled = enabled;
        this.audit = audit;
        this.network = new NetGate(grants, stop, transport, audit);
        this.measurements = measurements;
        this.spending = spending;
    }

    public Preview prepare(CloudProvider provider, String text, long epoch) throws IOException {
        requireAllowed(epoch);
        if (provider == null) throw new IOException("Choose a cloud provider.");
        if (text == null || text.trim().isEmpty() || text.length() > 1600) throw new IOException("Enter a cloud prompt up to 1,600 characters.");
        if (text.codePoints().anyMatch(value -> Character.isISOControl(value) && value != '\n' && value != '\r' && value != '\t'
                || Character.getType(value) == Character.SURROGATE || value >= 0x202a && value <= 0x202e
                || value >= 0x2066 && value <= 0x2069)) throw new IOException("Remove hidden formatting characters before sending.");
        if (SecretDetector.textLooksSecret(text) || CREDENTIAL.matcher(text).find())
            throw new IOException("Guardian blocked text that looks like a credential. Keep it on this phone.");
        long estimate = CloudSpend.estimate(provider, text);
        if (!spending.fits(provider, estimate)) throw CloudSpend.limitReached(provider);
        Preview preview = new Preview(this, provider, text, epoch, clock.getAsLong() + REVIEW_MS, estimate);
        audit.review(preview.request, provider.host);
        return preview;
    }

    public String sendApproved(Preview preview) throws IOException, GeneralSecurityException {
        return sendApproved(preview, () -> true);
    }

    public String sendApproved(Preview preview, BooleanSupplier adaptiveLinkAllowed) throws IOException, GeneralSecurityException {
        return sendApproved(preview, adaptiveLinkAllowed, ignored -> {});
    }

    public String sendApproved(Preview preview, BooleanSupplier adaptiveLinkAllowed, Consumer<String> textDelta)
            throws IOException, GeneralSecurityException {
        if (preview == null || preview.owner != this || !preview.closed.compareAndSet(false, true))
            throw new IOException("This cloud review is closed.");
        CloudProvider provider = preview.provider;
        BooleanSupplier allowed = () -> enabled.getAsBoolean() && stop.current() == preview.epoch
            && adaptiveLinkAllowed.getAsBoolean();
        if (preview.epoch != stop.current())
            throw refuseUnsent(preview, ActionAudit.Reason.STOPPED, "Stopped");
        if (!enabled.getAsBoolean())
            throw refuseUnsent(preview, ActionAudit.Reason.CLOUD_DISABLED, "Cloud requests are off in Options → Cloud.");
        if (!adaptiveLinkAllowed.getAsBoolean())
            throw refuseUnsent(preview, ActionAudit.Reason.CLOUD_CONNECTION_CHANGED, "The connection changed during cloud review.");
        if (clock.getAsLong() >= preview.expires)
            throw refuseUnsent(preview, ActionAudit.Reason.EXPIRED, "This cloud review expired.");
        CloudSpend.Reservation reservation;
        try {
            reservation = spending.reserve(provider, preview.estimatedMicroUsd);
        } catch (IOException refused) {
            recordUnsent(preview, ActionAudit.Reason.CLOUD_BUDGET_UNAVAILABLE);
            throw refused;
        }
        boolean attempted = false;
        try (NetGate.Permit permit = network.authorise(preview.packet, preview.request, preview.epoch, allowed)) {
            Measurement measurement = measurements.apply(provider);
            long started = clock.getAsLong();
            boolean complete = false;
            try {
                if (!allowed.getAsBoolean()) throw new IOException("Cloud request stopped.");
                Map<?, ?> response = readResponse(provider, permit.send(textDelta));
                reservation.settle(CloudSpend.reported(provider, response));
                requireAllowed(preview.epoch);
                if (!allowed.getAsBoolean()) throw new IOException("The connection changed during the cloud request.");
                String text = answer(provider, response);
                complete = true;
                return text;
            } finally {
                attempted = permit.attempted();
                if (attempted) {
                    if (!complete && preview.epoch != stop.current()) audit.closed(preview.request, provider.host, true);
                    else audit.outcome(preview.request, provider.host, complete);
                }
                if (attempted && allowed.getAsBoolean()) measurement.complete(complete, Math.max(1, clock.getAsLong() - started));
            }
        } finally {
            if (!attempted) {
                recordUnsent(preview, ActionAudit.Reason.FAILED);
                reservation.settle(0);
            }
        }
    }

    private IOException refuseUnsent(Preview preview, ActionAudit.Reason reason, String message) {
        recordUnsent(preview, reason);
        return new IOException(message);
    }

    private void recordUnsent(Preview preview, ActionAudit.Reason reason) {
        if (preview.epoch != stop.current()) audit.closed(preview.request, preview.provider.host, true);
        else audit.unsent(preview.request, preview.provider.host, reason);
    }

    public void cancel() { network.cancel(); }

    private void requireAllowed(long epoch) throws IOException {
        if (epoch != stop.current()) throw new IOException("Stopped");
        if (!enabled.getAsBoolean()) throw new IOException("Cloud requests are off in Options → Cloud.");
    }

    private static Map<?, ?> readResponse(CloudProvider provider, String response) throws IOException {
        try {
            Object parsed = Json.parse(response);
            if (!(parsed instanceof Map)) throw new IOException(provider.label + " returned an unreadable result.");
            return (Map<?, ?>)parsed;
        } catch (Json.ParseException error) {
            throw new IOException(provider.label + " returned an unreadable result.");
        }
    }

    private static String answer(CloudProvider provider, Map<?, ?> parsed) throws IOException {
        StringBuilder output = new StringBuilder();
        boolean gemini = provider == CloudProvider.GEMINI;
        List<?> messages = provider == CloudProvider.CLAUDE ? Collections.singletonList(parsed)
            : list(parsed.get(gemini ? "steps" : "output"));
        for (Object item : messages) {
            if (!(item instanceof Map)) continue;
            Map<?, ?> message = (Map<?, ?>)item;
            if (!(gemini ? "model_output".equals(message.get("type"))
                    : "message".equals(message.get("type")) && "assistant".equals(message.get("role")))) continue;
            for (Object content : list(((Map<?, ?>)item).get("content"))) {
                if (!(content instanceof Map)) continue;
                Map<?, ?> part = (Map<?, ?>)content;
                Object value = (provider == CloudProvider.OPENAI ? "output_text" : "text").equals(part.get("type")) ? part.get("text")
                    : provider == CloudProvider.OPENAI && "refusal".equals(part.get("type")) ? part.get("refusal") : null;
                if (value instanceof String && !((String)value).isEmpty()) {
                    if (output.length() > 0) output.append('\n');
                    output.append((String)value);
                }
            }
        }
        if (output.length() == 0) throw new IOException(provider.label + " returned no reply text.");
        return output.toString();
    }

    private static List<?> list(Object value) { return value instanceof List ? (List<?>)value : Collections.emptyList(); }
}
