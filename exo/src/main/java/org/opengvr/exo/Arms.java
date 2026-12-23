package org.opengvr.exo;

/** Armes de la combinaison et gantelets, vus à la première personne. L'avant est vers -z. */
final class Arms {
    static final int SUIT1 = 0x3C4350, SUIT2 = 0x7C8798, SUIT3 = 0xC9D0DA, EDGE = 0xE08A30;

    private Arms() {
    }

    private static Mesh tube(Mesh m, float x, float y, float z, float r0, float r1, float len, int seg) {
        return m.push().at(x, y, z).rx(-90).cyl(r0, r1, len, seg).pop();
    }

    /**
     * Avant-bras de l'armure et arme w. Os : 0 fixe, 1 pièce qui recule, 2 pièce qui tourne (axe z),
     * 3 chargeur. La bouche du canon est à (0, 0.02, muzzleZ).
     */
    static Rig gun(int w) {
        Rig g = new Rig();
        Mesh m = g.mesh;
        int c = Weapons.ALL[w].color;
        g.bone(-1, 0, 0, 0);
        // Avant-bras blindé
        m.mat(0.65f).color(SUIT1);
        m.push().at(0, -0.055f, 0.2f).rx(90);
        Android.loft(m, 22, -0.2f, 0, 0, 0, -0.195f, 0.058f, 0.05f, 0, 0f, 0.07f, 0.06f, 0, 0.17f, 0.052f, 0.046f, 0, 0.18f, 0, 0, 0);
        m.pop();
        m.color(SUIT3).push().at(0, 0.004f, 0.2f).rx(-90).plate(0.022f, 0.008f, -0.045f, -0.15f, 0.045f, -0.15f, 0.055f, 0.05f, 0.03f, 0.14f, -0.03f, 0.14f, -0.055f, 0.05f).pop();
        for (int s = -1; s <= 1; s += 2) {
            m.color(SUIT2).push().at(s * 0.064f, -0.05f, 0.2f).ry(s * 90).plate(0.016f, 0.005f, -0.14f, -0.03f, 0.12f, -0.026f, 0.1f, 0.03f, -0.12f, 0.034f).pop();
            m.glow(c, 1.1f).push().at(s * 0.074f, -0.045f, 0.2f).box(0.004f, 0.006f, 0.17f, 0.001f).pop();
            m.color(0x1C2028).cable(s * 0.035f, -0.095f, 0.3f, s * 0.06f, -0.13f, 0.15f, s * 0.03f, -0.07f, 0.02f, 0.007f, 7);
        }
        m.color(EDGE).push().at(0, 0.017f, 0.11f).box(0.03f, 0.004f, 0.05f, 0.001f).pop();
        for (int i = 0; i < 4; i++) m.color(0x1C2028).push().at(0, 0.0165f, 0.19f + i * 0.022f).box(0.05f, 0.004f, 0.009f, 0.001f).pop();
        // Gant : paume et doigts repliés sur la poignée
        m.mat(0.5f).color(0x23272F).push().at(0, -0.045f, -0.025f).box(0.07f, 0.07f, 0.075f, 0.02f).pop();
        for (int i = 0; i < 4; i++) {
            m.color(SUIT2).push().at(0.024f, -0.036f - i * 0.017f, -0.068f).rz(6).box(0.036f, 0.014f, 0.03f, 0.005f).pop();
            m.color(0x23272F).push().at(-0.004f, -0.036f - i * 0.017f, -0.08f).box(0.03f, 0.013f, 0.018f, 0.005f).pop();
        }
        m.color(SUIT2).push().at(-0.036f, -0.02f, -0.05f).rx(-20).ry(12).box(0.016f, 0.018f, 0.06f, 0.006f).pop();
        m.color(0x1C2028).push().at(0, -0.06f, -0.052f).rx(-12).box(0.03f, 0.095f, 0.036f, 0.009f).pop();   // poignée
        float mz = -0.42f;
        m.mat(0.75f);
        switch (w) {
            case Weapons.DUO:
                m.color(0x2B303A).push().at(0, 0.018f, -0.11f).box(0.052f, 0.05f, 0.2f, 0.012f).pop();
                m.color(SUIT3).push().at(0, 0.036f, -0.12f).box(0.04f, 0.026f, 0.19f, 0.009f).pop();
                m.color(0x1C2028).push().at(0, 0.053f, -0.03f).box(0.012f, 0.01f, 0.016f, 0.002f).pop();
                m.glow(c, 2f).push().at(0, 0.054f, -0.205f).box(0.005f, 0.009f, 0.008f, 0.001f).pop();
                g.bone(0, 0, 0.02f, 0);
                for (int s = -1; s <= 1; s += 2) {
                    tube(m.color(0x20242C), s * 0.0135f, 0, -0.255f, 0.0115f, 0.0115f, 0.16f, 16);
                    tube(m.color(Models.BRASS), s * 0.0135f, 0, -0.335f, 0.0135f, 0.0135f, 0.02f, 16);
                    for (int i = 0; i < 3; i++) m.glow(c, 1.4f).push().at(s * 0.0135f, 0, -0.23f - i * 0.03f).rx(90).torus(0.0122f, 0.0018f, 16, 6).pop();
                }
                m.color(SUIT2).push().at(0, 0.002f, -0.225f).box(0.05f, 0.012f, 0.06f, 0.004f).pop();
                g.bone(0, 0, 0, 0);
                g.bone(0, 0, -0.07f, -0.05f);
                m.color(SUIT2).push().at(0, -0.048f, -0.002f).rx(-12).box(0.034f, 0.014f, 0.042f, 0.004f).pop();
                mz = -0.35f;
                break;
            case Weapons.BURST:
                m.color(0x2B303A).push().at(0, 0.018f, -0.14f).box(0.058f, 0.064f, 0.27f, 0.013f).pop();
                m.color(SUIT3).push().at(0, 0.056f, -0.13f).wedge(0.05f, 0.24f, 0.032f, 0.18f, 0.024f, 0, 0.01f).pop();
                for (int s = -1; s <= 1; s += 2) {
                    m.color(SUIT2).push().at(s * 0.031f, 0.02f, -0.2f).ry(s * 90).plate(0.008f, 0.003f, -0.07f, -0.018f, 0.07f, -0.014f, 0.06f, 0.018f, -0.06f, 0.02f).pop();
                    for (int i = 0; i < 5; i++) m.color(0x14171C).push().at(s * 0.036f, 0.02f, -0.155f - i * 0.022f).rx(20).box(0.003f, 0.022f, 0.008f, 0.001f).pop();
                }
                m.glow(c, 1.6f).push().at(0, 0.07f, -0.14f).box(0.006f, 0.003f, 0.13f, 0.001f).pop();
                m.color(0x1C2028).push().at(0, 0.082f, -0.06f).box(0.028f, 0.022f, 0.045f, 0.006f).pop();
                m.glow(c, 2f).push().at(0, 0.082f, -0.0355f).box(0.014f, 0.012f, 0.002f, 0.0005f).pop();
                g.bone(0, 0, 0.018f, 0);
                tube(m.color(0x20242C), 0, 0, -0.35f, 0.013f, 0.013f, 0.17f, 18);
                tube(m.color(0x3A404C), 0, 0, -0.31f, 0.021f, 0.021f, 0.09f, 18);
                for (int i = 0; i < 6; i++) m.color(0x14171C).push().at(0, 0, -0.31f).rz(i * 60).at(0, 0.0205f, 0).box(0.006f, 0.004f, 0.06f, 0.001f).pop();
                tube(m.color(Models.BRASS), 0, 0, -0.44f, 0.018f, 0.016f, 0.035f, 16);
                g.bone(0, 0, 0, 0);
                g.bone(0, 0, -0.02f, -0.15f);
                m.color(SUIT2).push().at(0, -0.045f, 0).rx(10).box(0.032f, 0.095f, 0.05f, 0.008f).pop();
                m.glow(c, 1.5f).push().at(0.0165f, -0.045f, 0).rx(10).box(0.002f, 0.065f, 0.01f, 0.0005f).pop();
                mz = -0.46f;
                break;
            case Weapons.THUNDER:
                m.color(0x33291F).push().at(0, 0.014f, -0.12f).box(0.075f, 0.072f, 0.22f, 0.016f).pop();
                m.color(SUIT3).push().at(0, 0.052f, -0.11f).wedge(0.07f, 0.2f, 0.045f, 0.15f, 0.024f, 0, 0).pop();
                for (int s = -1; s <= 1; s += 2) {
                    tube(m.color(0x20242C), s * 0.02f, 0.026f, -0.31f, 0.02f, 0.02f, 0.2f, 20);
                    tube(m.color(0x0C0E12), s * 0.02f, 0.026f, -0.409f, 0.015f, 0.015f, 0.006f, 20);
                    tube(m.color(Models.BRASS), s * 0.02f, 0.026f, -0.4f, 0.0235f, 0.0235f, 0.018f, 20);
                }
                m.glow(c, 1.5f).push().at(0, 0.049f, -0.31f).box(0.008f, 0.004f, 0.17f, 0.001f).pop();
                g.bone(0, 0, -0.012f, 0);
                m.color(SUIT1).push().at(0, 0, -0.28f).box(0.062f, 0.036f, 0.11f, 0.012f).pop();
                for (int i = 0; i < 5; i++) m.color(0x14171C).push().at(0, -0.017f, -0.24f - i * 0.02f).box(0.05f, 0.006f, 0.009f, 0.001f).pop();
                g.bone(0, 0, 0, 0);
                g.bone(0, 0.046f, 0.02f, -0.12f);
                for (int i = 0; i < 4; i++) tube(m.color(0xB0402A), 0, 0, 0.045f - i * 0.03f, 0.009f, 0.009f, 0.022f, 10);
                mz = -0.42f;
                break;
            case Weapons.NEEDLE:
                m.color(0x2B2838).push().at(0, 0.014f, -0.11f).box(0.054f, 0.06f, 0.2f, 0.013f).pop();
                m.color(SUIT3).push().at(0, 0.045f, -0.06f).box(0.042f, 0.018f, 0.12f, 0.006f).pop();
                tube(m.color(0x1C2028), 0, 0.083f, -0.09f, 0.017f, 0.02f, 0.13f, 20);
                tube(m.glow(c, 1.6f), 0, 0.083f, -0.0235f, 0.013f, 0.013f, 0.003f, 20);
                for (int s = -1; s <= 1; s += 2) {
                    m.color(0x3A3650).push().at(s * 0.017f, 0.02f, -0.41f).box(0.011f, 0.036f, 0.46f, 0.003f).pop();
                    m.color(SUIT2).push().at(s * 0.024f, 0.02f, -0.41f).box(0.004f, 0.02f, 0.42f, 0.001f).pop();
                }
                m.glow(c, 1.4f).push().at(0, 0.02f, -0.41f).box(0.005f, 0.005f, 0.45f, 0.001f).pop();
                g.bone(0, 0, 0.02f, 0);
                for (int i = 0; i < 5; i++) m.color(Models.BRASS).push().at(0, 0, -0.25f - i * 0.085f).rx(90).torus(0.03f, 0.0045f, 24, 8).pop();
                g.bone(0, 0, 0.02f, 0);
                g.bone(0, 0, -0.02f, -0.13f);
                m.glow(c, 1.2f).push().at(0, -0.02f, 0).rx(90).cyl(0.014f, 0.014f, 0.075f, 14).pop();
                m.color(SUIT2).push().at(0, -0.02f, 0.03f).rx(90).cyl(0.017f, 0.017f, 0.016f, 14).pop();
                mz = -0.65f;
                break;
            case Weapons.COMET:
                m.color(0x26332C).push().at(0, 0.02f, -0.1f).box(0.08f, 0.08f, 0.16f, 0.018f).pop();
                m.color(SUIT3).push().at(0, 0.066f, -0.09f).wedge(0.07f, 0.14f, 0.045f, 0.1f, 0.02f, 0, 0).pop();
                tube(m.color(0x20242C), 0, 0.022f, -0.32f, 0.036f, 0.034f, 0.18f, 26);
                tube(m.color(Models.BRASS), 0, 0.022f, -0.405f, 0.043f, 0.04f, 0.028f, 26);
                tube(m.color(0x0C0E12), 0, 0.022f, -0.42f, 0.029f, 0.029f, 0.004f, 26);
                for (int i = 0; i < 3; i++) m.glow(c, 1.3f).push().at(0, 0.022f, -0.27f - i * 0.04f).rx(90).torus(0.0365f, 0.0026f, 28, 6).pop();
                g.bone(0, 0, 0, 0);
                g.bone(0, 0, 0.022f, -0.195f);
                tube(m.color(SUIT2), 0, 0, 0, 0.056f, 0.056f, 0.062f, 28);
                for (int i = 0; i < 5; i++) {
                    double a = i * Math.PI * 2 / 5;
                    tube(m.glow(c, 1.7f), (float) Math.cos(a) * 0.037f, (float) Math.sin(a) * 0.037f, 0.002f, 0.0125f, 0.0125f, 0.066f, 14);
                }
                g.bone(0, 0, 0, 0);
                mz = -0.43f;
                break;
            default:
                m.color(0x262B3C).push().at(0, 0.02f, -0.1f).box(0.066f, 0.07f, 0.18f, 0.02f).pop();
                m.color(SUIT3).push().at(0, 0.058f, -0.09f).box(0.05f, 0.016f, 0.14f, 0.006f).pop();
                g.bone(0, 0, 0, 0);
                g.bone(0, 0, 0.02f, -0.27f);
                for (int i = 0; i < 3; i++) {
                    m.push().rz(i * 120);
                    m.color(0x3A4260).rod(0, 0.03f, 0.09f, 0, 0.044f, -0.06f, 0.008f, 0.006f, 10);
                    m.color(Models.BRASS).rod(0, 0.044f, -0.06f, 0, 0.018f, -0.14f, 0.006f, 0.0025f, 10);
                    m.glow(c, 2f).push().at(0, 0.044f, -0.06f).sphere(0.009f, 12, 8).pop();
                    m.pop();
                }
                g.bone(0, 0, 0, 0);
                m.color(Models.BRASS);
                for (int i = 0; i < 5; i++) m.push().at(0, 0.02f, -0.2f - i * 0.024f).rx(90).torus(0.019f - i * 0.0012f, 0.0045f, 22, 8).pop();
                m.glow(c, 2.2f).push().at(0, 0.02f, -0.34f).sphere(0.013f, 16, 12).pop();
                mz = -0.42f;
        }
        g.muzzle = new float[]{0, 0.02f, mz};
        g.name = Weapons.ALL[w].name;
        return g;
    }

    /** Gantelet gauche ouvert (champ magnétique). Os : 0 avant-bras, 1-5 doigts. */
    static Rig gauntlet() {
        Rig g = new Rig();
        Mesh m = g.mesh;
        g.bone(-1, 0, 0, 0);
        m.mat(0.65f).color(SUIT1).push().at(0, 0, 0.2f).rx(90);
        Android.loft(m, 22, -0.18f, 0, 0, 0, -0.175f, 0.05f, 0.045f, 0, 0f, 0.066f, 0.056f, 0, 0.17f, 0.05f, 0.044f, 0, 0.18f, 0, 0, 0);
        m.pop();
        m.color(SUIT3).push().at(0, 0.055f, 0.2f).rx(-90).plate(0.022f, 0.008f, -0.045f, -0.13f, 0.045f, -0.13f, 0.055f, 0.05f, 0.03f, 0.12f, -0.03f, 0.12f, -0.055f, 0.05f).pop();
        m.color(0x23272F).push().at(0, 0, -0.03f).box(0.085f, 0.034f, 0.09f, 0.014f).pop();
        m.color(SUIT2).push().at(0, 0.019f, -0.03f).box(0.07f, 0.01f, 0.07f, 0.004f).pop();
        m.color(Models.BRASS).push().at(0, -0.019f, -0.03f).torus(0.024f, 0.004f, 24, 8).pop();
        m.glow(0x60D8FF, 2.4f).push().at(0, -0.019f, -0.03f).cyl(0.017f, 0.017f, 0.006f, 20).pop();
        for (int f = 0; f < 5; f++) {
            boolean th = f == 4;
            g.bone(0, th ? 0.042f : -0.031f + f * 0.0205f, 0, th ? -0.02f : -0.075f);
            m.push();
            if (th) m.ry(-55);
            m.color(SUIT2).push().at(0, 0, -0.02f).box(0.0155f, 0.0165f, 0.042f, 0.005f).pop();
            m.color(0x23272F).push().at(0, -0.004f, -0.057f).rx(14).box(0.0135f, 0.0145f, 0.036f, 0.005f).pop();
            m.glow(0x60D8FF, 1.2f).push().at(0, 0.0088f, -0.02f).box(0.004f, 0.0015f, 0.024f, 0.0005f).pop();
            m.pop();
        }
        return g;
    }

    /** Balise à protéger : pied, corps, antenne. */
    static Rig beacon() {
        Rig g = new Rig();
        Mesh m = g.mesh;
        g.bone(-1, 0, 0, 0);
        m.mat(0.7f).color(SUIT1).push().at(0, 0.05f, 0).cyl(0.3f, 0.24f, 0.1f, 28).pop();
        for (int i = 0; i < 3; i++) m.color(SUIT2).push().ry(i * 120).at(0, 0.14f, 0.2f).rx(24).box(0.07f, 0.26f, 0.03f, 0.01f).pop();
        m.color(SUIT3).push().at(0, 0.55f, 0).cyl(0.15f, 0.12f, 0.7f, 26).pop();
        for (int i = 0; i < 4; i++) m.glow(0x50E0FF, 1.6f).push().at(0, 0.32f + i * 0.15f, 0).torus(0.146f - i * 0.006f, 0.007f, 32, 6).pop();
        m.color(SUIT1).push().at(0, 0.95f, 0).cyl(0.1f, 0.13f, 0.1f, 24).pop();
        g.bone(0, 0, 1.1f, 0);
        m.color(SUIT2).push().rx(24).torus(0.17f, 0.012f, 36, 8).pop();
        m.color(Models.BRASS).push().rx(-24).torus(0.13f, 0.009f, 36, 8).pop();
        m.glow(0x50E0FF, 2.6f).sphere(0.06f, 20, 14);
        return g;
    }
}
