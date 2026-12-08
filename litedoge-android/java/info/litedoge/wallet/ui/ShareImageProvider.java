package info.litedoge.wallet.ui;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.util.regex.Pattern;

/**
 * Read-only provider for the PNGs drawn by {@link ShareCard}. The receiving app gets one temporary
 * read grant for the exact card URI; no other wallet file is exposed.
 */
public final class ShareImageProvider extends ContentProvider {

    public static final String AUTHORITY = "info.litedoge.wallet.share";
    private static final Pattern NAME = Pattern.compile("[a-z0-9_-]+\\.png");

    public static Uri uriFor(String name) {
        return Uri.parse("content://" + AUTHORITY + "/" + name);
    }

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        String name = uri.getLastPathSegment();
        if (!"r".equals(mode) || name == null || !NAME.matcher(name).matches()) {
            throw new FileNotFoundException("Only generated share cards can be read.");
        }
        File directory = new File(getContext().getCacheDir(), "share");
        File file = new File(directory, name);
        try {
            String root = directory.getCanonicalPath() + File.separator;
            if (!file.getCanonicalPath().startsWith(root) || !file.isFile()) {
                throw new FileNotFoundException("The share card is not ready.");
            }
        } catch (IOException e) {
            throw new FileNotFoundException("The share card path is invalid.");
        }
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override
    public String getType(Uri uri) {
        String name = uri.getLastPathSegment();
        return name != null && NAME.matcher(name).matches() ? "image/png" : null;
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection,
                        String[] selectionArgs, String sortOrder) {
        return null;
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        throw new UnsupportedOperationException("Read-only provider.");
    }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) {
        throw new UnsupportedOperationException("Read-only provider.");
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) {
        throw new UnsupportedOperationException("Read-only provider.");
    }
}
