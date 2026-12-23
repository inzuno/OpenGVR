package org.opengvr.exo;

/**
 * Robots humanoïdes, en silhouette masculine et féminine : proportions, carrure, taille, visage et
 * coiffe différents, mêmes os et mêmes zones touchables (donc mêmes règles du jeu).
 * style : 0 éclaireur, 1 bastion (lourd à bouclier), 2 lancier (tireur d'élite), 3 archonte (chef).
 */
final class Android {
    private Android() {
    }

    /** Coque ovale fermée : suite d'ellipses {y, demi-largeur, demi-profondeur, décalage z}. */
    static void loft(Mesh m, int seg, float... s) {
        int k = s.length / 4, first = m.n;
        for (int i = 0; i < k; i++) {
            float y = s[i * 4], a = s[i * 4 + 1], b = s[i * 4 + 2], z = s[i * 4 + 3];
            int p = Math.max(0, i - 1), q = Math.min(k - 1, i + 1);
            float dy = s[q * 4] - s[p * 4], da = s[q * 4 + 1] - s[p * 4 + 1], db = s[q * 4 + 2] - s[p * 4 + 2], dz = s[q * 4 + 3] - s[p * 4 + 3];
            for (int j = 0; j <= seg; j++) {
                double t = 2 * Math.PI * j / seg;
                float c = (float) Math.cos(t), sn = (float) Math.sin(t);
                // Normale : produit de la tangente horizontale et de la tangente du profil
                float tx = -a * sn, tz = b * c, ux = da * c, uy = dy, uz = db * sn + dz;
                float nx = -tz * uy, ny = tz * ux - tx * uz, nz = tx * uy, l = M4.len(nx, ny, nz);
                if (l < 1e-9f) {
                    nx = 0;
                    ny = i == 0 ? -1 : 1;
                    nz = 0;
                    l = 1;
                }
                if (nx * c + nz * sn < 0) l = -l;
                if ((i == 0 || i == k - 1) && a < 1e-4f) {
                    nx = nz = 0;
                    ny = i == 0 ? -1 : 1;
                    l = 1;
                }
                m.vert(a * c, y, b * sn + z, nx / l, ny / l, nz / l);
            }
        }
        for (int i = 0; i + 1 < k; i++) {
            for (int j = 0; j < seg; j++) {
                int o = first + i * (seg + 1) + j;
                m.tri(o, o + seg + 1, o + 1);
                m.tri(o + 1, o + seg + 1, o + seg + 2);
            }
        }
    }

    static Rig build(int style, boolean fem) {
        Rig g = new Rig();
        Mesh m = g.mesh;
        int light = style == 0 ? Models.AMBER : style == 1 ? Models.RED : style == 2 ? Models.VIOLET : Models.MAGENTA;
        int shell = style == 0 ? 0xDDE0E6 : style == 1 ? 0x8E949F : style == 2 ? 0xC9C4DC : 0x2C2836;
        int shell2 = style == 0 ? 0xA9B2C2 : style == 1 ? 0x5A616E : style == 2 ? 0x8C82B0 : 0x5E4C78;
        int accent = style == 0 ? 0xD8862C : style == 1 ? 0xA03A2A : style == 2 ? 0x6A48C0 : Models.BRASS;
        g.name = new String[]{"Éclaireur", "Bastion", "Lancier", "Archonte"}[style];
        float bulk = style == 1 ? 1.32f : style == 2 ? 0.93f : style == 3 ? 1.06f : 1;
        // Carrure : épaules larges et bassin étroit, ou épaules fines, taille marquée et bassin plus large
        float sho = (fem ? 0.165f : 0.212f) * bulk, hip = (fem ? 0.1f : 0.092f) * bulk;
        float limb = (fem ? 0.84f : 1.06f) * (style == 1 ? 1.22f : 1), tall = fem ? 0.97f : 1.03f;
        float b = bulk;

        // 0 : bassin
        int pelvis = g.bone(-1, 0, 0, 0);
        m.mat(0.7f).color(Models.DARK);
        if (fem) loft(m, 26, -0.1f, 0, 0, 0, -0.095f, 0.07f * b, 0.06f * b, 0, -0.03f, 0.148f * b, 0.1f * b, -0.012f, 0.04f, 0.14f * b, 0.092f * b, -0.008f, 0.1f, 0.1f * b, 0.07f * b, 0, 0.11f, 0, 0, 0);
        else loft(m, 26, -0.09f, 0, 0, 0, -0.085f, 0.075f * b, 0.07f * b, 0, -0.02f, 0.135f * b, 0.098f * b, 0, 0.05f, 0.132f * b, 0.092f * b, 0, 0.1f, 0.118f * b, 0.08f * b, 0, 0.11f, 0, 0, 0);
        m.mat(0.55f).color(shell).push().at(0, 0.0f, (fem ? 0.088f : 0.095f) * b).rx(6).plate(0.022f, 0.007f, -0.03f * b, -0.095f, 0.03f * b, -0.095f, 0.085f * b, 0.045f, -0.085f * b, 0.045f).pop();
        for (int s = -1; s <= 1; s += 2) {
            m.color(shell2).push().at(s * (fem ? 0.135f : 0.128f) * b, -0.005f, 0).ry(s * 78).plate(0.022f, 0.007f, -0.06f, -0.08f, 0.05f, -0.08f, 0.07f, 0.055f, -0.07f, 0.055f).pop();
            m.glow(light, 1.1f).push().at(s * 0.06f * b, 0.052f, 0.092f * b).rz(-s * 12).box(0.05f, 0.007f, 0.01f, 0.002f).pop();
        }
        // 1 : torse
        int torso = g.bone(pelvis, 0, 0.09f, 0);
        m.mat(0.7f).color(Models.DARK);
        // Abdomen segmenté
        for (int i = 0; i < 4; i++) {
            float y = 0.02f + i * 0.036f, w = fem ? 0.098f - 0.011f * i + (i == 3 ? 0.006f : 0) : 0.116f + 0.003f * i;
            m.color(i % 2 == 0 ? Models.STEEL : Models.DARK).push().at(0, y, 0).sc(1, 1, 0.72f).cyl(w * b, w * b, 0.034f, 24).pop();
        }
        // Cage : coque pleine sous les plaques
        m.color(Models.DARK);
        if (fem) loft(m, 28, 0.13f, 0, 0, 0, 0.135f, 0.085f * b, 0.062f * b, 0, 0.2f, 0.112f * b, 0.08f * b, 0.002f, 0.28f, 0.135f * b, 0.088f * b, 0.004f, 0.36f, 0.138f * b, 0.078f * b, -0.006f, 0.42f, 0.075f * b, 0.055f * b, -0.01f, 0.43f, 0, 0, -0.01f);
        else loft(m, 28, 0.13f, 0, 0, 0, 0.135f, 0.11f * b, 0.075f * b, 0, 0.2f, 0.14f * b, 0.092f * b, 0, 0.29f, 0.176f * b, 0.105f * b, 0, 0.38f, 0.17f * b, 0.09f * b, -0.008f, 0.43f, 0.08f * b, 0.06f * b, -0.012f, 0.44f, 0, 0, -0.012f);
        m.mat(0.55f);
        for (int s = -1; s <= 1; s += 2) {
            if (fem) {
                // Plastron moulé en deux coques lisses, corsage et clavicules
                m.color(shell).push().at(s * 0.056f * b, 0.292f, 0.052f * b).ry(s * 14).rx(6).sc(0.98f, 1.02f, 0.86f).sphere(0.066f * b, 22, 14).pop();
                m.color(shell2).push().at(s * 0.083f * b, 0.2f, 0.052f * b).ry(s * 38).rz(s * 8).plate(0.024f, 0.007f, -0.03f, -0.07f, 0.02f, -0.075f, 0.042f, 0.05f, -0.035f, 0.045f).pop();
                m.color(shell).push().at(s * 0.075f * b, 0.385f, 0.045f * b).ry(s * 24).rx(-38).plate(0.018f, 0.006f, -0.055f, -0.022f, 0.06f, -0.03f, 0.05f, 0.022f, -0.05f, 0.026f).pop();
            } else {
                // Pectoraux larges et anguleux, abdominaux blindés
                m.color(shell).push().at(s * 0.083f * b, 0.325f, 0.092f * b).ry(s * 16).rx(-9).plate(0.046f, 0.014f, -0.072f * b, -0.07f, 0.03f * b, -0.085f, 0.085f * b, -0.02f, 0.082f * b, 0.07f, -0.072f * b, 0.078f).pop();
                m.color(shell2).push().at(s * 0.05f * b, 0.205f, 0.088f * b).ry(s * 14).rx(6).plate(0.028f, 0.008f, -0.04f * b, -0.045f, 0.034f * b, -0.045f, 0.052f * b, 0.035f, -0.04f * b, 0.035f).pop();
                m.color(accent).push().at(s * 0.12f * b, 0.41f, -0.005f).rz(-s * 24).box(0.12f * b, 0.035f, 0.13f * b, 0.012f).pop();
            }
            m.color(shell2).push().at(s * (fem ? 0.112f : 0.155f) * b, 0.25f, -0.01f).ry(s * 86).plate(0.02f, 0.006f, -0.055f, -0.08f, 0.05f, -0.06f, 0.06f, 0.07f, -0.06f, 0.08f).pop();
        }
        // Cœur lumineux au sternum
        float cz = (fem ? 0.096f : 0.112f) * b, cy = fem ? 0.235f : 0.262f;
        m.mat(0.75f).color(Models.DARK).push().at(0, cy, cz - 0.01f).rx(90).cyl(0.034f, 0.028f, 0.035f, 20).pop();
        m.glow(light, 1.8f).push().at(0, cy, cz + 0.009f).rx(90).cyl(0.022f, 0.02f, 0.012f, 20).pop();
        // Dos : colonne et unité d'énergie
        m.mat(0.7f).color(Models.STEEL).push().at(0, 0.3f, (fem ? -0.088f : -0.108f) * b).box((fem ? 0.12f : 0.17f) * b, 0.19f, 0.055f, 0.016f).ry(180).at(0, 0, 0.028f).greeble((fem ? 0.1f : 0.14f) * b, 0.16f, 0.022f, 8, 5 + style).pop();
        for (int i = 0; i < 6; i++) m.color(shell2).push().at(0, 0.02f + i * 0.036f, (fem ? -0.07f : -0.085f) * b).box(0.034f, 0.024f, 0.03f, 0.007f).pop();
        for (int s = -1; s <= 1; s += 2) m.glow(light, 1.2f).push().at(s * 0.045f * b, 0.3f, (fem ? -0.12f : -0.142f) * b).box(0.01f, 0.13f, 0.01f, 0.002f).pop();
        // 2 : tête
        int head = g.bone(torso, 0, 0.43f, -0.006f);
        head(m, style, fem, shell, shell2, accent, light);
        // 3-6 : bras
        int[] fore = new int[2];
        for (int k = 0; k < 2; k++) {
            int s = k == 0 ? -1 : 1;
            int up = g.bone(torso, s * sho, 0.375f, -0.006f);
            m.mat(0.7f).color(Models.STEEL).sphere(0.043f * limb, 14, 10);
            m.mat(0.55f).color(shell);
            if (fem) m.push().at(s * 0.012f, 0.008f, 0).rz(-s * 32).sc(1, 0.9f, 1.05f).dome(0.062f * limb, 100, 18, 7).pop();
            else {
                m.push().at(s * 0.022f, 0.02f, 0).rz(-s * 26).box(0.105f * limb, 0.062f, 0.13f * limb, 0.022f).pop();
                m.color(accent).push().at(s * 0.034f, 0.054f, 0).rz(-s * 26).box(0.07f * limb, 0.014f, 0.09f * limb, 0.005f).pop();
            }
            m.mat(0.6f).color(shell2);
            loft(m, 16, -0.235f, 0, 0, 0, -0.23f, 0.026f * limb, 0.027f * limb, 0, -0.12f, 0.037f * limb, 0.04f * limb, 0.002f, -0.04f, 0.036f * limb, 0.04f * limb, 0, -0.03f, 0, 0, 0);
            m.color(Models.DARK).push().at(0, -0.215f, 0).cyl(0.029f * limb, 0.029f * limb, 0.05f, 14).pop();
            int fo = g.bone(up, 0, -0.25f, 0);
            fore[k] = fo;
            m.mat(0.7f).color(Models.STEEL).push().rz(90).cyl(0.031f * limb, 0.031f * limb, 0.06f * limb, 14).pop();
            boolean gun = k == 1;
            m.mat(0.55f).color(shell);
            loft(m, 16, -0.215f, 0, 0, 0, -0.21f, 0.023f * limb, 0.024f * limb, 0, -0.08f, 0.038f * limb, 0.04f * limb, 0, -0.02f, 0.03f * limb, 0.032f * limb, 0, -0.012f, 0, 0, 0);
            m.color(accent).push().at(s * 0.03f * limb, -0.1f, 0).ry(s * 90).plate(0.012f, 0.004f, -0.018f, -0.07f, 0.018f, -0.07f, 0.026f, 0.05f, -0.026f, 0.05f).pop();
            if (gun) {
                gun(g, m, fo, style, light, limb);
            } else {
                // Main articulée
                m.mat(0.7f).color(Models.DARK).push().at(0, -0.245f, 0).box(0.034f * limb, 0.062f, 0.058f * limb, 0.012f).pop();
                for (int f = 0; f < 4; f++) {
                    float z = (-0.021f + f * 0.014f) * limb, lf = f == 0 || f == 3 ? 0.03f : 0.036f;
                    m.color(Models.STEEL).push().at(0, -0.277f - lf / 2, z).rx(4).cyl(0.0068f * limb, 0.0062f * limb, lf, 8).pop();
                    m.color(shell2).push().at(-s * 0.006f, -0.281f - lf * 1.35f, z).rz(-s * 22).cyl(0.0062f * limb, 0.0045f * limb, lf * 0.9f, 8).pop();
                }
                m.color(Models.STEEL).rod(0, -0.232f, 0.028f * limb, 0, -0.272f, 0.05f * limb, 0.0075f * limb, 0.006f * limb, 8);
            }
        }
        // 7-12 : jambes humaines
        int[] thigh = new int[2];
        float L1 = 0.43f * tall, L2 = 0.42f * tall;
        for (int k = 0; k < 2; k++) {
            int s = k == 0 ? -1 : 1;
            int th = g.bone(pelvis, s * hip, -0.05f, 0);
            thigh[k] = th;
            m.mat(0.7f).color(Models.STEEL).sphere(0.055f * limb, 14, 10);
            m.mat(0.6f).color(shell2);
            float tw = fem ? 1.13f : 1;
            loft(m, 20, -L1 + 0.015f, 0, 0, 0, -L1 + 0.02f, 0.038f * limb, 0.042f * limb, 0, -L1 * 0.5f, 0.055f * limb * tw, 0.062f * limb * tw, 0.004f, -0.07f, 0.066f * limb * tw, 0.075f * limb * tw, 0, -0.01f, 0.05f * limb, 0.056f * limb, 0, 0, 0, 0, 0);
            m.mat(0.55f).color(shell).push().at(0, -L1 * 0.44f, 0.061f * limb * tw).rx(2).plate(0.026f, 0.009f, -0.03f * limb, -0.12f, 0.03f * limb, -0.12f, 0.05f * limb, 0.05f, 0.03f * limb, 0.12f, -0.03f * limb, 0.12f, -0.05f * limb, 0.05f).pop();
            m.color(accent).push().at(s * 0.058f * limb * tw, -L1 * 0.42f, 0).ry(s * 90).plate(0.014f, 0.005f, -0.02f, -0.09f, 0.02f, -0.09f, 0.034f, 0.08f, -0.034f, 0.08f).pop();
            int sh = g.bone(th, 0, -L1, 0);
            m.mat(0.7f).color(Models.STEEL).push().rz(90).cyl(0.042f * limb, 0.042f * limb, 0.075f * limb, 16).pop();
            m.color(shell).push().at(0, 0.004f, 0.04f * limb).plate(0.024f, 0.008f, -0.026f * limb, -0.04f, 0.026f * limb, -0.04f, 0.036f * limb, 0.012f, 0, 0.046f, -0.036f * limb, 0.012f).pop();
            m.glow(light, 1f).push().at(s * 0.04f * limb, 0, 0).rz(90).cyl(0.014f, 0.014f, 0.008f, 12).pop();
            m.mat(0.6f).color(shell2);
            loft(m, 18, -L2 + 0.03f, 0, 0, 0, -L2 + 0.035f, 0.027f * limb, 0.03f * limb, 0, -L2 * 0.62f, 0.036f * limb, 0.042f * limb, -0.006f, -L2 * 0.3f, 0.048f * limb, 0.056f * limb, -0.012f, -0.03f, 0.036f * limb, 0.042f * limb, 0, -0.02f, 0, 0, 0);
            m.mat(0.55f).color(shell).push().at(0, -L2 * 0.47f, 0.036f * limb).rx(-3).plate(0.022f, 0.008f, -0.018f * limb, -0.14f, 0.018f * limb, -0.14f, 0.034f * limb, 0.08f, 0, 0.125f, -0.034f * limb, 0.08f).pop();
            int ft = g.bone(sh, 0, -L2, 0);
            m.mat(0.7f).color(Models.STEEL).sphere(0.03f * limb, 12, 8);
            m.mat(0.55f).color(shell).push().at(0, -0.034f, 0.045f).wedge(0.082f * limb, 0.2f, 0.05f * limb, 0.09f, 0.052f, 0, -0.045f).pop();
            m.color(Models.DARK).push().at(0, -0.062f, 0.045f).box(0.086f * limb, 0.014f, 0.21f, 0.004f).pop();
            if (fem) m.color(accent).push().at(0, -0.045f, -0.048f).box(0.034f * limb, 0.05f, 0.03f, 0.008f).pop();
        }
        if (style == 1) shield(g, m, fore[0], light, shell);
        if (style == 3) {
            int halo = g.bone(torso, 0, 0.42f, -0.17f);
            m.mat(0.85f).color(Models.BRASS).push().rx(90).torus(0.36f, 0.013f, 48, 8).pop();
            for (int i = 0; i < 16; i++) {
                m.glow(light, i % 4 == 0 ? 2f : 0.9f).push().rz(i * 22.5f).at(0, 0.36f, 0).box(0.014f, i % 4 == 0 ? 0.14f : 0.06f, 0.011f, 0.003f).pop();
            }
        }
        g.human = true;
        g.rest = 0.05f + L1 + L2 + 0.068f;
        g.height = 1.62f * tall + 0.14f;
        g.radius = 1f;
        int pHead = g.part("tête", head, style == 1 ? 0.35f : 0.28f, 2.6f, true);
        int pCore = g.part("cœur", torso, 9f, 1.9f, false);
        int pBody = g.part("torse", torso, 9f, 1f, false);
        int pArmL = g.part("bras gauche", torso + 2, 0.32f, 0.8f, true);
        int pArmR = g.part(style == 1 ? "canon" : "bras armé", torso + 4, 0.34f, 0.9f, true);
        int pLegL = g.part("jambe gauche", thigh[0], 0.42f, 0.8f, true);
        int pLegR = g.part("jambe droite", thigh[1], 0.42f, 0.8f, true);
        if (style == 1) {
            // Le bouclier garde les indices de pièces des autres modèles : ajouté à la fin
            int sd = 13, ps = g.part("bouclier", sd, 0.9f, 0.12f, true);
            for (int i = -2; i <= 2; i++) for (int j = -1; j <= 1; j++) g.hit(sd, ps, j * 0.22f, -0.09f, -i * 0.2f, 0.17f);
        }
        g.hit(head, pHead, 0, 0.115f, 0.01f, 0.115f);
        g.hit(torso, pCore, 0, cy, cz - 0.02f, 0.058f);
        g.hit(torso, pBody, 0, 0.32f, 0, 0.15f * b);
        g.hit(torso, pBody, 0, 0.19f, 0, 0.12f * b);
        g.hit(torso, pBody, 0, 0.06f, 0, 0.105f * b);
        g.hit(pelvis, pBody, 0, 0, 0, 0.135f * b);
        for (int k = 0; k < 2; k++) {
            int up = torso + 2 + k * 2, pa = k == 0 ? pArmL : pArmR;
            g.hit(up, pa, 0, -0.01f, 0, 0.072f * limb);
            g.hit(up, pa, 0, -0.14f, 0, 0.055f * limb);
            g.hit(up + 1, pa, 0, -0.06f, 0, 0.055f * limb);
            g.hit(up + 1, pa, 0, -0.2f, 0, 0.06f * limb);
            int th = thigh[k], pl = k == 0 ? pLegL : pLegR;
            g.hit(th, pl, 0, -0.1f, 0, 0.082f * limb);
            g.hit(th, pl, 0, -0.27f, 0, 0.072f * limb);
            g.hit(th + 1, pl, 0, -0.05f, 0, 0.064f * limb);
            g.hit(th + 1, pl, 0, -0.2f, 0, 0.062f * limb);
            g.hit(th + 1, pl, 0, -0.34f, 0, 0.055f * limb);
            g.hit(th + 2, pl, 0, -0.03f, 0.04f, 0.075f * limb);
        }
        return g;
    }

    private static void head(Mesh m, int style, boolean fem, int shell, int shell2, int accent, int light) {
        float w = fem ? 0.92f : 1.03f;
        m.mat(0.7f).color(Models.STEEL).push().at(0, 0.012f, 0).cyl((fem ? 0.03f : 0.043f), (fem ? 0.028f : 0.04f), 0.07f, 14).pop();
        for (int s = -1; s <= 1; s += 2) m.color(Models.DARK).cable(s * 0.03f, -0.02f, 0.02f, s * 0.042f, 0.01f, 0.015f, s * 0.028f, 0.045f, 0.005f, 0.006f, 4);
        // Crâne et visage : ovale au menton fin (féminin) ou mâchoire carrée (masculin)
        m.mat(0.55f).color(shell);
        if (fem) loft(m, 28, 0.02f, 0, 0, 0.045f, 0.024f, 0.02f, 0.018f, 0.045f, 0.05f, 0.045f, 0.05f, 0.026f, 0.09f, 0.066f, 0.078f, 0.008f, 0.135f, 0.074f, 0.09f, -0.004f, 0.18f, 0.066f, 0.082f, -0.01f, 0.215f, 0.036f, 0.046f, -0.012f, 0.225f, 0, 0, -0.012f);
        else loft(m, 28, 0.016f, 0, 0, 0.03f, 0.02f, 0.042f, 0.036f, 0.034f, 0.05f, 0.064f, 0.062f, 0.018f, 0.095f, 0.074f, 0.084f, 0.004f, 0.14f, 0.08f, 0.092f, -0.004f, 0.185f, 0.07f, 0.082f, -0.01f, 0.215f, 0.038f, 0.046f, -0.012f, 0.225f, 0, 0, -0.012f);
        // Masque facial, yeux, bouche
        float fz = 0.088f;
        if (style == 1) {
            m.color(shell2).push().at(0, 0.1f, 0.062f).box(0.12f * w, 0.1f, 0.07f, 0.02f).pop();
            m.glow(light, 2.4f).push().at(0, 0.118f, 0.1f).box(0.085f * w, 0.013f, 0.006f, 0.002f).pop();
            for (int i = 0; i < 3; i++) m.mat(0.7f).color(Models.DARK).push().at(0, 0.062f + i * 0.012f, 0.099f).box(0.05f * w, 0.005f, 0.004f, 0.001f).pop();
        } else if (style == 2) {
            // Œil unique de visée, l'autre plus petit
            m.mat(0.8f).color(Models.DARK).push().at(0.028f * w, 0.12f, fz - 0.004f).rx(90).cyl(0.026f, 0.03f, 0.036f, 18).pop();
            m.glow(light, 2.8f).push().at(0.028f * w, 0.12f, fz + 0.016f).rx(90).cyl(0.016f, 0.016f, 0.006f, 18).pop();
            m.glow(light, 1.8f).push().at(-0.03f * w, 0.12f, fz - 0.008f).ry(-18).box(0.026f, 0.007f, 0.006f, 0.002f).pop();
            m.color(Models.STEEL).rod(0.074f * w, 0.14f, 0, 0.09f * w, 0.29f, -0.05f, 0.005f, 0.0025f, 6);
        } else {
            for (int s = -1; s <= 1; s += 2) {
                m.mat(0.8f).color(Models.DARK).push().at(s * 0.03f * w, 0.121f, fz - 0.012f).ry(s * 20).rz(fem ? s * 9 : -s * 5).box(0.042f, fem ? 0.021f : 0.017f, 0.02f, 0.006f).pop();
                m.glow(light, 2.8f).push().at(s * 0.03f * w, 0.121f, fz + 0.0005f).ry(s * 20).rz(fem ? s * 9 : -s * 5).box(0.029f, fem ? 0.011f : 0.0075f, 0.004f, 0.0015f).pop();
            }
        }
        if (style != 1) {
            m.mat(0.7f).color(Models.DARK).push().at(0, 0.058f, fem ? 0.077f : 0.083f).box(fem ? 0.026f : 0.04f, 0.004f, 0.008f, 0.001f).pop();
            m.color(shell).push().at(0, 0.093f, fz + (fem ? 0f : 0.001f)).rx(-10).wedge(0.018f, 0.014f, 0.007f, 0.006f, 0.038f, 0, -0.003f).pop();
            for (int s = -1; s <= 1; s += 2) m.color(shell2).push().at(s * 0.056f * w, 0.082f, 0.052f).ry(s * 48).plate(0.008f, 0.003f, -0.012f, -0.028f, 0.014f, -0.01f, 0.018f, 0.022f, -0.016f, 0.02f).pop();
        }
        for (int s = -1; s <= 1; s += 2) {
            m.mat(0.7f).color(accent).push().at(s * 0.077f * w, 0.115f, -0.004f).rz(90).cyl(0.026f, 0.021f, 0.014f, 16).pop();
            m.glow(light, 1.2f).push().at(s * 0.085f * w, 0.115f, -0.004f).rz(90).torus(0.015f, 0.003f, 16, 6).pop();
        }
        if (fem) {
            // Coiffe : lames rabattues et queue de câbles tressés
            m.mat(0.6f).color(style == 3 ? Models.BRASS : shell2);
            for (int i = -3; i <= 3; i++) m.push().at(i * 0.018f, 0.2f - Math.abs(i) * 0.007f, -0.01f).rz(-i * 13).rx(-68).plate(0.012f, 0.004f, -0.014f, -0.08f, 0.014f, -0.08f, 0.011f, 0.075f, -0.011f, 0.075f).pop();
            m.color(accent).push().at(0, 0.17f, -0.1f).rx(-60).cyl(0.026f, 0.022f, 0.024f, 14).pop();
            for (int i = 0; i < 6; i++) {
                double a = i * Math.PI / 3;
                float ox = (float) Math.cos(a) * 0.013f, oy = (float) Math.sin(a) * 0.013f;
                m.mat(0.7f).color(i % 2 == 0 ? Models.DARK : shell2).cable(ox, 0.17f + oy, -0.1f, ox * 1.6f, 0.16f + oy, -0.2f, ox * 0.6f, -0.05f - i * 0.006f, -0.17f, 0.0068f, 7);
            }
            m.glow(light, 1.6f).push().at(0, 0.005f, -0.183f).rx(-8).torus(0.017f, 0.004f, 14, 6).pop();
        } else {
            // Crête et arcade marquées
            m.mat(0.6f).color(shell2).push().at(0, 0.148f, 0.072f).rx(-14).box(0.12f, 0.018f, 0.03f, 0.006f).pop();
            m.color(accent);
            for (int i = 0; i < 4; i++) m.push().at(0, 0.224f - i * i * 0.0065f, 0.03f - i * 0.036f).rx(-8 - i * 14).box(0.022f, 0.022f, 0.036f, 0.006f).pop();
            if (style == 3) for (int s = -1; s <= 1; s += 2) m.color(Models.BRASS).push().at(s * 0.056f, 0.2f, -0.01f).rz(-s * 24).rx(-18).wedge(0.024f, 0.04f, 0.004f, 0.008f, 0.15f, 0, 0).pop();
        }
    }

    private static void gun(Rig g, Mesh m, int fo, int style, int light, float limb) {
        g.gunBone = fo;
        if (style == 1) {
            for (int i = 0; i < 6; i++) {
                double a = Math.PI * i / 3;
                m.mat(0.75f).color(Models.DARK).push().at((float) Math.cos(a) * 0.03f, -0.34f, (float) Math.sin(a) * 0.03f).cyl(0.011f, 0.011f, 0.3f, 10).pop();
            }
            m.color(Models.STEEL).push().at(0, -0.25f, 0).cyl(0.058f, 0.058f, 0.1f, 20).pop();
            m.color(Models.BRASS).push().at(0, -0.47f, 0).cyl(0.047f, 0.047f, 0.026f, 20).pop();
            m.glow(light, 1.6f).push().at(0, -0.31f, 0).torus(0.047f, 0.006f, 24, 6).pop();
            g.muzzle = new float[]{0, -0.5f, 0};
            return;
        }
        // Main qui tient une arme dans le prolongement du bras
        float L = style == 2 ? 0.62f : 0.27f;
        m.mat(0.7f).color(Models.DARK).push().at(0, -0.24f, 0).box(0.04f * limb, 0.06f, 0.05f * limb, 0.012f).pop();
        m.color(Models.STEEL).push().at(0, -0.29f, 0.012f).box(0.044f, 0.13f, 0.066f, 0.012f).pop();
        m.color(0x3A404C).push().at(0, -0.31f - L * 0.35f, 0.012f).box(0.034f, L * 0.62f, 0.046f, 0.009f).pop();
        m.color(Models.DARK).push().at(0, -0.31f - L * 0.72f, 0.012f).cyl(0.012f, 0.015f, L * 0.62f, 14).pop();
        m.color(Models.BRASS).push().at(0, -0.31f - L, 0.012f).cyl(0.018f, 0.018f, 0.03f, 14).pop();
        for (int i = 0; i < 3; i++) m.glow(light, 1.5f).push().at(0, -0.33f - i * L * 0.16f, 0.036f).box(0.02f, 0.022f, 0.006f, 0.002f).pop();
        if (style == 2) {
            m.color(Models.DARK).push().at(0, -0.36f, 0.052f).cyl(0.014f, 0.017f, 0.13f, 14).pop();
            m.glow(light, 2.2f).push().at(0, -0.427f, 0.052f).cyl(0.011f, 0.011f, 0.006f, 14).pop();
        }
        g.muzzle = new float[]{0, -0.33f - L, 0.012f};
    }

    private static void shield(Rig g, Mesh m, int fore, int light, int shell) {
        g.bone(fore, -0.02f, -0.18f, 0.05f);
        m.mat(0.6f).color(0x4A505C).push().rx(90).at(0, 0, 0.05f)
                .plate(0.045f, 0.015f, -0.32f, -0.48f, 0.32f, -0.48f, 0.4f, 0.1f, 0.25f, 0.52f, -0.25f, 0.52f, -0.4f, 0.1f);
        m.color(shell).at(0, 0, 0.028f).plate(0.018f, 0.007f, -0.22f, -0.36f, 0.22f, -0.36f, 0.29f, 0.08f, 0.18f, 0.4f, -0.18f, 0.4f, -0.29f, 0.08f);
        m.glow(light, 1.5f).push().at(0, 0.1f, 0.015f).box(0.32f, 0.018f, 0.009f, 0.003f).pop();
        m.glow(light, 1.5f).push().at(0, -0.12f, 0.015f).box(0.018f, 0.28f, 0.009f, 0.003f).pop();
        for (int i = -1; i <= 1; i += 2) for (int j = -1; j <= 1; j += 2) m.color(Models.STEEL).push().at(i * 0.27f, j * 0.3f - 0.03f, 0).rx(90).cyl(0.02f, 0.02f, 0.03f, 10).pop();
        m.pop();
    }
}
