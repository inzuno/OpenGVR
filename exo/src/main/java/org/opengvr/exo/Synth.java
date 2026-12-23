package org.opengvr.exo;

import java.util.Random;

/** Tous les bruitages et instruments du jeu, calculés au lancement (aucun fichier son). */
final class Synth {
    static final int RATE = 48000;
    private static final double TAU = Math.PI * 2;

    private Synth() {
    }

    interface F {
        double at(double t);
    }

    static float[] buf(double seconds) {
        return new float[(int) (seconds * RATE)];
    }

    /** Ajoute un oscillateur : fréquence et amplitude selon le temps ; shape 0 sinus, 1 scie adoucie, 2 carré adouci. */
    static void osc(float[] b, double start, double len, F freq, F amp, int shape, double drive) {
        double ph = 0;
        int s = (int) (start * RATE), n = Math.min(b.length - s, (int) (len * RATE));
        for (int i = 0; i < n; i++) {
            double t = (double) i / RATE;
            ph += freq.at(t) / RATE;
            double p = ph - Math.floor(ph), v;
            if (shape == 0) v = Math.sin(p * TAU);
            else if (shape == 1) v = Math.tanh((p * 2 - 1) * 1.6) * (1 - Math.exp(-Math.min(p, 1 - p) * 90));
            else v = Math.tanh(Math.sin(p * TAU) * 5);
            b[s + i] += (float) (Math.tanh(v * drive) / Math.tanh(drive) * amp.at(t));
        }
    }

    /** Bruit filtré (passe-bande simple à fréquence variable). */
    static void noise(float[] b, double start, double len, F cut, double q, F amp, int seed) {
        Random r = new Random(seed);
        double lo = 0, band = 0;
        int s = (int) (start * RATE), n = Math.min(b.length - s, (int) (len * RATE));
        for (int i = 0; i < n; i++) {
            double t = (double) i / RATE, f = 2 * Math.sin(Math.PI * Math.min(0.24, cut.at(t) / RATE));
            for (int k = 0; k < 2; k++) {
                double hi = (r.nextFloat() * 2 - 1) - lo - q * band;
                band += f * hi;
                lo += f * band;
            }
            b[s + i] += (float) (band * amp.at(t));
        }
    }

    /** Tintement métallique : partiels inharmoniques. */
    static void metal(float[] b, double start, double f, double len, double amp) {
        double[] k = {1, 1.483, 1.932, 2.546, 2.63, 3.411, 4.27}, a = {1, 0.7, 0.55, 0.45, 0.4, 0.28, 0.2};
        for (int i = 0; i < k.length; i++) {
            final double d = 5.5 / len * (1 + i * 0.45), am = amp * a[i] * 0.4;
            osc(b, start, len, c(f * k[i]), t -> am * Math.exp(-t * d), 0, 0.5);
        }
    }

    static F c(double v) {
        return t -> v;
    }

    static F exp(double a, double k) {
        return t -> a * Math.exp(-t * k);
    }

    static F sweep(double from, double to, double k) {
        return t -> to + (from - to) * Math.exp(-t * k);
    }

    static float[] finish(float[] b, double level, double tail) {
        // Petite pièce : trois échos courts, puis saturation douce et niveau commun
        if (tail > 0) {
            int[] d = {(int) (0.019 * RATE), (int) (0.031 * RATE), (int) (0.047 * RATE)};
            for (int i = 0; i < b.length; i++) for (int q : d) if (i >= q) b[i] += b[i - q] * tail * 0.33f;
        }
        float m = 1e-6f, dc = 0;
        for (int i = 0; i < b.length; i++) {
            dc += (b[i] - dc) * 0.0008f;
            b[i] = (float) Math.tanh((b[i] - dc) * 1.3);
            m = Math.max(m, Math.abs(b[i]));
        }
        int fade = Math.min(b.length / 4, 900);
        for (int i = 0; i < b.length; i++) {
            float e = i > b.length - fade ? (float) (b.length - i) / fade : i < 24 ? i / 24f : 1;
            b[i] *= level / m * e;
        }
        return b;
    }

    // Numéros des sons
    static final int SHOT = 0, HIT = 6, CRIT = 7, ARMOR = 8, PART = 9, KILL = 10, BOOM = 11, ESHOT = 12, HURT = 13, BREAK = 14, FULL = 15, RELOAD = 16,
            RELOADED = 17, PERFECT = 18, CATCH = 19, THROW = 20, OD_ON = 21, OD_OFF = 22, SALVO = 23, RIFT = 24, RIFT_CLOSE = 25, CHARGE = 26, BEAM = 27, LEAP = 28,
            STEP = 29, PICKUP = 30, COMBO = 31, INTERCEPT = 32, BOSS = 33, WAVE = 34, CLEAR = 35, DEAD = 36, WHOOSH = 37, WALL = 38, SWAP = 39, TARGETED = 40,
            PHASE = 41, STAR = 42, LAND = 43, CLICK = 44, HOVER = 45, HEART = 46, NEEDLE_CHARGE = 47, ESHOT_BIG = 48,
            KICK = 49, SNARE = 50, HAT = 51, BASS = 52, PLUCK = 53, PAD = 54, STAB = 55, TOM = 56, AMB_CITY = 57, AMB_STATION = 58, AMB_CANYON = 59, AMB_FORGE = 60, COUNT = 61;

    static float[] make(int id) {
        float[] b;
        switch (id) {
            case SHOT:
                b = buf(0.34);
                noise(b, 0, 0.1, sweep(5200, 900, 40), 0.7, exp(1.6, 42), 1);
                osc(b, 0, 0.2, sweep(1300, 130, 38), exp(0.9, 20), 1, 1.5);
                osc(b, 0, 0.16, sweep(210, 58, 26), exp(1, 17), 0, 1);
                metal(b, 0.012, 1900, 0.2, 0.18);
                return finish(b, 0.8, 0.35);
            case SHOT + 1:
                b = buf(0.2);
                noise(b, 0, 0.07, sweep(6500, 1500, 60), 0.6, exp(1.3, 55), 2);
                osc(b, 0, 0.12, sweep(900, 170, 55), exp(0.8, 32), 2, 1);
                osc(b, 0, 0.1, sweep(180, 65, 40), exp(0.8, 28), 0, 1);
                return finish(b, 0.62, 0.25);
            case SHOT + 2:
                b = buf(0.75);
                noise(b, 0, 0.4, sweep(3200, 260, 14), 0.6, exp(2.2, 11), 3);
                noise(b, 0, 0.05, c(7000), 0.5, exp(1.4, 70), 4);
                osc(b, 0, 0.5, sweep(165, 38, 13), exp(1.5, 7.5), 0, 2);
                metal(b, 0.33, 900, 0.16, 0.2);
                metal(b, 0.43, 1200, 0.2, 0.22);
                return finish(b, 0.95, 0.5);
            case SHOT + 3:
                b = buf(0.85);
                osc(b, 0, 0.6, sweep(3800, 95, 16), exp(0.9, 7), 1, 2);
                osc(b, 0, 0.7, sweep(2400, 60, 11), exp(0.8, 6), 0, 1);
                noise(b, 0, 0.5, sweep(9000, 700, 9), 0.4, exp(1, 9), 5);
                osc(b, 0, 0.35, sweep(140, 40, 14), exp(1.2, 9), 0, 1.5);
                return finish(b, 0.9, 0.6);
            case SHOT + 4:
                b = buf(0.5);
                osc(b, 0, 0.35, sweep(420, 62, 15), exp(1.4, 9), 0, 2);
                noise(b, 0, 0.3, sweep(1700, 280, 14), 0.5, exp(1.3, 13), 6);
                osc(b, 0, 0.12, sweep(760, 190, 30), exp(0.5, 24), 2, 1);
                return finish(b, 0.85, 0.4);
            case SHOT + 5:
                b = buf(0.12);
                noise(b, 0, 0.12, t -> 2600 + 2200 * Math.sin(t * 900), 0.35, exp(0.9, 18), 7);
                osc(b, 0, 0.12, t -> 118 + 50 * Math.sin(t * 700), exp(0.6, 14), 2, 1);
                return finish(b, 0.45, 0.2);
            case HIT:
                b = buf(0.16);
                noise(b, 0, 0.04, c(3600), 0.5, exp(1.1, 80), 8);
                metal(b, 0, 760, 0.14, 0.7);
                osc(b, 0, 0.06, sweep(320, 120, 60), exp(0.7, 45), 0, 1);
                return finish(b, 0.5, 0.15);
            case CRIT:
                b = buf(0.45);
                noise(b, 0, 0.05, c(5200), 0.4, exp(1, 70), 9);
                metal(b, 0, 1480, 0.4, 0.8);
                osc(b, 0, 0.3, c(2217), exp(0.35, 11), 0, 1);
                osc(b, 0.045, 0.3, c(2960), exp(0.35, 11), 0, 1);
                return finish(b, 0.62, 0.35);
            case ARMOR:
                b = buf(0.3);
                metal(b, 0, 2350, 0.26, 0.8);
                noise(b, 0, 0.03, c(8000), 0.5, exp(0.6, 100), 10);
                return finish(b, 0.4, 0.3);
            case PART:
                b = buf(0.7);
                noise(b, 0, 0.3, sweep(4800, 500, 14), 0.5, exp(1.5, 14), 11);
                metal(b, 0, 420, 0.5, 0.8);
                metal(b, 0.09, 610, 0.4, 0.5);
                metal(b, 0.2, 830, 0.3, 0.35);
                osc(b, 0, 0.25, sweep(230, 60, 20), exp(0.9, 14), 0, 1.5);
                return finish(b, 0.78, 0.4);
            case KILL:
                b = buf(1.1);
                noise(b, 0, 0.8, sweep(2600, 170, 8), 0.6, exp(1.8, 6), 12);
                osc(b, 0, 0.6, sweep(150, 32, 9), exp(1.4, 6), 0, 2);
                metal(b, 0.04, 330, 0.7, 0.45);
                for (int i = 0; i < 6; i++) metal(b, 0.18 + i * 0.09, 700 + i * 173 % 900, 0.2, 0.16);
                osc(b, 0.02, 0.55, t -> 720 * Math.exp(-t * 4) + 60 * Math.sin(t * 60), exp(0.22, 5), 2, 1);
                return finish(b, 0.88, 0.5);
            case BOOM:
                b = buf(1.7);
                noise(b, 0, 1.5, sweep(1900, 95, 5), 0.7, exp(2.4, 3.6), 13);
                noise(b, 0, 0.1, c(5000), 0.5, exp(1.3, 35), 14);
                osc(b, 0, 1.0, sweep(110, 27, 5), exp(1.7, 3.6), 0, 2.5);
                for (int i = 0; i < 9; i++) noise(b, 0.25 + i * 0.1, 0.05, c(1500 + i * 400), 0.4, exp(0.35, 60), 20 + i);
                return finish(b, 1, 0.6);
            case ESHOT:
                b = buf(0.26);
                osc(b, 0, 0.22, sweep(880, 210, 17), exp(0.8, 15), 1, 1.2);
                osc(b, 0, 0.22, sweep(893, 218, 17), exp(0.8, 15), 1, 1.2);
                noise(b, 0, 0.06, c(2600), 0.5, exp(0.6, 50), 30);
                return finish(b, 0.55, 0.35);
            case ESHOT_BIG:
                b = buf(0.6);
                osc(b, 0, 0.5, sweep(300, 70, 9), exp(1.2, 7), 1, 2);
                noise(b, 0, 0.35, sweep(1500, 240, 12), 0.5, exp(1, 11), 31);
                return finish(b, 0.75, 0.5);
            case HURT:
                b = buf(0.55);
                osc(b, 0, 0.4, sweep(170, 46, 16), exp(1.6, 9), 0, 3);
                noise(b, 0, 0.25, sweep(1300, 240, 16), 0.5, exp(1.2, 16), 32);
                osc(b, 0, 0.4, t -> 92 + 14 * Math.sin(t * 160), exp(0.5, 9), 2, 1);
                return finish(b, 0.85, 0.25);
            case BREAK:
                b = buf(1);
                for (int i = 0; i < 14; i++) metal(b, i * 0.021, 1500 + (i * 677) % 2600, 0.3, 0.3 * (1 - i / 18.0));
                noise(b, 0, 0.5, sweep(9000, 1600, 6), 0.4, exp(0.9, 8), 33);
                osc(b, 0, 0.7, sweep(640, 70, 5), exp(0.6, 5), 1, 1);
                return finish(b, 0.8, 0.5);
            case FULL:
                b = buf(0.8);
                for (int i = 0; i < 3; i++) osc(b, i * 0.07, 0.6, c(523.25 * new double[]{1, 1.5, 2}[i]), t -> 0.4 * Math.min(1, t * 30) * Math.exp(-t * 5), 0, 1);
                noise(b, 0, 0.6, t -> 700 + 4200 * t, 0.3, t -> 0.14 * Math.sin(Math.min(1, t / 0.6) * Math.PI), 34);
                return finish(b, 0.45, 0.5);
            case RELOAD:
                b = buf(0.3);
                metal(b, 0, 540, 0.1, 0.6);
                noise(b, 0, 0.03, c(2500), 0.5, exp(1, 90), 35);
                noise(b, 0.09, 0.14, t -> 900 + 9000 * t, 0.5, t -> 0.35 * Math.sin(Math.min(1, t / 0.14) * Math.PI), 36);
                return finish(b, 0.45, 0.2);
            case RELOADED:
                b = buf(0.3);
                noise(b, 0, 0.025, c(3200), 0.5, exp(1.2, 100), 37);
                metal(b, 0, 720, 0.12, 0.7);
                noise(b, 0.085, 0.03, c(2200), 0.5, exp(1.3, 80), 38);
                metal(b, 0.085, 500, 0.16, 0.8);
                return finish(b, 0.55, 0.2);
            case PERFECT:
                b = buf(0.6);
                metal(b, 0, 720, 0.12, 0.5);
                for (int i = 0; i < 3; i++) osc(b, i * 0.05, 0.45, c(880 * new double[]{1, 1.26, 1.5}[i]), exp(0.5, 9), 0, 1.4);
                return finish(b, 0.6, 0.4);
            case CATCH:
                b = buf(0.4);
                osc(b, 0, 0.35, t -> 240 + 900 * t, t -> 0.7 * Math.sin(Math.min(1, t / 0.35) * Math.PI), 1, 1);
                noise(b, 0, 0.3, t -> 800 + 7000 * t, 0.35, t -> 0.5 * Math.sin(Math.min(1, t / 0.3) * Math.PI), 39);
                return finish(b, 0.5, 0.3);
            case THROW:
                b = buf(0.6);
                noise(b, 0, 0.45, sweep(6500, 420, 9), 0.4, exp(1.3, 9), 40);
                osc(b, 0, 0.4, sweep(620, 72, 10), exp(1.1, 8), 0, 2);
                return finish(b, 0.8, 0.4);
            case OD_ON:
                b = buf(1.4);
                osc(b, 0, 1.3, t -> 440 * Math.exp(-t * 1.9) + 50, exp(0.8, 2.2), 1, 1);
                osc(b, 0, 1.3, t -> 443 * Math.exp(-t * 1.9) + 51, exp(0.8, 2.2), 1, 1);
                noise(b, 0, 1.2, sweep(7000, 200, 3), 0.3, exp(0.8, 3), 41);
                osc(b, 0, 0.9, sweep(90, 34, 4), exp(1.2, 3), 0, 2);
                return finish(b, 0.85, 0.6);
            case OD_OFF:
                b = buf(0.8);
                osc(b, 0, 0.7, t -> 60 + 420 * t * t * 3, t -> 0.7 * Math.min(1, t * 3) * Math.min(1, (0.7 - t) * 12), 1, 1);
                noise(b, 0, 0.7, t -> 300 + 6000 * t * t, 0.3, t -> 0.4 * Math.min(1, t * 2) * Math.min(1, (0.7 - t) * 12), 42);
                return finish(b, 0.5, 0.4);
            case SALVO:
                b = buf(0.6);
                noise(b, 0, 0.55, t -> 700 + 2600 * Math.exp(-t * 5), 0.5, t -> 1.2 * Math.min(1, t * 40) * Math.exp(-t * 6), 43);
                osc(b, 0, 0.12, sweep(300, 90, 30), exp(0.9, 22), 0, 1);
                return finish(b, 0.55, 0.3);
            case RIFT:
                b = buf(1.5);
                osc(b, 0, 1.4, t -> 52 + 26 * Math.sin(t * 9), t -> Math.min(1, t * 5) * Math.exp(-t * 2.2), 1, 2);
                osc(b, 0, 1.4, t -> 310 * Math.exp(-t * 1.5) * (1 + 0.05 * Math.sin(t * 47)), exp(0.45, 2.6), 1, 1);
                noise(b, 0, 1.2, t -> 400 + 2600 * Math.abs(Math.sin(t * 7)) * Math.exp(-t), 0.2, t -> 0.7 * Math.min(1, t * 8) * Math.exp(-t * 2.8), 44);
                return finish(b, 0.68, 0.6);
            case RIFT_CLOSE:
                b = buf(1.8);
                osc(b, 0, 0.8, t -> 60 + 700 * t * t, t -> 0.8 * t, 1, 1);
                noise(b, 0, 0.8, t -> 300 + 7000 * t * t, 0.3, t -> 0.7 * t, 45);
                osc(b, 0.8, 0.9, sweep(140, 30, 7), exp(1.8, 5), 0, 2.5);
                noise(b, 0.8, 0.8, sweep(4000, 180, 8), 0.5, exp(1.6, 6), 46);
                return finish(b, 0.95, 0.5);
            case CHARGE:
                b = buf(1.5);
                osc(b, 0, 1.5, t -> 170 * Math.pow(2, t * 1.7), t -> 0.55 * Math.min(1, t * 1.4) * Math.min(1, (1.5 - t) * 30), 1, 1);
                osc(b, 0, 1.5, t -> 254 * Math.pow(2, t * 1.7), t -> 0.35 * Math.min(1, t * 1.4) * Math.min(1, (1.5 - t) * 30), 1, 1);
                return finish(b, 0.5, 0.35);
            case NEEDLE_CHARGE:
                b = buf(0.85);
                osc(b, 0, 0.85, t -> 300 + 1500 * t * t, t -> 0.5 * Math.min(1, t * 4), 0, 2);
                osc(b, 0, 0.85, t -> 303 + 1512 * t * t, t -> 0.4 * Math.min(1, t * 4), 1, 1);
                return finish(b, 0.32, 0.2);
            case BEAM:
                b = buf(1);
                osc(b, 0, 0.9, sweep(2600, 120, 8), exp(1, 5), 1, 2);
                noise(b, 0, 0.8, sweep(9500, 600, 6), 0.35, exp(1.4, 6), 47);
                osc(b, 0, 0.6, sweep(130, 36, 8), exp(1.4, 6), 0, 2);
                return finish(b, 0.95, 0.5);
            case LEAP:
                b = buf(0.55);
                osc(b, 0, 0.5, t -> 95 + 190 * Math.sin(Math.min(1, t / 0.5) * Math.PI) + 26 * Math.sin(t * 210), t -> Math.sin(Math.min(1, t / 0.5) * Math.PI), 1, 3);
                noise(b, 0, 0.45, t -> 500 + 1600 * t, 0.3, t -> 0.6 * Math.sin(Math.min(1, t / 0.45) * Math.PI), 48);
                return finish(b, 0.75, 0.3);
            case STEP:
                b = buf(0.3);
                osc(b, 0, 0.18, sweep(120, 42, 30), exp(1.3, 20), 0, 1.5);
                metal(b, 0.01, 260, 0.2, 0.35);
                noise(b, 0, 0.08, c(900), 0.5, exp(0.8, 45), 49);
                return finish(b, 0.6, 0.25);
            case PICKUP:
                b = buf(0.6);
                for (int i = 0; i < 4; i++) osc(b, i * 0.055, 0.35, c(659.25 * new double[]{1, 1.25, 1.5, 2}[i]), exp(0.5, 11), 0, 1.2);
                return finish(b, 0.5, 0.4);
            case COMBO:
                b = buf(0.9);
                for (int i = 0; i < 3; i++) osc(b, 0, 0.8, c(440 * new double[]{1, 1.5, 2}[i]), exp(0.5, 5), 1, 1);
                metal(b, 0, 1760, 0.6, 0.3);
                return finish(b, 0.5, 0.5);
            case INTERCEPT:
                b = buf(0.3);
                osc(b, 0, 0.22, sweep(2600, 900, 18), exp(0.7, 16), 0, 1.5);
                noise(b, 0, 0.12, c(5000), 0.4, exp(0.8, 30), 50);
                return finish(b, 0.5, 0.3);
            case BOSS:
                b = buf(2.6);
                for (int i = 0; i < 3; i++) {
                    final int k = i;
                    osc(b, 0, 2.5, t -> (55 + k * 0.6) * (1 + 0.004 * Math.sin(t * 5)), t -> 0.9 * Math.min(1, t * 12) * Math.exp(-t * 1.1), 1, 3);
                }
                osc(b, 0, 2.4, c(82.4), t -> 0.6 * Math.min(1, t * 8) * Math.exp(-t * 1.2), 1, 2);
                noise(b, 0, 2, sweep(1200, 120, 2), 0.4, exp(0.7, 2), 51);
                return finish(b, 0.95, 0.6);
            case WAVE:
                b = buf(1.1);
                osc(b, 0, 0.4, c(220), exp(0.8, 6), 1, 1.5);
                osc(b, 0.16, 0.8, c(329.6), exp(0.8, 4.5), 1, 1.5);
                return finish(b, 0.5, 0.6);
            case CLEAR:
                b = buf(3);
                double[] ch = {220, 277.2, 329.6, 440, 554.4};
                for (int i = 0; i < 5; i++) {
                    final int k = i;
                    osc(b, i * 0.11, 2.4, c(ch[i]), t -> 0.35 * Math.min(1, t * 20) * Math.exp(-t * 1.4), 1, 1);
                    osc(b, i * 0.11, 2.4, c(ch[k] * 1.004), t -> 0.35 * Math.min(1, t * 20) * Math.exp(-t * 1.4), 1, 1);
                }
                return finish(b, 0.7, 0.6);
            case DEAD:
                b = buf(2.2);
                osc(b, 0, 2, t -> 330 * Math.exp(-t * 1.5) + 30, exp(1, 1.5), 1, 2);
                noise(b, 0, 1.6, sweep(3000, 100, 3), 0.4, exp(1, 3), 52);
                return finish(b, 0.9, 0.5);
            case WHOOSH:
                b = buf(0.4);
                noise(b, 0, 0.38, t -> 500 + 3300 * Math.sin(Math.min(1, t / 0.38) * Math.PI), 0.3, t -> Math.pow(Math.sin(Math.min(1, t / 0.38) * Math.PI), 2), 53);
                return finish(b, 0.6, 0.1);
            case WALL:
                b = buf(0.14);
                noise(b, 0, 0.12, sweep(3500, 700, 40), 0.5, exp(1, 40), 54);
                return finish(b, 0.3, 0.2);
            case SWAP:
                b = buf(0.3);
                noise(b, 0, 0.16, t -> 1200 + 6000 * t, 0.4, t -> 0.4 * Math.sin(Math.min(1, t / 0.16) * Math.PI), 55);
                metal(b, 0.15, 640, 0.13, 0.8);
                return finish(b, 0.42, 0.2);
            case TARGETED:
                b = buf(0.32);
                osc(b, 0, 0.09, c(1180), t -> Math.min(1, t * 200) * Math.min(1, (0.09 - t) * 90), 2, 1);
                osc(b, 0.13, 0.12, c(1180), t -> Math.min(1, t * 200) * Math.min(1, (0.12 - t) * 60), 2, 1);
                return finish(b, 0.4, 0.2);
            case PHASE:
                b = buf(1.5);
                osc(b, 0, 1.4, t -> 180 * Math.exp(-t) + 40 * Math.sin(t * 31), t -> Math.min(1, t * 10) * Math.exp(-t * 1.9), 1, 4);
                noise(b, 0, 1.2, sweep(2600, 180, 3), 0.3, exp(0.9, 3), 56);
                return finish(b, 0.9, 0.5);
            case STAR:
                b = buf(0.9);
                osc(b, 0, 0.8, c(1318.5), exp(0.6, 6), 0, 1.2);
                osc(b, 0.09, 0.8, c(1975.5), exp(0.5, 6), 0, 1.2);
                return finish(b, 0.45, 0.5);
            case LAND:
                b = buf(0.24);
                metal(b, 0, 390, 0.2, 0.5);
                osc(b, 0, 0.1, sweep(150, 60, 40), exp(0.8, 32), 0, 1);
                return finish(b, 0.4, 0.3);
            case CLICK:
                b = buf(0.09);
                osc(b, 0, 0.08, sweep(1500, 700, 60), exp(0.8, 50), 0, 1);
                return finish(b, 0.35, 0.1);
            case HOVER:
                b = buf(0.04);
                osc(b, 0, 0.04, c(1900), exp(0.6, 90), 0, 1);
                return finish(b, 0.14, 0);
            case HEART:
                b = buf(0.4);
                osc(b, 0, 0.14, sweep(80, 42, 20), exp(1, 20), 0, 2);
                osc(b, 0.17, 0.16, sweep(72, 38, 20), exp(0.8, 18), 0, 2);
                return finish(b, 0.7, 0);
            case KICK:
                b = buf(0.32);
                osc(b, 0, 0.3, sweep(175, 44, 34), exp(1.4, 10), 0, 2);
                noise(b, 0, 0.012, c(4000), 0.5, exp(0.7, 200), 57);
                return finish(b, 0.85, 0);
            case SNARE:
                b = buf(0.26);
                noise(b, 0, 0.24, c(2600), 0.7, exp(1.4, 18), 58);
                osc(b, 0, 0.1, sweep(240, 170, 30), exp(0.8, 28), 0, 1);
                return finish(b, 0.6, 0.35);
            case HAT:
                b = buf(0.07);
                noise(b, 0, 0.07, c(11000), 0.4, exp(1, 70), 59);
                return finish(b, 0.24, 0);
            case TOM:
                b = buf(0.4);
                osc(b, 0, 0.38, sweep(190, 82, 14), exp(1.2, 9), 0, 1.6);
                return finish(b, 0.65, 0.3);
            case BASS:      // la 55 Hz
                b = buf(0.5);
                osc(b, 0, 0.5, c(55), t -> Math.min(1, t * 200) * Math.exp(-t * 5), 1, 3);
                osc(b, 0, 0.5, c(55), exp(0.9, 5), 0, 1);
                return finish(lowpass(b, 900), 0.7, 0);
            case PLUCK:     // la 440 Hz
                b = buf(0.6);
                osc(b, 0, 0.55, c(440), exp(0.8, 11), 1, 1);
                osc(b, 0, 0.55, c(441.8), exp(0.8, 11), 1, 1);
                return finish(lowpass(b, 3200), 0.4, 0.5);
            case STAB:      // la mineur
                b = buf(0.9);
                for (double f : new double[]{220, 261.6, 329.6}) for (int k = -1; k <= 1; k += 2) osc(b, 0, 0.85, c(f * (1 + k * 0.004)), exp(0.5, 5.5), 1, 1);
                return finish(lowpass(b, 2400), 0.5, 0.5);
            case PAD: {     // la : quinte et octave, 6 s, début et fin en fondu
                b = buf(6);
                for (double f : new double[]{110, 164.8, 220, 261.6}) for (int k = -1; k <= 1; k++) {
                    final double ph = k * 1.7;
                    osc(b, 0, 6, c(f * (1 + k * 0.0032)), t -> 0.25 * Math.sin(Math.PI * t / 6) * (0.75 + 0.25 * Math.sin(t * 1.1 + ph)), 1, 1);
                }
                return finish(lowpass(b, 1100), 0.42, 0.5);
            }
            case AMB_CITY:
                b = buf(8);
                noise(b, 0, 8, c(5200), 0.7, t -> 0.22 + 0.05 * Math.sin(t * 1.3), 60);
                noise(b, 0, 8, c(240), 0.5, c(0.5), 61);
                osc(b, 0, 8, c(50), c(0.12), 0, 1);
                return loop(finish(b, 0.2, 0));
            case AMB_STATION:
                b = buf(8);
                osc(b, 0, 8, c(60), t -> 0.5 + 0.1 * Math.sin(t * Math.PI / 4), 1, 1);
                osc(b, 0, 8, c(90.5), c(0.3), 0, 1);
                noise(b, 0, 8, c(900), 0.6, c(0.18), 62);
                return loop(finish(lowpass(b, 1400), 0.2, 0));
            case AMB_CANYON:
                b = buf(8);
                noise(b, 0, 8, t -> 420 + 220 * Math.sin(t * Math.PI / 4), 0.16, t -> 0.5 + 0.25 * Math.sin(t * Math.PI / 2), 63);
                return loop(finish(b, 0.2, 0));
            default:
                b = buf(8);
                noise(b, 0, 8, c(130), 0.4, t -> 1 + 0.2 * Math.sin(t * Math.PI / 2), 64);
                osc(b, 0, 8, c(41), c(0.5), 1, 2);
                for (int i = 0; i < 7; i++) metal(b, 0.6 + i * 1.02, 180 + (i * 97) % 240, 0.6, 0.12);
                return loop(finish(lowpass(b, 1500), 0.24, 0));
        }
    }

    static float[] lowpass(float[] b, double cut) {
        double k = 1 - Math.exp(-TAU * cut / RATE), a = 0, c = 0;
        for (int i = 0; i < b.length; i++) {
            a += (b[i] - a) * k;
            c += (a - c) * k;
            b[i] = (float) c;
        }
        return b;
    }

    /** Boucle sans couture : la fin est fondue dans le début. */
    static float[] loop(float[] b) {
        int n = RATE / 2;
        float[] o = new float[b.length - n];
        System.arraycopy(b, 0, o, 0, o.length);
        for (int i = 0; i < n; i++) {
            float k = (float) i / n;
            o[i] = b[i] * k + b[o.length + i] * (1 - k);
        }
        return o;
    }
}
