package org.opengvr.star;

import java.util.Calendar;
import java.util.TimeZone;

/**
 * Principales pluies d'étoiles filantes de l'année (calendrier de l'Organisation internationale
 * des météores, IMO) : radiant au moment du pic (J2000), période d'activité, taux horaire zénithal
 * (ZHR) et corps d'origine.
 */
public final class Showers {
    public static class Shower {
        public final String name, parent, wiki;
        public final double ra, dec;
        public final int zhr;
        /** Mois et jour : début, pic, fin d'activité. */
        final int m0, d0, mp, dp, m1, d1;

        Shower(String name, int m0, int d0, int mp, int dp, int m1, int d1, double ra, double dec, int zhr,
               String parent, String wiki) {
            this.name = name;
            this.m0 = m0;
            this.d0 = d0;
            this.mp = mp;
            this.dp = dp;
            this.m1 = m1;
            this.d1 = d1;
            this.ra = ra;
            this.dec = dec;
            this.zhr = zhr;
            this.parent = parent;
            this.wiki = wiki;
        }

        public float[] dir() {
            double r = Math.toRadians(ra), d = Math.toRadians(dec);
            return new float[]{(float) (Math.cos(d) * Math.cos(r)), (float) Math.sin(d),
                    (float) (-Math.cos(d) * Math.sin(r))};
        }

        private static int dayOfYear(int m, int d) {
            int[] start = {0, 31, 59, 90, 120, 151, 181, 212, 243, 273, 304, 334};
            return start[m - 1] + d;
        }

        /** Jours avant (négatif) ou après le pic, en tenant compte du passage d'une année à l'autre. */
        public int daysFromPeak(long utcMillis) {
            Calendar c = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
            c.setTimeInMillis(utcMillis);
            int today = dayOfYear(c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH));
            int diff = today - dayOfYear(mp, dp);
            if (diff > 182) {
                diff -= 365;
            } else if (diff < -182) {
                diff += 365;
            }
            return diff;
        }

        /** Vrai si la pluie est active à cette date. */
        public boolean active(long utcMillis) {
            int dp0 = dayOfYear(m0, d0) - dayOfYear(mp, dp), dp1 = dayOfYear(m1, d1) - dayOfYear(mp, dp);
            if (dp0 > 0) {
                dp0 -= 365;
            }
            if (dp1 < 0) {
                dp1 += 365;
            }
            int k = daysFromPeak(utcMillis);
            return k >= dp0 && k <= dp1;
        }

        public String period() {
            return d0 + " " + MONTHS[m0 - 1] + " – " + d1 + " " + MONTHS[m1 - 1];
        }

        public String peak() {
            return dp + " " + MONTHS[mp - 1];
        }
    }

    private static final String[] MONTHS = {"janvier", "février", "mars", "avril", "mai", "juin", "juillet",
            "août", "septembre", "octobre", "novembre", "décembre"};
    private static final String W = "https://fr.wikipedia.org/wiki/";

    public static final Shower[] ALL = {
            new Shower("Quadrantides", 12, 28, 1, 3, 1, 12, 230, 49, 110, "l'astéroïde 2003 EH1", W + "Quadrantides"),
            new Shower("Lyrides", 4, 14, 4, 22, 4, 30, 271, 34, 18, "la comète Thatcher (C/1861 G1)", W + "Lyrides"),
            new Shower("Êta Aquarides", 4, 19, 5, 6, 5, 28, 338, -1, 50, "la comète de Halley", W + "Êta_Aquarides"),
            new Shower("Delta Aquarides", 7, 12, 7, 30, 8, 23, 340, -16, 25, "la comète 96P/Machholz", W + "Delta_Aquarides"),
            new Shower("Perséides", 7, 17, 8, 12, 8, 24, 48, 58, 100, "la comète 109P/Swift-Tuttle", W + "Perséides"),
            new Shower("Draconides", 10, 6, 10, 8, 10, 10, 262, 54, 10, "la comète 21P/Giacobini-Zinner", W + "Draconides"),
            new Shower("Orionides", 10, 2, 10, 21, 11, 7, 95, 16, 20, "la comète de Halley", W + "Orionides"),
            new Shower("Taurides du Sud", 9, 10, 11, 5, 11, 20, 52, 15, 5, "la comète d'Encke (2P)", W + "Taurides"),
            new Shower("Taurides du Nord", 10, 20, 11, 12, 12, 10, 58, 22, 5, "la comète d'Encke (2P)", W + "Taurides"),
            new Shower("Léonides", 11, 6, 11, 17, 11, 30, 152, 22, 15, "la comète 55P/Tempel-Tuttle", W + "Léonides"),
            new Shower("Géminides", 12, 4, 12, 14, 12, 20, 112, 33, 150, "l'astéroïde (3200) Phaéton", W + "Géminides"),
            new Shower("Ursides", 12, 17, 12, 22, 12, 26, 217, 76, 10, "la comète 8P/Tuttle", W + "Ursides"),
    };

    private Showers() {
    }

    /** État du jour, pour les étiquettes et les fiches. */
    public static String status(Shower s, long utcMillis) {
        int k = s.daysFromPeak(utcMillis);
        if (!s.active(utcMillis)) {
            return "inactive (pic le " + s.peak() + ")";
        }
        if (k == 0) {
            return "pic aujourd'hui, jusqu'à ~" + s.zhr + " météores/h";
        }
        return k < 0 ? "active, pic dans " + (-k) + " j (" + s.peak() + ")"
                : "active, pic passé depuis " + k + " j";
    }
}
