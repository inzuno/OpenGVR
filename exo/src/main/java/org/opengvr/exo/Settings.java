package org.opengvr.exo;

/** Catalogue des réglages : onglets, rangées, valeurs possibles, aide affichée. */
final class Settings {
    static class Row {
        final String key, label, hint, unit;
        final String[] names;
        final int min, max, step, def;

        Row(String key, String label, String hint, int def, String... names) {
            this.key = key;
            this.label = label;
            this.hint = hint;
            this.names = names;
            this.def = def;
            min = 0;
            max = names.length - 1;
            step = 1;
            unit = "";
        }

        Row(String key, String label, String hint, int def, int min, int max, int step, String unit) {
            this.key = key;
            this.label = label;
            this.hint = hint;
            this.def = def;
            this.min = min;
            this.max = max;
            this.step = step;
            this.unit = unit;
            names = null;
        }

        String text(int v) {
            return names != null ? names[Math.max(0, Math.min(max, v))] : v + unit;
        }
    }

    static final String[] TABS = {"Vitre", "Affichage", "Commandes", "Son", "Partie", "Image"};

    static final Row[][] ROWS = {
            {
                    new Row("ar", "Derrière la vitre", "Réalité augmentée : la caméra du téléphone. Virtuelle : un décor complet.", 1, "Décor virtuel", "Réalité augmentée"),
                    new Row("lens", "Objectif", "Le grand-angle couvre toute la vitre et garde de la marge quand la tête tourne vite.", 1, "Principal", "Grand-angle", "Téléobjectif"),
                    new Row("pano", "Champ montré", "Grandeur nature : confortable. Panoramique : tout le champ de la caméra tient dans la vitre, les distances semblent plus grandes.", 0, "Grandeur nature", "Panoramique"),
                    new Row("window", "Taille de la vitre", "Plus la vitre est étroite, plus les écrans latéraux comptent.", 1, "Étroite", "Normale", "Large"),
                    new Row("cam43", "Format de la caméra", "4:3 utilise tout le capteur, donc plus de hauteur.", 1, "16:9", "4:3"),
                    new Row("camlight", "Luminosité de la caméra", "Assombrir la pièce fait ressortir les ennemis.", 80, 20, 100, 10, " %"),
                    new Row("latency", "Calage de l'image", "Si la pièce semble glisser quand la tête tourne : augmentez ou diminuez.", 0, -80, 80, 10, " ms"),
            },
            {
                    new Row("hud", "Opacité des jauges", "Consoles, écrans et textes du casque.", 100, 40, 100, 10, " %"),
                    new Row("text", "Taille des textes", "Annonces, scores et noms dans la vitre.", 100, 80, 150, 10, " %"),
                    new Row("subs", "Sous-titres", "Écrit ce que dit l'opératrice.", 1, "Non", "Oui"),
                    new Row("points", "Points affichés", "Petits nombres au-dessus des ennemis détruits.", 1, "Non", "Oui"),
                    new Row("daltonien", "Couleurs contrastées", "Bleu et jaune au lieu de rouge et vert.", 0, "Non", "Oui"),
                    new Row("flash", "Éclairs réduits", "Moins de lumière vive et de clignotements.", 0, "Non", "Oui"),
                    new Row("night", "Lumière rouge de nuit", "Toute l'image en rouge sombre, pour ne pas éblouir.", 0, "Non", "Oui"),
            },
            {
                    new Row("assist", "Aide à la visée", "Attire le tir vers la pièce la plus proche du viseur.", 2, "Aucune", "Légère", "Normale", "Forte"),
                    new Row("auto", "Tir automatique", "L'arme tire seule quand une cible est dans le viseur. Pratique sans manette.", 0, "Non", "Oui"),
                    new Row("left", "Main qui tient l'arme", "Place l'arme à droite ou à gauche.", 0, "Droite", "Gauche"),
                    new Row("laser", "Trait de visée", "Fine ligne entre le canon et le point visé.", 1, "Non", "Oui"),
                    new Row("vib", "Vibrations", "Le téléphone vibre avec les tirs et les coups reçus.", 1, "Non", "Oui"),
                    new Row("dodge", "Amplitude de l'esquive", "Déplacement visible quand vous penchez la tête. Baissez en cas d'inconfort.", 100, 0, 100, 25, " %"),
            },
            {
                    new Row("vfx", "Effets", "Tirs, impacts, explosions.", 100, 0, 100, 10, " %"),
                    new Row("vmusic", "Musique", "Elle s'étoffe avec le nombre d'ennemis.", 60, 0, 100, 10, " %"),
                    new Row("vvoice", "Opératrice", "Voix qui annonce les objectifs.", 100, 0, 100, 10, " %"),
                    new Row("vamb", "Ambiance", "Pluie, vent, machines (décor virtuel).", 60, 0, 100, 10, " %"),
                    new Row("spatial", "Son spatial", "Situe les ennemis à l'oreille, même dans le dos. Avec un casque audio.", 1, "Non", "Oui"),
            },
            {
                    new Row("difficulty", "Difficulté", "Joue sur les dégâts, la vitesse, les préavis et les points gagnés.", 1, Sim.DIFF),
                    new Row("adaptive", "Coup de pouce discret", "Les coups font un peu moins mal quand vous en prenez beaucoup d'affilée.", 1, "Non", "Oui"),
                    new Row("arc", "D'où viennent les ennemis", "Choisissez « Devant » si vous êtes sur un canapé, « Tout autour » debout ou sur un siège tournant.", 2, "Devant (120°)", "Large (200°)", "Tout autour (360°)"),
                    new Row("height", "Position", "Place le sol à la bonne hauteur.", 0, "Debout", "Assis"),
            },
            {
                    new Row("quality", "Détails", "Élevé : reflets au sol, pluie dense, particules. Baissez si l'image saccade ou si le téléphone chauffe.", 2, "Économe", "Moyen", "Élevé"),
                    new Row("msaa", "Lissage des bords", "Pris en compte au prochain lancement.", 2, "Non", "×2", "×4"),
                    new Row("res", "Finesse de l'image", "Pris en compte au prochain lancement.", 100, 70, 130, 10, " %"),
            },
    };

    private Settings() {
    }

    /** Téléphones d'avant 2021 (S9...) : réglages d'image de départ allégés, pour tenir 60 images par seconde. */
    private static int def(Row r) {
        if (android.os.Build.VERSION.SDK_INT < 31) {
            if (r.key.equals("quality") || r.key.equals("msaa")) return 1;
            if (r.key.equals("res")) return 80;
        }
        return r.def;
    }

    static int value(Profile p, Row r) {
        return p.get("r_" + r.key, def(r));
    }

    static int value(Profile p, String key) {
        for (Row[] t : ROWS) for (Row r : t) if (r.key.equals(key)) return value(p, r);
        throw new IllegalArgumentException(key);
    }

    static void change(Profile p, Row r, int dir) {
        int v = value(p, r) + dir * r.step;
        if (r.names != null) v = (v + r.names.length) % r.names.length;
        else v = Math.max(r.min, Math.min(r.max, v));
        p.set("r_" + r.key, v);
    }

    static void apply(Profile p, Opt o, Sound s) {
        o.ar = value(p, "ar") == 1;
        o.panoramic = value(p, "pano") == 1;
        o.window = value(p, "window");
        o.camLight = value(p, "camlight") / 100f;
        o.hud = value(p, "hud") / 100f;
        o.text = value(p, "text") / 100f;
        o.subtitles = value(p, "subs") == 1;
        o.damageText = value(p, "points") == 1;
        o.colorBlind = value(p, "daltonien") == 1;
        o.flashReduced = value(p, "flash") == 1;
        o.night = value(p, "night") == 1;
        o.assist = new float[]{0, 0.6f, 1, 1.7f}[value(p, "assist")];
        o.autoFire = value(p, "auto") == 1;
        o.leftHand = value(p, "left") == 1;
        o.laser = value(p, "laser") == 1;
        o.vibration = value(p, "vib") == 1;
        o.dodge = value(p, "dodge") / 100f;
        o.difficulty = value(p, "difficulty");
        o.adaptive = value(p, "adaptive") == 1;
        o.arc = value(p, "arc");
        o.height = value(p, "height");
        o.quality = value(p, "quality");
        o.msaa = new int[]{0, 2, 4}[value(p, "msaa")];
        o.resolution = value(p, "res") / 100f;
        s.mixer.volEffects = value(p, "vfx") / 100f;
        s.mixer.volMusic = value(p, "vmusic") / 100f * 0.8f;
        s.mixer.volVoice = value(p, "vvoice") / 100f;
        s.mixer.volAmbience = value(p, "vamb") / 100f;
        s.mixer.spatial = value(p, "spatial") == 1;
    }
}
