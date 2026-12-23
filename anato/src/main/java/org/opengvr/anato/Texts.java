package org.opengvr.anato;

import android.content.Context;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Noms français et latins, descriptions et pages Wikipédia. */
final class Texts {
    static final class Entry {
        String name, latin, text, page;
        /** Page de la structure la plus proche, faute de page propre ; texte traduit automatiquement. */
        boolean near, translated;
        String plain, more;
    }

    private final Map<String, Entry> all = new HashMap<>();
    private static final Entry NONE = new Entry();

    static {
        NONE.name = "Structure";
        NONE.text = "";
        NONE.plain = "structure";
        NONE.more = "";
    }

    Texts(Context c) throws Exception {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        try (InputStream in = c.getAssets().open("textes.json")) {
            byte[] b = new byte[65536];
            for (int n; (n = in.read(b)) > 0; ) o.write(b, 0, n);
        }
        JSONObject j = new JSONObject(new String(o.toByteArray(), StandardCharsets.UTF_8));
        for (java.util.Iterator<String> it = j.keys(); it.hasNext(); ) {
            String k = it.next();
            JSONObject e = j.getJSONObject(k);
            Entry x = new Entry();
            x.name = e.getString("f");
            x.latin = e.optString("l", null);
            x.text = e.optString("t", "");
            x.page = e.isNull("w") ? null : e.optString("w", null);
            x.near = e.optInt("p", 0) == 1;
            x.translated = e.optInt("a", 0) == 1;
            x.plain = plain(x.name + " " + (x.latin == null ? "" : x.latin));
            // Début du texte : contient souvent l'ancien nom ou le nom courant
            x.more = plain((x.near || x.page == null ? "" : x.page + " ") + (x.near ? "" : x.text.substring(0, Math.min(170, x.text.length()))));
            all.put(k, x);
        }
    }

    static String plain(String s) {
        return Normalizer.normalize(s.toLowerCase(Locale.FRENCH).replace("œ", "oe").replace("æ", "ae"), Normalizer.Form.NFD).replaceAll("\\p{M}", "").replaceAll("[^a-z0-9 ]", " ").replaceAll(" +", " ").trim();
    }

    Entry of(Body.Part p) {
        Entry e = all.get(p.key);
        return e == null ? NONE : e;
    }

    static String side(Body.Part p) {
        return p.side == 1 ? "côté gauche" : p.side == 2 ? "côté droit" : "";
    }

    String title(Body.Part p) {
        String s = of(p).name;
        return p.side == 0 ? s : s + " · " + (p.side == 1 ? "gauche" : "droite");
    }

    static String url(Entry e) {
        return "https://fr.wikipedia.org/wiki/" + android.net.Uri.encode(e.page.replace(' ', '_'));
    }

    /** Structures dont le nom contient tous les mots cherchés ; les noms qui commencent pareil d'abord. */
    List<Body.Part> search(Body b, String q) {
        q = " " + plain(q) + " ";
        for (String[] c : COMMON) q = q.replace(" " + c[0] + " ", " " + c[1] + " ");
        String[] w = q.trim().split(" ");
        List<Body.Part> r = new ArrayList<>(), other = new ArrayList<>();
        if (w[0].isEmpty()) return r;
        for (Body.Part p : b.parts) {
            String t = " " + of(p).plain + (p.side == 1 ? " gauche" : p.side == 2 ? " droit droite" : "");
            if (has(t, w)) r.add(p);
            else if (has(t + " " + of(p).more, w)) other.add(p);
        }
        String first = w[0];
        java.util.Comparator<Body.Part> order = (x, y) -> {
            String a = of(x).plain, c = of(y).plain;
            int i = a.startsWith(first) ? 0 : 1, j = c.startsWith(first) ? 0 : 1;
            if (i != j) return i - j;
            if (a.length() != c.length()) return a.length() - c.length();
            int k = a.compareTo(c);
            return k != 0 ? k : x.side - y.side;
        };
        r.sort(order);
        other.sort(order);
        r.addAll(other);
        return r;
    }

    private static boolean has(String t, String[] w) {
        for (String x : w) if (!(t.contains(" " + x) || x.length() > 3 && t.contains(x))) return false;
        return true;
    }

    /** Noms courants -> noms anatomiques. */
    private static final String[][] COMMON = {{"rotule", "patella"}, {"omoplate", "scapula"}, {"cubitus", "ulna"}, {"perone", "fibula"}, {"amygdales", "tonsille palatine"}, {"amygdale", "tonsille palatine"},
            {"mollet", "gastrocnemien"}, {"mollets", "gastrocnemien"}, {"fesse", "glutea"}, {"fesses", "glutea"}, {"fessier", "glutea"}, {"abdos", "droit de l abdomen"}, {"abdominaux", "droit de l abdomen"},
            {"achille", "calcane"}, {"machoire", "mandibule"}, {"talon", "calcaneus"}, {"gorge", "pharynx"}, {"cheville", "talus"}, {"quadriceps", "vaste"}, {"pectoraux", "grand pectoral"},
            {"ischio jambiers", "biceps femoral"}, {"dorsaux", "grand dorsal"}, {"hanche", "coxal"}, {"bassin", "coxal"}, {"gros intestin", "colon"}, {"intestin grele", "jejunum"}, {"ganglion", "noeud"}, {"ganglions", "noeud"},
            {"pomme d adam", "cartilage thyroide"}, {"trompe de fallope", "trompe uterine"}, {"trompes", "trompe"}, {"surrenales", "surrenale"}, {"plexus solaire", "coeliaque"}, {"moelle epiniere", "moelle"},
            {"bronches", "bronche"}, {"poumons", "poumon"}, {"reins", "rein"}, {"ovaires", "ovaire"}, {"testicules", "testicule"}, {"cotes", "cote"}, {"vertebres", "vertebre"}, {"dents", "dent"}, {"yeux", "oeil"}, {"intestin", "jejunum"}, {"intestins", "jejunum"}, {"molaires", "molaire"}};
}
