package org.aevora.pocket.memory;

import android.util.JsonReader;
import android.util.JsonToken;
import android.util.JsonWriter;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import javax.crypto.spec.SecretKeySpec;

/** Authenticated file bytes for the memory section. Pairing and egress belong to the caller. */
final class SealedMemorySnapshot {
    private static final byte[] HEADER = {'E', 'C', 'H', 'O', 'M', 'E', 'M', 1};
    private static final int PAYLOAD_LIMIT = 8 * 1024 * 1024;
    private static final int FILE_LIMIT = PAYLOAD_LIMIT + HEADER.length + 1 + 12 + 16;

    private SealedMemorySnapshot() {}

    static final class Export {
        final byte[] bytes;
        final PrivacyLabel label;

        Export(byte[] bytes, PrivacyLabel label) {
            this.bytes = bytes;
            this.label = label;
        }
    }

    static Export seal(MemoryStore store, byte[] key, BooleanSupplier active) throws IOException, GeneralSecurityException {
        MemorySnapshot snapshot = store.portableSnapshot(active);
        AesGcmCipherer cipher = cipher(key);
        try (BoundedBytes payload = new BoundedBytes(PAYLOAD_LIMIT);
             JsonWriter json = new JsonWriter(new OutputStreamWriter(payload, StandardCharsets.UTF_8.newEncoder()))) {
            write(json, snapshot, active);
            json.flush();
            MemoryStore.requireActive(active);
            byte[] plaintext = payload.copy();
            try {
                byte[] body = cipher.seal(plaintext, HEADER);
                byte[] file = Arrays.copyOf(HEADER, HEADER.length + body.length);
                System.arraycopy(body, 0, file, HEADER.length, body.length);
                MemoryStore.requireActive(active);
                return new Export(file, snapshot.label);
            } finally { Arrays.fill(plaintext, (byte) 0); }
        }
    }

    static MergeReport restore(MemoryStore store, InputStream source, byte[] key, BooleanSupplier active)
            throws IOException, GeneralSecurityException {
        AesGcmCipherer cipher = cipher(key);
        byte[] file;
        try (BoundedBytes buffer = new BoundedBytes(FILE_LIMIT)) {
            byte[] chunk = new byte[8192];
            for (int count; (count = source.read(chunk)) != -1;) {
                MemoryStore.requireActive(active);
                buffer.write(chunk, 0, count);
            }
            file = buffer.copy();
        }
        MemoryStore.requireActive(active);
        if (file.length <= HEADER.length || !Arrays.equals(HEADER, Arrays.copyOf(file, HEADER.length)))
            throw new IOException("Unsupported ECHO memory snapshot");
        byte[] plaintext = cipher.open(Arrays.copyOfRange(file, HEADER.length, file.length), HEADER);
        MemorySnapshot snapshot;
        try (JsonReader json = new JsonReader(new InputStreamReader(new ByteArrayInputStream(plaintext),
                StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)))) {
            snapshot = read(json, active);
        } catch (IllegalArgumentException | IllegalStateException malformed) {
            throw new IOException("Invalid ECHO memory snapshot", malformed);
        } finally { Arrays.fill(plaintext, (byte) 0); }
        return store.applySnapshot(snapshot, active);
    }

    private static AesGcmCipherer cipher(byte[] key) throws GeneralSecurityException {
        if (key == null || key.length != 32) throw new GeneralSecurityException("A 256-bit transfer key is required");
        return new AesGcmCipherer(new SecretKeySpec(key, "AES"));
    }

    // V1 payload: [items, deletions]. Field order within each record is part of the format.
    private static void write(JsonWriter json, MemorySnapshot snapshot, BooleanSupplier active) throws IOException {
        json.beginArray().beginArray();
        for (MemoryItem item : snapshot.items) {
            MemoryStore.requireActive(active);
            writeItem(json, item);
        }
        json.endArray().beginArray();
        for (Map.Entry<String, Long> deletion : snapshot.deletions.entrySet()) {
            MemoryStore.requireActive(active);
            json.beginArray().value(deletion.getKey()).value(deletion.getValue().longValue()).endArray();
        }
        json.endArray().endArray();
    }

    private static void writeItem(JsonWriter json, MemoryItem item) throws IOException {
        json.beginArray().value(item.id).value(item.kind.name()).value(item.text).value(item.label.name())
            .value(item.origin.name()).value(item.pending).value(item.importance).value(item.createdAt);
        if (item.lastUsedAt == null) json.nullValue(); else json.value(item.lastUsedAt.longValue());
        json.value(item.version).beginArray();
        for (String tag : item.taint) json.value(tag);
        json.endArray().beginArray();
        for (EntityRef entity : item.entities)
            json.beginArray().value(entity.id).value(entity.type).value(entity.name).endArray();
        json.endArray().beginArray();
        for (Relation relation : item.relations)
            json.beginArray().value(relation.from).value(relation.type).value(relation.to).endArray();
        json.endArray();
        SourceRef source = item.source;
        if (source == null) json.nullValue();
        else json.beginArray().value(source.sourceId).value(source.kind.name()).value(source.title)
            .value(source.locator).value(source.excerpt).endArray();
        json.endArray();
    }

    private static MemorySnapshot read(JsonReader json, BooleanSupplier active) throws IOException {
        List<MemoryItem> items = new ArrayList<>();
        Map<String, Long> deletions = new LinkedHashMap<>();
        json.beginArray();
        json.beginArray();
        while (json.hasNext()) {
            MemoryStore.requireActive(active);
            items.add(readItem(json));
        }
        json.endArray();
        json.beginArray();
        while (json.hasNext()) {
            MemoryStore.requireActive(active);
            json.beginArray();
            String id = text(json);
            if (deletions.put(id, integer(json)) != null) throw new IOException("Repeated memory deletion");
            json.endArray();
        }
        json.endArray();
        json.endArray();
        if (json.peek() != JsonToken.END_DOCUMENT) throw new IOException("Unexpected memory snapshot suffix");
        return new MemorySnapshot(items, deletions);
    }

    private static MemoryItem readItem(JsonReader json) throws IOException {
        json.beginArray();
        String id = text(json);
        MemoryKind kind = MemoryKind.valueOf(text(json));
        String body = text(json);
        PrivacyLabel label = PrivacyLabel.valueOf(text(json));
        MemoryOrigin origin = MemoryOrigin.valueOf(text(json));
        boolean pending = json.nextBoolean();
        require(json, JsonToken.NUMBER);
        double importance = json.nextDouble();
        if (!Double.isFinite(importance) || importance < 0 || importance > 1)
            throw new IOException("Invalid memory importance");
        long created = integer(json);
        Long used = null;
        if (json.peek() == JsonToken.NULL) json.nextNull(); else used = integer(json);
        long version = integer(json);

        List<String> taint = new ArrayList<>();
        json.beginArray();
        while (json.hasNext()) taint.add(text(json));
        json.endArray();
        List<EntityRef> entities = new ArrayList<>();
        json.beginArray();
        while (json.hasNext()) {
            json.beginArray();
            entities.add(new EntityRef(text(json), text(json), text(json)));
            json.endArray();
        }
        json.endArray();
        List<Relation> relations = new ArrayList<>();
        json.beginArray();
        while (json.hasNext()) {
            json.beginArray();
            relations.add(new Relation(text(json), text(json), text(json)));
            json.endArray();
        }
        json.endArray();

        SourceRef source = null;
        if (json.peek() == JsonToken.NULL) json.nextNull();
        else {
            json.beginArray();
            source = new SourceRef(text(json), SourceKind.valueOf(text(json)), text(json), text(json), text(json));
            json.endArray();
        }
        json.endArray();
        return new MemoryItem(id, kind, body, label, taint, entities, relations, source, origin, pending,
            (float) importance, created, used, version);
    }

    private static String text(JsonReader json) throws IOException {
        require(json, JsonToken.STRING);
        return json.nextString();
    }

    private static long integer(JsonReader json) throws IOException {
        require(json, JsonToken.NUMBER);
        return Long.parseLong(json.nextString());
    }

    private static void require(JsonReader json, JsonToken type) throws IOException {
        if (json.peek() != type) throw new IOException("Unexpected memory snapshot value");
    }

    private static final class BoundedBytes extends java.io.OutputStream {
        private final int limit;
        private final Buffer contents = new Buffer();

        BoundedBytes(int limit) { this.limit = limit; }

        @Override public void write(int value) throws IOException {
            reserve(1);
            contents.write(value);
        }

        @Override public void write(byte[] bytes, int offset, int count) throws IOException {
            reserve(count);
            contents.write(bytes, offset, count);
        }

        private void reserve(int count) throws IOException {
            if (count > limit - contents.size()) throw new IOException("ECHO memory snapshot is too large");
        }

        byte[] copy() { return contents.toByteArray(); }

        @Override public void close() { contents.wipe(); }

        private static final class Buffer extends ByteArrayOutputStream {
            void wipe() { Arrays.fill(buf, (byte) 0); reset(); }
        }
    }
}
