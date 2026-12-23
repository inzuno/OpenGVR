package org.opengvr.exo;

import java.util.Arrays;
import java.util.Random;

/**
 * Atelier de modélisation « surface dure » : tous les modèles du jeu (ennemis, armes, casque,
 * décors) sont construits par le code à partir de pièces chanfreinées, sans fichier 3D.
 *
 * Sommet = position (3), normale (3), couleur + émission (4), os (1), matière (1).
 */
class Mesh {
    static final int STRIDE = 12;
    float[] v = new float[STRIDE * 1024];
    int n;                 // sommets
    int[] idx = new int[4096];
    int ni;

    private float[] m = M4.identity();
    private final java.util.ArrayDeque<float[]> stack = new java.util.ArrayDeque<>();
    float r = 1, g = 1, b = 1, glow = 0, bone = 0, mat = 0;

    // --- État ---

    Mesh push() {
        stack.push(m.clone());
        return this;
    }

    Mesh pop() {
        m = stack.pop();
        return this;
    }

    Mesh at(float x, float y, float z) {
        M4.translate(m, x, y, z);
        return this;
    }

    Mesh rx(float deg) {
        M4.rotX(m, (float) Math.toRadians(deg));
        return this;
    }

    Mesh ry(float deg) {
        M4.rotY(m, (float) Math.toRadians(deg));
        return this;
    }

    Mesh rz(float deg) {
        M4.rotZ(m, (float) Math.toRadians(deg));
        return this;
    }

    Mesh sc(float x, float y, float z) {
        M4.scale(m, x, y, z);
        return this;
    }

    Mesh color(int rgb) {
        r = ((rgb >> 16) & 255) / 255f;
        g = ((rgb >> 8) & 255) / 255f;
        b = (rgb & 255) / 255f;
        glow = 0;
        return this;
    }

    Mesh glow(int rgb, float k) {
        color(rgb);
        glow = k;
        return this;
    }

    Mesh bone(int i) {
        bone = i;
        return this;
    }

    Mesh mat(float k) {
        mat = k;
        return this;
    }

    // --- Bas niveau ---

    private final float[] p = new float[3], q = new float[3];

    int vert(float x, float y, float z, float nx, float ny, float nz) {
        if ((n + 1) * STRIDE > v.length) {
            v = Arrays.copyOf(v, v.length * 2);
        }
        M4.point(m, x, y, z, p);
        // Normale : cofacteurs de la partie 3x3 (exact même avec une échelle non uniforme)
        float cx = (m[5] * m[10] - m[6] * m[9]) * nx + (m[9] * m[2] - m[10] * m[1]) * ny + (m[1] * m[6] - m[2] * m[5]) * nz;
        float cy = (m[6] * m[8] - m[4] * m[10]) * nx + (m[10] * m[0] - m[8] * m[2]) * ny + (m[2] * m[4] - m[0] * m[6]) * nz;
        float cz = (m[4] * m[9] - m[5] * m[8]) * nx + (m[8] * m[1] - m[9] * m[0]) * ny + (m[0] * m[5] - m[1] * m[4]) * nz;
        float det = m[0] * (m[5] * m[10] - m[6] * m[9]) - m[4] * (m[1] * m[10] - m[2] * m[9]) + m[8] * (m[1] * m[6] - m[2] * m[5]);
        float l = M4.len(cx, cy, cz);
        if (l < 1e-12f) l = 1;
        if (det < 0) l = -l;
        int o = n * STRIDE;
        v[o] = p[0]; v[o + 1] = p[1]; v[o + 2] = p[2];
        v[o + 3] = cx / l; v[o + 4] = cy / l; v[o + 5] = cz / l;
        v[o + 6] = r; v[o + 7] = g; v[o + 8] = b; v[o + 9] = glow;
        v[o + 10] = bone; v[o + 11] = mat;
        return n++;
    }

    void tri(int a, int c, int d) {
        if (ni + 3 > idx.length) {
            idx = Arrays.copyOf(idx, idx.length * 2);
        }
        // Miroir (déterminant négatif) : le sens des triangles est inversé pour garder l'extérieur visible
        float det = m[0] * (m[5] * m[10] - m[6] * m[9]) - m[4] * (m[1] * m[10] - m[2] * m[9]) + m[8] * (m[1] * m[6] - m[2] * m[5]);
        idx[ni++] = a;
        idx[ni++] = det < 0 ? d : c;
        idx[ni++] = det < 0 ? c : d;
    }

    /** Facette plane (polygone convexe, sommets dans le sens direct vu de l'extérieur). */
    void face(float... xyz) {
        int k = xyz.length / 3;
        float ax = xyz[3] - xyz[0], ay = xyz[4] - xyz[1], az = xyz[5] - xyz[2];
        float bx = xyz[(k - 1) * 3] - xyz[0], by = xyz[(k - 1) * 3 + 1] - xyz[1], bz = xyz[(k - 1) * 3 + 2] - xyz[2];
        float nx = ay * bz - az * by, ny = az * bx - ax * bz, nz = ax * by - ay * bx;
        float l = M4.len(nx, ny, nz);
        if (l < 1e-12f) return;
        int first = n;
        for (int i = 0; i < k; i++) {
            vert(xyz[i * 3], xyz[i * 3 + 1], xyz[i * 3 + 2], nx / l, ny / l, nz / l);
        }
        for (int i = 1; i + 1 < k; i++) {
            tri(first, first + i, first + i + 1);
        }
    }

    // --- Pièces ---

    Mesh box(float w, float h, float d) {
        return box(w, h, d, Math.min(w, Math.min(h, d)) * 0.12f);
    }

    /** Boîte chanfreinée centrée. */
    Mesh box(float w, float h, float d, float c) {
        float x = w / 2, y = h / 2, z = d / 2, X = x - c, Y = y - c, Z = z - c;
        face(-X, -Y, z, X, -Y, z, X, Y, z, -X, Y, z);
        face(X, -Y, -z, -X, -Y, -z, -X, Y, -z, X, Y, -z);
        face(x, -Y, Z, x, -Y, -Z, x, Y, -Z, x, Y, Z);
        face(-x, -Y, -Z, -x, -Y, Z, -x, Y, Z, -x, Y, -Z);
        face(-X, y, Z, X, y, Z, X, y, -Z, -X, y, -Z);
        face(-X, -y, -Z, X, -y, -Z, X, -y, Z, -X, -y, Z);
        if (c > 0) {
            for (int sx = -1; sx <= 1; sx += 2) {
                for (int sy = -1; sy <= 1; sy += 2) {
                    quadOut(sx * X, sy * y, -Z, sx * X, sy * y, Z, sx * x, sy * Y, Z, sx * x, sy * Y, -Z);
                    quadOut(-X, sx * y, sy * Z, X, sx * y, sy * Z, X, sx * Y, sy * z, -X, sx * Y, sy * z);
                    quadOut(sx * X, -Y, sy * z, sx * X, Y, sy * z, sx * x, Y, sy * Z, sx * x, -Y, sy * Z);
                    for (int sz = -1; sz <= 1; sz += 2) {
                        triOut(sx * X, sy * y, sz * Z, sx * x, sy * Y, sz * Z, sx * X, sy * Y, sz * z);
                    }
                }
            }
        }
        return this;
    }

    private void quadOut(float... f) {
        orient(f);
    }

    private void triOut(float... f) {
        orient(f);
    }

    /** Oriente la facette vers l'extérieur (pièce convexe contenant l'origine). */
    private void orient(float[] f) {
        float ax = f[3] - f[0], ay = f[4] - f[1], az = f[5] - f[2], bx = f[6] - f[0], by = f[7] - f[1], bz = f[8] - f[2];
        float nx = ay * bz - az * by, ny = az * bx - ax * bz, nz = ax * by - ay * bx;
        if (nx * f[0] + ny * f[1] + nz * f[2] < 0) {
            int k = f.length / 3;
            float[] g2 = new float[f.length];
            for (int i = 0; i < k; i++) {
                System.arraycopy(f, (k - 1 - i) * 3, g2, i * 3, 3);
            }
            face(g2);
        } else {
            face(f);
        }
    }

    /** Tronc de pyramide centré : base (w1,d1) en bas, sommet (w2,d2) en haut, décalé de (ox, oz). */
    Mesh wedge(float w1, float d1, float w2, float d2, float h, float ox, float oz) {
        float a = w1 / 2, c = d1 / 2, e = w2 / 2, f = d2 / 2, y = h / 2;
        face(-a, -y, c, a, -y, c, e + ox, y, f + oz, -e + ox, y, f + oz);
        face(a, -y, -c, -a, -y, -c, -e + ox, y, -f + oz, e + ox, y, -f + oz);
        face(a, -y, c, a, -y, -c, e + ox, y, -f + oz, e + ox, y, f + oz);
        face(-a, -y, -c, -a, -y, c, -e + ox, y, f + oz, -e + ox, y, -f + oz);
        if (e > 0 && f > 0) face(-e + ox, y, f + oz, e + ox, y, f + oz, e + ox, y, -f + oz, -e + ox, y, -f + oz);
        face(-a, -y, -c, a, -y, -c, a, -y, c, -a, -y, c);
        return this;
    }

    /** Solide de révolution autour de y : profil {rayon, hauteur}... de bas en haut ; arêtes vives si l'angle est fort. */
    Mesh lathe(int seg, float... prof) {
        int k = prof.length / 2;
        for (int i = 0; i + 1 < k; i++) {
            float r0 = prof[i * 2], y0 = prof[i * 2 + 1], r1 = prof[i * 2 + 2], y1 = prof[i * 2 + 3];
            float[] n0 = profNormal(prof, i, i), n1 = profNormal(prof, i, i + 1);
            int first = n;
            for (int s = 0; s <= seg; s++) {
                double a = 2 * Math.PI * s / seg;
                float c = (float) Math.cos(a), sn = (float) Math.sin(a);
                vert(c * r0, y0, sn * r0, c * n0[0], n0[1], sn * n0[0]);
                vert(c * r1, y1, sn * r1, c * n1[0], n1[1], sn * n1[0]);
            }
            for (int s = 0; s < seg; s++) {
                int o = first + s * 2;
                if (r0 > 1e-6f) tri(o, o + 1, o + 2);
                if (r1 > 1e-6f) tri(o + 1, o + 3, o + 2);
            }
        }
        return this;
    }

    private static float[] segNormal(float[] prof, int i) {
        float dr = prof[i * 2 + 2] - prof[i * 2], dy = prof[i * 2 + 3] - prof[i * 2 + 1];
        float l = (float) Math.hypot(dr, dy);
        return l < 1e-9f ? new float[]{1, 0} : new float[]{dy / l, -dr / l};
    }

    private static float[] profNormal(float[] prof, int segI, int pt) {
        float[] a = segNormal(prof, segI);
        int other = pt == segI ? segI - 1 : segI + 1, k = prof.length / 2;
        if (other >= 0 && other + 1 < k) {
            float[] c = segNormal(prof, other);
            if (a[0] * c[0] + a[1] * c[1] > 0.72f) {
                float x = a[0] + c[0], y = a[1] + c[1], l = (float) Math.hypot(x, y);
                return new float[]{x / l, y / l};
            }
        }
        return a;
    }

    /** Cylindre (ou cône tronqué) le long de y, centré, aux bords chanfreinés. */
    Mesh cyl(float r0, float r1, float h, int seg) {
        float c = Math.min(Math.min(r0, r1), h) * 0.14f, y = h / 2;
        return lathe(seg, 0, -y, r0 - c, -y, r0, -y + c, r1, y - c, r1 - c, y, 0, y);
    }

    Mesh sphere(float rad, int seg, int rings) {
        float[] f = new float[(rings + 1) * 2];
        for (int i = 0; i <= rings; i++) {
            double a = -Math.PI / 2 + Math.PI * i / rings;
            f[i * 2] = i == 0 || i == rings ? 0 : (float) Math.cos(a) * rad;
            f[i * 2 + 1] = (float) Math.sin(a) * rad;
        }
        return lathe(seg, f);
    }

    /** Calotte (dôme) de rayon rad, du haut jusqu'à l'angle deg. */
    Mesh dome(float rad, float deg, int seg, int rings) {
        float[] f = new float[(rings + 1) * 2];
        for (int i = 0; i <= rings; i++) {
            double a = Math.toRadians(90 - deg + deg * i / rings);
            f[i * 2] = i == rings ? 0 : (float) Math.cos(a) * rad;
            f[i * 2 + 1] = (float) Math.sin(a) * rad;
        }
        return lathe(seg, f);
    }

    Mesh torus(float R, float rad, int seg, int sides) {
        return arc(R, rad, 0, 360, seg, sides);
    }

    /** Portion de tore dans le plan xz (angles en degrés). */
    Mesh arc(float R, float rad, float a0, float a1, int seg, int sides) {
        int first = n;
        for (int i = 0; i <= seg; i++) {
            double a = Math.toRadians(a0 + (a1 - a0) * i / seg);
            float c = (float) Math.cos(a), s = (float) Math.sin(a);
            for (int j = 0; j <= sides; j++) {
                double t = 2 * Math.PI * j / sides;
                float ct = (float) Math.cos(t), st = (float) Math.sin(t);
                vert(c * (R + rad * ct), rad * st, s * (R + rad * ct), c * ct, st, s * ct);
            }
        }
        for (int i = 0; i < seg; i++) {
            for (int j = 0; j < sides; j++) {
                int o = first + i * (sides + 1) + j;
                tri(o, o + 1, o + sides + 1);
                tri(o + 1, o + sides + 2, o + sides + 1);
            }
        }
        return this;
    }

    /** Plaque extrudée : contour convexe {x, y}... (sens direct), épaisseur t selon z, chanfrein c. */
    Mesh plate(float t, float c, float... xy) {
        int k = xy.length / 2;
        float cx = 0, cy = 0;
        for (int i = 0; i < k; i++) {
            cx += xy[i * 2] / k;
            cy += xy[i * 2 + 1] / k;
        }
        float[] front = new float[k * 3], back = new float[k * 3];
        float[] in = new float[k * 2];
        for (int i = 0; i < k; i++) {
            float dx = xy[i * 2] - cx, dy = xy[i * 2 + 1] - cy, l = (float) Math.hypot(dx, dy);
            in[i * 2] = xy[i * 2] - dx / l * c;
            in[i * 2 + 1] = xy[i * 2 + 1] - dy / l * c;
            front[i * 3] = in[i * 2];
            front[i * 3 + 1] = in[i * 2 + 1];
            front[i * 3 + 2] = t / 2;
        }
        for (int i = 0; i < k; i++) {
            int j = k - 1 - i;
            back[i * 3] = xy[j * 2];
            back[i * 3 + 1] = xy[j * 2 + 1];
            back[i * 3 + 2] = -t / 2;
        }
        face(front);
        face(back);
        for (int i = 0; i < k; i++) {
            int j = (i + 1) % k;
            float zb = t / 2 - c;
            face(xy[i * 2], xy[i * 2 + 1], zb, xy[j * 2], xy[j * 2 + 1], zb, in[j * 2], in[j * 2 + 1], t / 2, in[i * 2], in[i * 2 + 1], t / 2);
            face(xy[i * 2], xy[i * 2 + 1], -t / 2, xy[j * 2], xy[j * 2 + 1], -t / 2, xy[j * 2], xy[j * 2 + 1], zb, xy[i * 2], xy[i * 2 + 1], zb);
        }
        return this;
    }

    /** Tube entre deux points. */
    Mesh rod(float x0, float y0, float z0, float x1, float y1, float z1, float r0, float r1, int seg) {
        float dx = x1 - x0, dy = y1 - y0, dz = z1 - z0, l = M4.len(dx, dy, dz);
        push().at((x0 + x1) / 2, (y0 + y1) / 2, (z0 + z1) / 2);
        double yaw = Math.atan2(dx, dz), pitch = Math.acos(M4.clamp(dy / l, -1, 1));
        M4.rotY(m, (float) yaw);
        M4.rotX(m, (float) pitch);
        cyl(r0, r1, l, seg);
        return pop();
    }

    /** Câble courbe (Bézier quadratique). */
    Mesh cable(float x0, float y0, float z0, float cx, float cy, float cz, float x1, float y1, float z1, float rad, int parts) {
        float px = x0, py = y0, pz = z0;
        for (int i = 1; i <= parts; i++) {
            float t = (float) i / parts, u = 1 - t;
            float x = u * u * x0 + 2 * u * t * cx + t * t * x1, y = u * u * y0 + 2 * u * t * cy + t * t * y1, z = u * u * z0 + 2 * u * t * cz + t * t * z1;
            rod(px, py, pz, x, y, z, rad, rad, 6);
            px = x;
            py = y;
            pz = z;
        }
        return this;
    }

    /** Petits détails techniques (trappes, boulons, ailettes) répartis sur une face z = 0 de w × h. */
    Mesh greeble(float w, float h, float depth, int count, long seed) {
        Random rnd = new Random(seed);
        float or = r, og = g, ob = b, ogl = glow;
        for (int i = 0; i < count; i++) {
            float gw = w * (0.08f + rnd.nextFloat() * 0.25f), gh = h * (0.06f + rnd.nextFloat() * 0.2f);
            float x = (rnd.nextFloat() - 0.5f) * (w - gw), y = (rnd.nextFloat() - 0.5f) * (h - gh), z = depth * (0.4f + rnd.nextFloat() * 0.6f);
            float k = 0.7f + rnd.nextFloat() * 0.5f;
            r = or * k;
            g = og * k;
            b = ob * k;
            push().at(x, y, z / 2);
            if (rnd.nextInt(4) == 0) {
                rx(90).cyl(Math.min(gw, gh) / 2, Math.min(gw, gh) / 2, z, 8);
            } else {
                box(gw, gh, z);
            }
            pop();
        }
        r = or;
        g = og;
        b = ob;
        glow = ogl;
        return this;
    }

    int triangles() {
        return ni / 3;
    }

    float[] vertices() {
        return Arrays.copyOf(v, n * STRIDE);
    }

    int[] indices() {
        return Arrays.copyOf(idx, ni);
    }
}
