package org.aevora.pocket.guardian;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.Collections;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import org.aevora.pocket.tools.Json;
import org.aevora.pocket.tools.Schema;
import org.aevora.pocket.tools.ToolException;

/** Freezes hosted text requests and approved model-download handoffs before transport. */
final class NetGate {
    static final String METHOD = "POST";
    private static final String TOOL = "cloud.respond";

    interface Transport {
        String send(CloudProvider provider, byte[] body, BooleanSupplier allowed, Consumer<String> textDelta)
            throws IOException, GeneralSecurityException;
        void cancel();
    }

    static final class Packet {
        private final CloudProvider provider;
        private final String body;
        private final Map<String, Object> scope;

        private Packet(CloudProvider provider, String text) {
            this.provider = provider;
            body = Json.write(provider.payload(text));
            scope = Schema.map("method", METHOD, "path", provider.path, "model", provider.model,
                "apiRevision", provider.revision, "revisionHeader", provider.revisionHeader,
                "keyHeader", provider.keyHeader, "keyPrefix", provider.keyPrefix, "label", "PRIVATE",
                "bodySha256", RuleStore.sha256(body));
        }
    }

    final class Permit implements AutoCloseable {
        private final ActionGrants.Grant grant;
        private final Packet packet;
        private final String request;
        private final byte[] body;
        private final BooleanSupplier allowed;
        private final AtomicBoolean closed = new AtomicBoolean();
        private boolean attempted;

        private Permit(ActionGrants.Grant grant, Packet packet, String request, byte[] body, BooleanSupplier allowed) {
            this.grant = grant;
            this.packet = packet;
            this.request = request;
            this.body = body;
            this.allowed = allowed;
        }

        boolean attempted() { return attempted; }

        String send(Consumer<String> delta) throws IOException, GeneralSecurityException {
            if (!closed.compareAndSet(false, true)) throw new IOException("This network permit is closed.");
            try {
                if (!allowed.getAsBoolean()) throw new IOException("Cloud request stopped.");
                if (grants.redeem(grant, request, null, TOOL, packet.scope, packet.provider.host, Collections.emptySet())
                        != ActionGrants.Result.REDEEMED)
                    throw new IOException("Guardian refused this cloud request.");
                if (!allowed.getAsBoolean()) throw new IOException("Cloud request stopped.");
                attempted = true;
                return transport.send(packet.provider, body, allowed, text -> {
                    if (allowed.getAsBoolean()) delta.accept(text);
                });
            } finally {
                grants.close(grant);
            }
        }

        @Override public void close() {
            if (closed.compareAndSet(false, true)) grants.close(grant);
        }
    }

    private final ActionGrants grants;
    private final StopEpoch stop;
    private final Transport transport;
    private final CloudEgress.Audit audit;

    NetGate(ActionGrants grants, StopEpoch stop, Transport transport, CloudEgress.Audit audit) {
        this.grants = grants;
        this.stop = stop;
        this.transport = transport;
        this.audit = audit;
    }

    static Packet prepareText(CloudProvider provider, String text) { return new Packet(provider, text); }

    static final class DownloadPacket {
        final String host;
        final Map<String, Object> scope;
        private final String url, stagingFile;

        private DownloadPacket(String url, String file, long bytes, String sha256) {
            URI origin = URI.create(url);
            host = origin.getHost();
            if (!"https".equals(origin.getScheme()) || host == null || !host.equals(origin.getRawAuthority())
                    || origin.getRawQuery() != null || origin.getRawFragment() != null
                    || !file.matches("[A-Za-z0-9][A-Za-z0-9_.-]{0,100}\\.gguf") || bytes < 1
                    || !sha256.matches("[a-f0-9]{64}"))
                throw new IllegalArgumentException("Invalid catalogue download.");
            String path = origin.getRawPath();
            if (!isCataloguePath(host, path, sha256)) throw new IllegalArgumentException("Unrecognised catalogue download source.");
            this.url = url;
            stagingFile = file + "-" + java.util.UUID.randomUUID() + ".gguf";
            scope = Schema.map("method", "GET", "url", url, "stagingFile", stagingFile, "asset", file,
                "bytes", bytes, "sha256", sha256, "network", "wifi", "roaming", false, "label", "PUBLIC");
        }

        private static boolean isCataloguePath(String host, String path, String digest) {
            if ("huggingface.co".equals(host))
                return path.matches("/[A-Za-z0-9_-]+/[A-Za-z0-9][A-Za-z0-9_.-]*/resolve/[a-f0-9]{40}/[A-Za-z0-9][A-Za-z0-9_.-]*\\.gguf");
            if ("registry.ollama.ai".equals(host))
                return path.matches("/v2/library/[A-Za-z0-9][A-Za-z0-9_.-]*/blobs/sha256:" + digest);
            return false;
        }

        void enqueue(Map<String, Object> reviewed, BooleanSupplier allowed, ModelDownloadTool.Queue queue) throws ToolException {
            if (!scope.equals(reviewed)) throw new ToolException(ToolException.GRANT_INVALID, "The reviewed download changed.");
            if (!allowed.getAsBoolean()) throw new ToolException("DOWNLOAD_STOPPED", "The model download review ended.");
            queue.enqueue(url, stagingFile);
        }
    }

    static DownloadPacket prepareDownload(String url, String file, long bytes, String sha256) {
        return new DownloadPacket(url, file, bytes, sha256);
    }

    Permit authorise(Packet packet, String request, long epoch, BooleanSupplier allowed)
            throws IOException, GeneralSecurityException {
        BooleanSupplier current = () -> stop.current() == epoch && allowed.getAsBoolean();
        if (!current.getAsBoolean()) throw new IOException("Cloud request stopped.");
        ActionGrants.Grant grant = grants.issue(request, null, epoch, 10_000, ActionCategory.SEND, TOOL,
            packet.scope, packet.provider.host, Collections.emptySet());
        boolean transferred = false;
        try {
            byte[] body = packet.body.getBytes(StandardCharsets.UTF_8);
            audit.record(request, packet.provider.host, packet.provider.model, body.length);
            if (!current.getAsBoolean()) throw new IOException("Cloud request stopped.");
            Permit permit = new Permit(grant, packet, request, body, current);
            transferred = true;
            return permit;
        } finally {
            if (!transferred) grants.close(grant);
        }
    }

    void cancel() { transport.cancel(); }
}
