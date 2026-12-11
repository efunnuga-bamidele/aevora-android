package org.aevora.pocket.memory;

import android.content.ContentResolver;
import android.graphics.pdf.PdfRenderer;
import android.graphics.pdf.content.PdfPageTextContent;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;

/** Bounded extraction from a seekable PDF with a text layer. */
public final class PdfText {
    private PdfText() {}

    public static final class Page {
        public final int number;
        public final String text;
        Page(int number, String text) { this.number = number; this.text = text; }
    }

    public static List<Page> read(ContentResolver resolver, Uri uri, int maxPages, int maxChars,
                                  BooleanSupplier active) throws IOException {
        if (!DocumentIndex.canReadPdfText()) throw new IOException("This version of Android cannot read PDF text.");
        MemoryStore.requireActive(active);
        try (ParcelFileDescriptor file = resolver.openFileDescriptor(uri, "r")) {
            if (file == null) throw new IOException("Could not open the PDF.");
            long size = file.getStatSize();
            if (size < 0) throw new IOException("Could not check the PDF size.");
            if (size > DocumentIndex.MAX_BYTES) throw new IOException("Choose a PDF up to 5 MB.");
            List<Page> pages = new ArrayList<>();
            int remaining = maxChars;
            try (PdfRenderer pdf = new PdfRenderer(file)) {
                if (pdf.getPageCount() > maxPages) throw new IOException("Choose a PDF with up to " + maxPages + " pages.");
                for (int i = 0; i < pdf.getPageCount(); i++) {
                    MemoryStore.requireActive(active);
                    StringBuilder text = new StringBuilder();
                    try (PdfRenderer.Page page = pdf.openPage(i)) {
                        for (PdfPageTextContent content : page.getTextContents()) {
                            String part = content.getText();
                            if (part.length() > remaining) throw new IOException("The PDF contains too much text.");
                            text.append(part);
                            remaining -= part.length();
                        }
                    }
                    String readable = text.toString().trim();
                    if (!readable.isEmpty()) pages.add(new Page(i + 1, readable));
                }
            } catch (SecurityException locked) {
                throw new IOException("Choose a PDF that opens without a password.");
            }
            return pages;
        }
    }
}
