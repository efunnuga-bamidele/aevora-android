package org.aevora.pocket.memory;

import android.content.Context;
import android.database.sqlite.SQLiteDatabase;
import android.os.OperationCanceledException;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Collections;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import javax.crypto.spec.SecretKeySpec;

/** Integration checks using independent SQLite stores on the handset. */
public final class MemorySnapshotChecks {
    private static final Object GRANT = new Object();

    private MemorySnapshotChecks() {}

    public static void run(Context context) throws Exception {
        MemoryKeys keys = MemoryKeys.load(context);
        String fixture = "echo-snapshot-checks-" + UUID.randomUUID();
        String originDb = fixture + "-origin.db", targetDb = fixture + "-target.db";
        try (MemoryStore origin = new MemoryStore(context, originDb, keys);
             MemoryStore target = new MemoryStore(context, targetDb, keys)) {
            MemoryItem portable = origin.write(new MemoryDraft(MemoryKind.SEMANTIC,
                "Portable gearbox ratios", PrivacyLabel.PRIVATE, Collections.singleton("user note"),
                Collections.singleton(new EntityRef("gear", "component", "Gearbox")),
                Collections.singleton(new Relation("gear", "contains", "shaft")),
                new SourceRef("doc:gearbox", SourceKind.FILE, "Workshop notes", "passage 2", "gear ratios"),
                MemoryOrigin.USER, 0.8f), GRANT);
            MemoryItem phoneOnly = write(origin, "Portable gearbox ratios", PrivacyLabel.NEVER_LEAVES);
            MemoryItem phoneOnlyRemoved = write(origin, "Local workshop key", PrivacyLabel.NEVER_LEAVES);
            origin.forget(phoneOnlyRemoved.id);
            origin.consolidate(3000);
            require(origin.get(portable.id) != null && origin.get(phoneOnly.id) != null, "consolidation combined privacy scopes");

            MemorySnapshot first = origin.portableSnapshot(() -> true);
            require(first.items.size() == 1 && first.deletions.isEmpty() && first.label == PrivacyLabel.PRIVATE,
                "snapshot included phone-only memory or deletion");
            checkSealedRoundTrip(origin, target, portable);
            require(target.applySnapshot(first, () -> true).skipped == 1, "same version import was not idempotent");
            MemoryItem restored = target.get(portable.id);
            require(restored.label == portable.label && restored.taint.equals(portable.taint)
                && restored.entities.get(0).name.equals("Gearbox") && restored.relations.get(0).to.equals("shaft")
                && restored.source.locator.equals("passage 2"), "metadata or knowledge graph did not survive restore");
            require(target.search(MemoryQuery.of("gearbox ratios")).size() == 1, "search index was not rebuilt");

            MemoryItem newer = new MemoryItem(portable.id, portable.kind, "Updated gearbox ratios", PrivacyLabel.PUBLIC,
                Collections.emptySet(), portable.entities, portable.relations, portable.source, portable.origin,
                false, 0.8f, portable.createdAt, null, 2);
            target.applySnapshot(new MemorySnapshot(Collections.singletonList(newer), Collections.emptyMap()), () -> true);
            MemoryItem updated = target.get(portable.id);
            require(updated.text.equals(newer.text) && updated.label == PrivacyLabel.PRIVATE && updated.taint.equals(portable.taint),
                "newer item did not apply or weakened privacy");
            target.forget(portable.id);
            MemorySnapshot deletion = target.portableSnapshot(() -> true);
            require(deletion.deletions.get(portable.id) == 3 && origin.applySnapshot(deletion, () -> true).applied == 1,
                "newer portable deletion did not apply");
            require(origin.get(portable.id) == null && origin.search(MemoryQuery.of("gearbox ratios")).size() == 1
                && origin.applySnapshot(first, () -> true).skipped == 1, "deletion failed to suppress stale data");
            MemorySnapshot phoneOnlyDeletion = new MemorySnapshot(Collections.emptyList(),
                Collections.singletonMap(phoneOnly.id, 5L));
            require(origin.applySnapshot(phoneOnlyDeletion, () -> true).skipped == 1 && origin.get(phoneOnly.id) != null,
                "import could touch a phone-only row");

            MemoryItem second = write(origin, "Second portable fixture", PrivacyLabel.PUBLIC);
            MemoryItem third = write(origin, "Third portable fixture", PrivacyLabel.PUBLIC);
            AtomicInteger checks = new AtomicInteger();
            try {
                target.applySnapshot(new MemorySnapshot(Arrays.asList(second, third), Collections.emptyMap()),
                    () -> checks.getAndIncrement() == 0);
                throw new AssertionError("Stop did not cancel import");
            } catch (OperationCanceledException expected) {
                require(target.get(second.id) == null && target.get(third.id) == null, "stopped import partly committed");
            }
        } finally {
            context.deleteDatabase(originDb);
            context.deleteDatabase(targetDb);
        }
        checkLegacyDeletion(context, keys, fixture + "-v1.db");
    }

    private static void checkSealedRoundTrip(MemoryStore origin, MemoryStore target, MemoryItem portable) throws Exception {
        byte[] key = new byte[32];
        new SecureRandom().nextBytes(key);
        try {
            SealedMemorySnapshot.Export first = SealedMemorySnapshot.seal(origin, key, () -> true);
            byte[] repeated = origin.sealPortableMemory(key, () -> true);
            require(first.label == PrivacyLabel.PRIVATE && !Arrays.equals(first.bytes, repeated),
                "sealing used the wrong label or reused the same bytes");
            require(!new String(first.bytes, StandardCharsets.ISO_8859_1).contains(portable.text),
                "sealed file contains the plaintext note");

            byte[] wrongKey = key.clone();
            wrongKey[0] ^= 1;
            try { rejected(target, first.bytes, wrongKey); }
            finally { Arrays.fill(wrongKey, (byte) 0); }
            byte[] changed = first.bytes.clone();
            changed[changed.length - 1] ^= 1;
            rejected(target, changed, key);
            rejected(target, Arrays.copyOf(first.bytes, first.bytes.length - 1), key);
            changed = first.bytes.clone();
            changed[7] ^= 1;
            rejected(target, changed, key);

            byte[] header = Arrays.copyOf(first.bytes, 8);
            byte[] invalid = new AesGcmCipherer(new SecretKeySpec(key, "AES"))
                .seal("[[],[[\"repeated\",2],[\"repeated\",3]]]".getBytes(StandardCharsets.UTF_8), header);
            byte[] badPayload = Arrays.copyOf(header, header.length + invalid.length);
            System.arraycopy(invalid, 0, badPayload, header.length, invalid.length);
            rejected(target, badPayload, key);
            rejected(target, new byte[9 * 1024 * 1024], key);
            require(target.portableSnapshot(() -> true).items.isEmpty()
                && target.portableSnapshot(() -> true).deletions.isEmpty(), "rejected file modified memory");

            MergeReport restored = target.restorePortableMemory(new ByteArrayInputStream(repeated), key, () -> true);
            require(restored.applied == 1, "sealed memory was not restored");
        } finally { Arrays.fill(key, (byte) 0); }
    }

    private static void rejected(MemoryStore target, byte[] file, byte[] key) throws Exception {
        try {
            target.restorePortableMemory(new ByteArrayInputStream(file), key, () -> true);
            throw new AssertionError("Invalid sealed memory snapshot was accepted");
        } catch (GeneralSecurityException | IOException expected) { }
    }

    private static void checkLegacyDeletion(Context context, MemoryKeys keys, String name) {
        try {
            MemoryItem deleted;
            try (MemoryStore old = new MemoryStore(context, name, keys)) {
                deleted = write(old, "Legacy deletion", PrivacyLabel.PERSONAL);
                old.forget(deleted.id);
                SQLiteDatabase db = old.getWritableDatabase();
                db.execSQL("ALTER TABLE tombstones RENAME TO recent_tombstones");
                db.execSQL("CREATE TABLE tombstones (id TEXT PRIMARY KEY, version INTEGER NOT NULL, deleted INTEGER NOT NULL)");
                db.execSQL("INSERT INTO tombstones SELECT id, version, deleted FROM recent_tombstones");
                db.execSQL("DROP TABLE recent_tombstones");
                db.setVersion(1);
            }
            try (MemoryStore upgraded = new MemoryStore(context, name, keys)) {
                require(upgraded.portableSnapshot(() -> true).deletions.isEmpty(), "legacy deletion metadata escaped");
                require(upgraded.applySnapshot(new MemorySnapshot(Collections.singletonList(deleted), Collections.emptyMap()),
                    () -> true).skipped == 1 && upgraded.get(deleted.id) == null, "legacy deletion no longer blocks stale rows");
            }
        } finally { context.deleteDatabase(name); }
    }

    private static MemoryItem write(MemoryStore store, String text, PrivacyLabel label) {
        return store.write(MemoryDraft.simple(MemoryKind.SEMANTIC, text, label, MemoryOrigin.USER), GRANT);
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
