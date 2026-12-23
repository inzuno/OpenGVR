package org.opengvr.exo;

/** Tous les modèles du jeu, construits pièce par pièce (voir Mesh). L'avant d'un modèle est vers +z. */
final class Models {
    // Palette du Chœur : coque de céramique claire, mécanique graphite, lumière selon le rôle
    static final int SHELL = 0xD9DCE2, SHELL2 = 0xAEB6C4, DARK = 0x23262E, STEEL = 0x6C7482, BRASS = 0xB08A4A;
    static final int AMBER = 0xFFA020, MAGENTA = 0xFF2E88, CYAN = 0x30E0FF, RED = 0xFF3018, VIOLET = 0xA050FF, GREEN = 0x40FF90;

    private Models() {
    }

    // --- Bipèdes ---

    /** style : 0 éclaireur, 1 bastion (lourd à bouclier), 2 lancier (tireur d'élite), 3 archonte (chef). */
    static Rig biped(int style) {
        Rig g = new Rig();
        Mesh m = g.mesh;
        int light = style == 0 ? AMBER : style == 1 ? RED : style == 2 ? VIOLET : MAGENTA;
        int shell = style == 1 ? 0x8E949F : style == 3 ? 0x2E2A38 : SHELL, shell2 = style == 1 ? 0x5F6672 : style == 3 ? 0x57496E : SHELL2;
        float w = style == 1 ? 1.45f : style == 2 ? 0.86f : 1f;       // carrure
        float leg = style == 2 ? 1.12f : style == 1 ? 0.95f : 1f;
        g.name = new String[]{"Éclaireur", "Bastion", "Lancier", "Archonte"}[style];

        // 0 : bassin
        int pelvis = g.bone(-1, 0, 0, 0);
        m.mat(0.7f).color(DARK).box(0.26f * w, 0.14f, 0.18f * w, 0.03f);
        m.color(shell).push().at(0, 0.0f, 0.095f * w).plate(0.03f, 0.008f, -0.07f, -0.1f, 0.07f, -0.1f, 0.11f * w, 0.06f, -0.11f * w, 0.06f).pop();
        for (int s = -1; s <= 1; s += 2) {
            m.color(STEEL).push().at(s * 0.15f * w, -0.03f, 0).rz(90).cyl(0.06f * w, 0.06f * w, 0.07f, 14).pop();
            m.color(shell2).push().at(s * 0.17f * w, 0.0f, -0.01f).ry(s * 90).plate(0.025f, 0.006f, -0.08f, -0.09f, 0.08f, -0.09f, 0.06f, 0.07f, -0.06f, 0.07f).pop();
        }
        // 1 : torse
        int torso = g.bone(pelvis, 0, 0.1f, 0);
        m.color(DARK).push().at(0, 0.05f, 0).cyl(0.085f * w, 0.07f * w, 0.14f, 12).pop();
        for (int i = 0; i < 3; i++) m.color(STEEL).push().at(0, 0.01f + i * 0.045f, 0).torus(0.085f * w, 0.012f, 16, 6).pop();
        m.color(DARK).push().at(0, 0.27f, -0.01f).box(0.32f * w, 0.28f, 0.22f * w, 0.05f).pop();
        // Plastron en deux coques avec cœur lumineux
        for (int s = -1; s <= 1; s += 2) {
            m.color(shell).mat(0.55f).push().at(s * 0.092f * w, 0.29f, 0.115f * w).ry(s * 18).rx(-8)
                    .plate(0.05f, 0.014f, -0.075f * w, -0.09f, 0.045f * w, -0.13f, 0.085f * w, 0.05f, 0.055f * w, 0.14f, -0.07f * w, 0.12f).pop();
            m.color(shell2).push().at(s * 0.17f * w, 0.22f, 0.02f).ry(s * 80).plate(0.03f, 0.008f, -0.08f, -0.08f, 0.08f, -0.05f, 0.07f, 0.1f, -0.07f, 0.09f).pop();
            m.color(shell).push().at(s * 0.12f * w, 0.4f, -0.02f).rz(-s * 20).box(0.15f * w, 0.05f, 0.2f * w, 0.018f).pop();
        }
        m.mat(0.7f).color(DARK).push().at(0, 0.27f, 0.12f * w).rx(90).cyl(0.052f, 0.045f, 0.05f, 18).pop();
        m.glow(light, 1.6f).push().at(0, 0.27f, 0.145f * w).rx(90).cyl(0.034f, 0.03f, 0.02f, 18).pop();
        // Dorsale : unité d'énergie, ailettes, câbles
        m.color(STEEL).push().at(0, 0.28f, -0.15f * w).box(0.2f * w, 0.24f, 0.09f, 0.02f).ry(180).at(0, 0, 0.045f).greeble(0.17f * w, 0.2f, 0.03f, 9, 5 + style).pop();
        for (int s = -1; s <= 1; s += 2) {
            m.glow(light, 1.1f).push().at(s * 0.075f * w, 0.28f, -0.2f * w).box(0.014f, 0.17f, 0.012f, 0.003f).pop();
            m.color(DARK).cable(s * 0.08f, 0.38f, -0.14f, s * 0.14f, 0.47f, -0.12f, s * 0.05f, 0.45f, -0.03f, 0.011f, 5);
        }
        // 2 : tête
        int head = g.bone(torso, 0, 0.45f, 0.01f);
        m.mat(0.7f).color(STEEL).push().at(0, 0.02f, 0).cyl(0.045f, 0.035f, 0.08f, 12).pop();
        if (style == 1) {
            m.color(shell).push().at(0, 0.1f, 0.02f).box(0.2f, 0.13f, 0.2f, 0.035f).pop();
            m.glow(light, 2f).push().at(0, 0.1f, 0.122f).box(0.13f, 0.018f, 0.01f, 0.003f).pop();
            m.color(shell2).push().at(0, 0.18f, -0.01f).wedge(0.18f, 0.18f, 0.08f, 0.12f, 0.05f, 0, 0).pop();
        } else if (style == 2) {
            m.color(shell).push().at(0, 0.12f, 0).sc(0.75f, 1.2f, 1.1f).sphere(0.095f, 18, 12).pop();
            m.color(DARK).push().at(0, 0.125f, 0.085f).rx(90).cyl(0.045f, 0.052f, 0.07f, 18).pop();
            m.glow(light, 2.4f).push().at(0, 0.125f, 0.121f).rx(90).cyl(0.03f, 0.03f, 0.012f, 18).pop();
            m.color(STEEL).rod(0.07f, 0.17f, -0.02f, 0.09f, 0.36f, -0.08f, 0.006f, 0.003f, 6);
        } else {
            m.color(shell).push().at(0, 0.11f, 0).sc(0.86f, 1.08f, 1f).sphere(0.105f, 20, 14).pop();
            m.color(DARK).push().at(0, 0.1f, 0.045f).sc(0.9f, 0.62f, 0.8f).sphere(0.098f, 18, 12).pop();
            m.glow(light, 2.2f).push().at(0, 0.115f, 0.116f).box(0.1f, 0.02f, 0.02f, 0.006f).pop();
            for (int s = -1; s <= 1; s += 2) {
                m.color(shell2).push().at(s * 0.092f, 0.11f, -0.01f).rz(90).cyl(0.04f, 0.034f, 0.025f, 14).pop();
                if (style == 3) m.color(BRASS).push().at(s * 0.06f, 0.2f, -0.03f).rz(-s * 24).rx(-20).wedge(0.03f, 0.05f, 0.006f, 0.01f, 0.18f, 0, 0).pop();
            }
        }
        // Bras
        int[] fore = new int[2];
        for (int k = 0; k < 2; k++) {
            int s = k == 0 ? -1 : 1;          // k = 0 : bras gauche du modèle vu de face (x négatif)
            int up = g.bone(torso, s * 0.215f * w, 0.37f, 0);
            m.mat(0.7f).color(STEEL).sphere(0.055f * w, 14, 10);
            m.mat(0.55f).color(shell).push().at(s * 0.025f, 0.03f, 0).rz(-s * 25).sc(1, 0.75f, 1.1f).dome(0.095f * w, 95, 16, 6).pop();
            m.mat(0.7f).color(DARK).push().at(0, -0.13f, 0).cyl(0.034f * w, 0.04f * w, 0.2f, 12).pop();
            m.color(shell2).push().at(s * 0.03f, -0.13f, 0).ry(s * 90).plate(0.022f, 0.006f, -0.04f, -0.08f, 0.04f, -0.08f, 0.05f, 0.06f, -0.05f, 0.06f).pop();
            int fo = g.bone(up, 0, -0.26f, 0);
            fore[k] = fo;
            m.color(STEEL).push().rz(90).cyl(0.042f * w, 0.042f * w, 0.075f, 14).pop();
            boolean gun = k == 1;
            if (gun && style != 1) {
                float L = style == 2 ? 0.75f : 0.42f;
                // Avant-bras canon (pointe vers -y au repos)
                m.color(shell).push().at(0, -0.12f, 0).box(0.095f * w, 0.2f, 0.11f * w, 0.02f).pop();
                m.color(DARK).push().at(0, -0.12f - L / 2, 0).cyl(0.026f, 0.034f, L, 14).pop();
                m.color(STEEL).push().at(0, -0.2f - L * 0.55f, 0).cyl(0.038f, 0.038f, L * 0.2f, 14).pop();
                for (int i = 0; i < 4; i++) m.glow(light, 1.2f).push().at(0, -0.24f - i * L * 0.12f, 0).torus(0.036f, 0.0055f, 16, 6).pop();
                m.color(BRASS).push().at(0, -0.12f - L + 0.02f, 0).cyl(0.036f, 0.036f, 0.04f, 14).pop();
                m.color(DARK).cable(0.03f, -0.05f, -0.05f, 0.07f, -0.2f, -0.09f, 0.02f, -0.3f, -0.02f, 0.009f, 6);
                g.gunBone = fo;
                g.muzzle = new float[]{0, -0.14f - L, 0};
            } else {
                m.color(shell).push().at(0, -0.12f, 0).cyl(0.036f * w, 0.05f * w, 0.19f, 12).pop();
                m.color(DARK).push().at(0, -0.24f, 0).box(0.06f * w, 0.06f, 0.075f * w, 0.015f).pop();
                for (int f = -1; f <= 1; f++) {
                    m.color(STEEL).push().at(0, -0.29f, f * 0.027f * w).rx(f * 6).box(0.018f, 0.075f, 0.018f, 0.004f).pop();
                    m.color(shell2).push().at(0, -0.345f, f * 0.03f * w).rx(f * 6).wedge(0.004f, 0.006f, 0.018f, 0.018f, 0.05f, 0, 0).pop();
                }
                if (style == 1 && gun) {      // Bastion : canon court rotatif
                    for (int i = 0; i < 6; i++) {
                        double a = Math.PI * i / 3;
                        m.color(DARK).push().at((float) Math.cos(a) * 0.032f, -0.34f, (float) Math.sin(a) * 0.032f).cyl(0.012f, 0.012f, 0.3f, 8).pop();
                    }
                    m.color(STEEL).push().at(0, -0.26f, 0).cyl(0.06f, 0.06f, 0.09f, 16).pop();
                    m.color(BRASS).push().at(0, -0.46f, 0).cyl(0.052f, 0.052f, 0.03f, 16).pop();
                    g.gunBone = fo;
                    g.muzzle = new float[]{0, -0.5f, 0};
                }
            }
        }
        // Jambes à genou inversé (digitigrades)
        int[] thigh = new int[2];
        for (int k = 0; k < 2; k++) {
            int s = k == 0 ? -1 : 1;
            int th = g.bone(pelvis, s * 0.12f * w, -0.05f, 0);
            thigh[k] = th;
            m.mat(0.7f).color(DARK).push().at(0, -0.17f * leg, 0).cyl(0.045f * w, 0.058f * w, 0.3f * leg, 12).pop();
            m.mat(0.55f).color(shell).push().at(0, -0.16f * leg, 0.045f * w).rx(3).plate(0.04f, 0.012f, -0.045f * w, -0.13f * leg, 0.045f * w, -0.13f * leg, 0.07f * w, 0.1f, 0, 0.14f, -0.07f * w, 0.1f).pop();
            int sh = g.bone(th, 0, -0.36f * leg, 0);
            m.mat(0.7f).color(STEEL).push().rz(90).cyl(0.052f * w, 0.052f * w, 0.09f * w, 16).pop();
            m.glow(light, 0.9f).push().at(s * 0.05f * w, 0, 0).rz(90).cyl(0.02f, 0.02f, 0.012f, 12).pop();
            m.color(DARK).push().at(0, -0.17f * leg, 0).cyl(0.028f * w, 0.042f * w, 0.3f * leg, 12).pop();
            m.color(shell2).push().at(0, -0.15f * leg, 0.04f * w).plate(0.035f, 0.01f, -0.028f * w, -0.15f * leg, 0.028f * w, -0.15f * leg, 0.05f * w, 0.08f, 0, 0.12f, -0.05f * w, 0.08f).pop();
            m.color(BRASS).rod(0, -0.02f, -0.05f * w, 0, -0.26f * leg, -0.03f * w, 0.012f, 0.009f, 8);
            int ft = g.bone(sh, 0, -0.36f * leg, 0);
            m.color(STEEL).push().rz(90).cyl(0.036f * w, 0.036f * w, 0.07f * w, 12).pop();
            m.color(shell).push().at(0, -0.035f, 0.045f).box(0.095f * w, 0.045f, 0.19f, 0.014f).pop();
            for (int t = -1; t <= 1; t += 2) m.color(DARK).push().at(t * 0.03f * w, -0.045f, 0.155f).box(0.03f * w, 0.03f, 0.07f, 0.008f).pop();
            m.color(DARK).push().at(0, -0.04f, -0.07f).box(0.045f * w, 0.035f, 0.07f, 0.01f).pop();
        }
        if (style == 1) {
            // Grand bouclier sur l'avant-bras gauche (pièce blindée détachable)
            int sd = g.bone(fore[0], -0.02f, -0.2f, 0.05f);
            m.mat(0.6f).color(0x4A505C).push().rx(90).at(0, 0, 0.05f)
                    .plate(0.05f, 0.016f, -0.34f, -0.5f, 0.34f, -0.5f, 0.42f, 0.1f, 0.27f, 0.55f, -0.27f, 0.55f, -0.42f, 0.1f);
            m.color(shell).at(0, 0, 0.03f).plate(0.02f, 0.008f, -0.23f, -0.38f, 0.23f, -0.38f, 0.3f, 0.08f, 0.19f, 0.42f, -0.19f, 0.42f, -0.3f, 0.08f);
            m.glow(light, 1.5f).push().at(0, 0.1f, 0.012f).box(0.34f, 0.02f, 0.01f, 0.003f).pop();
            m.glow(light, 1.5f).push().at(0, -0.12f, 0.012f).box(0.02f, 0.3f, 0.01f, 0.003f).pop();
            for (int i = -1; i <= 1; i += 2) m.color(STEEL).push().at(i * 0.28f, -0.3f, 0).rx(90).cyl(0.025f, 0.025f, 0.04f, 10).pop();
            m.pop();
            int ps = g.part("bouclier", sd, 0.9f, 0.12f, true);
            for (int i = -2; i <= 2; i++) for (int j = -1; j <= 1; j++) g.hit(sd, ps, j * 0.24f, -0.09f, -i * 0.21f, 0.18f);
        }
        if (style == 3) {
            // Archonte : deux lames d'énergie dans le dos, halo
            int halo = g.bone(torso, 0, 0.42f, -0.2f);
            m.mat(0.8f).color(BRASS).push().rx(90).torus(0.42f, 0.018f, 40, 8).pop();
            for (int i = 0; i < 12; i++) {
                m.glow(light, i % 3 == 0 ? 2f : 0.9f).push().rz(i * 30).at(0, 0.42f, 0).box(0.02f, i % 3 == 0 ? 0.16f : 0.07f, 0.014f, 0.004f).pop();
            }
        }

        g.rest = 0.72f * leg + 0.1f;
        g.height = 1.75f;
        int pHead = g.part("tête", head, style == 1 ? 0.35f : 0.28f, 2.6f, true);
        int pCore = g.part("cœur", torso, 9f, 1.9f, false);
        int pBody = g.part("torse", torso, 9f, 1f, false);
        int pArmL = g.part("bras gauche", torso + 2, 0.32f, 0.8f, true);
        int pArmR = g.part(style == 1 ? "canon" : "bras armé", torso + 4, 0.34f, 0.9f, true);
        int pLegL = g.part("jambe gauche", thigh[0], 0.42f, 0.8f, true);
        int pLegR = g.part("jambe droite", thigh[1], 0.42f, 0.8f, true);
        g.hit(head, pHead, 0, 0.11f, 0.01f, 0.125f);
        g.hit(torso, pCore, 0, 0.27f, 0.11f * w, 0.065f);
        g.hit(torso, pBody, 0, 0.3f, 0, 0.175f * w);
        g.hit(torso, pBody, 0, 0.1f, 0, 0.12f * w);
        g.hit(pelvis, pBody, 0, -0.01f, 0, 0.15f * w);
        for (int k = 0; k < 2; k++) {
            int up = torso + 2 + k * 2, pa = k == 0 ? pArmL : pArmR;
            g.hit(up, pa, 0, -0.02f, 0, 0.09f * w);
            g.hit(up, pa, 0, -0.16f, 0, 0.065f * w);
            g.hit(up + 1, pa, 0, -0.08f, 0, 0.07f * w);
            g.hit(up + 1, pa, 0, -0.24f, 0, 0.065f * w);
            int th = thigh[k], pl = k == 0 ? pLegL : pLegR;
            g.hit(th, pl, 0, -0.1f, 0, 0.085f * w);
            g.hit(th, pl, 0, -0.26f, 0, 0.075f * w);
            g.hit(th + 1, pl, 0, -0.08f, 0, 0.07f * w);
            g.hit(th + 1, pl, 0, -0.25f, 0, 0.06f * w);
            g.hit(th + 2, pl, 0, -0.03f, 0.04f, 0.08f * w);
        }
        g.radius = 0.9f;
        return g;
    }

    // --- Quadrupède ---

    static Rig hound() {
        Rig g = new Rig();
        g.name = "Traqueur";
        Mesh m = g.mesh;
        int body = g.bone(-1, 0, 0, 0);
        m.mat(0.7f).color(DARK).push().sc(0.8f, 0.75f, 1.5f).sphere(0.2f, 18, 12).pop();
        // Coques dorsales en écailles
        for (int i = 0; i < 5; i++) {
            float z = 0.24f - i * 0.125f, s = 1f - Math.abs(i - 1.3f) * 0.13f;
            m.mat(0.55f).color(i % 2 == 0 ? SHELL : SHELL2).push().at(0, 0.055f, z).rx(-16).sc(s, s, 0.7f).dome(0.205f, 78, 18, 6).pop();
            m.glow(MAGENTA, 1.3f).push().at(0, 0.2f * s + 0.025f, z - 0.045f).wedge(0.012f, 0.06f, 0.004f, 0.012f, 0.09f, 0, -0.02f).pop();
        }
        for (int s = -1; s <= 1; s += 2) {
            m.mat(0.7f).color(STEEL).push().at(s * 0.14f, -0.02f, 0.2f).rz(90).cyl(0.075f, 0.075f, 0.06f, 16).pop();
            m.color(STEEL).push().at(s * 0.13f, -0.02f, -0.22f).rz(90).cyl(0.075f, 0.075f, 0.06f, 16).pop();
            m.color(DARK).cable(s * 0.1f, -0.08f, 0.25f, s * 0.16f, -0.17f, 0, s * 0.1f, -0.08f, -0.25f, 0.013f, 7);
        }
        int neck = g.bone(body, 0, 0.05f, 0.27f);
        m.color(DARK).rod(0, 0, 0, 0, 0.09f, 0.16f, 0.075f, 0.058f, 12);
        for (int i = 0; i < 3; i++) m.color(STEEL).push().at(0, 0.02f + i * 0.028f, 0.035f + i * 0.05f).rx(60).torus(0.076f - i * 0.006f, 0.011f, 16, 6).pop();
        int head = g.bone(neck, 0, 0.1f, 0.17f);
        m.mat(0.55f).color(SHELL).push().at(0, 0.03f, 0.08f).rx(8).wedge(0.17f, 0.2f, 0.1f, 0.15f, 0.085f, 0, -0.02f).pop();
        m.color(SHELL2).push().at(0, 0.02f, 0.21f).rx(80).wedge(0.12f, 0.07f, 0.05f, 0.035f, 0.12f, 0, 0).pop();
        m.mat(0.7f).color(DARK).push().at(0, 0, 0.06f).box(0.15f, 0.06f, 0.18f, 0.02f).pop();
        for (int s = -1; s <= 1; s += 2) {
            m.glow(MAGENTA, 2.6f).push().at(s * 0.062f, 0.035f, 0.165f).ry(s * 30).rz(-s * 25).box(0.05f, 0.016f, 0.012f, 0.004f).pop();
            m.color(SHELL).push().at(s * 0.07f, 0.09f, 0).rz(-s * 25).rx(-35).wedge(0.03f, 0.05f, 0.008f, 0.01f, 0.13f, 0, 0).pop();
        }
        for (int i = 0; i < 4; i++) for (int s = -1; s <= 1; s += 2)
            m.color(0xE8E2D0).push().at(s * (0.02f + i * 0.012f), -0.012f, 0.255f - i * 0.03f).rx(180).wedge(0.01f, 0.012f, 0.002f, 0.002f, 0.035f, 0, 0).pop();
        int jaw = g.bone(head, 0, -0.02f, 0.03f);
        m.color(STEEL).push().at(0, -0.015f, 0.11f).rx(3).wedge(0.1f, 0.2f, 0.085f, 0.18f, 0.028f, 0, 0).pop();
        for (int i = 0; i < 4; i++) for (int s = -1; s <= 1; s += 2)
            m.color(0xE8E2D0).push().at(s * (0.022f + i * 0.007f), 0.012f, 0.19f - i * 0.03f).wedge(0.01f, 0.012f, 0.002f, 0.002f, 0.03f, 0, 0).pop();
        int tail = g.bone(body, 0, 0.06f, -0.3f);
        for (int i = 0; i < 6; i++) {
            float k = 1 - i * 0.13f;
            m.color(i % 2 == 0 ? DARK : STEEL).push().at(0, 0.02f + i * 0.02f, -0.05f - i * 0.075f).rx(-75).cyl(0.035f * k, 0.028f * k, 0.085f, 10).pop();
        }
        m.glow(MAGENTA, 1.8f).push().at(0, 0.16f, -0.53f).rx(-70).wedge(0.012f, 0.05f, 0.002f, 0.004f, 0.17f, 0, 0).pop();
        int[] legs = new int[4];
        for (int k = 0; k < 4; k++) {
            int s = (k & 1) == 0 ? -1 : 1;
            boolean front = k < 2;
            int up = g.bone(body, s * 0.175f, -0.02f, front ? 0.2f : -0.22f);
            legs[k] = up;
            m.mat(0.7f).color(STEEL).sphere(0.05f, 12, 8);
            m.color(DARK).rod(0, 0, 0, 0, -0.2f, front ? -0.06f : 0.07f, 0.045f, 0.034f, 10);
            m.mat(0.55f).color(SHELL).push().at(s * 0.035f, -0.08f, front ? -0.02f : 0.02f).ry(s * 90).plate(0.025f, 0.008f, -0.045f, -0.12f, 0.045f, -0.12f, 0.075f, 0.05f, 0, 0.09f, -0.075f, 0.05f).pop();
            int lo = g.bone(up, 0, -0.22f, front ? -0.06f : 0.07f);
            m.mat(0.7f).color(STEEL).push().rz(90).cyl(0.036f, 0.036f, 0.065f, 12).pop();
            m.color(DARK).rod(0, 0, 0, 0, -0.24f, front ? 0.06f : -0.05f, 0.03f, 0.018f, 10);
            m.color(SHELL2).push().at(0, -0.1f, front ? 0.05f : 0.012f).rx(front ? -14 : 12).plate(0.02f, 0.006f, -0.018f, -0.11f, 0.018f, -0.11f, 0.03f, 0.07f, -0.03f, 0.07f).pop();
            float fz = front ? 0.06f : -0.05f;
            for (int t = -1; t <= 1; t++)
                m.color(0xC8CCD4).push().at(t * 0.024f, -0.255f, fz + 0.045f).ry(t * 16).rx(105).wedge(0.022f, 0.026f, 0.003f, 0.004f, 0.09f, 0, 0).pop();
            m.color(DARK).push().at(0, -0.24f, fz).sphere(0.034f, 10, 8).pop();
        }
        g.rest = 0.5f;
        g.height = 0.85f;
        g.radius = 0.8f;
        g.gunBone = head;
        g.muzzle = new float[]{0, 0, 0.28f};
        int pHead = g.part("tête", neck, 0.45f, 2.2f, true), pBody = g.part("corps", body, 9, 1, false), pTail = g.part("queue", tail, 0.2f, 1.2f, true);
        g.hit(head, pHead, 0, 0.02f, 0.08f, 0.13f);
        g.hit(head, pHead, 0, 0, 0.2f, 0.085f);
        g.hit(body, pBody, 0, 0.03f, 0.17f, 0.19f);
        g.hit(body, pBody, 0, 0.03f, -0.05f, 0.19f);
        g.hit(body, pBody, 0, 0.03f, -0.24f, 0.16f);
        g.hit(tail, pTail, 0, 0.08f, -0.25f, 0.09f);
        g.hit(tail, pTail, 0, 0.14f, -0.45f, 0.08f);
        String[] ln = {"patte avant gauche", "patte avant droite", "patte arrière gauche", "patte arrière droite"};
        for (int k = 0; k < 4; k++) {
            int pl = g.part(ln[k], legs[k], 0.3f, 0.9f, true);
            g.hit(legs[k], pl, 0, -0.1f, 0, 0.08f);
            g.hit(legs[k] + 1, pl, 0, -0.1f, 0, 0.065f);
            g.hit(legs[k] + 1, pl, 0, -0.23f, 0, 0.065f);
        }
        return g;
    }

    // --- Volants ---

    static Rig wasp() {
        Rig g = new Rig();
        g.name = "Frelon";
        Mesh m = g.mesh;
        int body = g.bone(-1, 0, 0, 0);
        m.mat(0.55f).color(SHELL).push().sc(1, 0.8f, 1.25f).sphere(0.17f, 22, 14).pop();
        m.mat(0.7f).color(DARK).push().at(0, -0.045f, 0.02f).sc(0.95f, 0.62f, 1.3f).sphere(0.165f, 20, 12).pop();
        m.color(SHELL2).push().at(0, 0.11f, -0.05f).rx(-12).wedge(0.13f, 0.28f, 0.05f, 0.14f, 0.07f, 0, -0.04f).pop();
        m.glow(CYAN, 1.4f).push().at(0, 0.15f, -0.08f).rx(-12).box(0.018f, 0.012f, 0.17f, 0.004f).pop();
        for (int s = -1; s <= 1; s += 2) {
            m.color(STEEL).rod(s * 0.13f, 0.02f, 0.03f, s * 0.31f, 0.075f, 0.05f, 0.026f, 0.018f, 10);
            m.color(STEEL).rod(s * 0.12f, 0.01f, -0.09f, s * 0.29f, 0.05f, -0.17f, 0.024f, 0.017f, 10);
        }
        int eye = g.bone(body, 0, 0.005f, 0.17f);
        m.mat(0.8f).color(DARK).sphere(0.085f, 20, 14);
        m.color(BRASS).push().rx(90).at(0, 0.055f, 0).torus(0.05f, 0.009f, 24, 8).pop();
        m.glow(CYAN, 2.6f).push().rx(90).at(0, 0.075f, 0).cyl(0.036f, 0.026f, 0.025f, 20).pop();
        int[] fans = new int[4];
        for (int k = 0; k < 4; k++) {
            int s = (k & 1) == 0 ? -1 : 1;
            fans[k] = g.bone(body, s * (k < 2 ? 0.4f : 0.37f), k < 2 ? 0.085f : 0.055f, k < 2 ? 0.06f : -0.2f);
            m.mat(0.55f).color(SHELL).torus(0.115f, 0.019f, 26, 10);
            m.glow(CYAN, 0.8f).push().at(0, -0.017f, 0).torus(0.112f, 0.006f, 26, 6).pop();
            m.mat(0.7f).color(DARK).cyl(0.026f, 0.02f, 0.05f, 12);
            for (int i = 0; i < 5; i++) m.color(STEEL).push().ry(i * 72).at(0.063f, 0, 0).rx(24).box(0.085f, 0.005f, 0.03f, 0.001f).pop();
        }
        int gun = g.bone(body, 0, -0.13f, 0.05f);
        m.color(STEEL).box(0.09f, 0.05f, 0.14f, 0.014f);
        for (int s = -1; s <= 1; s += 2) {
            m.color(DARK).push().at(s * 0.032f, -0.012f, 0.14f).rx(90).cyl(0.014f, 0.017f, 0.2f, 10).pop();
            m.glow(CYAN, 1.5f).push().at(s * 0.032f, -0.012f, 0.235f).rx(90).torus(0.016f, 0.004f, 14, 6).pop();
        }
        int sting = g.bone(body, 0, -0.03f, -0.2f);
        for (int i = 0; i < 4; i++) m.color(i % 2 == 0 ? SHELL2 : DARK).push().at(0, -0.012f * i, -0.04f - i * 0.055f).rx(-80).cyl(0.06f - i * 0.013f, 0.05f - i * 0.013f, 0.06f, 14).pop();
        m.color(0xC8CCD4).push().at(0, -0.055f, -0.28f).rx(-105).wedge(0.02f, 0.02f, 0.001f, 0.001f, 0.11f, 0, 0).pop();
        g.height = 0.5f;
        g.radius = 0.62f;
        g.gunBone = gun;
        g.muzzle = new float[]{0, -0.012f, 0.26f};
        int pEye = g.part("œil", eye, 0.5f, 2.5f, false), pBody = g.part("corps", body, 9, 1, false), pGun = g.part("canons", gun, 0.35f, 1, true);
        g.hit(eye, pEye, 0, 0, 0.02f, 0.095f);
        g.hit(body, pBody, 0, 0, -0.02f, 0.18f);
        g.hit(sting, pBody, 0, -0.02f, -0.1f, 0.09f);
        g.hit(gun, pGun, 0, 0, 0.06f, 0.09f);
        for (int k = 0; k < 4; k++) g.hit(fans[k], g.part("rotor", fans[k], 0.28f, 1.1f, true), 0, 0, 0, 0.13f);
        return g;
    }

    /** Oursin : boule de lames qui roule et explose. */
    static Rig urchin() {
        Rig g = new Rig();
        g.name = "Oursin";
        Mesh m = g.mesh;
        int core = g.bone(-1, 0, 0, 0);
        m.glow(0xFF6010, 2.4f).sphere(0.12f, 20, 14);
        int shell = g.bone(core, 0, 0, 0);
        double gold = Math.PI * (3 - Math.sqrt(5));
        for (int i = 0; i < 26; i++) {
            double y = 1 - 2 * (i + 0.5) / 26, rr = Math.sqrt(1 - y * y), a = gold * i;
            float dx = (float) (Math.cos(a) * rr), dy = (float) y, dz = (float) (Math.sin(a) * rr);
            m.push();
            float yaw = (float) Math.toDegrees(Math.atan2(dx, dz)), pitch = (float) Math.toDegrees(Math.acos(dy));
            m.ry(yaw).rx(pitch);
            m.mat(0.6f).color(i % 3 == 0 ? 0x54433C : DARK).push().at(0, 0.165f, 0).cyl(0.062f, 0.048f, 0.05f, 6).pop();
            m.mat(0.8f).color(i % 2 == 0 ? STEEL : BRASS).push().at(0, 0.24f, 0).wedge(0.036f, 0.036f, 0.002f, 0.002f, 0.13f, 0, 0).pop();
            m.pop();
        }
        g.rest = 0.3f;
        g.height = 0.6f;
        g.radius = 0.35f;
        int pc = g.part("cœur", core, 9, 1.5f, false);
        g.hit(core, pc, 0, 0, 0, 0.25f);
        return g;
    }

    /** Tisseur : méduse mécanique qui protège les autres. */
    static Rig weaver() {
        Rig g = new Rig();
        g.name = "Tisseur";
        Mesh m = g.mesh;
        int bell = g.bone(-1, 0, 0, 0);
        m.mat(0.6f).color(SHELL).dome(0.3f, 82, 30, 10);
        for (int i = 0; i < 10; i++) m.color(SHELL2).push().ry(i * 36).rz(-38).at(0, 0.302f, 0).box(0.03f, 0.014f, 0.2f, 0.005f).pop();
        m.glow(GREEN, 1.5f).push().at(0, 0.035f, 0).torus(0.298f, 0.012f, 40, 8).pop();
        m.mat(0.7f).color(DARK).push().at(0, 0.02f, 0).cyl(0.27f, 0.22f, 0.06f, 28).pop();
        m.color(BRASS).push().at(0, 0.3f, 0).cyl(0.05f, 0.03f, 0.06f, 14).pop();
        int core = g.bone(bell, 0, -0.08f, 0);
        m.glow(GREEN, 2.6f).push().sc(1, 1.3f, 1).sphere(0.1f, 20, 14).pop();
        m.mat(0.8f).color(BRASS);
        for (int i = 0; i < 3; i++) m.push().ry(i * 60).rx(90).torus(0.125f, 0.007f, 28, 6).pop();
        int[] arms = new int[6];
        for (int k = 0; k < 6; k++) {
            double a = Math.PI * k / 3;
            float c = (float) Math.cos(a), s = (float) Math.sin(a);
            arms[k] = g.bone(bell, c * 0.2f, -0.02f, s * 0.2f);
            m.mat(0.7f).color(STEEL).sphere(0.035f, 10, 8);
            m.color(DARK).rod(0, 0, 0, c * 0.05f, -0.24f, s * 0.05f, 0.022f, 0.014f, 8);
            for (int i = 0; i < 3; i++) m.color(SHELL2).push().at(c * 0.013f * (i + 1), -0.06f * (i + 1), s * 0.013f * (i + 1)).torus(0.024f, 0.007f, 12, 6).pop();
            g.bone(arms[k], c * 0.05f, -0.24f, s * 0.05f);
            m.color(STEEL).sphere(0.02f, 8, 6);
            m.color(DARK).rod(0, 0, 0, -c * 0.03f, -0.25f, -s * 0.03f, 0.014f, 0.006f, 8);
            m.glow(GREEN, 2f).push().at(-c * 0.03f, -0.26f, -s * 0.03f).sphere(0.016f, 8, 6).pop();
        }
        g.height = 0.9f;
        g.radius = 0.55f;
        g.gunBone = core;
        g.muzzle = new float[]{0, 0, 0};
        int pc = g.part("cœur", core, 9, 2.2f, false), pb = g.part("cloche", bell, 9, 0.7f, false);
        g.hit(core, pc, 0, 0, 0, 0.13f);
        g.hit(bell, pb, 0, 0.14f, 0, 0.26f);
        for (int k = 0; k < 6; k++) {
            int pa = g.part("filament", arms[k], 0.18f, 0.8f, true);
            g.hit(arms[k], pa, 0, -0.12f, 0, 0.06f);
            g.hit(arms[k] + 1, pa, 0, -0.14f, 0, 0.06f);
        }
        return g;
    }

    /** Mortier : trépied qui lance des obus de plasma en cloche. */
    static Rig mortar() {
        Rig g = new Rig();
        g.name = "Mortier";
        Mesh m = g.mesh;
        int base = g.bone(-1, 0, 0, 0);
        m.mat(0.7f).color(DARK).cyl(0.26f, 0.2f, 0.18f, 20);
        m.mat(0.55f).color(0x9A8E78);
        for (int i = 0; i < 6; i++) m.push().ry(i * 60 + 30).at(0, 0.01f, 0.235f).rx(-8).plate(0.04f, 0.012f, -0.1f, -0.09f, 0.1f, -0.09f, 0.085f, 0.09f, -0.085f, 0.09f).pop();
        m.glow(0xFFD030, 1.3f).push().at(0, 0.1f, 0).torus(0.2f, 0.011f, 32, 6).pop();
        int tube = g.bone(base, 0, 0.12f, 0);
        m.mat(0.7f).color(STEEL).push().rz(90).cyl(0.09f, 0.09f, 0.36f, 18).pop();
        m.color(DARK).push().at(0, 0.2f, 0).cyl(0.115f, 0.1f, 0.38f, 22).pop();
        m.color(0x9A8E78).push().at(0, 0.1f, 0).cyl(0.14f, 0.128f, 0.13f, 22).pop();
        m.color(BRASS).push().at(0, 0.4f, 0).cyl(0.125f, 0.13f, 0.05f, 22).pop();
        m.glow(0xFFD030, 2f).push().at(0, 0.418f, 0).cyl(0.085f, 0.085f, 0.02f, 20).pop();
        for (int i = 0; i < 3; i++) m.glow(0xFFD030, 1f).push().at(0, 0.21f + i * 0.055f, 0).torus(0.112f, 0.006f, 28, 6).pop();
        for (int s = -1; s <= 1; s += 2) m.color(STEEL).rod(s * 0.15f, 0, 0, s * 0.13f, 0.32f, 0, 0.016f, 0.012f, 8);
        int[] legs = new int[3];
        for (int k = 0; k < 3; k++) {
            double a = Math.PI * 2 * k / 3 + Math.PI / 6;
            float c = (float) Math.cos(a), s = (float) Math.sin(a), deg = (float) Math.toDegrees(Math.atan2(c, s));
            legs[k] = g.bone(base, c * 0.2f, -0.02f, s * 0.2f);
            m.mat(0.7f).color(STEEL).sphere(0.055f, 12, 8);
            m.color(DARK).rod(0, 0, 0, c * 0.24f, 0.1f, s * 0.24f, 0.042f, 0.034f, 10);
            m.mat(0.55f).color(0x9A8E78).push().ry(deg).rx(67).at(0, 0.13f, -0.04f).box(0.1f, 0.2f, 0.03f, 0.01f).pop();
            g.bone(legs[k], c * 0.24f, 0.1f, s * 0.24f);
            m.mat(0.7f).color(STEEL).sphere(0.045f, 12, 8);
            m.color(DARK).rod(0, 0, 0, c * 0.12f, -0.42f, s * 0.12f, 0.036f, 0.018f, 10);
            m.color(STEEL).push().at(c * 0.12f, -0.43f, s * 0.12f).cyl(0.07f, 0.045f, 0.04f, 12).pop();
        }
        g.rest = 0.37f;
        g.height = 0.95f;
        g.radius = 0.7f;
        g.gunBone = tube;
        g.muzzle = new float[]{0, 0.44f, 0};
        int pt = g.part("tube", tube, 9, 1.6f, false), pb = g.part("socle", base, 9, 0.8f, false);
        g.hit(tube, pt, 0, 0.1f, 0, 0.15f);
        g.hit(tube, pt, 0, 0.32f, 0, 0.14f);
        g.hit(base, pb, 0, 0, 0, 0.26f);
        for (int k = 0; k < 3; k++) {
            int pl = g.part("pied", legs[k], 0.35f, 0.9f, true);
            g.hit(legs[k] + 1, pl, 0, -0.05f, 0, 0.09f);
            g.hit(legs[k] + 1, pl, 0, -0.25f, 0, 0.08f);
        }
        return g;
    }

    // --- Chefs ---

    static Rig colossus() {
        Rig g = biped(1);
        g.name = "Colosse";
        Mesh m = g.mesh;
        int torso = 1;
        // Épaulières-canons, réservoirs dorsaux et plaque ventrale en plus du Bastion
        for (int s = -1; s <= 1; s += 2) {
            int c = g.bone(torso, s * 0.24f, 0.5f, -0.03f);
            m.mat(0.6f).color(0x7A3028).box(0.17f, 0.12f, 0.2f, 0.03f);
            for (int i = 0; i < 2; i++) for (int j = 0; j < 2; j++) {
                m.color(DARK).push().at(-0.038f + i * 0.076f, -0.026f + j * 0.052f, 0.11f).rx(90).cyl(0.021f, 0.021f, 0.06f, 12).pop();
                m.glow(RED, 2f).push().at(-0.038f + i * 0.076f, -0.026f + j * 0.052f, 0.138f).rx(90).cyl(0.014f, 0.014f, 0.01f, 12).pop();
            }
            m.color(STEEL).push().at(0, 0.075f, 0).greeble(0.13f, 0.05f, 0.02f, 4, 3).pop();
            int p = g.part(s < 0 ? "lance-missiles gauche" : "lance-missiles droit", c, 0.16f, 1.3f, true);
            g.hit(c, p, 0, 0, 0.03f, 0.13f);
            if (s < 0) {
                g.gunBone2 = c;
                g.muzzle2 = new float[]{0, 0, 0.16f};
            }
        }
        int tank = g.bone(torso, 0, 0.27f, -0.27f);
        for (int s = -1; s <= 1; s += 2) {
            m.mat(0.75f).color(0x7A3028).push().at(s * 0.085f, 0, 0).cyl(0.072f, 0.072f, 0.34f, 18).pop();
            for (int i = -1; i <= 1; i++) m.color(STEEL).push().at(s * 0.085f, i * 0.11f, 0).torus(0.074f, 0.008f, 20, 6).pop();
            m.glow(RED, 1.6f).push().at(s * 0.085f, 0.02f, -0.07f).box(0.016f, 0.2f, 0.012f, 0.004f).pop();
        }
        int pt = g.part("réservoirs", tank, 0.2f, 2.4f, true);
        g.hit(tank, pt, -0.085f, 0, 0, 0.11f);
        g.hit(tank, pt, 0.085f, 0, 0, 0.11f);
        for (Rig.Part p : g.parts) {
            if (p.name.startsWith("jambe")) p.detach = false;
            if (p.name.equals("tête")) p.detach = false;
            if (p.name.equals("bras gauche")) p.detach = false;
        }
        return g;
    }

    static Rig matriarch() {
        Rig g = new Rig();
        g.name = "Matriarche";
        Mesh m = g.mesh;
        int body = g.bone(-1, 0, 0, 0);
        m.mat(0.55f).color(0xC9CCD6).push().sc(0.85f, 0.42f, 1.5f).sphere(0.6f, 34, 20).pop();
        m.mat(0.7f).color(DARK).push().at(0, -0.09f, 0.04f).sc(0.8f, 0.34f, 1.42f).sphere(0.6f, 30, 16).pop();
        for (int i = 0; i < 7; i++) {
            float z = 0.55f - i * 0.2f, w = (float) Math.sqrt(Math.max(0.05, 1 - z * z / 0.8));
            m.mat(0.6f).color(i % 2 == 0 ? 0x6E5A86 : SHELL2).push().at(0, 0.2f * w + 0.03f, z).rx(-10).wedge(0.46f * w, 0.17f, 0.2f * w, 0.09f, 0.08f, 0, -0.02f).pop();
            m.glow(CYAN, 1.5f).push().at(0, 0.2f * w + 0.075f, z - 0.02f).box(0.16f * w, 0.012f, 0.02f, 0.004f).pop();
        }
        for (int s = -1; s <= 1; s += 2) {
            m.color(STEEL).push().at(s * 0.3f, -0.08f, -0.6f).rx(90).cyl(0.11f, 0.13f, 0.3f, 18).pop();
            m.glow(CYAN, 2.2f).push().at(s * 0.3f, -0.08f, -0.755f).rx(90).cyl(0.085f, 0.085f, 0.02f, 18).pop();
        }
        int[] wing = new int[4];
        for (int k = 0; k < 2; k++) {
            int s = k == 0 ? -1 : 1;
            int in = g.bone(body, s * 0.42f, 0.02f, 0.05f);
            wing[k * 2] = in;
            m.mat(0.55f).color(0xC9CCD6).push().at(s * 0.4f, 0, -0.05f).rx(90).plate(0.07f, 0.02f, k == 0
                    ? new float[]{-0.42f, -0.26f, 0.42f, -0.4f, 0.42f, 0.42f, -0.42f, 0.2f}
                    : new float[]{-0.42f, -0.4f, 0.42f, -0.26f, 0.42f, 0.2f, -0.42f, 0.42f}).pop();
            m.mat(0.7f).color(DARK).push().at(s * 0.4f, 0.045f, -0.05f).rx(-90).greeble(0.6f, 0.45f, 0.03f, 14, 11 + k).pop();
            m.glow(CYAN, 1.2f).push().at(s * 0.4f, 0.04f, 0.28f).ry(-s * 14).box(0.8f, 0.016f, 0.016f, 0.004f).pop();
            int out = g.bone(in, s * 0.82f, 0, -0.03f);
            wing[k * 2 + 1] = out;
            m.mat(0.55f).color(0x6E5A86).push().at(s * 0.42f, 0, -0.1f).rx(90).plate(0.045f, 0.014f, k == 0
                    ? new float[]{-0.5f, 0.02f, 0.42f, -0.26f, 0.42f, 0.22f, -0.36f, 0.2f}
                    : new float[]{-0.42f, -0.26f, 0.5f, 0.02f, 0.36f, 0.2f, -0.42f, 0.22f}).pop();
            m.glow(CYAN, 1.6f).push().at(s * 0.86f, 0, -0.18f).ry(s * 35).box(0.03f, 0.03f, 0.3f, 0.01f).pop();
        }
        int eye = g.bone(body, 0, -0.02f, 0.82f);
        m.mat(0.85f).color(DARK).sphere(0.2f, 26, 18);
        m.color(BRASS).push().rx(90).at(0, 0.13f, 0).torus(0.12f, 0.02f, 32, 10).pop();
        m.glow(CYAN, 2.8f).push().rx(90).at(0, 0.17f, 0).cyl(0.09f, 0.06f, 0.05f, 26).pop();
        int[] pods = new int[6];
        for (int k = 0; k < 6; k++) {
            int s = (k & 1) == 0 ? -1 : 1, row = k / 2;
            pods[k] = g.bone(body, s * (0.26f + row * 0.03f), -0.27f, 0.35f - row * 0.33f);
            m.mat(0.6f).color(SHELL2).push().sc(0.9f, 0.8f, 1.3f).sphere(0.12f, 16, 10).pop();
            m.glow(0xFFB040, 2f).push().at(0, -0.06f, 0).sc(1, 0.7f, 1.4f).sphere(0.065f, 14, 8).pop();
        }
        int tail = g.bone(body, 0, 0.02f, -0.85f);
        for (int i = 0; i < 7; i++) m.mat(0.7f).color(i % 2 == 0 ? DARK : 0x6E5A86).push().at(0, 0, -0.08f - i * 0.15f).rx(90).cyl(0.085f - i * 0.01f, 0.095f - i * 0.01f, 0.16f, 12).pop();
        g.height = 1.2f;
        g.radius = 1.9f;
        g.gunBone = eye;
        g.muzzle = new float[]{0, 0, 0.22f};
        int pe = g.part("œil", eye, 9, 2.2f, false), pb = g.part("coque", body, 9, 0.35f, false);
        g.hit(eye, pe, 0, 0, 0.03f, 0.22f);
        for (int i = -2; i <= 2; i++) g.hit(body, pb, 0, 0.02f, i * 0.3f, 0.34f);
        for (int k = 0; k < 6; k++) {
            int pp = g.part("nacelle", pods[k], 0.09f, 1.8f, true);
            g.hit(pods[k], pp, 0, -0.03f, 0, 0.16f);
        }
        for (int k = 0; k < 4; k++) {
            int s = k < 2 ? -1 : 1;
            int pw = g.part("aile", wing[k], 9, 0.4f, false);
            g.hit(wing[k], pw, s * 0.2f, 0, -0.05f, 0.24f);
            g.hit(wing[k], pw, s * 0.55f, 0, -0.08f, 0.24f);
        }
        return g;
    }

    /** Le Chœur : noyau et anneaux concentriques, huit voix (nœuds) à faire taire. */
    static Rig choir() {
        Rig g = new Rig();
        g.name = "Le Chœur";
        Mesh m = g.mesh;
        int core = g.bone(-1, 0, 0, 0);
        m.glow(0xFFE0B0, 2.6f).sphere(0.32f, 34, 22);
        int cage = g.bone(core, 0, 0, 0);
        double gold = Math.PI * (3 - Math.sqrt(5));
        for (int i = 0; i < 32; i++) {
            double y = 1 - 2 * (i + 0.5) / 32, rr = Math.sqrt(1 - y * y), a = gold * i;
            float yaw = (float) Math.toDegrees(Math.atan2(Math.cos(a) * rr, Math.sin(a) * rr)), pitch = (float) Math.toDegrees(Math.acos(y));
            m.mat(0.8f).color(i % 4 == 0 ? BRASS : 0x2E2A38).push().ry(yaw).rx(pitch).at(0, 0.44f, 0).cyl(0.115f, 0.085f, 0.07f, 6).pop();
        }
        int[] rings = new int[3];
        float[] R = {0.8f, 1.15f, 1.5f};
        int[] voices = new int[8];
        int v = 0;
        for (int k = 0; k < 3; k++) {
            rings[k] = g.bone(core, 0, 0, 0);
            m.mat(0.75f).color(k == 1 ? BRASS : 0x3A3448).torus(R[k], 0.045f - k * 0.006f, 64, 8);
            m.glow(k == 0 ? MAGENTA : k == 1 ? 0xFFC060 : CYAN, 1.3f).push().at(0, 0.04f, 0).torus(R[k], 0.012f, 64, 6).pop();
            for (int i = 0; i < 24 + k * 8; i++) m.mat(0.6f).color(SHELL2).push().ry(i * 360f / (24 + k * 8)).at(0, 0, R[k]).box(0.06f, 0.12f - k * 0.02f, 0.05f, 0.012f).pop();
        }
        for (int k = 0; k < 3; k++) {
            int cnt = k == 0 ? 2 : 3;
            for (int i = 0; i < cnt; i++) {
                double a = 2 * Math.PI * i / cnt + k;
                voices[v] = g.bone(rings[k], (float) Math.sin(a) * R[k], 0, (float) Math.cos(a) * R[k]);
                m.mat(0.6f).color(SHELL).push().ry((float) Math.toDegrees(a)).at(0, 0, 0.02f).sc(1, 1.35f, 0.8f).sphere(0.15f, 20, 14).pop();
                m.color(DARK).push().ry((float) Math.toDegrees(a)).at(0, -0.01f, 0.09f).sc(0.8f, 1.1f, 0.7f).sphere(0.12f, 16, 10).pop();
                m.glow(MAGENTA, 2.6f).push().ry((float) Math.toDegrees(a)).at(0, -0.05f, 0.17f).sc(0.7f, 1.2f, 0.4f).sphere(0.055f, 14, 10).pop();
                v++;
            }
        }
        g.height = 3;
        g.radius = 1.7f;
        g.gunBone = core;
        g.muzzle = new float[]{0, 0, 0.5f};
        int pc = g.part("noyau", core, 9, 1.6f, false), pg = g.part("cage", cage, 0.18f, 0.1f, true);
        g.hit(cage, pg, 0, 0, 0, 0.5f);
        g.hit(core, pc, 0, 0, 0, 0.34f);
        for (int k = 0; k < 8; k++) g.hit(voices[k], g.part("voix", voices[k], 0.075f, 1.5f, true), 0, 0, 0, 0.21f);
        return g;
    }
}
