package org.opengvr.bino;

import android.util.JsonReader;
import android.util.JsonToken;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Lieux autour d'un point, d'après OpenStreetMap (service Overpass), gardés sur le téléphone. La demande
 * est faite pour une case d'environ 10 km de côté : la position exacte n'est jamais envoyée.
 */
public final class Places {
    static final String[] SERVERS = {"https://overpass-api.de/api/interpreter",
            "https://lz4.overpass-api.de/api/interpreter",
            "https://z.overpass-api.de/api/interpreter", "https://overpass.private.coffee/api/interpreter"};

    private Places() {
    }

    private static File file(File dir, double lat, double lon) {
        return new File(dir, String.format(Locale.ROOT, "lieux/%d_%d.v3.tsv", Math.round(lat * 10), Math.round(lon * 10)));
    }

    public static boolean has(File dir, double lat, double lon) {
        return file(dir, lat, lon).exists();
    }

    /** Télécharge la zone si elle n'est pas déjà là. */
    public static void fetch(File dir, double lat, double lon) throws IOException {
        File f = file(dir, lat, lon);
        if (f.exists()) {
            return;
        }
        String q = query(Math.round(lat * 10) / 10.0, Math.round(lon * 10) / 10.0);
        IOException last = null;
        // Un premier serveur, puis la copie de secours (France), puis les autres serveurs
        for (int i = -1; i < SERVERS.length; i++) {
            int k = i < 0 ? 0 : i;
            if (i == 0 && Net.BACKUP.isEmpty()) {
                continue;
            }
            try {
                List<Place> l;
                if (i == 0) {
                    l = backup(Math.round(lat * 10) / 10.0, Math.round(lon * 10) / 10.0);
                } else {
                    if (Net.outage) {
                        throw new IOException("panne simulée");
                    }
                    l = download(SERVERS[k], q);
                }
                save(f, l);
                for (String old : new String[]{".v2.tsv", ".tsv"}) {
                    new File(f.getPath().replace(".v3.tsv", old)).delete();
                }
                return;
            } catch (IOException | RuntimeException e) {
                android.util.Log.i("Bino", "Lieux, " + (i == 0 ? "secours" : SERVERS[k]) + " : " + e);
                last = e instanceof IOException ? (IOException) e : new IOException(e);
            }
        }
        throw last;
    }

    private static void save(File f, List<Place> l) throws IOException {
        StringBuilder b = new StringBuilder();
        for (Place p : l) {
            b.append(p.kind).append('\t').append(p.what).append('\t').append(p.name).append('\t').append(p.lat)
                    .append('\t').append(p.lon).append('\t').append(p.ele).append('\t').append(p.height)
                    .append('\t').append(p.population).append('\t').append(p.wiki).append('\n');
        }
        Terrain.write(f, b.toString().getBytes(StandardCharsets.UTF_8));
    }

    /** Copie de secours : cases d'un demi-degré, mêmes familles et mêmes portées que la demande Overpass. */
    private static List<Place> backup(double lat, double lon) throws IOException {
        double dLat = 140 / 111.2, dLon = dLat / Math.cos(Math.toRadians(lat));
        List<Place> l = new ArrayList<>();
        // Cascades, escalade et points de vue, à part : les anciennes versions de l'appli ne les connaissent pas
        for (int a = (int) Math.floor((lat - 0.2) * 2); a <= Math.floor((lat + 0.2) * 2); a++) {
            for (int o = (int) Math.floor((lon - 0.3) * 2); o <= Math.floor((lon + 0.3) * 2); o++) {
                keep(l, Net.read(Net.BACKUP + "plus/" + a + "_" + o + ".tsv.gz", 20000), lat, lon);
            }
        }
        for (int a = (int) Math.floor((lat - dLat) * 2); a <= Math.floor((lat + dLat) * 2); a++) {
            for (int o = (int) Math.floor((lon - dLon) * 2); o <= Math.floor((lon + dLon) * 2); o++) {
                byte[] z = Net.read(Net.BACKUP + "lieux/" + a + "_" + o + ".tsv.gz", 20000);
                if (z == null) {
                    if (a == Math.floor(lat * 2) && o == Math.floor(lon * 2)) {
                        throw new IOException("hors de la zone de secours");
                    }
                    continue;   // mer ou pays voisin
                }
                keep(l, z, lat, lon);
            }
        }
        return dedupe(l);
    }

    private static void keep(List<Place> l, byte[] z, double lat, double lon) throws IOException {
        if (z == null) {
            return;
        }
        for (Place p : read(new java.util.zip.GZIPInputStream(new java.io.ByteArrayInputStream(z)))) {
            if (Geo.distance(lat, lon, p.lat, p.lon) < reach(p) * 1000) {
                l.add(p);
            }
        }
    }

    /** Portée d'une famille de lieux (km), comme dans query(). */
    private static int reach(Place p) {
        switch (p.what) {
            case "sommet": case "volcan": return p.ele >= 1000 ? 140 : 50;
            case "grande ville": return 140;
            case "ville": return 75;
            case "col": return 35;
            case "village": return 28;
            case "hameau": return 10;
            case "lac": return 32;
            case "château": case "fort": return 25;
            case "tour": case "antenne": case "barrage": return 30;
            case "château d'eau": case "cheminée": case "tour de refroidissement": return 14;
            case "édifice religieux": return 9;
            case "éolienne": return 28;
            case "refuge": return 22;
            case "pont": case "point de vue": return 15;
            case "cascade": case "site d'escalade": case "mur d'escalade": case "salle d'escalade": case "via ferrata": return 20;
            case "glacier": return 45;
            case "phare": case "cap": return 50;
            default: return 60;
        }
    }

    private static List<Place> base;

    /**
     * Lieux principaux livrés avec l'appli (France et voisins : sommets, villes, grands lacs, phares) à portée
     * de vue : les noms importants s'affichent même si le serveur ou le réseau manque.
     */
    private static synchronized List<Place> base(android.content.res.AssetManager assets, double lat, double lon) throws IOException {
        if (base == null) {
            base = read(new java.util.zip.GZIPInputStream(assets.open("lieux.bin")));
        }
        List<Place> l = new ArrayList<>();
        for (Place p : base) {
            if (Math.abs(p.lat - lat) < 2.4 && Geo.distance(lat, lon, p.lat, p.lon) < Panorama.MAX + 5000) {
                l.add(p.copy());
            }
        }
        return l;
    }

    /** Tout ce que l'on connaît autour d'un point : zone téléchargée et base livrée, sans doublons. */
    public static List<Place> known(File dir, android.content.res.AssetManager assets, double lat, double lon) throws IOException {
        List<Place> l = load(dir, lat, lon);
        l.addAll(base(assets, lat, lon));
        return dedupe(l);
    }

    /** Lieux de la zone, ou de la zone enregistrée la plus proche (moins de 40 km), ou liste vide. */
    public static List<Place> load(File dir, double lat, double lon) throws IOException {
        File f = file(dir, lat, lon);
        if (!f.exists()) {
            // Liste d'une version précédente de l'appli : gardée tant que la nouvelle n'est pas téléchargée
            for (String v : new String[]{".v2.tsv", ".tsv"}) {
                File old = new File(f.getPath().replace(".v3.tsv", v));
                if (old.exists()) {
                    return read(new FileInputStream(old));
                }
            }
            File[] all = new File(dir, "lieux").listFiles();
            double best = 40e3;
            f = null;
            for (File o : all == null ? new File[0] : all) {
                String[] n = o.getName().replaceAll("\\.v[23]\\.tsv$", "").split("_");
                if (n.length != 2 || !o.getName().matches("-?\\d+_-?\\d+\\.v[23]\\.tsv")) {
                    continue;
                }
                double d = Geo.distance(lat, lon, Integer.parseInt(n[0]) / 10.0, Integer.parseInt(n[1]) / 10.0);
                if (d < best) {
                    best = d;
                    f = o;
                }
            }
        }
        if (f == null) {
            return new ArrayList<>();
        }
        return read(new FileInputStream(f));
    }

    private static List<Place> read(InputStream in) throws IOException {
        List<Place> l = new ArrayList<>();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String s;
            while ((s = r.readLine()) != null) {
                String[] c = s.split("\t", -1);
                if (c.length < 9) {
                    continue;
                }
                Place p = new Place();
                p.kind = Integer.parseInt(c[0]);
                p.what = c[1];
                p.name = c[2];
                p.lat = Double.parseDouble(c[3]);
                p.lon = Double.parseDouble(c[4]);
                p.ele = Float.parseFloat(c[5]);
                p.height = Float.parseFloat(c[6]);
                p.population = Long.parseLong(c[7]);
                p.wiki = c[8];
                l.add(p);
            }
        }
        return l;
    }

    private static String query(double lat, double lon) {
        StringBuilder b = new StringBuilder("[out:json][timeout:40];(");
        String at = String.format(Locale.ROOT, ",%.1f,%.1f)", lat, lon);
        // Rayons en km, un peu plus larges que nécessaire : on peut être au bord de la case
        String[][] parts = {
                {"node[natural~\"^(peak|volcano)$\"][name]", "50"},
                {"node[natural~\"^(peak|volcano)$\"][name][ele~\"^[1-9][0-9][0-9][0-9]\"]", "140"},
                {"node[natural~\"^(peak|volcano)$\"][name][ele~\"^[3-8][0-9][0-9][0-9]\"]", "250"},
                {"node[natural=saddle][name]", "25"}, {"node[mountain_pass=yes][name]", "35"},
                {"node[place=city][name]", "140"}, {"node[place=town][name]", "75"},
                {"node[place=village][name]", "28"}, {"node[place=hamlet][name]", "10"},
                {"nwr[place~\"^(island|islet)$\"][name]", "60"},
                {"nwr[natural=water][name][water!~\"river|pond|canal|stream|basin|ditch|moat\"]", "32"},
                {"nwr[historic~\"^(castle|fort)$\"][name]", "25"},
                {"nwr[building~\"^(tower|bell_tower)$\"][name]", "20"}, {"nwr[historic=tower][name]", "20"},
                {"nwr[amenity=place_of_worship][name][building]", "9"},
                {"nwr[man_made=lighthouse]", "50"},
                {"nwr[man_made~\"^(tower|mast|communications_tower)$\"][name]", "30"},
                {"nwr[man_made~\"^(chimney|water_tower|cooling_tower)$\"]", "14"},
                {"node[\"generator:source\"=wind]", "28"},
                {"nwr[tourism=alpine_hut][name]", "22"}, {"nwr[natural=glacier][name]", "45"},
                {"node[natural=cape][name]", "50"}, {"nwr[waterway=dam][name]", "30"},
                {"nwr[man_made=bridge][name]", "15"},
                {"nwr[waterway=waterfall]", "20"}, {"nwr[natural=waterfall]", "20"},
                {"nwr[sport~\"climbing\"][climbing!~\"route|pitch\"]", "20"}, {"nwr[climbing~\"^(crag|area|boulder)$\"]", "20"},
                {"way[highway=via_ferrata]", "20"}, {"nwr[tourism=viewpoint]", "15"}};
        for (String[] p : parts) {
            b.append(p[0]).append("(around:").append(p[1]).append("000").append(at).append(';');
        }
        return b.append(");out center tags;").toString();
    }

    private static List<Place> download(String server, String query) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(server).openConnection();
        try {
            c.setRequestProperty("User-Agent", Net.AGENT);
            c.setConnectTimeout(10000);
            c.setReadTimeout(30000);
            c.setDoOutput(true);
            try (OutputStream o = c.getOutputStream()) {
                o.write(("data=" + URLEncoder.encode(query, "UTF-8")).getBytes(StandardCharsets.US_ASCII));
            }
            if (c.getResponseCode() != 200) {
                throw new IOException("serveur de lieux : réponse " + c.getResponseCode());
            }
            return parse(c.getInputStream());
        } finally {
            c.disconnect();
        }
    }

    static List<Place> parse(InputStream in) throws IOException {
        List<Place> out = new ArrayList<>();
        boolean complete = true;
        JsonReader r = new JsonReader(new InputStreamReader(in, StandardCharsets.UTF_8));
        r.beginObject();
        while (r.hasNext()) {
            String k = r.nextName();
            if (k.equals("elements")) {
                r.beginArray();
                while (r.hasNext()) {
                    Place p = element(r);
                    if (p != null) {
                        out.add(p);
                    }
                }
                r.endArray();
            } else if (k.equals("remark")) {
                // « runtime error: … timed out » : liste coupée, à ne pas enregistrer
                complete = !r.nextString().contains("error");
            } else {
                r.skipValue();
            }
        }
        if (!complete) {
            throw new IOException("serveur de lieux surchargé");
        }
        return dedupe(out);
    }

    private static Place element(JsonReader r) throws IOException {
        Place p = new Place();
        Map<String, String> t = new HashMap<>();
        p.lat = Double.NaN;
        r.beginObject();
        while (r.hasNext()) {
            switch (r.nextName()) {
                case "lat": p.lat = r.nextDouble(); break;
                case "lon": p.lon = r.nextDouble(); break;
                case "center":
                    r.beginObject();
                    while (r.hasNext()) {
                        if (r.nextName().equals("lat")) p.lat = r.nextDouble();
                        else p.lon = r.nextDouble();
                    }
                    r.endObject();
                    break;
                case "tags":
                    r.beginObject();
                    while (r.hasNext()) {
                        String k = r.nextName();
                        if (r.peek() == JsonToken.STRING) t.put(k, r.nextString());
                        else r.skipValue();
                    }
                    r.endObject();
                    break;
                default: r.skipValue(); break;
            }
        }
        r.endObject();
        return p.lat == p.lat && classify(p, t) ? p : null;
    }

    private static boolean classify(Place p, Map<String, String> t) {
        String natural = val(t, "natural"), place = val(t, "place"), made = val(t, "man_made");
        String def = null;
        if (natural.equals("peak") || natural.equals("volcano")) {
            set(p, Place.PEAK, natural.equals("peak") ? "sommet" : "volcan");
        } else if (natural.equals("saddle") || val(t, "mountain_pass").equals("yes")) {
            set(p, Place.PASS, "col");
        } else if (place.equals("island") || place.equals("islet")) {
            set(p, Place.COAST, "île");
        } else if (natural.equals("cape")) {
            set(p, Place.COAST, "cap");
        } else if (made.equals("lighthouse")) {
            set(p, Place.COAST, "phare");
            def = "Phare";
            p.height = 25;
        } else if (!place.isEmpty()) {
            set(p, Place.TOWN, place.equals("city") ? "grande ville" : place.equals("town") ? "ville"
                    : place.equals("village") ? "village" : "hameau");
        } else if (natural.equals("glacier")) {
            set(p, Place.GLACIER, "glacier");
        } else if (natural.equals("water")) {
            set(p, Place.WATER, "lac");
        } else if (val(t, "waterway").equals("dam")) {
            set(p, Place.DAM, "barrage");
        } else if (made.equals("bridge")) {
            set(p, Place.DAM, "pont");
        } else if (val(t, "tourism").equals("alpine_hut")) {
            set(p, Place.HUT, "refuge");
        } else if (val(t, "generator:source").equals("wind")) {
            set(p, Place.WIND, "éolienne");
            def = "Éolienne";
            p.height = 100;
        } else if (!made.isEmpty()) {
            boolean w = made.equals("water_tower"), ch = made.equals("chimney"), co = made.equals("cooling_tower");
            set(p, Place.TOWER, w ? "château d'eau" : ch ? "cheminée" : co ? "tour de refroidissement"
                    : made.equals("tower") ? "tour" : "antenne");
            def = w ? "Château d'eau" : ch ? "Cheminée" : co ? "Tour de refroidissement" : null;
            p.height = w ? 30 : ch ? 50 : co ? 120 : 40;
        } else if (val(t, "building").endsWith("tower") || val(t, "historic").equals("tower")) {
            set(p, Place.TOWER, "tour");
            p.height = 20;
        } else if (val(t, "historic").equals("castle") || val(t, "historic").equals("fort")) {
            boolean fort = val(t, "historic").equals("fort");
            set(p, Place.CASTLE, fort ? "fort" : "château");
            p.height = 12;
        } else if (val(t, "amenity").equals("place_of_worship")) {
            set(p, Place.CHURCH, "édifice religieux");
            p.height = 20;
        } else if (val(t, "waterway").equals("waterfall") || natural.equals("waterfall")) {
            set(p, Place.FALLS, "cascade");
            def = "Cascade";
        } else if (val(t, "highway").equals("via_ferrata")) {
            set(p, Place.CLIMB, "via ferrata");
            def = "Via ferrata";
        } else if (climbing(t)) {
            boolean hall = val(t, "leisure").matches("sports_centre|fitness_centre|sports_hall") || !val(t, "building").isEmpty()
                    || val(t, "indoor").equals("yes");
            boolean wall = !hall && natural.isEmpty() && val(t, "leisure").equals("pitch");
            def = hall ? "Salle d'escalade" : wall ? "Mur d'escalade" : "Site d'escalade";
            set(p, Place.CLIMB, def.toLowerCase(Locale.FRANCE));
        } else if (val(t, "tourism").equals("viewpoint")) {
            set(p, Place.VIEW, "point de vue");
            def = "Point de vue";
        } else {
            return false;
        }
        p.name = clean(t.containsKey("name:fr") ? t.get("name:fr") : val(t, "name"));
        if (p.name.isEmpty()) {
            if (def == null) {
                return false;
            }
            p.name = def;
        }
        p.ele = number(t.get("ele"), Float.NaN);
        float h = number(t.get("height"), 0);
        if (h > 0 && h < 1000) {
            p.height = h;
        }
        p.population = (long) number(t.get("population") == null ? null : t.get("population").replaceAll("[ .,]", ""), 0);
        p.wiki = clean(t.containsKey("wikipedia") ? t.get("wikipedia") : val(t, "wikidata"));
        return true;
    }

    /** Site, mur ou salle d'escalade ; pas les voies une par une. */
    private static boolean climbing(Map<String, String> t) {
        String c = val(t, "climbing");
        return !c.matches(".*(route|pitch).*") && (val(t, "sport").contains("climbing") || c.matches("crag|area|boulder"));
    }

    private static void set(Place p, int kind, String what) {
        p.kind = kind;
        p.what = what;
    }

    static String val(Map<String, String> t, String k) {
        String v = t.get(k);
        return v == null ? "" : v;
    }

    static String clean(String s) {
        return s.replaceAll("[\\t\\r\\n]+", " ").trim();
    }

    /** Nombre en tête d'une valeur : « 4805.6 », « 35 m », « 1 250 ». */
    static float number(String s, float def) {
        if (s == null) {
            return def;
        }
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("^-?\\d+(\\.\\d+)?")
                .matcher(s.trim().replace(',', '.').replaceAll("(?<=\\d) (?=\\d{3})", ""));
        return m.find() ? Float.parseFloat(m.group()) : def;
    }

    /** Un même lieu est souvent dessiné deux fois (point et contour) : un seul est gardé, le mieux décrit. */
    private static List<Place> dedupe(List<Place> in) {
        Map<String, List<Place>> seen = new HashMap<>();
        List<Place> out = new ArrayList<>();
        for (Place p : in) {
            String key = p.kind + p.name;
            List<Place> l = seen.get(key);
            if (l == null) {
                seen.put(key, l = new ArrayList<>());
            }
            boolean dup = false;
            double near = p.kind == Place.WIND ? 30 : p.kind == Place.TOWER ? 60 : p.kind == Place.VIEW ? 80 : p.kind == Place.FALLS ? 150 : p.kind == Place.GLACIER || p.kind == Place.WATER ? 3000 : 600;
            for (Place o : l) {
                if (Geo.distance(p.lat, p.lon, o.lat, o.lon) < near) {
                    if (o.wiki.isEmpty()) o.wiki = p.wiki;
                    if (o.ele != o.ele) o.ele = p.ele;
                    dup = true;
                    break;
                }
            }
            if (!dup) {
                l.add(p);
                out.add(p);
            }
        }
        return out;
    }
}
