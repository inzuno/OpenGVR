package org.opengvr.bino;

import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.media.ExifInterface;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** Enregistrement des photos annotées dans la galerie (dossier DCIM/BinoclAR) et relecture. */
final class PhotoStore {
    private static final String FOLDER = "DCIM/BinoclAR";
    /** Dossier des photos prises quand l'appli s'appelait BinoAR. */
    private static final String OLD_FOLDER = "DCIM/BinoAR";

    private PhotoStore() {
    }

    static boolean supported() {
        return Build.VERSION.SDK_INT >= 29;
    }

    /** Ajoute position, direction et informations du paysage, puis enregistre. Hors du thread d'affichage. */
    static Uri save(Context c, byte[] jpeg, PhotoData d) throws IOException {
        return insert(c, tagged(c, jpeg, d, null), "BINO_");
    }

    /**
     * La photo avec sa position et sa direction, sans toucher à l'image.
     * @param from photo dont reprendre la date et l'appareil (jpeg est alors une image redessinée, noms compris) ;
     *             null pour ajouter les informations du paysage à la photo elle-même
     */
    static byte[] tagged(Context c, byte[] jpeg, PhotoData d, byte[] from) throws IOException {
        File tmp = File.createTempFile("photo", ".jpg", c.getCacheDir());
        try {
            try (FileOutputStream o = new FileOutputStream(tmp)) {
                o.write(jpeg);
            }
            exif(tmp, d);
            if (from != null) {
                origin(tmp, from);
            }
            byte[] t;
            try (InputStream in = new java.io.FileInputStream(tmp)) {
                t = readAll(in);
            }
            return from != null ? t : d.write(t);
        } finally {
            tmp.delete();
        }
    }

    /** Données EXIF standard : reconnues par les galeries et les cartes de photos. */
    private static void exif(File f, PhotoData d) throws IOException {
        if (d.lat != d.lat) {
            return;
        }
        ExifInterface e = new ExifInterface(f.getPath());
        e.setAttribute(ExifInterface.TAG_GPS_LATITUDE, dms(d.lat));
        e.setAttribute(ExifInterface.TAG_GPS_LATITUDE_REF, d.lat < 0 ? "S" : "N");
        e.setAttribute(ExifInterface.TAG_GPS_LONGITUDE, dms(d.lon));
        e.setAttribute(ExifInterface.TAG_GPS_LONGITUDE_REF, d.lon < 0 ? "W" : "E");
        e.setAttribute(ExifInterface.TAG_GPS_ALTITUDE, Math.round(Math.abs(d.eye) * 10) + "/10");
        e.setAttribute(ExifInterface.TAG_GPS_ALTITUDE_REF, d.eye < 0 ? "1" : "0");
        float[] v = Align.mulT(d.view, new float[]{0, 0, -1});
        double az = (Math.toDegrees(Math.atan2(v[0], -v[2])) + 360) % 360;
        e.setAttribute(ExifInterface.TAG_GPS_IMG_DIRECTION, Math.round(az * 100) + "/100");
        e.setAttribute(ExifInterface.TAG_GPS_IMG_DIRECTION_REF, "T");
        e.saveAttributes();
    }

    private static void origin(File f, byte[] from) throws IOException {
        ExifInterface a = new ExifInterface(new java.io.ByteArrayInputStream(from)), b = new ExifInterface(f.getPath());
        for (String k : new String[]{ExifInterface.TAG_DATETIME, ExifInterface.TAG_DATETIME_ORIGINAL, "OffsetTimeOriginal",
                ExifInterface.TAG_MAKE, ExifInterface.TAG_MODEL, ExifInterface.TAG_FOCAL_LENGTH, ExifInterface.TAG_EXPOSURE_TIME}) {
            if (a.getAttribute(k) != null) {
                b.setAttribute(k, a.getAttribute(k));
            }
        }
        b.saveAttributes();
    }

    private static String dms(double v) {
        v = Math.abs(v);
        int deg = (int) v, min = (int) ((v - deg) * 60);
        return deg + "/1," + min + "/1," + Math.round((v - deg - min / 60.0) * 3600 * 1000) + "/1000";
    }

    /** Met une photo à la corbeille d'Android (30 jours), ou l'efface avant Android 11. @return vrai si récupérable */
    static boolean trash(Context c, Uri u) {
        if (Build.VERSION.SDK_INT >= 30) {
            ContentValues v = new ContentValues();
            v.put(MediaStore.MediaColumns.IS_TRASHED, 1);
            if (c.getContentResolver().update(u, v, null, null) == 0) {
                throw new IllegalStateException("photo introuvable");
            }
            return true;
        }
        if (c.getContentResolver().delete(u, null, null) == 0) {
            throw new IllegalStateException("photo introuvable");
        }
        return false;
    }

    static void restore(Context c, Uri u) {
        if (Build.VERSION.SDK_INT >= 30) {
            ContentValues v = new ContentValues();
            v.put(MediaStore.MediaColumns.IS_TRASHED, 0);
            android.os.Bundle b = new android.os.Bundle();
            b.putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_INCLUDE);
            c.getContentResolver().update(u, v, b);
        }
    }

    static Uri insert(Context c, byte[] jpeg, String prefix) throws IOException {
        ContentResolver r = c.getContentResolver();
        ContentValues v = new ContentValues();
        v.put(MediaStore.Images.Media.DISPLAY_NAME, prefix + new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.ROOT).format(new Date()) + ".jpg");
        v.put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg");
        v.put(MediaStore.Images.Media.RELATIVE_PATH, FOLDER);
        v.put(MediaStore.Images.Media.IS_PENDING, 1);
        Uri u = r.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v);
        if (u == null) {
            throw new IOException("galerie indisponible");
        }
        try {
            overwrite(c, u, jpeg);
            v.clear();
            v.put(MediaStore.Images.Media.IS_PENDING, 0);
            r.update(u, v, null, null);
            return u;
        } catch (IOException | RuntimeException e) {
            r.delete(u, null, null);   // seulement l'entrée vide que l'on vient de créer
            throw e;
        }
    }

    static void overwrite(Context c, Uri u, byte[] jpeg) throws IOException {
        try (OutputStream o = c.getContentResolver().openOutputStream(u, "rwt")) {
            if (o == null) {
                throw new IOException("écriture impossible");
            }
            o.write(jpeg);
        }
    }

    /** Photos prises par cette appli, de la plus récente à la plus ancienne. */
    static List<Uri> list(Context c) {
        List<Uri> l = new ArrayList<>();
        try (Cursor q = c.getContentResolver().query(MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                new String[]{MediaStore.Images.Media._ID}, "(" + MediaStore.Images.Media.RELATIVE_PATH + " LIKE ? OR "
                        + MediaStore.Images.Media.RELATIVE_PATH + " LIKE ?) AND "
                        + MediaStore.Images.Media.DISPLAY_NAME + " LIKE 'BINO%'",
                new String[]{FOLDER + "%", OLD_FOLDER + "%"}, MediaStore.Images.Media.DATE_ADDED + " DESC")) {
            while (q != null && q.moveToNext()) {
                l.add(ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, q.getLong(0)));
            }
        }
        return l;
    }

    static byte[] read(Context c, Uri u) throws IOException {
        try (InputStream in = c.getContentResolver().openInputStream(u)) {
            if (in == null) {
                throw new IOException("photo introuvable");
            }
            return readAll(in);
        }
    }

    private static byte[] readAll(InputStream in) throws IOException {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        byte[] b = new byte[65536];
        int n;
        while ((n = in.read(b)) > 0) {
            o.write(b, 0, n);
        }
        return o.toByteArray();
    }
}
