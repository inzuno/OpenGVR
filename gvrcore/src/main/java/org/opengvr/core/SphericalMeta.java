package org.opengvr.core;

import android.content.Context;
import android.net.Uri;
import android.os.ParcelFileDescriptor;

import java.io.FileInputStream;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.util.HashMap;
import java.util.Map;

/**
 * Métadonnées « sphériques » des photos et vidéos 360° :
 * vidéos MP4 : bloc XML Google Spherical V1 (GSpherical, ProjectionType equirectangular, écrit
 * par la Gear 360 notamment) ou boîtes Spherical V2 (sv3d, st3d) dans « moov » ;
 * photos JPEG : XMP Photo Sphere (GPano:ProjectionType = equirectangular).
 * Seule la boîte « moov » est lue (on saute les données vidéo) : rapide même sur de gros fichiers.
 */
public final class SphericalMeta {
    public static final int STEREO_NONE = 0, STEREO_TB = 1, STEREO_SBS = 2;

    public static class Result {
        /** Marqué 360° (projection équirectangulaire). */
        public boolean spherical;
        /** Marqué 180° (demi-sphère : zone recadrée sur la moitié de la largeur). */
        public boolean half;
        public int stereo = STEREO_NONE;
    }

    private static final Map<String, Result> cache = new HashMap<>();
    private static final Result NONE = new Result();

    private SphericalMeta() {
    }

    /** Lit (une fois, puis en cache) les métadonnées ; jamais null. Peut prendre quelques ms. */
    public static Result read(Context context, Uri uri, boolean video) {
        String key = uri.toString();
        synchronized (cache) {
            Result r = cache.get(key);
            if (r != null) {
                return r;
            }
        }
        Result r;
        try (ParcelFileDescriptor pfd = context.getContentResolver().openFileDescriptor(uri, "r");
             FileInputStream in = new FileInputStream(pfd.getFileDescriptor())) {
            byte[] data = video ? readMoov(in.getChannel()) : readHead(in.getChannel(), 512 * 1024);
            r = parse(data);
        } catch (Exception e) {
            r = NONE;
        }
        synchronized (cache) {
            cache.put(key, r);
        }
        return r;
    }

    /** Parcourt les boîtes MP4 de premier niveau et renvoie le contenu de « moov ». */
    private static byte[] readMoov(FileChannel ch) throws Exception {
        long pos = 0, size = ch.size();
        ByteBuffer h = ByteBuffer.allocate(16);
        for (int n = 0; n < 64 && pos + 8 <= size; n++) {
            h.clear();
            h.limit(16);
            ch.read(h, pos);
            h.flip();
            if (h.remaining() < 8) {
                break;
            }
            long len = h.getInt() & 0xFFFFFFFFL;
            byte[] t = new byte[4];
            h.get(t);
            String type = new String(t, "US-ASCII");
            int header = 8;
            if (len == 1 && h.remaining() >= 8) {
                len = h.getLong();
                header = 16;
            } else if (len == 0) {
                len = size - pos;
            }
            if (len < header) {
                break;
            }
            if (type.equals("moov")) {
                int toRead = (int) Math.min(len - header, 16L * 1024 * 1024);
                ByteBuffer b = ByteBuffer.allocate(toRead);
                ch.read(b, pos + header);
                return b.array();
            }
            pos += len;
        }
        return new byte[0];
    }

    private static byte[] readHead(FileChannel ch, int max) throws Exception {
        ByteBuffer b = ByteBuffer.allocate((int) Math.min(max, ch.size()));
        ch.read(b, 0);
        return b.array();
    }

    private static Result parse(byte[] d) {
        Result r = new Result();
        if (indexOf(d, "sv3d") >= 0 || indexOf(d, "GSpherical") >= 0 || indexOf(d, "equirectangular") >= 0) {
            r.spherical = true;
        }
        // Stéréo : XML Spherical V1 (StereoMode) ou boîte st3d (V2 : 1 = haut/bas, 2 = côte à côte)
        if (indexOf(d, "top-bottom") >= 0) {
            r.stereo = STEREO_TB;
        } else if (indexOf(d, "left-right") >= 0) {
            r.stereo = STEREO_SBS;
        } else {
            int i = indexOf(d, "st3d");
            if (i >= 0 && i + 8 < d.length) {
                int mode = d[i + 8] & 0xFF;
                r.stereo = mode == 1 ? STEREO_TB : mode == 2 ? STEREO_SBS : STEREO_NONE;
            }
        }
        // Demi-sphère (VR180) : image recadrée sur la moitié de la largeur totale
        int full = xmlInt(d, "FullPanoWidthPixels"), crop = xmlInt(d, "CroppedAreaImageWidthPixels");
        if (r.spherical && full > 0 && crop > 0 && crop * 2 <= full + 4) {
            r.half = true;
        }
        return r;
    }

    /** Valeur entière d'une balise ou d'un attribut XMP (« Nom>123< » ou « Nom="123" »). */
    private static int xmlInt(byte[] d, String name) {
        int i = indexOf(d, name);
        if (i < 0) {
            return -1;
        }
        int p = i + name.length();
        while (p < d.length && (d[p] == '>' || d[p] == '=' || d[p] == '"' || d[p] == ' ')) {
            p++;
        }
        int v = 0, digits = 0;
        while (p < d.length && d[p] >= '0' && d[p] <= '9' && digits < 9) {
            v = v * 10 + (d[p] - '0');
            p++;
            digits++;
        }
        return digits > 0 ? v : -1;
    }

    private static int indexOf(byte[] d, String s) {
        byte[] p = s.getBytes();
        outer:
        for (int i = 0; i + p.length <= d.length; i++) {
            for (int j = 0; j < p.length; j++) {
                if (d[i + j] != p[j]) {
                    continue outer;
                }
            }
            return i;
        }
        return -1;
    }
}
