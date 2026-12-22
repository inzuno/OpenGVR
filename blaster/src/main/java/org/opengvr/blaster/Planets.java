package org.opengvr.blaster;

/** Les niveaux : une planète du système solaire par niveau, chacune avec son boss alien. */
public final class Planets {
    /** Aptitudes des boss. */
    public static final int TELEPORT = 0, SPREAD = 1, SUMMON = 2, SHIELD = 3, NOVA = 4, SATELLITES = 5, CLOAK = 6,
            SPLIT = 7;

    public static class Planet {
        public final String name, boss, ability, tip;
        public final float[] color, color2;
        public final float bands;
        public final boolean rings;
        public final int power, drones, bossHp;

        Planet(String name, float[] color, float[] color2, float bands, boolean rings, String boss, int power,
               String ability, String tip, int drones, int bossHp) {
            this.name = name;
            this.color = color;
            this.color2 = color2;
            this.bands = bands;
            this.rings = rings;
            this.boss = boss;
            this.power = power;
            this.ability = ability;
            this.tip = tip;
            this.drones = drones;
            this.bossHp = bossHp;
        }
    }

    private static float[] c(int rgb) {
        return new float[]{((rgb >> 16) & 255) / 255f, ((rgb >> 8) & 255) / 255f, (rgb & 255) / 255f};
    }

    public static final Planet[] ALL = {
            new Planet("Mercure", c(0x8C8378), c(0x5E5850), 9f, false, "Vif-Argent", TELEPORT,
                    "se téléporte", "Il disparaît et réapparaît ailleurs : écoutez d'où vient le son.", 10, 25),
            new Planet("Vénus", c(0xE3C16F), c(0xB8893A), 4f, false, "Brumeuse", SPREAD,
                    "tire en éventail", "Ses tirs partent en éventail : abattez-les avant qu'ils arrivent.", 12, 35),
            new Planet("Terre", c(0x2E6FD0), c(0x3E9A4A), 6f, false, "Gardienne", SUMMON,
                    "appelle des renforts", "Elle fait venir des drones : éliminez-les vite.", 14, 45),
            new Planet("Mars", c(0xC1440E), c(0x7A2A10), 7f, false, "Belliqueux", SHIELD,
                    "se protège d'un bouclier", "Visez quand son bouclier s'éteint.", 16, 55),
            new Planet("Jupiter", c(0xD9A066), c(0xF2E2C4), 14f, false, "Colosse", NOVA,
                    "lance des anneaux de tirs", "Très résistant ; ses tirs partent en cercle.", 18, 90),
            new Planet("Saturne", c(0xE6CC8A), c(0xC2A060), 12f, true, "Anneau-Roi", SATELLITES,
                    "est protégé par des satellites", "Détruisez d'abord les satellites qui tournent autour.", 20, 80),
            new Planet("Uranus", c(0x7DE0E6), c(0x5BB8C4), 3f, false, "Spectre", CLOAK,
                    "devient invisible", "Quand il disparaît, fiez-vous au son et au bord rouge.", 22, 80),
            new Planet("Neptune", c(0x3355DD), c(0x1E2E99), 8f, false, "Hydre", SPLIT,
                    "se divise", "Chaque fois qu'il tombe, il se divise en deux.", 24, 60),
    };

    /** Danger propre à chaque planète (dans l'ordre de ALL). */
    public static final String[] HAZARDS = {
            "Éruptions solaires : à l'alerte, détournez le regard du Soleil.",
            "Brouillard acide : les ennemis lointains sont invisibles. Drones kamikazes.",
            "Protégez la station spatiale : les drones l'attaquent aussi.",
            "Pluies de météorites : détruisez-les avant l'impact.",
            "Orages et drones blindés, très résistants.",
            "Champ de débris de glace qui arrête les tirs. Essaims de mini-drones.",
            "Drones camouflés, presque invisibles : fiez-vous au son et au bord rouge.",
            "Vents violents qui dévient les tirs. Essaims et kamikazes.",
    };

    private Planets() {
    }
}
