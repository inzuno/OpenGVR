package org.opengvr.star;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Logique commune à StarGVR (casque) et StarAR (téléphone) : fiches des astres, recherche d'un
 * astre par son nom (reconnaissance vocale), visite guidée des plus beaux objets visibles.
 */
public final class SkyGuide {
    public static final int K_NONE = 0, K_BODY = 1, K_STAR = 2, K_CONST = 3, K_DSO = 4, K_SHOWER = 5;
    public static final String[] CARDINALS = {"N", "NE", "E", "SE", "S", "SO", "O", "NO"};

    private SkyGuide() {
    }

    public static String cardinal(float az) {
        return CARDINALS[(int) Math.floor(((az + 22.5f) % 360) / 45)];
    }

    public static String fmt(double v, int decimals) {
        return String.format(Locale.FRANCE, "%." + decimals + "f", v);
    }

    /** Fiche d'un objet : titre, lignes de texte, page Wikipédia, destination de voyage (ou -1), direction. */
    public static class Sheet {
        public String title, wiki;
        public final List<String> lines = new ArrayList<>();
        public int travel = -1;
        public float[] dir;
        public int kind, index;
        public SkyInfo.Star star;
    }

    /** Direction (repère ciel) d'un objet, pour le guidage et sa hauteur. */
    public static float[] dirOf(StarScene scene, int kind, int index, SkyInfo.Star star) {
        switch (kind) {
            case K_BODY:
                return scene.ephemeris().dir[index].clone();
            case K_STAR:
                return new float[]{star.x, star.y, star.z};
            case K_CONST:
                return scene.skyInfo().constellations.get(index).dir();
            case K_DSO:
                return DeepSky.ALL[index].dir();
            case K_SHOWER:
                return Showers.ALL[index].dir();
            default:
                return null;
        }
    }


    public static Sheet sheet(StarScene scene, int kind, int index, SkyInfo.Star star) {
        Sheet sh = new Sheet();
        sh.kind = kind;
        sh.index = index;
        sh.star = star;
        float[] dir = dirOf(scene, kind, index, star);
        float[] altAz = scene.localOf(dir);
        String where = "Hauteur " + Math.round(altAz[0]) + "° · direction " + cardinal(altAz[1])
                + " (" + Math.round(altAz[1]) + "°)" + (altAz[0] < 0 ? " · sous l'horizon pour l'instant" : "");
        List<String> lines = sh.lines;
        lines.add(where + ".");
        String title, wiki;
        int travel = -1;
        int cons = scene.constellationAt(dir);
        if (kind == K_BODY) {
            Ephemeris e = scene.ephemeris();
            title = Ephemeris.NAMES[index];
            if (index == Ephemeris.MOON) {
                lines.add("Distance : " + fmt(e.distance[index] * 6378, 0) + " km · éclairée à "
                        + Math.round(e.moonPhase * 100) + " %.");
            } else {
                lines.add("Distance : " + fmt(e.distance[index], 2) + " UA (" + fmt(e.distance[index] * 149.6, 0)
                        + " millions de km)" + (index != Ephemeris.SUN ? " · magnitude " + fmt(e.magnitude[index], 1) : "") + ".");
            }
            if (cons >= 0 && index != Ephemeris.SUN) {
                lines.add("Dans la constellation : " + scene.constellationName(cons) + ".");
            }
            lines.add(DeepSky.bodyAdvice(index));
            travel = StarScene.destinationOf(title);
            wiki = DeepSky.bodyWiki(index);
        } else if (kind == K_DSO) {
            DeepSky.Obj o = DeepSky.ALL[index];
            title = o.name;
            lines.add(o.type + " · magnitude " + fmt(o.mag, 1)
                    + (cons >= 0 ? " · " + scene.constellationName(cons) : "") + ".");
            lines.add(o.advice);
            wiki = o.wiki;
        } else if (kind == K_SHOWER) {
            Showers.Shower shw = Showers.ALL[index];
            long now = System.currentTimeMillis();
            title = "☄ " + shw.name;
            lines.add("Pluie d'étoiles filantes : " + Showers.status(shw, now) + ".");
            lines.add("Active du " + shw.period() + ", pic le " + shw.peak() + " : jusqu'à ~" + shw.zhr
                    + " météores par heure par ciel noir.");
            lines.add("Ces poussières viennent de " + shw.parent + ".");
            lines.add("Les étoiles filantes semblent partir de ce point (le radiant) mais traversent tout le ciel : "
                    + "regardez à 40-50° de lui, de préférence après minuit, loin des lumières, sans instrument.");
            wiki = shw.wiki;
        } else if (kind == K_STAR) {
            title = star.name;
            SkyInfo.Constellation c = constellation(scene, star.constellation);
            lines.add("Étoile de magnitude " + fmt(star.mag, 1)
                    + (c != null ? " · constellation " + c.fr + " (" + c.latin + ")" : "") + ".");
            if (star.mag < 1) {
                lines.add("Une des étoiles les plus brillantes du ciel.");
            }
            travel = StarScene.destinationOf(title);
            wiki = DeepSky.search(title + " étoile");
        } else {
            SkyInfo.Constellation c = scene.skyInfo().constellations.get(index);
            title = c.fr;
            lines.add("Nom latin : " + c.latin + " (génitif : " + c.genitive + ", abréviation " + c.abbr + ").");
            List<SkyInfo.Star> br = scene.skyInfo().brightest(c.abbr, 4);
            if (!br.isEmpty()) {
                StringBuilder sb = new StringBuilder("Étoiles principales : ");
                for (int i = 0; i < br.size(); i++) {
                    sb.append(i > 0 ? ", " : "").append(br.get(i).name).append(" (").append(fmt(br.get(i).mag, 1)).append(")");
                }
                lines.add(sb.append(".").toString());
            }
            wiki = DeepSky.search(c.fr + " constellation");
        }
        sh.title = title;
        sh.wiki = wiki;
        sh.travel = travel;
        sh.dir = dir;
        return sh;
    }

    public static SkyInfo.Constellation constellation(StarScene scene, String abbr) {
        for (SkyInfo.Constellation c : scene.skyInfo().constellations) {
            if (c.abbr.equals(abbr)) {
                return c;
            }
        }
        return null;
    }

    // --- Recherche d'un astre par son nom ---

    /** Résultat d'une recherche. */
    public static class Hit {
        public int kind, index;
        public SkyInfo.Star star;
    }

    /** Minuscules, sans accents ni ponctuation, « messier 31 » → « m31 ». */
    public static String norm(String t) {
        String n = java.text.Normalizer.normalize(t.toLowerCase(Locale.FRANCE), java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "").replaceAll("[^a-z0-9αβγδεζηθικλμνξοπρστυφχψω ]", " ");
        n = n.replaceAll("\\bmessier\\s*", "m").replaceAll("\\bm\\s+(\\d)", "m$1");
        return n.replaceAll("\\s+", " ").trim();
    }

    private static final java.util.Set<String> FILLERS = new java.util.HashSet<>(java.util.Arrays.asList(
            "le", "la", "les", "l", "de", "du", "des", "d", "un", "une", "etoile", "planete", "constellation",
            "montre", "moi", "trouve", "cherche", "ou", "est", "sont", "voir", "astre"));

    private static String strip(String n) {
        StringBuilder b = new StringBuilder();
        for (String w : n.split(" ")) {
            if (!FILLERS.contains(w)) {
                b.append(b.length() > 0 ? " " : "").append(w);
            }
        }
        return b.toString();
    }

    private static int levenshtein(String a, String b) {
        int[] prev = new int[b.length() + 1], cur = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) {
            prev[j] = j;
        }
        for (int i = 1; i <= a.length(); i++) {
            cur[0] = i;
            for (int j = 1; j <= b.length(); j++) {
                int c = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                cur[j] = Math.min(Math.min(cur[j - 1] + 1, prev[j] + 1), prev[j - 1] + c);
            }
            int[] t = prev;
            prev = cur;
            cur = t;
        }
        return prev[b.length()];
    }

    /** Ressemblance entre ce qui a été dit et un nom (0 = rien à voir). */
    private static int score(String q, String qs, String name) {
        String n = norm(name), ns = strip(n);
        if (n.isEmpty()) {
            return 0;
        }
        if (n.equals(q)) {
            return 100;
        }
        if (!ns.isEmpty() && ns.equals(qs)) {
            return 95;
        }
        if (qs.length() >= 4 && (ns.contains(qs) || (ns.length() >= 4 && qs.contains(ns)))) {
            return 70;
        }
        if (qs.length() >= 4 && !ns.isEmpty()) {
            int d = levenshtein(qs, ns);
            if (d <= Math.max(1, ns.length() / 5)) {
                return 60 - d * 5;
            }
        }
        return 0;
    }

    /** Astre le plus ressemblant aux phrases reconnues, ou null. */
    public static Hit search(StarScene scene, List<String> results) {
        if (results == null || results.isEmpty()) {
            return null;
        }
        int bestScore = 0, bestKind = K_NONE, bestIndex = -1;
        SkyInfo.Star bestStar = null;
        for (String r : results) {
            String q = norm(r), qs = strip(q);
            for (int i = 0; i < Ephemeris.COUNT; i++) {
                int sc = score(q, qs, Ephemeris.NAMES[i]) + 3;
                if (sc > 3 && sc > bestScore) {
                    bestScore = sc; bestKind = K_BODY; bestIndex = i; bestStar = null;
                }
            }
            for (int i = 0; i < DeepSky.ALL.length; i++) {
                DeepSky.Obj o = DeepSky.ALL[i];
                int sc = Math.max(score(q, qs, o.name), 0) + 2;
                for (String al : o.aliases.split(" ")) {
                    if (al.length() >= 2 && (q.equals(al) || qs.equals(al) || (al.length() >= 3 && qs.contains(al) && al.startsWith("m")))) {
                        sc = Math.max(sc, 90);
                    }
                }
                if (sc > 2 && sc > bestScore) {
                    bestScore = sc; bestKind = K_DSO; bestIndex = i; bestStar = null;
                }
            }
            for (int i = 0; i < Showers.ALL.length; i++) {
                int sc = score(q, qs, Showers.ALL[i].name) + 2;
                if (sc > 2 && sc > bestScore) {
                    bestScore = sc; bestKind = K_SHOWER; bestIndex = i; bestStar = null;
                }
            }
            List<SkyInfo.Constellation> cs = scene.skyInfo().constellations;
            for (int i = 0; i < cs.size(); i++) {
                int sc = Math.max(score(q, qs, cs.get(i).fr), score(q, qs, cs.get(i).latin)) + 1;
                if (sc > 1 && sc > bestScore) {
                    bestScore = sc; bestKind = K_CONST; bestIndex = i; bestStar = null;
                }
            }
            for (SkyInfo.Star st : scene.skyInfo().stars) {
                int sc = score(q, qs, st.name);
                if (sc > bestScore) {
                    bestScore = sc; bestKind = K_STAR; bestStar = st;
                }
            }
        }
        if (bestScore < 50) {
            return null;
        }
        Hit h = new Hit();
        h.kind = bestKind;
        h.index = bestIndex;
        h.star = bestStar;
        return h;
    }

    // --- Visite guidée ---

    public static class TourItem {
        public final int kind, index, priority;
        public final String name, label;

        TourItem(int kind, int index, int priority, String name, String label) {
            this.kind = kind;
            this.index = index;
            this.priority = priority;
            this.name = name;
            this.label = label;
        }
    }

    private static final int[] BODY_PRIORITY = {0, 9, 5, 8, 8, 10, 10, 4, 3, 0};

    /** Les plus beaux objets au-dessus de l'horizon maintenant, du plus spectaculaire au moins (9 au plus). */
    public static List<TourItem> tour(StarScene scene) {
        scene.refreshSky();
        List<TourItem> tour = new ArrayList<>();
        float sunAlt = scene.localOf(scene.ephemeris().dir[Ephemeris.SUN])[0];
        for (int i = Ephemeris.MOON; i <= Ephemeris.NEPTUNE; i++) {
            float[] la = scene.localOf(scene.ephemeris().dir[i]);
            if (la[0] > (i == Ephemeris.MERCURY ? 4 : 12) && (sunAlt < -4 || i <= Ephemeris.VENUS)) {
                tour.add(new TourItem(K_BODY, i, BODY_PRIORITY[i], Ephemeris.NAMES[i],
                        Ephemeris.NAMES[i] + (i == Ephemeris.MOON ? " · satellite" : " · planète") + " · hauteur " + Math.round(la[0]) + "° " + cardinal(la[1])));
            }
        }
        for (int i = 0; i < DeepSky.ALL.length; i++) {
            DeepSky.Obj o = DeepSky.ALL[i];
            float[] la = scene.localOf(o.dir());
            // Ciel profond : nuit noire (Soleil à -12°), ou au crépuscule pour les plus brillants
            boolean dark = sunAlt < -12 || (sunAlt < -6 && o.mag < 4.5f);
            if (la[0] > 15 && dark) {
                tour.add(new TourItem(K_DSO, i, o.priority, o.name,
                        o.name + " · " + o.type.toLowerCase(Locale.FRANCE) + " · hauteur " + Math.round(la[0]) + "° " + cardinal(la[1])));
            }
        }
        // Pluie d'étoiles filantes près de son pic, radiant levé, de nuit
        long now = System.currentTimeMillis();
        for (int i = 0; i < Showers.ALL.length; i++) {
            Showers.Shower sh = Showers.ALL[i];
            float[] la = scene.localOf(sh.dir());
            if (sh.active(now) && Math.abs(sh.daysFromPeak(now)) <= 3 && la[0] > 10 && sunAlt < -12) {
                tour.add(new TourItem(K_SHOWER, i, sh.zhr >= 50 ? 10 : 7, sh.name,
                        "☄ " + sh.name + " · étoiles filantes · radiant à " + Math.round(la[0]) + "° " + cardinal(la[1])));
            }
        }
        tour.sort((x, y) -> y.priority - x.priority);
        while (tour.size() > 9) {
            tour.remove(tour.size() - 1);
        }
        return tour;
    }

    /** Phrase d'explication sous la liste de la visite guidée. */
    public static String tourSubtitle(StarScene scene, List<TourItem> tour) {
        float sunAlt = scene.localOf(scene.ephemeris().dir[Ephemeris.SUN])[0];
        return sunAlt > -6 ? "Le ciel est encore clair : seuls les astres brillants sont proposés."
                : tour.isEmpty() ? "Rien de remarquable au-dessus de l'horizon pour l'instant."
                : "Choisissez un objet : un repère vous guide jusqu'à lui.";
    }
}
