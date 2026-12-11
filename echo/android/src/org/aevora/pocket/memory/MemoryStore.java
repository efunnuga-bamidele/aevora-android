package org.aevora.pocket.memory;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.DatabaseUtils;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import android.os.CancellationSignal;
import java.io.IOException;
import java.io.InputStream;
import java.security.GeneralSecurityException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;

/**
 * ECHO's on-device memory (CONTRACTS.md section 9). Text, entity names and source details are
 * sealed with the Keystore key; the keyword index holds only keyed token hashes. Deletion is real
 * ({@code secure_delete} is on) and leaves a versioned tombstone for bundle merges.
 */
public final class MemoryStore extends SQLiteOpenHelper {
    public static final String DATABASE = "echo-memory.db";
    private static final String ENTITY_PREFIX = "\u0001entity:";

    final MemoryKeys keys;
    final ItemRows rows;
    private final Ulid ids = new Ulid();

    public MemoryStore(Context context, MemoryKeys keys) { this(context, DATABASE, keys); }

    public MemoryStore(Context context, String database, MemoryKeys keys) {
        super(context, database, null, 2);
        if (keys == null) throw new IllegalArgumentException("Memory keys are required");
        this.keys = keys;
        this.rows = new ItemRows(keys.cipherer);
    }

    @Override public void onConfigure(SQLiteDatabase db) {
        try (Cursor setting = db.rawQuery("PRAGMA secure_delete=ON", null)) {
            setting.moveToFirst();
        }
    }

    @Override public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE items (id TEXT PRIMARY KEY, kind TEXT NOT NULL, text BLOB NOT NULL,"
            + " label TEXT NOT NULL, taint TEXT NOT NULL, origin TEXT NOT NULL, pending INTEGER NOT NULL,"
            + " importance REAL NOT NULL, created INTEGER NOT NULL, last_used INTEGER, version INTEGER NOT NULL,"
            + " source_id TEXT, source_kind TEXT, source_title BLOB, source_locator BLOB, source_excerpt BLOB,"
            + " length INTEGER NOT NULL)");
        db.execSQL("CREATE INDEX items_by_source ON items(source_id)");
        db.execSQL("CREATE INDEX items_by_kind ON items(kind, created)");
        db.execSQL("CREATE TABLE entities (item_id TEXT NOT NULL, entity_id TEXT NOT NULL, type TEXT NOT NULL,"
            + " name BLOB NOT NULL)");
        db.execSQL("CREATE INDEX entities_by_item ON entities(item_id)");
        db.execSQL("CREATE INDEX entities_by_id ON entities(entity_id)");
        db.execSQL("CREATE TABLE relations (item_id TEXT NOT NULL, from_id TEXT NOT NULL, type TEXT NOT NULL,"
            + " to_id TEXT NOT NULL)");
        db.execSQL("CREATE INDEX relations_by_item ON relations(item_id)");
        db.execSQL("CREATE TABLE postings (token TEXT NOT NULL, item_id TEXT NOT NULL, tf INTEGER NOT NULL,"
            + " entity INTEGER NOT NULL, PRIMARY KEY (token, item_id, entity))");
        db.execSQL("CREATE INDEX postings_by_item ON postings(item_id)");
        db.execSQL("CREATE TABLE tombstones (id TEXT PRIMARY KEY, version INTEGER NOT NULL, deleted INTEGER NOT NULL,"
            + " portable INTEGER NOT NULL DEFAULT 0)");
    }

    @Override public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        if (oldVersion == 1 && newVersion == 2) {
            // Prior deletions do not record whether the original item was phone-only.
            db.execSQL("ALTER TABLE tombstones ADD COLUMN portable INTEGER NOT NULL DEFAULT 0");
            return;
        }
        throw new IllegalStateException("Unsupported memory database migration");
    }

    /**
     * Writes one memory. {@code grant} is the Guardian grant for this write; verification is wired
     * by the integrator, and a missing grant is refused.
     */
    public MemoryItem write(MemoryDraft draft, Object grant) {
        return write(draft, grant, () -> true);
    }

    public MemoryItem write(MemoryDraft draft, Object grant, BooleanSupplier active) {
        return writeAll(Collections.singletonList(draft), grant, active).get(0);
    }

    /** Writes several memories in one transaction under one Guardian grant (see {@link #write}). */
    public List<MemoryItem> writeAll(List<MemoryDraft> drafts, Object grant) {
        return writeAll(drafts, grant, () -> true);
    }

    List<MemoryItem> writeAll(List<MemoryDraft> drafts, Object grant, BooleanSupplier active) {
        requireGrant(grant);
        List<MemoryItem> written = new ArrayList<>();
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            for (MemoryDraft draft : drafts) {
                requireActive(active);
                written.add(insert(db, fromDraft(draft)));
            }
            requireActive(active);
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
        return written;
    }

    public MemoryItem get(String id) {
        return get(getReadableDatabase(), id);
    }

    /** Keyword search (BM25 over hashed postings) with entity, importance and recency boosts. */
    public List<MemoryHit> search(MemoryQuery query) {
        SQLiteDatabase db = getWritableDatabase();
        Map<String, String> termWords = Tokeniser.termWords(query.text);
        Map<String, Map<String, Integer>> termHits = new HashMap<>();
        Map<String, Integer> docFreq = new HashMap<>();
        for (String term : termWords.keySet()) postings(db, keys.hasher.hash(term), false, term, termHits, docFreq);
        Map<String, Map<String, Integer>> entityHits = new HashMap<>();
        for (String entity : query.entities) {
            postings(db, keys.hasher.hash(ENTITY_PREFIX + entity), true, entity, entityHits, new HashMap<String, Integer>());
        }
        Set<String> candidates = new LinkedHashSet<>(termHits.keySet());
        candidates.addAll(entityHits.keySet());
        List<MemoryHit> hits = score(db, query, candidates, termWords, termHits, entityHits, docFreq);
        markUsed(db, hits);
        return hits;
    }

    /** Lines the person wrote or confirmed about themselves; observed guesses are never included. */
    public List<MemoryItem> profileForPrompt() {
        return select("kind=? AND pending=0 AND origin IN (?,?)", MemoryKind.PROFILE.name(),
            MemoryOrigin.USER.name(), MemoryOrigin.USER_CONFIRMED.name());
    }

    /** User-written or explicitly confirmed semantic notes, ordered for the Memory controls. */
    public List<MemoryItem> userNotes() {
        List<MemoryItem> notes = new ArrayList<>();
        SQLiteDatabase db = getReadableDatabase();
        try (Cursor cursor = db.query("items", ItemRows.COLUMNS, "kind=? AND origin IN (?,?) AND pending=0",
                new String[]{MemoryKind.SEMANTIC.name(), MemoryOrigin.USER.name(), MemoryOrigin.USER_CONFIRMED.name()},
                null, null, "created DESC, id DESC")) {
            while (cursor.moveToNext()) notes.add(rows.read(db, cursor));
        }
        return notes;
    }

    public NoteReview reviewDuplicates(BooleanSupplier active) {
        SQLiteDatabase db = getReadableDatabase();
        List<NoteReview.Pair> duplicates = new ArrayList<>();
        Map<String, MemoryItem> oldest = new java.util.HashMap<>();
        int scanned = 0;
        boolean bounded;
        try (Cursor cursor = db.query("items", ItemRows.COLUMNS, "kind=? AND origin IN (?,?) AND pending=0",
                new String[]{MemoryKind.SEMANTIC.name(), MemoryOrigin.USER.name(), MemoryOrigin.USER_CONFIRMED.name()},
                null, null, "created DESC, id DESC", Integer.toString(NoteReview.SCAN_LIMIT + 1))) {
            List<MemoryItem> items = new ArrayList<>();
            while (scanned < NoteReview.SCAN_LIMIT && cursor.moveToNext()) {
                requireActive(active);
                items.add(rows.read(db, cursor));
                scanned++;
            }
            bounded = scanned == NoteReview.SCAN_LIMIT && cursor.moveToNext();
            for (int i = items.size() - 1; i >= 0; i--) {
                requireActive(active);
                MemoryItem item = items.get(i);
                if (!plainNote(item)) continue;
                String key = item.origin.name() + "\n" + item.label.name() + "\n" + item.text;
                MemoryItem keep = oldest.putIfAbsent(key, item);
                if (keep != null) duplicates.add(new NoteReview.Pair(keep, item));
            }
        }
        requireActive(active);
        return new NoteReview(duplicates, scanned, bounded);
    }

    public boolean forgetDuplicate(String keepId, String duplicateId, BooleanSupplier active) {
        if (keepId.equals(duplicateId)) return false;
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            requireActive(active);
            MemoryItem keep = get(db, keepId), duplicate = get(db, duplicateId);
            if (!plainNote(keep) || !plainNote(duplicate) || keep.label != duplicate.label
                    || keep.origin != duplicate.origin || !keep.text.equals(duplicate.text)) return false;
            tombstone(db, duplicate.id, BundleMerge.tombstoneVersion(duplicate.version), duplicate.label != PrivacyLabel.NEVER_LEAVES);
            requireActive(active);
            db.setTransactionSuccessful();
            return true;
        } finally { db.endTransaction(); }
    }

    private static boolean plainNote(MemoryItem item) {
        return item != null && item.kind == MemoryKind.SEMANTIC && item.origin.isUserBacked() && !item.pending
            && item.source == null && item.taint.isEmpty() && item.entities.isEmpty() && item.relations.isEmpty();
    }

    public List<SourceRef> documentSources() {
        List<SourceRef> sources = new ArrayList<>();
        try (Cursor cursor = getReadableDatabase().rawQuery(
                "SELECT id, source_id, source_title FROM items WHERE id IN "
                + "(SELECT MIN(id) FROM items WHERE source_kind=? AND source_id LIKE 'doc:%' GROUP BY source_id) "
                + "ORDER BY created DESC, id DESC", new String[]{SourceKind.FILE.name()})) {
            while (cursor.moveToNext()) {
                String title = rows.open(cursor.getBlob(2), "source_title", cursor.getString(0));
                sources.add(new SourceRef(cursor.getString(1), SourceKind.FILE, title, "", ""));
            }
        }
        return sources;
    }

    public List<MemoryItem> pendingConfirmation() { return select("pending=1"); }

    /** Marks a pending item as confirmed by the person; label and taint are kept. Null if not pending. */
    public MemoryItem confirm(String id) {
        SQLiteDatabase db = getWritableDatabase();
        db.execSQL("UPDATE items SET origin=?, pending=0, version=version+1 WHERE id=? AND pending=1",
            new Object[]{MemoryOrigin.USER_CONFIRMED.name(), id});
        MemoryItem item = get(db, id);
        return item != null && item.origin == MemoryOrigin.USER_CONFIRMED ? item : null;
    }

    public ForgetReport forget(String id) { return deleteAll(Collections.singletonList(id)); }

    /** Changes a reviewed user note if its version and privacy label are still current. */
    public boolean changePrivateNote(String id, long version, String text, PrivacyLabel label, BooleanSupplier active) {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            requireActive(active);
            MemoryItem note = get(db, id);
            if (note == null || note.version != version || note.pending || note.source != null
                    || note.kind != MemoryKind.SEMANTIC || note.label != label
                    || (note.origin != MemoryOrigin.USER && note.origin != MemoryOrigin.USER_CONFIRMED)) return false;
            if (text == null) tombstone(db, note.id, BundleMerge.tombstoneVersion(note.version), false);
            else replace(db, new MemoryItem(note.id, note.kind, text, note.label, note.taint, note.entities,
                note.relations, note.source, note.origin, false, note.importance, note.createdAt,
                note.lastUsedAt, Math.addExact(note.version, 1)));
            requireActive(active);
            db.setTransactionSuccessful();
            return true;
        } finally { db.endTransaction(); }
    }

    public ForgetReport forgetSource(String sourceId) {
        return forgetSource(sourceId, () -> true);
    }

    public ForgetReport forgetSource(String sourceId, BooleanSupplier active) {
        return deleteAll(ids("SELECT id FROM items WHERE source_id=?", sourceId), active);
    }

    public ForgetReport forgetEntity(String entityId) {
        return deleteAll(ids("SELECT DISTINCT item_id FROM entities WHERE entity_id=?", entityId));
    }

    /** Forgets items created in [{@code from}, {@code to}) epoch milliseconds. */
    public ForgetReport forgetBetween(long from, long to) {
        return deleteAll(ids("SELECT id FROM items WHERE created>=? AND created<?", Long.toString(from), Long.toString(to)));
    }

    /** Night-shift tidy-up within {@code maxMillis}; see {@link Consolidator}. */
    public ConsolidationReport consolidate(long maxMillis) {
        return new Consolidator(this, System.currentTimeMillis(), maxMillis).run();
    }

    /** Rebuilds the database file so freed pages are dropped. Throws OperationCanceledException if cancelled. */
    public void vacuum(CancellationSignal signal) {
        if (signal != null) signal.throwIfCanceled();
        try (Cursor result = getWritableDatabase().rawQuery("VACUUM", null, signal)) {
            result.moveToFirst();
        }
    }

    // ---- package-private operations used by consolidation, bundles and documents ----

    MemoryItem fromDraft(MemoryDraft d) {
        boolean pending = MemoryOrigin.needsConfirmation(d.kind, d.origin);
        return new MemoryItem(ids.next(), d.kind, d.text, d.label, d.taint, d.entities, d.relations, d.source,
            d.origin, pending, d.importance, System.currentTimeMillis(), null, 1);
    }

    MemoryItem insert(SQLiteDatabase db, MemoryItem item) {
        Map<String, Integer> frequencies = Tokeniser.frequencies(item.text);
        int length = 0;
        for (int tf : frequencies.values()) length += tf;
        db.insertOrThrow("items", null, rows.values(item, length));
        rows.insertLinks(db, item);
        for (Map.Entry<String, Integer> term : frequencies.entrySet()) {
            insertPosting(db, keys.hasher.hash(term.getKey()), item.id, term.getValue(), false);
        }
        for (EntityRef entity : item.entities) {
            db.insertWithOnConflict("postings", null,
                posting(keys.hasher.hash(ENTITY_PREFIX + entity.id), item.id, 1, true), SQLiteDatabase.CONFLICT_IGNORE);
        }
        return item;
    }

    /** Replaces any local copy and tombstone with {@code item}, keeping its id and version. */
    void replace(MemoryItem item) {
        replace(getWritableDatabase(), item);
    }

    private void replace(SQLiteDatabase db, MemoryItem item) {
        removeRows(db, item.id);
        db.delete("tombstones", "id=?", new String[]{item.id});
        insert(db, item);
    }

    /** Deletes the item if present and records a tombstone with exactly {@code version}. */
    int tombstone(SQLiteDatabase db, String id, long version, boolean portable) {
        int removed = removeRows(db, id);
        ContentValues v = new ContentValues();
        v.put("id", id);
        v.put("version", version);
        v.put("deleted", System.currentTimeMillis());
        v.put("portable", portable ? 1 : 0);
        if (db.insertWithOnConflict("tombstones", null, v, SQLiteDatabase.CONFLICT_REPLACE) == -1)
            throw new IllegalStateException("Memory deletion could not be recorded");
        return removed;
    }

    List<MemoryItem> select(String where, String... args) {
        SQLiteDatabase db = getReadableDatabase();
        List<MemoryItem> out = new ArrayList<>();
        try (Cursor c = db.query("items", ItemRows.COLUMNS, where, args, null, null, "created")) {
            while (c.moveToNext()) out.add(rows.read(db, c));
        }
        return out;
    }

    public byte[] sealPortableMemory(byte[] key, BooleanSupplier active) throws IOException, GeneralSecurityException {
        return SealedMemorySnapshot.seal(this, key, active).bytes;
    }

    public MergeReport restorePortableMemory(InputStream source, byte[] key, BooleanSupplier active)
            throws IOException, GeneralSecurityException {
        return SealedMemorySnapshot.restore(this, source, key, active);
    }

    /** Consistent snapshot of eligible rows and deletions. No file or network access is granted. */
    MemorySnapshot portableSnapshot(BooleanSupplier active) {
        SQLiteDatabase db = getReadableDatabase();
        List<MemoryItem> items = new ArrayList<>();
        Map<String, Long> deletions = new LinkedHashMap<>();
        db.beginTransactionNonExclusive();
        try {
            requireActive(active);
            try (Cursor cursor = db.query("items", ItemRows.COLUMNS, "label<>?",
                    new String[]{PrivacyLabel.NEVER_LEAVES.name()}, null, null, "id")) {
                while (cursor.moveToNext()) {
                    requireActive(active);
                    items.add(rows.read(db, cursor));
                }
            }
            try (Cursor cursor = db.rawQuery("SELECT id, version FROM tombstones WHERE portable=1 ORDER BY id", null)) {
                while (cursor.moveToNext()) {
                    requireActive(active);
                    deletions.put(cursor.getString(0), cursor.getLong(1));
                }
            }
            requireActive(active);
            db.setTransactionSuccessful();
            return new MemorySnapshot(items, deletions);
        } finally {
            db.endTransaction();
        }
    }

    /** Transactional application for a trusted snapshot. The caller owns opening and authorisation. */
    MergeReport applySnapshot(MemorySnapshot snapshot, BooleanSupplier active) {
        SQLiteDatabase db = getWritableDatabase();
        int applied = 0;
        db.beginTransaction();
        try {
            for (MemoryItem item : snapshot.items) {
                requireActive(active);
                if (!shouldApply(db, item.id, item.version)) continue;
                replace(db, keepPrivacy(item, get(db, item.id)));
                applied++;
            }
            for (Map.Entry<String, Long> deletion : snapshot.deletions.entrySet()) {
                requireActive(active);
                if (!shouldApply(db, deletion.getKey(), deletion.getValue())) continue;
                tombstone(db, deletion.getKey(), deletion.getValue(), true);
                applied++;
            }
            requireActive(active);
            db.setTransactionSuccessful();
            return new MergeReport(applied, snapshot.items.size() + snapshot.deletions.size() - applied);
        } finally {
            db.endTransaction();
        }
    }

    private static boolean shouldApply(SQLiteDatabase db, String id, long incomingVersion) {
        try (Cursor local = db.rawQuery("SELECT version, label<>?2 FROM items WHERE id=?1 UNION ALL"
                + " SELECT version, portable FROM tombstones WHERE id=?1",
                new String[]{id, PrivacyLabel.NEVER_LEAVES.name()})) {
            if (!local.moveToFirst()) return true;
            return local.getInt(1) == 1 && BundleMerge.decide(local.getLong(0), incomingVersion) == BundleMerge.Decision.APPLY;
        }
    }

    boolean stillCurrent(SQLiteDatabase db, MemoryItem item) {
        try (Cursor row = db.query("items", new String[]{"version"}, "id=?", new String[]{item.id}, null, null, null)) {
            return row.moveToFirst() && row.getLong(0) == item.version;
        }
    }

    private static MemoryItem keepPrivacy(MemoryItem incoming, MemoryItem local) {
        if (local == null) return incoming;
        Set<String> taint = new LinkedHashSet<>(incoming.taint);
        taint.addAll(local.taint);
        return new MemoryItem(incoming.id, incoming.kind, incoming.text, PrivacyLabel.max(local.label, incoming.label),
            taint, incoming.entities, incoming.relations, incoming.source, incoming.origin, incoming.pending,
            incoming.importance, incoming.createdAt, incoming.lastUsedAt, incoming.version);
    }

    ForgetReport deleteAll(List<String> ids) {
        return deleteAll(ids, () -> true);
    }

    private ForgetReport deleteAll(List<String> ids, BooleanSupplier active) {
        SQLiteDatabase db = getWritableDatabase();
        int items = 0;
        int postings = 0;
        db.beginTransaction();
        try {
            for (String id : ids) {
                requireActive(active);
                try (Cursor row = db.query("items", new String[]{"version", "label"}, "id=?",
                        new String[]{id}, null, null, null)) {
                    if (!row.moveToFirst()) continue;
                    postings += tombstone(db, id, BundleMerge.tombstoneVersion(row.getLong(0)),
                        !PrivacyLabel.NEVER_LEAVES.name().equals(row.getString(1)));
                    items++;
                }
            }
            requireActive(active);
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
        return new ForgetReport(items, postings);
    }

    // ---- private helpers ----

    private static void requireGrant(Object grant) {
        if (grant == null) throw new SecurityException("A Guardian grant is required to write memory");
    }

    static void requireActive(BooleanSupplier active) {
        if (!active.getAsBoolean()) throw new android.os.OperationCanceledException("Stopped");
    }

    private MemoryItem get(SQLiteDatabase db, String id) {
        try (Cursor c = db.query("items", ItemRows.COLUMNS, "id=?", new String[]{id}, null, null, null)) {
            return c.moveToFirst() ? rows.read(db, c) : null;
        }
    }

    /** Removes an item's rows; returns the number of postings removed. */
    private static int removeRows(SQLiteDatabase db, String id) {
        String[] arg = {id};
        int postings = db.delete("postings", "item_id=?", arg);
        db.delete("entities", "item_id=?", arg);
        db.delete("relations", "item_id=?", arg);
        db.delete("items", "id=?", arg);
        return postings;
    }

    private List<String> ids(String sql, String... args) {
        List<String> out = new ArrayList<>();
        try (Cursor c = getReadableDatabase().rawQuery(sql, args)) {
            while (c.moveToNext()) out.add(c.getString(0));
        }
        return out;
    }

    private static void insertPosting(SQLiteDatabase db, String token, String itemId, int tf, boolean entity) {
        db.insertOrThrow("postings", null, posting(token, itemId, tf, entity));
    }

    private static ContentValues posting(String token, String itemId, int tf, boolean entity) {
        ContentValues v = new ContentValues();
        v.put("token", token);
        v.put("item_id", itemId);
        v.put("tf", tf);
        v.put("entity", entity ? 1 : 0);
        return v;
    }

    private static void postings(SQLiteDatabase db, String token, boolean entity, String key,
                                 Map<String, Map<String, Integer>> hits, Map<String, Integer> docFreq) {
        int count = 0;
        try (Cursor c = db.rawQuery("SELECT item_id, tf FROM postings WHERE token=? AND entity=?",
                new String[]{token, entity ? "1" : "0"})) {
            while (c.moveToNext()) {
                Map<String, Integer> forItem = hits.get(c.getString(0));
                if (forItem == null) hits.put(c.getString(0), forItem = new LinkedHashMap<>());
                forItem.put(key, c.getInt(1));
                count++;
            }
        }
        docFreq.put(key, count);
    }

    private List<MemoryHit> score(SQLiteDatabase db, MemoryQuery query, Set<String> candidates,
                                  Map<String, String> termWords, Map<String, Map<String, Integer>> termHits,
                                  Map<String, Map<String, Integer>> entityHits, Map<String, Integer> docFreq) {
        List<MemoryHit> hits = new ArrayList<>();
        if (candidates.isEmpty()) return hits;
        int docCount = (int) DatabaseUtils.queryNumEntries(db, "items");
        double avgLength = DatabaseUtils.longForQuery(db, "SELECT COALESCE(SUM(length), 0) FROM items", null)
            / (double) Math.max(1, docCount);
        long now = System.currentTimeMillis();
        for (String id : candidates) {
            MemoryHit hit = scoreOne(db, query, id, termWords, termHits.get(id), entityHits.get(id),
                docFreq, docCount, avgLength, now);
            if (hit != null) hits.add(hit);
        }
        Collections.sort(hits, (a, b) -> Double.compare(b.score, a.score));
        return hits.size() > query.limit ? new ArrayList<>(hits.subList(0, query.limit)) : hits;
    }

    private MemoryHit scoreOne(SQLiteDatabase db, MemoryQuery query, String id, Map<String, String> termWords,
                               Map<String, Integer> terms, Map<String, Integer> entities,
                               Map<String, Integer> docFreq, int docCount, double avgLength, long now) {
        int length;
        MemoryItem item;
        try (Cursor c = db.query("items", ItemRows.COLUMNS, "id=?", new String[]{id}, null, null, null)) {
            if (!c.moveToFirst()) return null;
            length = c.getInt(ItemRows.LENGTH_COLUMN);
            item = rows.read(db, c);
        }
        if (!matches(query, item)) return null;
        double bm25 = 0;
        List<String> words = new ArrayList<>();
        if (terms != null) {
            for (Map.Entry<String, Integer> t : terms.entrySet()) {
                bm25 += Ranking.bm25(t.getValue(), length, avgLength, docCount, docFreq.get(t.getKey()));
                words.add(termWords.get(t.getKey()));
            }
        }
        List<String> names = new ArrayList<>();
        for (EntityRef e : item.entities) if (entities != null && entities.containsKey(e.id)) names.add(e.name);
        long age = now - (item.lastUsedAt != null ? item.lastUsedAt : item.createdAt);
        return new MemoryHit(item, Ranking.combine(bm25, item.importance, age, names.size()),
            Ranking.why(words, names, item.importance, age));
    }

    /** Pending (unconfirmed) items are never returned by search. */
    private static boolean matches(MemoryQuery query, MemoryItem item) {
        if (item.pending || !query.kinds.contains(item.kind)) return false;
        if (query.from != null && item.createdAt < query.from) return false;
        return query.to == null || item.createdAt < query.to;
    }

    private static void markUsed(SQLiteDatabase db, List<MemoryHit> hits) {
        long now = System.currentTimeMillis();
        for (MemoryHit hit : hits) {
            db.execSQL("UPDATE items SET last_used=? WHERE id=?", new Object[]{now, hit.item.id});
        }
    }
}
