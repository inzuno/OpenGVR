package org.opengvr.exo;

/** Matrices 4x4 en colonnes (comme OpenGL), en Java pur : la simulation tourne aussi hors d'Android. */
final class M4 {
    private M4() {
    }

    static float[] identity() {
        float[] m = new float[16];
        m[0] = m[5] = m[10] = m[15] = 1;
        return m;
    }

    static void setIdentity(float[] m) {
        java.util.Arrays.fill(m, 0);
        m[0] = m[5] = m[10] = m[15] = 1;
    }

    /** r = a × b (r différent de a et b). */
    static void mul(float[] r, float[] a, float[] b) {
        for (int c = 0; c < 4; c++) {
            float x = b[c * 4], y = b[c * 4 + 1], z = b[c * 4 + 2], w = b[c * 4 + 3];
            r[c * 4] = a[0] * x + a[4] * y + a[8] * z + a[12] * w;
            r[c * 4 + 1] = a[1] * x + a[5] * y + a[9] * z + a[13] * w;
            r[c * 4 + 2] = a[2] * x + a[6] * y + a[10] * z + a[14] * w;
            r[c * 4 + 3] = a[3] * x + a[7] * y + a[11] * z + a[15] * w;
        }
    }

    /** m = m × translation. */
    static void translate(float[] m, float x, float y, float z) {
        for (int i = 0; i < 4; i++) {
            m[12 + i] += m[i] * x + m[4 + i] * y + m[8 + i] * z;
        }
    }

    static void scale(float[] m, float x, float y, float z) {
        for (int i = 0; i < 4; i++) {
            m[i] *= x;
            m[4 + i] *= y;
            m[8 + i] *= z;
        }
    }

    private static void rot(float[] m, int a, int b, float rad) {
        float c = (float) Math.cos(rad), s = (float) Math.sin(rad);
        for (int i = 0; i < 4; i++) {
            float p = m[a + i], q = m[b + i];
            m[a + i] = c * p + s * q;
            m[b + i] = c * q - s * p;
        }
    }

    static void rotX(float[] m, float rad) {
        if (rad != 0) rot(m, 4, 8, rad);
    }

    static void rotY(float[] m, float rad) {
        if (rad != 0) rot(m, 8, 0, rad);
    }

    static void rotZ(float[] m, float rad) {
        if (rad != 0) rot(m, 0, 4, rad);
    }

    static void point(float[] m, float x, float y, float z, float[] out) {
        out[0] = m[0] * x + m[4] * y + m[8] * z + m[12];
        out[1] = m[1] * x + m[5] * y + m[9] * z + m[13];
        out[2] = m[2] * x + m[6] * y + m[10] * z + m[14];
    }

    static void dir(float[] m, float x, float y, float z, float[] out) {
        out[0] = m[0] * x + m[4] * y + m[8] * z;
        out[1] = m[1] * x + m[5] * y + m[9] * z;
        out[2] = m[2] * x + m[6] * y + m[10] * z;
    }

    static float len(float x, float y, float z) {
        return (float) Math.sqrt(x * x + y * y + z * z);
    }

    static void norm(float[] v) {
        float l = len(v[0], v[1], v[2]);
        if (l > 1e-9f) {
            v[0] /= l;
            v[1] /= l;
            v[2] /= l;
        }
    }

    /** Matrice dont l'axe -z pointe vers dir (y vers le haut autant que possible), à la position donnée. */
    static void look(float[] m, float px, float py, float pz, float dx, float dy, float dz) {
        float l = len(dx, dy, dz);
        float zx = -dx / l, zy = -dy / l, zz = -dz / l;
        float ux = 0, uy = 1, uz = 0;
        if (Math.abs(zy) > 0.98f) {
            uy = 0;
            uz = zy > 0 ? -1 : 1;
        }
        float xx = uy * zz - uz * zy, xy = uz * zx - ux * zz, xz = ux * zy - uy * zx;
        l = len(xx, xy, xz);
        xx /= l;
        xy /= l;
        xz /= l;
        m[0] = xx; m[1] = xy; m[2] = xz; m[3] = 0;
        m[4] = zy * xz - zz * xy; m[5] = zz * xx - zx * xz; m[6] = zx * xy - zy * xx; m[7] = 0;
        m[8] = zx; m[9] = zy; m[10] = zz; m[11] = 0;
        m[12] = px; m[13] = py; m[14] = pz; m[15] = 1;
    }

    static float clamp(float v, float a, float b) {
        return v < a ? a : v > b ? b : v;
    }

    static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }

    static float smooth(float a, float b, float x) {
        float t = clamp((x - a) / (b - a), 0, 1);
        return t * t * (3 - 2 * t);
    }

    /** Écart d'angle ramené entre -π et π. */
    static float wrap(float a) {
        while (a > Math.PI) a -= 2 * (float) Math.PI;
        while (a < -Math.PI) a += 2 * (float) Math.PI;
        return a;
    }
}
