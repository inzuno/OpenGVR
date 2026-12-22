package org.opengvr.star;

/**
 * Positions du Soleil, de la Lune et des planètes à une date donnée, et passage du ciel
 * (coordonnées équatoriales J2000) au ciel local (horizon, points cardinaux).
 *
 * Méthode de Paul Schlyter (« How to compute planetary positions », éléments orbitaux moyens et
 * principales perturbations de la Lune, de Jupiter, de Saturne et d'Uranus) : précision de l'ordre
 * de la minute d'angle pour les planètes et de quelques minutes pour la Lune, largement suffisante
 * pour l'œil et le casque.
 *
 * Repère « ciel » (le même que les étoiles) : y = pôle nord céleste, x = ascension droite 0 h,
 * -z = ascension droite 6 h. Repère local : y = zénith, -z = nord, x = est (avant correction de cap).
 */
public final class Ephemeris {
    public static final int SUN = 0, MOON = 1, MERCURY = 2, VENUS = 3, MARS = 4, JUPITER = 5, SATURN = 6,
            URANUS = 7, NEPTUNE = 8, PLUTO = 9, COUNT = 10;
    public static final String[] NAMES = {"Soleil", "Lune", "Mercure", "Vénus", "Mars", "Jupiter", "Saturne",
            "Uranus", "Neptune", "Pluton"};
    /** Textures (assets/planetes/mini/…jpg). */
    public static final String[] TEXTURES = {"soleil", "lune", "mercure", "venus", "mars", "jupiter", "saturne",
            "uranus", "neptune", "pluton"};

    /** Résultat : direction (repère ciel), distance (UA, Lune : rayons terrestres), magnitude approximative. */
    public final float[][] dir = new float[COUNT][3];
    public final double[] distance = new double[COUNT];
    public final float[] magnitude = new float[COUNT];
    /** Fraction éclairée de la Lune (0 = nouvelle, 1 = pleine). */
    public double moonPhase;

    private static double rad(double d) {
        return Math.toRadians(d);
    }

    private static double rev(double x) {
        return x - Math.floor(x / 360.0) * 360.0;
    }

    /** Jours depuis le 0 janvier 2000 à 0 h TU (définition de Schlyter). */
    public static double dayNumber(long utcMillis) {
        return utcMillis / 86400000.0 + 2440587.5 - 2451543.5;
    }

    /** Temps sidéral local (degrés) pour la longitude est donnée, ramené à l'équinoxe J2000. */
    public static double localSiderealDeg(long utcMillis, double lonEastDeg) {
        double jd = utcMillis / 86400000.0 + 2440587.5;
        double t = jd - 2451545.0;
        double gmst = 280.46061837 + 360.98564736629 * t;
        return rev(gmst + lonEastDeg);
    }

    /**
     * Matrice 4x4 (colonnes, OpenGL) qui passe du repère ciel au repère local pour un lieu et
     * une heure : latitude, longitude est, temps sidéral local (degrés).
     */
    public static void skyToLocal(double latDeg, double lstDeg, float[] m16, long utcMillis) {
        // Image des trois axes du repère ciel (J2000), précessés jusqu'à la date
        double tc = (utcMillis / 86400000.0 + 2440587.5 - 2451545.0) / 36525.0;
        double[] a0 = precess(0, 0, tc), a1 = precess(0, 90, tc), a2 = precess(90, 0, tc);
        float[] ex = local(a0[0], a0[1], latDeg, lstDeg);
        float[] ey = local(a1[0], a1[1], latDeg, lstDeg);
        float[] e6h = local(a2[0], a2[1], latDeg, lstDeg);   // -z du repère ciel
        m16[0] = ex[0];
        m16[1] = ex[1];
        m16[2] = ex[2];
        m16[3] = 0;
        m16[4] = ey[0];
        m16[5] = ey[1];
        m16[6] = ey[2];
        m16[7] = 0;
        m16[8] = -e6h[0];
        m16[9] = -e6h[1];
        m16[10] = -e6h[2];
        m16[11] = 0;
        m16[12] = m16[13] = m16[14] = 0;
        m16[15] = 1;
    }

    /**
     * Précession (UAI 1976, Lieske) d'une direction J2000 jusqu'à la date (siècles juliens depuis
     * J2000) : {ascension droite, déclinaison} en degrés, équinoxe de la date.
     */
    static double[] precess(double raDeg, double decDeg, double tc) {
        double as = Math.PI / (180 * 3600);
        double zeta = (2306.2181 * tc + 0.30188 * tc * tc + 0.017998 * tc * tc * tc) * as;
        double z = (2306.2181 * tc + 1.09468 * tc * tc + 0.018203 * tc * tc * tc) * as;
        double theta = (2004.3109 * tc - 0.42665 * tc * tc - 0.041833 * tc * tc * tc) * as;
        double ra = rad(raDeg), dec = rad(decDeg);
        double A = Math.cos(dec) * Math.sin(ra + zeta);
        double B = Math.cos(theta) * Math.cos(dec) * Math.cos(ra + zeta) - Math.sin(theta) * Math.sin(dec);
        double C = Math.sin(theta) * Math.cos(dec) * Math.cos(ra + zeta) + Math.cos(theta) * Math.sin(dec);
        return new double[]{Math.toDegrees(Math.atan2(A, B) + z), Math.toDegrees(Math.asin(Math.max(-1, Math.min(1, C))))};
    }

    /** Direction locale (y zénith, -z nord, x est) d'un point du ciel (AD, déclinaison en degrés). */
    public static float[] local(double raDeg, double decDeg, double latDeg, double lstDeg) {
        double h = rad(lstDeg - raDeg), d = rad(decDeg), phi = rad(latDeg);
        double sinAlt = Math.sin(phi) * Math.sin(d) + Math.cos(phi) * Math.cos(d) * Math.cos(h);
        double alt = Math.asin(Math.max(-1, Math.min(1, sinAlt)));
        double az = Math.atan2(-Math.cos(d) * Math.sin(h),
                Math.sin(d) * Math.cos(phi) - Math.cos(d) * Math.cos(h) * Math.sin(phi));
        return new float[]{(float) (Math.cos(alt) * Math.sin(az)), (float) Math.sin(alt),
                (float) (-Math.cos(alt) * Math.cos(az))};
    }

    private static float[] skyVec(double raRad, double decRad) {
        return new float[]{(float) (Math.cos(decRad) * Math.cos(raRad)), (float) Math.sin(decRad),
                (float) (-Math.cos(decRad) * Math.sin(raRad))};
    }

    // Éléments orbitaux : N, i, w, a, e, M (degrés, UA) et leurs dérivées par jour
    private static final double[][] EL = {
            // Mercure
            {48.3313, 3.24587E-5, 7.0047, 5.00E-8, 29.1241, 1.01444E-5, 0.387098, 0, 0.205635, 5.59E-10, 168.6562, 4.0923344368},
            // Vénus
            {76.6799, 2.46590E-5, 3.3946, 2.75E-8, 54.8910, 1.38374E-5, 0.723330, 0, 0.006773, -1.302E-9, 48.0052, 1.6021302244},
            // Mars
            {49.5574, 2.11081E-5, 1.8497, -1.78E-8, 286.5016, 2.92961E-5, 1.523688, 0, 0.093405, 2.516E-9, 18.6021, 0.5240207766},
            // Jupiter
            {100.4542, 2.76854E-5, 1.3030, -1.557E-7, 273.8777, 1.64505E-5, 5.20256, 0, 0.048498, 4.469E-9, 19.8950, 0.0830853001},
            // Saturne
            {113.6634, 2.38980E-5, 2.4886, -1.081E-7, 339.3939, 2.97661E-5, 9.55475, 0, 0.055546, -9.499E-9, 316.9670, 0.0334442282},
            // Uranus
            {74.0005, 1.3978E-5, 0.7733, 1.9E-8, 96.6612, 3.0565E-5, 19.18171, -1.55E-8, 0.047318, 7.45E-9, 142.5905, 0.011725806},
            // Neptune
            {131.7806, 3.0173E-5, 1.7700, -2.55E-7, 272.8461, -6.027E-6, 30.05826, 3.313E-8, 0.008606, 2.15E-9, 260.2471, 0.005995147},
    };

    /** Calcule toutes les positions pour l'instant donné (millisecondes TU). */
    public void compute(long utcMillis) {
        double d = dayNumber(utcMillis);
        double ecl = rad(23.4393);
        // Les longitudes sont « de la date » : on les ramène à J2000 (précession)
        double prec = 3.82394E-5 * d;

        // Soleil (géocentrique)
        double ws = 282.9404 + 4.70935E-5 * d, es = 0.016709 - 1.151E-9 * d, ms = rev(356.0470 + 0.9856002585 * d);
        double eS = ms + Math.toDegrees(es * Math.sin(rad(ms)) * (1 + es * Math.cos(rad(ms))));
        double xv = Math.cos(rad(eS)) - es, yv = Math.sqrt(1 - es * es) * Math.sin(rad(eS));
        double vS = Math.toDegrees(Math.atan2(yv, xv)), rS = Math.sqrt(xv * xv + yv * yv);
        double lonSun = rev(vS + ws);
        double xs = rS * Math.cos(rad(lonSun)), ys = rS * Math.sin(rad(lonSun));
        setFromEcliptic(SUN, xs, ys, 0, ecl, prec);
        distance[SUN] = rS;
        magnitude[SUN] = -26.7f;

        // Lune (géocentrique, en rayons terrestres)
        double nm = rev(125.1228 - 0.0529538083 * d), im = 5.1454, wm = rev(318.0634 + 0.1643573223 * d);
        double am = 60.2666, em = 0.054900, mm = rev(115.3654 + 13.0649929509 * d);
        double[] mp = orbit(nm, im, wm, am, em, mm);
        double lonM = Math.toDegrees(Math.atan2(mp[1], mp[0])), latM = Math.toDegrees(Math.atan2(mp[2], Math.hypot(mp[0], mp[1])));
        double rM = Math.sqrt(mp[0] * mp[0] + mp[1] * mp[1] + mp[2] * mp[2]);
        double ls = rev(ms + ws), lm = rev(mm + wm + nm), dd = rev(lm - ls), f = rev(lm - nm);
        lonM += -1.274 * sin(mm - 2 * dd) + 0.658 * sin(2 * dd) - 0.186 * sin(ms) - 0.059 * sin(2 * mm - 2 * dd)
                - 0.057 * sin(mm - 2 * dd + ms) + 0.053 * sin(mm + 2 * dd) + 0.046 * sin(2 * dd - ms)
                + 0.041 * sin(mm - ms) - 0.035 * sin(dd) - 0.031 * sin(mm + ms) - 0.015 * sin(2 * f - 2 * dd)
                + 0.011 * sin(mm - 4 * dd);
        latM += -0.173 * sin(f - 2 * dd) - 0.055 * sin(mm - f - 2 * dd) - 0.046 * sin(mm + f - 2 * dd)
                + 0.033 * sin(f + 2 * dd) + 0.017 * sin(2 * mm + f);
        rM += -0.58 * cos(mm - 2 * dd) - 0.46 * cos(2 * dd);
        setFromEcliptic(MOON, Math.cos(rad(lonM)) * Math.cos(rad(latM)), Math.sin(rad(lonM)) * Math.cos(rad(latM)),
                Math.sin(rad(latM)), ecl, prec);
        distance[MOON] = rM;
        double elong = Math.acos(Math.cos(rad(lonM - lonSun)) * Math.cos(rad(latM)));
        moonPhase = (1 - Math.cos(elong)) / 2;
        magnitude[MOON] = (float) (-12.7 + 2.5 * Math.log10(1 / Math.max(0.01, moonPhase)));

        // Planètes (héliocentriques, puis vues de la Terre)
        double mj = rev(EL[3][10] + EL[3][11] * d), msat = rev(EL[4][10] + EL[4][11] * d), mu = rev(EL[5][10] + EL[5][11] * d);
        for (int p = 0; p < 7; p++) {
            double[] e = EL[p];
            double[] h = orbit(e[0] + e[1] * d, e[2] + e[3] * d, e[4] + e[5] * d, e[6] + e[7] * d,
                    e[8] + e[9] * d, rev(e[10] + e[11] * d));
            if (p >= 3 && p <= 5) {
                double lon = Math.toDegrees(Math.atan2(h[1], h[0]));
                double r = Math.sqrt(h[0] * h[0] + h[1] * h[1] + h[2] * h[2]);
                double lat = Math.toDegrees(Math.asin(h[2] / r));
                if (p == 3) {
                    lon += -0.332 * sin(2 * mj - 5 * msat - 67.6) - 0.056 * sin(2 * mj - 2 * msat + 21)
                            + 0.042 * sin(3 * mj - 5 * msat + 21) - 0.036 * sin(mj - 2 * msat)
                            + 0.022 * cos(mj - msat) + 0.023 * sin(2 * mj - 3 * msat + 52)
                            - 0.016 * sin(mj - 5 * msat - 69);
                } else if (p == 4) {
                    lon += 0.812 * sin(2 * mj - 5 * msat - 67.6) - 0.229 * cos(2 * mj - 4 * msat - 2)
                            + 0.119 * sin(mj - 2 * msat - 3) + 0.046 * sin(2 * mj - 6 * msat - 69)
                            + 0.014 * sin(mj - 3 * msat + 32);
                    lat += -0.020 * cos(2 * mj - 4 * msat - 2) + 0.018 * sin(2 * mj - 6 * msat - 49);
                } else {
                    lon += 0.040 * sin(msat - 2 * mu + 6) + 0.035 * sin(msat - 3 * mu + 33) - 0.015 * sin(mj - mu + 20);
                }
                h = new double[]{r * cos(lon) * cos(lat), r * sin(lon) * cos(lat), r * sin(lat)};
            }
            planet(MERCURY + p, h, xs, ys, ecl, prec);
        }

        // Pluton (formule d'ajustement de Schlyter, valable de 1800 à 2200 environ)
        double sP = rad(50.03 + 0.033459652 * d), pP = rad(238.95 + 0.003968789 * d);
        double lonP = 238.9508 + 0.00400703 * d - 19.799 * Math.sin(pP) + 19.848 * Math.cos(pP)
                + 0.897 * Math.sin(2 * pP) - 4.956 * Math.cos(2 * pP) + 0.610 * Math.sin(3 * pP) + 1.211 * Math.cos(3 * pP)
                - 0.341 * Math.sin(4 * pP) - 0.190 * Math.cos(4 * pP) + 0.128 * Math.sin(5 * pP) - 0.034 * Math.cos(5 * pP)
                - 0.038 * Math.sin(6 * pP) + 0.031 * Math.cos(6 * pP) + 0.020 * Math.sin(sP - pP) - 0.010 * Math.cos(sP - pP);
        double latP = -3.9082 - 5.453 * Math.sin(pP) - 14.975 * Math.cos(pP) + 3.527 * Math.sin(2 * pP)
                + 1.673 * Math.cos(2 * pP) - 1.051 * Math.sin(3 * pP) + 0.328 * Math.cos(3 * pP)
                + 0.179 * Math.sin(4 * pP) - 0.292 * Math.cos(4 * pP) + 0.019 * Math.sin(5 * pP)
                + 0.100 * Math.cos(5 * pP) - 0.031 * Math.sin(6 * pP) - 0.026 * Math.cos(6 * pP)
                + 0.011 * Math.cos(sP - pP);
        double rP = 40.72 + 6.68 * Math.sin(pP) + 6.90 * Math.cos(pP) - 1.18 * Math.sin(2 * pP)
                - 0.03 * Math.cos(2 * pP) + 0.15 * Math.sin(3 * pP) - 0.14 * Math.cos(3 * pP);
        // Longitudes « de la date » (comparaison avec les éphémérides du JPL) : précession à retirer
        double[] hp = {rP * cos(lonP) * cos(latP), rP * sin(lonP) * cos(latP), rP * sin(latP)};
        double xg = hp[0] + xs, yg = hp[1] + ys, zg = hp[2];
        setFromEcliptic(PLUTO, xg, yg, zg, ecl, prec);
        distance[PLUTO] = Math.sqrt(xg * xg + yg * yg + zg * zg);
        magnitude[PLUTO] = 14.4f;
    }

    private static final float[] V0 = {-0.36f, -4.34f, -1.51f, -9.25f, -9.0f, -7.15f, -6.9f};

    private void planet(int idx, double[] h, double xs, double ys, double ecl, double prec) {
        double xg = h[0] + xs, yg = h[1] + ys, zg = h[2];
        setFromEcliptic(idx, xg, yg, zg, ecl, prec);
        double r = Math.sqrt(h[0] * h[0] + h[1] * h[1] + h[2] * h[2]);
        double delta = Math.sqrt(xg * xg + yg * yg + zg * zg);
        distance[idx] = delta;
        double cosPhase = (r * r + delta * delta - (xs * xs + ys * ys)) / (2 * r * delta);
        double phase = Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, cosPhase))));
        int k = idx - MERCURY;
        double m = V0[k] + 5 * Math.log10(r * delta);
        if (idx == MERCURY) {
            m += 0.038 * phase - 0.000273 * phase * phase + 2e-6 * phase * phase * phase;
        } else if (idx == VENUS) {
            m += 0.0009 * phase + 0.000239 * phase * phase - 6.5e-7 * phase * phase * phase;
        } else if (idx == MARS) {
            m += 0.016 * phase;
        } else if (idx == JUPITER) {
            m += 0.005 * phase;
        }
        magnitude[idx] = (float) m;
    }

    /**
     * Lune vue depuis l'observateur et non du centre de la Terre (parallaxe : jusqu'à 1°).
     * zenithSky = direction du zénith du lieu dans le repère ciel.
     */
    public void topocentricMoon(float[] zenithSky) {
        double r = distance[MOON];
        double x = dir[MOON][0] * r - zenithSky[0], y = dir[MOON][1] * r - zenithSky[1], z = dir[MOON][2] * r - zenithSky[2];
        double l = Math.sqrt(x * x + y * y + z * z);
        dir[MOON][0] = (float) (x / l);
        dir[MOON][1] = (float) (y / l);
        dir[MOON][2] = (float) (z / l);
        distance[MOON] = l;
    }

    /** Coordonnées écliptiques géocentriques (x, y, z) → direction dans le repère ciel J2000. */
    private void setFromEcliptic(int idx, double x, double y, double z, double ecl, double precDeg) {
        if (precDeg != 0) {
            double c = Math.cos(rad(-precDeg)), s = Math.sin(rad(-precDeg));
            double nx = c * x - s * y, ny = s * x + c * y;
            x = nx;
            y = ny;
        }
        double xe = x, ye = y * Math.cos(ecl) - z * Math.sin(ecl), ze = y * Math.sin(ecl) + z * Math.cos(ecl);
        double ra = Math.atan2(ye, xe), dec = Math.atan2(ze, Math.hypot(xe, ye));
        float[] v = skyVec(ra, dec);
        System.arraycopy(v, 0, dir[idx], 0, 3);
    }

    /** Position héliocentrique (ou géocentrique pour la Lune) d'après les éléments orbitaux (degrés). */
    private static double[] orbit(double n, double i, double w, double a, double e, double m) {
        double mr = rad(m);
        double ea = mr + e * Math.sin(mr) * (1 + e * Math.cos(mr));
        for (int k = 0; k < 6; k++) {
            ea = ea - (ea - e * Math.sin(ea) - mr) / (1 - e * Math.cos(ea));
        }
        double xv = a * (Math.cos(ea) - e), yv = a * Math.sqrt(1 - e * e) * Math.sin(ea);
        double v = Math.atan2(yv, xv), r = Math.sqrt(xv * xv + yv * yv);
        double nr = rad(n), ir = rad(i), vw = v + rad(w);
        return new double[]{
                r * (Math.cos(nr) * Math.cos(vw) - Math.sin(nr) * Math.sin(vw) * Math.cos(ir)),
                r * (Math.sin(nr) * Math.cos(vw) + Math.cos(nr) * Math.sin(vw) * Math.cos(ir)),
                r * Math.sin(vw) * Math.sin(ir)};
    }

    private static double sin(double deg) {
        return Math.sin(rad(deg));
    }

    private static double cos(double deg) {
        return Math.cos(rad(deg));
    }
}
