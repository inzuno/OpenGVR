package org.opengvr.star;

/**
 * Objets du ciel profond et curiosités à montrer pendant la visite guidée : galaxies, nébuleuses,
 * amas et étoiles doubles parmi les plus beaux, avec un conseil d'observation (œil nu, jumelles,
 * télescope) et leur page Wikipédia. Coordonnées J2000 (degrés), magnitude visuelle approchée.
 */
public final class DeepSky {
    public static class Obj {
        public final String name, type, aliases, advice, wiki;
        public final double ra, dec;
        public final float mag;
        /** Intérêt pour la visite guidée (10 = immanquable). */
        public final int priority;

        Obj(String name, String type, String aliases, double ra, double dec, float mag, int priority,
            String advice, String wiki) {
            this.name = name;
            this.type = type;
            this.aliases = aliases;
            this.ra = ra;
            this.dec = dec;
            this.mag = mag;
            this.priority = priority;
            this.advice = advice;
            this.wiki = wiki;
        }

        /** Direction dans le repère ciel. */
        public float[] dir() {
            double r = Math.toRadians(ra), d = Math.toRadians(dec);
            return new float[]{(float) (Math.cos(d) * Math.cos(r)), (float) Math.sin(d),
                    (float) (-Math.cos(d) * Math.sin(r))};
        }
    }

    private static final String W = "https://fr.wikipedia.org/wiki/";

    /** Taille apparente (minutes d'arc : grand axe, petit axe) et angle de position du grand axe (degrés), dans l'ordre de ALL. */
    public static final float[][] SIZE = {{190, 60, 35}, {110, 110, 0}, {85, 60, 0}, {20, 20, 0}, {1.4f, 1.0f, 60}, {8, 5.7f, 125},
            {60, 30, 100}, {0.6f, 0.6f, 0}, {12, 12, 0}, {95, 95, 0}, {11, 7, 10}, {45, 20, 0}, {70, 40, 23}, {6, 4, 125}, {90, 40, 90},
            {28, 28, 0}, {20, 15, 0}, {32, 32, 0}, {80, 80, 0}, {9, 4, 90}, {120, 100, 0}, {330, 330, 0}, {55, 55, 0}, {44, 44, 0},
            {645, 550, 0}, {320, 205, 45}, {120, 120, 0}};

    public static final Obj[] ALL = {
            new Obj("Galaxie d'Andromède", "Galaxie", "M31 andromede", 10.685, 41.269, 3.4f, 10,
                    "La plus lointaine chose visible à l'œil nu (2,5 millions d'années-lumière). Aux jumelles : un fuseau laiteux ; au télescope, son noyau et ses deux galaxies compagnes M32 et M110.",
                    W + "Galaxie_d'Andromède"),
            new Obj("Pléiades", "Amas ouvert", "M45 les pleiades sept soeurs", 56.75, 24.12, 1.6f, 10,
                    "Un petit chariot d'étoiles bleues visible à l'œil nu. Superbe aux jumelles ; au télescope, prendre le plus faible grossissement.",
                    W + "Pléiades_(astronomie)"),
            new Obj("Nébuleuse d'Orion", "Nébuleuse", "M42 grande nebuleuse orion", 83.82, -5.39, 4.0f, 10,
                    "La pouponnière d'étoiles la plus brillante du ciel, sous la ceinture d'Orion. Visible à l'œil nu ; au télescope, les quatre étoiles du Trapèze au cœur des volutes.",
                    W + "Nébuleuse_d'Orion"),
            new Obj("Amas d'Hercule", "Amas globulaire", "M13 hercule", 250.42, 36.46, 5.8f, 9,
                    "Une boule de plusieurs centaines de milliers d'étoiles. Tache floue aux jumelles ; un télescope de 150 mm commence à le résoudre en étoiles.",
                    W + "M13_(amas_globulaire)"),
            new Obj("Nébuleuse de la Lyre", "Nébuleuse planétaire", "M57 anneau lyre ring", 283.40, 33.03, 8.8f, 7,
                    "Un petit anneau de fumée : l'enveloppe soufflée par une étoile mourante. Télescope nécessaire, grossissement moyen.",
                    W + "Nébuleuse_annulaire"),
            new Obj("Nébuleuse de l'Haltère", "Nébuleuse planétaire", "M27 haltere dumbbell", 299.90, 22.72, 7.5f, 7,
                    "La plus facile des nébuleuses planétaires, en forme de trognon de pomme. Visible aux jumelles, belle au télescope.",
                    W + "M27_(nébuleuse_planétaire)"),
            new Obj("Double amas de Persée", "Amas ouvert", "double amas persee h khi", 35.0, 57.13, 3.7f, 8,
                    "Deux amas côte à côte, entre Persée et Cassiopée. Magnifiques aux jumelles et au télescope à faible grossissement.",
                    W + "Double_amas_de_Persée"),
            new Obj("Albireo", "Étoile double", "albireo beta cygni", 292.68, 27.96, 3.1f, 8,
                    "La plus belle étoile double du ciel : une dorée et une bleue. Un petit télescope suffit.",
                    W + "Albireo"),
            new Obj("Mizar et Alcor", "Étoile double", "mizar alcor", 200.98, 54.93, 2.2f, 6,
                    "Dans le manche de la Grande Ourse : Alcor se voit à l'œil nu ; au télescope, Mizar elle-même est double.",
                    W + "Mizar"),
            new Obj("Crèche", "Amas ouvert", "M44 praesepe ruche creche", 130.1, 19.67, 3.7f, 7,
                    "Un essaim d'étoiles dans le Cancer, visible à l'œil nu par ciel noir. Idéal aux jumelles.",
                    W + "Amas_de_la_Ruche"),
            new Obj("Galaxie du Tourbillon", "Galaxie", "M51 tourbillon whirlpool", 202.47, 47.20, 8.4f, 7,
                    "La galaxie spirale vue de face la plus célèbre, avec sa compagne. Télescope de 200 mm et ciel noir pour voir ses bras.",
                    W + "Galaxie_du_Tourbillon"),
            new Obj("Galaxies de Bode et du Cigare", "Galaxie", "M81 M82 bode cigare", 148.9, 69.3, 6.9f, 7,
                    "Deux galaxies dans le même champ, près de la Grande Ourse : l'une spirale, l'autre en fuseau. Jumelles puissantes ou télescope.",
                    W + "Galaxie_de_Bode"),
            new Obj("Galaxie du Triangle", "Galaxie", "M33 triangle", 23.46, 30.66, 5.7f, 6,
                    "Une grande spirale très pâle, voisine d'Andromède. Faible grossissement et ciel très noir.",
                    W + "Galaxie_du_Triangle"),
            new Obj("Nébuleuse du Crabe", "Rémanent de supernova", "M1 crabe", 83.63, 22.01, 8.4f, 6,
                    "Les restes d'une étoile qui a explosé en 1054, notée par les astronomes chinois. Télescope nécessaire.",
                    W + "Nébuleuse_du_Crabe"),
            new Obj("Nébuleuse de la Lagune", "Nébuleuse", "M8 lagune", 270.90, -24.38, 6.0f, 8,
                    "Un grand nuage lumineux dans le Sagittaire, vers le centre de la galaxie. Visible aux jumelles en été.",
                    W + "Nébuleuse_de_la_Lagune"),
            new Obj("Nébuleuse Trifide", "Nébuleuse", "M20 trifide", 270.60, -23.03, 6.3f, 6,
                    "Juste au-dessus de la Lagune, coupée de trois bandes sombres. Télescope et ciel noir.",
                    W + "Nébuleuse_Trifide"),
            new Obj("Nébuleuse Oméga", "Nébuleuse", "M17 omega cygne", 275.11, -16.18, 6.0f, 6,
                    "En forme de cygne ou de chiffre 2. Belle dès un petit télescope.",
                    W + "Nébuleuse_Oméga"),
            new Obj("Amas du Sagittaire", "Amas globulaire", "M22", 279.10, -23.90, 5.1f, 6,
                    "Un des amas globulaires les plus proches de nous. Se résout bien au télescope.",
                    W + "M22_(amas_globulaire)"),
            new Obj("Amas de Ptolémée", "Amas ouvert", "M7 ptolemee", 268.47, -34.79, 3.3f, 6,
                    "Un grand amas dans la queue du Scorpion, connu depuis l'Antiquité. Jumelles.",
                    W + "M7_(amas_ouvert)"),
            new Obj("Galaxie du Sombrero", "Galaxie", "M104 sombrero", 190.0, -11.62, 8.0f, 6,
                    "Une galaxie vue par la tranche, barrée d'une bande de poussière. Télescope.",
                    W + "Galaxie_du_Sombrero"),
            new Obj("Nébuleuse de l'Amérique du Nord", "Nébuleuse", "NGC7000 amerique", 314.82, 44.52, 4.0f, 5,
                    "Grande et pâle, près de Deneb, avec la forme du continent. Jumelles et ciel très noir.",
                    W + "Nébuleuse_de_l'Amérique_du_Nord"),
            new Obj("Hyades", "Amas ouvert", "hyades", 66.75, 15.87, 0.5f, 6,
                    "Le V de la tête du Taureau, autour d'Aldébaran (qui n'en fait pas partie). Œil nu et jumelles.",
                    W + "Hyades_(astronomie)"),
            new Obj("Oméga du Centaure", "Amas globulaire", "omega centauri", 201.70, -47.48, 3.9f, 10,
                    "Le plus grand amas globulaire de la galaxie (10 millions d'étoiles), visible à l'œil nu. Ciel austral.",
                    W + "Omega_Centauri"),
            new Obj("47 Toucan", "Amas globulaire", "47 tucanae", 6.02, -72.08, 4.1f, 9,
                    "Le deuxième plus bel amas globulaire, près du Petit Nuage de Magellan. Ciel austral.",
                    W + "47_Tucanae"),
            new Obj("Grand Nuage de Magellan", "Galaxie", "grand nuage magellan lmc", 80.89, -69.76, 0.9f, 10,
                    "Une galaxie satellite de la nôtre, comme un morceau de Voie lactée détaché. Ciel austral, œil nu.",
                    W + "Grand_Nuage_de_Magellan"),
            new Obj("Petit Nuage de Magellan", "Galaxie", "petit nuage magellan smc", 13.19, -72.83, 2.7f, 8,
                    "L'autre galaxie satellite visible à l'œil nu depuis l'hémisphère sud.",
                    W + "Petit_Nuage_de_Magellan"),
            new Obj("Nébuleuse de la Carène", "Nébuleuse", "carene eta carinae", 161.26, -59.87, 1.0f, 9,
                    "Une immense nébuleuse autour de l'étoile géante Êta Carinae. Ciel austral, superbe aux jumelles.",
                    W + "Nébuleuse_de_la_Carène"),
    };

    private DeepSky() {
    }

    /** Page Wikipédia (française) d'une planète, de la Lune ou du Soleil. */
    public static String bodyWiki(int body) {
        String[] pages = {"Soleil", "Lune", "Mercure_(planète)", "Vénus_(planète)", "Mars_(planète)",
                "Jupiter_(planète)", "Saturne_(planète)", "Uranus_(planète)", "Neptune_(planète)",
                "Pluton_(planète_naine)"};
        return W + pages[body];
    }

    /** Recherche Wikipédia (va directement à la page si le titre existe). */
    public static String search(String name) {
        return "https://fr.wikipedia.org/w/index.php?search=" + android.net.Uri.encode(name) + "&go=Go";
    }

    /** Conseil d'observation pour une planète. */
    public static String bodyAdvice(int body) {
        switch (body) {
            case Ephemeris.MOON:
                return "Aux jumelles ou au télescope : les cratères ressortent le long de la limite jour-nuit (le terminateur), pas à la pleine Lune.";
            case Ephemeris.MERCURY:
                return "Toujours bas sur l'horizon, juste après le coucher ou avant le lever du Soleil. Au télescope, on voit sa phase.";
            case Ephemeris.VENUS:
                return "L'astre le plus brillant après la Lune. Au télescope, elle montre des phases comme la Lune.";
            case Ephemeris.MARS:
                return "Orangée à l'œil nu. Au télescope, près de l'opposition, une calotte polaire et des taches sombres.";
            case Ephemeris.JUPITER:
                return "Aux jumelles : ses quatre grandes lunes alignées. Au télescope : les bandes nuageuses et la Grande Tache rouge.";
            case Ephemeris.SATURN:
                return "Ses anneaux se voient dès 30 fois de grossissement : le spectacle le plus saisissant d'un petit télescope. Titan est à côté.";
            case Ephemeris.URANUS:
                return "Un petit disque bleu-vert au télescope ; à la limite de l'œil nu par ciel très noir.";
            case Ephemeris.NEPTUNE:
                return "Un point bleuté, télescope nécessaire.";
            case Ephemeris.SUN:
                return "Ne jamais le regarder sans filtre solaire homologué : risque de brûlure définitive des yeux.";
            default:
                return "Hors de portée des petits télescopes (magnitude 14).";
        }
    }
}
