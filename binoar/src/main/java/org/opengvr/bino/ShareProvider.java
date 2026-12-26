package org.opengvr.bino;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;

/**
 * Prête une photo à une autre appli comme un fichier quelconque. Passer par la galerie ne convient pas : Android y
 * efface la position pour l'appli qui reçoit, et les messageries y reconnaissent une image, qu'elles recompressent.
 */
public class ShareProvider extends ContentProvider {
    static final String TYPE = "application/octet-stream";

    private static File dir(Context c) {
        return new File(c.getCacheDir(), "partage");
    }

    static Uri put(Context c, String name, byte[] data) throws IOException {
        File d = dir(c);
        d.mkdirs();
        File[] old = d.listFiles();
        for (File f : old == null ? new File[0] : old) {
            if (System.currentTimeMillis() - f.lastModified() > 24 * 3600_000L) {
                f.delete();   // l'envoi est fini depuis longtemps
            }
        }
        try (FileOutputStream o = new FileOutputStream(new File(d, name))) {
            o.write(data);
        }
        return new Uri.Builder().scheme("content").authority(c.getPackageName() + ".partage").appendPath(name).build();
    }

    private File file(Uri u) throws FileNotFoundException {
        String n = u.getLastPathSegment();
        File f = n == null || !n.matches("[A-Za-z0-9_]+\\.jpg") ? null : new File(dir(getContext()), n);
        if (f == null || !f.isFile()) {
            throw new FileNotFoundException();
        }
        return f;
    }

    @Override
    public ParcelFileDescriptor openFile(Uri u, String mode) throws FileNotFoundException {
        if (!"r".equals(mode)) {
            throw new FileNotFoundException("lecture seule");
        }
        return ParcelFileDescriptor.open(file(u), ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override
    public Cursor query(Uri u, String[] columns, String where, String[] args, String order) {
        String[] want = columns != null ? columns : new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE};
        MatrixCursor c = new MatrixCursor(want);
        try {
            File f = file(u);
            Object[] row = new Object[want.length];
            for (int i = 0; i < want.length; i++) {
                row[i] = want[i].equals(OpenableColumns.DISPLAY_NAME) ? f.getName() : want[i].equals(OpenableColumns.SIZE) ? (Object) f.length() : null;
            }
            c.addRow(row);
        } catch (FileNotFoundException ignored) {
            // liste vide
        }
        return c;
    }

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public String getType(Uri u) {
        return TYPE;
    }

    @Override
    public Uri insert(Uri u, ContentValues v) {
        return null;
    }

    @Override
    public int delete(Uri u, String where, String[] args) {
        return 0;
    }

    @Override
    public int update(Uri u, ContentValues v, String where, String[] args) {
        return 0;
    }
}
