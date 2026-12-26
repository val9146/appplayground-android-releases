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
 * PB-336 v2.6.10: read-only share provider for the exported Health Report PDF
 * (androidx FileProvider is not available). Serves only files named
 * Health-Report-YYYY-MM-DD.pdf from the app cache "shared" folder, as
 * application/pdf, with their real display name and size so the share sheet and
 * the receiving app (Gmail, Drive, Messages...) show "Health-Report-....pdf".
 * Declared non-exported with grantUriPermissions: only the app we share with
 * (via FLAG_GRANT_READ_URI_PERMISSION) can read it. The Downloads copy saved
 * through MediaStore is separate and stays where the user expects it.
 */
public final class ShareFileProvider extends ContentProvider {
    public static final String AUTHORITY = "space.appplayground.app.shareprovider";
    public static final String DIR = "shared";
    public static final String MIME = "application/pdf";

    /** Only Health-Report-YYYY-MM-DD.pdf (or Health-Report.pdf) names are served. */
    public static boolean validName(String name) {
        return name != null && name.matches("^Health-Report(-\\d{4}-\\d{2}-\\d{2})?\\.pdf$");
    }

    public static Uri contentUri(String name) {
        return Uri.parse("content://" + AUTHORITY + "/" + DIR + "/" + name);
    }

    public static File file(android.content.Context ctx, String name) {
        File dir = new File(ctx.getCacheDir(), DIR);
        if (!dir.exists()) dir.mkdirs();
        return new File(dir, name);
    }

    @Override
    public boolean onCreate() {
        return true;
    }

    private File resolve(Uri uri) throws FileNotFoundException {
        if (uri == null || !AUTHORITY.equals(uri.getAuthority())) throw new FileNotFoundException("Unknown URI");
        java.util.List<String> seg = uri.getPathSegments();
        if (seg.size() != 2 || !DIR.equals(seg.get(0)) || !validName(seg.get(1))) throw new FileNotFoundException("Unknown file");
        File f = file(getContext(), seg.get(1));
        if (!f.isFile()) throw new FileNotFoundException("Not exported yet");
        return f;
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        if (mode != null && !"r".equals(mode)) throw new SecurityException("Read-only provider");
        return ParcelFileDescriptor.open(resolve(uri), ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override
    public String getType(Uri uri) {
        return MIME;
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
            if (OpenableColumns.DISPLAY_NAME.equals(cols[i])) row[i] = f.getName();
            else if (OpenableColumns.SIZE.equals(cols[i])) row[i] = f.length();
            else if ("mime_type".equals(cols[i])) row[i] = MIME;
        }
        c.addRow(row);
        return c;
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        throw new UnsupportedOperationException("Read-only provider");
    }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) {
        throw new UnsupportedOperationException("Read-only provider");
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) {
        throw new UnsupportedOperationException("Read-only provider");
    }
}
