package org.opengvr.exo;

import java.util.Random;

/**
 * Mélangeur logiciel : sources placées dans l'espace (retard et écart de niveau entre les oreilles,
 * son assourdi derrière), musique qui suit la tension du combat, voix, ambiance. Java pur.
 */
final class Mixer {
    static final int EFFECTS = 0, MUSIC = 1, VOICE = 2, AMBIENCE = 3;
    final float[][] bank = new float[Synth.COUNT][];
    /** Volumes 0..1. */
    volatile float volEffects = 1, volMusic = 0.6f, volVoice = 1, volAmbience = 0.6f, master = 1;
    volatile boolean spatial = true;

    private static class V {
        float[] s;
        double pos, step;
        float x, y, z, gain, lp;
        boolean on, world, loop;
        int bus, age, id, delayStart;
        // État par oreille : gain, filtre
        float gl, gr, fl, fr;
        double dl, dr;
    }

    private final V[] v = new V[44];
    private final float[] head = {1, 0, 0, 0, 1, 0, 0, 0, 1};
    private float pitch = 1, duck = 1;
    private int counter;

    Mixer() {
        for (int i = 0; i < v.length; i++) v[i] = new V();
    }

    void load() {
        for (int i = 0; i < Synth.COUNT; i++) if (bank[i] == null) bank[i] = Synth.make(i);
    }

    synchronized void head(float[] h, float timeScale) {
        System.arraycopy(h, 0, head, 0, 9);
        pitch = 0.62f + 0.38f * M4.clamp(timeScale, 0, 1);
    }

    /** Joue un son ; world : placé dans la scène, sinon au centre. */
    synchronized void play(int id, float x, float y, float z, boolean world, float gain, float rate, int bus, int delay) {
        float[] s = id >= 0 && id < bank.length ? bank[id] : null;
        if (s == null || gain <= 0.002f) return;
        play(s, id, x, y, z, world, gain, rate, bus, delay, false);
    }

    synchronized void play(float[] s, int id, float x, float y, float z, boolean world, float gain, float rate, int bus, int delay, boolean loop) {
        V b = null;
        int same = 0;
        for (V q : v) {
            if (!q.on) {
                if (b == null || b.on) b = q;
            } else {
                if (q.id == id && q.bus == EFFECTS) same++;
                if (b == null || b.on && q.age < b.age && !q.loop && q.bus != VOICE) b = q;
            }
        }
        if (same > 6 && bus == EFFECTS || b == null) return;
        b.s = s;
        b.id = id;
        b.pos = 0;
        b.step = rate;
        b.x = x;
        b.y = y;
        b.z = z;
        b.world = world;
        b.gain = gain;
        b.bus = bus;
        b.age = counter++;
        b.delayStart = delay;
        b.loop = loop;
        b.fl = b.fr = 0;
        b.dl = b.dr = 0;
        target(b);
        b.gl = tl;
        b.gr = tr;
        b.dl = tdl;
        b.dr = tdr;
        b.lp = tlp;
        b.on = true;
    }

    synchronized void stop(int bus) {
        for (V q : v) if (q.bus == bus) q.on = false;
    }

    synchronized boolean busy(int bus) {
        for (V q : v) if (q.on && q.bus == bus) return true;
        return false;
    }

    private float tl, tr, tlp;
    private double tdl, tdr;

    private void target(V q) {
        if (!q.world || !spatial) {
            float at = q.world ? 1 / (1 + 0.16f * M4.len(q.x, q.y, q.z)) : 1;
            tl = tr = 0.75f * q.gain * at;
            tdl = tdr = 0;
            tlp = 1;
            return;
        }
        float hx = head[0] * q.x + head[3] * q.y + head[6] * q.z, hy = head[1] * q.x + head[4] * q.y + head[7] * q.z, hz = head[2] * q.x + head[5] * q.y + head[8] * q.z;
        float d = Math.max(0.3f, M4.len(hx, hy, hz)), s = hx / d, back = Math.max(0, hz / d);
        float at = q.gain / (1 + 0.16f * d);
        tl = at * (float) Math.sqrt(0.5 * (1 - 0.82 * s));
        tr = at * (float) Math.sqrt(0.5 * (1 + 0.82 * s));
        double itd = 0.00062 * Synth.RATE * s;
        tdl = Math.max(0, itd);
        tdr = Math.max(0, -itd);
        tlp = M4.clamp(1 - 0.72f * back - 0.012f * d, 0.12f, 1);
    }

    /** Rend n échantillons stéréo entrelacés. */
    synchronized void render(float[] out, int n) {
        java.util.Arrays.fill(out, 0, n * 2, 0);
        sequence(n);
        boolean talk = false;
        for (V q : v) talk |= q.on && q.bus == VOICE;
        duck += ((talk ? 0.45f : 1) - duck) * 0.08f;
        for (V q : v) {
            if (!q.on) continue;
            target(q);
            float bus = q.bus == EFFECTS ? volEffects : q.bus == MUSIC ? volMusic * duck : q.bus == VOICE ? volVoice : volAmbience * duck;
            float gl = tl * bus, gr = tr * bus, sl = (gl - q.gl) / n, sr = (gr - q.gr) / n;
            double sdl = (tdl - q.dl) / n, sdr = (tdr - q.dr) / n;
            float lp = tlp;
            double step = q.step * (q.bus == EFFECTS && q.world ? pitch : q.bus == MUSIC ? 0.5 + 0.5 * pitch : 1);
            float[] s = q.s;
            for (int i = 0; i < n; i++) {
                if (q.delayStart > 0) {
                    q.delayStart--;
                    continue;
                }
                double p = q.pos;
                if (p >= s.length - 2) {
                    if (q.loop) p = q.pos = p - (s.length - 2);
                    else {
                        q.on = false;
                        break;
                    }
                }
                q.gl += sl;
                q.gr += sr;
                q.dl += sdl;
                q.dr += sdr;
                float a = at(s, p - q.dl), b = at(s, p - q.dr);
                q.fl += (a - q.fl) * lp;
                q.fr += (b - q.fr) * lp;
                out[i * 2] += q.fl * q.gl;
                out[i * 2 + 1] += q.fr * q.gr;
                q.pos += step;
            }
            q.gl = gl;
            q.gr = gr;
            q.dl = tdl;
            q.dr = tdr;
        }
        for (int i = 0; i < n * 2; i++) {
            float x = out[i] * master;
            out[i] = x > 0.7f ? 0.7f + 0.3f * (float) Math.tanh((x - 0.7f) / 0.3f) : x < -0.7f ? -0.7f + 0.3f * (float) Math.tanh((x + 0.7f) / 0.3f) : x;
        }
    }

    private static float at(float[] s, double p) {
        if (p < 0) return 0;
        int i = (int) p;
        float f = (float) (p - i);
        return i + 1 < s.length ? s[i] + (s[i + 1] - s[i]) * f : 0;
    }

    // --- Musique : séquenceur à la double croche, couches ajoutées selon la tension ---

    /** 0 silence, 1 menu, 2 combat, 3 chef. */
    volatile int musicMode = 0;
    volatile int musicKey = 0;
    volatile float tension;
    private float level;
    private int stepLeft, stepN;
    private final Random rnd = new Random(5);
    // Degrés (demi-tons) de la basse par mesure, gamme mineure
    private static final int[][] ROOTS = {{0, 0, -4, -2}, {0, -5, -4, -7}, {0, 3, -2, -4}, {0, 1, 0, -2}};
    private static final int[] SCALE = {0, 3, 5, 7, 10, 12, 15, 17};
    private static final float[] KEY = {0, -3, 2, -5};

    private void sequence(int n) {
        if (musicMode == 0 || bank[Synth.PAD] == null) return;
        level += (tension - level) * 0.012f;
        stepLeft -= n;
        if (stepLeft > 0) return;
        double bpm = musicMode == 1 ? 84 : musicMode == 3 ? 136 : 122;
        int len = (int) (Synth.RATE * 60 / bpm / 4 / (0.5 + 0.5 * pitch));
        int late = -stepLeft;
        stepLeft += len;
        int bar = stepN / 16 % 4, st = stepN % 16, k = musicKey & 3;
        int root = ROOTS[musicMode == 3 ? 3 : k][bar];
        float key = KEY[k];
        float t = musicMode == 1 ? 0 : musicMode == 3 ? Math.max(0.75f, level) : level;
        int dl = Math.max(0, n - late);
        if (st == 0) note(Synth.PAD, key + root, musicMode == 1 ? 0.55f : 0.42f, dl);
        if (musicMode == 1) {
            if (st % 4 == 0 && rnd.nextInt(3) > 0) note(Synth.PLUCK, key + root + SCALE[rnd.nextInt(8)], 0.2f, dl);
            stepN++;
            return;
        }
        if (t > 0.05f && (st % 4 == 0 || t > 0.35f && st % 2 == 0 && st != 6 || t > 0.7f && st % 4 == 3)) note(Synth.BASS, key + root + (st % 8 == 6 ? 12 : 0), 0.5f, dl);
        if (t > 0.18f) {
            if (st == 0 || st == 8 || t > 0.5f && (st == 4 || st == 12) || t > 0.6f && st == 10) note(Synth.KICK, 0, 0.62f, dl);
            if (st % 2 == 0 || t > 0.6f) note(Synth.HAT, rnd.nextFloat() - 0.5f, st % 4 == 2 ? 0.3f : 0.16f, dl);
        }
        if (t > 0.38f && (st == 4 || st == 12)) note(Synth.SNARE, 0, 0.42f, dl);
        if (t > 0.5f) {
            int[] arp = {0, 3, 7, 10, 12, 10, 7, 3};
            note(Synth.PLUCK, key + root + arp[(st + bar * 3) % 8], 0.15f + 0.1f * t, dl);
        }
        if (musicMode == 3 && (st == 0 || st == 6 || st == 11)) note(Synth.STAB, key + root, 0.3f, dl);
        if (bar == 3 && st >= 12 && t > 0.4f) note(Synth.TOM, (12 - st) * 2, 0.4f, dl);
        stepN++;
    }

    private void note(int id, float semi, float gain, int delay) {
        float[] s = bank[id];
        if (s != null) play(s, id, 0, 0, 0, false, gain, (float) Math.pow(2, semi / 12), MUSIC, delay, false);
    }

    void restartMusic() {
        stepN = 0;
        stepLeft = 0;
        level = 0;
    }
}
