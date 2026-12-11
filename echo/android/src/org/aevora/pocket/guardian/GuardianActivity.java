package org.aevora.pocket.guardian;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** Local append-only action metadata for the owner's Guardian screen. */
public final class GuardianActivity extends SQLiteOpenHelper implements ActionAudit {
    private static final java.util.regex.Pattern PLAN_STEP =
        java.util.regex.Pattern.compile("plan:([0-9a-f-]{36})(?::([1-9][0-9]?))?");

    public static final class Entry {
        public final long when;
        public final ActionCategory category;
        public final String status, destination;
        public final String reason, rule;
        public final int reviewedBytes;
        public final String planRun;
        public final int planStep;

        private Entry(long when, ActionCategory category, String status, String destination, String reason, String rule,
                      int reviewedBytes, String request) {
            this.when = when;
            this.category = category;
            this.status = status;
            this.destination = destination;
            this.reason = reason;
            this.rule = rule;
            this.reviewedBytes = reviewedBytes;
            java.util.regex.Matcher step = PLAN_STEP.matcher(request);
            boolean planned = step.matches();
            this.planRun = planned ? step.group(1).substring(0, 8) : null;
            this.planStep = planned && step.group(2) != null ? Integer.parseInt(step.group(2)) : 0;
        }
    }

    GuardianActivity(Context context, String name) { super(context, name, null, 2); }

    @Override public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE entries (id INTEGER PRIMARY KEY, request TEXT NOT NULL, instant INTEGER NOT NULL,"
            + " category TEXT NOT NULL, status TEXT NOT NULL, destination TEXT, reason TEXT, rule TEXT, reviewed_bytes INTEGER)");
    }

    @Override public void onUpgrade(SQLiteDatabase db, int previous, int next) {
        if (previous != 1 || next != 2) throw new IllegalStateException("Unsupported Guardian activity migration");
        db.execSQL("ALTER TABLE entries ADD COLUMN reason TEXT");
        db.execSQL("ALTER TABLE entries ADD COLUMN rule TEXT");
        db.execSQL("ALTER TABLE entries ADD COLUMN reviewed_bytes INTEGER");
    }

    @Override public void append(String request, ActionCategory category, Status status, String destination, Details details)
            throws IOException {
        try {
            ContentValues entry = new ContentValues();
            entry.put("request", request);
            entry.put("instant", System.currentTimeMillis());
            entry.put("category", category.name());
            entry.put("status", status.name());
            if (destination != null && destination.matches("[A-Za-z0-9_.-]{1,255}")) entry.put("destination", destination);
            entry.put("reason", details.reason.name());
            if (details.rule != null) entry.put("rule", details.rule);
            if (details.bytes >= 0) entry.put("reviewed_bytes", details.bytes);
            getWritableDatabase().insertOrThrow("entries", null, entry);
        } catch (RuntimeException error) { throw new IOException("Guardian activity storage is unavailable.", error); }
    }

    public List<Entry> recent() {
        List<Entry> result = new ArrayList<>();
        try (Cursor entries = getReadableDatabase().query("entries",
                new String[]{"instant", "category", "status", "destination", "reason", "rule", "reviewed_bytes", "request"},
                null, null, null, null, "id DESC", "100")) {
            while (entries.moveToNext()) result.add(new Entry(entries.getLong(0), ActionCategory.valueOf(entries.getString(1)),
                entries.getString(2), entries.getString(3), reasonLabel(entries.getString(4)), entries.getString(5),
                entries.isNull(6) ? -1 : entries.getInt(6), entries.getString(7)));
        }
        return result;
    }

    private static String reasonLabel(String name) {
        if (name == null) return null;
        try { return Reason.valueOf(name).label; }
        catch (IllegalArgumentException unknown) { return null; }
    }
}
