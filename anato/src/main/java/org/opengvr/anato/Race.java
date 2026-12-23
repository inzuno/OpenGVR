package org.opengvr.anato;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Une race de chat : fiche, robe et proportions. Le modèle de base est un chat européen ; les autres
 * races en sont des déformations (illustration, pas un relevé).
 */
final class Race {
    /** Le fichier du chat est agrandi de ce facteur : détails et distances comparables au corps humain. */
    static final float UNIT = 3.2f;

    String name, page, origin, weight, anatomy, coat, character, health;
    float size, legs, head, muzzle, ears, fold, tail, build, length, fur, white;
    int pattern;
    final int[] colors = new int[3];
    int eyes;

    static List<Race> all(Context c) throws Exception {
        JSONArray a = new JSONArray(read(c, "races.json"));
        List<Race> l = new ArrayList<>();
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.getJSONObject(i), s = o.getJSONObject("s");
            Race r = new Race();
            r.name = o.getString("n");
            r.page = o.isNull("w") ? null : o.getString("w");
            r.origin = o.getString("o");
            r.weight = o.getString("p");
            r.anatomy = o.getString("a");
            r.coat = o.getString("c");
            r.character = o.getString("h");
            r.health = o.getString("z");
            r.size = (float) s.optDouble("t", 1);
            r.legs = (float) s.optDouble("p", 1);
            r.head = (float) s.optDouble("l", 1);
            r.muzzle = (float) s.optDouble("m", 1);
            r.ears = (float) s.optDouble("o", 1);
            r.fold = (float) s.optDouble("f", 0);
            r.tail = (float) s.optDouble("q", 1);
            r.build = (float) s.optDouble("c", 1);
            r.length = (float) s.optDouble("a", 1);
            r.fur = (float) s.optDouble("v", 0.5);
            r.white = (float) s.optDouble("b", 0);
            r.pattern = s.optInt("d", 0);
            r.eyes = s.optInt("y", 0x9AA83A);
            JSONArray k = s.getJSONArray("k");
            for (int q = 0; q < 3; q++) r.colors[q] = k.getInt(q);
            l.add(r);
        }
        return l;
    }

    static String read(Context c, String asset) throws Exception {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        try (InputStream in = c.getAssets().open(asset)) {
            byte[] b = new byte[65536];
            for (int n; (n = in.read(b)) > 0; ) o.write(b, 0, n);
        }
        return new String(o.toByteArray(), StandardCharsets.UTF_8);
    }

    /** Fiche complète, paragraphe par paragraphe. */
    String text() {
        return "Morphologie. " + anatomy + "\n\nPelage. " + coat + "\n\nCaractère. " + character + "\n\nSanté. " + health + "\n\nPoids : " + weight + ".\nOrigine : " + origin;
    }

    /** Peau de la truffe et des coussinets : rose si le poil est clair, brique s'il est rayé, sombre s'il est foncé. */
    int leather() {
        int c = colors[pattern == 4 ? 1 : pattern == 6 ? 2 : 0], l = (((c >> 16) & 255) * 3 + ((c >> 8) & 255) * 5 + (c & 255)) / 9;
        if (white >= 0.4f && pattern != 4 || l > 200 || fur < 0.02f) return 0xC98C86;
        if (pattern == 1 || pattern == 2 || pattern == 3 || pattern == 5) return 0xA8645A;
        return l > 100 ? 0x5C5A62 : 0x33292A;
    }

    boolean plain() {
        return size == 1 && legs == 1 && head == 1 && muzzle == 1 && ears == 1 && fold == 0 && tail == 1 && build == 1 && length == 1;
    }

    // --- Déformation (mètres réels : x gauche, y haut, z vers la tête) ---

    private float[] line = {};     // centres des vertèbres de la queue

    /** L'œil reste rond, à l'échelle de la tête. */
    float eyeScale() {
        return size * (1 + (head - 1) * (head > 1 ? 0.5f : 0.8f));
    }

    void tailLine(float[] l) {
        line = l;
    }

    private static float step(float a, float b, float x) {
        x = Math.max(0, Math.min(1, (x - a) / (b - a)));
        return x * x * (3 - 2 * x);
    }

    void warp(float[] p) {
        float x = p[0] / UNIT, y = p[1] / UNIT, z = p[2] / UNIT, wt = 0;
        // Queue : ramenée vers sa base
        if (z < -0.135f && line.length >= 6) {
            float best = 1e9f, arc = 0, at = 0;
            for (int i = 0; i + 5 < line.length; i += 3) {
                float ax = line[i], ay = line[i + 1], az = line[i + 2], dx = line[i + 3] - ax, dy = line[i + 4] - ay, dz = line[i + 5] - az, l2 = dx * dx + dy * dy + dz * dz, len = (float) Math.sqrt(l2);
                float t = ((x - ax) * dx + (y - ay) * dy + (z - az) * dz) / l2;
                t = Math.max(0, i + 8 < line.length ? Math.min(1, t) : t);
                float ex = x - ax - dx * t, ey = y - ay - dy * t, ez = z - az - dz * t, d = ex * ex + ey * ey + ez * ez;
                if (d < best) {
                    best = d;
                    at = arc + t * len;
                }
                arc += len;
            }
            wt = step(0.028f, 0.014f, (float) Math.sqrt(best)) * step(0, 0.022f, at);
            float k = 1 + (tail - 1) * wt;
            x = line[0] + (x - line[0]) * k;
            y = line[1] + (y - line[1]) * k;
            z = line[2] + (z - line[2]) * k;
        }
        float hm = step(0.150f, 0.195f, z) * step(0.12f, 0.17f, y);
        if (hm > 0) {
            // Oreilles
            float side = x < 0 ? -1 : 1, e = hm * step(0.262f, 0.274f, y) * step(0.015f, 0.023f, Math.abs(x));
            if (e > 0) {
                float bx = side * 0.0275f, by = 0.262f, bz = 0.2f;
                if (fold > 0) {
                    float a = 2.3f * step(0.277f, 0.291f, y) * e, dy = y - 0.281f, dz = z - 0.207f, c = (float) Math.cos(a), s = (float) Math.sin(a);
                    if (a > 0) {
                        y = 0.281f + dy * c - dz * s * 0.4f;
                        z = 0.207f + dz * c * 0.7f + dy * s + 0.004f * s;
                    }
                } else if (fold < 0) {
                    float a = -1.5f * step(0.282f, 0.312f, y) * e, dy = y - 0.284f, dz = z - 0.2f, c = (float) Math.cos(a), s = (float) Math.sin(a);
                    y = 0.284f + dy * c - dz * s;
                    z = 0.2f + dz * c + dy * s;
                }
                float k = 1 + (ears - 1) * e;
                x = bx + (x - bx) * k;
                y = by + (y - by) * k;
                z = bz + (z - bz) * k;
            }
            // Museau : raccourci ou allongé ; un nez écrasé remonte entre les yeux
            // Le tour de l'œil n'est pas étiré, pour que les paupières restent contre le globe
            float ox = Math.abs(x) - 0.018f, oy = y - 0.241f, oz = z - 0.237f, eye = step(0.0145f, 0.027f, (float) Math.sqrt(ox * ox + oy * oy + oz * oz));
            float f = step(0.219f, 0.232f, z) * step(0.243f, 0.226f, y) * hm * eye, dz = Math.max(0, z - 0.219f);
            z += dz * (muzzle - 1) * f;
            y += dz * Math.max(0, 1 - muzzle) * 0.4f * f;
            x *= 1 + (head - 1) * hm;
            y += (y - 0.24f) * (head - 1) * 0.45f * hm * (1 - e);
        }
        // Pattes : seule la partie sous le coude et le genou change ; les pieds restent entiers
        float cut = (1 - legs) * 0.12f;
        y -= wt > 0.5f ? cut : cut * Math.max(0, Math.min(1, (y - 0.03f) / 0.12f));
        x *= 1 + (build - 1) * (1 - hm) * (0.45f + 0.55f * step(0.05f, 0.17f, y));
        if (build != 1 && y < 0.2f && z > -0.1f && z < 0.12f) y -= (build - 1) * 0.09f * step(0.2f, 0.16f, y) * step(0.12f, 0.16f, y + cut);
        z += (length - 1) * Math.max(-0.15f, Math.min(0.15f, z));
        p[0] = x * UNIT * size;
        p[1] = y * UNIT * size;
        p[2] = z * UNIT * size;
    }
}
