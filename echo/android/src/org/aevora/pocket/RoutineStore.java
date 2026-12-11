package org.aevora.pocket;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** Stores reviewed local command sequences. Guardian reviews the current actions again at run time. */
final class RoutineStore extends SQLiteOpenHelper {
    static final int NAME_LIMIT = 60;
    static final int SEQUENCE_LIMIT = 6000;
    private static final String[] COLUMNS =
        {"id", "name", "sequence", "revision", "minute", "days", "last_day", "last_boot", "once_at"};
    static final long NO_DAY = Long.MIN_VALUE;

    static final class Routine {
        final String id, name, sequence;
        final long revision;
        final RoutineTime time;
        final long lastDay;
        final int lastBoot;
        Routine(String id, String name, String sequence, long revision, RoutineTime time, long lastDay, int lastBoot) {
            this.id = id;
            this.name = name;
            this.sequence = sequence;
            this.revision = revision;
            this.time = time;
            this.lastDay = lastDay;
            this.lastBoot = lastBoot;
        }
    }

    RoutineStore(Context context) { this(context, "routines.db"); }
    RoutineStore(Context context, String file) { super(context, file, null, 4); }

    @Override public void onConfigure(SQLiteDatabase db) {
        try (Cursor setting = db.rawQuery("PRAGMA secure_delete=ON", null)) { setting.moveToFirst(); }
    }

    @Override public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE routines(id TEXT PRIMARY KEY NOT NULL, name TEXT NOT NULL, "
            + "name_key TEXT UNIQUE NOT NULL, sequence TEXT NOT NULL, revision INTEGER NOT NULL, "
            + "minute INTEGER, days INTEGER, last_day INTEGER, last_boot INTEGER, once_at INTEGER)");
    }

    @Override public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        if (oldVersion < 1 || oldVersion > 3 || newVersion != 4)
            throw new IllegalStateException("Unsupported routine database migration");
        if (oldVersion == 1) {
            db.execSQL("ALTER TABLE routines ADD COLUMN minute INTEGER");
            db.execSQL("ALTER TABLE routines ADD COLUMN days INTEGER");
            db.execSQL("ALTER TABLE routines ADD COLUMN last_day INTEGER");
        }
        if (oldVersion < 3) db.execSQL("ALTER TABLE routines ADD COLUMN last_boot INTEGER");
        db.execSQL("ALTER TABLE routines ADD COLUMN once_at INTEGER");
    }

    static String name(String raw) {
        String result = raw.trim().replaceAll("\\s+", " ");
        if (result.isEmpty() || result.length() > NAME_LIMIT || result.codePoints().anyMatch(Character::isISOControl))
            throw new IllegalArgumentException("Enter a routine name up to 60 characters.");
        return result;
    }

    List<Routine> list() {
        ArrayList<Routine> found = new ArrayList<>();
        try (Cursor rows = getReadableDatabase().query("routines", COLUMNS, null, null, null, null, "name_key")) {
            while (rows.moveToNext()) found.add(read(rows));
        }
        return found;
    }

    Routine named(String name) { return find("name_key", key(name)); }
    Routine identified(String id) { return find("id", id); }

    private Routine find(String column, String value) {
        try (Cursor rows = getReadableDatabase().query("routines", COLUMNS, column + "=?",
                new String[]{value}, null, null, null)) {
            return rows.moveToFirst() ? read(rows) : null;
        }
    }

    void save(Routine previous, String name, String sequence) {
        if (sequence.isEmpty() || sequence.length() > SEQUENCE_LIMIT) throw new IllegalArgumentException("Invalid routine steps.");
        SQLiteDatabase db = getWritableDatabase();
        ContentValues values = new ContentValues();
        values.put("name", name(name));
        values.put("name_key", key(name));
        values.put("sequence", sequence);
        values.put("revision", previous == null ? 1 : previous.revision + 1);
        if (previous == null) {
            values.put("id", UUID.randomUUID().toString());
            db.insertOrThrow("routines", null, values);
        } else if (db.update("routines", values, "id=? AND revision=?", identity(previous)) != 1) {
            throw new IllegalStateException("This routine changed. Reopen it before editing.");
        }
    }

    boolean delete(Routine routine) {
        return getWritableDatabase().delete("routines", "id=? AND revision=?", identity(routine)) == 1;
    }

    boolean schedule(Routine routine, RoutineTime time) {
        ContentValues values = new ContentValues();
        values.put("revision", routine.revision + 1);
        values.putNull("last_day");
        if (time == null || time.isOnce()) {
            values.putNull("minute");
            values.putNull("days");
        } else {
            values.put("minute", time.minute);
            values.put("days", time.days);
        }
        if (time != null && time.isOnce()) values.put("once_at", time.onceAt);
        else values.putNull("once_at");
        return getWritableDatabase().update("routines", values, "id=? AND revision=?", identity(routine)) == 1;
    }

    boolean claimOneTimeReminder(Routine routine, long instant) {
        ContentValues values = new ContentValues();
        values.putNull("once_at");
        return getWritableDatabase().update("routines", values, "id=? AND revision=? AND once_at=?",
            new String[]{routine.id, Long.toString(routine.revision), Long.toString(instant)}) == 1;
    }

    boolean claimReminder(Routine routine, long day) {
        ContentValues values = new ContentValues();
        values.put("last_day", day);
        return getWritableDatabase().update("routines", values,
            "id=? AND revision=? AND minute IS NOT NULL AND (last_day IS NULL OR last_day<?)",
            new String[]{routine.id, Long.toString(routine.revision), Long.toString(day)}) == 1;
    }

    boolean setRestartReminder(Routine routine, boolean enabled, int boot) {
        if (enabled && boot < 0) throw new IllegalStateException("Restart count unavailable");
        ContentValues values = new ContentValues();
        values.put("revision", routine.revision + 1);
        if (enabled) values.put("last_boot", boot);
        else values.putNull("last_boot");
        return getWritableDatabase().update("routines", values, "id=? AND revision=?", identity(routine)) == 1;
    }

    boolean claimRestartReminder(Routine routine, int boot) {
        ContentValues values = new ContentValues();
        values.put("last_boot", boot);
        return getWritableDatabase().update("routines", values, "id=? AND revision=? AND last_boot<?",
            new String[]{routine.id, Long.toString(routine.revision), Integer.toString(boot)}) == 1;
    }

    private static String[] identity(Routine routine) { return new String[]{routine.id, Long.toString(routine.revision)}; }
    private static String key(String name) { return name(name).toLowerCase(Locale.ROOT); }
    private static Routine read(Cursor rows) {
        RoutineTime time = !rows.isNull(8) ? RoutineTime.once(rows.getLong(8))
            : rows.isNull(4) ? null : new RoutineTime(rows.getInt(4), rows.getInt(5));
        return new Routine(rows.getString(0), rows.getString(1), rows.getString(2), rows.getLong(3), time,
            rows.isNull(6) ? NO_DAY : rows.getLong(6), rows.isNull(7) ? -1 : rows.getInt(7));
    }
}
