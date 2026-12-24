package org.opengvr.star;

import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** Matériel d'observation de l'utilisateur, et champ couvert par chaque montage. */
final class Gear {
    static final int CAMERA = 0, LENS = 1, SCOPE = 2, EYEPIECE = 3;
    static final String[] KIND = {"boîtier", "objectif", "télescope ou lunette", "oculaire"};

    /** Capteurs courants : largeur et hauteur en millimètres. */
    static final String[] SENSORS = {"Plein format (24 × 36)", "APS-C (Sony, Nikon, Fuji, Pentax)", "APS-C Canon", "Micro 4/3",
            "1 pouce", "Moyen format (44 × 33)", "Autre : dimensions à saisir"};
    static final float[][] SENSOR = {{36, 24}, {23.5f, 15.6f}, {22.3f, 14.9f}, {17.3f, 13}, {13.2f, 8.8f}, {43.8f, 32.9f}};

    /** Boîtier : largeur, hauteur du capteur. Objectif : focales mini, maxi. Télescope : diamètre, focale. Oculaire : focale, champ apparent. */
    static final class Item {
        int kind;
        String name = "";
        float a, b;
    }

    /** Montage choisi : boîtier + objectif, boîtier + télescope, ou télescope + oculaire. */
    static final class Setup {
        Item camera, lens, scope, eyepiece;

        String name() {
            if (eyepiece != null) return scope.name + " + " + eyepiece.name;
            return camera.name + " + " + (lens != null ? lens.name : scope.name);
        }
    }

    final List<Item> items = new ArrayList<>();
    private final SharedPreferences prefs;
    /** Rang du montage dans setups(), ou -1. */
    int chosen = -1;
    float focal = 50, barlow = 1;
    boolean upright;

    Gear(SharedPreferences p) {
        prefs = p;
        reload();
    }

    void reload() {
        SharedPreferences p = prefs;
        items.clear();
        try {
            JSONArray a = new JSONArray(p.getString("starar_gear", "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                Item t = new Item();
                t.kind = Math.max(0, Math.min(3, o.getInt("k")));
                t.name = o.getString("n");
                t.a = (float) o.getDouble("a");
                t.b = (float) o.getDouble("b");
                if (t.a > 0 && t.b > 0) items.add(t);
            }
        } catch (Exception ignored) {
            // liste illisible : on repart de zéro
        }
        chosen = p.getInt("starar_setup", -1);
        focal = p.getFloat("starar_focal", 50);
        barlow = p.getFloat("starar_barlow", 1);
        upright = p.getBoolean("starar_upright", false);
        if (chosen >= setups().size()) chosen = -1;
    }

    void save() {
        JSONArray a = new JSONArray();
        try {
            for (Item t : items) a.put(new JSONObject().put("k", t.kind).put("n", t.name).put("a", t.a).put("b", t.b));
        } catch (org.json.JSONException ignored) {
        }
        prefs.edit().putString("starar_gear", a.toString()).putInt("starar_setup", chosen).putFloat("starar_focal", focal)
                .putFloat("starar_barlow", barlow).putBoolean("starar_upright", upright).apply();
    }

    List<Item> of(int kind) {
        List<Item> l = new ArrayList<>();
        for (Item t : items) if (t.kind == kind) l.add(t);
        return l;
    }

    /** Tous les montages possibles avec le matériel enregistré. */
    List<Setup> setups() {
        List<Setup> l = new ArrayList<>();
        for (Item c : of(CAMERA)) for (Item o : of(LENS)) l.add(setup(c, o, null, null));
        for (Item c : of(CAMERA)) for (Item s : of(SCOPE)) l.add(setup(c, null, s, null));
        for (Item s : of(SCOPE)) for (Item e : of(EYEPIECE)) l.add(setup(null, null, s, e));
        return l;
    }

    private static Setup setup(Item c, Item l, Item s, Item e) {
        Setup u = new Setup();
        u.camera = c;
        u.lens = l;
        u.scope = s;
        u.eyepiece = e;
        return u;
    }

    Setup current() {
        List<Setup> l = setups();
        return chosen >= 0 && chosen < l.size() ? l.get(chosen) : null;
    }

    /** Garde le même montage quand la liste change (ajout ou suppression de matériel). */
    void keep(Setup before) {
        chosen = -1;
        if (before == null) return;
        List<Setup> l = setups();
        for (int i = 0; i < l.size(); i++) {
            Setup s = l.get(i);
            if (s.camera == before.camera && s.lens == before.lens && s.scope == before.scope && s.eyepiece == before.eyepiece) chosen = i;
        }
    }

    /** Focale réellement utilisée (mm). */
    float focal(Setup s) {
        return s.lens != null ? Math.max(s.lens.a, Math.min(s.lens.b, focal)) : s.scope.b * barlow;
    }

    float magnification(Setup s) {
        return s.scope.b * barlow / s.eyepiece.a;
    }

    /** Champ couvert (degrés) : largeur et hauteur ; les deux sont égales pour un oculaire (champ rond). */
    float[] field(Setup s) {
        if (s.eyepiece != null) {
            float f = s.eyepiece.b / magnification(s);
            return new float[]{f, f};
        }
        float f = focal(s), w = angle(s.camera.a, f), h = angle(s.camera.b, f);
        return upright ? new float[]{h, w} : new float[]{w, h};
    }

    private static float angle(float size, float focal) {
        return (float) Math.toDegrees(2 * Math.atan(size / 2 / focal));
    }

    /** Focale qui donnerait le même champ en plein format (rapport des diagonales). */
    float equivalent(Setup s) {
        return focal(s) * 43.267f / (float) Math.hypot(s.camera.a, s.camera.b);
    }

    static String degrees(float d) {
        return d >= 1 ? SkyGuide.fmt(d, 1) + "°" : d * 60 >= 1 ? SkyGuide.fmt(d * 60, d * 60 < 10 ? 1 : 0) + "′" : Math.round(d * 3600) + "″";
    }

    /** Résumé : champ, puis focale équivalente ou grossissement et pupille de sortie. */
    String describe(Setup s) {
        float[] f = field(s);
        if (s.eyepiece != null) {
            float g = magnification(s);
            return "champ " + degrees(f[0]) + " · grossissement ×" + Math.round(g) + " · pupille " + SkyGuide.fmt(s.scope.a / g, 1) + " mm";
        }
        return "champ " + degrees(f[0]) + " × " + degrees(f[1]) + " · " + Math.round(focal(s)) + " mm (équiv. " + Math.round(equivalent(s)) + " mm)"
                + (s.scope != null ? " · f/" + SkyGuide.fmt(s.scope.b * barlow / s.scope.a, 1) : "");
    }
}
