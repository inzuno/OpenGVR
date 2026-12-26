package org.opengvr.bino;

import org.opengvr.core.Heading;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Recherche d'un lieu par son nom et texte des fiches, communs aux deux applis. */
final class Finder {
    private Finder() {
    }

    static String plain(String s) {
        return Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}+", "").toLowerCase(Locale.FRANCE)
                .replaceAll("[^a-z0-9]+", " ").trim();
    }

    /** Lieux correspondant à la demande, les meilleurs d'abord (nom exact, début du nom, puis morceau). */
    static List<Place> search(Panorama p, String query, int max) {
        List<Place> exact = new ArrayList<>(), start = new ArrayList<>(), part = new ArrayList<>();
        String q = plain(query);
        if (p == null || q.isEmpty()) {
            return exact;
        }
        int kind = kindOf(q);
        if (kind >= 0) {
            // « lac », « cascades », « sentier » : tous ceux du coin, d'abord ceux que l'on voit
            for (Place x : near(p, 1 << kind, "", 1000)) {
                (x.visible ? exact : start).add(x);
            }
            exact.addAll(start);
            return exact.size() > max ? new ArrayList<>(exact.subList(0, max)) : exact;
        }
        for (Place x : p.places) {
            String n = plain(x.name);
            if (n.equals(q)) {
                exact.add(x);
            } else if (n.startsWith(q)) {
                start.add(x);
            } else if ((" " + n).contains(" " + q)) {
                part.add(x);
            }
        }
        exact.addAll(start);
        exact.addAll(part);
        return exact.size() > max ? new ArrayList<>(exact.subList(0, max)) : exact;
    }

    private static final String[][] WORDS = {{"sommet", "montagne", "pic"}, {"col"}, {"ville", "village"}, {"lac", "etang"}, {"chateau", "fort"},
            {"eglise", "chapelle"}, {"tour", "antenne"}, {"eolienne"}, {"phare", "ile"}, {"refuge"}, {"glacier"}, {"barrage", "pont"},
            {"cascade", "chute d eau"}, {"escalade", "mur d escalade", "site d escalade", "via ferrata", "falaise"},
            {"point de vue", "belvedere", "panorama"}, {"riviere", "ruisseau", "fleuve", "cours d eau"},
            {"sentier", "randonnee", "chemin", "chemin de randonnee", "sentier de randonnee"}};

    /** Famille dont la demande (déjà simplifiée) est le nom, au singulier ou au pluriel, ou -1. */
    static int kindOf(String q) {
        String s = (" " + q + " ").replaceAll("[sx] ", " ").replaceAll("^ (un|une|le|la|de|du) ", " ").trim();
        for (int i = 0; i < WORDS.length; i++) {
            for (String w : WORDS[i]) {
                if (s.equals((" " + w + " ").replaceAll("[sx] ", " ").trim())) {
                    return i;
                }
            }
        }
        return -1;
    }

    /** Lieux des familles demandées, du plus proche au plus lointain (une seule fois chaque rivière ou sentier). */
    static List<Place> near(Panorama p, int kinds, String query, int max) {
        List<Place> l = new ArrayList<>();
        java.util.Set<String> seen = new java.util.HashSet<>();
        String q = plain(query);
        for (Place x : p == null ? new ArrayList<Place>() : p.places) {
            if ((kinds >> x.kind & 1) != 0 && (q.isEmpty() || (" " + plain(x.name)).contains(" " + q))
                    && (!x.isLine() || seen.add(x.kind + x.name))) {
                l.add(x);
            }
        }
        l.sort((a, b) -> Double.compare(a.closest(), b.closest()));
        return l.size() > max ? new ArrayList<>(l.subList(0, max)) : l;
    }

    /** {visibles, connus} pour chaque famille. */
    static int[][] count(Panorama p) {
        int[][] n = new int[Place.KINDS][2];
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (Place x : p == null ? new ArrayList<Place>() : p.places) {
            if (!x.isLine() || seen.add(x.kind + x.name)) {
                n[x.kind][0] += x.visible ? 1 : 0;
                n[x.kind][1]++;
            }
        }
        return n;
    }

    static List<String> lines(Place p) {
        List<String> l = new ArrayList<>();
        if (p.isLine()) {
            l.add(p.what.substring(0, 1).toUpperCase(Locale.FRANCE) + p.what.substring(1) + ".");
            l.add(p.nearest < 40 ? "Vous y êtes." : "Au plus près : " + Place.km(p.nearest) + " vers " + direction(p.nearestAz) + ".");
            l.add(p.visible ? "Visible vers " + direction(p.az) + " (" + Math.round(p.az) % 360 + "°), à " + Place.km(p.dist) + "."
                    : "Caché d'ici, derrière le relief.");
            return l;
        }
        l.add(p.what.substring(0, 1).toUpperCase(Locale.FRANCE) + p.what.substring(1) + ", à " + Place.km(p.dist)
                + " vers " + direction(p.az) + " (" + Math.round(p.az) % 360 + "°).");
        if (p.kind == Place.TOWN && p.population > 0) {
            l.add(String.format(Locale.FRANCE, "%,d habitants, ", p.population).replace(' ', ' ')
                    + Place.metres(p.alt) + " d'altitude.");
        } else {
            l.add("Altitude : " + Place.metres(p.alt) + ".");
        }
        l.add(p.visible ? String.format(Locale.FRANCE, "Hauteur apparente : %+.1f°.", p.el)
                : "Caché d'ici, derrière le relief.");
        return l;
    }

    private static String direction(double az) {
        String[] n = {"le nord", "le nord-est", "l'est", "le sud-est", "le sud", "le sud-ouest", "l'ouest", "le nord-ouest"};
        return n[(int) Math.floor(((az + 22.5) % 360) / 45)];
    }

    /** Page Wikipédia du lieu, ou null. */
    static String wiki(Place p) {
        int i = p.wiki.indexOf(':');
        if (i > 0) {
            return "https://" + p.wiki.substring(0, i) + ".wikipedia.org/wiki/"
                    + android.net.Uri.encode(p.wiki.substring(i + 1).replace(' ', '_'));
        }
        return p.wiki.matches("Q\\d+") ? "https://www.wikidata.org/wiki/Special:GoToLinkedPage/frwiki/" + p.wiki : null;
    }

    /** « Mont Blanc · 12° à droite, 3° plus haut ». */
    static String guide(BinoScene s) {
        Place t = s.target;
        if (t == null) {
            return null;
        }
        if (s.targetCentered) {
            return "🎯 " + t.name + (t.visible ? "" : " (caché par le relief)");
        }
        int a = Math.round(Math.abs(s.targetTurn)), b = Math.round(Math.abs(s.targetRise));
        String r = (s.targetTurn < 0 ? "‹ " : "") + t.name;
        if (a > 0) {
            r += " · " + a + "° à " + (s.targetTurn < 0 ? "gauche" : "droite");
        }
        if (b > 1) {
            r += " · " + b + "° plus " + (s.targetRise > 0 ? "haut" : "bas");
        }
        return r + (s.targetTurn < 0 ? "" : " ›");
    }

    /** Compte rendu d'un recalage. */
    static String corrected(float[] change, Heading h) {
        String s = String.format(Locale.FRANCE, "Recalé : cap %+.1f°, hauteur %+.1f°", change[0], change[1]);
        if (h.landmarks() > 1 && Math.abs(change[0]) > 4 * change[2] + 2) {
            return s + "\nÉcart inhabituel : était-ce bien le bon lieu ?";
        }
        return h.landmarks() == 1 ? s + "\nUn 2e amer, dans une autre direction, corrige aussi la dérive"
                : s + String.format(Locale.FRANCE, "\nDérive compensée : %.1f° par minute", Math.abs(h.drift()));
    }
}
