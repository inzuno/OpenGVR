package org.opengvr.bino;

/** Un élément du paysage (OpenStreetMap), avec sa position vue depuis l'endroit où l'on est. */
public class Place {
    public static final int PEAK = 0, PASS = 1, TOWN = 2, WATER = 3, CASTLE = 4, CHURCH = 5, TOWER = 6, WIND = 7,
            COAST = 8, HUT = 9, GLACIER = 10, DAM = 11, FALLS = 12, CLIMB = 13, VIEW = 14, RIVER = 15, TRAIL = 16, KINDS = 17;
    public static final String[] KIND_NAMES = {"Sommets et volcans", "Cols", "Villes et villages", "Lacs", "Châteaux et forts",
            "Églises", "Tours, antennes, cheminées", "Éoliennes", "Phares, îles et caps", "Refuges", "Glaciers", "Barrages et ponts",
            "Cascades", "Escalade et via ferrata", "Points de vue", "Rivières et ruisseaux", "Sentiers de randonnée"};
    public static final String[] SHORT_NAMES = {"Sommets", "Cols", "Villes", "Lacs", "Châteaux", "Églises", "Tours", "Éoliennes",
            "Côte", "Refuges", "Glaciers", "Barrages", "Cascades", "Escalade", "Points de vue", "Rivières", "Sentiers"};
    /** Couleur du trait et du point de chaque famille. */
    public static final int[] COLORS = {0xFFFFD27A, 0xFFE0B090, 0xFFFFFFFF, 0xFF7CC8FF, 0xFFE8A0FF, 0xFFD8C8FF, 0xFFFF9A80,
            0xFFB8E8D0, 0xFF80F0E0, 0xFFFFB060, 0xFFB8F0FF, 0xFF9FC0E8, 0xFF40E8FF, 0xFFFF8A3C, 0xFFC8F060, 0xFF4F9DFF, 0xFFFF6FB0};

    /** Filtres tout faits. Les sentiers, très nombreux en montagne, ne sont pas dans l'affichage habituel. */
    public static final String[] FILTER_NAMES = {"Habituel", "Tout", "Montagne", "Points hauts", "Eau", "Randonnée", "Escalade",
            "Villes, monuments"};
    public static final int[] FILTERS = {all() & ~(1 << TRAIL), all(),
            1 << PEAK | 1 << PASS | 1 << HUT | 1 << GLACIER | 1 << WATER | 1 << FALLS,
            1 << PEAK | 1 << PASS | 1 << VIEW,
            1 << WATER | 1 << RIVER | 1 << FALLS | 1 << COAST,
            1 << TRAIL | 1 << PEAK | 1 << PASS | 1 << HUT | 1 << VIEW | 1 << FALLS | 1 << WATER,
            1 << CLIMB,
            1 << TOWN | 1 << CASTLE | 1 << CHURCH | 1 << TOWER | 1 << DAM | 1 << WIND};

    private static int all() {
        return (1 << KINDS) - 1;
    }

    /** Nom du filtre tout fait correspondant à ces familles, ou null. */
    public static String filterName(int kinds) {
        for (int i = 0; i < FILTERS.length; i++) {
            if ((kinds & all()) == FILTERS[i]) {
                return FILTER_NAMES[i];
            }
        }
        return null;
    }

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
    /** Rivières et sentiers : point le plus proche d'ici (distance en m, azimut) ; dist et az sont ceux de l'étiquette. */
    public double nearest = Double.NaN, nearestAz;

    /** Tracé (rivière, sentier) et non simple point. */
    public boolean isLine() {
        return kind == RIVER || kind == TRAIL;
    }

    /** Distance au plus près (m). */
    public double closest() {
        return nearest == nearest ? nearest : dist;
    }

    public String details() {
        String a = kind == PEAK || kind == PASS || kind == HUT || kind == GLACIER || kind == VIEW ? metres(alt) + " · " : "";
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
