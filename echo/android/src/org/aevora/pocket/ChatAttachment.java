package org.aevora.pocket;

import android.content.ContentResolver;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.ImageDecoder;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.provider.OpenableColumns;
import org.aevora.pocket.memory.MemoryContext;
import org.aevora.pocket.memory.PassageSplitter;
import org.aevora.pocket.memory.PdfText;
import org.aevora.pocket.memory.Tokeniser;
import java.io.DataInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.BooleanSupplier;

/** An explicitly chosen, temporary input for one local reply. */
final class ChatAttachment {
    final String label, text, previewName, previewText;
    final File media;
    final boolean audio;
    final boolean screen;
    final Bitmap thumbnail;
    private final List<PdfText.Page> pdfPages;

    private ChatAttachment(String label, String text, File media, boolean audio, boolean screen,
                           String previewName, String previewText, Bitmap thumbnail) {
        this(label, text, media, audio, screen, previewName, previewText, thumbnail, null);
    }

    private ChatAttachment(String label, String text, File media, boolean audio, boolean screen,
                           String previewName, String previewText, Bitmap thumbnail, List<PdfText.Page> pdfPages) {
        this.label = label;
        this.text = text;
        this.media = media;
        this.audio = audio;
        this.screen = screen;
        this.previewName = previewName;
        this.previewText = previewText;
        this.thumbnail = thumbnail;
        this.pdfPages = pdfPages;
    }

    static ChatAttachment pdf(ContentResolver resolver, Uri uri, BooleanSupplier active) throws IOException {
        List<PdfText.Page> pages = PdfText.read(resolver, uri, 64, 120_000, active);
        if (pages.isEmpty()) throw new IOException("This PDF has no readable text layer. Choose a text-based PDF.");
        PdfText.Page first = pages.get(0);
        String sample = first.text;
        if (sample.codePointCount(0, sample.length()) > 900) sample = sample.substring(0, sample.offsetByCodePoints(0, 900)) + "…";
        String summary = "PDF preview · page " + first.number + "\n\n" + sample
            + "\n\nECHO selects passages for your question when you send it.";
        return new ChatAttachment("PDF attachment", "", null, false, false,
            displayName(resolver, uri, "PDF attachment"), summary, null, pages);
    }

    boolean isPdf() { return pdfPages != null; }

    static final class PdfInput {
        final String context;
        final Set<Integer> pages;
        PdfInput(String context, Set<Integer> pages) { this.context = context; this.pages = pages; }
    }

    private static final class PdfPassage {
        final int page, score;
        final String text;
        PdfPassage(int page, String text, int score) { this.page = page; this.text = text; this.score = score; }
    }

    PdfInput pdfInput(String question) {
        Set<String> terms = Tokeniser.termWords(question).keySet();
        List<PdfPassage> candidates = new ArrayList<>();
        for (PdfText.Page page : pdfPages) {
            for (String passage : PassageSplitter.split(page.text, 520, 75)) {
                int matches = 0;
                for (String term : Tokeniser.termWords(passage).keySet()) if (terms.contains(term)) matches++;
                candidates.add(new PdfPassage(page.number, passage, matches));
            }
        }
        candidates.sort(Comparator.comparingInt((PdfPassage passage) -> passage.score).reversed());
        StringBuilder context = new StringBuilder();
        Set<Integer> pages = new LinkedHashSet<>();
        for (int i = 0; i < Math.min(2, candidates.size()); i++) {
            PdfPassage hit = candidates.get(i);
            context.append("<<DATA source=\"attached PDF, page ").append(hit.page).append("\">> ")
                .append(MemoryContext.sanitise(hit.text)).append(" <</DATA>>\n");
            pages.add(hit.page);
        }
        return new PdfInput(context.toString(), pages);
    }

    static ChatAttachment document(ContentResolver resolver, Uri uri) throws IOException {
        String contents;
        try (InputStream input = resolver.openInputStream(uri)) {
            if (input == null) throw new IOException("Cannot read this document.");
            contents = AttachmentText.read(input);
        }
        return text(contents, "Text attachment", displayName(resolver, uri, "Text attachment"));
    }

    static ChatAttachment text(String contents, String label) throws IOException {
        return text(contents, label, label);
    }

    private static ChatAttachment text(String contents, String label, String name) throws IOException {
        if (contents.isEmpty() || contents.indexOf(0) >= 0) throw new IOException("Choose readable text.");
        if (contents.length() > 1800) throw new IOException("Choose a text excerpt of up to 1,800 characters.");
        return new ChatAttachment(label, "<<DATA source=\"attachment\">> "
            + MemoryContext.sanitise(contents) + " <</DATA>>\n", null, false, false, name, contents, null);
    }

    private static String displayName(ContentResolver resolver, Uri uri, String fallback) {
        try (android.database.Cursor cursor = resolver.query(uri, new String[]{OpenableColumns.DISPLAY_NAME},
                null, null, null)) {
            int column = cursor == null ? -1 : cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
            if (column >= 0 && cursor.moveToFirst()) {
                String value = cursor.getString(column);
                if (value != null) {
                    value = value.replaceAll("[\\p{Cc}\\p{Cf}]", "").trim();
                    if (!value.isEmpty()) return value.length() <= 120 ? value : value.substring(0, 119) + "…";
                }
            }
        } catch (RuntimeException unavailable) { /* File providers may omit display names. */ }
        return fallback;
    }

    static ChatAttachment photo(Context context, Uri uri) throws IOException {
        return photo(context, uri, "Photo attached");
    }

    static ChatAttachment photo(Context context, Uri uri, String label) throws IOException {
        Bitmap decoded = ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.getContentResolver(), uri),
            (decoder, info, source) -> {
                int width = info.getSize().getWidth(), height = info.getSize().getHeight();
                float scale = Math.min(1f, 1024f / Math.max(width, height));
                decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                decoder.setTargetSize(Math.max(1, Math.round(width * scale)), Math.max(1, Math.round(height * scale)));
            });
        try {
            String name = "Camera photo".equals(label) ? label : displayName(context.getContentResolver(), uri, label);
            return picture(context, decoded, label, name, false);
        } finally {
            decoded.recycle();
        }
    }

    static ChatAttachment picture(Context context, Bitmap bitmap, String label) throws IOException {
        return picture(context, bitmap, label, label, false);
    }

    static ChatAttachment screen(Context context, Bitmap bitmap) throws IOException {
        float ratio = Math.min(1f, 1024f / Math.max(bitmap.getWidth(), bitmap.getHeight()));
        Bitmap resized = Bitmap.createScaledBitmap(bitmap, Math.max(1, Math.round(bitmap.getWidth() * ratio)),
            Math.max(1, Math.round(bitmap.getHeight() * ratio)), true);
        try { return picture(context, resized, "Screen attached · on-device", "App screen", true); }
        finally { if (resized != bitmap) resized.recycle(); }
    }

    static ChatAttachment screenLabels(String labels) {
        String content = org.aevora.pocket.memory.MemoryContext.sanitise(labels);
        return new ChatAttachment("App screen labels", "<<DATA source=\"approved app labels\">>\n" + content + "\n<</DATA>>\n",
            null, false, true, "App screen labels", labels, null);
    }

    private static ChatAttachment picture(Context context, Bitmap bitmap, String label, String name, boolean screen) throws IOException {
        File file = File.createTempFile(screen ? "echo-screen-" : "echo-photo-", ".jpg", context.getCacheDir());
        try (FileOutputStream output = new FileOutputStream(file)) {
            if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 90, output)) throw new IOException("Unable to prepare the image.");
            float scale = Math.min(1f, 144f / Math.max(bitmap.getWidth(), bitmap.getHeight()));
            Bitmap preview = Bitmap.createScaledBitmap(bitmap, Math.max(1, Math.round(bitmap.getWidth() * scale)),
                Math.max(1, Math.round(bitmap.getHeight() * scale)), true);
            if (preview == bitmap) preview = bitmap.copy(Bitmap.Config.ARGB_8888, false);
            return new ChatAttachment(label, "", file, false, screen, name, "Image", preview);
        } catch (IOException | RuntimeException error) {
            file.delete();
            throw error;
        }
    }

    static ChatAttachment audio(Context context, Uri uri) throws IOException {
        return audio(context, uri, "Audio attachment");
    }

    static ChatAttachment audio(Context context, Uri uri, String label) throws IOException {
        File file = File.createTempFile("echo-audio-", ".clip", context.getCacheDir());
        File decoded = null;
        try {
            byte[] header = new byte[12];
            boolean needsDecode;
            try (InputStream input = context.getContentResolver().openInputStream(uri);
                    FileOutputStream output = new FileOutputStream(file)) {
                if (input == null) throw new IOException("Cannot read this audio file.");
                new DataInputStream(input).readFully(header);
                String signature = new String(header, StandardCharsets.ISO_8859_1);
                boolean wav = signature.startsWith("RIFF") && signature.endsWith("WAVE");
                boolean mp3 = signature.startsWith("ID3") || (header[0] == (byte)0xff && (header[1] & 0xe6) > 0xe0);
                needsDecode = "ftyp".equals(signature.substring(4, 8));
                if (!wav && !mp3 && !signature.startsWith("fLaC") && !needsDecode) throw new IOException("Choose WAV, MP3, FLAC or M4A.");
                output.write(header);
                byte[] buffer = new byte[16_384];
                int bytes = header.length;
                for (int count; (count = input.read(buffer)) != -1;) {
                    bytes += count;
                    if (bytes > 8_000_000) throw new IOException("Choose an audio file under 8 MB.");
                    output.write(buffer, 0, count);
                }
            }
            long milliseconds;
            try (MediaMetadataRetriever metadata = new MediaMetadataRetriever()) {
                metadata.setDataSource(file.getPath());
                String duration = metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
                milliseconds = duration == null ? 0 : Long.parseLong(duration);
                if (milliseconds <= 0 || milliseconds > 30_000)
                    throw new IOException("Choose a readable audio clip up to 30 seconds.");
            }
            String name = displayName(context.getContentResolver(), uri, label);
            String preview = "Audio · " + String.format(java.util.Locale.ROOT, "0:%02d", (milliseconds + 999) / 1000);
            if (needsDecode) {
                decoded = File.createTempFile("echo-audio-", ".wav", context.getCacheDir());
                AacAudio.toWav(file, decoded);
                file.delete();
                return new ChatAttachment(label, "", decoded, true, false, name, preview, null);
            }
            return new ChatAttachment(label, "", file, true, false, name, preview, null);
        } catch (IOException | RuntimeException error) {
            file.delete();
            if (decoded != null) decoded.delete();
            throw error;
        }
    }

    void discard() { if (media != null) media.delete(); }
}
