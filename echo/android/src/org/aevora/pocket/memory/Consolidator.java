package org.aevora.pocket.memory;

import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteStatement;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * One night-shift consolidation run: expires WORKING items older than a day, decays the importance
 * of EPISODIC items unused for a recency half-life, and merges near-duplicate items of the same
 * kind. Stops when the time budget runs out and reports whether it finished.
 */
final class Consolidator {
    static final long WORKING_LIFETIME_MILLIS = 24L * 60 * 60 * 1000;
    static final float DECAY_FACTOR = 0.9f;
    static final float MIN_IMPORTANCE = 0.05f;

    private final MemoryStore store;
    private final long now;
    private final long deadline;
    private int merged;
    private int decayed;
    private int expired;

    Consolidator(MemoryStore store, long now, long maxMillis) {
        if (maxMillis < 1) throw new IllegalArgumentException("Consolidation budget must be positive");
        this.store = store;
        this.now = now;
        this.deadline = System.nanoTime() / 1_000_000 + maxMillis;
    }

    ConsolidationReport run() {
        boolean complete = expireWorking() && decayEpisodic() && mergeDuplicates();
        return new ConsolidationReport(merged, decayed, expired, false, complete);
    }

    private boolean outOfTime() { return System.nanoTime() / 1_000_000 >= deadline; }

    private boolean expireWorking() {
        List<MemoryItem> old = store.select("kind=? AND created<?", MemoryKind.WORKING.name(),
            Long.toString(now - WORKING_LIFETIME_MILLIS));
        List<String> ids = new ArrayList<>();
        for (MemoryItem item : old) ids.add(item.id);
        expired = store.deleteAll(ids).removedItems;
        return !outOfTime();
    }

    /** Importance is maintenance state, so decay does not bump the bundle version. */
    private boolean decayEpisodic() {
        SQLiteStatement update = store.getWritableDatabase().compileStatement(
            "UPDATE items SET importance=MAX(?, importance*?) WHERE kind=? AND importance>?"
                + " AND COALESCE(last_used, created)<?");
        try {
            update.bindDouble(1, MIN_IMPORTANCE);
            update.bindDouble(2, DECAY_FACTOR);
            update.bindString(3, MemoryKind.EPISODIC.name());
            update.bindDouble(4, MIN_IMPORTANCE);
            update.bindLong(5, now - Ranking.HALF_LIFE_MILLIS);
            decayed = update.executeUpdateDelete();
        } finally {
            update.close();
        }
        return !outOfTime();
    }

    private boolean mergeDuplicates() {
        for (MemoryKind kind : MemoryKind.values()) {
            if (outOfTime() || !mergeKind(store.select("kind=? AND pending=0", kind.name()))) return false;
        }
        return true;
    }

    private boolean mergeKind(List<MemoryItem> items) {
        List<Set<String>> terms = new ArrayList<>();
        for (MemoryItem item : items) terms.add(new HashSet<>(Tokeniser.terms(item.text)));
        Set<Integer> gone = new HashSet<>();
        for (int i = 0; i < items.size(); i++) {
            if (outOfTime()) return false;
            for (int j = i + 1; j < items.size() && !gone.contains(i); j++) {
                if (gone.contains(j) || !samePortability(items.get(i), items.get(j))
                        || !duplicates(terms.get(i), terms.get(j))) continue;
                int keep = survivor(items.get(i), items.get(j)) ? i : j;
                int drop = keep == i ? j : i;
                MemoryItem combined = merge(items.get(keep), items.get(drop));
                if (combined == null) continue;
                items.set(keep, combined);
                gone.add(drop);
                merged++;
            }
        }
        return true;
    }

    private static boolean duplicates(Set<String> a, Set<String> b) {
        int small = Math.min(a.size(), b.size());
        int large = Math.max(a.size(), b.size());
        return Similarity.sizesCompatible(small, large) && Similarity.nearDuplicate(a, b);
    }

    private static boolean samePortability(MemoryItem a, MemoryItem b) {
        return (a.label == PrivacyLabel.NEVER_LEAVES) == (b.label == PrivacyLabel.NEVER_LEAVES);
    }

    /** True if {@code a} should survive: user-backed first, then more important, then older. */
    private static boolean survivor(MemoryItem a, MemoryItem b) {
        if (a.origin.isUserBacked() != b.origin.isUserBacked()) return a.origin.isUserBacked();
        if (a.importance != b.importance) return a.importance > b.importance;
        return a.createdAt <= b.createdAt;
    }

    /** Keeps the survivor's text; label and taint only grow; the duplicate is deleted with a tombstone. */
    private MemoryItem merge(MemoryItem keep, MemoryItem drop) {
        Set<String> taint = new LinkedHashSet<>(keep.taint);
        taint.addAll(drop.taint);
        MemoryItem result = new MemoryItem(keep.id, keep.kind, keep.text, PrivacyLabel.max(keep.label, drop.label),
            taint, keep.entities, keep.relations, keep.source, keep.origin, false,
            Math.max(keep.importance, drop.importance), keep.createdAt, keep.lastUsedAt, keep.version + 1);
        SQLiteDatabase db = store.getWritableDatabase();
        db.beginTransaction();
        try {
            if (!store.stillCurrent(db, keep) || !store.stillCurrent(db, drop)) return null;
            store.replace(result);
            store.tombstone(db, drop.id, BundleMerge.tombstoneVersion(drop.version), drop.label != PrivacyLabel.NEVER_LEAVES);
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
        return result;
    }
}
