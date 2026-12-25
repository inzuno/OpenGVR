package org.opengvr.anato;

import android.content.Context;

import org.json.JSONObject;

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
        /** Fiche du chat ; écrite pour l'application ; tracé ajouté au modèle. */
        boolean cat, own, schema, dog, moved;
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

    /** Page d'explication d'un système du corps. */
    static final class Page {
        String title, text, page;
    }

    final Page[] human, cat, dog;
    final List<Race> races, dogs;

    Texts(Context c) throws Exception {
        JSONObject s = new JSONObject(Race.read(c, "systemes.json"));
        human = pages(s.getJSONArray("humain"));
        cat = pages(s.getJSONArray("chat"));
        dog = pages(s.getJSONArray("chien"));
        races = Race.all(c, false);
        dogs = Race.all(c, true);
        add(new JSONObject(Race.read(c, "textes.json")), false);
        add(new JSONObject(Race.read(c, "textes_chat.json")), true);
        add(new JSONObject(Race.read(c, "textes_chien.json")), true);
    }

    private static Page[] pages(org.json.JSONArray a) throws Exception {
        Page[] r = new Page[a.length()];
        for (int i = 0; i < r.length; i++) {
            JSONObject o = a.getJSONObject(i);
            r[i] = new Page();
            r[i].title = o.getString("n");
            r[i].text = o.getString("t");
            r[i].page = o.isNull("w") ? null : o.getString("w");
        }
        return r;
    }

    Page system(Body b, int s) {
        return (b.who == Body.DOG ? dog : b.animal() ? cat : human)[s];
    }

    List<Race> races(int who) {
        return who == Body.DOG ? dogs : races;
    }

    /** Race montrée, ou null pour un humain. */
    Race race(int who, String name) {
        if (who < Body.CAT) return null;
        for (Race r : races(who)) if (r.name.equals(name)) return r;
        return races(who).get(0);
    }

    /** D'où vient le texte de la fiche. */
    static String source(Entry e) {
        if (e.cat) {
            String t = e.schema ? "Tracé schématique, absent du modèle d'origine. " : e.moved ? "Forme reprise du modèle de chat et adaptée au chien. " : "";
            if (e.dog) return t + (e.own ? "Fiche rédigée pour " + BuildConfig.APP + "." : "Texte : fiches vétérinaires de Z-Anatomy et VetAgro Sup (CC BY-SA), écrites pour le chat.");
            return t + (e.own ? "Fiche rédigée pour " + BuildConfig.APP + "." : "Texte : Anatomie du chat, Z-Anatomy et VetAgro Sup (CC BY-SA).");
        }
        String src = e.translated ? "Texte traduit automatiquement de la Wikipédia en anglais (CC BY-SA)." : e.page != null && !e.near && !e.text.isEmpty() ? "Texte : Wikipédia (CC BY-SA)." : "";
        if (e.near && e.page != null) src += (src.isEmpty() ? "" : " ") + "Page la plus proche : " + e.page + ".";
        return src;
    }

    private void add(JSONObject j, boolean cat) throws Exception {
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
            x.cat = cat;
            x.dog = k.startsWith("CHIEN:");
            x.moved = e.optInt("r", 0) == 1;
            x.own = e.optInt("m", 0) == 1;
            x.schema = e.optInt("s", 0) == 1;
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

    static String url(String page) {
        return "https://fr.wikipedia.org/wiki/" + android.net.Uri.encode(page.replace(' ', '_'));
    }

    /** Structures dont le nom contient tous les mots cherchés ; les noms qui commencent pareil d'abord. */
    List<Body.Part> search(Body b, String q) {
        q = " " + plain(q) + " ";
        if (b.animal()) for (String[] c : COMMON_CAT) if (b.who == Body.CAT || !c[0].equals("truffe")) q = q.replace(" " + c[0] + " ", " " + c[1] + " ");
        for (String[] c : COMMON) q = q.replace(" " + c[0] + " ", " " + c[1] + " ");
        String[] w = q.trim().split(" ");
        List<Body.Part> r = new ArrayList<>(), other = new ArrayList<>();
        if (w[0].isEmpty()) return r;
        for (Body.Part p : b.parts) {
            if (Model.first(b.who) > 0 && Model.furry(p)) continue;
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

    private static final String[][] COMMON_CAT = {{"moustache", "vibrisses"}, {"moustaches", "vibrisses"}, {"griffes", "griffe"}, {"foie", "lobe hepatique"}, {"coeur", "ventricule"}, {"cerveau", "telencephale"}, {"oeil", "bulbe oculaire"}, {"yeux", "bulbe oculaire"}, {"oreille", "auricule"}, {"oreilles", "auricule"},
            {"truffe", "nez"}, {"coussinets", "coussinet"}, {"sciatique", "ischiatique"}, {"surrenales", "surrenale"}, {"gros intestin", "gros intestin"}, {"intestin grele", "jejunum"}, {"amygdales", "tonsille"}, {"amygdale", "tonsille"}, {"crocs", "canine"}, {"croc", "canine"}, {"canines", "canine"}, {"ergot", "premier doigt de la main"}, {"hanche", "os coxal"}, {"fesse", "gluteal"}, {"fesses", "gluteal"}, {"poils", "poils"}};

    /** Noms courants -> noms anatomiques. */
    private static final String[][] COMMON = {{"rotule", "patella"}, {"omoplate", "scapula"}, {"cubitus", "ulna"}, {"perone", "fibula"}, {"amygdales", "tonsille palatine"}, {"amygdale", "tonsille palatine"},
            {"mollet", "gastrocnemien"}, {"mollets", "gastrocnemien"}, {"fesse", "glutea"}, {"fesses", "glutea"}, {"fessier", "glutea"}, {"abdos", "droit de l abdomen"}, {"abdominaux", "droit de l abdomen"},
            {"achille", "calcane"}, {"machoire", "mandibule"}, {"talon", "calcaneus"}, {"gorge", "pharynx"}, {"cheville", "talus"}, {"quadriceps", "vaste"}, {"pectoraux", "grand pectoral"},
            {"ischio jambiers", "biceps femoral"}, {"dorsaux", "grand dorsal"}, {"hanche", "coxal"}, {"bassin", "coxal"}, {"gros intestin", "colon"}, {"intestin grele", "jejunum"}, {"ganglion", "noeud"}, {"ganglions", "noeud"},
            {"pomme d adam", "cartilage thyroide"}, {"trompe de fallope", "trompe uterine"}, {"trompes", "trompe"}, {"surrenales", "surrenale"}, {"plexus solaire", "coeliaque"}, {"moelle epiniere", "moelle"},
            {"bronches", "bronche"}, {"poumons", "poumon"}, {"reins", "rein"}, {"ovaires", "ovaire"}, {"testicules", "testicule"}, {"cotes", "cote"}, {"vertebres", "vertebre"}, {"dents", "dent"}, {"yeux", "oeil"}, {"intestin", "jejunum"}, {"intestins", "jejunum"}, {"molaires", "molaire"}};
}
