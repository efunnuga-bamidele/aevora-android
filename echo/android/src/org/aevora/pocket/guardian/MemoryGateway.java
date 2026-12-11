package org.aevora.pocket.guardian;

import android.content.Context;
import android.net.Uri;
import org.aevora.pocket.memory.DocumentIndex;
import org.aevora.pocket.memory.MemoryContext;
import org.aevora.pocket.memory.MemoryDraft;
import org.aevora.pocket.memory.MemoryItem;
import org.aevora.pocket.memory.MemoryKeys;
import org.aevora.pocket.memory.MemoryKind;
import org.aevora.pocket.memory.MemoryOrigin;
import org.aevora.pocket.memory.MemoryPrompt;
import org.aevora.pocket.memory.MemoryStore;
import org.aevora.pocket.memory.MergeReport;
import org.aevora.pocket.memory.NoteReview;
import org.aevora.pocket.memory.PrivacyLabel;
import org.aevora.pocket.memory.SourceRef;
import org.aevora.pocket.memory.SpeechExamples;
import org.aevora.pocket.tools.Schema;
import org.aevora.pocket.tools.ToolException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.security.GeneralSecurityException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The narrow Guardian-backed path from ECHO's UI and local model to encrypted memory. */
public final class MemoryGateway {
    public static final int NOTE_LIMIT = 320;
    private static final int PROMPT_LIMIT = 480;
    private static final Pattern SPOKEN_CREDENTIAL = Pattern.compile(
        "(?i)(?:\\b(?:sk-(?:proj-)?|gh[pousr]_|AIza|AQ\\.)[A-Za-z0-9_.-]{16,}|-----BEGIN [A-Z ]*PRIVATE KEY-----|"
        + "\\b(?:password|passcode|pin|api[ _-]?key|client[ _-]?secret|otp|verification code|cvv)"
        + "\\s*(?:(?:is\\s+)|[:=]\\s*)\\S+)");
    private static final Pattern FINANCIAL_TOKEN = Pattern.compile("(?i)\\b(?:[A-Z]{2}\\d{2}[A-Z0-9]{11,30}|[0-9][0-9 -]{11,}[0-9])\\b");
    private final Context context;
    private final LocalTools guardian;

    public MemoryGateway(Context context, LocalTools guardian) {
        this.context = context.getApplicationContext();
        this.guardian = guardian;
    }

    public List<MemoryItem> notes(long epoch) throws ToolException, GeneralSecurityException, IOException {
        return notes(null, epoch);
    }

    public List<MemoryItem> projectNotes(String project, long epoch) throws ToolException, GeneralSecurityException, IOException {
        return notes(projectDatabase(project), epoch);
    }

    private List<MemoryItem> notes(String database, long epoch) throws ToolException, GeneralSecurityException, IOException {
        return guardian.memory("memory.search", ActionCategory.READ_MEMORY, scoped(database, "view", "notes"),
            epoch, false, grant -> {
                if (!indexed(database)) return Collections.emptyList();
                try (MemoryStore store = open(database)) { return store.userNotes(); }
            });
    }

    public void remember(String input, long epoch) throws ToolException, GeneralSecurityException, IOException {
        remember(null, input, MemoryOrigin.USER, epoch);
    }

    public void rememberReply(String input, long epoch) throws ToolException, GeneralSecurityException, IOException {
        remember(null, input, MemoryOrigin.USER_CONFIRMED, epoch);
    }

    public String rememberProjectNote(String project, String input, boolean fromReply, long epoch)
            throws ToolException, GeneralSecurityException, IOException {
        return remember(projectDatabase(project), input, fromReply ? MemoryOrigin.USER_CONFIRMED : MemoryOrigin.USER, epoch);
    }

    private static String noteText(String input) throws ToolException {
        String text = input == null ? "" : input.trim();
        if (text.isEmpty() || text.length() > NOTE_LIMIT) {
            throw new ToolException(ToolException.INVALID_INPUT, "Write a note of up to " + NOTE_LIMIT + " characters.");
        }
        return text;
    }

    private String remember(String database, String input, MemoryOrigin origin, long epoch)
            throws ToolException, GeneralSecurityException, IOException {
        String text = noteText(input);
        Map<String, Object> arguments = database == null ? Schema.map("text", text, "origin", origin.name())
            : Schema.map("text", text, "origin", origin.name(), "project_store", database);
        return guardian.memory("memory.write", ActionCategory.WRITE_MEMORY, arguments,
            epoch, true, grant -> {
                PrivacyLabel privacy = database == null ? PrivacyLabel.PRIVATE : PrivacyLabel.NEVER_LEAVES;
                MemoryDraft draft = MemoryDraft.simple(MemoryKind.SEMANTIC, text, privacy, origin);
                try (MemoryStore store = open(database)) {
                    return store.write(draft, grant, () -> guardian.current(epoch)).id;
                }
            });
    }

    public boolean editNote(String id, long version, String input, long epoch)
            throws ToolException, GeneralSecurityException, IOException {
        return changeNote(null, id, version, noteText(input), epoch);
    }

    public boolean editProjectNote(String project, String id, long version, String input, long epoch)
            throws ToolException, GeneralSecurityException, IOException {
        return changeNote(projectDatabase(project), id, version, noteText(input), epoch);
    }

    public boolean forgetProjectNote(String project, String id, long version, long epoch)
            throws ToolException, GeneralSecurityException, IOException {
        return changeNote(projectDatabase(project), id, version, null, epoch);
    }

    private boolean changeNote(String database, String id, long version, String text, long epoch)
            throws ToolException, GeneralSecurityException, IOException {
        boolean deleting = text == null;
        Map<String, Object> arguments = new LinkedHashMap<>();
        arguments.put("id", id);
        arguments.put("version", version);
        if (database != null) arguments.put("project_store", database);
        if (!deleting) arguments.put("text", text);
        return guardian.memory(deleting ? "memory.forget" : "memory.edit", deleting ? ActionCategory.DELETE : ActionCategory.WRITE_MEMORY,
            arguments, epoch, true, grant -> {
                if (!indexed(database)) return false;
                try (MemoryStore store = open(database)) {
                    PrivacyLabel label = database == null ? PrivacyLabel.PRIVATE : PrivacyLabel.NEVER_LEAVES;
                    return store.changePrivateNote(id, version, text, label, () -> guardian.current(epoch));
                }
            });
    }

    public void forget(String id, long epoch) throws ToolException, GeneralSecurityException, IOException {
        guardian.memory("memory.forget", ActionCategory.DELETE, Collections.singletonMap("id", id),
            epoch, true, grant -> {
                try (MemoryStore store = open()) { return store.forget(id); }
            });
    }

    public NoteReview reviewDuplicates(long epoch, boolean scheduled, BooleanSupplier active)
            throws ToolException, GeneralSecurityException, IOException {
        return guardian.memory("memory.review_duplicates", ActionCategory.READ_MEMORY, Collections.singletonMap("view", "duplicates"),
            epoch, !scheduled, scheduled ? Request.Origin.PROACTIVE : Request.Origin.UI, grant -> {
                try (MemoryStore store = open()) {
                    return store.reviewDuplicates(() -> active.getAsBoolean() && guardian.current(epoch));
                }
            });
    }

    public boolean forgetDuplicate(String keep, String duplicate, long epoch, BooleanSupplier active)
            throws ToolException, GeneralSecurityException, IOException {
        return guardian.memory("memory.forget_duplicate", ActionCategory.DELETE, Schema.map("keep", keep, "duplicate", duplicate),
            epoch, true, grant -> {
                try (MemoryStore store = open()) {
                    return store.forgetDuplicate(keep, duplicate, () -> active.getAsBoolean() && guardian.current(epoch));
                }
            });
    }

    public void saveBackup(Uri uri, byte[] key, long epoch) throws ToolException, GeneralSecurityException, IOException {
        if (!PhonePrivacy.isLocalDocument(uri)) throw new IOException("Choose a folder stored on this phone.");
        guardian.memory("memory.backup", ActionCategory.READ_MEMORY, Collections.singletonMap("file", uri.toString()),
            epoch, true, grant -> {
                try (MemoryStore store = open()) {
                    byte[] sealed = store.sealPortableMemory(key, () -> guardian.current(epoch));
                    try {
                        if (!guardian.current(epoch)) throw new ToolException("STOPPED", "Stopped");
                        try (OutputStream output = context.getContentResolver().openOutputStream(uri, "wt")) {
                            if (output == null) throw new IOException("Android could not open the backup file for writing.");
                            for (int offset = 0; offset < sealed.length; offset += 65536) {
                                if (!guardian.current(epoch)) throw new ToolException("STOPPED", "Stopped");
                                output.write(sealed, offset, Math.min(65536, sealed.length - offset));
                            }
                        }
                    } finally { Arrays.fill(sealed, (byte)0); }
                    return null;
                }
            });
    }

    public MergeReport restoreBackup(Uri uri, byte[] key, long epoch)
            throws ToolException, GeneralSecurityException, IOException {
        if (!PhonePrivacy.isLocalDocument(uri)) throw new IOException("Choose a backup stored on this phone.");
        Map<String, Object> file = Collections.singletonMap("file", uri.toString());
        return guardian.memory("memory.restore.read", ActionCategory.READ_FILES, file, epoch, true,
            read -> guardian.memory("memory.restore.merge", ActionCategory.WRITE_MEMORY, file, epoch, true,
                write -> guardian.memory("memory.restore.deletions", ActionCategory.DELETE, file, epoch, true,
                    deletion -> {
                        try (InputStream source = context.getContentResolver().openInputStream(uri); MemoryStore store = open()) {
                            if (source == null) throw new IOException("Android could not open the backup file.");
                            return store.restorePortableMemory(source, key, () -> guardian.current(epoch));
                        }
                    })));
    }

    public MemoryContext promptContext(String question, long epoch) throws ToolException, GeneralSecurityException, IOException {
        return promptContext(null, question, epoch);
    }

    public MemoryContext projectPromptContext(String project, String question, long epoch)
            throws ToolException, GeneralSecurityException, IOException {
        return promptContext(projectDatabase(project), question, epoch);
    }

    private MemoryContext promptContext(String database, String question, long epoch)
            throws ToolException, GeneralSecurityException, IOException {
        if (!indexed(database)) return MemoryContext.assemble(Collections.emptyList(), PROMPT_LIMIT);
        return guardian.memory("memory.search", ActionCategory.READ_MEMORY, scoped(database, "question", question),
            epoch, false, grant -> {
                try (MemoryStore store = open(database)) { return MemoryPrompt.build(store, question, PROMPT_LIMIT); }
            });
    }

    public List<MemoryItem> answerSources(List<String> references, long epoch)
            throws ToolException, GeneralSecurityException, IOException {
        return answerSources(null, references, epoch);
    }

    public List<MemoryItem> projectAnswerSources(String project, List<String> references, long epoch)
            throws ToolException, GeneralSecurityException, IOException {
        return answerSources(projectDatabase(project), references, epoch);
    }

    private List<MemoryItem> answerSources(String database, List<String> references, long epoch)
            throws ToolException, GeneralSecurityException, IOException {
        if (references.isEmpty() || references.size() > 32 || !indexed(database)) return Collections.emptyList();
        List<String> expected = new ArrayList<>(references);
        return guardian.memory("memory.answer_sources", ActionCategory.READ_MEMORY, scoped(database, "references", expected),
            epoch, true, grant -> {
                List<MemoryItem> found = new ArrayList<>();
                try (MemoryStore store = open(database)) {
                    for (String reference : expected) {
                        if (!guardian.current(epoch)) throw new ToolException("STOPPED", "Stopped");
                        String id = MemoryContext.referenceId(reference);
                        if (id.isEmpty()) continue;
                        MemoryItem item = store.get(id);
                        if (item != null && !item.pending && reference.equals(MemoryContext.reference(item))) found.add(item);
                    }
                }
                return found;
            });
    }

    public List<SourceRef> documents(long epoch) throws ToolException, GeneralSecurityException, IOException {
        return documents(null, epoch);
    }

    public List<SourceRef> projectDocuments(String project, long epoch)
            throws ToolException, GeneralSecurityException, IOException {
        return documents(projectDatabase(project), epoch);
    }

    private List<SourceRef> documents(String database, long epoch) throws ToolException, GeneralSecurityException, IOException {
        return guardian.memory("documents.list", ActionCategory.READ_MEMORY, scoped(database, "view", "documents"),
            epoch, false, grant -> {
                if (!indexed(database)) return Collections.emptyList();
                try (MemoryStore store = open(database)) { return store.documentSources(); }
            });
    }

    public String rememberDocument(Uri uri, long epoch) throws ToolException, GeneralSecurityException, IOException {
        return rememberDocument(null, uri, epoch);
    }

    public String rememberProjectDocument(String project, Uri uri, long epoch)
            throws ToolException, GeneralSecurityException, IOException {
        return rememberDocument(projectDatabase(project), uri, epoch);
    }

    private String rememberDocument(String database, Uri uri, long epoch)
            throws ToolException, GeneralSecurityException, IOException {
        if (!PhonePrivacy.isLocalDocument(uri)) throw new IOException("Choose a document stored on this phone.");
        Map<String, Object> arguments = Schema.map("uri", uri.toString(), "privacy", PrivacyLabel.NEVER_LEAVES.name());
        if (database != null) arguments = Schema.map("uri", uri.toString(), "privacy", PrivacyLabel.NEVER_LEAVES.name(), "project_store", database);
        return guardian.memory("documents.remember", ActionCategory.WRITE_MEMORY,
            arguments, epoch, true,
            write -> guardian.memory("documents.read", ActionCategory.READ_FILES,
                scoped(database, "uri", uri.toString()), epoch, true, read -> {
                    try (MemoryStore store = open(database)) {
                        return new DocumentIndex(context, store).addSource(uri, null, write, PrivacyLabel.NEVER_LEAVES,
                            () -> guardian.current(epoch));
                    }
                }));
    }

    public void forgetDocument(String id, long epoch) throws ToolException, GeneralSecurityException, IOException {
        forgetDocument(null, id, epoch);
    }

    public void forgetProjectDocument(String project, String id, long epoch)
            throws ToolException, GeneralSecurityException, IOException {
        forgetDocument(projectDatabase(project), id, epoch);
    }

    private void forgetDocument(String database, String id, long epoch)
            throws ToolException, GeneralSecurityException, IOException {
        if (id == null || !id.startsWith("doc:")) throw new IOException("Choose a document to forget.");
        guardian.memory("documents.forget", ActionCategory.DELETE, scoped(database, "source", id),
            epoch, true, grant -> {
                if (!indexed(database)) return null;
                try (MemoryStore store = open(database)) { return store.forgetSource(id, () -> guardian.current(epoch)); }
            });
    }

    public void forgetProjectMemory(String project, long epoch) throws ToolException, GeneralSecurityException, IOException {
        String database = projectDatabase(project);
        if (!indexed(database)) return;
        guardian.memory("memory.forget_project", ActionCategory.DELETE, scoped(database, "view", "project_memory"),
            epoch, true, grant -> {
                if (!guardian.current(epoch)) throw new ToolException("STOPPED", "Stopped");
                if (!context.deleteDatabase(database)) throw new IOException("Could not remove the project memory.");
                return null;
            });
    }

    private boolean indexed(String database) {
        return database == null || context.getDatabasePath(database).isFile();
    }

    private static String projectDatabase(String project) throws IOException {
        try {
            if (project != null && UUID.fromString(project).toString().equals(project))
                return "echo-project-docs-" + project + ".db";
        } catch (IllegalArgumentException invalid) { /* Reject malformed project identifiers. */ }
        throw new IOException("Choose a valid project.");
    }

    private static Map<String, Object> scoped(String database, String key, Object value) {
        return database == null ? Collections.singletonMap(key, value) : Schema.map(key, value, "project_store", database);
    }

    public void saveSpeechCorrection(String recognised, String corrected, long epoch)
            throws ToolException, GeneralSecurityException, IOException {
        if (recognised.isEmpty() || corrected.isEmpty() || recognised.equals(corrected)
                || recognised.length() > 1_600 || corrected.length() > 1_600)
            throw new ToolException(ToolException.INVALID_INPUT, "A speech example needs two different short transcripts.");
        if (!eligibleSpeechText(recognised) || !eligibleSpeechText(corrected))
            throw new ToolException(ToolException.INVALID_INPUT, "This correction may contain a credential.");
        guardian.memory("speech.save_example", ActionCategory.WRITE_MEMORY,
            Schema.map("recognised", recognised, "corrected", corrected), epoch, true, grant -> {
                try (SpeechExamples examples = speechExamples()) {
                    if (!guardian.current(epoch)) throw new ToolException("STOPPED", "Stopped");
                    examples.add(recognised, corrected);
                    return null;
                }
            });
    }

    public List<SpeechExamples.Entry> speechEntries(int offset, long epoch)
            throws ToolException, GeneralSecurityException, IOException {
        return guardian.memory("speech.list_examples", ActionCategory.READ_MEMORY,
            Collections.singletonMap("offset", offset), epoch, true, grant -> {
                try (SpeechExamples examples = speechExamples()) { return examples.entries(offset); }
            });
    }

    public SpeechExamples.Pair readSpeechExample(String id, long epoch)
            throws ToolException, GeneralSecurityException, IOException {
        return guardian.memory("speech.review_example", ActionCategory.READ_MEMORY,
            Collections.singletonMap("id", id), epoch, true, grant -> {
                try (SpeechExamples examples = speechExamples()) { return examples.read(id); }
            });
    }

    public String approvedSpeechCorrection(String recognised, long epoch, BooleanSupplier active)
            throws ToolException, GeneralSecurityException, IOException {
        if (recognised.isEmpty() || recognised.length() > 1_600 || !eligibleSpeechText(recognised)) return null;
        return guardian.memory("speech.suggest_correction", ActionCategory.READ_MEMORY,
            Collections.singletonMap("scope", "approved_speech_corrections"), epoch, false, grant -> {
                try (SpeechExamples examples = speechExamples()) {
                    String corrected = examples.approvedCorrection(recognised, () -> guardian.current(epoch) && active.getAsBoolean());
                    return corrected != null && !recognised.equals(corrected) && eligibleSpeechText(corrected) ? corrected : null;
                }
            });
    }

    public boolean changeSpeechApproval(String id, boolean approved, long epoch, BooleanSupplier active)
            throws ToolException, GeneralSecurityException, IOException {
        return guardian.memory("speech.approve_example", ActionCategory.WRITE_MEMORY,
            Schema.map("id", id, "approved", approved), epoch, true, grant -> {
                // Revocation stays available when memory reads are blocked.
                if (!approved) return setSpeechApproval(id, false, epoch, active);
                return guardian.memory("speech.screen_example", ActionCategory.READ_MEMORY,
                    Collections.singletonMap("id", id), epoch, true, read -> setSpeechApproval(id, true, epoch, active));
            });
    }

    private boolean setSpeechApproval(String id, boolean approved, long epoch, BooleanSupplier active)
            throws ToolException, GeneralSecurityException, IOException {
        try (SpeechExamples examples = speechExamples()) {
            if (!guardian.current(epoch) || !active.getAsBoolean()) throw new ToolException("STOPPED", "Stopped");
            if (approved) {
                SpeechExamples.Pair pair = examples.read(id);
                if (pair == null || !eligibleSpeechExample(pair)) return false;
            }
            return examples.setApproved(id, approved, () -> guardian.current(epoch) && active.getAsBoolean());
        }
    }

    public boolean deleteSpeechExample(String id, long epoch, BooleanSupplier active)
            throws ToolException, GeneralSecurityException, IOException {
        return guardian.memory("speech.delete_example", ActionCategory.DELETE,
            Collections.singletonMap("id", id), epoch, true, grant -> {
                try (SpeechExamples examples = speechExamples()) {
                    return examples.delete(id, () -> guardian.current(epoch) && active.getAsBoolean());
                }
            });
    }

    public static boolean eligibleSpeechExample(SpeechExamples.Pair pair) {
        return eligibleSpeechText(pair.recognised) && eligibleSpeechText(pair.corrected);
    }

    private static boolean eligibleSpeechText(String value) {
        if (SecretDetector.textLooksSecret(value) || SPOKEN_CREDENTIAL.matcher(value).find()) return false;
        Matcher tokens = FINANCIAL_TOKEN.matcher(value);
        while (tokens.find()) if (SecretDetector.textLooksSecret(tokens.group())) return false;
        return true;
    }

    public void clearSpeechExamples(long epoch, BooleanSupplier active) throws ToolException, GeneralSecurityException, IOException {
        guardian.memory("speech.clear_examples", ActionCategory.DELETE,
            Collections.singletonMap("scope", "speech_examples"), epoch, true, grant -> {
                try (SpeechExamples examples = speechExamples()) {
                    return examples.clear(() -> guardian.current(epoch) && active.getAsBoolean());
                }
            });
    }

    private SpeechExamples speechExamples() throws GeneralSecurityException, IOException {
        return new SpeechExamples(context, MemoryKeys.load(context));
    }

    private MemoryStore open() throws GeneralSecurityException, IOException {
        return open(null);
    }

    private MemoryStore open(String database) throws GeneralSecurityException, IOException {
        return new MemoryStore(context, database == null ? MemoryStore.DATABASE : database, MemoryKeys.load(context));
    }
}
