package org.opengvr.exo;

/** Réglages appliqués par la scène (copiés du profil ; lus par le thread d'affichage). */
final class Opt {
    static final float[] WINDOW = {27, 33, 39};
    volatile boolean ar = true, panoramic, leftHand, laser = true, autoFire, vibration = true, flashReduced, colorBlind, subtitles = true, night, adaptive = true, damageText = true;
    volatile int window = 1, quality = 2, msaa = 4, difficulty = 1, arc = 2, height = 0, helmetStyle = 0;
    volatile float hud = 1, text = 1, camLight = 0.8f, assist = 1, dodge = 1, resolution = 1;
    static final float[] ARC = {60, 100, 180};
    static final float[] FLOOR = {-1.6f, -1.2f};
}
