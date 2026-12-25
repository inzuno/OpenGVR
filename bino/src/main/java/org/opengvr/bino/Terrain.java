package org.opengvr.bino;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * Relief autour d'un point : tuiles d'altitude « terrarium » (données ouvertes, monde entier), fines tout
 * près et plus grossières au loin. Gardées sur le téléphone : une zone déjà vue marche sans réseau.
 */
public class Terrain {
    static final String AGENT = "OpenGVR-Bino";
    private static final String BASE = "https://s3.amazonaws.com/elevation-tiles-prod/terrarium/";
    private static final int[] ZOOM = {13, 11, 9};
    private static final double[] RADIUS = {10e3, 42e3, 260e3};
    private static final short MISSING = Short.MIN_VALUE;

    public interface Progress {
        void at(int done, int total);
    }

    /** Une mosaïque carrée de tuiles d'un même niveau, altitudes en quarts de mètre. */
    private static final class Level {
        int z, x0, y0, n, size;
        double scale;
        short[] h;

        boolean same(Level o) {
            return o != null && z == o.z && x0 == o.x0 && y0 == o.y0 && n == o.n;
        }

        float get(double mx, double my) {
            double px = mx * scale - x0 * 256.0 - 0.5, py = my * scale - y0 * 256.0 - 0.5;
            int x = (int) px, y = (int) py;
            if (px < 0 || py < 0 || x >= size - 1 || y >= size - 1) {
                return Float.NaN;
            }
            int i = y * size + x;
            short a = h[i], b = h[i + 1], c = h[i + size], d = h[i + size + 1];
            if (a == MISSING || b == MISSING || c == MISSING || d == MISSING) {
                return Float.NaN;
            }
            float fx = (float) (px - x), fy = (float) (py - y);
            float t = a + (b - a) * fx, u = c + (d - c) * fx;
            return (t + (u - t) * fy) * 0.25f + 4000;
        }
    }

    private final Level[] levels = new Level[ZOOM.length];
    /** Tuiles qu'il n'a pas été possible d'obtenir (pas de réseau). */
    public int missing;

    /** Altitude (m, négative sous la mer) à la distance donnée du point de vue ; NaN si inconnue. */
    public float raw(double mx, double my, double dist) {
        for (int i = 0; i < levels.length; i++) {
            if (dist < RADIUS[i]) {
                float v = levels[i].get(mx, my);
                if (v == v) {
                    return v;
                }
            }
        }
        return Float.NaN;
    }

    /** Altitude du sol ou de la mer, 0 si inconnue. */
    public float height(double lat, double lon, double dist) {
        float v = raw(Geo.mercX(lon), Geo.mercY(lat), dist);
        return v > 0 ? v : 0;
    }

    private static Level window(int i, double lat, double lon) {
        Level l = new Level();
        l.z = ZOOM[i];
        int count = 1 << l.z;
        l.scale = count * 256.0;
        double tile = 2 * Math.PI * Geo.R * Math.cos(Math.toRadians(lat)) / count;
        double cx = Geo.mercX(lon) * count, cy = Geo.mercY(lat) * count, r = RADIUS[i] / tile;
        l.x0 = (int) Math.floor(cx - r);
        l.y0 = (int) Math.floor(cy - r);
        l.n = (int) Math.ceil(2 * r) + 1;
        l.size = l.n * 256;
        return l;
    }

    private static File file(File dir, int z, int x, int y) {
        return new File(dir, "relief/" + z + "/" + x + "_" + y + ".png");
    }

    /**
     * Charge (et télécharge au besoin) le relief autour d'un point.
     * @param old   relief précédent : ses mosaïques encore valables sont reprises, ou null
     * @param store faux pour seulement télécharger, sans rien garder en mémoire
     */
    public static Terrain load(File dir, double lat, double lon, Terrain old, boolean store, Progress progress) {
        Terrain t = new Terrain();
        List<int[]> jobs = new ArrayList<>();
        for (int i = 0; i < ZOOM.length; i++) {
            Level l = window(i, lat, lon);
            if (store && old != null && old.missing == 0 && l.same(old.levels[i])) {
                t.levels[i] = old.levels[i];
                continue;
            }
            if (store) {
                l.h = new short[l.size * l.size];
                Arrays.fill(l.h, MISSING);
            }
            t.levels[i] = l;
            for (int y = 0; y < l.n; y++) {
                for (int x = 0; x < l.n; x++) {
                    jobs.add(new int[]{i, x, y});
                }
            }
        }
        AtomicInteger done = new AtomicInteger(), lost = new AtomicInteger();
        ExecutorService pool = Executors.newFixedThreadPool(8);
        for (int[] j : jobs) {
            pool.execute(() -> {
                Level l = t.levels[j[0]];
                try {
                    if (!tile(dir, l, j[1], j[2], store)) {
                        lost.incrementAndGet();
                    } else if (j[0] == 0) {
                        refine(dir, l, j[1], j[2], store);
                    }
                } catch (Throwable e) {
                    lost.incrementAndGet();
                }
                progress.at(done.incrementAndGet(), jobs.size());
            });
        }
        pool.shutdown();
        try {
            pool.awaitTermination(10, TimeUnit.MINUTES);
        } catch (InterruptedException e) {
            pool.shutdownNow();
        }
        t.missing = lost.get();
        return t;
    }

    private static boolean tile(File dir, Level l, int tx, int ty, boolean store) throws IOException {
        int count = 1 << l.z, x = Math.floorMod(l.x0 + tx, count), y = l.y0 + ty;
        if (y < 0 || y >= count) {
            return true;
        }
        File f = file(dir, l.z, x, y);
        if (!f.exists()) {
            byte[] data = get(BASE + l.z + "/" + x + "/" + y + ".png");
            if (data == null) {
                return false;
            }
            write(f, data);
        }
        if (!store) {
            return true;
        }
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inScaled = false;
        Bitmap b = BitmapFactory.decodeFile(f.getPath(), o);
        if (b == null || b.getWidth() != 256 || b.getHeight() != 256) {
            f.delete();   // fichier abîmé : retéléchargé la prochaine fois
            return false;
        }
        int[] px = new int[256 * 256];
        b.getPixels(px, 0, 256, 0, 0, 256, 256);
        b.recycle();
        for (int r = 0; r < 256; r++) {
            int out = (ty * 256 + r) * l.size + tx * 256;
            for (int c = 0; c < 256; c++) {
                int p = px[r * 256 + c];
                float h = ((p >> 16) & 255) * 256 + ((p >> 8) & 255) + (p & 255) / 256f - 32768;
                l.h[out + c] = pack(h);
            }
        }
        return true;
    }

    private static short pack(float h) {
        return (short) Math.round((Math.max(-100, h) - 4000) * 4);
    }

    // --- Relief de l'IGN (France), plus juste que les données mondiales : sommets à quelques mètres près ---

    private static final String IGN = "https://data.geopf.fr/wms-r/wms?SERVICE=WMS&VERSION=1.3.0&REQUEST=GetMap"
            + "&LAYERS=ELEVATION.ELEVATIONGRIDCOVERAGE.HIGHRES&STYLES=normal&CRS=EPSG:3857&WIDTH=256&HEIGHT=256"
            + "&FORMAT=image/x-bil;bits=32&BBOX=";

    private static boolean france(int z, int x, int y) {
        double n = 1 << z, lon = x / n * 360 - 180, lat = Math.toDegrees(Math.atan(Math.sinh(Math.PI * (1 - 2 * y / n))));
        return lat > 41.2 && lat < 51.3 && lon > -5.3 && lon < 9.7;
    }

    /** Remplace le relief mondial d'une tuile par celui de l'IGN là où il existe. */
    private static void refine(File dir, Level l, int tx, int ty, boolean store) throws IOException {
        int x = l.x0 + tx, y = l.y0 + ty;
        if (!france(l.z, x, y)) {
            return;
        }
        File f = new File(dir, "relief/ign/" + x + "_" + y + ".gz");
        if (!f.exists()) {
            double w = 2 * Math.PI * 6378137, side = w / (1 << l.z), left = -w / 2 + x * side, top = w / 2 - y * side;
            byte[] d = get(IGN + left + "," + (top - side) + "," + (left + side) + "," + top);
            if (d == null || d.length != 256 * 256 * 4) {
                return;   // service indisponible : on garde le relief mondial, nouvel essai la prochaine fois
            }
            ByteBuffer in = ByteBuffer.wrap(d).order(ByteOrder.LITTLE_ENDIAN);
            ByteBuffer out = ByteBuffer.allocate(256 * 256 * 2);
            for (int i = 0; i < 256 * 256; i++) {
                float h = in.getFloat();
                out.putShort(h > -500 && h < 9000 ? pack(h) : MISSING);
            }
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            try (GZIPOutputStream z = new GZIPOutputStream(o)) {
                z.write(out.array());
            }
            write(f, o.toByteArray());
        }
        if (!store) {
            return;
        }
        byte[] d;
        try (InputStream in = new GZIPInputStream(new FileInputStream(f))) {
            d = all(in);
        }
        if (d.length != 256 * 256 * 2) {
            f.delete();
            return;
        }
        ByteBuffer b = ByteBuffer.wrap(d);
        for (int r = 0; r < 256; r++) {
            int out = (ty * 256 + r) * l.size + tx * 256;
            for (int c = 0; c < 256; c++) {
                short h = b.getShort();
                // Zéro exact : la mer ou l'absence de données, le relief mondial sait les distinguer
                if (h != MISSING && h != pack(0)) {
                    l.h[out + c] = h;
                }
            }
        }
    }

    static void write(File f, byte[] data) throws IOException {
        f.getParentFile().mkdirs();
        File tmp = File.createTempFile("bino", null, f.getParentFile());
        try (FileOutputStream out = new FileOutputStream(tmp)) {
            out.write(data);
        }
        if (!tmp.renameTo(f)) {
            tmp.delete();
            throw new IOException("écriture impossible");
        }
    }

    static byte[] get(String url) {
        for (int attempt = 0; attempt < 2; attempt++) {
            HttpURLConnection c = null;
            try {
                c = (HttpURLConnection) new URL(url).openConnection();
                c.setRequestProperty("User-Agent", AGENT);
                c.setConnectTimeout(8000);
                c.setReadTimeout(15000);
                if (c.getResponseCode() != 200) {
                    return null;
                }
                return all(c.getInputStream());
            } catch (IOException ignored) {
            } finally {
                if (c != null) {
                    c.disconnect();
                }
            }
        }
        return null;
    }

    private static byte[] all(InputStream in) throws IOException {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        byte[] b = new byte[16384];
        int n;
        while ((n = in.read(b)) > 0) {
            o.write(b, 0, n);
        }
        return o.toByteArray();
    }
}
