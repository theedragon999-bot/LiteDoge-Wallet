package info.litedoge.wallet.terminal;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.UriMatcher;
import android.database.Cursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;

/**
 * Read-only content provider for the bundled terminal APK. The installer receives a temporary
 * read grant for this exact URI; no other wallet file is exposed.
 */
public final class TerminalApkProvider extends ContentProvider {

    public static final String AUTHORITY = "info.litedoge.wallet.terminalapk";
    private static final String APK_NAME = "LiteDogeTerminal.apk";
    private static final UriMatcher MATCHER = new UriMatcher(UriMatcher.NO_MATCH);

    static {
        MATCHER.addURI(AUTHORITY, APK_NAME, 1);
    }

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        if (MATCHER.match(uri) != 1 || !"r".equals(mode)) {
            throw new FileNotFoundException("Only the bundled terminal APK can be read.");
        }
        File directory = new File(getContext().getCacheDir(), "terminal-install");
        File apk = new File(directory, APK_NAME);
        try {
            String root = directory.getCanonicalPath() + File.separator;
            if (!apk.getCanonicalPath().startsWith(root) || !apk.isFile()) {
                throw new FileNotFoundException("Terminal component is not prepared.");
            }
        } catch (IOException e) {
            throw new FileNotFoundException("Terminal component path is invalid.");
        }
        return ParcelFileDescriptor.open(apk, ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override
    public String getType(Uri uri) {
        return MATCHER.match(uri) == 1 ? "application/vnd.android.package-archive" : null;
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
