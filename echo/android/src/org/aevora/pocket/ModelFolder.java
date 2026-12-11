package org.aevora.pocket;

import android.content.ContentResolver;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.provider.DocumentsContract.Document;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;

final class ModelFolder {
    static final class Entry {
        final ChatModel model;
        final MediaProjector projector;
        final String name;
        final Uri uri;

        Entry(ChatModel model, MediaProjector projector, String name, Uri uri) {
            this.model = model;
            this.projector = projector;
            this.name = name;
            this.uri = uri;
        }
    }

    static List<Entry> scan(ContentResolver resolver, Uri tree) throws IOException {
        ArrayDeque<String> pending = new ArrayDeque<>();
        HashSet<String> seen = new HashSet<>();
        ArrayList<Entry> results = new ArrayList<>();
        pending.add(DocumentsContract.getTreeDocumentId(tree));
        String[] columns = {Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME,
            Document.COLUMN_MIME_TYPE, Document.COLUMN_SIZE};
        while (!pending.isEmpty()) {
            if (Thread.currentThread().isInterrupted()) throw new IOException("Folder scan cancelled");
            String directory = pending.removeFirst();
            if (!seen.add(directory)) continue;
            Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, directory);
            try (Cursor rows = resolver.query(children, columns, null, null, null)) {
                if (rows == null) throw new IOException("The model folder is unavailable");
                while (rows.moveToNext()) {
                    String id = rows.getString(0);
                    if (Document.MIME_TYPE_DIR.equals(rows.getString(2))) {
                        pending.add(id);
                        continue;
                    }
                    String name = rows.getString(1);
                    if (name == null) continue;
                    long length = rows.isNull(3) ? -1 : rows.getLong(3);
                    for (MediaProjector projector : MediaProjector.values()) {
                        if (DownloadAsset.fitsFolderEntry(name, length, projector.bytes, projector.sha256)) {
                            results.add(new Entry(null, projector, name,
                                DocumentsContract.buildDocumentUriUsingTree(tree, id)));
                        }
                    }
                    for (ChatModel model : ChatModel.values()) {
                        if (DownloadAsset.fitsFolderEntry(name, length, model.bytes, model.sha256)) {
                            results.add(new Entry(model, null, name,
                                DocumentsContract.buildDocumentUriUsingTree(tree, id)));
                            break;
                        }
                    }
                }
            }
        }
        return results;
    }
}
