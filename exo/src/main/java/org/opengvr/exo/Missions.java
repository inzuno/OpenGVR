package org.opengvr.exo;

import java.util.ArrayList;
import java.util.List;

/** Campagne : quatre chapitres de quatre missions (la dernière est un duel), vagues, défis et répliques. */
final class Missions {
    static final int ELIMINATE = 0, HOLD = 1, PROTECT = 2, CLOSE = 3, BOSS = 4;
    static final String[] KIND = {"Élimination", "Tenir la position", "Protéger la balise", "Refermer les failles", "Duel"};

    /** Groupe d'ennemis : délai après le précédent (s), type, nombre, azimut (°), écart (°), distance (m). */
    static class Group {
        final float delay, az, spread, dist;
        final int type, count;

        Group(float delay, int type, int count, float az, float spread, float dist) {
            this.delay = delay;
            this.type = type;
            this.count = count;
            this.az = az;
            this.spread = spread;
            this.dist = dist;
        }
    }

    static class Mission {
        String title, brief, start, end;
        int kind, arena, boss = -1;
        float seconds, param;
        final List<List<Group>> waves = new ArrayList<>();
        String[] challenges = new String[3];
        int[] challengeKind = new int[3];
        float[] challengeGoal = new float[3];
        int reward;
    }

    static final String[] CHAPTERS = {"Première note", "Contrepoint", "Dissonance", "Le Chœur"};
    static final String[] ARENAS = {"Toits de Lumen", "Station Halo", "Canyon de Kéros", "La Fonderie"};

    // Défis
    static final int C_SCORE = 0, C_NOHULL = 1, C_CRITS = 2, C_RETURNS = 3, C_COMBO = 4, C_TIME = 5, C_PARTS = 6, C_ACCURACY = 7,
            C_MULTI = 8, C_PERFECT = 9, C_NOREBOOT = 10, C_INTERCEPT = 11;

    static String challengeText(int k, float g) {
        int n = Math.round(g);
        switch (k) {
            case C_SCORE: return "Marquer " + String.format(java.util.Locale.FRANCE, "%,d", n) + " points";
            case C_NOHULL: return "Ne pas perdre plus de " + n + " % de coque";
            case C_CRITS: return "Toucher " + n + " points faibles";
            case C_RETURNS: return "Toucher " + n + " fois par renvoi au Gantelet";
            case C_COMBO: return "Atteindre un enchaînement de " + n;
            case C_TIME: return "Terminer en moins de " + n / 60 + " min " + (n % 60 < 10 ? "0" : "") + n % 60 + " s";
            case C_PARTS: return "Arracher " + n + " pièces";
            case C_ACCURACY: return "Finir avec " + n + " % de précision";
            case C_MULTI: return "Détruire " + n + " ennemis d'un coup";
            case C_PERFECT: return "Réussir " + n + " recharges parfaites";
            case C_NOREBOOT: return "Terminer sans redémarrage";
            default: return "Intercepter " + n + " projectiles en vol";
        }
    }

    static boolean challengeMet(int k, float g, Sim s) {
        switch (k) {
            case C_SCORE: return s.score >= g;
            case C_NOHULL: return s.reboots == 0 && s.hull >= s.hullMax * (1 - g / 100);
            case C_CRITS: return s.crits >= g;
            case C_RETURNS: return s.returned >= g;
            case C_COMBO: return s.bestCombo >= g;
            case C_TIME: return s.time <= g;
            case C_PARTS: return s.partsOff >= g;
            case C_ACCURACY: return s.shotsFired > 20 && 100f * s.shotsHit / s.shotsFired >= g;
            case C_MULTI: return s.maxMulti >= g;
            case C_PERFECT: return s.perfects >= g;
            case C_NOREBOOT: return s.reboots == 0;
            default: return s.intercepts >= g;
        }
    }

    static final Mission[] CAMPAIGN = build();

    /** La campagne durcit d'un chapitre à l'autre, au rythme des améliorations. */
    static void scale(Sim.Config c, int index) {
        int ch = index / 4;
        c.hpMod *= 1 + 0.16f * ch;
        c.dmgMod *= 1 + 0.2f * ch;
        c.countMod *= 1 + 0.1f * ch;
    }

    private static Mission m(String title, int kind, int arena, String brief, String start, String end) {
        Mission x = new Mission();
        x.title = title;
        x.kind = kind;
        x.arena = arena;
        x.brief = brief;
        x.start = start;
        x.end = end;
        return x;
    }

    private static void ch(Mission x, int i, int kind, float goal) {
        x.challengeKind[i] = kind;
        x.challengeGoal[i] = goal;
        x.challenges[i] = challengeText(kind, goal);
    }

    /** Vague décrite par des groupes {délai, type, nombre, azimut, écart, distance}. */
    private static void w(Mission x, float... f) {
        List<Group> l = new ArrayList<>();
        for (int i = 0; i + 5 < f.length; i += 6) l.add(new Group(f[i], (int) f[i + 1], (int) f[i + 2], f[i + 3], f[i + 4], f[i + 5]));
        x.waves.add(l);
    }

    private static Mission[] build() {
        final int S = Sim.SCOUT, B = Sim.BASTION, L = Sim.LANCER, H = Sim.HOUND, W = Sim.WASP, U = Sim.URCHIN, V = Sim.WEAVER, M = Sim.MORTAR;
        List<Mission> l = new ArrayList<>();
        Mission x;

        // --- Chapitre 1 : prise en main, devant soi puis sur les côtés ---
        x = m("Accord", ELIMINATE, 0, "Des failles s'ouvrent au-dessus de Lumen. Nettoyez le toit et prenez la combinaison en main.",
                "Combinaison en ligne. Premières failles droit devant.", "Toit dégagé. Bon travail.");
        w(x, 0, S, 2, 0, 24, 6);
        w(x, 0, S, 2, -30, 20, 6, 4, S, 1, 35, 0, 5.5f);
        w(x, 0, S, 3, 0, 60, 6, 5, W, 1, 20, 0, 6);
        w(x, 0, W, 2, -40, 40, 6, 4, S, 2, 50, 30, 6);
        ch(x, 0, C_NOREBOOT, 0);
        ch(x, 1, C_CRITS, 8);
        ch(x, 2, C_SCORE, 11000);
        x.reward = 300;
        l.add(x);

        x = m("Meute", ELIMINATE, 0, "Des Traqueurs rôdent entre les cheminées. Ils bondissent : visez-les en plein vol ou penchez-vous.",
                "Signatures rapides autour de vous. Surveillez vos écrans latéraux.", "La meute est dispersée.");
        w(x, 0, H, 1, 10, 0, 6, 3, S, 1, -35, 0, 6);
        w(x, 0, H, 2, 60, 40, 6, 5, S, 2, -20, 30, 6.5f);
        w(x, 0, U, 3, 0, 80, 8, 5, H, 1, -90, 0, 6);
        w(x, 0, H, 2, -60, 60, 6, 3, W, 2, 60, 40, 6, 5, H, 1, 150, 0, 6);
        ch(x, 0, C_NOHULL, 40);
        ch(x, 1, C_COMBO, 10);
        ch(x, 2, C_SCORE, 15500);
        x.reward = 350;
        l.add(x);

        x = m("Balise", PROTECT, 0, "Une balise d'évacuation émet à vos pieds. Tenez jusqu'au départ des navettes.",
                "Les navettes décollent dans deux minutes. Rien ne doit toucher cette balise.", "Dernière navette partie. Balise intacte.");
        x.seconds = 100;
        x.param = 260;
        w(x, 0, S, 2, -40, 40, 6.5f, 6, W, 2, 40, 40, 6);
        w(x, 0, S, 2, 60, 40, 6.5f, 5, U, 3, 0, 120, 8);
        w(x, 0, W, 3, -60, 80, 6, 6, S, 2, 20, 40, 6.5f);
        w(x, 0, B, 1, 0, 0, 7, 5, S, 2, 90, 60, 6);
        ch(x, 0, C_NOREBOOT, 0);
        ch(x, 1, C_INTERCEPT, 5);
        ch(x, 2, C_SCORE, 24000);
        x.reward = 400;
        l.add(x);

        x = m("Colosse", BOSS, 0, "Un Colosse sort de la grande faille. Arrachez ses lance-missiles et ses réservoirs dorsaux.",
                "Signature massive. Classe Colosse. Visez les réservoirs et le cœur.", "Colosse détruit. La ville respire.");
        x.boss = Sim.COLOSSUS;
        ch(x, 0, C_NOREBOOT, 0);
        ch(x, 1, C_PARTS, 5);
        ch(x, 2, C_TIME, 80);
        x.reward = 800;
        l.add(x);

        // --- Chapitre 2 : station orbitale, tirs à distance et soutien ---
        x = m("Sas", ELIMINATE, 1, "La station Halo ne répond plus. Des Lanciers tiennent le hangar : esquivez quand leur trait se fige.",
                "Trait de visée détecté. Penchez la tête au moment où il se fige.", "Hangar sécurisé.");
        w(x, 0, S, 2, 0, 50, 6);
        w(x, 0, L, 1, 10, 0, 9, 4, S, 2, -40, 40, 6);
        w(x, 0, L, 1, -50, 0, 9, 3, W, 2, 40, 40, 6, 4, S, 1, 90, 0, 6);
        w(x, 0, L, 2, 0, 120, 9, 4, B, 1, 0, 0, 6);
        ch(x, 0, C_NOHULL, 30);
        ch(x, 1, C_CRITS, 16);
        ch(x, 2, C_SCORE, 10500);
        x.reward = 450;
        l.add(x);

        x = m("Tisseurs", ELIMINATE, 1, "Les Tisseurs rendent leurs voisins presque invulnérables. Coupez le lien vert à la source.",
                "Un Tisseur couvre les autres. Détruisez-le en premier.", "Plus aucun lien actif.");
        w(x, 0, V, 1, 0, 0, 7, 1, S, 2, 0, 50, 6);
        w(x, 0, V, 1, 60, 0, 7, 1, W, 3, 40, 60, 6);
        w(x, 0, B, 1, -30, 0, 6, 2, V, 1, -50, 0, 8, 4, S, 2, 50, 40, 6);
        w(x, 0, V, 2, 0, 160, 7.5f, 2, H, 2, 0, 120, 6, 5, L, 1, 0, 0, 9);
        ch(x, 0, C_NOREBOOT, 0);
        ch(x, 1, C_RETURNS, 6);
        ch(x, 2, C_SCORE, 17500);
        x.reward = 500;
        l.add(x);

        x = m("Brèches", CLOSE, 1, "Trois failles permanentes alimentent l'assaut. Détruisez leurs ancres pour les refermer.",
                "Failles ancrées. Trois ancres chacune. Elles tournent.", "Failles refermées.");
        x.param = 150;
        w(x, 0, S, 2, -40, 40, 6, 7, W, 2, 60, 40, 6);
        w(x, 0, H, 2, 90, 60, 6, 6, S, 2, -30, 40, 6);
        w(x, 0, W, 2, -80, 40, 6, 5, L, 1, 20, 0, 9, 3, U, 3, 120, 80, 8);
        ch(x, 0, C_NOHULL, 40);
        ch(x, 1, C_TIME, 170);
        ch(x, 2, C_SCORE, 34000);
        x.reward = 550;
        l.add(x);

        x = m("Matriarche", BOSS, 1, "Elle pond des Frelons depuis ses nacelles. Détruisez-les, puis visez l'œil.",
                "Contact aérien lourd. Classe Matriarche.", "Matriarche abattue. Station reprise.");
        x.boss = Sim.MATRIARCH;
        ch(x, 0, C_NOREBOOT, 0);
        ch(x, 1, C_PARTS, 8);
        ch(x, 2, C_TIME, 80);
        x.reward = 1000;
        l.add(x);

        // --- Chapitre 3 : canyon, encerclement et artillerie ---
        x = m("Écho", ELIMINATE, 2, "Des Mortiers pilonnent le canyon. Leurs obus s'attrapent au Gantelet et se renvoient.",
                "Obus en cloche. Attrapez-les et rendez-les-leur.", "Artillerie réduite au silence.");
        w(x, 0, M, 1, 0, 0, 8, 3, S, 2, 0, 80, 6);
        w(x, 0, M, 1, -70, 0, 8, 3, H, 2, 60, 60, 6);
        w(x, 0, M, 2, 0, 140, 8.5f, 4, W, 3, 0, 100, 6);
        w(x, 0, B, 2, 0, 90, 6, 4, M, 1, 160, 0, 8, 4, S, 2, 90, 60, 6);
        ch(x, 0, C_NOHULL, 40);
        ch(x, 1, C_RETURNS, 8);
        ch(x, 2, C_SCORE, 18500);
        x.reward = 600;
        l.add(x);

        x = m("Encerclement", HOLD, 2, "Ils arrivent de partout. Tenez jusqu'à l'extraction.",
                "Contacts sur trois cent soixante degrés. Tenez bon.", "Extraction en vue. Vous avez tenu.");
        x.seconds = 130;
        w(x, 0, S, 2, 0, 60, 6, 3, S, 2, 180, 60, 6);
        w(x, 0, H, 3, 0, 300, 6.5f, 5, W, 2, 90, 60, 6);
        w(x, 0, U, 5, 0, 330, 8, 4, S, 2, -120, 60, 6);
        w(x, 0, L, 2, 0, 200, 9, 3, H, 2, 180, 80, 6);
        w(x, 0, B, 1, 0, 0, 6, 2, V, 1, 0, 0, 8, 3, W, 3, 180, 120, 6);
        ch(x, 0, C_NOREBOOT, 0);
        ch(x, 1, C_COMBO, 25);
        ch(x, 2, C_SCORE, 72000);
        x.reward = 700;
        l.add(x);

        x = m("Refrain", CLOSE, 2, "Quatre failles, réparties tout autour. Les ancres d'abord, ou l'assaut ne s'arrêtera pas.",
                "Quatre failles ancrées. Une dans votre dos.", "Canyon silencieux.");
        x.param = 150;
        w(x, 0, S, 2, 30, 60, 6, 5, H, 2, -90, 60, 6);
        w(x, 0, W, 3, 0, 160, 6, 6, B, 1, 0, 0, 6);
        w(x, 0, L, 1, 0, 0, 9, 3, U, 4, 0, 300, 8, 4, S, 2, 180, 60, 6);
        ch(x, 0, C_NOHULL, 50);
        ch(x, 1, C_TIME, 200);
        ch(x, 2, C_SCORE, 90000);
        x.reward = 750;
        l.add(x);

        x = m("Archonte", BOSS, 2, "Un duelliste rapide qui disparaît et ressort dans votre dos. Suivez vos écrans.",
                "Un seul contact. Il se déplace par les failles.", "Archonte vaincu.");
        x.boss = Sim.ARCHON;
        ch(x, 0, C_NOREBOOT, 0);
        ch(x, 1, C_CRITS, 25);
        ch(x, 2, C_TIME, 75);
        x.reward = 1200;
        l.add(x);

        // --- Chapitre 4 : la Fonderie ---
        x = m("Braises", ELIMINATE, 3, "La Fonderie fabrique les corps du Chœur. Traversez ses gardes.",
                "Nous y sommes. Toute leur chaîne passe par ici.", "Chaîne arrêtée.");
        w(x, 0, B, 2, 0, 70, 6, 4, L, 1, 0, 0, 9);
        w(x, 0, H, 3, 0, 260, 6, 4, W, 3, 0, 140, 6);
        w(x, 0, V, 1, 0, 0, 8, 1, B, 1, -30, 0, 6, 3, M, 2, 0, 160, 8);
        w(x, 0, S, 4, 0, 300, 6, 4, L, 2, 0, 200, 9, 4, U, 4, 0, 330, 8);
        w(x, 0, B, 2, 180, 80, 6, 3, V, 1, 180, 0, 8, 3, H, 2, 0, 60, 6);
        ch(x, 0, C_NOHULL, 60);
        ch(x, 1, C_MULTI, 4);
        ch(x, 2, C_SCORE, 68000);
        x.reward = 900;
        l.add(x);

        x = m("Pulsation", PROTECT, 3, "La charge de démolition est posée devant vous. Couvrez-la jusqu'à l'armement.",
                "Charge en cours d'armement. Couvrez-la.", "Charge armée.");
        x.seconds = 130;
        x.param = 300;
        w(x, 0, S, 3, 0, 120, 6, 5, L, 1, 0, 0, 9);
        w(x, 0, W, 4, 0, 200, 6, 4, H, 2, 180, 60, 6);
        w(x, 0, M, 1, 40, 0, 8, 3, B, 1, -40, 0, 6, 3, V, 1, 0, 0, 8);
        w(x, 0, L, 2, 0, 160, 9, 4, S, 3, 180, 100, 6);
        ch(x, 0, C_NOREBOOT, 0);
        ch(x, 1, C_INTERCEPT, 12);
        ch(x, 2, C_SCORE, 72000);
        x.reward = 950;
        l.add(x);

        x = m("Crescendo", HOLD, 3, "Tout ce qui reste du Chœur converge sur vous.",
                "Ils lancent tout. C'est maintenant.", "Le silence. Il ne reste que lui.");
        x.seconds = 165;
        w(x, 0, S, 3, 0, 160, 6, 3, W, 3, 180, 120, 6);
        w(x, 0, H, 4, 0, 330, 6.5f, 4, L, 1, 0, 0, 9);
        w(x, 0, B, 2, 0, 160, 6, 3, V, 1, 0, 0, 8, 3, U, 4, 180, 120, 8);
        w(x, 0, M, 2, 0, 180, 8, 3, S, 3, 180, 120, 6);
        w(x, 0, W, 4, 0, 330, 6, 3, L, 2, 0, 200, 9, 3, H, 2, 180, 60, 6);
        ch(x, 0, C_NOREBOOT, 0);
        ch(x, 1, C_COMBO, 40);
        ch(x, 2, C_SCORE, 380000);
        x.reward = 1100;
        l.add(x);

        x = m("Le Chœur", BOSS, 3, "Huit voix protègent le noyau. Faites-les taire une à une.",
                "Le voilà. Huit voix, un noyau. Faites-les taire.", "Le Chœur s'est tu. Rentrez, pilote.");
        x.boss = Sim.CHOIR;
        ch(x, 0, C_NOREBOOT, 0);
        ch(x, 1, C_RETURNS, 15);
        ch(x, 2, C_TIME, 110);
        x.reward = 2500;
        l.add(x);
        // Reprises : chaque mission d'élimination se termine par deux vagues mêlant les précédentes, en miroir
        for (Mission q : l) {
            if (q.kind != ELIMINATE) continue;
            int n = q.waves.size();
            for (int r = 0; r < 2; r++) {
                List<Group> mix = new ArrayList<>();
                List<Group> a = q.waves.get(n - 1 - r), b = q.waves.get(Math.max(0, n - 3 - r));
                for (Group g : a) mix.add(new Group(g.delay, g.type, g.count, -g.az, g.spread, g.dist));
                for (Group g : b) mix.add(new Group(3.5f, g.type, g.count, g.az + 45, g.spread, g.dist));
                q.waves.add(mix);
            }
        }
        return l.toArray(new Mission[0]);
    }
}
