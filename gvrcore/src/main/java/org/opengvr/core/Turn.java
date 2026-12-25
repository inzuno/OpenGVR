package org.opengvr.core;

/**
 * Étalonnage sur un tour complet : le gyroscope compte un peu trop ou pas assez de degrés (environ 0,75 % sur un
 * Galaxy S9, soit 2,7° par tour). On valide un amer, on fait un tour, on valide le même amer : l'écart donne
 * l'erreur d'échelle. La dérive lente s'y mélange ; si elle est mal connue, un second tour dans l'autre sens
 * sépare les deux.
 */
public final class Turn {
    public static final int NOT_FULL = 0, WRONG_PLACE = 1, OTHER_WAY = 2, SAME_WAY = 3, DONE = 4;
    /** Tour commencé pour de bon : on peut regarder de nouveau l'amer. */
    public static final int ENOUGH = 300;
    public static final double MAX_SCALE = 0.03;

    private double angle, from, drift;
    private long time;
    private double[] first;
    /** Résultat : erreur d'échelle (0,01 = 1 %) et dérive (degrés par seconde, NaN si elle n'est pas mesurée). */
    public double scale, measuredDrift;

    /** @param angle rotation du décor donnée par l'amer ; turned : degrés parcourus d'après le suivi ; drift : °/s */
    public void begin(double angle, double turned, long now, double drift) {
        first = null;
        this.drift = drift;
        mark(angle, turned, now);
    }

    private void mark(double a, double turned, long now) {
        angle = a;
        from = turned;
        time = now;
    }

    public double progress(double turned) {
        return Math.abs(turned - from);
    }

    /** Le même amer est validé de nouveau. @param doubt incertitude sur la dérive (degrés par seconde) */
    public int add(double a, double turned, long now, double doubt) {
        double d = turned - from, g = wrap(a - angle), dt = (now - time) / 1000.0;
        double turns = Math.rint(d / 360);
        // Vraie rotation : ce que le suivi a vu, plus la correction demandée par l'amer
        if (turns == 0 || Math.abs(d + g - turns * 360) > 20) {
            return NOT_FULL;
        }
        if (first == null) {
            if (Math.abs(g) > MAX_SCALE * Math.abs(d) + 0.1 * dt) {
                return WRONG_PLACE;
            }
            if (doubt * dt / Math.abs(d) > 0.0015) {
                first = new double[]{d, g, dt};
                mark(a, turned, now);
                return OTHER_WAY;
            }
            scale = (g - drift * dt) / d;
            measuredDrift = Double.NaN;
        } else {
            if (d * first[0] > 0) {
                return SAME_WAY;
            }
            // g = dérive × durée + échelle × rotation, pour chacun des deux tours
            double det = first[2] * d - dt * first[0];
            measuredDrift = (first[1] * d - g * first[0]) / det;
            scale = (first[2] * g - dt * first[1]) / det;
        }
        return Math.abs(scale) > MAX_SCALE || Math.abs(measuredDrift) > 0.15 ? WRONG_PLACE : DONE;
    }

    /** Écart d'angle ramené entre -180 et 180. */
    static double wrap(double a) {
        a %= 360;
        return a > 180 ? a - 360 : a < -180 ? a + 360 : a;
    }

    /** Résultat d'une validation, en clair. @param what ce que l'on vise : « lieu », « point » */
    public static String text(int k, double scale, String what) {
        switch (k) {
            case DONE:
                return String.format(java.util.Locale.FRANCE, "Étalonnage terminé : %.1f° d'erreur par tour, maintenant compensée", Math.abs(scale) * 360);
            case OTHER_WAY: return "Très bien. Refaites un tour, dans l'autre sens";
            case SAME_WAY: return "C'était le même sens : tournez de l'autre côté";
            case NOT_FULL: return "Tour incomplet : continuez jusqu'au même " + what;
            case WRONG_PLACE: return "Écart trop grand : était-ce le même " + what + " ? Recommencez";
            default: return "Hauteur trop différente : est-ce bien le même " + what + " ?";
        }
    }

    /** Pendant le tour. */
    public static String progressText(double degrees, String what) {
        return degrees < ENOUGH ? "Tournez sur vous-même, sans vous presser : " + Math.round(degrees / 10) * 10 + "° sur 360°"
                : "Tour presque fini : visez de nouveau le même " + what;
    }

    /** Valeur affichée dans les réglages. */
    public static String value(double scale) {
        return scale == 0 ? "non fait" : String.format(java.util.Locale.FRANCE, "%.1f° par tour", Math.abs(scale) * 360);
    }
}
