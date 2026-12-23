package org.opengvr.exo;

import android.content.SharedPreferences;

import java.util.Calendar;
import java.util.Random;

/** Progression enregistrée : missions, défis, scores, fragments, arsenal. */
final class Profile {
    final SharedPreferences p;

    Profile(SharedPreferences prefs) {
        p = prefs;
    }

    int get(String k, int def) {
        return p.getInt("exo_" + k, def);
    }

    void set(String k, int v) {
        p.edit().putInt("exo_" + k, v).apply();
    }

    boolean done(int mission) {
        return (get("m" + mission, 0) & 8) != 0;
    }

    boolean unlocked(int mission) {
        return mission == 0 || done(mission - 1) || get("tout", 0) == 1;
    }

    /** Défis réussis (bits 0 à 2). */
    int stars(int mission) {
        return get("m" + mission, 0) & 7;
    }

    int totalStars() {
        int n = 0;
        for (int i = 0; i < Missions.CAMPAIGN.length; i++) n += Integer.bitCount(stars(i));
        return n;
    }

    int fragments() {
        return get("fragments", 0);
    }

    boolean owned(int weapon) {
        return Weapons.ALL[weapon].price == 0 || get("arme" + weapon, 0) == 1;
    }

    int up(int weapon, int axis) {
        return get("up" + weapon + "_" + axis, 0);
    }

    int suit(int i) {
        return get("suit" + i, 0);
    }

    int[] loadout() {
        int[] l = new int[3];
        int n = 0;
        for (int i = 0; i < 3; i++) {
            int w = get("place" + i, i == 0 ? 0 : -1);
            if (w >= 0 && owned(w)) l[n++] = w;
        }
        if (n == 0) return new int[]{0};
        return java.util.Arrays.copyOf(l, n);
    }

    boolean carried(int weapon) {
        for (int w : loadout()) if (w == weapon) return true;
        return false;
    }

    /** Emporte ou range une arme (trois au plus, une au moins). */
    void toggle(int weapon) {
        int[] l = loadout();
        java.util.List<Integer> n = new java.util.ArrayList<>();
        for (int w : l) if (w != weapon) n.add(w);
        if (n.size() == l.length) {
            if (n.size() >= 3) n.remove(2);
            n.add(weapon);
        }
        if (n.isEmpty()) return;
        for (int i = 0; i < 3; i++) set("place" + i, i < n.size() ? n.get(i) : -1);
    }

    boolean buy(int price) {
        if (fragments() < price) return false;
        set("fragments", fragments() - price);
        return true;
    }

    Sim.Config config(int difficulty) {
        Sim.Config c = new Sim.Config();
        c.difficulty = difficulty;
        c.loadout = loadout();
        for (int w = 0; w < Weapons.COUNT; w++) for (int a = 0; a < 3; a++) c.up[w][a] = up(w, a);
        for (int i = 0; i < 6; i++) c.suit[i] = suit(i);
        c.seed = System.nanoTime();
        return c;
    }

    // --- Fin de partie ---

    static class Result {
        boolean win, record;
        int stars, newStars, reward;
        long score;
        String grade = "";
        boolean[] met = new boolean[3];
    }

    Result finish(Sim s, Director d, int mission) {
        Result r = new Result();
        r.score = s.score;
        r.win = !s.over;
        SharedPreferences.Editor e = p.edit();
        for (int i = 0; i < Sim.TYPES; i++) if (s.killsBy[i] > 0) e.putInt("exo_tues" + i, get("tues" + i, 0) + s.killsBy[i]);
        if (d.mode == Director.CAMPAIGN && r.win) {
            Missions.Mission m = Missions.CAMPAIGN[mission];
            int bits = 8, was = get("m" + mission, 0);
            for (int i = 0; i < 3; i++) if (Missions.challengeMet(m.challengeKind[i], m.challengeGoal[i], s)) {
                bits |= 1 << i;
                r.met[i] = true;
            }
            r.stars = Integer.bitCount(bits & 7);
            r.newStars = Integer.bitCount(bits & 7 & ~was);
            r.reward = Math.round(m.reward * ((was & 8) == 0 ? 1 : 0.35f)) + r.newStars * 150;
            r.grade = new String[]{"C", "B", "A", "S"}[Math.max(0, r.stars - (s.reboots > 0 ? 1 : 0))];
            e.putInt("exo_m" + mission, was | bits);
            r.record = s.score > get("score" + mission, 0);
            if (r.record) e.putInt("exo_score" + mission, (int) Math.min(Integer.MAX_VALUE, s.score));
        } else if (d.mode == Director.SURVIVAL || d.mode == Director.DAILY) {
            r.win = true;
            String k = d.mode == Director.SURVIVAL ? "survie" : "jour" + day();
            r.record = s.score > get(k, 0);
            if (r.record) e.putInt("exo_" + k, (int) Math.min(Integer.MAX_VALUE, s.score));
            r.reward = 40 + d.wave * 45;
            if (d.wave + 1 > get("vague", 0) && d.mode == Director.SURVIVAL) e.putInt("exo_vague", d.wave + 1);
            r.grade = d.wave >= 15 ? "S" : d.wave >= 10 ? "A" : d.wave >= 5 ? "B" : "C";
        } else if (d.mode == Director.TRAINING) {
            r.reward = get("forme", 0) == 0 ? 250 : 0;
            e.putInt("exo_forme", 1);
            r.grade = "✔";
        }
        e.putInt("exo_fragments", fragments() + r.reward);
        e.apply();
        return r;
    }

    // --- Défi du jour : même tirage pour tout le monde ---

    static int day() {
        Calendar c = Calendar.getInstance();
        return c.get(Calendar.YEAR) * 1000 + c.get(Calendar.DAY_OF_YEAR);
    }

    static final String[] MODS = {"Ennemis plus rapides", "Renforts nombreux", "Sans bouclier", "Seuls les points faibles comptent", "Blindage renforcé", "Coups plus rudes"};

    static class Daily {
        int arena, m1, m2;
        int[] weapons = new int[3];

        String text() {
            return MODS[m1] + " · " + MODS[m2];
        }
    }

    static Daily daily() {
        Random r = new Random(day() * 7919L);
        Daily d = new Daily();
        d.arena = r.nextInt(4);
        d.m1 = r.nextInt(6);
        do d.m2 = r.nextInt(6); while (d.m2 == d.m1);
        for (int i = 0; i < 3; i++) {
            boolean again;
            do {
                d.weapons[i] = r.nextInt(Weapons.COUNT);
                again = false;
                for (int k = 0; k < i; k++) again |= d.weapons[k] == d.weapons[i];
            } while (again);
        }
        return d;
    }

    Sim.Config dailyConfig(int difficulty) {
        Sim.Config c = config(difficulty);
        Daily d = daily();
        c.seed = day();
        c.loadout = d.weapons;
        for (int m : new int[]{d.m1, d.m2}) {
            if (m == 0) c.speedMod = 1.3f;
            if (m == 1) c.countMod = 1.35f;
            if (m == 2) c.noShield = true;
            if (m == 3) c.critOnly = true;
            if (m == 4) c.hpMod = 1.35f;
            if (m == 5) c.dmgMod = 1.35f;
        }
        return c;
    }
}
