package org.opengvr.bino;

/** Un élément du paysage (OpenStreetMap), avec sa position vue depuis l'endroit où l'on est. */
public class Place {
    public static final int PEAK = 0, PASS = 1, TOWN = 2, WATER = 3, CASTLE = 4, CHURCH = 5, TOWER = 6, WIND = 7,
            COAST = 8, HUT = 9, GLACIER = 10, DAM = 11, KINDS = 12;
    public static final String[] KIND_NAMES = {"Sommets et volcans", "Cols", "Villes et villages", "Lacs", "Châteaux et forts",
            "Églises", "Tours, antennes, cheminées", "Éoliennes", "Phares, îles et caps", "Refuges", "Glaciers", "Barrages et ponts"};
    /** Couleur du trait et du point de chaque famille. */
    public static final int[] COLORS = {0xFFFFD27A, 0xFFE0B090, 0xFFFFFFFF, 0xFF7CC8FF, 0xFFE8A0FF, 0xFFD8C8FF, 0xFFFF9A80,
            0xFFB8E8D0, 0xFF80F0E0, 0xFFFFB060, 0xFFB8F0FF, 0xFF9FC0E8};

    public int kind;
    /** Précision en clair : « sommet », « village », « phare »… */
    public String what = "", name = "";
    public double lat, lon;
    /** Altitude annoncée par la carte (NaN si absente) et hauteur de la construction (m). */
    public float ele = Float.NaN, height;
    public long population;
    /** « fr:Mont Blanc », « Q583 » ou vide. */
    public String wiki = "";

    // Vu d'ici (rempli par Panorama)
    public double dist, az;
    /** Hauteur apparente (degrés) et altitude retenue (m). */
    public float el, alt;
    public boolean visible;
    public float score;

    public String details() {
        String a = kind == PEAK || kind == PASS || kind == HUT || kind == GLACIER ? metres(alt) + " · " : "";
        return a + km(dist);
    }

    public static String metres(double m) {
        return String.format(java.util.Locale.FRANCE, "%,d\u00A0m", Math.round(m)).replace(' ', ' ');
    }

    public static String km(double d) {
        return d < 950 ? Math.round(d / 10) * 10 + " m"
                : String.format(java.util.Locale.FRANCE, d < 20000 ? "%.1f\u00A0km" : "%.0f\u00A0km", d / 1000);
    }

    Place copy() {
        Place p = new Place();
        p.kind = kind;
        p.what = what;
        p.name = name;
        p.lat = lat;
        p.lon = lon;
        p.ele = ele;
        p.height = height;
        p.population = population;
        p.wiki = wiki;
        return p;
    }
}
