package org.aevora.pocket.memory;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.DatabaseUtils;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;

/** Encrypted, phone-only transcript pairs with separate training approval. */
public final class SpeechExamples extends SQLiteOpenHelper {
    private static final String DATABASE = "echo-speech-examples.db";
    public static final int PAGE_SIZE = 20;
    private final ItemRows cipher;
    private final TokenHasher hasher;
    private final Ulid ids = new Ulid();

    public SpeechExamples(Context context, MemoryKeys keys) {
        this(context, DATABASE, keys);
    }

    SpeechExamples(Context context, String database, MemoryKeys keys) {
        super(context, database, null, 3);
        cipher = new ItemRows(keys.cipherer);
        hasher = keys.hasher;
    }

    @Override public void onConfigure(SQLiteDatabase db) {
        try (Cursor setting = db.rawQuery("PRAGMA secure_delete=ON", null)) { setting.moveToFirst(); }
    }

    @Override public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE examples (id TEXT PRIMARY KEY, recognised BLOB NOT NULL, corrected BLOB NOT NULL,"
            + " approved INTEGER NOT NULL DEFAULT 0 CHECK(approved IN (0,1)), lookup TEXT)");
        db.execSQL("CREATE INDEX examples_lookup ON examples(lookup) WHERE approved=1");
    }

    @Override public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        if (oldVersion == 1)
            db.execSQL("ALTER TABLE examples ADD COLUMN approved INTEGER NOT NULL DEFAULT 0 CHECK(approved IN (0,1))");
        db.execSQL("ALTER TABLE examples ADD COLUMN lookup TEXT");
        try (Cursor rows = db.query("examples", new String[]{"id", "recognised"}, "approved=1",
                null, null, null, null)) {
            while (rows.moveToNext()) {
                String id = rows.getString(0);
                ContentValues key = new ContentValues();
                key.put("lookup", lookup(cipher.open(rows.getBlob(1), "speech_recognised", id)));
                db.update("examples", key, "id=?", new String[]{id});
            }
        }
        db.execSQL("CREATE INDEX examples_lookup ON examples(lookup) WHERE approved=1");
    }

    public void add(String recognised, String corrected) {
        String id = ids.next();
        ContentValues pair = new ContentValues();
        pair.put("id", id);
        pair.put("recognised", cipher.seal(recognised, "speech_recognised", id));
        pair.put("corrected", cipher.seal(corrected, "speech_corrected", id));
        getWritableDatabase().insertOrThrow("examples", null, pair);
    }

    public long count() { return DatabaseUtils.queryNumEntries(getReadableDatabase(), "examples"); }

    public static class Entry {
        public final String id;
        public final boolean approved;
        Entry(String id, boolean approved) { this.id = id; this.approved = approved; }
        public long createdAtMillis() { return Ulid.timestamp(id); }
    }

    public static final class Pair extends Entry {
        public final String recognised, corrected;
        Pair(String id, boolean approved, String recognised, String corrected) {
            super(id, approved);
            this.recognised = recognised;
            this.corrected = corrected;
        }
    }

    public List<Entry> entries(int offset) {
        List<Entry> entries = new ArrayList<>();
        try (Cursor rows = getReadableDatabase().query("examples", new String[]{"id", "approved"},
                null, null, null, null, "id DESC", Math.max(0, offset) + "," + (PAGE_SIZE + 1))) {
            while (rows.moveToNext()) entries.add(new Entry(rows.getString(0), rows.getInt(1) == 1));
        }
        return entries;
    }

    public Pair read(String id) {
        try (Cursor row = getReadableDatabase().query("examples", new String[]{"approved", "recognised", "corrected"},
                "id=?", new String[]{id}, null, null, null)) {
            return row.moveToFirst() ? new Pair(id, row.getInt(0) == 1,
                cipher.open(row.getBlob(1), "speech_recognised", id), cipher.open(row.getBlob(2), "speech_corrected", id)) : null;
        }
    }

    public boolean setApproved(String id, boolean approved, BooleanSupplier active) {
        ContentValues values = new ContentValues();
        values.put("approved", approved ? 1 : 0);
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            MemoryStore.requireActive(active);
            if (approved) {
                Pair pair = read(id);
                if (pair == null) return false;
                values.put("lookup", lookup(pair.recognised));
            } else values.putNull("lookup");
            boolean changed = db.update("examples", values, "id=? AND approved<>?",
                new String[]{id, approved ? "1" : "0"}) == 1;
            MemoryStore.requireActive(active);
            db.setTransactionSuccessful();
            return changed;
        } finally { db.endTransaction(); }
    }

    /** Return an exact, unambiguous approved correction for this recognition. */
    public String approvedCorrection(String recognised, BooleanSupplier active) {
        String correction = null;
        try (Cursor rows = getReadableDatabase().query("examples", new String[]{"id", "recognised", "corrected"},
                "approved=1 AND lookup=?", new String[]{lookup(recognised)}, null, null, null)) {
            while (rows.moveToNext()) {
                MemoryStore.requireActive(active);
                String id = rows.getString(0);
                if (!recognised.equals(cipher.open(rows.getBlob(1), "speech_recognised", id))) continue;
                String corrected = cipher.open(rows.getBlob(2), "speech_corrected", id);
                if (correction != null && !correction.equals(corrected)) return null;
                correction = corrected;
            }
        }
        MemoryStore.requireActive(active);
        return correction;
    }

    private String lookup(String recognised) { return hasher.hash("speech-recognition\u0000" + recognised); }

    public boolean delete(String id, BooleanSupplier active) {
        return delete("id=?", new String[]{id}, active) == 1;
    }

    public int clear(BooleanSupplier active) { return delete(null, null, active); }

    private int delete(String where, String[] arguments, BooleanSupplier active) {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            MemoryStore.requireActive(active);
            int removed = db.delete("examples", where, arguments);
            MemoryStore.requireActive(active);
            db.setTransactionSuccessful();
            return removed;
        } finally { db.endTransaction(); }
    }

}
