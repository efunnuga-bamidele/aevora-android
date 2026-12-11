package org.aevora.pocket.memory;

import android.content.ContentValues;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONException;

/**
 * Converts memory items to and from encrypted database rows. Every sealed field is bound to its
 * column and row id, so a ciphertext moved elsewhere fails to open.
 */
final class ItemRows {
    static final String[] COLUMNS = {"id", "kind", "text", "label", "taint", "origin", "pending", "importance",
        "created", "last_used", "version", "source_id", "source_kind", "source_title", "source_locator",
        "source_excerpt", "length"};
    static final int LENGTH_COLUMN = 16;

    private final Cipherer cipherer;

    ItemRows(Cipherer cipherer) { this.cipherer = cipherer; }

    byte[] seal(String plaintext, String field, String id) {
        try {
            return cipherer.seal(plaintext.getBytes(StandardCharsets.UTF_8), context(field, id));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Memory could not be encrypted", e);
        }
    }

    String open(byte[] sealed, String field, String id) {
        try {
            return new String(cipherer.open(sealed, context(field, id)), StandardCharsets.UTF_8);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Memory could not be decrypted", e);
        }
    }

    ContentValues values(MemoryItem item, int length) {
        ContentValues v = new ContentValues();
        v.put("id", item.id);
        v.put("kind", item.kind.name());
        v.put("text", seal(item.text, "text", item.id));
        v.put("label", item.label.name());
        v.put("taint", new JSONArray(item.taint).toString());
        v.put("origin", item.origin.name());
        v.put("pending", item.pending ? 1 : 0);
        v.put("importance", item.importance);
        v.put("created", item.createdAt);
        v.put("last_used", item.lastUsedAt);
        v.put("version", item.version);
        v.put("length", length);
        if (item.source != null) putSource(v, item.id, item.source);
        return v;
    }

    private void putSource(ContentValues v, String id, SourceRef source) {
        v.put("source_id", source.sourceId);
        v.put("source_kind", source.kind.name());
        v.put("source_title", seal(source.title, "source_title", id));
        v.put("source_locator", seal(source.locator, "source_locator", id));
        v.put("source_excerpt", seal(source.excerpt, "source_excerpt", id));
    }

    /** Reads the item at the cursor (selected with {@link #COLUMNS}) with its entities and relations. */
    MemoryItem read(SQLiteDatabase db, Cursor row) {
        String id = row.getString(0);
        return new MemoryItem(id, MemoryKind.valueOf(row.getString(1)), open(row.getBlob(2), "text", id),
            PrivacyLabel.valueOf(row.getString(3)), taint(row.getString(4)), entities(db, id), relations(db, id),
            source(row, id), MemoryOrigin.valueOf(row.getString(5)), row.getInt(6) != 0, row.getFloat(7),
            row.getLong(8), row.isNull(9) ? null : row.getLong(9), row.getLong(10));
    }

    private SourceRef source(Cursor row, String id) {
        if (row.isNull(11)) return null;
        return new SourceRef(row.getString(11), SourceKind.valueOf(row.getString(12)),
            open(row.getBlob(13), "source_title", id), open(row.getBlob(14), "source_locator", id),
            open(row.getBlob(15), "source_excerpt", id));
    }

    void insertLinks(SQLiteDatabase db, MemoryItem item) {
        for (EntityRef entity : item.entities) {
            ContentValues v = new ContentValues();
            v.put("item_id", item.id);
            v.put("entity_id", entity.id);
            v.put("type", entity.type);
            v.put("name", seal(entity.name, "entity:" + entity.id, item.id));
            db.insertOrThrow("entities", null, v);
        }
        for (Relation relation : item.relations) {
            ContentValues v = new ContentValues();
            v.put("item_id", item.id);
            v.put("from_id", relation.from);
            v.put("type", relation.type);
            v.put("to_id", relation.to);
            db.insertOrThrow("relations", null, v);
        }
    }

    private List<EntityRef> entities(SQLiteDatabase db, String id) {
        List<EntityRef> out = new ArrayList<>();
        try (Cursor rows = db.query("entities", new String[]{"entity_id", "type", "name"}, "item_id=?",
                new String[]{id}, null, null, "rowid")) {
            while (rows.moveToNext()) {
                String entityId = rows.getString(0);
                out.add(new EntityRef(entityId, rows.getString(1), open(rows.getBlob(2), "entity:" + entityId, id)));
            }
        }
        return out;
    }

    private static List<Relation> relations(SQLiteDatabase db, String id) {
        List<Relation> out = new ArrayList<>();
        try (Cursor rows = db.query("relations", new String[]{"from_id", "type", "to_id"}, "item_id=?",
                new String[]{id}, null, null, "rowid")) {
            while (rows.moveToNext()) out.add(new Relation(rows.getString(0), rows.getString(1), rows.getString(2)));
        }
        return out;
    }

    static Set<String> taint(String json) {
        Set<String> out = new LinkedHashSet<>();
        try {
            JSONArray array = new JSONArray(json);
            for (int i = 0; i < array.length(); i++) out.add(array.getString(i));
        } catch (JSONException e) {
            throw new IllegalStateException("Stored taint is damaged", e);
        }
        return out;
    }

    private static byte[] context(String field, String id) {
        return ("echo.memory.v1\u0000" + field + "\u0000" + id).getBytes(StandardCharsets.UTF_8);
    }
}
