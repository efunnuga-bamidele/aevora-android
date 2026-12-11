package org.aevora.pocket.memory;

import android.content.ContentResolver;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.ext.SdkExtensions;
import android.provider.OpenableColumns;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.function.BooleanSupplier;

/**
 * Indexes documents the person shares into SEMANTIC memory, one item per passage. Each passage is
 * OBSERVED, at least PRIVATE, tainted with its source id and points back to "passage N".
 */
public final class DocumentIndex {
    public static final long MAX_BYTES = 5L * 1024 * 1024;
    public static final int EXCERPT_CHARS = 240;
    static final String PDF = "application/pdf";

    private final ContentResolver resolver;
    private final MemoryStore store;
    private final Ulid ids = new Ulid();

    public DocumentIndex(Context context, MemoryStore store) {
        if (store == null) throw new IllegalArgumentException("A memory store is required");
        this.resolver = context.getContentResolver();
        this.store = store;
    }

    /**
     * Reads, splits and remembers the document; returns its new source id. Plain text and Markdown
     * are always accepted; PDFs only where the system can extract their text.
     *
     * @throws IllegalArgumentException with a message for the person when the file is refused
     * @throws SecurityException when {@code grant} is missing
     */
    public String addSource(Uri uri, String title, Object grant) throws IOException {
        return addSource(uri, title, grant, PrivacyLabel.PRIVATE, () -> true);
    }

    public String addSource(Uri uri, String title, Object grant, PrivacyLabel label, BooleanSupplier active) throws IOException {
        if (grant == null) throw new SecurityException("A Guardian grant is required to write memory");
        MemoryStore.requireActive(active);
        String name = title == null ? displayName(uri) : title.trim();
        String type = typeOf(uri, name);
        String text = PDF.equals(type) ? readPdf(uri, active) : readText(uri, active);
        MemoryStore.requireActive(active);
        List<String> passages = PassageSplitter.split(text.trim());
        if (passages.isEmpty()) throw new IllegalArgumentException("That document has no text to remember.");
        String sourceId = "doc:" + ids.next();
        name = name.replaceAll("[\\p{Cc}\\p{Cf}]", " ").trim();
        if (name.isEmpty()) name = "Document";
        if (name.codePointCount(0, name.length()) > 120) name = name.substring(0, name.offsetByCodePoints(0, 119)) + "…";
        List<MemoryDraft> drafts = new ArrayList<>();
        for (int i = 0; i < passages.size(); i++) {
            String passage = passages.get(i);
            String excerpt = passage.length() <= EXCERPT_CHARS ? passage : passage.substring(0, EXCERPT_CHARS);
            SourceRef source = new SourceRef(sourceId, SourceKind.FILE, name, "passage " + (i + 1), excerpt);
            drafts.add(new MemoryDraft(MemoryKind.SEMANTIC, passage, PrivacyLabel.max(label, PrivacyLabel.PRIVATE),
                Collections.singleton(sourceId), null, null, source, MemoryOrigin.OBSERVED, null));
        }
        store.writeAll(drafts, grant, active);
        return sourceId;
    }

    /** Forgets every passage that came from {@code sourceId}. */
    public ForgetReport removeSource(String sourceId) { return store.forgetSource(sourceId); }

    /** True when {@code PdfRenderer.Page.getTextContents()} is present on this device. */
    public static boolean canReadPdfText() {
        return Build.VERSION.SDK_INT >= 35 || SdkExtensions.getExtensionVersion(Build.VERSION_CODES.S) >= 13;
    }

    private String displayName(Uri uri) {
        try (Cursor row = resolver.query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (row != null && row.moveToFirst() && !row.isNull(0)) return row.getString(0).trim();
        } catch (IllegalArgumentException | UnsupportedOperationException ignored) {
            // Some local providers do not report a display name.
        }
        return "";
    }

    private String typeOf(Uri uri, String title) {
        String type = resolver.getType(uri);
        if (type == null || "application/octet-stream".equals(type)) {
            type = fileType(title);
            if (type.isEmpty()) type = fileType(String.valueOf(uri.getLastPathSegment()));
        }
        type = type.toLowerCase(Locale.ROOT);
        int parameters = type.indexOf(';');
        if (parameters >= 0) type = type.substring(0, parameters).trim();
        if (type.equals("text/plain") || type.equals("text/markdown") || type.equals("text/x-markdown")) return type;
        if (type.equals(PDF)) {
            if (canReadPdfText()) return PDF;
            throw new IllegalArgumentException("This phone can't read the text in PDFs yet. "
                + "Please share it as a plain text or Markdown file instead.");
        }
        throw new IllegalArgumentException("Only plain text, Markdown and PDF files can be added to memory.");
    }

    private static String fileType(String title) {
        String name = title.toLowerCase(Locale.ROOT);
        if (name.endsWith(".txt")) return "text/plain";
        if (name.endsWith(".md") || name.endsWith(".markdown")) return "text/markdown";
        return name.endsWith(".pdf") ? PDF : "";
    }

    private String readText(Uri uri, BooleanSupplier active) throws IOException {
        try (InputStream in = resolver.openInputStream(uri)) {
            if (in == null) throw new IOException("That file couldn't be opened.");
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            for (int n; (n = in.read(buffer)) > 0; ) {
                MemoryStore.requireActive(active);
                bytes.write(buffer, 0, n);
                if (bytes.size() > MAX_BYTES) throw tooLarge();
            }
            String text = new String(bytes.toByteArray(), StandardCharsets.UTF_8);
            return text.startsWith("﻿") ? text.substring(1) : text;
        }
    }

    private String readPdf(Uri uri, BooleanSupplier active) throws IOException {
        StringBuilder text = new StringBuilder();
        for (PdfText.Page page : PdfText.read(resolver, uri, Integer.MAX_VALUE, (int)MAX_BYTES, active))
            text.append(page.text).append("\n\n");
        return text.toString();
    }

    private static IllegalArgumentException tooLarge() {
        return new IllegalArgumentException("That file is larger than 5 MB, which is the most memory can take.");
    }
}
