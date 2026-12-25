package org.opengvr.bino;

import org.opengvr.core.Heading;
import android.content.SharedPreferences;

/** Erreur de la boussole mesurée avec des amers, gardée d'un lancement à l'autre (une journée au plus). */
final class CompassMemory {
    private static final String CURVE = "bino_compass", WHEN = "bino_compass_time";

    private CompassMemory() {
    }

    static void save(SharedPreferences p, Heading h) {
        if (h.landmarks() > 0) {
            p.edit().putString(CURVE, h.save()).putLong(WHEN, System.currentTimeMillis()).apply();
        }
    }

    /** Plus la mesure est ancienne, moins on s'y fie. */
    static void load(SharedPreferences p, Heading h) {
        String s = p.getString(CURVE, null);
        double hours = (System.currentTimeMillis() - p.getLong(WHEN, 0)) / 3600000.0;
        if (s != null && hours >= 0 && hours < 24) {
            try {
                h.load(s, 2 + hours * 0.4);
            } catch (NumberFormatException e) {
                h.reset();
            }
        }
    }

    static void clear(SharedPreferences p) {
        p.edit().remove(CURVE).remove(WHEN).apply();
    }
}
