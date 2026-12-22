package space.appplayground.app;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;

import java.io.File;
import java.io.FileNotFoundException;

/**
 * Minimal FileProvider-equivalent (androidx is not available). Serves exactly
 * one file — the downloaded update APK in the app cache "updates" folder — as
 * application/vnd.android.package-archive. Declared non-exported with
 * grantUriPermissions so only the installer we launch can read it.
 */
public final class ApkFileProvider extends ContentProvider {
    public static final String AUTHORITY = "space.appplayground.app.apkprovider";
    public static final String DIR = "updates";
    public static final String FILE_NAME = "AppPlayground-update.apk";

    public static Uri contentUri() {
        return Uri.parse("content://" + AUTHORITY + "/" + DIR + "/" + FILE_NAME);
    }

    public static File apkFile(android.content.Context ctx) {
        File dir = new File(ctx.getCacheDir(), DIR);
        if (!dir.exists()) dir.mkdirs();
        return new File(dir, FILE_NAME);
    }

    @Override
    public boolean onCreate() {
        return true;
    }

    private File resolve(Uri uri) throws FileNotFoundException {
        if (uri == null || !AUTHORITY.equals(uri.getAuthority())) throw new FileNotFoundException("Unknown URI");
        String path = uri.getPath();
        if (!("/" + DIR + "/" + FILE_NAME).equals(path)) throw new FileNotFoundException("Unknown file");
        File f = apkFile(getContext());
        if (!f.isFile()) throw new FileNotFoundException("Update not downloaded");
        return f;
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        if (mode != null && !"r".equals(mode)) throw new SecurityException("Read-only provider");
        return ParcelFileDescriptor.open(resolve(uri), ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override
    public String getType(Uri uri) {
        return UpdateChecker.APK_MIME;
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] selectionArgs, String sortOrder) {
        File f;
        try {
            f = resolve(uri);
        } catch (FileNotFoundException e) {
            return null;
        }
        String[] cols = projection != null ? projection : new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE};
        MatrixCursor c = new MatrixCursor(cols, 1);
        Object[] row = new Object[cols.length];
        for (int i = 0; i < cols.length; i++) {
            if (OpenableColumns.DISPLAY_NAME.equals(cols[i])) row[i] = FILE_NAME;
            else if (OpenableColumns.SIZE.equals(cols[i])) row[i] = f.length();
        }
        c.addRow(row);
        return c;
    }

    @Override public Uri insert(Uri uri, ContentValues values) { throw new UnsupportedOperationException("Read-only"); }
    @Override public int delete(Uri uri, String selection, String[] selectionArgs) { return 0; }
    @Override public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) { return 0; }
}
