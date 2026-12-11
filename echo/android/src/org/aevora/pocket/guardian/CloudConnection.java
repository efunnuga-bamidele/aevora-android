package org.aevora.pocket.guardian;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Proxy;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.Arrays;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import javax.net.ssl.HttpsURLConnection;

/** Network boundary for the fixed provider endpoints. */
final class CloudConnection implements NetGate.Transport {
    interface Credential { byte[] load(CloudProvider provider) throws IOException, GeneralSecurityException; }

    private static final ExecutorService CLOSER = Executors.newSingleThreadExecutor(task -> daemon(task, "echo-cloud-close"));
    private static final ScheduledExecutorService WATCHDOG =
        Executors.newSingleThreadScheduledExecutor(task -> daemon(task, "echo-cloud-watchdog"));
    private static final long STALL_NANOS = TimeUnit.SECONDS.toNanos(4);
    private final Credential credential;
    private HttpsURLConnection active;

    CloudConnection(Credential credential) { this.credential = credential; }

    @Override public String send(CloudProvider provider, byte[] body, BooleanSupplier allowed, Consumer<String> textDelta)
            throws IOException, GeneralSecurityException {
        check(allowed);
        byte[] key = credential.load(provider);
        HttpsURLConnection connection = null;
        try {
            check(allowed);
            connection = (HttpsURLConnection)new URL("https", provider.host, provider.path).openConnection(Proxy.NO_PROXY);
            synchronized (this) {
                check(allowed);
                if (active != null) throw new IOException("ECHO is already sending a cloud request.");
                active = connection;
            }
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(10_000);
            connection.setReadTimeout(25_000);
            connection.setUseCaches(false);
            connection.setRequestMethod(NetGate.METHOD);
            connection.setRequestProperty(provider.keyHeader, provider.keyPrefix + new String(key, StandardCharsets.US_ASCII));
            if (!provider.revisionHeader.isEmpty()) connection.setRequestProperty(provider.revisionHeader, provider.revision);
            connection.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
            connection.setRequestProperty("Accept", "text/event-stream");
            connection.setDoOutput(true);
            connection.setFixedLengthStreamingMode(body.length);
            check(allowed);
            try (OutputStream output = connection.getOutputStream()) {
                check(allowed);
                output.write(body);
            }
            check(allowed);
            int status = connection.getResponseCode();
            if (status == 401 || status == 403) throw new IOException(provider.label + " did not accept this API key or its access.");
            if (status == 429) throw new IOException(provider.label + " reported a rate or quota limit.");
            if (status != 200) throw new IOException(provider.label + " could not complete the request (HTTP " + status + ").");
            try (InputStream input = connection.getInputStream()) {
                return streamReply(provider, connection, input, allowed, textDelta);
            }
        } finally {
            Arrays.fill(key, (byte)0);
            synchronized (this) { if (active == connection) active = null; }
            if (connection != null) connection.disconnect();
        }
    }

    static String streamReply(CloudProvider provider, HttpsURLConnection connection, InputStream input,
                              BooleanSupplier allowed, Consumer<String> textDelta) throws IOException {
        AtomicLong lastText = new AtomicLong(Long.MIN_VALUE);
        AtomicBoolean stalled = new AtomicBoolean();
        ScheduledFuture<?> timeout = WATCHDOG.scheduleAtFixedRate(() -> {
            long last = lastText.get();
            if (last != Long.MIN_VALUE && System.nanoTime() - last >= STALL_NANOS
                    && lastText.compareAndSet(last, Long.MIN_VALUE) && stalled.compareAndSet(false, true)) {
                CLOSER.execute(connection::disconnect);
            }
        }, 250, 250, TimeUnit.MILLISECONDS);
        try {
            String response = CloudReplyStream.read(provider, input, () -> !stalled.get() && allowed.getAsBoolean(), delta -> {
                lastText.set(System.nanoTime());
                textDelta.accept(delta);
            });
            if (stalled.get()) throw new IOException(provider.label + " stopped sending reply text.");
            return response;
        } finally { timeout.cancel(false); }
    }

    private static Thread daemon(Runnable task, String name) {
        Thread thread = new Thread(task, name);
        thread.setDaemon(true);
        return thread;
    }

    @Override public synchronized void cancel() {
        HttpsURLConnection connection = active;
        if (connection != null) CLOSER.execute(connection::disconnect);
    }

    static void check(BooleanSupplier allowed) throws IOException {
        if (!allowed.getAsBoolean()) throw new IOException("Cloud request stopped.");
    }
}
