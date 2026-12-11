package org.aevora.pocket;

import android.content.ClipData;
import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.MediaStore;
import android.provider.OpenableColumns;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.util.UUID;
import java.util.regex.Pattern;

/** One private output file per explicit capture. Other cache files are outside this provider. */
public final class CameraOutput extends ContentProvider {
    private static final String AUTHORITY = "org.aevora.pocket.camera-output";
    private static final String DIRECTORY = "camera-capture";
    private static final Pattern NAME = Pattern.compile("[a-f0-9]{32}\\.jpg");
    private static final int URI_FLAGS = Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION;
    static final long MAX_CAPTURE_BYTES = 40L * 1024 * 1024;

    static Uri create(Context context) throws IOException {
        File directory = new File(context.getCacheDir(), DIRECTORY);
        if (!directory.isDirectory() && !directory.mkdirs()) throw new IOException("Camera folder unavailable");
        String name = UUID.randomUUID().toString().replace("-", "") + ".jpg";
        if (!new File(directory, name).createNewFile()) throw new IOException("Camera output unavailable");
        return new Uri.Builder().scheme("content").authority(AUTHORITY).appendPath(name).build();
    }

    static Intent captureIntent(Uri output) {
        Intent capture = new Intent(MediaStore.ACTION_IMAGE_CAPTURE).putExtra(MediaStore.EXTRA_OUTPUT, output).addFlags(URI_FLAGS);
        capture.setClipData(ClipData.newRawUri("Camera output", output));
        return capture;
    }

    private static File existing(Context context, Uri uri) throws FileNotFoundException {
        if (uri == null || !"content".equals(uri.getScheme()) || !AUTHORITY.equals(uri.getAuthority())
                || uri.getPathSegments().size() != 1 || uri.getEncodedQuery() != null || uri.getEncodedFragment() != null)
            throw new FileNotFoundException("Invalid camera output");
        String name = uri.getLastPathSegment();
        if (!NAME.matcher(name).matches() || !("/" + name).equals(uri.getEncodedPath()))
            throw new FileNotFoundException("Invalid camera output");
        File file = new File(new File(context.getCacheDir(), DIRECTORY), name);
        if (!file.isFile()) throw new FileNotFoundException("Camera output does not exist");
        return file;
    }

    static boolean hasCapture(Context context, Uri uri) throws IOException {
        long size = existing(context, uri).length();
        if (size > MAX_CAPTURE_BYTES) throw new IOException("The camera photo is too large to attach.");
        return size > 0;
    }

    static void revoke(Context context, Uri output) { context.revokeUriPermission(output, URI_FLAGS); }

    static void discard(Context context, Uri output) {
        revoke(context, output);
        try { existing(context, output).delete(); }
        catch (FileNotFoundException absent) { /* Already discarded. */ }
    }

    static void discardStale(Context context, Uri active) {
        File folder = new File(context.getCacheDir(), DIRECTORY);
        long cutoff = System.currentTimeMillis() - 24L * 60 * 60 * 1000;
        File[] stale = folder.listFiles(file -> NAME.matcher(file.getName()).matches() && file.lastModified() < cutoff);
        if (stale == null) return;
        for (File file : stale) {
            Uri output = new Uri.Builder().scheme("content").authority(AUTHORITY).appendPath(file.getName()).build();
            if (!output.equals(active)) discard(context, output);
        }
    }

    @Override public boolean onCreate() { return true; }
    @Override public String getType(Uri uri) { return "image/jpeg"; }
    @Override public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        return ParcelFileDescriptor.open(existing(getContext(), uri), ParcelFileDescriptor.parseMode(mode));
    }
    @Override public Cursor query(Uri uri, String[] projection, String selection, String[] args, String sort) {
        File file;
        try { file = existing(getContext(), uri); }
        catch (FileNotFoundException badUri) { return null; }
        String[] columns = projection == null ? new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE} : projection;
        MatrixCursor cursor = new MatrixCursor(columns, 1);
        Object[] values = new Object[columns.length];
        for (int index = 0; index < columns.length; index++) {
            if (OpenableColumns.DISPLAY_NAME.equals(columns[index])) values[index] = "Camera photo.jpg";
            if (OpenableColumns.SIZE.equals(columns[index])) values[index] = file.length();
        }
        cursor.addRow(values);
        return cursor;
    }
    @Override public Uri insert(Uri uri, ContentValues values) { throw new UnsupportedOperationException(); }
    @Override public int delete(Uri uri, String selection, String[] args) { throw new UnsupportedOperationException(); }
    @Override public int update(Uri uri, ContentValues values, String selection, String[] args) { throw new UnsupportedOperationException(); }
}
