package org.opengvr.exo;

import java.util.Random;

/** Particules et lumières brèves. */
final class Fx {
    private static final int MAX = 900;
    private static final int F = 17;
    // x y z vx vy vz âge vie taille0 taille1 r g b alpha forme freinage gravité
    private final float[] p = new float[MAX * F];
    private int n;
    final Random rnd = new Random();
    float density = 1, floor = -1.6f;

    static class Light {
        float x, y, z, k, r, g, b, decay;
    }

    final Light[] lights = new Light[10];
    private int nextLight;

    Fx() {
        for (int i = 0; i < lights.length; i++) lights[i] = new Light();
    }

    void clear() {
        n = 0;
        for (Light l : lights) l.k = 0;
    }

    void light(float x, float y, float z, int rgb, float k, float decay) {
        Light l = lights[nextLight++ % lights.length];
        l.x = x;
        l.y = y;
        l.z = z;
        l.r = ((rgb >> 16) & 255) / 255f;
        l.g = ((rgb >> 8) & 255) / 255f;
        l.b = (rgb & 255) / 255f;
        l.k = k;
        l.decay = decay;
    }

    void add(int kind, float x, float y, float z, float vx, float vy, float vz, float life, float s0, float s1, int rgb, float bright, float alpha, float drag, float grav) {
        if (n >= MAX) {
            // Plein : la plus ancienne laisse sa place
            System.arraycopy(p, F, p, 0, (MAX - 1) * F);
            n = MAX - 1;
        }
        int o = n++ * F;
        p[o] = x;
        p[o + 1] = y;
        p[o + 2] = z;
        p[o + 3] = vx;
        p[o + 4] = vy;
        p[o + 5] = vz;
        p[o + 6] = 0;
        p[o + 7] = life;
        p[o + 8] = s0;
        p[o + 9] = s1;
        p[o + 10] = ((rgb >> 16) & 255) / 255f * bright;
        p[o + 11] = ((rgb >> 8) & 255) / 255f * bright;
        p[o + 12] = (rgb & 255) / 255f * bright;
        p[o + 13] = alpha;
        p[o + 14] = kind + rnd.nextFloat() * 0.9f;
        p[o + 15] = drag;
        p[o + 16] = grav;
    }

    float r(float a) {
        return (rnd.nextFloat() * 2 - 1) * a;
    }

    void sparks(float x, float y, float z, int count, float speed, int rgb, float size, float life) {
        count = Math.round(count * density);
        for (int i = 0; i < count; i++) {
            float a = r(1), b = r(1), c = r(1), l = Math.max(0.1f, M4.len(a, b, c)), s = speed * (0.35f + rnd.nextFloat() * 0.8f) / l;
            add(Gfx.SPARK, x, y, z, a * s, b * s + speed * 0.2f, c * s, life * (0.5f + rnd.nextFloat()), size, size * 0.4f, rgb, 1.6f, 0, 1.6f, 6.5f);
        }
    }

    void smoke(float x, float y, float z, int count, float spread, float size, int rgb, float alpha, float life) {
        count = Math.max(1, Math.round(count * density));
        for (int i = 0; i < count; i++) {
            add(Gfx.SMOKE, x + r(spread * 0.4f), y + r(spread * 0.4f), z + r(spread * 0.4f), r(spread), 0.25f + rnd.nextFloat() * 0.5f, r(spread),
                    life * (0.7f + rnd.nextFloat() * 0.6f), size * 0.45f, size * (1 + rnd.nextFloat() * 0.6f), rgb, 1, alpha, 1.8f, -0.25f);
        }
    }

    void ring(float x, float y, float z, float s0, float s1, int rgb, float life) {
        add(Gfx.RING, x, y, z, 0, 0, 0, life, s0, s1, rgb, 1.3f, 0, 0, 0);
    }

    void glow(float x, float y, float z, float s, int rgb, float life, float bright) {
        add(Gfx.GLOW, x, y, z, 0, 0, 0, life, s, s * 1.35f, rgb, bright, 0, 0, 0);
    }

    void flare(float x, float y, float z, float s, int rgb, float life) {
        add(Gfx.FLARE, x, y, z, 0, 0, 0, life, s * 0.7f, s, rgb, 1.5f, 0, 0, 0);
    }

    void update(float dt) {
        int w = 0;
        for (int i = 0; i < n; i++) {
            int o = i * F;
            p[o + 6] += dt;
            if (p[o + 6] >= p[o + 7]) continue;
            float k = Math.max(0, 1 - p[o + 15] * dt);
            p[o + 3] *= k;
            p[o + 4] = p[o + 4] * k - p[o + 16] * dt;
            p[o + 5] *= k;
            p[o] += p[o + 3] * dt;
            p[o + 1] += p[o + 4] * dt;
            p[o + 2] += p[o + 5] * dt;
            if (p[o + 1] < floor && p[o + 4] < 0 && p[o + 16] > 0) {
                p[o + 1] = floor;
                p[o + 4] *= -0.35f;
            }
            if (w != i) System.arraycopy(p, o, p, w * F, F);
            w++;
        }
        n = w;
        for (Light l : lights) l.k = Math.max(0, l.k - (l.k * 6 + 0.4f) * l.decay * dt);
    }

    private final float[] ax = new float[3], ay = new float[3];

    void draw(Gfx.Batch b, float[] h, float ex, float ey, float ez) {
        // Fumées d'abord (elles couvrent), lumières ensuite
        for (int pass = 0; pass < 2; pass++) for (int i = 0; i < n; i++) {
            int o = i * F, kind = (int) p[o + 14];
            if ((kind == Gfx.SMOKE) != (pass == 0)) continue;
            float t = p[o + 6] / p[o + 7], s = M4.lerp(p[o + 8], p[o + 9], (float) Math.sqrt(t)), f = kind == Gfx.SMOKE ? (1 - t) * M4.smooth(0, 0.12f, t) : 1 - t * t;
            if (kind == Gfx.SPARK) {
                float l = 0.028f, x = p[o], y = p[o + 1], z = p[o + 2];
                float vx = p[o + 3], vy = p[o + 4], vz = p[o + 5], v = M4.len(vx, vy, vz);
                float q = Math.max(s * 1.5f, v * l) / Math.max(0.01f, v);
                b.beam(x - vx * q, y - vy * q, z - vz * q, x + vx * q * 0.2f, y + vy * q * 0.2f, z + vz * q * 0.2f, ex, ey, ez, s * 0.3f, s, p[o + 10] * f, p[o + 11] * f, p[o + 12] * f, 0, Gfx.BEAM);
                continue;
            }
            float roll = kind == Gfx.SMOKE ? p[o + 14] * 7 + t * 0.6f : 0, c = (float) Math.cos(roll) * s, sn = (float) Math.sin(roll) * s;
            for (int k = 0; k < 3; k++) {
                ax[k] = h[k * 3] * c + h[k * 3 + 1] * sn;
                ay[k] = -h[k * 3] * sn + h[k * 3 + 1] * c;
            }
            b.sprite(p[o], p[o + 1], p[o + 2], ax, ay, p[o + 10] * f, p[o + 11] * f, p[o + 12] * f, p[o + 13] * f, p[o + 14]);
        }
    }
}
