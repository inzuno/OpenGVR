package org.opengvr.blaster;

/**
 * Destinations du mode visite : Soleil, planètes, Lune, étoiles remarquables et centre de la
 * Voie lactée, avec une courte description (ordres de grandeur arrondis).
 */
public final class Destinations {
    public static final int PLANET = 0, STAR = 1, BLACK_HOLE = 2;

    public static class Dest {
        public final String name, distance;
        public final String[] facts;
        public final int kind;
        /** Texture (assets/planetes/…jpg), ou null. */
        public final String texture;
        /** Rayon apparent (m, à 14 m du joueur) ; couleur (étoiles). */
        public final float radius;
        public final float[] color;
        public final boolean rings;
        /** Durée du voyage (s). */
        public final float travel;

        Dest(String name, int kind, String texture, float radius, float[] color, boolean rings, float travel,
             String distance, String... facts) {
            this.name = name;
            this.kind = kind;
            this.texture = texture;
            this.radius = radius;
            this.color = color;
            this.rings = rings;
            this.travel = travel;
            this.distance = distance;
            this.facts = facts;
        }
    }

    private static float[] c(int rgb) {
        return new float[]{((rgb >> 16) & 255) / 255f, ((rgb >> 8) & 255) / 255f, (rgb & 255) / 255f};
    }

    private static final float[] WHITE = {1, 1, 1};

    /** Les SOLAR_COUNT premières : système solaire ; les suivantes : étoiles et galaxie. */
    public static final int SOLAR_COUNT = 19;

    public static final Dest[] ALL = {
            new Dest("Soleil", STAR, "soleil", 6.5f, c(0xFFE7B0), false, 4f, "à 150 millions de km de la Terre",
                    "Étoile naine jaune âgée de 4,6 milliards d'années.",
                    "Diamètre : 1,39 million de km, soit 109 fois celui de la Terre.",
                    "Surface : 5 500 °C ; cœur : 15 millions de °C.",
                    "Sa lumière met 8 minutes 20 secondes pour nous parvenir."),
            new Dest("Mercure", PLANET, "mercure", 4.5f, WHITE, false, 4f, "à 58 millions de km du Soleil",
                    "La planète la plus proche du Soleil.",
                    "Une année n'y dure que 88 jours.",
                    "De -180 °C la nuit à 430 °C le jour : presque pas d'atmosphère.",
                    "Sa surface est criblée de cratères, comme la Lune."),
            new Dest("Vénus", PLANET, "venus", 5f, WHITE, false, 4f, "à 108 millions de km du Soleil",
                    "La planète la plus chaude : 465 °C au sol.",
                    "Épaisse atmosphère de gaz carbonique et nuages d'acide sulfurique.",
                    "Elle tourne à l'envers, et très lentement :",
                    "un jour vénusien dure 243 jours terrestres."),
            new Dest("Terre", PLANET, "terre", 5f, WHITE, false, 4f, "à 150 millions de km du Soleil",
                    "La seule planète connue qui abrite la vie.",
                    "71 % de sa surface est couverte d'océans.",
                    "Diamètre : 12 742 km.",
                    "Elle tourne autour du Soleil à 107 000 km/h."),
            new Dest("Lune", PLANET, "lune", 4.5f, WHITE, false, 3f, "à 384 400 km de la Terre",
                    "Le seul satellite naturel de la Terre.",
                    "Diamètre : 3 474 km, un quart de celui de la Terre.",
                    "Elle nous montre toujours la même face.",
                    "12 astronautes y ont marché, de 1969 à 1972."),
            new Dest("Mars", PLANET, "mars", 4.8f, WHITE, false, 5f, "à 228 millions de km du Soleil",
                    "La planète rouge : son sol est riche en oxyde de fer.",
                    "Olympus Mons, le plus haut volcan du système solaire : 22 km.",
                    "Deux petites lunes : Phobos et Déimos.",
                    "Plusieurs robots y roulent ou y ont roulé."),
            new Dest("Jupiter", PLANET, "jupiter", 6.5f, WHITE, false, 6f, "à 778 millions de km du Soleil",
                    "La plus grande planète : 11 fois le diamètre de la Terre.",
                    "Une géante de gaz, sans surface solide.",
                    "La Grande Tache rouge est une tempête plus grande que la Terre.",
                    "Au moins 95 lunes connues, dont Io, Europe, Ganymède et Callisto."),
            new Dest("Io", PLANET, "io", 4f, WHITE, false, 6f, "lune de Jupiter, à 422 000 km d'elle",
                    "Le corps le plus volcanique du système solaire.",
                    "Plus de 400 volcans actifs, chauffés par les marées de Jupiter.",
                    "Ses couleurs jaunes et rouges viennent du soufre."),
            new Dest("Europe", PLANET, "europe", 4f, c(0xFFF2E0), false, 6f, "lune de Jupiter, à 671 000 km d'elle",
                    "Une croûte de glace striée de fissures.",
                    "Dessous, un océan d'eau salée de 100 km de profondeur.",
                    "Un des endroits les plus prometteurs pour chercher de la vie."),
            new Dest("Ganymède", PLANET, "ganymede", 4.5f, WHITE, false, 6f, "lune de Jupiter, à 1,07 million de km d'elle",
                    "La plus grande lune du système solaire : plus grande que Mercure.",
                    "La seule lune qui possède son propre champ magnétique.",
                    "Elle cache elle aussi un océan sous sa glace."),
            new Dest("Callisto", PLANET, "callisto", 4.5f, c(0xD8CCB8), false, 6f, "lune de Jupiter, à 1,88 million de km d'elle",
                    "La surface la plus criblée de cratères du système solaire.",
                    "Presque inchangée depuis 4 milliards d'années.",
                    "Elle aussi pourrait cacher un océan profond."),
            new Dest("Saturne", PLANET, "saturne", 5f, WHITE, true, 7f, "à 1,4 milliard de km du Soleil",
                    "Ses anneaux de glace et de roche s'étendent sur 280 000 km,",
                    "mais ne sont épais que de quelques dizaines de mètres.",
                    "Elle est moins dense que l'eau.",
                    "Titan, sa plus grande lune, a une atmosphère épaisse."),
            new Dest("Titan", PLANET, "titan", 4.5f, c(0xFFC078), false, 7f, "lune de Saturne, à 1,22 million de km d'elle",
                    "La seule lune avec une atmosphère épaisse (azote).",
                    "Il y pleut du méthane : lacs et rivières d'hydrocarbures.",
                    "La sonde Huygens s'y est posée en 2005 ; Dragonfly doit suivre."),
            new Dest("Encelade", PLANET, "encelade", 3.5f, WHITE, false, 7f, "lune de Saturne, à 238 000 km d'elle",
                    "Une petite lune de glace, la plus blanche du système solaire.",
                    "Des geysers d'eau jaillissent de son pôle sud,",
                    "venus d'un océan caché sous la glace."),
            new Dest("Uranus", PLANET, "uranus", 5f, WHITE, false, 8f, "à 2,9 milliards de km du Soleil",
                    "Une géante de glace couchée sur le côté (axe incliné de 98°).",
                    "Une année y dure 84 ans.",
                    "Sa couleur bleu-vert vient du méthane de son atmosphère.",
                    "Elle n'a été visitée que par la sonde Voyager 2, en 1986."),
            new Dest("Neptune", PLANET, "neptune", 5f, WHITE, false, 9f, "à 4,5 milliards de km du Soleil",
                    "Les vents les plus rapides du système solaire : plus de 2 000 km/h.",
                    "Une année y dure 165 ans.",
                    "Découverte en 1846 par le calcul, grâce à Urbain Le Verrier.",
                    "Triton, sa grande lune, tourne à l'envers."),
            new Dest("Triton", PLANET, "triton", 4f, WHITE, false, 9f, "lune de Neptune, à 355 000 km d'elle",
                    "Elle tourne à l'envers autour de Neptune :",
                    "sans doute un astre capturé de la ceinture de Kuiper.",
                    "Des geysers d'azote ont été vus par Voyager 2 en 1989.",
                    "Le nord, dans la nuit lors de ce passage, n'a jamais été photographié : il est ici imaginé."),
            new Dest("Pluton", PLANET, "pluton", 4.5f, WHITE, false, 10f, "à 5,9 milliards de km du Soleil",
                    "Planète naine de la ceinture de Kuiper.",
                    "Son « cœur » blanc, Tombaugh Regio, est un glacier d'azote.",
                    "Survolée par New Horizons en 2015 : on n'a vu de près qu'un seul côté (l'autre est ici imaginé).",
                    "Une année y dure 248 ans."),
            new Dest("Charon", PLANET, "charon", 4f, c(0xD0CCC8), false, 10f, "lune de Pluton, à 19 600 km d'elle",
                    "Presque moitié moins grande que Pluton :",
                    "les deux tournent l'une autour de l'autre en se faisant toujours face.",
                    "Son pôle nord est teinté de rouge (tholins).",
                    "Le sud, dans la nuit au passage de New Horizons, n'a jamais été photographié : il est ici imaginé."),
            new Dest("Proxima du Centaure", STAR, "soleil", 3f, c(0xFF7A4A), false, 9f, "à 4,24 années-lumière",
                    "L'étoile la plus proche du Soleil.",
                    "Une petite naine rouge, invisible à l'œil nu.",
                    "Elle possède au moins une planète, Proxima b,",
                    "dans la zone où l'eau pourrait être liquide."),
            new Dest("Sirius", STAR, "soleil", 7f, c(0xCFE0FF), false, 9f, "à 8,6 années-lumière",
                    "L'étoile la plus brillante du ciel nocturne (Grand Chien).",
                    "Deux fois plus massive et 25 fois plus lumineuse que le Soleil.",
                    "Elle a une compagne : Sirius B, une naine blanche."),
            new Dest("Véga", STAR, "soleil", 7f, c(0xD8E4FF), false, 10f, "à 25 années-lumière",
                    "L'étoile principale de la Lyre, du « triangle d'été ».",
                    "Elle tourne si vite sur elle-même qu'elle est aplatie.",
                    "Dans 12 000 ans environ, ce sera notre étoile polaire."),
            new Dest("Arcturus", STAR, "soleil", 6.5f, c(0xFFC48A), false, 10f, "à 37 années-lumière",
                    "Une géante orange du Bouvier.",
                    "25 fois le diamètre du Soleil.",
                    "La plus brillante de l'hémisphère nord céleste."),
            new Dest("Aldébaran", STAR, "soleil", 6.5f, c(0xFFB070), false, 10f, "à 65 années-lumière",
                    "Une géante orange : l'œil du Taureau.",
                    "44 fois le diamètre du Soleil.",
                    "Elle semble faire partie des Hyades, mais est bien plus proche."),
            new Dest("Étoile polaire", STAR, "soleil", 6.5f, c(0xFFF1D6), false, 11f, "à environ 430 années-lumière",
                    "Polaris, dans la Petite Ourse, presque dans l'axe de la Terre.",
                    "Elle semble immobile pendant que le ciel tourne :",
                    "elle indique le nord depuis des siècles."),
            new Dest("Bételgeuse", STAR, "soleil", 7.5f, c(0xFF8A55), false, 12f, "à environ 550 années-lumière",
                    "Supergéante rouge, l'épaule d'Orion.",
                    "Environ 700 fois le diamètre du Soleil.",
                    "Elle finira en supernova, visible même de jour."),
            new Dest("Antarès", STAR, "soleil", 7.5f, c(0xFF7048), false, 12f, "à environ 550 années-lumière",
                    "Supergéante rouge, le cœur du Scorpion.",
                    "Son nom signifie « rivale de Mars », pour sa couleur.",
                    "Environ 700 fois le diamètre du Soleil."),
            new Dest("Rigel", STAR, "soleil", 7f, c(0xBFD4FF), false, 12f, "à environ 860 années-lumière",
                    "Supergéante bleue, le pied d'Orion.",
                    "Environ 100 000 fois plus lumineuse que le Soleil.",
                    "Une des étoiles les plus lumineuses de notre région de la galaxie."),
            new Dest("Centre de la Voie lactée", BLACK_HOLE, null, 4.2f, c(0xFFB060), false, 14f,
                    "à 26 000 années-lumière",
                    "Sagittarius A*, un trou noir supermassif :",
                    "4 millions de fois la masse du Soleil.",
                    "Sa première image a été publiée en 2022 (Event Horizon Telescope).",
                    "Autour de lui tournent 200 milliards d'étoiles, dont le Soleil."),
    };

    private Destinations() {
    }
}
