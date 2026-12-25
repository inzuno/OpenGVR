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
 * Une race de chat ou de chien : fiche, robe et proportions. Les modèles de base sont un chat européen et
 * un chien du pharaon ; les autres races en sont des déformations (illustration, pas un relevé).
 */
final class Race {
    /** Le fichier du chat est agrandi de ce facteur : détails et distances comparables au corps humain. */
    static final float CAT_UNIT = 3.2f, DOG_UNIT = 1.3f;

    /** Photo libre de la race (Wikimedia Commons) : fichier, auteur, licence et page d'origine ; photo null s'il n'y en a pas. */
    String photo, author, license, licenseUrl, source;
    String name, page, origin, weight, anatomy, coat, character, health;
    float size, legs, head, muzzle, ears, fold, tail, build, length, fur, white;
    int pattern;
    final int[] colors = new int[3];
    /** Chien seulement : port de queue, front bombé, masque, barbe, poil frisé, poil égal partout, taille réelle, cuir. */
    boolean dog;
    /** Chat seulement : oreilles ouvertes vers l'extérieur et plantées bas, tête en triangle au profil droit. */
    float spread, wedge;
    float carry, neck = 1, fine = 1, dome, mask, beard, curl, even, real = 1;
    int nose;
    int eyes;

    float unit() {
        return dog ? DOG_UNIT : CAT_UNIT;
    }

    static List<Race> all(Context c, boolean dog) throws Exception {
        JSONArray a = new JSONArray(read(c, dog ? "races_chien.json" : "races.json"));
        List<Race> l = new ArrayList<>();
        JSONObject photos = new JSONObject(read(c, "photos/photos.json")).getJSONObject(dog ? "chien" : "chat");
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.getJSONObject(i), s = o.getJSONObject("s");
            Race r = new Race();
            r.dog = dog;
            r.name = o.getString("n");
            JSONObject f = photos.optJSONObject(r.name);
            if (f != null) {
                r.photo = f.getString("f");
                r.author = f.getString("a");
                r.license = f.getString("l");
                r.licenseUrl = f.optString("u", "");
                r.source = f.getString("p");
            }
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
            if (!dog) {
                r.spread = (float) s.optDouble("x", 0);
                r.wedge = (float) s.optDouble("j", 0);
            }
            if (dog) {
                r.real = r.size;       // montré à la même taille que les autres ; vraie taille au casque
                r.size = 1;
                r.carry = (float) s.optDouble("e", 0);
                r.neck = (float) s.optDouble("w", 1);
                r.fine = (float) s.optDouble("x", 1);
                r.dome = (float) s.optDouble("r", 0);
                r.mask = (float) s.optDouble("g", 0);
                r.beard = (float) s.optDouble("j", 0);
                r.curl = (float) s.optDouble("i", 0);
                r.even = (float) s.optDouble("u", 0);
                r.nose = s.optInt("n", 0x1E191A);
            }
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
        if (dog) return nose;
        int c = colors[pattern == 4 ? 1 : pattern == 6 ? 2 : 0], l = (((c >> 16) & 255) * 3 + ((c >> 8) & 255) * 5 + (c & 255)) / 9;
        if (white >= 0.4f && pattern != 4 || l > 200 || fur < 0.02f) return 0xC98C86;
        if (pattern == 1 || pattern == 2 || pattern == 3 || pattern == 5 || pattern == 7) return 0xA8645A;
        return l > 100 ? 0x5C5A62 : 0x33292A;
    }

    boolean plain() {
        return size == 1 && legs == 1 && head == 1 && muzzle == 1 && ears == 1 && fold == 0 && carry == 0 && dome == 0 && neck == 1 && fine == 1 && tail == 1 && build == 1 && length == 1;
    }

    // --- Déformation (mètres réels : x gauche, y haut, z vers la tête) ---

    private float[] line = {};     // centres des vertèbres de la queue

    /** L'œil reste rond, à l'échelle de la tête. */
    float eyeScale() {
        if (dog) return head;
        return size * (1 + (head - 1) * (head > 1 ? 0.5f : 0.8f));
    }

    void tailLine(float[] l) {
        line = l;
    }

    private static float step(float a, float b, float x) {
        x = Math.max(0, Math.min(1, (x - a) / (b - a)));
        return x * x * (3 - 2 * x);
    }

    /** Queue du chien redressée ou enroulée : angles et points de la nouvelle ligne. */
    private float[] turn, bent;

    private void bend() {
        int n = line.length / 3;
        turn = new float[n];
        bent = new float[n * 3];
        float total = 0, s = 0;
        for (int i = 0; i + 1 < n; i++) total += seg(i);
        for (int i = 0; i < n; i++) {
            int k = Math.min(i, n - 2);
            float now = (float) Math.atan2(line[k * 3 + 4] - line[k * 3 + 1], line[k * 3 + 2] - line[k * 3 + 5]), u = s / total;
            // carry : 1 enroulée sur le dos, 0,5 relevée en sabre, 0 pendante
            float goal = carry < 0 ? -1.0f + 0.55f * u : carry > 0.7f ? 1.25f + 4.3f * u : 0.55f + 0.9f * u;
            turn[i] = (goal - now) * Math.min(1, carry > 0.7f ? 1 : Math.abs(carry) * 2) * step(0, 0.10f, u);
            if (carry == 0) turn[i] = 0;
            if (i + 1 < n) s += seg(i);
        }
        bent[0] = line[0];
        bent[1] = line[1];
        bent[2] = line[2];
        for (int i = 0; i + 1 < n; i++) {
            float a = (turn[i] + turn[i + 1]) / 2, dy = line[i * 3 + 4] - line[i * 3 + 1], dz = line[i * 3 + 2] - line[i * 3 + 5], c = (float) Math.cos(a), q = (float) Math.sin(a), k = tail;
            bent[i * 3 + 3] = 0;
            bent[i * 3 + 4] = bent[i * 3 + 1] + (dy * c + dz * q) * k;
            bent[i * 3 + 5] = bent[i * 3 + 2] - (dz * c - dy * q) * k;
        }
    }

    private float seg(int i) {
        return (float) Math.hypot(line[i * 3 + 4] - line[i * 3 + 1], line[i * 3 + 5] - line[i * 3 + 2]);
    }

    private void warpDog(float[] p) {
        float x = p[0] / DOG_UNIT, y = p[1] / DOG_UNIT, z = p[2] / DOG_UNIT, wt = 0;
        // Queue : chaque point garde sa place autour de l'axe, l'axe change de courbe et de longueur
        if (z < -0.29f && line.length >= 6 && (carry != 0 || tail != 1)) {
            if (turn == null) bend();
            float best = 1e9f, at = 0, arc = 0;
            int bi = 0;
            float bt = 0;
            for (int i = 0; i + 5 < line.length; i += 3) {
                float dy = line[i + 4] - line[i + 1], dz = line[i + 5] - line[i + 2], l2 = dy * dy + dz * dz;
                float t = ((y - line[i + 1]) * dy + (z - line[i + 2]) * dz) / l2;
                t = Math.max(0, i + 8 < line.length ? Math.min(1, t) : t);
                float ey = y - line[i + 1] - dy * t, ez = z - line[i + 2] - dz * t, d = x * x + ey * ey + ez * ez;
                if (d < best) {
                    best = d;
                    bi = i;
                    bt = t;
                    at = arc + t * (float) Math.sqrt(l2);
                }
                arc += (float) Math.sqrt(l2);
            }
            wt = step(0.045f, 0.028f, (float) Math.sqrt(best)) * step(-0.002f, 0.03f, at);
            if (wt > 0) {
                int i = bi / 3;
                float tc = Math.min(1, bt), oy = y - (line[bi + 1] + (line[bi + 4] - line[bi + 1]) * bt), oz = z - (line[bi + 2] + (line[bi + 5] - line[bi + 2]) * bt);
                float a = turn[i] + (turn[i + 1] - turn[i]) * tc, c = (float) Math.cos(a), s = (float) Math.sin(a);
                float ny = bent[bi + 1] + (bent[bi + 4] - bent[bi + 1]) * bt + oy * c - oz * s, nz = bent[bi + 2] + (bent[bi + 5] - bent[bi + 2]) * bt + oz * c + oy * s;
                y += (ny - y) * wt;
                z += (nz - z) * wt;
            }
        }
        float hm = p[2] / DOG_UNIT < 0.2f ? 0 : step(0.235f, 0.30f, z) * step(0.55f, 0.62f, y);
        float side = x < 0 ? -1 : 1;
        if (hm > 0) {
            boolean small = fold == 0 && (ears < 1 || fine < 1);
            if (small) {
                // Petite oreille droite : la conque, évasée sur le côté, rentre vers le crâne ;
                // le pavillon rapetisse autour de son attache et reste un triangle net
                float t = Math.max(fine < 1 ? 0.5f : 0, Math.min(1, (1 - ears) / 0.4f)), a = Math.abs(x);
                a -= Math.max(0, a - 0.050f) * 0.78f * t * hm * step(0.640f, 0.690f, y) * step(0.785f, 0.735f, y) * step(0.36f, 0.335f, z) * step(0.045f, 0.058f, a);
                float e = hm * step(0.700f, 0.735f, y + 0.25f * (a - 0.05f)) * step(0.030f, 0.046f, a) * step(0.345f, 0.325f, z), s = y - 0.722f, up = Math.max(0, s);
                float nx = 0.054f + 0.24f * up * ears + (a - 0.058f - 0.36f * up) * ears * (1 + 0.85f * t * step(-0.004f, 0.012f, s) * (1 - 0.5f * step(0.015f, 0.055f, s)));
                x = side * (a + (nx - a) * e);
                y += (0.722f + s * ears * 1.08f - y) * e;
                z += (0.296f + (z - 0.296f) * ears - z) * e;
            }
            if (fold > 0) {
                float a = Math.abs(x);
                a -= Math.max(0, a - 0.050f) * 0.80f * hm * step(0.640f, 0.690f, y) * step(0.765f, 0.728f, y) * step(0.36f, 0.335f, z) * step(0.045f, 0.058f, a);
                x = side * a;
            }
            // Limite oblique, le long de l'attache de l'oreille quand elle se plie
            float e = fold > 0 ? hm * step(-0.004f, 0.016f, y - 0.728f + 0.55f * (Math.abs(x) - 0.050f)) * step(0.036f, 0.050f, Math.abs(x)) * step(0.345f, 0.325f, z)
                    : hm * step(0.722f, 0.745f, y) * step(0.040f, 0.056f, Math.abs(x)) * step(0.34f, 0.322f, z);
            if (e > 0 && !small) {
                float u = y - 0.733f, s = fold > 0 ? 0.5f * (u + (float) Math.sqrt(u * u + 0.000036f)) : Math.max(0, u), cx = 0.060f + 0.36f * s, cz = 0.295f, ax = Math.abs(x) - cx, az = z - cz;
                if (fold > 0) {
                    // Oreille pliée ou tombante : elle pivote, l'ouverture vers la joue, puis se courbe ;
                    // le bas s'élargit en feuille arrondie
                    float hang = Math.max(0, fold * 2 - 1), base = step(0, 0.03f, s), q0 = Math.min(1, s / 0.074f);
                    float leaf = (float) Math.sqrt(Math.max(0.02f, 1 - (q0 - 0.52f) * (q0 - 0.52f) / 0.25f)) / Math.max(0.12f, Math.min(1, 1.12f - q0));
                    float wide = ax * (0.6f + 0.4f * base) * (1 + (Math.max(1, Math.min(4.5f, leaf)) - 1) * (0.5f + 0.5f * hang) * step(0.1f, 0.45f, q0)), thick = az * (0.7f + 0.3f * base);
                    float s2 = s < 0.074f ? (q0 > 0.8f ? 0.8f + (q0 - 0.8f) * 0.55f : q0) * 0.074f : s;
                    float f = (0.95f + 0.30f * hang) * base * Math.max(0.35f, hang), start = 0.031f * (1 - hang), arc = 0.020f + 0.006f * hang, top = 2.65f + 0.40f * hang;
                    float c = (float) Math.cos(f), q = (float) Math.sin(f), l = s2 * ears, h, d, a;
                    if (l < start) {
                        a = 0;
                        h = l;
                        d = 0;
                    } else {
                        a = Math.min(1, (l - start) / arc) * top;
                        float rad = arc / top, rest = Math.max(0, l - start - arc);
                        h = start + rad * (float) Math.sin(a) + rest * (float) Math.cos(a);
                        d = rad * (1 - (float) Math.cos(a)) + rest * (float) Math.sin(a);
                    }
                    h -= thick * (float) Math.sin(a);
                    d += thick * (float) Math.cos(a);
                    wide *= 1 + (Math.min(1.6f, ears) - 1) * 0.75f;
                    float nx = side * (0.055f + 0.30f * Math.min(s, start) + wide * c + d * q), nz = cz + d * c - wide * q, ny = 0.733f - 0.012f * hang + (u - s) + h;
                    x += (nx - x) * e;
                    y += (ny - y) * e;
                    z += (nz - z) * e;
                } else {
                    float k = 1 + (ears - 1) * e;
                    x = side * (cx + ax * k + 0.36f * s * (k - 1));
                    y = 0.733f + (y - 0.733f) * k;
                    z = cz + az * k;
                    if (fold < 0) {
                        // Oreille « en rose » : couchée vers l'arrière
                        float a = -1.75f * -fold * step(0.008f, 0.05f, s) * e, dy = y - 0.742f, dz = z - 0.295f, c = (float) Math.cos(a), q = (float) Math.sin(a);
                        if (s > 0.008f) {
                            y = 0.742f + dy * c + dz * q * 0.5f;
                            z = 0.295f + dz * c * 0.8f + dy * q;
                        }
                    }
                }
            }
            // Museau ; le tour de l'œil n'est pas étiré
            float ox = Math.abs(x) - 0.026f, oy = y - 0.704f, oz = z - 0.359f, eye = step(0.0145f, 0.052f, (float) Math.sqrt(ox * ox + oy * oy + oz * oz));
            float dz = Math.max(0, z - 0.345f), f = hm * eye * (1 - e);
            z += dz * (muzzle - 1) * f;
            float shortness = Math.max(0, 1 - muzzle);
            y += dz * shortness * 0.22f * f;
            if (fine < 1) {
                // Museau fin : resserré autour de son axe, truffe comprise
                float q = step(-0.015f, 0.075f, z - 0.345f) * hm * (1 - e) * step(0.0145f, 0.045f, (float) Math.sqrt(ox * ox + oy * oy + oz * oz)) * (1 - fine) * 1.15f;
                x *= 1 - q;
                y += (0.664f - y) * q;
            } else x *= 1 + shortness * 0.75f * step(0.0f, 0.05f, dz) * f;
            // Front plus haut, crâne plus large
            if (dome > 0) {
                float up = step(0.700f, 0.735f, y) * (1 - e) * hm * step(0.385f, 0.355f, z);
                y += dome * 0.013f * up * eye;
                z += dome * 0.008f * up * eye * step(0.32f, 0.35f, z);
                x *= 1 + dome * 0.07f * hm * eye * (1 - 0.4f * e);
            }
            // Taille de la tête, autour de la nuque
            x *= 1 + (head - 1) * hm;
            y += (y - 0.655f) * (head - 1) * hm;
            z += (z - 0.285f) * (head - 1) * hm;
        }
        // Cou plus court : la tête descend vers les épaules
        if (neck != 1 && z > 0.1f) {
            float k = step(0, 0.20f, (z - 0.15f) * 0.5f + (y - 0.47f) * 0.87f) * step(0.1f, 0.2f, z);
            y -= (1 - neck) * 0.16f * k;
            z += (1 - neck) * 0.045f * k;
        }
        float cut = (1 - legs) * 0.30f, limb = step(0.36f, 0.30f, y) * (1 - wt);
        // Membres : plus ou moins épais, écartés comme le tronc
        float ax = z > -0.05f ? 0.060f : 0.080f, ox = Math.abs(x) - ax, thick = 1 + (build - 1) * 1.3f;
        float bx = x * (1 + (build - 1) * (1 - hm) * (1 - wt)), lx = side * (ax * build + ox * thick);
        x = bx + (lx - bx) * limb * step(0.012f, 0.03f, Math.abs(x));
        if (z > -0.05f && z < 0.3f) z += (z - 0.150f) * (thick - 1) * limb * step(0.02f, 0.07f, y);
        if (build != 1 && z > -0.32f && z < 0.26f) y -= (build - 1) * 0.16f * step(0.50f, 0.37f, y) * step(0.25f, 0.34f, y) * step(-0.32f, -0.2f, z) * step(0.26f, 0.18f, z);
        y -= wt > 0.5f ? cut : cut * Math.max(0, Math.min(1, (y - 0.05f) / 0.29f));
        if (!plain() && z < -0.25f) z += 0.125f * step(0.44f, 0.06f, y) * step(-0.25f, -0.36f, z) * (1 - wt);
        z += (length - 1) * Math.max(-0.28f, Math.min(0.2f, z));
        p[0] = x * DOG_UNIT;
        p[1] = Math.max(y, 0) * DOG_UNIT;
        p[2] = z * DOG_UNIT;
    }

    void warp(float[] p) {
        if (dog) {
            warpDog(p);
            return;
        }
        float x = p[0] / CAT_UNIT, y = p[1] / CAT_UNIT, z = p[2] / CAT_UNIT, wt = 0;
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
            float side = x < 0 ? -1 : 1, ax0 = Math.abs(x);
            float e = spread > 0 ? hm * step(-0.012f, 0.014f, y - 0.262f + 0.45f * (ax0 - 0.026f)) * step(0.010f, 0.024f, ax0)
                    : hm * step(0.262f, 0.274f, y) * step(0.015f, 0.023f, ax0);
            if (e > 0 && spread > 0) {
                // Grande oreille : agrandie, élargie et basculée vers l'extérieur autour de son attache
                float k = 1 + (ears - 1) * e, u = (ax0 - 0.0275f) * k * (1 + 0.16f * spread * e), v = (y - 0.262f) * k, t = spread * 0.62f * e, c = (float) Math.cos(t), q = (float) Math.sin(t);
                x = side * (0.0275f + 0.0045f * spread * e + u * c + v * q);
                y = 0.262f - 0.0075f * spread * e + v * c - u * q;
                z = 0.2f + (z - 0.2f) * (1 + (k - 1) * 0.55f) + 0.004f * spread * e * step(0, 0.03f, v);
            } else if (e > 0) {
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
            // Crâne bombé entre les oreilles
            float roof = Math.max(0, 1 - (x / 0.026f) * (x / 0.026f));
            y += 0.0065f * roof * hm * step(0.250f, 0.268f, y) * step(0.165f, 0.195f, z) * (1 - e) * (1 - 0.8f * Math.min(1, spread));
            // Museau : raccourci ou allongé ; un nez écrasé remonte entre les yeux
            // Le tour de l'œil n'est pas étiré, pour que les paupières restent contre le globe
            float ox = Math.abs(x) - 0.018f, oy = y - 0.241f, oz = z - 0.237f, eye = step(0.0145f, 0.027f, (float) Math.sqrt(ox * ox + oy * oy + oz * oz));
            float f = step(0.219f, 0.232f, z) * step(0.243f, 0.226f, y) * hm * eye, dz = Math.max(0, z - 0.219f);
            z += dz * (muzzle - 1) * f;
            y += dz * Math.max(0, 1 - muzzle) * 0.4f * f;
            if (wedge > 0) {
                // Joues et museau resserrés vers la truffe, creux du nez comblé
                float near = step(0.0145f, 0.024f, (float) Math.sqrt(ox * ox + oy * oy + oz * oz));
                x *= 1 - 0.30f * wedge * step(0.205f, 0.262f, z) * hm * (1 - e) * near * step(0.246f, 0.226f, y);
                float by = (y - 0.245f) / 0.0085f, bz = (z - 0.2465f) / 0.010f;
                z += 0.0042f * wedge * hm * (float) Math.exp(-by * by - bz * bz) * step(0.013f, 0.004f, Math.abs(x));
            }
            x *= 1 + (head - 1) * hm;
            y += (y - 0.24f) * (head - 1) * 0.45f * hm * (1 - e);
        }
        // Le modèle marche tête baissée : elle est relevée, le regard à l'horizontale
        if (hm > 0) {
            float a = 0.21f * hm, dy = y - 0.232f, dz = z - 0.172f, c = (float) Math.cos(a), s = (float) Math.sin(a);
            y = 0.232f + dy * c + dz * s;
            z = 0.172f + dz * c - dy * s;
        }
        // Port de tête d'un chat arrêté : l'encolure se redresse
        if (z > 0.07f && wt == 0) {
            float k = step(0.075f, 0.185f, z) * step(0.13f, 0.20f, y);
            y += 0.042f * k;
            z -= 0.016f * k;
        }
        // Pattes : seule la partie sous le coude et le genou change ; les pieds restent entiers
        float cut = (1 - legs) * 0.12f;
        y -= wt > 0.5f ? cut : cut * Math.max(0, Math.min(1, (y - 0.03f) / 0.12f));
        x *= 1 + (build - 1) * (1 - hm) * (0.45f + 0.55f * step(0.05f, 0.17f, y));
        if (build != 1 && y < 0.2f && z > -0.1f && z < 0.12f) y -= (build - 1) * 0.09f * step(0.2f, 0.16f, y) * step(0.12f, 0.16f, y + cut);
        z += (length * 0.93f - 1) * Math.max(-0.15f, Math.min(0.15f, z));
        p[0] = x * CAT_UNIT * size;
        p[1] = y * CAT_UNIT * size;
        p[2] = z * CAT_UNIT * size;
    }
}
