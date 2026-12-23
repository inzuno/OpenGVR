package org.opengvr.exo;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.opengl.GLES30;
import android.opengl.GLUtils;

import org.opengvr.core.ui.Icons;

import java.util.ArrayList;
import java.util.List;

/**
 * Affichage du casque, dessiné en traits et en textes (une seule texture de caractères). Deux repères :
 * la tête (degrés autour des yeux : jauges, écrans) et la scène (réticule, textes flottants).
 */
final class Hud {
    static final int CYAN = 0x63D8FF, WHITE = 0xF2F6FA, ORANGE = 0xFFA840, RED = 0xFF4838, GREEN = 0x70F0A0, GOLD = 0xFFD060, DIM = 0x7C96A8;

    // --- Atlas ---

    private static final int AW = 1024, AH = 1024;
    private static final String CHARS = " !\"%'()+,-./0123456789:<=>?ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz"
            + "ÀÂÇÉÈÊËÎÏÔÙÛÜàâçéèêëîïôùûüœŒ°·×–—…’«»‹›↺";
    private final float[][] glyph = new float[0x2200][];     // u0, v0, u1, v1, largeur/hauteur de case, avance
    private final float[][] icon = new float[40][];
    private int texture;
    private static final float CELL = 78, BASE = 58, CAP = 40;       // case, ligne de base, hauteur des capitales (px)
    private static final float[] SOLID = {4 / 1024f, 4 / 1024f, 12 / 1024f, 12 / 1024f};
    private static final float[] SOFT = {34 / 1024f, 0.5f / 1024f, 60 / 1024f, 31.5f / 1024f};       // trait adouci en travers
    private static final float[] DISC = {66 / 1024f, 2 / 1024f, 126 / 1024f, 62 / 1024f};
    private static final float[] GLOW = {130 / 1024f, 2 / 1024f, 254 / 1024f, 126 / 1024f};

    void init() {
        Bitmap b = Bitmap.createBitmap(AW, AH, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(Color.WHITE);
        c.drawRect(0, 0, 16, 16, p);
        for (int y = 0; y < 32; y++) {
            float d = Math.abs(y - 15.5f) / 15.5f;
            p.setAlpha((int) (255 * M4.smooth(1, 0.45f, d)));
            c.drawRect(32, y, 62, y + 1, p);
        }
        p.setAlpha(255);
        c.drawCircle(96, 32, 28, p);
        p.setShader(new RadialGradient(192, 64, 60, new int[]{0xFFFFFFFF, 0x60FFFFFF, 0x00FFFFFF}, new float[]{0, 0.4f, 1}, Shader.TileMode.CLAMP));
        c.drawCircle(192, 64, 60, p);
        p.setShader(null);
        p.setTypeface(Typeface.create("sans-serif-condensed", Typeface.BOLD));
        p.setTextSize(56);
        float x = 262, y = 0;
        for (int i = 0; i < CHARS.length(); i++) {
            char ch = CHARS.charAt(i);
            float adv = p.measureText(String.valueOf(ch)), w = adv + 8;
            if (x + w > AW) {
                x = y < CELL ? 262 : 0;
                y += CELL;
                if (y >= CELL && x == 262 && y >= 130) x = 0;
            }
            c.drawText(String.valueOf(ch), x + 4, y + BASE, p);
            glyph[ch] = new float[]{x / AW, y / AH, (x + w) / AW, (y + CELL) / AH, w, adv};
            x += w + 2;
        }
        x = 0;
        y += CELL + 4;
        for (int k = 0; k < 38; k++) {
            if (x + 68 > AW) {
                x = 0;
                y += 70;
            }
            Icons.draw(c, k, x + 2, y + 2, 64, p);
            icon[k] = new float[]{x / AW, y / AH, (x + 68) / AW, (y + 68) / AH};
            x += 70;
        }
        int[] t = new int[1];
        GLES30.glGenTextures(1, t, 0);
        texture = t[0];
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texture);
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR_MIPMAP_LINEAR);
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR);
        GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, b, 0);
        GLES30.glGenerateMipmap(GLES30.GL_TEXTURE_2D);
        b.recycle();
        head.init();
        world.init();
    }

    void bind() {
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0);
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texture);
    }

    // --- Repères et tracés ---

    final Gfx.Batch head = new Gfx.Batch(5000), world = new Gfx.Batch(2500);
    private Gfx.Batch out = head;
    private boolean spherical = true;
    private float radius = 0.97f;
    private final float[] o = new float[3], ux = new float[3], uy = new float[3];
    private float additive;
    private final float[] a = new float[3], b = new float[3], c = new float[3], d = new float[3];

    /** Repère de la tête, en degrés, à la distance r. */
    void headFrame(float r) {
        out = head;
        spherical = true;
        radius = r;
    }

    /** Repère plan : origine et axes par unité. */
    void planeFrame(boolean inHead, float[] origin, float[] x, float[] y) {
        out = inHead ? head : world;
        spherical = false;
        System.arraycopy(origin, 0, o, 0, 3);
        System.arraycopy(x, 0, ux, 0, 3);
        System.arraycopy(y, 0, uy, 0, 3);
    }

    private void at(float x, float y, float[] r) {
        if (spherical) {
            double az = Math.toRadians(x), e = Math.toRadians(y);
            r[0] = (float) (Math.sin(az) * Math.cos(e)) * radius;
            r[1] = (float) Math.sin(e) * radius;
            r[2] = (float) (-Math.cos(az) * Math.cos(e)) * radius;
        } else {
            for (int i = 0; i < 3; i++) r[i] = o[i] + ux[i] * x + uy[i] * y;
        }
    }

    private void quad(float[] uv, int rgb, float al) {
        out.quad(a, b, c, d, uv[0], uv[3], uv[2], uv[1], ((rgb >> 16) & 255) / 255f, ((rgb >> 8) & 255) / 255f, (rgb & 255) / 255f, al, additive);
    }

    void rect(float x0, float y0, float x1, float y1, int rgb, float al) {
        int n = spherical ? Math.max(1, (int) (Math.abs(x1 - x0) / 8)) : 1;
        for (int i = 0; i < n; i++) {
            float p = x0 + (x1 - x0) * i / n, q = x0 + (x1 - x0) * (i + 1) / n;
            at(p, y0, a);
            at(q, y0, b);
            at(q, y1, c);
            at(p, y1, d);
            quad(SOLID, rgb, al);
        }
    }

    /** Parallélogramme penché, forme commune d'OpenGVR. */
    void slant(float x0, float y0, float x1, float y1, float k, int rgb, float al) {
        at(x0, y0, a);
        at(x1 - k, y0, b);
        at(x1, y1, c);
        at(x0 + k, y1, d);
        quad(SOLID, rgb, al);
    }

    void line(float x0, float y0, float x1, float y1, float w, int rgb, float al) {
        float dx = x1 - x0, dy = y1 - y0, l = (float) Math.hypot(dx, dy);
        if (l < 1e-6f) return;
        float nx = -dy / l * w, ny = dx / l * w;
        at(x0 - nx, y0 - ny, a);
        at(x1 - nx, y1 - ny, b);
        at(x1 + nx, y1 + ny, c);
        at(x0 + nx, y0 + ny, d);
        quad(SOFT, rgb, al);
    }

    void arc(float cx, float cy, float r, float from, float to, float w, int rgb, float al) {
        int n = Math.max(1, (int) Math.ceil(Math.abs(to - from) / 12));
        for (int i = 0; i < n; i++) {
            double p = Math.toRadians(90 - (from + (to - from) * i / n)), q = Math.toRadians(90 - (from + (to - from) * (i + 1) / n));
            line(cx + (float) Math.cos(p) * r, cy + (float) Math.sin(p) * r, cx + (float) Math.cos(q) * r, cy + (float) Math.sin(q) * r, w, rgb, al);
        }
    }

    void disc(float x, float y, float r, int rgb, float al, boolean glow) {
        at(x - r, y - r, a);
        at(x + r, y - r, b);
        at(x + r, y + r, c);
        at(x - r, y + r, d);
        additive = glow ? 1 : 0;
        quad(glow ? GLOW : DISC, rgb, al);
        additive = 0;
    }

    void icon(int k, float x, float y, float size, int rgb, float al) {
        float r = size / 2;
        at(x - r, y - r, a);
        at(x + r, y - r, b);
        at(x + r, y + r, c);
        at(x - r, y + r, d);
        quad(icon[k], rgb, al);
    }

    /** Espaces insécables des nombres français -> espace ordinaire. */
    private static char plain(char c) {
        return c == 0x202F || c == 0xA0 ? ' ' : c;
    }

    float width(String s, float size) {
        float w = 0;
        for (int i = 0; i < s.length(); i++) {
            char ch = plain(s.charAt(i));
            float[] g = ch < glyph.length && glyph[ch] != null ? glyph[ch] : glyph['?'];
            w += g[5];
        }
        return w * size / CAP;
    }

    /** Texte : size = hauteur des capitales ; align 0 gauche, 0.5 centre, 1 droite ; y = milieu des capitales. */
    void text(String s, float x, float y, float size, float align, int rgb, float al) {
        float k = size / CAP;
        x -= width(s, size) * align;
        float top = y + size / 2 + (BASE - CAP) * k, bot = top - CELL * k;
        for (int i = 0; i < s.length(); i++) {
            char ch = plain(s.charAt(i));
            float[] g = ch < glyph.length && glyph[ch] != null ? glyph[ch] : glyph['?'];
            if (ch != ' ') {
                float x0 = x - 4 * k, x1 = x0 + g[4] * k;
                at(x0, bot, a);
                at(x1, bot, b);
                at(x1, top, c);
                at(x0, top, d);
                quad(g, rgb, al);
            }
            x += g[5] * k;
        }
    }

    // --- Contenu ---

    static class Floating {
        String text;
        float x, y, z, age, size;
        int rgb;
    }

    final List<Floating> floating = new ArrayList<>();
    String subtitle = "", banner = "";
    float subtitleT, bannerT;
    int bannerColor = WHITE;
    float opacity = 1, textScale = 1;
    boolean showSubtitles = true, colorBlind, flashReduced;
    private float shieldShown = 1, hullShown = 1, bossShown = 1, scoreShown;

    int tint(int type) {
        return colorBlind ? (type >= Sim.COLOSSUS ? 0xFFE060 : 0x5AA8FF) : Sim.TINT[type];
    }

    int bad() {
        return colorBlind ? 0xFFB000 : RED;
    }

    void float_(String t, float x, float y, float z, int rgb, float size) {
        if (floating.size() > 14) floating.remove(0);
        // Deux textes au même endroit : le nouveau passe au-dessus
        for (Floating f : floating) if (f.age < 0.5f && Math.abs(f.x - x) + Math.abs(f.z - z) < 1.3f && Math.abs(f.y - y) < 0.3f) y = f.y + 0.32f;
        Floating f = new Floating();
        f.text = t;
        f.x = x;
        f.y = y;
        f.z = z;
        f.rgb = rgb;
        f.size = size;
        floating.add(f);
    }

    void banner(String t, int rgb) {
        banner = t;
        bannerColor = rgb;
        bannerT = 2.4f;
    }

    void subtitle(String t) {
        subtitle = t;
        subtitleT = 2.2f + t.length() * 0.055f;
    }

    void begin(float dt) {
        head.clear();
        world.clear();
        for (int i = floating.size() - 1; i >= 0; i--) {
            Floating f = floating.get(i);
            f.age += dt;
            f.y += dt * 0.32f;
            if (f.age > 1.25f) floating.remove(i);
        }
        subtitleT -= dt;
        bannerT -= dt;
    }

    private final float[] fo = new float[3], fx = new float[3], fy = new float[3];

    /** Repère plan centré sur un point du monde, face au joueur ; l'unité vaut un degré vu des yeux. */
    void faceFrame(float x, float y, float z, float[] headRot, float ex, float ey, float ez, float minDist) {
        float l = M4.len(x - ex, y - ey, z - ez);
        // Rapproché si besoin : le texte garde une profondeur confortable
        float k = l < minDist ? 1 : 1, deg = l * k * (float) Math.tan(Math.toRadians(1));
        fo[0] = x;
        fo[1] = y;
        fo[2] = z;
        for (int i = 0; i < 3; i++) {
            fx[i] = headRot[i * 3] * deg;
            fy[i] = headRot[i * 3 + 1] * deg;
        }
        planeFrame(false, fo, fx, fy);
    }

    /** Tout l'affichage d'une partie. */
    void play(Sim s, Director dir, Helmet hm, float[] eye, float t, float dt, boolean compact) {
        float op = opacity;
        float w = hm.w, h = hm.h, yb = -(h + 7.0f), yt = h + 5.0f;
        shieldShown += (s.shield / s.shieldMax - shieldShown) * Math.min(1, dt * 8);
        hullShown += (s.hull / s.hullMax - hullShown) * Math.min(1, dt * 6);
        scoreShown += (s.score - scoreShown) * Math.min(1, dt * 7);
        if (Math.abs(s.score - scoreShown) < 1.5f) scoreShown = s.score;

        // Réticule, dans la scène
        reticle(s, eye, t);
        // Anneau d'alerte sur les ennemis qui visent, barre de vie de la cible
        for (Sim.Enemy e : s.enemies) {
            if (!e.alive() || e.appear < 0.6f) continue;
            boolean aimed = e == s.aimed;
            if (e.attacker && e.aim > 0.02f && e.onScreen) {
                faceFrame(e.x, e.cy(), e.z, s.head, eye[0], eye[1], eye[2], 0);
                float rr = 3.2f + 5.5f * (1 - e.aim);
                int col = e.aim > 0.72f ? bad() : ORANGE;
                for (int i = 0; i < 4; i++) arc(0, 0, rr, i * 90 + 20 + t * 40, i * 90 + 70 + t * 40, 0.13f, col, 0.35f + 0.6f * e.aim);
            }
            if (aimed && !e.boss) {
                faceFrame(e.x, e.y + (e.rig.rest > 0 ? e.rig.height * e.size : e.rig.height * e.size * 0.6f) + 0.16f, e.z, s.head, eye[0], eye[1], eye[2], 0);
                rect(-2.2f, -0.16f, 2.2f, 0.16f, 0x101820, 0.7f);
                rect(-2.1f, -0.1f, -2.1f + 4.2f * M4.clamp(e.hp / e.maxHp, 0, 1), 0.1f, tint(e.type), 0.95f);
                text(Sim.NAMES[e.type], 0, 0.85f, 0.62f * textScale, 0.5f, WHITE, 0.85f);
                if (e.shieldBy > 0) text("PROTÉGÉ PAR UN TISSEUR", 0, 1.9f, 0.55f * textScale, 0.5f, GREEN, 0.95f);
            }
        }
        for (Floating f : floating) {
            faceFrame(f.x, f.y, f.z, s.head, eye[0], eye[1], eye[2], 0);
            float pop = f.age < 0.12f ? 0.6f + 0.6f * f.age / 0.12f : 1.2f - 0.2f * M4.clamp((f.age - 0.12f) / 0.1f, 0, 1);
            float al = M4.clamp((1.25f - f.age) / 0.35f, 0, 1), tw = width(f.text, 1.15f * f.size * textScale) / 2;
            if (f.size > 0.95f) slant(-tw - 0.7f, -0.95f * f.size, tw + 0.7f, 0.95f * f.size, 0.6f, 0x05080C, 0.5f * al);
            text(f.text, 0.07f, -0.07f, 1.15f * f.size * pop * textScale, 0.5f, 0x05080C, al * 0.8f);
            text(f.text, 0, 0, 1.15f * f.size * pop * textScale, 0.5f, f.rgb, al);
        }

        // Console basse
        headFrame(0.965f);
        float pulse = 0.5f + 0.5f * (float) Math.sin(t * 7);
        boolean low = s.hull < s.hullMax * 0.3f;
        icon(Icons.SHIELD, -21.3f, yb + 1.35f, 1.7f, CYAN, op);
        bar(-20, yb + 0.75f, -8.6f, yb + 1.95f, shieldShown, s.shield <= 0 ? bad() : CYAN, op, 5);
        icon(Icons.PLUS, -21.3f, yb - 0.95f, 1.5f, low ? bad() : GREEN, op);
        bar(-20, yb - 1.55f, -8.6f, yb - 0.35f, hullShown, low ? bad() : GREEN, op * (low ? 0.6f + 0.4f * pulse : 1), 10);
        text(String.valueOf(Math.round(s.shield)), -9.0f, yb + 1.35f, 0.95f, 1, 0x06121A, op);
        text(String.valueOf(Math.round(s.hull)), -9.0f, yb - 0.95f, 0.95f, 1, 0x06160C, op);
        gauge(-5.2f, yb + 0.35f, s.gauntletE, Icons.TARGET, "GANTELET", CYAN, s.gauntlet, pulse, op);
        gauge(0, yb + 0.35f, s.overdrive > 0 ? s.overdrive / 6 : s.overdriveE, Icons.BOLT, "SURCHARGE", GOLD, s.overdrive > 0 || s.overdriveE >= 1, pulse, op);
        gauge(5.2f, yb + 0.35f, s.salvoE, Icons.ROCKET, "SALVE", ORANGE, s.salvoE >= 1, pulse, op);
        int wp = s.weapon(), mag = s.mag(wp), am = s.ammo[wp], wc = Weapons.ALL[wp].color;
        text(Weapons.ALL[wp].name.toUpperCase(java.util.Locale.FRENCH), 8.8f, yb + 1.4f, 1.2f, 0, wc, op);
        text(s.reload > 0 ? "RECHARGE" : String.valueOf(am), 21.6f, yb + 1.35f, s.reload > 0 ? 0.95f : 1.9f, 1, am <= mag / 4 ? bad() : WHITE, op);
        int seg = Math.min(mag, 30);
        for (int i = 0; i < seg; i++) {
            float x0 = 8.8f + 12.8f * i / seg, on = s.reload > 0 ? s.reloadProgress() : (float) am / mag;
            boolean lit = (i + 0.5f) / seg < on;
            slant(x0, yb - 1.5f, x0 + 12.8f / seg - 0.12f, yb - 0.3f, 0.16f, lit ? (s.bonusMag > 1 && s.reload <= 0 ? GOLD : wc) : 0x34424E, lit ? op : 0.5f * op);
        }
        // Armes emportées
        for (int i = 0; i < s.cfg.loadout.length; i++) {
            disc(17.4f + i * 0.95f - 1.9f, yb + 1.4f, 0.3f, i == s.slot ? wc : 0x46586A, op, false);
        }

        // Bandeau haut : objectif, temps, score
        text(dir.objective, -15.6f, yt, 1.15f, 0, WHITE, op);
        float rem = dir.remaining();
        if (rem >= 0) {
            int q = (int) Math.ceil(rem);
            text(q / 60 + ":" + (q % 60 < 10 ? "0" : "") + q % 60, 1.5f, yt, 1.4f, 0.5f, q < 10 ? GOLD : CYAN, op);
        }
        text(String.format(java.util.Locale.FRANCE, "%,d", Math.round(scoreShown)), 15.6f, yt, 1.3f, 1, WHITE, op);

        // Dans la vitre : enchaînement, chef, bannière, sous-titres
        headFrame(1.25f);
        if (s.combo > 1) {
            float k = M4.clamp(s.comboT / 4.5f, 0, 1), x = w - 4.2f, y = h - 5;
            text("×" + String.format(java.util.Locale.FRANCE, "%.1f", s.mult()), x, y, 1.7f * textScale, 1, s.combo >= 20 ? GOLD : s.combo >= 10 ? ORANGE : WHITE, op * 0.95f);
            text(s.combo + " d'affilée", x, y - 1.95f, 0.85f * textScale, 1, WHITE, op);
            rect(x - 5.5f, y - 2.75f, x, y - 2.6f, 0x34424E, 0.6f * op);
            rect(x - 5.5f * k, y - 2.75f, x, y - 2.6f, GOLD, op);
        }
        Sim.Enemy boss = dir.boss;
        if (boss == null) for (Sim.Enemy e : s.enemies) if (e.boss) boss = e;
        if (boss != null && boss.alive() && boss.appear > 0.5f) {
            bossShown += (boss.hp / boss.maxHp - bossShown) * Math.min(1, dt * 5);
            float y = h - 4.4f, x0 = -13, x1 = 13;
            text(Sim.NAMES[boss.type].toUpperCase(java.util.Locale.FRENCH), 0, y + 1.05f, 0.85f * textScale, 0.5f, tint(boss.type), op);
            slant(x0 - 0.2f, y - 0.55f, x1 + 0.2f, y + 0.35f, 0.4f, 0x0C1218, 0.65f * op);
            slant(x0, y - 0.42f, x0 + (x1 - x0) * M4.clamp(bossShown, 0.01f, 1), y + 0.22f, 0.3f, tint(boss.type), op);
            for (int i = 1; i < 3; i++) rect(x0 + (x1 - x0) * i / 3 - 0.06f, y - 0.42f, x0 + (x1 - x0) * i / 3 + 0.06f, y + 0.22f, 0x0C1218, op);
        } else bossShown = 1;
        if (s.beacon != null) {
            float k = s.beacon.hp / s.beacon.max;
            text("BALISE", -13.2f, h - 4.5f, 0.8f * textScale, 1, k < 0.35f ? bad() : CYAN, op);
            bar(-12.4f, h - 4.95f, 12.4f, h - 4.05f, k, k < 0.35f ? bad() : CYAN, op, 12);
        }
        if (bannerT > 0) {
            float al = M4.clamp(bannerT / 0.4f, 0, 1) * M4.clamp((2.4f - bannerT) / 0.18f, 0, 1), wide = width(banner, 1.7f * textScale) / 2 + 3, by = h - 9.5f;
            float open = M4.clamp((2.4f - bannerT) / 0.25f, 0, 1);
            slant(-wide * open, by - 1.8f, wide * open, by + 1.8f, 1.3f, 0x081018, 0.5f * al);
            line(-wide * open, by - 1.8f, wide * open - 1.3f, by - 1.8f, 0.12f, bannerColor, al);
            line(-wide * open + 1.3f, by + 1.8f, wide * open, by + 1.8f, 0.12f, bannerColor, al);
            text(banner, 0, by, 1.7f * textScale, 0.5f, bannerColor, al);
        }
        String sub = !dir.lessonText.isEmpty() ? dir.lessonText : showSubtitles && subtitleT > 0 ? subtitle : "";
        if (!sub.isEmpty()) lines(sub, -(h - 6.2f), 0.95f * textScale, dir.lessonText.isEmpty() ? M4.clamp(subtitleT / 0.3f, 0, 1) : 1);

        damage(s, hm, t);
        for (int k = 0; k < 2; k++) if (!compact || true) sideGrid(s, hm, k == 0 ? -1 : 1, t);
    }

    /** Texte centré sur plusieurs lignes, sur fond sombre. */
    void lines(String s, float y, float size, float al) {
        float max = 40;
        List<String> l = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        for (String wd : s.split(" ")) {
            if (cur.length() > 0 && width(cur + " " + wd, size) > max) {
                l.add(cur.toString());
                cur.setLength(0);
            }
            if (cur.length() > 0) cur.append(' ');
            cur.append(wd);
        }
        l.add(cur.toString());
        float step = size * 1.95f, wide = 0;
        for (String q : l) wide = Math.max(wide, width(q, size) / 2);
        slant(-wide - 1.6f, y - step * 0.55f, wide + 1.6f, y + step * (l.size() - 0.45f), 0.8f, 0x060C12, 0.55f * al);
        for (int i = 0; i < l.size(); i++) text(l.get(i), 0, y + step * (l.size() - 1 - i), size, 0.5f, WHITE, al);
    }

    private void bar(float x0, float y0, float x1, float y1, float k, int rgb, float al, int seg) {
        float s = (x1 - x0) / seg;
        for (int i = 0; i < seg; i++) {
            float f = M4.clamp(k * seg - i, 0, 1), a0 = x0 + i * s, a1 = a0 + s - 0.16f;
            slant(a0, y0, a1, y1, 0.3f, 0x2A3742, 0.6f * al);
            if (f > 0.04f) slant(a0, y0, a0 + (a1 - a0) * Math.max(0.3f, f), y1, 0.3f, rgb, al);
        }
    }

    private void gauge(float x, float y, float k, int ic, String name, int rgb, boolean on, float pulse, float al) {
        arc(x, y, 1.75f, 0, 360, 0.2f, 0x34424E, 0.8f * al);
        arc(x, y, 1.75f, 0, 360 * M4.clamp(k, 0, 1), 0.3f, rgb, al);
        if (on) disc(x, y, 3.0f, rgb, 0.35f * (flashReduced ? 0.6f : 0.35f + 0.65f * pulse), true);
        icon(ic, x, y, 1.75f, on ? WHITE : rgb, al * (k >= 1 || on ? 1 : 0.6f));
        text(name, x, y - 2.75f, 0.62f, 0.5f, on ? rgb : 0xA8BCCA, al);
    }

    private void reticle(Sim s, float[] eye, float t) {
        int w = s.weapon();
        int col = s.aimedCrit ? GOLD : s.aimed != null ? bad() : WHITE;
        faceFrame(s.aimPoint[0], s.aimPoint[1], s.aimPoint[2], s.head, eye[0], eye[1], eye[2], 0);
        float open = 0.75f + s.recoil * 0.7f + (w == Weapons.THUNDER ? 1.3f : 0);
        disc(0, 0, 0.17f, 0x000000, 0.5f, false);
        disc(0, 0, 0.12f, col, 1, false);
        for (int i = 0; i < 4; i++) {
            float dx = i == 0 ? 1 : i == 1 ? -1 : 0, dy = i == 2 ? 1 : i == 3 ? -1 : 0;
            line(dx * open, dy * open, dx * (open + 0.6f), dy * (open + 0.6f), 0.13f, 0x000000, 0.35f);
            line(dx * open, dy * open, dx * (open + 0.6f), dy * (open + 0.6f), 0.08f, col, 0.95f);
        }
        if (s.reload > 0) {
            float p = s.reloadProgress(), r = 2.1f;
            arc(0, 0, r, 0, 360, 0.12f, 0x20303C, 0.7f);
            arc(0, 0, r, 360 * Sim.PERFECT_A, 360 * Sim.PERFECT_B, 0.26f, s.reloadTried ? 0x705040 : GOLD, 0.95f);
            arc(0, 0, r, 0, 360 * p, 0.1f, WHITE, 0.9f);
            double q = Math.toRadians(90 - 360 * p);
            line((float) Math.cos(q) * (r - 0.5f), (float) Math.sin(q) * (r - 0.5f), (float) Math.cos(q) * (r + 0.5f), (float) Math.sin(q) * (r + 0.5f), 0.13f, WHITE, 1);
        } else {
            float k = (float) s.ammo[w] / s.mag(w);
            arc(0, 0, 1.75f, 130, 130 + 100 * k, 0.07f, k < 0.3f ? bad() : Weapons.ALL[w].color, 0.75f);
        }
        if (s.charge > 0) {
            arc(0, 0, 1.3f, 0, 360 * s.charge, 0.16f, s.charge >= 1 ? WHITE : Weapons.ALL[w].color, 1);
        }
        float hit = Math.max(s.hitMark, s.killMark);
        if (hit > 0) {
            float r0 = 0.7f + (1 - hit) * 0.7f, r1 = r0 + (s.killMark > 0 ? 1.3f : 0.75f);
            int c = s.killMark > 0 ? bad() : s.critMark > 0 ? GOLD : WHITE;
            for (int i = 0; i < 4; i++) {
                float dx = (i & 1) == 0 ? 0.707f : -0.707f, dy = (i & 2) == 0 ? 0.707f : -0.707f;
                line(dx * r0, dy * r0, dx * r1, dy * r1, s.killMark > 0 ? 0.16f : 0.1f, c, Math.min(1, hit * 1.6f));
            }
        }
        if (s.held() > 0) text(String.valueOf(s.held()), 2.7f, -1.4f, 0.9f, 0, CYAN, 1);
    }

    /** Dégâts : arc rouge au bord de la vitre, du côté d'où vient le coup ; coque critique : bord qui respire. */
    private void damage(Sim s, Helmet hm, float t) {
        headFrame(1.2f);
        for (float[] q : s.hurtDirs) {
            if (q[2] <= 0) continue;
            float x = q[0] * s.head[0] + q[1] * s.head[6], z = q[0] * s.head[2] + q[1] * s.head[8];
            // Vue du dessus : devant = haut de la vitre, derrière = bas
            double dirA = Math.atan2(-z, x);
            for (int i = -7; i <= 7; i++) {
                float[] p0 = hm.outline(dirA + i * 0.075, -1.2f), p1 = hm.outline(dirA + (i + 1) * 0.075, -1.2f);
                line(p0[0], p0[1], p1[0], p1[1], 0.75f * (1 - Math.abs(i) / 9f), bad(), q[2] * (flashReduced ? 0.5f : 0.9f));
            }
        }
        float low = M4.clamp(1 - s.hull / (s.hullMax * 0.35f), 0, 1);
        if (low > 0 || s.hurtFlash > 0) {
            float al = Math.max(low * (0.25f + 0.2f * (float) Math.sin(t * 4)), s.hurtFlash * (flashReduced ? 0.25f : 0.55f));
            for (int i = 0; i < 48; i++) {
                float[] p0 = hm.outline(i * Math.PI / 24, -0.5f), p1 = hm.outline((i + 1) * Math.PI / 24, -0.5f);
                line(p0[0], p0[1], p1[0], p1[1], 1.0f, bad(), al);
            }
        }
        // Menace hors champ : chevrons du bon côté
        int left = 0, right = 0;
        float hotL = 0, hotR = 0;
        for (Sim.Enemy e : s.enemies) {
            if (!e.alive() || e.onScreen || e.appear < 0.5f) continue;
            float az = relAz(s, e.x, e.z);
            if (az < 0) {
                left++;
                if (e.attacker) hotL = Math.max(hotL, 0.3f + e.aim);
            } else {
                right++;
                if (e.attacker) hotR = Math.max(hotR, 0.3f + e.aim);
            }
        }
        for (int k = 0; k < 2; k++) {
            int n = k == 0 ? left : right, sg = k == 0 ? -1 : 1;
            float hot = k == 0 ? hotL : hotR;
            if (n == 0) continue;
            float x = sg * (hm.w - 1.6f), al = hot > 0 ? 0.6f + 0.4f * (float) Math.sin(t * 14) : 0.4f;
            int c = hot > 0 ? bad() : ORANGE;
            for (int i = 0; i < Math.min(3, n); i++) {
                float xx = x - sg * i * 1.1f;
                line(xx - sg * 0.9f, 1.6f, xx, 0, 0.17f, c, al);
                line(xx, 0, xx - sg * 0.9f, -1.6f, 0.17f, c, al);
            }
        }
    }

    /** Azimut relatif à la tête (degrés, positif à droite). */
    static float relAz(Sim s, float x, float z) {
        float hx = s.head[0] * x + s.head[6] * z, hz = s.head[2] * x + s.head[8] * z;
        // Regard levé ou baissé : on garde l'azimut du corps
        return (float) Math.toDegrees(Math.atan2(hx, -hz));
    }

    // --- Écrans latéraux ---

    /** Origine et demi-axes de l'écran latéral (côté -1 ou 1), coordonnées -1..1. */
    static void screenFrame(Helmet hm, int side, float[] c, float[] u, float[] v) {
        float az = side * (hm.screenIn + hm.screenOut) / 2, hw = (hm.screenOut - hm.screenIn) / 2;
        float ww = (float) Math.tan(Math.toRadians(hw)) * 0.985f, hh = (float) Math.tan(Math.toRadians(hm.screenH)) * 0.985f;
        double r = Math.toRadians(az);
        c[0] = (float) Math.sin(r) * 1.018f;
        c[1] = 0;
        c[2] = (float) -Math.cos(r) * 1.018f;
        u[0] = (float) Math.cos(r) * ww;
        u[1] = 0;
        u[2] = (float) Math.sin(r) * ww;
        v[0] = v[2] = 0;
        v[1] = hh;
    }

    /** Position sur l'écran latéral : x = -1..1 selon l'azimut (du bord de la vitre au dos), y selon la hauteur. */
    static float screenX(float az, float window, int side) {
        float k = M4.clamp((Math.abs(az) - window) / (180 - window), 0, 1);
        return side * (k * 1.72f - 0.86f);
    }

    static float screenY(float el) {
        return M4.clamp((el - 4) / 40, -0.9f, 0.9f);
    }

    private final float[] sc = new float[3], su = new float[3], sv = new float[3];

    private void sideGrid(Sim s, Helmet hm, int side, float t) {
        screenFrame(hm, side, sc, su, sv);
        planeFrame(true, sc, su, sv);
        float win = s.cfg.window, op = opacity;
        rect(-1, -1, 1, 1, 0x06141C, 1);
        // Sol en perspective et repères d'azimut
        for (int i = 0; i < 5; i++) {
            float y = -0.32f - 0.68f * (i / 5f) * (i / 5f) - 0.03f * i;
            rect(-1, y - 0.004f, 1, y + 0.004f, 0x1C5468, 0.8f - i * 0.1f);
        }
        int[] marks = {45, 90, 135, 180};
        for (int q : marks) {
            if (q < win + 6) continue;
            float x = screenX(q, win, side);
            rect(x - 0.008f, -1, x + 0.008f, 0.86f, q == 90 ? 0x2C8098 : 0x1C5468, 0.7f);
        }
        float sweep = (t * 0.45f) % 1;
        float sx = side * (sweep * 2 - 1);
        rect(sx - 0.02f, -1, sx + 0.02f, 1, CYAN, 0.16f);
        int n = 0;
        boolean hot = false;
        for (Sim.Enemy e : s.enemies) if (e.alive() && !e.onScreen && (relAz(s, e.x, e.z) < 0) == (side < 0)) {
            n++;
            hot |= e.attacker && e.aim > 0.3f;
        }
        // Textes : largeur réelle de l'écran ≈ 0,45 fois sa hauteur
        float asp = M4.len(su[0], su[1], su[2]) / sv[1];
        float[] tu = {su[0] / asp, 0, su[2] / asp};
        planeFrame(true, sc, tu, sv);
        text(side < 0 ? "GAUCHE" : "DROITE", 0, 0.92f, 0.052f, 0.5f, hot ? bad() : CYAN, op);
        text("90°", screenX(90, win, side) * asp, -0.93f, 0.04f, 0.5f, DIM, op);
        text("DOS", side * 0.8f * asp, -0.93f, 0.04f, 0.5f, DIM, op);
        if (n > 0) text(String.valueOf(n), -side * 0.82f * asp, 0.92f, 0.07f, 0.5f, hot ? bad() : WHITE, op);
        if (hot && (flashReduced || (t * 5) % 1 < 0.6f)) {
            for (int k = -1; k <= 1; k += 2) {
                line(-asp, k * 0.985f, asp, k * 0.985f, 0.018f, bad(), 1);
                line(k * asp * 0.98f, -1, k * asp * 0.98f, 1, 0.014f, bad(), 1);
            }
        }
        // Projectiles et bonus hors champ, distances
        for (Sim.Shot q : s.shots) {
            if (q.caught || q.thrown) continue;
            float az = relAz(s, q.x, q.z);
            if (Math.abs(az) < win || (az < 0) != (side < 0)) continue;
            float l = (float) Math.hypot(q.x, q.z);
            disc(screenX(az, win, side) * asp, screenY((float) Math.toDegrees(Math.atan2(q.y, l))), 0.05f, q.color, 1, true);
        }
        for (Sim.Pickup q : s.pickups) {
            float az = relAz(s, q.x, q.z);
            if (Math.abs(az) < win || (az < 0) != (side < 0)) continue;
            icon(Icons.PLUS, screenX(az, win, side) * asp, -0.25f, 0.13f, GREEN, 1);
        }
        for (Sim.Rift q : s.rifts) {
            float az = relAz(s, q.x, q.z);
            if (Math.abs(az) < win || (az < 0) != (side < 0) || q.close > 0) continue;
            float x = screenX(az, win, side) * asp, y = screenY((float) Math.toDegrees(Math.atan2(q.y, Math.hypot(q.x, q.z))));
            arc(x, y, 0.13f + 0.02f * (float) Math.sin(t * 6), 0, 360, 0.014f, q.color, 0.9f);
        }
        for (Sim.Enemy e : s.enemies) {
            if (!e.alive() || e.onScreen || (relAz(s, e.x, e.z) < 0) != (side < 0)) continue;
            float x = screenX(relAz(s, e.x, e.z), win, side) * asp, l = (float) Math.hypot(e.x, e.z);
            float y = screenY((float) Math.toDegrees(Math.atan2(e.cy(), l)));
            text(Math.round(l) + " m", x, y - 0.14f - 0.8f / Math.max(2.5f, l), 0.055f, 0.5f, e.attacker ? bad() : WHITE, op);
        }
    }
}
