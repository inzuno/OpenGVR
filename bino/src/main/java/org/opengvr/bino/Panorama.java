package org.opengvr.bino;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Le paysage calculé depuis un point : lignes de crête visibles, relief en 3D et position apparente des
 * lieux (visibles ou cachés). On lance un rayon tous les 0,1° et on avance jusqu'à 255 km, en tenant compte
 * de la courbure de la Terre et de la réfraction de l'air.
 */
public class Panorama {
    static final int RAYS = 3600, GROUP = 5, SECTORS = 24, PER_SECTOR = RAYS / 2 / SECTORS;
    static final double MAX = 255e3;
    /** Rien n'est caché par les 100 premiers mètres : l'erreur du GPS et du relief y dépasse les bosses du terrain. */
    private static final double START = 100;
    /** Distances des échantillons d'un rayon. */
    static final double[] D;
    static final int ROWS;
    /** Rayon de la sphère où sont posés traits et étiquettes. */
    static final float SPHERE = 60;

    static {
        double[] t = new double[4000];
        int n = 0;
        for (double d = START; d < MAX; d += Math.max(15, d * 0.004)) {
            t[n++] = d;
        }
        n -= n % GROUP;
        D = Arrays.copyOf(t, n);
        ROWS = n / GROUP + 1;   // + la rangée sous les pieds
    }

    public final double lat, lon;
    /** Altitude du sol et de l'œil (m). */
    public final float ground, eye;
    final Terrain terrain;
    /** Pente (tangente) de l'horizon pour chaque rayon. */
    final float[] skyline = new float[RAYS];
    /** Pente maximale du relief depuis l'œil jusqu'à la fin de chaque groupe d'échantillons, par rayon. */
    private final float[] horizon = new float[RAYS * (ROWS - 1)];
    /** Traits en rubans (6 sommets par segment) : début, distance (km), fin, côté, bout. */
    FloatBuffer skyLines, crestLines;
    /** Les mêmes segments, bruts : rayon, hauteur au début et à la fin (degrés), distance (km), 1 si horizon. */
    float[] segments;
    /** Relief : par secteur, x, y, z puis couleur (4 octets). */
    final ByteBuffer[] mesh = new ByteBuffer[SECTORS];
    public volatile List<Place> places = new ArrayList<>();

    private static final class Crest {
        float slope, d;
        boolean last;
    }

    public Panorama(Terrain terrain, double lat, double lon, float eyeHeight) {
        this.terrain = terrain;
        this.lat = lat;
        this.lon = lon;
        // Sol le plus haut à moins de 25 m, pour la même raison
        float g = terrain.height(lat, lon, 0);
        for (int i = 0; i < 16; i++) {
            double a = Math.PI * i / 8, m = i % 2 == 0 ? 25 : 12;
            g = Math.max(g, terrain.height(lat + Math.toDegrees(m * Math.cos(a) / Geo.R),
                    lon + Math.toDegrees(m * Math.sin(a) / Geo.R / Math.cos(Math.toRadians(lat))), 0));
        }
        ground = g;
        eye = ground + eyeHeight;
        compute();
    }

    /** Parcours d'un rayon : coordonnées de tuile calculées tous les 16 pas, interpolées entre deux. */
    private final class Ray {
        final double ux, uy, uz, tx, ty, tz;
        int node = -1;
        double x0, y0, x1, y1, lon0;

        Ray(double azDeg) {
            double p = Math.toRadians(lat), l = Math.toRadians(lon), a = Math.toRadians(azDeg);
            double sp = Math.sin(p), cp = Math.cos(p), sl = Math.sin(l), cl = Math.cos(l), ca = Math.cos(a), sa = Math.sin(a);
            ux = cp * cl;
            uy = cp * sl;
            uz = sp;
            tx = -sp * cl * ca - sl * sa;
            ty = -sp * sl * ca + cl * sa;
            tz = cp * ca;
        }

        private void at(double d, boolean second) {
            double c = Math.cos(d / Geo.R), s = Math.sin(d / Geo.R);
            double z = uz * c + tz * s;
            double mx = Math.atan2(uy * c + ty * s, ux * c + tx * s) / (2 * Math.PI) + 0.5;
            double my = 0.5 - Math.log((1 + z) / (1 - z)) / (4 * Math.PI);
            if (second) {
                x1 = mx;
                y1 = my;
            } else {
                x0 = mx;
                y0 = my;
            }
        }

        /** Altitude brute à l'échantillon i (NaN si inconnue). */
        float raw(int i) {
            int n = i >> 4;
            int a = n << 4, b = Math.min(a + 16, D.length - 1);
            if (n != node) {
                if (n == node + 1 && node >= 0) {
                    x0 = x1;
                    y0 = y1;
                } else {
                    at(D[a], false);
                }
                at(D[b], true);
                node = n;
            }
            double f = b > a ? (D[i] - D[a]) / (D[b] - D[a]) : 0;
            return terrain.raw(x0 + (x1 - x0) * f, y0 + (y1 - y0) * f, D[i]);
        }

        float slope(int i) {
            float h = raw(i);
            return slopeOf(h > 0 ? h : 0, D[i]);
        }
    }

    float slopeOf(double h, double d) {
        return (float) ((h - eye - Geo.drop(d)) / d);
    }

    static float deg(float slope) {
        return (float) Math.toDegrees(Math.atan(slope));
    }

    private void compute() {
        int cols = RAYS / 2, n = D.length;
        Crest[][] crests = new Crest[RAYS][];
        // Sommets du relief : dans chaque groupe d'échantillons, le plus haut vu d'ici (les crêtes restent nettes)
        float[] mh = new float[cols * (ROWS - 1)], md = new float[cols * (ROWS - 1)];
        boolean[] sea = new boolean[cols * (ROWS - 1)];
        int threads = Math.max(2, Math.min(6, Runtime.getRuntime().availableProcessors() - 1));
        Thread[] pool = new Thread[threads];
        for (int k = 0; k < threads; k++) {
            int from = RAYS * k / threads, to = RAYS * (k + 1) / threads;
            pool[k] = new Thread(() -> {
                float[] s = new float[n], h = new float[n];
                for (int r = from; r < to; r++) {
                    Ray ray = new Ray(r * 360.0 / RAYS);
                    for (int i = 0; i < n; i++) {
                        h[i] = ray.raw(i);
                        s[i] = slopeOf(h[i] > 0 ? h[i] : 0, D[i]);
                    }
                    float top = -10;
                    for (int i = 0; i < n; i++) {
                        top = Math.max(top, s[i]);
                        if (i % GROUP == GROUP - 1) {
                            horizon[r * (ROWS - 1) + i / GROUP] = top;
                        }
                    }
                    crests[r] = crests(s);
                    skyline[r] = crests[r].length > 0 ? crests[r][crests[r].length - 1].slope : 0;
                    if (r % 2 == 0) {
                        for (int g = 0; g < ROWS - 1; g++) {
                            int b = g * GROUP;
                            for (int i = b + 1; i < (g + 1) * GROUP; i++) {
                                if (s[i] > s[b]) {
                                    b = i;
                                }
                            }
                            int o = r / 2 * (ROWS - 1) + g;
                            mh[o] = h[b] > 0 ? h[b] : 0;
                            md[o] = (float) D[b];
                            sea[o] = h[b] <= 0;
                        }
                    }
                }
            });
            pool[k].start();
        }
        for (Thread t : pool) {
            boolean done = false;
            while (!done) {
                try {
                    t.join();
                    done = true;
                } catch (InterruptedException ignored) {
                }
            }
        }
        connect(crests);
        for (int s = 0; s < SECTORS; s++) {
            mesh[s] = sector(s, mh, md, sea);
        }
    }

    /** Points d'un rayon où le relief visible s'arrête devant un vide (ou devant le ciel, pour le dernier). */
    private static Crest[] crests(float[] s) {
        List<Crest> l = new ArrayList<>();
        float max = Float.NEGATIVE_INFINITY;
        int seen = -1;
        for (int i = 0; i < s.length; i++) {
            if (s[i] <= max) {
                continue;
            }
            if (seen >= 0 && i > seen + 1 && D[i] - D[seen] > Math.max(120, D[seen] * 0.07) && D[seen] > 400) {
                l.add(crest(s, seen));
            }
            max = s[i];
            seen = i;
        }
        Crest c = crest(s, seen);
        c.last = true;
        l.add(c);
        return l.toArray(new Crest[0]);
    }

    private static Crest crest(float[] s, int i) {
        Crest c = new Crest();
        c.slope = s[i];
        c.d = (float) D[i];
        return c;
    }

    private void connect(Crest[][] all) {
        FloatList sky = new FloatList(), inner = new FloatList(), flat = new FloatList();
        for (int r = 0; r < RAYS; r++) {
            Crest[] a = all[r], b = all[(r + 1) % RAYS];
            for (Crest c : a) {
                Crest best = null;
                double bd = 1;
                for (Crest e : b) {
                    double ds = Math.abs(e.slope - c.slope) / 0.012, dd = Math.abs(Math.log(e.d / c.d)) / 0.16;
                    double k = c.last && e.last ? ds / 3 : Math.max(ds, dd);
                    if (k < bd) {
                        bd = k;
                        best = e;
                    }
                }
                if (best != null) {
                    FloatList o = c.last && best.last ? sky : inner;
                    ribbon(o, r, c, best);
                    flat.add(r, deg(c.slope), deg(best.slope), c.d / 1000, o == sky ? 1 : 0);
                }
            }
        }
        skyLines = sky.buffer();
        crestLines = inner.buffer();
        segments = Arrays.copyOf(flat.a, flat.n);
    }

    /** Côté et bout des six sommets d'un ruban (deux triangles). */
    static final float[][] CORNERS = {{-1, 0}, {1, 0}, {-1, 1}, {1, 0}, {1, 1}, {-1, 1}};
    static final int RIBBON = 9;

    private static void ribbon(FloatList o, int ray, Crest c, Crest e) {
        float[] a = Geo.dir(ray * 360.0 / RAYS, deg(c.slope)), b = Geo.dir((ray + 1) * 360.0 / RAYS, deg(e.slope));
        for (float[] k : CORNERS) {
            o.add(a[0] * SPHERE, a[1] * SPHERE, a[2] * SPHERE, c.d / 1000, b[0] * SPHERE, b[1] * SPHERE, b[2] * SPHERE, k[0], k[1]);
        }
    }

    /** Distance d'affichage du relief : resserrée, mais dans le même ordre, pour tenir dans la scène. */
    private static double shrink(double d) {
        return 4 + 11 * Math.log(1 + d / 100);
    }

    private ByteBuffer sector(int s, float[] mh, float[] md, boolean[] sea) {
        int cols = RAYS / 2, n = ROWS - 1;
        ByteBuffer b = ByteBuffer.allocateDirect((PER_SECTOR + 1) * ROWS * 16).order(ByteOrder.nativeOrder());
        float[] rgb = new float[3];
        for (int c = 0; c <= PER_SECTOR; c++) {
            int col = s * PER_SECTOR + c, a = col % cols, prev = (col + cols - 1) % cols, next = (col + 1) % cols;
            double az = col * 360.0 / cols;
            for (int row = 0; row < ROWS; row++) {
                int g = Math.max(0, row - 1), o = a * n + g;
                if (row == 0) {
                    rgb[0] = 0.30f;   // sous les pieds : uni, sans traînées
                    rgb[1] = 0.42f;
                    rgb[2] = 0.24f;
                } else {
                    color(mh, md, sea, o, prev * n + g, next * n + g, g, az, rgb);
                }
                double el = row == 0 ? -85 : deg(slopeOf(mh[o], md[o]));
                double r = shrink(md[o]);
                float[] v = Geo.dir(az, el);
                b.putFloat((float) (v[0] * r)).putFloat((float) (v[1] * r)).putFloat((float) (v[2] * r));
                b.put((byte) Math.round(rgb[0] * 255)).put((byte) Math.round(rgb[1] * 255))
                        .put((byte) Math.round(rgb[2] * 255)).put((byte) 255);
            }
        }
        b.position(0);
        return b;
    }

    static final float[] HAZE = {0.62f, 0.74f, 0.86f};

    /** Couleur d'un point : mer, prairie, roche ou neige, éclairage du nord-ouest, brume avec la distance. */
    private void color(float[] h, float[] d, boolean[] sea, int o, int left, int right, int g, double az, float[] rgb) {
        int back = g + 1 < ROWS - 1 ? o + 1 : o, front = g > 0 ? o - 1 : o;
        double dr = Math.max(1, d[back] - d[front]), radial = (h[back] - h[front]) / dr;
        double side = (h[right] - h[left]) / Math.max(1, d[o] * Math.toRadians(4 * 180.0 / RAYS * 2));
        double a = Math.toRadians(az), sa = Math.sin(a), ca = Math.cos(a);
        double de = radial * sa + side * ca, dn = radial * ca - side * sa;   // pentes vers l'est et le nord
        double len = Math.sqrt(1 + de * de + dn * dn);
        double light = Math.max(0, (de * 0.5 - dn * 0.5 + 0.7071) / len);
        double steep = Math.sqrt(de * de + dn * dn);
        float r, v, b;
        if (sea[o]) {
            r = 0.16f;
            v = 0.34f;
            b = 0.52f;
        } else {
            double snow = smooth((h[o] - 2700) / 500) * (1 - smooth((steep - 1.1) / 0.6));
            double rock = Math.max(smooth((h[o] - 1900) / 600), smooth((steep - 0.7) / 0.5));
            r = mix(mix(0.36f, 0.50f, rock), 0.96f, snow);
            v = mix(mix(0.50f, 0.46f, rock), 0.97f, snow);
            b = mix(mix(0.26f, 0.42f, rock), 1.00f, snow);
        }
        // Tout près, les détails du relief ne sont que du bruit : couleur presque unie
        double close = 1 - smooth((d[o] - 150) / 500);
        float k = mix((float) (0.35 + 0.85 * light), 0.85f, close);
        double fog = 1 - Math.exp(-d[o] / 70e3);
        rgb[0] = mix(Math.min(1, r * k), HAZE[0], fog);
        rgb[1] = mix(Math.min(1, v * k), HAZE[1], fog);
        rgb[2] = mix(Math.min(1, b * k), HAZE[2], fog);
    }

    private static float mix(float a, float b, double t) {
        return (float) (a + (b - a) * t);
    }

    private static double smooth(double t) {
        t = Math.max(0, Math.min(1, t));
        return t * t * (3 - 2 * t);
    }

    // --- Lieux ---

    /** Place les lieux vus d'ici et cherche lesquels sont cachés par le relief. */
    public void locate(List<Place> all) {
        List<Place> out = new ArrayList<>();
        for (Place src : all) {
            double d = Geo.distance(lat, lon, src.lat, src.lon);
            if (d < 150 || d > MAX) {
                continue;
            }
            Place p = src.copy();
            p.dist = d;
            p.az = Geo.bearing(lat, lon, p.lat, p.lon);
            float dem = terrain.height(p.lat, p.lon, d);
            // Altitude de la carte retenue si elle est plausible ; le relief au loin est moyenné, donc un peu bas
            boolean trust = p.ele == p.ele && Math.abs(p.ele - dem) < (d > 40e3 ? 500 : 200);
            p.alt = trust && (p.kind == Place.PEAK || p.kind == Place.PASS) ? Math.max(p.ele, 0) : dem;
            float top = slopeOf(p.alt + Math.max(p.height, p.kind == Place.TOWN ? 10 : 2), d);
            p.el = deg(top);
            p.visible = top >= horizon(p.az, d - Math.max(120, d * 0.02)) - 0.0006f;
            p.score = score(p);
            if (p.kind == Place.PEAK && p.visible && p.el > skylineDeg(p.az) - 0.08f) {
                p.score += 1.4f;   // il dessine l'horizon : c'est lui qu'on cherche à nommer
                boolean highest = true;
                for (int i = -15; i <= 15 && highest; i++) {
                    highest = skylineDeg(p.az + i * 0.1) <= p.el + 0.05f;
                }
                p.score += highest ? 0.6f : 0;   // et le point culminant du secteur passe en premier
            }
            out.add(p);
        }
        out.sort((a, b) -> Float.compare(b.score, a.score));
        places = out;
    }

    /** Pente maximale du relief entre l'œil et la distance donnée. */
    private float horizon(double az, double until) {
        int i = Arrays.binarySearch(D, until), groups = (i < 0 ? -i - 1 : i) / GROUP;
        if (groups == 0) {
            return -10;
        }
        return horizon[(int) Math.round(az * RAYS / 360) % RAYS * (ROWS - 1) + groups - 1];
    }

    /** Point du relief dans une direction : {distance, altitude}, ou null si c'est le ciel. */
    public double[] reliefAt(double az, double elDeg) {
        Ray r = new Ray(az);
        double s = Math.tan(Math.toRadians(elDeg));
        for (int i = 0; i < D.length; i++) {
            float h = Math.max(0, r.raw(i));
            if (slopeOf(h, D[i]) >= s) {
                return new double[]{D[i], h};
            }
        }
        return null;
    }

    public float skylineDeg(double az) {
        return deg(skyline[(int) Math.round(((az % 360) + 360) % 360 * RAYS / 360) % RAYS]);
    }

    private static float score(Place p) {
        double s;
        switch (p.kind) {
            case Place.PEAK: s = 1.5 + p.alt / 1800 + (p.what.equals("volcan") ? 0.5 : 0); break;
            case Place.TOWN:
                s = p.what.equals("grande ville") ? 3.4 : p.what.equals("ville") ? 2.5 : p.what.equals("village") ? 1.6 : 0.5;
                s += Math.log10(Math.max(1, p.population / 1000.0)) * 0.3;
                break;
            case Place.WATER: s = p.wiki.isEmpty() ? 0.8 : 1.4; break;
            case Place.CASTLE: s = 0.9; break;
            case Place.CHURCH: s = 0.6; break;
            case Place.TOWER: s = 0.7 + p.height / 150; break;
            case Place.WIND: s = 0.4; break;
            case Place.COAST: s = 2; break;
            case Place.GLACIER: s = 1.4; break;
            case Place.DAM: s = 1.2; break;
            default: s = 0.9; break;
        }
        return (float) (s + (p.wiki.isEmpty() ? 0 : 0.7) - 1.5 * Math.log10(1 + p.dist / 1000));
    }

    private static final class FloatList {
        float[] a = new float[8192];
        int n;

        void add(float... v) {
            if (n + v.length > a.length) {
                a = Arrays.copyOf(a, a.length * 2);
            }
            System.arraycopy(v, 0, a, n, v.length);
            n += v.length;
        }

        FloatBuffer buffer() {
            FloatBuffer b = ByteBuffer.allocateDirect(Math.max(4, n * 4)).order(ByteOrder.nativeOrder()).asFloatBuffer();
            b.put(a, 0, n).position(0);
            return b;
        }
    }
}
