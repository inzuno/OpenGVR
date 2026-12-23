package org.opengvr.exo;

/**
 * Intérieur du casque, fixé à la tête : encadrement de la vitre en relief, consoles, logements des
 * deux écrans latéraux. Construit en coordonnées angulaires (degrés) autour des yeux.
 */
final class Helmet {
    /** Demi-angles de la vitre et écrans latéraux (degrés). */
    final float w, h;
    final float screenIn, screenOut, screenH;

    Helmet(float halfWidth) {
        w = halfWidth;
        h = halfWidth * 0.8f;
        screenIn = w + 2.6f;
        screenOut = Math.max(w + 15f, 48.5f);
        screenH = Math.min(17, h * 0.62f);
    }

    static float[] at(float az, float el, float r) {
        double a = Math.toRadians(az), e = Math.toRadians(el);
        return new float[]{(float) (Math.sin(a) * Math.cos(e)) * r, (float) Math.sin(e) * r, (float) (-Math.cos(a) * Math.cos(e)) * r};
    }

    /** Contour de la vitre : rectangle très arrondi, coins supérieurs coupés, bas légèrement pincé. */
    float[] outline(double t, float grow) {
        double c = Math.cos(t), s = Math.sin(t), n = 0.36;
        float x = (float) (Math.signum(c) * Math.pow(Math.abs(c), n)), y = (float) (Math.signum(s) * Math.pow(Math.abs(s), n));
        float ww = w + grow, hh = h + grow;
        if (y < 0) ww *= 1 + 0.07f * y;        // plus étroit en bas
        return new float[]{x * ww, y * hh - (y < 0 ? 0 : 1.2f * (1 - x * x))};
    }

    Mesh build() {
        Mesh m = new Mesh();
        int N = 120;
        // Bandes concentriques {élargissement (°), rayon (m), couleur, émission}
        float[][] ring = {{0, 1.30f}, {0.05f, 1.12f}, {0.9f, 1.09f}, {2.3f, 1.09f}, {2.7f, 1.12f}, {4.6f, 1.13f}, {5.4f, 1.07f}, {13, 1.0f}, {30, 0.86f}, {62, 0.7f}};
        int[] color = {0x15181E, 0x3A414D, 0x59626F, 0x1A1D24, 0x222730, 0x3E4653, 0x2A3039, 0x20252D, 0x14171C};
        for (int k = 0; k + 1 < ring.length; k++) {
            m.mat(k == 1 || k == 2 ? 0.75f : 0.45f).color(color[k]);
            for (int i = 0; i < N; i++) {
                double t0 = 2 * Math.PI * i / N, t1 = 2 * Math.PI * (i + 1) / N;
                float[] a = p(t0, ring[k]), b = p(t1, ring[k]), c = p(t1, ring[k + 1]), d = p(t0, ring[k + 1]);
                inward(m, a, b, c, d);
            }
        }
        // Filet lumineux autour de la vitre
        m.glow(0x3FA8D8, 0.55f);
        for (int i = 0; i < N; i++) {
            double t0 = 2 * Math.PI * i / N, t1 = 2 * Math.PI * (i + 1) / N;
            if (i % 30 > 25) continue;
            inward(m, p(t0, new float[]{1.35f, 1.086f}), p(t1, new float[]{1.35f, 1.086f}), p(t1, new float[]{1.6f, 1.086f}), p(t0, new float[]{1.6f, 1.086f}));
        }
        // Boulons, nervures et boîtiers
        for (int i = 0; i < 28; i++) {
            float[] o = outline(2 * Math.PI * (i + 0.5) / 28, 3.7f);
            place(m, o[0], o[1], 1.115f);
            m.mat(0.8f).color(0x7A8494).push().rx(90).cyl(0.0085f, 0.007f, 0.006f, 6).pop();
            m.pop();
        }
        for (int s = -1; s <= 1; s += 2) {
            // Logement de l'écran latéral
            float az = s * (screenIn + screenOut) / 2, hw = (screenOut - screenIn) / 2;
            float ww = (float) Math.tan(Math.toRadians(hw)) * 2.02f, hh = (float) Math.tan(Math.toRadians(screenH)) * 2.02f;
            place(m, az, 0, 1.03f);
            m.mat(0.7f).color(0x0A0C10).push().at(0, 0, -0.004f).box(ww * 1.02f, hh * 1.02f, 0.008f, 0.002f).pop();
            m.color(0x4A5361);
            for (int k = -1; k <= 1; k += 2) {
                m.push().at(0, k * (hh / 2 + 0.012f), 0.004f).box(ww + 0.05f, 0.022f, 0.03f, 0.007f).pop();
                m.push().at(k * (ww / 2 + 0.012f), 0, 0.004f).box(0.022f, hh + 0.05f, 0.03f, 0.007f).pop();
                for (int q = -1; q <= 1; q += 2) m.color(0x8A94A4).push().at(q * (ww / 2 + 0.012f), k * (hh / 2 + 0.012f), 0.021f).rx(90).cyl(0.007f, 0.006f, 0.005f, 6).pop();
                m.color(0x4A5361);
            }
            m.glow(0x3FA8D8, 0.9f).push().at(0, hh / 2 + 0.012f, 0.0205f).box(ww * 0.4f, 0.004f, 0.002f, 0.0005f).pop();
            m.pop();
            // Câbles et conduits au-dessus et au-dessous
            place(m, az, screenH + 7, 1.0f);
            m.mat(0.6f).color(0x333A45).box(0.17f, 0.05f, 0.03f, 0.01f).color(0x20252D).push().at(0, 0, 0.015f).greeble(0.15f, 0.04f, 0.012f, 6, 40 + s).pop();
            m.pop();
            place(m, az, -screenH - 8, 0.98f);
            m.color(0x20252D);
            for (int i = 0; i < 4; i++) m.cable(-0.1f, 0.03f - i * 0.016f, 0, 0, -0.03f - i * 0.016f, 0.03f, 0.1f, 0.02f - i * 0.016f, 0, 0.006f, 8);
            m.pop();
        }
        // Console basse (jauges) et bandeau haut (objectif, chef)
        place(m, 0, -h - 7.4f, 1.02f);
        m.mat(0.6f).color(0x2B313B).push().rx(-14).box(0.95f, 0.155f, 0.05f, 0.02f).pop();
        m.color(0x0A0C10).push().rx(-14).at(0, 0, 0.027f).box(0.89f, 0.118f, 0.004f, 0.001f).pop();
        for (int s = -1; s <= 1; s += 2) {
            m.color(0x59626F).push().rx(-14).at(s * 0.47f, 0, 0.012f).box(0.02f, 0.17f, 0.05f, 0.008f).pop();
            m.color(0xB07A30).push().rx(-14).at(s * 0.455f, -0.065f, 0.03f).box(0.02f, 0.008f, 0.008f, 0.002f).pop();
        }
        m.pop();
        place(m, 0, h + 5.2f, 1.04f);
        m.mat(0.6f).color(0x2B313B).push().rx(10).box(0.72f, 0.085f, 0.045f, 0.016f).pop();
        m.color(0x0A0C10).push().rx(10).at(0, 0, 0.0245f).box(0.67f, 0.055f, 0.004f, 0.001f).pop();
        m.pop();
        return m;
    }

    private float[] p(double t, float[] r) {
        float[] o = outline(t, r[0]);
        return at(M4.clamp(o[0], -88, 88), M4.clamp(o[1], -80, 80), r[1]);
    }

    /** Facette tournée vers les yeux (l'origine). */
    private static void inward(Mesh m, float[] a, float[] b, float[] c, float[] d) {
        float ax = b[0] - a[0], ay = b[1] - a[1], az = b[2] - a[2], bx = d[0] - a[0], by = d[1] - a[1], bz = d[2] - a[2];
        float nx = ay * bz - az * by, ny = az * bx - ax * bz, nz = ax * by - ay * bx;
        if (nx * a[0] + ny * a[1] + nz * a[2] > 0) m.face(d[0], d[1], d[2], c[0], c[1], c[2], b[0], b[1], b[2], a[0], a[1], a[2]);
        else m.face(a[0], a[1], a[2], b[0], b[1], b[2], c[0], c[1], c[2], d[0], d[1], d[2]);
    }

    /** Repère local en (az, el, r), +z vers les yeux ; à refermer par pop(). */
    private static void place(Mesh m, float az, float el, float r) {
        float[] q = at(az, el, r);
        m.push().at(q[0], q[1], q[2]).ry(-az).rx(el);
    }
}
