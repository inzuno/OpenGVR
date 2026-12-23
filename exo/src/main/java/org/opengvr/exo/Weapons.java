package org.opengvr.exo;

/** Armes de la combinaison : caractéristiques, améliorations (3 niveaux par axe) et description. */
final class Weapons {
    static final int DUO = 0, BURST = 1, THUNDER = 2, NEEDLE = 3, COMET = 4, ARC = 5, COUNT = 6;

    static class Def {
        final String name, role, desc;
        final float dmg, rate, reload, spread, splash, speed;
        final int mag, pellets, price, color;

        Def(String name, String role, String desc, float dmg, float rate, int mag, float reload, float spread,
            int pellets, float splash, float speed, int price, int color) {
            this.name = name;
            this.role = role;
            this.desc = desc;
            this.dmg = dmg;
            this.rate = rate;
            this.mag = mag;
            this.reload = reload;
            this.spread = spread;
            this.pellets = pellets;
            this.splash = splash;
            this.speed = speed;
            this.price = price;
            this.color = color;
        }
    }

    static final Def[] ALL = {
            new Def("Duo", "Précision", "Canon jumelé d'avant-bras. Très juste, idéal pour les points faibles : +30 % de dégâts critiques.",
                    27, 5.2f, 18, 1.15f, 0.25f, 1, 0, 0, 0, 0xFFB040),
            new Def("Rafale", "Polyvalent", "Tir automatique soutenu. Démonte les pièces une par une.",
                    13, 11.5f, 45, 1.6f, 0.9f, 1, 0, 0, 900, 0x40D8FF),
            new Def("Tonnerre", "Courte portée", "Dix plombs magnétiques. Repousse, fait chanceler et arrache les boucliers de près.",
                    12, 1.45f, 7, 1.9f, 4.2f, 10, 0, 0, 1400, 0xFF6040),
            new Def("Aiguille", "Longue portée", "Rail à charge : maintenir la gâchette pour charger, relâcher pour percer toute une file d'ennemis.",
                    62, 1.5f, 5, 2.0f, 0, 1, 0, 0, 2200, 0xB070FF),
            new Def("Comète", "Zone", "Obus de plasma à retardement : explose à l'impact et projette tout ce qui est autour.",
                    112, 1.15f, 5, 2.1f, 0.4f, 1, 2.3f, 21, 2600, 0x60FF90),
            new Def("Foudre", "Groupe", "Arc électrique continu qui saute d'ennemi en ennemi. Chauffe au lieu de se vider.",
                    9.5f, 15, 60, 2.2f, 0, 1, 0, 0, 3200, 0x90B0FF),
    };

    /** Axes d'amélioration : dégâts, cadence / chargeur, maniement (recharge, dispersion). */
    static final String[] AXES = {"Puissance", "Chargeur", "Maniement"};
    static final int MAX_LEVEL = 3;

    static int upgradePrice(int weapon, int level) {
        return new int[]{350, 800, 1600}[Math.min(2, level)] + ALL[weapon].price / 6;
    }

    // --- Améliorations de la combinaison ---

    static final String[] SUIT = {"Bouclier", "Coque", "Gantelet", "Surcharge", "Salve", "Propulseurs"};
    static final String[] SUIT_DESC = {
            "Absorbe les premiers dégâts et se recharge seul : +20 % par niveau, recharge plus rapide.",
            "Points de vie de l'armure : +20 % par niveau.",
            "Champ qui attrape les projectiles : dure plus longtemps, attrape plus large et renvoie plus fort.",
            "Ralenti : la jauge se remplit plus vite et dure plus longtemps.",
            "Micro-missiles d'épaule : deux de plus par niveau.",
            "Esquive : pencher la tête déplace la combinaison plus loin."};

    static int suitPrice(int level) {
        return new int[]{500, 1100, 2100}[Math.min(2, level)];
    }

    private Weapons() {
    }
}
