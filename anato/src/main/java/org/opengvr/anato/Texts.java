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
        String plain;
    }

    private final Map<String, Entry> all = new HashMap<>();
    private static final Entry NONE = new Entry();

    static {
        NONE.name = "Structure";
        NONE.text = "";
        NONE.plain = "structure";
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
        String[] w = plain(q).split(" ");
        List<Body.Part> r = new ArrayList<>();
        if (w[0].isEmpty()) return r;
        for (Body.Part p : b.parts) {
            String t = " " + of(p).plain + (p.side == 1 ? " gauche" : p.side == 2 ? " droit droite" : "");
            boolean ok = true;
            for (String x : w) ok &= t.contains(" " + x) || x.length() > 3 && t.contains(x);
            if (ok) r.add(p);
        }
        String first = w[0];
        r.sort((x, y) -> {
            String a = of(x).plain, c = of(y).plain;
            int i = a.startsWith(first) ? 0 : 1, j = c.startsWith(first) ? 0 : 1;
            if (i != j) return i - j;
            if (a.length() != c.length()) return a.length() - c.length();
            int k = a.compareTo(c);
            return k != 0 ? k : x.side - y.side;
        });
        return r;
    }
}
