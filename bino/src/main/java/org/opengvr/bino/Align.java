package org.opengvr.bino;

/**
 * Recalage du décor virtuel sur le réel. Matrices 3×3 en lignes.
 *
 * Le décor virtuel est vu par M = R(p) · Hᵀ · Ry(θ) : θ tourne le décor (cap), p corrige la hauteur dans le
 * repère du téléphone, H est la rotation téléphone → monde donnée par les capteurs. Pendant le recalage, M
 * est figée : l'amer garde la direction c = M·T à l'écran. Quand l'amer réel arrive dessous, on cherche θ et
 * p pour que la pose actuelle donne exactement cette direction.
 */
public final class Align {
    private Align() {
    }

    /** M = R(p) · Hᵀ · Ry(θ), angles en degrés. */
    public static void overlay(float[] h, float pitchDeg, float yawDeg, float[] out) {
        double p = Math.toRadians(pitchDeg), t = Math.toRadians(yawDeg);
        double cp = Math.cos(p), sp = Math.sin(p), ct = Math.cos(t), st = Math.sin(t);
        for (int j = 0; j < 3; j++) {
            // Colonne j de Ry(θ)
            double x = j == 0 ? ct : j == 2 ? st : 0, y = j == 1 ? 1 : 0, z = j == 0 ? -st : j == 2 ? ct : 0;
            double a = h[0] * x + h[3] * y + h[6] * z;
            double b = h[1] * x + h[4] * y + h[7] * z;
            double c = h[2] * x + h[5] * y + h[8] * z;
            out[j] = (float) a;
            out[3 + j] = (float) (cp * b - sp * c);
            out[6 + j] = (float) (sp * b + cp * c);
        }
    }

    public static float[] mul(float[] m, float[] v) {
        return new float[]{m[0] * v[0] + m[1] * v[1] + m[2] * v[2], m[3] * v[0] + m[4] * v[1] + m[5] * v[2],
                m[6] * v[0] + m[7] * v[1] + m[8] * v[2]};
    }

    public static float[] mulT(float[] m, float[] v) {
        return new float[]{m[0] * v[0] + m[3] * v[1] + m[6] * v[2], m[1] * v[0] + m[4] * v[1] + m[7] * v[2],
                m[2] * v[0] + m[5] * v[1] + m[8] * v[2]};
    }

    /** Direction dans le monde du suivi de tête, pour une direction c de l'écran et une correction p. */
    private static double[] world(float[] h, float[] c, double pDeg) {
        double p = Math.toRadians(pDeg), cp = Math.cos(p), sp = Math.sin(p);
        double x = c[0], y = cp * c[1] + sp * c[2], z = -sp * c[1] + cp * c[2];
        return new double[]{h[0] * x + h[1] * y + h[2] * z, h[3] * x + h[4] * y + h[5] * z,
                h[6] * x + h[7] * y + h[8] * z};
    }

    /**
     * @param h      pose actuelle des capteurs (l'amer réel est sous le repère figé)
     * @param c      direction figée du repère, dans le repère de l'écran
     * @param target direction locale de l'amer
     * @return {cap θ, hauteur p} en degrés, ou null si l'écart de hauteur dépasse maxPitch
     */
    public static float[] solve(float[] h, float[] c, float[] target, float maxPitch) {
        double best = Double.NaN, prevP = -maxPitch, prevE = world(h, c, prevP)[1] - target[1];
        // La hauteur varie régulièrement avec p : on repère le changement de signe le plus proche de zéro
        for (int i = 1; i <= 80; i++) {
            double p = -maxPitch + 2 * maxPitch * i / 80.0, e = world(h, c, p)[1] - target[1];
            if (prevE == 0 || prevE * e < 0) {
                double a = prevP, b = p, ea = prevE;
                for (int k = 0; k < 40; k++) {
                    double m = (a + b) / 2, em = world(h, c, m)[1] - target[1];
                    if (ea * em <= 0) {
                        b = m;
                    } else {
                        a = m;
                        ea = em;
                    }
                }
                double r = (a + b) / 2;
                if (Double.isNaN(best) || Math.abs(r) < Math.abs(best)) {
                    best = r;
                }
            }
            prevP = p;
            prevE = e;
        }
        if (Double.isNaN(best)) {
            return null;
        }
        double[] w = world(h, c, best);
        double seen = Math.toDegrees(Math.atan2(w[0], -w[2])), real = Math.toDegrees(Math.atan2(target[0], -target[2]));
        return new float[]{(float) Geo.wrap(real - seen), (float) best};
    }
}
