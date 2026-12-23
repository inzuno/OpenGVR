package org.opengvr.exo;

import java.util.Random;

/**
 * Décors du mode réalité virtuelle. Sol à y = 0, joueur au centre. Matières (attribut mat) :
 * 0..1 surface ordinaire, 2 façade à fenêtres, 3 sol mouillé, 4 roche, 5 lave, 6 sol technique.
 */
final class Arenas {
    static final int ROOF = 0, STATION = 1, CANYON = 2, FOUNDRY = 3;

    static class Look {
        float[] sunDir, sunCol, ambTop, ambLow, fog;
        float fogNear, fogFar, reflect;
    }

    private Arenas() {
    }

    static Look look(int a) {
        Look l = new Look();
        switch (a) {
            case ROOF:
                l.sunDir = new float[]{-0.35f, 0.75f, -0.55f};
                l.sunCol = new float[]{0.42f, 0.5f, 0.85f};
                l.ambTop = new float[]{0.2f, 0.22f, 0.38f};
                l.ambLow = new float[]{0.24f, 0.12f, 0.2f};
                l.fog = new float[]{0.07f, 0.055f, 0.12f};
                l.fogNear = 12;
                l.fogFar = 95;
                l.reflect = 0.42f;
                break;
            case STATION:
                l.sunDir = new float[]{0.45f, 0.55f, -0.7f};
                l.sunCol = new float[]{1.0f, 0.93f, 0.8f};
                l.ambTop = new float[]{0.26f, 0.3f, 0.36f};
                l.ambLow = new float[]{0.1f, 0.12f, 0.17f};
                l.fog = new float[]{0.03f, 0.04f, 0.06f};
                l.fogNear = 25;
                l.fogFar = 120;
                l.reflect = 0.3f;
                break;
            case CANYON:
                l.sunDir = new float[]{0.62f, 0.32f, -0.72f};
                l.sunCol = new float[]{1.25f, 0.72f, 0.42f};
                l.ambTop = new float[]{0.32f, 0.26f, 0.42f};
                l.ambLow = new float[]{0.26f, 0.14f, 0.1f};
                l.fog = new float[]{0.5f, 0.27f, 0.24f};
                l.fogNear = 16;
                l.fogFar = 105;
                l.reflect = 0;
                break;
            default:
                l.sunDir = new float[]{0.1f, 0.85f, 0.35f};
                l.sunCol = new float[]{0.3f, 0.32f, 0.4f};
                l.ambTop = new float[]{0.12f, 0.12f, 0.15f};
                l.ambLow = new float[]{0.62f, 0.2f, 0.06f};
                l.fog = new float[]{0.13f, 0.045f, 0.03f};
                l.fogNear = 10;
                l.fogFar = 75;
                l.reflect = 0.12f;
        }
        float n = M4.len(l.sunDir[0], l.sunDir[1], l.sunDir[2]);
        for (int i = 0; i < 3; i++) l.sunDir[i] /= n;
        return l;
    }

    static Mesh build(int a) {
        Mesh m = new Mesh();
        Random r = new Random(17 + a);
        if (a == ROOF) roof(m, r);
        else if (a == STATION) station(m, r);
        else if (a == CANYON) canyon(m, r);
        else foundry(m, r);
        return m;
    }

    /** Sol en disque subdivisé (l'éclairage dynamique a besoin de sommets, le détail vient du shader). */
    private static void floor(Mesh m, float R, float mat, int color) {
        m.mat(mat).color(color);
        int seg = 48;
        float[] rad = {0, 2, 4, 6, 9, 13, R};
        for (int i = 0; i + 1 < rad.length; i++) for (int s = 0; s < seg; s++) {
            double a0 = 2 * Math.PI * s / seg, a1 = 2 * Math.PI * (s + 1) / seg;
            float c0 = (float) Math.cos(a0), s0 = (float) Math.sin(a0), c1 = (float) Math.cos(a1), s1 = (float) Math.sin(a1);
            if (i == 0) m.face(0, 0, 0, c1 * rad[1], 0, s1 * rad[1], c0 * rad[1], 0, s0 * rad[1]);
            else m.face(c0 * rad[i], 0, s0 * rad[i], c1 * rad[i], 0, s1 * rad[i], c1 * rad[i + 1], 0, s1 * rad[i + 1], c0 * rad[i + 1], 0, s0 * rad[i + 1]);
        }
    }

    private static void roof(Mesh m, Random r) {
        // Toit carré 30 m, sol mouillé
        m.mat(3).color(0x2A2D36);
        for (int i = -5; i < 5; i++) for (int j = -5; j < 5; j++) m.face(i * 3, 0, j * 3 + 3, i * 3 + 3, 0, j * 3 + 3, i * 3 + 3, 0, j * 3, i * 3, 0, j * 3);
        // Parapet avec main courante et bandeau lumineux
        for (int s = 0; s < 4; s++) {
            m.push().ry(s * 90);
            m.mat(0.3f).color(0x4A4E5A).push().at(0, 0.45f, -14.8f).box(30, 0.9f, 0.4f, 0.05f).pop();
            m.color(0x686E7C).push().at(0, 0.93f, -14.8f).box(30.2f, 0.09f, 0.52f, 0.02f).pop();
            m.glow(s % 2 == 0 ? 0xFF3C8C : 0x30C8FF, 1.1f).push().at(0, 0.8f, -14.58f).box(29, 0.035f, 0.03f, 0.005f).pop();
            for (int i = -7; i <= 7; i++) m.mat(0.7f).color(0x7C8494).rod(i * 2, 0.95f, -14.8f, i * 2, 1.42f, -14.8f, 0.025f, 0.025f, 8);
            m.rod(-15, 1.42f, -14.8f, 15, 1.42f, -14.8f, 0.03f, 0.03f, 8);
            m.pop();
        }
        // Climatiseurs, gaines, réservoir, édicule, antennes
        float[][] ac = {{-9, -8, 20}, {-11, 4, 100}, {9.5f, 7, -30}, {4, 11, 170}, {-4, 11.5f, 200}, {11, -4, -80}};
        for (float[] q : ac) {
            m.push().at(q[0], 0, q[1]).ry(q[2]);
            m.mat(0.5f).color(0x757C8A).push().at(0, 0.7f, 0).box(2.2f, 1.2f, 1.3f, 0.06f).pop();
            m.color(0x565C68).push().at(0, 0.7f, 0.66f).greeble(1.9f, 1f, 0.06f, 9, (long) (q[0] * 10)).pop();
            for (int s = -1; s <= 1; s += 2) {
                m.color(0x22252C).push().at(s * 0.52f, 1.33f, 0).cyl(0.44f, 0.44f, 0.07f, 26).pop();
                for (int b = 0; b < 6; b++) m.color(0x8C94A4).push().at(s * 0.52f, 1.375f, 0).ry(b * 60).at(0.2f, 0, 0).rx(18).box(0.36f, 0.012f, 0.1f, 0.003f).pop();
                m.color(0x3A3F4A).push().at(s * 0.8f, 0.06f, 0).box(0.2f, 0.12f, 1.4f, 0.02f).pop();
            }
            m.glow(0xFF5030, 1.6f).push().at(0.95f, 1.2f, 0.67f).box(0.07f, 0.05f, 0.03f, 0.006f).pop();
            m.pop();
        }
        for (int i = 0; i < 3; i++) m.mat(0.7f).color(0x6A7080).rod(-13.5f, 0.3f + i * 0.2f, -13.6f + i * 0.12f, 13.5f, 0.3f + i * 0.2f, -13.6f + i * 0.12f, 0.06f, 0.06f, 10);
        m.push().at(8.5f, 0, -10);
        for (int k = 0; k < 4; k++) m.color(0x5A4636).push().ry(k * 90 + 45).rod(1.2f, 0, 0, 1.05f, 2.6f, 0, 0.07f, 0.06f, 8).pop();
        m.mat(0.35f).color(0x7A5E44).push().at(0, 3.9f, 0).cyl(1.45f, 1.45f, 2.6f, 30).pop();
        for (int k = 0; k < 4; k++) m.mat(0.7f).color(0x3E3228).push().at(0, 3 + k * 0.6f, 0).torus(1.46f, 0.035f, 36, 6).pop();
        m.color(0x5A4636).push().at(0, 5.2f, 0).lathe(30, 1.6f, 0, 0, 0.9f).pop();
        m.pop();
        m.push().at(-10.5f, 0, -1.5f).mat(0.35f).color(0x565B69).push().at(0, 1.4f, 0).box(3.2f, 2.8f, 3.4f, 0.08f).pop();
        m.color(0x2E323C).push().at(1.61f, 1.1f, 0).box(0.06f, 2.1f, 1.1f, 0.02f).pop();
        m.glow(0xFFC070, 1.5f).push().at(1.68f, 2.4f, 0).box(0.1f, 0.12f, 0.5f, 0.03f).pop();
        m.pop();
        for (int i = 0; i < 4; i++) {
            float x = -6 + i * 5.2f, z = 13.6f;
            m.mat(0.7f).color(0x8C94A4).rod(x, 0.9f, z, x, 5.5f + i % 2 * 2, z, 0.05f, 0.02f, 8);
            for (int k = 0; k < 4; k++) m.rod(x - 0.5f + k * 0.06f, 3.4f + k * 0.5f, z, x + 0.5f - k * 0.06f, 3.4f + k * 0.5f, z, 0.012f, 0.012f, 6);
            m.glow(0xFF2020, 3).push().at(x, 5.55f + i % 2 * 2, z).sphere(0.06f, 10, 8).pop();
        }
        // Enseigne au néon : note de musique stylisée
        m.push().at(0, 0, -14.2f);
        for (int s = -1; s <= 1; s += 2) m.mat(0.6f).color(0x3A3F4A).rod(s * 3, 0.8f, 0, s * 3, 6.4f, 0, 0.09f, 0.07f, 10);
        m.color(0x1C1F28).push().at(0, 4.6f, -0.1f).box(7.4f, 2.7f, 0.18f, 0.04f).pop();
        m.glow(0xFF3C8C, 2.4f);
        m.rod(-2.4f, 3.7f, 0.1f, -2.4f, 5.5f, 0.1f, 0.05f, 0.05f, 10);
        m.rod(-2.4f, 5.5f, 0.1f, -1.2f, 5.2f, 0.1f, 0.05f, 0.05f, 10);
        m.rod(-1.2f, 5.2f, 0.1f, -1.2f, 3.5f, 0.1f, 0.05f, 0.05f, 10);
        m.push().at(-2.65f, 3.7f, 0.1f).rx(90).torus(0.25f, 0.05f, 20, 8).pop().push().at(-1.45f, 3.5f, 0.1f).rx(90).torus(0.25f, 0.05f, 20, 8).pop();
        m.glow(0x30C8FF, 2.2f);
        for (int i = 0; i < 5; i++) m.rod(-0.6f, 3.7f + i * 0.42f, 0.1f, 3.2f - (i % 2) * 0.8f, 3.7f + i * 0.42f, 0.1f, 0.035f, 0.035f, 8);
        m.pop();
        // Ville : immeubles autour, plus hauts au loin
        for (int i = 0; i < 190; i++) {
            double a = r.nextDouble() * Math.PI * 2;
            float d = 31 + r.nextFloat() * r.nextFloat() * 62, w = 5 + r.nextFloat() * 8, dd = 5 + r.nextFloat() * 8, q0 = r.nextFloat();
            float h = 21 + q0 * q0 * q0 * q0 * q0 * (16 + d * 0.95f) + r.nextFloat() * (4 + d * 0.12f);
            m.push().at((float) Math.cos(a) * d, -26, (float) Math.sin(a) * d).ry(r.nextInt(4) * 15);
            int tone = 0x20 + r.nextInt(0x18);
            m.mat(2).color(tone << 16 | (tone + 4) << 8 | tone + 16).push().at(0, h / 2, 0).box(w, h, dd, 0).pop();
            if (r.nextInt(3) == 0) {
                m.push().at(0, h + 1.6f, 0).box(w * 0.6f, 3.2f, dd * 0.6f, 0).pop();
                h += 3.2f;
            }
            m.mat(0.4f).color(0x343846).push().at(0, h + 0.15f, 0).box(w * (r.nextInt(3) == 0 ? 0.62f : 1.03f), 0.3f, dd * 0.7f, 0.05f).pop();
            if (r.nextInt(4) == 0) {
                m.rod(0, h, 0, 0, h + 6, 0, 0.12f, 0.04f, 6);
                m.glow(0xFF2020, 3).push().at(0, h + 6, 0).sphere(0.22f, 8, 6).pop();
            }
            if (r.nextInt(5) == 0) {
                int[] neon = {0xFF3C8C, 0x30C8FF, 0xFFB030, 0x9050FF, 0x40FF90};
                m.glow(neon[r.nextInt(5)], 1.5f).push().at(0, h * (0.5f + r.nextFloat() * 0.35f), dd / 2 + 0.15f).box(w * 0.3f, 3 + r.nextFloat() * 5, 0.12f, 0.03f).pop();
            }
            m.pop();
        }
    }

    private static void station(Mesh m, Random r) {
        floor(m, 17, 6, 0x4C5564);
        // Couronne de nervures et panneaux ; ouverture vers l'espace devant (-z)
        for (int i = 0; i < 24; i++) {
            float az = i * 15 + 7.5f;
            float rel = Math.abs(M4.wrap((float) Math.toRadians(az)));
            boolean open = rel < Math.toRadians(62);
            m.push().ry(-az).at(0, 0, -16.5f);
            m.mat(0.55f).color(0x8E98A8).push().at(-2.15f, 4.2f, 0).box(0.5f, 8.6f, 0.9f, 0.09f).pop();
            m.color(0x5C6574).push().at(-2.15f, 8.2f, 1.6f).rx(-48).box(0.46f, 5.4f, 0.7f, 0.08f).pop();
            m.glow(open ? 0x50C8FF : 0xFFE0B0, 1.3f).push().at(-1.86f, 4, 0.3f).box(0.05f, 6.5f, 0.06f, 0.01f).pop();
            if (!open) {
                m.mat(0.4f).color(i % 3 == 0 ? 0x4A5363 : 0x5A6474).push().at(0, 3.6f, -0.2f).box(3.8f, 7.2f, 0.3f, 0.06f).pop();
                m.color(0x434B59).push().at(0, 3.4f, -0.04f).greeble(3.4f, 6f, 0.28f, 13, i).pop();
                if (i % 2 == 0) {
                    m.glow(0x50C8FF, 0.9f).push().at(0.2f, 2.3f, 0.14f).box(1.5f, 0.85f, 0.04f, 0.01f).pop();
                    m.mat(0.6f).color(0x232833).push().at(0.2f, 2.3f, 0.1f).box(1.7f, 1.05f, 0.06f, 0.02f).pop();
                }
                m.mat(0.7f).color(0x7C8696).rod(-1.7f, 6.6f, 0.3f, 1.7f, 6.6f, 0.3f, 0.09f, 0.09f, 12);
                m.color(0xA06A30).rod(-1.7f, 6.25f, 0.3f, 1.7f, 6.25f, 0.3f, 0.06f, 0.06f, 12);
            } else {
                m.mat(0.6f).color(0x6A7484).push().at(0, 0.35f, 0).box(3.9f, 0.7f, 0.7f, 0.08f).pop();
                m.color(0xD0A030).push().at(0, 0.72f, 0.1f).box(3.9f, 0.05f, 0.3f, 0.01f).pop();
            }
            m.pop();
        }
        // Voûte : anneaux et rampes lumineuses
        for (int k = 0; k < 3; k++) {
            m.mat(0.6f).color(0x5C6574).push().at(0, 10.2f + k * 0.7f, 0).torus(13 - k * 3.6f, 0.28f, 72, 10).pop();
            m.glow(0xBFE4FF, 1.5f).push().at(0, 9.95f + k * 0.7f, 0).torus(12.6f - k * 3.6f, 0.06f, 72, 6).pop();
        }
        for (int i = 0; i < 12; i++) m.mat(0.6f).color(0x4A5363).push().ry(i * 30).at(0, 11.2f, -9).rx(-7).box(0.35f, 0.4f, 11, 0.06f).pop();
        // Caisses, chariots, navette amarrée
        float[][] crates = {{-8, -7, 1.3f}, {-9.2f, -5.6f, 1}, {-8.2f, -6.8f, 0.8f}, {9, -6, 1.4f}, {10.3f, -4.6f, 1.1f}, {-10, 6, 1.5f}, {-8.4f, 7.6f, 1.1f}, {7, 9.5f, 1.4f}, {8.6f, 8.8f, 1}};
        int n = 0;
        for (float[] q : crates) {
            float s = q[2], y = n == 2 ? 1.3f + s / 2 : s / 2;
            m.push().at(q[0], y, q[1]).ry(n * 23);
            m.mat(0.45f).color(n % 3 == 0 ? 0x9A5A2C : n % 3 == 1 ? 0x4A6A84 : 0x6A7060).box(s, s, s, s * 0.05f);
            for (int f = 0; f < 4; f++) m.color(0x3A404C).push().ry(f * 90).at(0, 0, s / 2).greeble(s * 0.8f, s * 0.8f, s * 0.04f, 6, n * 7 + f).pop();
            m.glow(0x60FF90, 1.3f).push().at(s * 0.32f, s * 0.36f, s / 2 + 0.01f).box(s * 0.09f, s * 0.05f, 0.02f, 0.004f).pop();
            m.pop();
            n++;
        }
        m.push().at(11.5f, 2.1f, 3).ry(-60);
        m.mat(0.5f).color(0xD4D8E0).push().rx(90);
        Android.loft(m, 28, -4, 0, 0, 0, -3.9f, 0.5f, 0.4f, 0, -2.4f, 1.15f, 0.95f, 0, 1.6f, 1.25f, 1.05f, 0, 3, 0.9f, 0.8f, 0, 3.1f, 0, 0, 0);
        m.pop();
        m.color(0x20242E).push().at(0, 0.5f, 2.4f).sc(1, 0.6f, 1.2f).sphere(0.72f, 22, 14).pop();
        for (int s = -1; s <= 1; s += 2) {
            m.color(0xB8BEC8).push().at(s * 2, -0.2f, -1.4f).rx(90).plate(0.16f, 0.04f, s < 0 ? new float[]{-1.3f, -1.4f, 1.2f, -1.3f, 1.2f, 1.2f, -0.7f, 0.1f} : new float[]{-1.2f, -1.3f, 1.3f, -1.4f, 0.7f, 0.1f, -1.2f, 1.2f}).pop();
            m.color(0x59626F).push().at(s * 0.9f, 0.2f, -3.6f).rx(90).cyl(0.42f, 0.5f, 1.2f, 22).pop();
            m.glow(0x50A8FF, 1.8f).push().at(s * 0.9f, 0.2f, -4.22f).rx(90).cyl(0.34f, 0.34f, 0.03f, 22).pop();
            m.color(0x4A5361).rod(s * 0.8f, -0.8f, 1, s * 1.1f, -2.1f, 1.3f, 0.09f, 0.07f, 10);
        }
        m.pop();
    }

    private static float noise(float x, float y) {
        float s = 0, a = 1, f = 0.21f;
        for (int i = 0; i < 4; i++) {
            s += a * (float) (Math.sin(x * f + i * 1.7) * Math.cos(y * f * 1.13 - i * 2.1) + 0.5 * Math.sin((x + y) * f * 1.7 + i));
            a *= 0.5f;
            f *= 2.05f;
        }
        return s;
    }

    private static float height(float x, float z) {
        float d = (float) Math.hypot(x, z), ang = (float) Math.atan2(x, -z);
        float wall = M4.smooth(11.5f + 2.5f * (float) Math.sin(ang * 3), 21 + 3 * (float) Math.sin(ang * 5 + 1), d);
        // Trouée vers le soleil couchant, devant à droite
        float gap = M4.smooth(0.55f, 0.95f, Math.abs(M4.wrap(ang - 0.72f)));
        float h = wall * (9 + 5 * noise(x * 0.8f, z * 0.8f)) * (0.12f + 0.88f * gap);
        // Strates : paliers
        h = M4.lerp(h, (float) Math.floor(h / 1.6f) * 1.6f + 1.1f, 0.55f * wall);
        return h + noise(x * 2.3f, z * 2.3f) * 0.05f * M4.smooth(3, 9, d) + noise(x, z) * 0.35f * wall;
    }

    private static void canyon(Mesh m, Random r) {
        m.mat(4).color(0xA0603C);
        int seg = 132, rings = 58;
        float[][] row = new float[rings + 1][];
        for (int i = 0; i <= rings; i++) {
            float t = (float) i / rings, d = 0.01f + 60 * t * t * 0.9f + 6 * t;
            row[i] = new float[(seg + 1) * 3];
            for (int s = 0; s <= seg; s++) {
                double a = 2 * Math.PI * s / seg;
                float x = (float) Math.sin(a) * d, z = (float) -Math.cos(a) * d;
                row[i][s * 3] = x;
                row[i][s * 3 + 1] = height(x, z);
                row[i][s * 3 + 2] = z;
            }
        }
        int first = m.n;
        for (int i = 0; i <= rings; i++) for (int s = 0; s <= seg; s++) {
            float x = row[i][s * 3], y = row[i][s * 3 + 1], z = row[i][s * 3 + 2], e = 0.12f + i * 0.01f;
            float nx = height(x - e, z) - height(x + e, z), nz = height(x, z - e) - height(x, z + e), l = M4.len(nx, 2 * e, nz);
            m.vert(x, y, z, nx / l, 2 * e / l, nz / l);
        }
        for (int i = 0; i < rings; i++) for (int s = 0; s < seg; s++) {
            int o = first + i * (seg + 1) + s;
            m.tri(o, o + 1, o + seg + 1);
            m.tri(o + 1, o + seg + 2, o + seg + 1);
        }
        // Rochers, arches, cristaux, vestiges
        for (int i = 0; i < 46; i++) {
            double a = r.nextDouble() * Math.PI * 2;
            float d = 7.5f + r.nextFloat() * 9, x = (float) Math.cos(a) * d, z = (float) Math.sin(a) * d, s = 0.15f + r.nextFloat() * r.nextFloat() * 1.3f;
            m.mat(4).color(0x8A4E30).push().at(x, height(x, z) + s * 0.25f, z).ry(r.nextInt(360)).rx(r.nextInt(30)).sc(1, 0.7f, 1.2f).sphere(s, 9, 6).pop();
        }
        for (int k = 0; k < 2; k++) {
            m.push().at(k == 0 ? -9 : 6, 0, k == 0 ? -17 : -24).ry(k == 0 ? 25 : -15);
            float px = 0, py = 0;
            for (int i = 0; i <= 14; i++) {
                double a = Math.PI * i / 14;
                float x = (float) -Math.cos(a) * 5.5f, y = (float) Math.sin(a) * 8;
                if (i > 0) m.mat(4).color(0x96563A).rod(px, py, 0, x, y, 0, 1.25f - 0.5f * (float) Math.sin(a), 1.2f - 0.5f * (float) Math.sin(a), 10);
                px = x;
                py = y;
            }
            m.pop();
        }
        for (int i = 0; i < 17; i++) {
            double a = r.nextDouble() * Math.PI * 2;
            float d = 9 + r.nextFloat() * 5, x = (float) Math.cos(a) * d, z = (float) Math.sin(a) * d;
            m.push().at(x, height(x, z) - 0.1f, z).ry(r.nextInt(360));
            for (int k = 0; k < 4 + r.nextInt(4); k++) {
                float h = 0.35f + r.nextFloat() * 1.3f;
                m.mat(0.9f).glow(i % 2 == 0 ? 0x40E0D0 : 0xB060FF, 0.55f).push().ry(k * 67).rx(14 + r.nextInt(26)).at(0, h * 0.42f, 0).lathe(6, 0.02f, -h / 2, h * 0.13f, -h * 0.2f, h * 0.11f, h * 0.25f, 0, h / 2).pop();
            }
            m.pop();
        }
        // Balises de piste : repères d'échelle et de distance
        for (int i = 0; i < 8; i++) {
            double a = i * Math.PI / 4 + 0.2;
            float x = (float) Math.sin(a) * 8.2f, z = (float) -Math.cos(a) * 8.2f;
            m.mat(0.6f).color(0x4A4E58).push().at(x, 0.3f, z).cyl(0.09f, 0.05f, 0.6f, 10).pop();
            m.glow(0xFFC060, 2).push().at(x, 0.64f, z).sphere(0.055f, 12, 8).pop();
        }
    }

    private static void foundry(Mesh m, Random r) {
        // Plateforme ronde au-dessus de la lave
        floor(m, 12.5f, 6, 0x3C3A40);
        m.mat(0.6f).color(0x55525A).push().at(0, -0.5f, 0).lathe(72, 12.5f, -0.6f, 12.9f, -0.2f, 12.9f, 0.42f, 12.5f, 0.5f).pop();
        m.glow(0xFF7020, 1.2f).push().at(0, 0.02f, 0).torus(12.62f, 0.06f, 72, 6).pop();
        for (int i = 0; i < 36; i++) if (i % 9 != 0) {
            m.push().ry(i * 10).at(0, 0, -12.4f);
            m.mat(0.7f).color(0x7A7680).rod(0, 0, 0, 0, 1.05f, 0, 0.035f, 0.03f, 8);
            m.rod(-1.08f, 1.05f, 0.05f, 1.08f, 1.05f, 0.05f, 0.03f, 0.03f, 8);
            m.rod(-1.08f, 0.55f, 0.05f, 1.08f, 0.55f, 0.05f, 0.02f, 0.02f, 8);
            m.pop();
        }
        // Lac de lave
        m.mat(5).glow(0xFF5010, 0.01f);
        int seg = 64;
        float[] rad = {11, 18, 28, 42, 70};
        for (int i = 0; i + 1 < rad.length; i++) for (int s = 0; s < seg; s++) {
            double a0 = 2 * Math.PI * s / seg, a1 = 2 * Math.PI * (s + 1) / seg;
            float c0 = (float) Math.cos(a0), s0 = (float) Math.sin(a0), c1 = (float) Math.cos(a1), s1 = (float) Math.sin(a1);
            m.face(c0 * rad[i], -5, s0 * rad[i], c1 * rad[i], -5, s1 * rad[i], c1 * rad[i + 1], -5, s1 * rad[i + 1], c0 * rad[i + 1], -5, s0 * rad[i + 1]);
        }
        // Piliers colossaux, passerelles, fours, chaînes
        for (int i = 0; i < 12; i++) {
            float az = i * 30 + 10, d = i % 2 == 0 ? 20 : 31;
            m.push().ry(-az).at(0, -6, -d);
            m.mat(0.5f).color(0x4A464E).push().at(0, 17, 0).box(3, 36, 3, 0.3f).pop();
            for (int k = 0; k < 8; k++) m.color(0x65606A).push().at(0, 2 + k * 4.2f, 0).box(3.5f, 0.6f, 3.5f, 0.12f).pop();
            for (int k = 0; k < 5; k++) m.glow(0xFF6A20, 1.7f).push().at(0, 7 + k * 4.2f, 1.53f).box(0.9f, 1.6f, 0.06f, 0.015f).pop();
            m.color(0x3A3840).push().at(0, 14, 1.5f).greeble(2.6f, 14, 0.4f, 22, i).pop();
            m.pop();
        }
        for (int i = 0; i < 6; i++) {
            m.push().ry(i * 60 + 25).at(0, 7.5f + (i % 3) * 1.6f, -19);
            m.mat(0.6f).color(0x55525A).box(26, 0.35f, 2, 0.06f);
            m.color(0x7A7680).push().at(0, 1, 0.9f).box(26, 0.06f, 0.06f, 0.01f).pop();
            for (int k = -6; k <= 6; k++) m.push().at(k * 2, 0.5f, 0.9f).box(0.05f, 1, 0.05f, 0.01f).pop();
            m.pop();
        }
        for (int i = 0; i < 4; i++) {
            float az = i * 90 + 45;
            m.push().ry(-az).at(0, -5, -17);
            m.mat(0.55f).color(0x514A4E).lathe(32, 3.4f, 0, 3.1f, 4, 2.2f, 7, 1.6f, 9, 1.6f, 17);
            for (int k = 0; k < 5; k++) m.color(0x6E666C).push().at(0, 1 + k * 1.7f, 0).torus(3.45f - k * 0.3f, 0.14f, 40, 8).pop();
            m.glow(0xFF9030, 3).push().at(0, 4.2f, 2.75f).rx(-10).box(1.5f, 1.1f, 0.7f, 0.2f).pop();
            m.pop();
        }
        for (int i = 0; i < 9; i++) {
            double a = i * Math.PI * 2 / 9 + 0.3;
            float x = (float) Math.cos(a) * 14.5f, z = (float) Math.sin(a) * 14.5f;
            for (int k = 0; k < 22; k++) m.mat(0.7f).color(0x5E5A64).push().at(x, 1.5f + k * 0.62f, z).ry(k % 2 * 90).rx(90).sc(0.6f, 1, 1).torus(0.3f, 0.06f, 14, 6).pop();
            m.color(0x3A3840).push().at(x, 0.9f, z).box(0.7f, 0.9f, 0.7f, 0.1f).pop();
        }
        // Corps inachevés suspendus : rappel du lieu
        for (int i = 0; i < 8; i++) {
            float az = i * 45 + 20;
            m.push().ry(-az).at(0, 2.4f + (i % 3) * 0.5f, -13.9f);
            m.mat(0.7f).color(0x6E6A74).rod(0, 1, 0, 0, 9, 0, 0.04f, 0.04f, 8);
            m.color(0x3A3E48).push().at(0, 0.35f, 0).sc(1, 1.25f, 0.7f).sphere(0.26f, 16, 12).pop();
            m.color(0x8E94A0).push().at(0, 0.8f, 0).sphere(0.12f, 14, 10).pop();
            for (int s = -1; s <= 1; s += 2) {
                m.color(0x5A606C).rod(s * 0.28f, 0.5f, 0, s * 0.34f, 0, 0.03f, 0.05f, 0.035f, 8);
                m.rod(s * 0.11f, 0.05f, 0, s * 0.13f, -0.7f, 0, 0.06f, 0.035f, 8);
            }
            m.glow(0xFF8040, 1.4f).push().at(0, 0.42f, 0.18f).sphere(0.05f, 10, 8).pop();
            m.pop();
        }
    }
}
