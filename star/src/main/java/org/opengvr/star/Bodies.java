package org.opengvr.star;

/**
 * Orientation réelle des astres (pôle nord et méridien d'origine, en temps réel) et position des
 * principales lunes autour de leur planète.
 *
 * Orientation : éléments de rotation de l'UAI (rapport WGCCRE 2015, termes périodiques omis sauf
 * Neptune et Triton). Lunes : orbites circulaires ajustées sur les éphémérides JPL Horizons
 * (2025-2028) ; écart vérifié jusqu'en 2032 : < 1° autour de la planète (Titan : 3°, orbite excentrique).
 *
 * Repère « ciel » du jeu (équatorial J2000) : y = pôle nord céleste, x = AD 0 h, -z = AD 6 h.
 * Repère d'un astre (maillage) : x = longitude 0, y = pôle nord, -z = longitude 90° est.
 */
public final class Bodies {
    private Bodies() {
    }

    /** Éléments de rotation : α0, dα/T, δ0, dδ/T, W0, dW/jour (degrés, T en siècles juliens). */
    private static double[] iau(String tex) {
        switch (tex == null ? "" : tex) {
            case "soleil": return new double[]{286.13, 0, 63.87, 0, 84.176, 14.1844000};
            case "mercure": return new double[]{281.0103, -0.0328, 61.4155, -0.0049, 329.5988, 6.1385108};
            case "venus": return new double[]{272.76, 0, 67.16, 0, 160.20, -1.4813688};
            case "terre": return new double[]{0.00, -0.641, 90.00, -0.557, 190.147, 360.9856235};
            case "lune": return new double[]{269.9949, 0.0031, 66.5392, 0.0130, 38.3213, 13.17635815};
            case "mars": return new double[]{317.269202, -0.10927547, 54.432516, -0.05827105, 176.049863, 350.891982443297};
            case "jupiter": return new double[]{268.056595, -0.006499, 64.495303, 0.002413, 284.95, 870.5360000};
            case "saturne": return new double[]{40.589, -0.036, 83.537, -0.004, 38.90, 810.7939024};
            case "uranus": return new double[]{257.311, 0, -15.175, 0, 203.81, -501.1600928};
            case "neptune": return new double[]{299.36, 0, 43.46, 0, 249.978, 541.1397757};
            case "pluton": return new double[]{132.993, 0, -6.163, 0, 302.695, 56.3625225};
            case "charon": return new double[]{132.993, 0, -6.163, 0, 122.695, 56.3625225};
            case "io": return new double[]{268.05, -0.009, 64.50, 0.003, 200.39, 203.4889538};
            case "europe": return new double[]{268.08, -0.009, 64.51, 0.003, 36.022, 101.3747235};
            case "ganymede": return new double[]{268.20, -0.009, 64.57, 0.003, 44.064, 50.3176081};
            case "callisto": return new double[]{268.72, -0.009, 64.83, 0.003, 259.51, 21.5710715};
            case "titan": return new double[]{39.4827, 0, 83.4279, 0, 186.5855, 22.5769768};
            case "encelade": return new double[]{40.66, -0.036, 83.52, -0.004, 6.32, 262.7318996};
            case "triton": return new double[]{299.36, 0, 41.17, 0, 296.53, -61.2572637};
            default: return null;
        }
    }

    /** Vecteur du repère ciel du jeu à partir de coordonnées équatoriales (X, Y, Z = pôle). */
    private static float[] game(double x, double y, double z) {
        return new float[]{(float) x, (float) z, (float) -y};
    }

    /**
     * Orientation de l'astre (texture) à l'instant donné, matrice 4x4 en colonnes qui passe du
     * repère de l'astre au repère ciel ; false si l'astre n'a pas d'éléments de rotation.
     */
    public static boolean orientation(String tex, long utcMillis, float[] m16) {
        double[] e = iau(tex);
        if (e == null) {
            return false;
        }
        double d = utcMillis / 86400000.0 + 2440587.5 - 2451545.0 + 69.2 / 86400;   // TT ≈ TU + 69 s
        double t = d / 36525;
        double a0 = e[0] + e[1] * t, d0 = e[2] + e[3] * t, w = e[4] + e[5] * d;
        if ("neptune".equals(tex) || "triton".equals(tex)) {
            // Neptune (et Triton, qui suit le plan de Laplace de Neptune) : termes périodiques principaux
            double n = Math.toRadians(357.85 + 52.316 * t), n7 = Math.toRadians(177.85 + 52.316 * t);
            if ("neptune".equals(tex)) {
                a0 += 0.70 * Math.sin(n);
                d0 -= 0.51 * Math.cos(n);
                w -= 0.48 * Math.sin(n);
            } else {
                a0 = 299.36 - 32.35 * Math.sin(n7);
                d0 = 41.17 + 22.55 * Math.cos(n7);
                w += 22.25 * Math.sin(n7);
            }
        }
        double ra = Math.toRadians(a0), de = Math.toRadians(d0), wr = Math.toRadians(w % 360);
        // Pôle P, nœud Q (intersection équateur céleste / équateur de l'astre), méridien d'origine M
        double px = Math.cos(de) * Math.cos(ra), py = Math.cos(de) * Math.sin(ra), pz = Math.sin(de);
        double qx = -Math.sin(ra), qy = Math.cos(ra), qz = 0;
        double rx = py * qz - pz * qy, ry = pz * qx - px * qz, rz = px * qy - py * qx;   // P × Q
        double mx = Math.cos(wr) * qx + Math.sin(wr) * rx, my = Math.cos(wr) * qy + Math.sin(wr) * ry,
                mz = Math.cos(wr) * qz + Math.sin(wr) * rz;
        // z local = M × P (car -z = longitude 90° est = P × M)
        double zx = my * pz - mz * py, zy = mz * px - mx * pz, zz = mx * py - my * px;
        float[] cx = game(mx, my, mz), cy = game(px, py, pz), cz = game(zx, zy, zz);
        m16[0] = cx[0]; m16[1] = cx[1]; m16[2] = cx[2]; m16[3] = 0;
        m16[4] = cy[0]; m16[5] = cy[1]; m16[6] = cy[2]; m16[7] = 0;
        m16[8] = cz[0]; m16[9] = cz[1]; m16[10] = cz[2]; m16[11] = 0;
        m16[12] = m16[13] = m16[14] = 0;
        m16[15] = 1;
        return true;
    }

    // --- Lunes ---

    public static class Moon {
        public final String name, texture;
        /** Index de la planète (Ephemeris) et rayon de la planète (km). */
        public final int planet;
        public final double planetRadius, radius;
        final double poleRa, poleDec, a, l0, rate;

        Moon(String name, String texture, int planet, double planetRadius, double radius, double poleRa,
             double poleDec, double a, double l0, double rate) {
            this.name = name;
            this.texture = texture;
            this.planet = planet;
            this.planetRadius = planetRadius;
            this.radius = radius;
            this.poleRa = poleRa;
            this.poleDec = poleDec;
            this.a = a;
            this.l0 = l0;
            this.rate = rate;
        }

        /** Distance à la planète, en rayons de la planète. */
        public double distanceInRadii() {
            return a / planetRadius;
        }

        /** Direction (repère ciel) de la lune vue depuis le centre de sa planète. */
        public float[] direction(long utcMillis) {
            double t = utcMillis / 86400000.0 + 2440587.5 - 2451545.0;
            double ra = Math.toRadians(poleRa), de = Math.toRadians(poleDec);
            double nx = Math.cos(de) * Math.cos(ra), ny = Math.cos(de) * Math.sin(ra), nz = Math.sin(de);
            // q = Z × n (normalisé), w = n × q : mêmes conventions que l'ajustement sur Horizons
            double qx = -ny, qy = nx, ql = Math.hypot(qx, qy);
            qx /= ql;
            qy /= ql;
            double wx = -nz * qy, wy = nz * qx, wz = nx * qy - ny * qx;
            double l = Math.toRadians((l0 + rate * t) % 360);
            double x = Math.cos(l) * qx + Math.sin(l) * wx, y = Math.cos(l) * qy + Math.sin(l) * wy,
                    z = Math.sin(l) * wz;
            return game(x, y, z);
        }
    }

    public static final Moon[] MOONS = {
            new Moon("Io", "io", Ephemeris.JUPITER, 71492, 1821.6, 268.068, 64.485, 421770, 19.998, 203.4889521),
            new Moon("Europe", "europe", Ephemeris.JUPITER, 71492, 1560.8, 267.345, 64.817, 671088, 214.617, 101.3747775),
            new Moon("Ganymède", "ganymede", Ephemeris.JUPITER, 71492, 2634.1, 268.061, 64.360, 1070431, 221.783, 50.3176060),
            new Moon("Callisto", "callisto", Ephemeris.JUPITER, 71492, 2410.3, 268.198, 64.757, 1882842, 80.613, 21.5710938),
            new Moon("Titan", "titan", Ephemeris.SATURN, 60268, 2574.7, 37.104, 83.660, 1222429, 11.224, 22.5769571),
            new Moon("Encelade", "encelade", Ephemeris.SATURN, 60268, 252.1, 40.583, 83.536, 238039, 183.058, 262.7318012),
            new Moon("Triton", "triton", Ephemeris.NEPTUNE, 24764, 1353.4, 124.382, -20.667, 354759, 62.311, 61.2573760),
            new Moon("Charon", "charon", Ephemeris.PLUTO, 1188.3, 606, 133.009, -6.243, 19596, 304.121, 56.3625308),
    };

    /** Lune de la liste dont la texture est celle-ci, ou null. */
    public static Moon moonByTexture(String tex) {
        for (Moon m : MOONS) {
            if (m.texture.equals(tex)) {
                return m;
            }
        }
        return null;
    }
}
