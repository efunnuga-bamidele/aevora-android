package org.aevora.pocket;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.DatabaseUtils;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.aevora.pocket.guardian.CloudProvider;
import org.aevora.pocket.memory.MemoryKeys;

final class ChatHistory extends SQLiteOpenHelper {
    private static final int MAX_TURNS_PER_CONVERSATION = 200;
    private static final String HOSTED_MODEL = "CLOUD:";
    private static final String PROJECT_CHAT = "project/";
    static final int PROJECT_INSTRUCTIONS_LIMIT = 600;
    private final Context context;

    static final class Turn {
        final long timestamp;
        final String question;
        final String answer;
        final String hostedLabel;
        final boolean retryable;
        final ReplyEvidence evidence;

        final long id;
        Turn(long id, long timestamp, String question, String answer, String model, boolean retryable, int evidenceFlags, String sourceIds) {
            this.id = id;
            this.timestamp = timestamp;
            this.question = question;
            this.answer = answer;
            this.hostedLabel = hostedLabel(model);
            this.retryable = retryable && hostedLabel == null;
            this.evidence = ReplyEvidence.saved(model, hostedLabel, evidenceFlags, this.retryable, sourceIds);
        }

        String displayAnswer() { return hostedLabel == null ? answer : hostedLabel + "\n\n" + answer; }

        private static String hostedLabel(String model) {
            if (!model.startsWith(HOSTED_MODEL)) return null;
            for (CloudProvider provider : CloudProvider.values())
                if (model.equals(HOSTED_MODEL + provider.name())) return provider.label;
            return "Cloud";
        }
    }

    static final class Conversation {
        final String id, title, category, project, projectTitle;
        final boolean pinned;
        Conversation(String id, String title, String category) {
            this(id, title, category, null, null, false);
        }
        Conversation(String id, String title, String category, String project, String projectTitle, boolean pinned) {
            this.id = id;
            this.title = title;
            this.category = category;
            this.project = project;
            this.projectTitle = projectTitle;
            this.pinned = pinned;
        }
    }

    static final class Project {
        final String id, title;
        final int chats;
        Project(String id, String title, int chats) { this.id = id; this.title = title; this.chats = chats; }
    }

    ChatHistory(Context context) { this(context, "chat-history.db"); }

    ChatHistory(Context context, String database) {
        super(context, database, null, 7);
        this.context = context.getApplicationContext();
    }

    @Override public void onConfigure(SQLiteDatabase db) {
        try (Cursor setting = db.rawQuery("PRAGMA secure_delete=ON", null)) {
            setting.moveToFirst();
        }
    }

    @Override public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE turns (id INTEGER PRIMARY KEY, model TEXT NOT NULL,"
            + " created INTEGER NOT NULL, question TEXT NOT NULL, answer TEXT NOT NULL)");
        db.execSQL("CREATE INDEX turns_by_model ON turns(model,id)");
        onUpgrade(db, 1, 7);
    }

    @Override public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        if (newVersion != 7 || oldVersion < 1 || oldVersion >= newVersion)
            throw new IllegalStateException("Unsupported chat-history migration");
        if (oldVersion == 1) addConversations(db);
        if (oldVersion < 3) db.execSQL("ALTER TABLE turns ADD COLUMN retryable INTEGER NOT NULL DEFAULT 0");
        if (oldVersion < 4) db.execSQL("ALTER TABLE turns ADD COLUMN evidence INTEGER NOT NULL DEFAULT 0");
        if (oldVersion < 5) db.execSQL("ALTER TABLE turns ADD COLUMN memory_references TEXT");
        if (oldVersion < 6) {
            db.execSQL("CREATE TABLE projects (id TEXT PRIMARY KEY, title TEXT NOT NULL COLLATE NOCASE UNIQUE)");
            db.execSQL("ALTER TABLE conversations ADD COLUMN project TEXT REFERENCES projects(id) ON DELETE SET NULL");
            db.execSQL("ALTER TABLE conversations ADD COLUMN pinned INTEGER NOT NULL DEFAULT 0");
            db.execSQL("CREATE INDEX conversations_by_project ON conversations(project,pinned,updated)");
        }
        db.execSQL("ALTER TABLE projects ADD COLUMN instructions BLOB");
    }

    private void addConversations(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE conversations (id TEXT PRIMARY KEY, title TEXT NOT NULL,"
            + " category TEXT NOT NULL, updated INTEGER NOT NULL)");
        db.execSQL("ALTER TABLE turns ADD COLUMN conversation TEXT");
        db.execSQL("INSERT INTO conversations SELECT 'legacy:'||model, model||' history', 'Imported', max(created)"
            + " FROM turns GROUP BY model");
        for (ChatModel model : ChatModel.values()) {
            db.execSQL("UPDATE conversations SET title=? WHERE id=?", new String[]{model.label + " history", "legacy:" + model.name()});
        }
        db.execSQL("UPDATE turns SET conversation='legacy:'||model");
        db.execSQL("CREATE INDEX turns_by_conversation ON turns(conversation,id)");
    }

    void add(ChatModel model, String question, String answer) {
        add(new Conversation("legacy:" + model.name(), model.label + " history", "Imported"), model, question, answer);
    }

    void add(Conversation conversation, ChatModel model, String question, String answer) {
        add(conversation, model, question, answer, false, null);
    }

    void add(Conversation conversation, ChatModel model, String question, String answer, boolean retryable, ReplyEvidence evidence) {
        add(conversation, model == null ? "LOCAL_TOOL" : model.name(), question, answer, retryable && model != null,
            evidence);
    }

    void addHosted(Conversation conversation, CloudProvider provider, String question, String answer) {
        add(conversation, HOSTED_MODEL + provider.name(), question, answer, false, null);
    }

    private void add(Conversation conversation, String model, String question, String answer, boolean retryable, ReplyEvidence evidence) {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            long now = System.currentTimeMillis();
            ContentValues metadata = new ContentValues();
            metadata.put("id", conversation.id);
            metadata.put("title", conversation.title);
            metadata.put("category", conversation.category);
            metadata.put("updated", now);
            String project = initialProject(conversation.id);
            if (project != null && DatabaseUtils.longForQuery(db, "SELECT COUNT(*) FROM projects WHERE id=?", new String[]{project}) == 1)
                metadata.put("project", project);
            db.insertWithOnConflict("conversations", null, metadata, SQLiteDatabase.CONFLICT_IGNORE);
            db.execSQL("UPDATE conversations SET updated=? WHERE id=?", new Object[]{now, conversation.id});
            ContentValues values = new ContentValues();
            values.put("model", model);
            values.put("created", now);
            values.put("conversation", conversation.id);
            values.put("question", question);
            values.put("answer", answer);
            values.put("retryable", retryable);
            if (evidence != null) {
                values.put("evidence", evidence.storedFlags());
                values.put("memory_references", evidence.storedReferences());
            }
            db.insertOrThrow("turns", null, values);
            db.execSQL("DELETE FROM turns WHERE id IN "
                + "(SELECT id FROM turns WHERE conversation=? ORDER BY id DESC LIMIT -1 OFFSET ?)",
                new Object[]{conversation.id, MAX_TURNS_PER_CONVERSATION});
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    List<Conversation> conversations(String search) {
        return conversations(search, null);
    }

    List<Conversation> conversations(String search, String project) {
        List<Conversation> found = new ArrayList<>();
        StringBuilder sql = new StringBuilder("SELECT c.id,c.title,c.category,c.project,p.title,c.pinned FROM conversations c"
            + " LEFT JOIN projects p ON p.id=c.project WHERE 1=1");
        List<String> arguments = new ArrayList<>();
        if (project != null) {
            sql.append(" AND c.project=?");
            arguments.add(project);
        }
        if (!search.isEmpty()) {
            sql.append(" AND (instr(lower(c.title),?)>0 OR instr(lower(c.category),?)>0 OR instr(lower(p.title),?)>0"
                + " OR EXISTS (SELECT 1 FROM turns WHERE conversation=c.id"
                + " AND (instr(lower(question),?)>0 OR instr(lower(answer),?)>0)))");
            for (int i = 0; i < 5; i++) arguments.add(search);
        }
        sql.append(" ORDER BY c.pinned DESC,c.updated DESC,c.rowid DESC");
        try (Cursor rows = getReadableDatabase().rawQuery(sql.toString(), arguments.toArray(new String[0]))) {
            while (rows.moveToNext()) found.add(new Conversation(rows.getString(0), rows.getString(1), rows.getString(2),
                rows.getString(3), rows.getString(4), rows.getInt(5) != 0));
        }
        return found;
    }

    static String newProjectChat(Project project) { return PROJECT_CHAT + project.id + "/" + UUID.randomUUID(); }

    private static String initialProject(String conversation) {
        if (!conversation.startsWith(PROJECT_CHAT)) return null;
        int separator = conversation.indexOf('/', PROJECT_CHAT.length());
        return separator < 0 ? null : conversation.substring(PROJECT_CHAT.length(), separator);
    }

    List<Project> projects() {
        List<Project> projects = new ArrayList<>();
        try (Cursor rows = getReadableDatabase().rawQuery("SELECT p.id,p.title,COUNT(c.id) FROM projects p"
                + " LEFT JOIN conversations c ON c.project=p.id GROUP BY p.id ORDER BY p.title COLLATE NOCASE,p.id", null)) {
            while (rows.moveToNext()) projects.add(new Project(rows.getString(0), rows.getString(1), rows.getInt(2)));
        }
        return projects;
    }

    Project project(String id) {
        if (id == null) return null;
        try (Cursor row = getReadableDatabase().rawQuery("SELECT p.title,(SELECT COUNT(*) FROM conversations c"
                + " WHERE c.project=p.id) FROM projects p WHERE p.id=?", new String[]{id})) {
            return row.moveToFirst() ? new Project(id, row.getString(0), row.getInt(1)) : null;
        }
    }

    void saveProject(String id, String title) {
        ContentValues values = new ContentValues();
        values.put("title", title);
        SQLiteDatabase db = getWritableDatabase();
        if (id == null) {
            values.put("id", UUID.randomUUID().toString());
            db.insertOrThrow("projects", null, values);
        } else db.update("projects", values, "id=?", new String[]{id});
    }

    String projectInstructions(String project) throws GeneralSecurityException, IOException {
        if (project == null) return "";
        try (Cursor row = getReadableDatabase().query("projects", new String[]{"instructions"},
                "id=?", new String[]{project}, null, null, null)) {
            if (!row.moveToFirst() || row.isNull(0)) return "";
            byte[] plain = MemoryKeys.load(context).cipherer.open(row.getBlob(0), instructionsContext(project));
            try { return new String(plain, StandardCharsets.UTF_8); }
            finally { java.util.Arrays.fill(plain, (byte)0); }
        }
    }

    String instructionsForChat(String conversation) throws GeneralSecurityException, IOException {
        return projectInstructions(projectForChat(conversation));
    }

    String projectForChat(String conversation) {
        String project = initialProject(conversation);
        try (Cursor row = getReadableDatabase().query("conversations", new String[]{"project"},
                "id=?", new String[]{conversation}, null, null, null)) {
            if (row.moveToFirst()) project = row.getString(0);
        }
        return hasProject(project) ? project : null;
    }

    boolean hasProject(String project) {
        if (project == null) return false;
        try (Cursor row = getReadableDatabase().query("projects", new String[]{"id"},
                "id=?", new String[]{project}, null, null, null)) {
            return row.moveToFirst();
        }
    }

    boolean setProjectInstructions(String project, String instructions) throws GeneralSecurityException, IOException {
        String clean = instructions.trim();
        if (clean.length() > PROJECT_INSTRUCTIONS_LIMIT) throw new IllegalArgumentException("Project instructions are too long.");
        ContentValues values = new ContentValues();
        if (clean.isEmpty()) values.putNull("instructions");
        else {
            byte[] plain = clean.getBytes(StandardCharsets.UTF_8);
            try { values.put("instructions", MemoryKeys.load(context).cipherer.seal(plain, instructionsContext(project))); }
            finally { java.util.Arrays.fill(plain, (byte)0); }
        }
        return getWritableDatabase().update("projects", values, "id=?", new String[]{project}) == 1;
    }

    private static byte[] instructionsContext(String project) {
        return ("echo.project.instructions.v1:" + project).getBytes(StandardCharsets.UTF_8);
    }

    void removeProject(String id) {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            db.execSQL("UPDATE conversations SET project=NULL WHERE project=?", new String[]{id});
            db.delete("projects", "id=?", new String[]{id});
            db.setTransactionSuccessful();
        } finally { db.endTransaction(); }
    }

    void moveToProject(String conversation, String project) {
        if (project == null) getWritableDatabase().execSQL("UPDATE conversations SET project=NULL WHERE id=?", new String[]{conversation});
        else getWritableDatabase().execSQL("UPDATE conversations SET project=? WHERE id=? AND EXISTS(SELECT 1 FROM projects WHERE id=?)",
            new String[]{project, conversation, project});
    }

    void pin(String conversation, boolean pinned) {
        ContentValues values = new ContentValues();
        values.put("pinned", pinned ? 1 : 0);
        getWritableDatabase().update("conversations", values, "id=?", new String[]{conversation});
    }

    List<Turn> turns(String conversation) { return turns("conversation", conversation, "id ASC"); }

    String projectTitle(String conversation) {
        String project = projectForChat(conversation);
        if (project == null) return null;
        try (Cursor row = getReadableDatabase().query("projects", new String[]{"title"}, "id=?",
                new String[]{project}, null, null, null)) {
            return row.moveToFirst() ? row.getString(0) : null;
        }
    }

    void organise(Conversation conversation) {
        ContentValues values = new ContentValues();
        values.put("title", conversation.title);
        values.put("category", conversation.category);
        getWritableDatabase().update("conversations", values, "id=?", new String[]{conversation.id});
    }

    void deleteConversation(String id) {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            db.delete("turns", "conversation=?", new String[]{id});
            db.delete("conversations", "id=?", new String[]{id});
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    List<Turn> list(ChatModel model) {
        return turns("model", model.name(), "id DESC");
    }

    private List<Turn> turns(String column, String value, String sort) {
        List<Turn> turns = new ArrayList<>();
        try (Cursor rows = getReadableDatabase().query("turns",
                new String[]{"id","created", "question", "answer", "model", "retryable", "evidence", "memory_references"}, column + "=?",
                new String[]{value}, null, null, sort)) {
            while (rows.moveToNext()) turns.add(new Turn(rows.getLong(0), rows.getLong(1), rows.getString(2),
                rows.getString(3), rows.getString(4), rows.getInt(5) != 0, rows.getInt(6), rows.getString(7)));
        }
        return turns;
    }

    void forget(ChatModel model, Turn turn) {
        getWritableDatabase().delete("turns","model=? AND id=? AND created=?",
            new String[]{model.name(),Long.toString(turn.id),Long.toString(turn.timestamp)});
    }

    void clear(ChatModel model) {
        getWritableDatabase().delete("turns", "model=?", new String[]{model.name()});
    }
}
