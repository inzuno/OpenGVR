package org.opengvr.bino;

import android.util.JsonReader;
import android.util.JsonToken;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * Rivières et sentiers de randonnée balisés autour d'un point (OpenStreetMap), gardés sur le téléphone. Chaque
 * tronçon n'est gardé qu'une fois, même quand plusieurs itinéraires l'empruntent.
 *
 * Fichier texte compressé : « T numéro famille lat,lon;… » (1e-5 degré, écarts entre points) puis
 * « R famille précision nom wiki numéros ».
 */
public final class Routes {
    static final class Way {
        int kind;
        double[] lat, lon;
    }

    static final class Route {
        int kind;
        String what = "", name = "", wiki = "";
        List<Way> ways = new ArrayList<>();
    }

    private static final int RIVERS = 20, STREAMS = 8, TRAILS = 15;   // rayons (km)
    /** Écart toléré en simplifiant un tracé (m). */
    private static final double SIMPLE = 6;

    final List<Way> ways = new ArrayList<>();
    final List<Route> routes = new ArrayList<>();

    private static File file(File dir, double lat, double lon) {
        return new File(dir, String.format(Locale.ROOT, "lieux/%d_%d.traces.gz", Math.round(lat * 10), Math.round(lon * 10)));
    }

    public static boolean has(File dir, double lat, double lon) {
        return file(dir, lat, lon).exists();
    }

    /** Tracés de la zone, ou liste vide s'ils ne sont pas encore là. */
    public static Routes load(File dir, double lat, double lon) {
        Routes r = new Routes();
        File f = file(dir, lat, lon);
        if (f.exists()) {
            try (InputStream in = new GZIPInputStream(new java.io.FileInputStream(f))) {
                r.read(in, null);
            } catch (IOException | RuntimeException e) {
                f.delete();   // abîmé : sera téléchargé de nouveau
                return new Routes();
            }
        }
        return r;
    }

    public static void fetch(File dir, double lat, double lon) throws IOException {
        File f = file(dir, lat, lon);
        if (f.exists()) {
            return;
        }
        double la = Math.round(lat * 10) / 10.0, lo = Math.round(lon * 10) / 10.0;
        IOException last = null;
        // Même ordre que pour les lieux : un serveur, la copie de secours (France), puis les autres serveurs
        for (int i = -1; i < Places.SERVERS.length; i++) {
            if (i == 0 && Net.BACKUP.isEmpty()) {
                continue;
            }
            try {
                Routes r;
                if (i == 0) {
                    r = backup(la, lo);
                } else {
                    if (Net.outage) {
                        throw new IOException("panne simulée");
                    }
                    r = download(Places.SERVERS[Math.max(0, i)], query(la, lo));
                }
                Terrain.write(f, r.bytes());
                return;
            } catch (IOException | RuntimeException e) {
                android.util.Log.i("Bino", "Tracés, " + (i == 0 ? "secours" : Places.SERVERS[Math.max(0, i)]) + " : " + e);
                last = e instanceof IOException ? (IOException) e : new IOException(e);
            }
        }
        throw last;
    }

    // --- Fichier ---

    private byte[] bytes() throws IOException {
        StringBuilder b = new StringBuilder();
        Map<Way, Integer> id = new HashMap<>();
        for (Way w : ways) {
            id.put(w, id.size());
            b.append("T\t").append(id.get(w)).append('\t').append(w.kind).append('\t');
            long pa = 0, po = 0;
            for (int i = 0; i < w.lat.length; i++) {
                long a = Math.round(w.lat[i] * 1e5), o = Math.round(w.lon[i] * 1e5);
                b.append(i == 0 ? "" : ";").append(a - pa).append(',').append(o - po);
                pa = a;
                po = o;
            }
            b.append('\n');
        }
        for (Route r : routes) {
            b.append("R\t").append(r.kind).append('\t').append(r.what).append('\t').append(r.name).append('\t').append(r.wiki).append('\t');
            for (int i = 0; i < r.ways.size(); i++) {
                b.append(i == 0 ? "" : ",").append(id.get(r.ways.get(i)));
            }
            b.append('\n');
        }
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        try (OutputStream z = new GZIPOutputStream(o)) {
            z.write(b.toString().getBytes(StandardCharsets.UTF_8));
        }
        return o.toByteArray();
    }

    /** Ajoute le contenu d'un fichier. @param near {lat, lon} : ne garder que ce qui est à portée, ou null */
    private void read(InputStream in, double[] near) throws IOException {
        Map<String, Way> known = new HashMap<>();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String s;
            while ((s = r.readLine()) != null) {
                String[] c = s.split("\t", -1);
                if (c[0].equals("T") && c.length >= 4) {
                    String[] pts = c[3].split(";");
                    Way w = new Way();
                    w.kind = Integer.parseInt(c[2]);
                    w.lat = new double[pts.length];
                    w.lon = new double[pts.length];
                    long a = 0, o = 0;
                    for (int i = 0; i < pts.length; i++) {
                        int k = pts[i].indexOf(',');
                        a += Long.parseLong(pts[i].substring(0, k));
                        o += Long.parseLong(pts[i].substring(k + 1));
                        w.lat[i] = a / 1e5;
                        w.lon[i] = o / 1e5;
                    }
                    if (near == null || within(w, near[0], near[1], w.kind == Place.TRAIL ? TRAILS : RIVERS)) {
                        known.put(c[1], w);
                        ways.add(w);
                    }
                } else if (c[0].equals("R") && c.length >= 6) {
                    Route t = new Route();
                    t.kind = Integer.parseInt(c[1]);
                    t.what = c[2];
                    t.name = c[3];
                    t.wiki = c[4];
                    for (String k : c[5].split(",")) {
                        Way w = known.get(k);
                        if (w != null && (near == null || !t.what.equals("ruisseau") || within(w, near[0], near[1], STREAMS))) {
                            t.ways.add(w);
                        }
                    }
                    add(t);
                }
            }
        }
    }

    private static boolean within(Way w, double lat, double lon, double km) {
        for (int i = 0; i < w.lat.length; i++) {
            if (Geo.distance(lat, lon, w.lat[i], w.lon[i]) < km * 1000) {
                return true;
            }
        }
        return false;
    }

    private final Map<String, Route> byName = new HashMap<>();

    /** Un même itinéraire (ou une même rivière) en plusieurs morceaux est réuni sous son nom. */
    private void add(Route t) {
        if (t.ways.isEmpty()) {
            return;
        }
        String key = t.kind + t.name;
        Route o = byName.get(key);
        if (o == null) {
            byName.put(key, t);
            routes.add(t);
            return;
        }
        Set<Way> seen = new HashSet<>(o.ways);
        for (Way w : t.ways) {
            if (seen.add(w)) {
                o.ways.add(w);
            }
        }
        if (o.wiki.isEmpty()) {
            o.wiki = t.wiki;
        }
    }

    /** Copie de secours : cases d'un quart de degré, au même format. */
    private static Routes backup(double lat, double lon) throws IOException {
        Routes r = new Routes();
        double dLat = RIVERS / 111.2, dLon = dLat / Math.cos(Math.toRadians(lat));
        for (int a = (int) Math.floor((lat - dLat) * 4); a <= Math.floor((lat + dLat) * 4); a++) {
            for (int o = (int) Math.floor((lon - dLon) * 4); o <= Math.floor((lon + dLon) * 4); o++) {
                byte[] z = Net.read(Net.BACKUP + "traces/" + a + "_" + o + ".gz", 20000);
                if (z != null) {
                    r.read(new GZIPInputStream(new ByteArrayInputStream(z)), new double[]{lat, lon});
                } else if (a == Math.floor(lat * 4) && o == Math.floor(lon * 4)) {
                    throw new IOException("hors de la zone de secours");
                }
            }
        }
        // Ruisseaux trop loin : tronçons que plus aucun nom n'utilise
        Set<Way> used = new HashSet<>();
        for (Route t : r.routes) {
            used.addAll(t.ways);
        }
        List<Way> keep = new ArrayList<>();
        for (Way w : r.ways) {
            if (w.kind == Place.TRAIL || used.contains(w)) {
                keep.add(w);
            }
        }
        r.ways.clear();
        r.ways.addAll(keep);
        return r;
    }

    // --- Overpass ---

    private static String query(double lat, double lon) {
        String at = String.format(Locale.ROOT, "000,%.1f,%.1f)", lat, lon);
        return "[out:json][timeout:60];"
                + "way[waterway~\"^(river|canal)$\"][name][!tunnel](around:" + RIVERS + at + ";out tags geom;"
                + "way[waterway=stream][name][!tunnel](around:" + STREAMS + at + ";out tags geom;"
                + "rel[route~\"^(hiking|foot)$\"](around:" + TRAILS + at + "->.r;.r out body;"
                + "way(r.r)(around:" + TRAILS + at + ";out ids geom;";
    }

    private static Routes download(String server, String query) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(server).openConnection();
        try {
            c.setRequestProperty("User-Agent", Net.AGENT);
            c.setConnectTimeout(10000);
            c.setReadTimeout(60000);
            c.setDoOutput(true);
            try (OutputStream o = c.getOutputStream()) {
                o.write(("data=" + URLEncoder.encode(query, "UTF-8")).getBytes(StandardCharsets.US_ASCII));
            }
            if (c.getResponseCode() != 200) {
                throw new IOException("serveur de tracés : réponse " + c.getResponseCode());
            }
            return parse(c.getInputStream());
        } finally {
            c.disconnect();
        }
    }

    private static Routes parse(InputStream in) throws IOException {
        Routes out = new Routes();
        Map<Long, Way> trails = new HashMap<>();
        Map<Route, List<Long>> members = new LinkedHashMap<>();
        boolean complete = true;
        JsonReader r = new JsonReader(new InputStreamReader(in, StandardCharsets.UTF_8));
        r.beginObject();
        while (r.hasNext()) {
            String k = r.nextName();
            if (k.equals("elements")) {
                r.beginArray();
                while (r.hasNext()) {
                    out.element(r, trails, members);
                }
                r.endArray();
            } else if (k.equals("remark")) {
                complete = !r.nextString().contains("error");
            } else {
                r.skipValue();
            }
        }
        if (!complete) {
            throw new IOException("serveur de tracés surchargé");
        }
        for (Map.Entry<Route, List<Long>> e : members.entrySet()) {
            Route t = e.getKey();
            for (long id : e.getValue()) {
                Way w = trails.get(id);
                if (w != null) {
                    t.ways.add(w);
                }
            }
            if (!t.name.isEmpty()) {
                out.add(t);
            }
        }
        out.ways.addAll(trails.values());
        return out;
    }

    private void element(JsonReader r, Map<Long, Way> trails, Map<Route, List<Long>> members) throws IOException {
        boolean relation = false;
        long id = 0;
        Map<String, String> t = new HashMap<>();
        List<Long> refs = new ArrayList<>();
        double[] g = new double[64];
        int n = 0;
        r.beginObject();
        while (r.hasNext()) {
            switch (r.nextName()) {
                case "type": relation = r.nextString().equals("relation"); break;
                case "id": id = r.nextLong(); break;
                case "tags":
                    r.beginObject();
                    while (r.hasNext()) {
                        t.put(r.nextName(), r.nextString());
                    }
                    r.endObject();
                    break;
                case "geometry":
                    r.beginArray();
                    while (r.hasNext()) {
                        if (r.peek() == JsonToken.NULL) {
                            r.nextNull();
                            continue;
                        }
                        if (n + 2 > g.length) {
                            g = Arrays.copyOf(g, g.length * 2);
                        }
                        r.beginObject();
                        while (r.hasNext()) {
                            g[r.nextName().equals("lat") ? n : n + 1] = r.nextDouble();
                        }
                        r.endObject();
                        n += 2;
                    }
                    r.endArray();
                    break;
                case "members":
                    r.beginArray();
                    while (r.hasNext()) {
                        boolean way = false;
                        long ref = 0;
                        r.beginObject();
                        while (r.hasNext()) {
                            switch (r.nextName()) {
                                case "type": way = r.nextString().equals("way"); break;
                                case "ref": ref = r.nextLong(); break;
                                default: r.skipValue(); break;
                            }
                        }
                        r.endObject();
                        if (way) {
                            refs.add(ref);
                        }
                    }
                    r.endArray();
                    break;
                default: r.skipValue(); break;
            }
        }
        r.endObject();
        if (relation) {
            Route x = new Route();
            x.kind = Place.TRAIL;
            String net = Places.val(t, "network"), ref = Places.clean(Places.val(t, "ref"));
            x.what = net.equals("iwn") || net.equals("nwn") ? "sentier de grande randonnée" : "sentier de randonnée";
            x.name = name(t);
            if (x.name.isEmpty()) {
                x.name = ref;   // « GR 5 », sinon tracé sans étiquette
            }
            x.wiki = wiki(t);
            members.put(x, refs);
            return;
        }
        if (n < 4) {
            return;
        }
        Way w = simplified(g, n / 2);
        String water = Places.val(t, "waterway");
        if (water.isEmpty()) {
            w.kind = Place.TRAIL;
            trails.put(id, w);
            return;
        }
        w.kind = Place.RIVER;
        ways.add(w);
        Route x = new Route();
        x.kind = Place.RIVER;
        x.what = water.equals("river") ? "rivière" : water.equals("canal") ? "canal" : "ruisseau";
        x.name = name(t);
        x.wiki = wiki(t);
        x.ways.add(w);
        add(x);
    }

    private static String name(Map<String, String> t) {
        return Places.clean(t.containsKey("name:fr") ? t.get("name:fr") : Places.val(t, "name"));
    }

    private static String wiki(Map<String, String> t) {
        return Places.clean(t.containsKey("wikipedia") ? t.get("wikipedia") : Places.val(t, "wikidata"));
    }

    private static Way simplified(double[] g, int n) {
        double kx = 111195 * Math.cos(Math.toRadians(g[0]));
        double[] x = new double[n], y = new double[n];
        for (int i = 0; i < n; i++) {
            x[i] = (g[2 * i + 1] - g[1]) * kx;
            y[i] = (g[2 * i] - g[0]) * 111195;
        }
        int[] keep = simplify(x, y, 0, n - 1, SIMPLE);
        Way w = new Way();
        w.lat = new double[keep.length];
        w.lon = new double[keep.length];
        for (int i = 0; i < keep.length; i++) {
            w.lat[i] = g[2 * keep[i]];
            w.lon[i] = g[2 * keep[i] + 1];
        }
        return w;
    }

    /** Points à garder entre a et b (compris) pour que le tracé ne s'écarte pas de plus de tol (Douglas-Peucker). */
    static int[] simplify(double[] x, double[] y, int a, int b, double tol) {
        boolean[] keep = new boolean[b - a + 1];
        keep[0] = keep[b - a] = true;
        int[] stack = new int[2 * (b - a + 2)];
        int s = 0;
        stack[s++] = a;
        stack[s++] = b;
        while (s > 0) {
            int j = stack[--s], i = stack[--s], far = -1;
            double dx = x[j] - x[i], dy = y[j] - y[i], len = dx * dx + dy * dy, best = tol * tol;
            for (int k = i + 1; k < j; k++) {
                double u = len == 0 ? 0 : Math.max(0, Math.min(1, ((x[k] - x[i]) * dx + (y[k] - y[i]) * dy) / len));
                double ex = x[k] - x[i] - u * dx, ey = y[k] - y[i] - u * dy, d = ex * ex + ey * ey;
                if (d > best) {
                    best = d;
                    far = k;
                }
            }
            if (far >= 0) {
                keep[far - a] = true;
                stack[s++] = i;
                stack[s++] = far;
                stack[s++] = far;
                stack[s++] = j;
            }
        }
        int n = 0;
        for (boolean k : keep) {
            n += k ? 1 : 0;
        }
        int[] r = new int[n];
        n = 0;
        for (int i = a; i <= b; i++) {
            if (keep[i - a]) {
                r[n++] = i;
            }
        }
        return r;
    }
}
