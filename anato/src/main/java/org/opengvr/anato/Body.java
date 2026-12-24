package org.opengvr.anato;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.IntBuffer;
import java.nio.charset.StandardCharsets;
import java.util.zip.GZIPInputStream;

/** Un corps : liste des structures et géométrie (sommets de 12 octets, indices 32 bits). */
final class Body {
    static final int SKIN = 0, MUSCLE = 1, BONE = 2, JOINT = 3, VESSEL = 4, NERVE = 5, DIGEST = 6, BREATH = 7, URINE = 8, REPRO = 9, LYMPH = 10, ENDO = 11, SYSTEMS = 12;
    static final String[] SYS = {"Peau et sein", "Muscles", "Squelette", "Articulations", "Cœur et vaisseaux", "Nerfs et sens", "Digestion", "Respiration", "Reins et vessie", "Reproduction", "Défense (lymphe)", "Hormones"};
    static final int[] SYS_COLOR = {0xFFD9A07F, 0xFFC4483C, 0xFFE6DCC0, 0xFF9CC4D6, 0xFFE04848, 0xFFF0CC50, 0xFFD98A5C, 0xFFE79AA0, 0xFFB4614A, 0xFFE78AB4, 0xFF7CC46A, 0xFFB99AE6};

    static final class Part {
        String key;
        int side, sys, layer;            // côté 0 / 1 gauche / 2 droite ; strate 1 à 4 des muscles
        String mat;
        int v0, vn, i0, tn;
        /** Versions allégées (mêmes sommets) : premier indice, triangles, écart au modèle complet (m). */
        int[] lodStart = {}, lodCount = {};
        float[] lodError = {};
        final float[] lo = new float[3], hi = new float[3], axis = new float[3];
        int index;
        float[] rgb;
        int kind;
        /** Repères calculés d'avance pour le chat (voir les constantes ci-dessous), ou -1. */
        int flags = -1;
        /** Texture : 0 aucune, 1 peau, 2 cheveux, sourcils et cils (transparents), 3 yeux. */
        int tex;

        float size() {
            return Math.max(hi[0] - lo[0], Math.max(hi[1] - lo[1], hi[2] - lo[2]));
        }

        boolean is(String regex) {
            return java.util.regex.Pattern.compile(regex).matcher(key).find();
        }
    }

    static final int CAGE = 1, GREAT = 2, COVER = 4, CENTRAL = 8, KEEP = 32, OUTSIDE = 64, SCHEMA = 128;
    static final int MAN = 0, WOMAN = 1, CAT = 2, DOG = 3;
    static final int STRIDE = 12;
    final int who;
    final Race race;
    /** Étendue du corps (repère du corps). */
    final float[] lo = {1e9f, 1e9f, 1e9f}, hi = {-1e9f, -1e9f, -1e9f};
    final Part[] parts;
    final ByteBuffer vertices;
    final IntBuffer indices;
    /** Coordonnées de texture (2 × 16 bits par sommet) et images, pour les corps humains ; sinon null. */
    ByteBuffer uv;
    android.graphics.Bitmap skin, hair;
    final int nv, ni;

    private Body(int who, Race race, Part[] p, ByteBuffer v, IntBuffer i, int nv, int ni) {
        this.who = who;
        this.race = race;
        parts = p;
        vertices = v;
        indices = i;
        this.nv = nv;
        this.ni = ni;
        for (Part q : p) for (int k = 0; k < 3; k++) {
            lo[k] = Math.min(lo[k], q.lo[k]);
            hi[k] = Math.max(hi[k], q.hi[k]);
        }
    }

    boolean animal() {
        return who >= CAT;
    }

    /** Position d'origine de chaque sommet (animaux, mètres réels, 16 bits signés) : la robe ne se déforme pas avec la race. */
    ByteBuffer rest;

    static String sysName(int who, int s) {
        return who >= CAT && s == SKIN ? "Peau et pelage" : SYS[s];
    }

    static Body load(Context c, int who, Race race) throws Exception {
        try (InputStream raw = c.getAssets().open(who == DOG ? "chien.ana" : who == CAT ? "chat.ana" : who == WOMAN ? "femme.ana" : "homme.ana");
             DataInputStream in = new DataInputStream(new BufferedInputStream(new GZIPInputStream(raw, 1 << 16), 1 << 16))) {
            byte[] h = new byte[16];
            in.readFully(h);
            ByteBuffer hb = ByteBuffer.wrap(h).order(ByteOrder.LITTLE_ENDIAN);
            boolean two = h[3] == '5';       // second octet par sommet : extrémités du pelage
            int hl = hb.getInt(4), nv = hb.getInt(8), ni = hb.getInt(12);
            byte[] js = new byte[hl];
            in.readFully(js);
            JSONArray a = new JSONArray(new String(js, StandardCharsets.UTF_8));
            Part[] parts = new Part[a.length()];
            for (int i = 0; i < parts.length; i++) {
                JSONObject o = a.getJSONObject(i);
                Part p = new Part();
                p.index = i;
                p.key = o.getString("e");
                p.side = o.getInt("c");
                p.sys = o.getInt("s");
                p.mat = o.getString("m");
                p.layer = o.optInt("k", 0);
                p.tex = o.optInt("u", 0);
                p.v0 = o.getInt("o");
                p.vn = o.getInt("n");
                p.i0 = o.getInt("i");
                p.tn = o.getInt("t");
                JSONArray lo = o.getJSONArray("lo"), hi = o.getJSONArray("hi"), ax = o.getJSONArray("ax");
                for (int k = 0; k < 3; k++) {
                    p.lo[k] = (float) lo.getDouble(k);
                    p.hi[k] = (float) hi.getDouble(k);
                    p.axis[k] = (float) ax.getDouble(k);
                }
                JSONArray l = o.optJSONArray("l");
                if (l != null) {
                    int q = l.length();
                    p.lodStart = new int[q];
                    p.lodCount = new int[q];
                    p.lodError = new float[q];
                    for (int k = 0; k < q; k++) {
                        p.lodStart[k] = l.getJSONArray(k).getInt(0);
                        p.lodCount[k] = l.getJSONArray(k).getInt(1);
                        p.lodError[k] = (float) l.getJSONArray(k).getDouble(2) / 1000f;
                    }
                }
                if (o.has("g")) {
                    p.flags = o.getInt("g");
                    p.kind = o.getInt("h");
                    Look.set(p, o.getInt("q"), p.kind, p.kind >= Look.FUR ? 0 : p.kind == Look.FIBRE ? 0.2f : 0.1f);
                    // Truffe et coussinets accordés au pelage
                    if (race != null && p.kind == Look.HIDE) Look.set(p, race.leather(), Look.HIDE, 0);
                } else if (p.tex > 0) Look.set(p, 0xD6A184, p.tex == 1 ? Look.HIDE : p.tex == 2 ? Look.HAIR : Look.GLOBE, 0);
                else Look.paint(p);
                parts[i] = p;
            }
            ByteBuffer v = ByteBuffer.allocateDirect(nv * STRIDE).order(ByteOrder.nativeOrder());
            for (int k = 0; k < 3; k++) {
                byte[][] z = planes(in, nv);
                int x = 0;
                for (int i = 0; i < nv; i++) {
                    x += delta(z, i);
                    v.putShort(i * STRIDE + k * 2, (short) x);
                }
            }
            for (Part p : parts) for (int i = p.v0; i < p.v0 + p.vn; i++) v.putShort(i * STRIDE + 6, (short) p.index);
            byte[] n = new byte[nv];
            // Normale (2 octets), puis zone secondaire : tendon, cartilage, racine...
            for (int k = 0; k < (two ? 4 : 3); k++) {
                in.readFully(n);
                byte x = 0;
                for (int i = 0; i < nv; i++) {
                    x += n[i];
                    v.put(i * STRIDE + 8 + k, x);
                }
            }
            IntBuffer ib = ByteBuffer.allocateDirect(ni * 4).order(ByteOrder.nativeOrder()).asIntBuffer();
            byte[][] z = planes(in, ni);
            int x = 0;
            int[] row = new int[8192];
            // Maillages complets, puis les deux niveaux allégés, dans l'ordre du fichier
            for (int level = -1; level < 2; level++) {
                for (Part p : parts) {
                    if (level >= p.lodStart.length) continue;
                    int start = level < 0 ? p.i0 : p.lodStart[level], end = start + 3 * (level < 0 ? p.tn : p.lodCount[level]);
                    for (int i = start; i < end; ) {
                        int m = Math.min(row.length, end - i);
                        for (int q = 0; q < m; q++) {
                            x += delta(z, i + q);
                            row[q] = x + p.v0;
                        }
                        ib.put(row, 0, m);
                        i += m;
                    }
                }
            }
            ib.position(0);
            ByteBuffer rest = race != null ? rest(parts, v, nv, race.unit()) : null;
            if (race != null && !race.plain()) reshape(parts, v, race);
            Body b = new Body(who, race, parts, v, ib, nv, ni);
            b.rest = rest;
            if (h[3] == '6') b.textures(c, in);
            return b;
        }
    }

    private static ByteBuffer rest(Part[] parts, ByteBuffer v, int nv, float unit) {
        ByteBuffer r = ByteBuffer.allocateDirect(nv * 8).order(ByteOrder.nativeOrder());
        for (Part p : parts) for (int i = p.v0; i < p.v0 + p.vn; i++) for (int k = 0; k < 3; k++) {
            float a = p.lo[k] + (v.getShort(i * STRIDE + k * 2) & 0xFFFF) / 65535f * (p.hi[k] - p.lo[k]);
            r.putShort(i * 8 + k * 2, (short) Math.round(a / unit * 32767));
        }
        return r;
    }

    /** Donne à l'animal les proportions de la race : positions et normales recalculées, structure par structure. */
    private static void reshape(Part[] parts, ByteBuffer v, Race race) {
        float[] line = new float[63];
        int n = 0;
        for (int id = race.dog ? 1 : 7600; id < (race.dog ? 22 : 7616); id++) for (Part p : parts) if (p.key.equals(race.dog ? "CHIEN:Vertèbre caudale " + id : "CHAT:" + id)) {
            for (int k = 0; k < 3; k++) line[n++] = race.dog && k == 0 ? 0 : (p.lo[k] + p.hi[k]) / 2 / race.unit();
        }
        race.tailLine(java.util.Arrays.copyOf(line, n));
        float[] a = new float[3], b = new float[3], c = new float[3], d = new float[3], nn = new float[3], q = {};
        final float h = 0.002f;
        for (Part p : parts) {
            if (q.length < p.vn * 3) q = new float[p.vn * 3];
            boolean eye = p.kind == Look.GLOBE;
            float[] mid = {(p.lo[0] + p.hi[0]) / 2, (p.lo[1] + p.hi[1]) / 2, (p.lo[2] + p.hi[2]) / 2}, to = mid.clone();
            if (eye) race.warp(to);
            float[] lo = {1e9f, 1e9f, 1e9f}, hi = {-1e9f, -1e9f, -1e9f};
            for (int i = 0; i < p.vn; i++) {
                int o = (p.v0 + i) * STRIDE;
                for (int k = 0; k < 3; k++) a[k] = p.lo[k] + (v.getShort(o + k * 2) & 0xFFFF) / 65535f * (p.hi[k] - p.lo[k]);
                if (eye) for (int k = 0; k < 3; k++) a[k] = to[k] + (a[k] - mid[k]) * race.eyeScale();      // l'œil reste rond
                else {
                    // Normale : deux tangentes déformées, puis produit vectoriel
                    float nx = v.get(o + 8) / 127f, ny = v.get(o + 9) / 127f, nz = 1 - Math.abs(nx) - Math.abs(ny);
                    if (nz < 0) {
                        float t = (1 - Math.abs(ny)) * (nx >= 0 ? 1 : -1);
                        ny = (1 - Math.abs(nx)) * (ny >= 0 ? 1 : -1);
                        nx = t;
                    }
                    float ux = Math.abs(nx) < 0.6f * (Math.abs(ny) + Math.abs(nz)) ? 1 : 0, uy = 1 - ux;
                    float l = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
                    nx /= l;
                    ny /= l;
                    nz /= l;
                    float tx = uy * nz, ty = -ux * nz, tz = ux * ny - uy * nx;
                    l = (float) Math.sqrt(tx * tx + ty * ty + tz * tz);
                    tx /= l;
                    ty /= l;
                    tz /= l;
                    float sx = ny * tz - nz * ty, sy = nz * tx - nx * tz, sz = nx * ty - ny * tx;
                    b[0] = a[0] + tx * h;
                    b[1] = a[1] + ty * h;
                    b[2] = a[2] + tz * h;
                    c[0] = a[0] + sx * h;
                    c[1] = a[1] + sy * h;
                    c[2] = a[2] + sz * h;
                    race.warp(a);
                    race.warp(b);
                    race.warp(c);
                    for (int k = 0; k < 3; k++) {
                        b[k] -= a[k];
                        c[k] -= a[k];
                    }
                    nn[0] = b[1] * c[2] - b[2] * c[1];
                    nn[1] = b[2] * c[0] - b[0] * c[2];
                    nn[2] = b[0] * c[1] - b[1] * c[0];
                    float s = Math.abs(nn[0]) + Math.abs(nn[1]) + Math.abs(nn[2]);
                    if (s > 1e-14f) {
                        nx = nn[0] / s;
                        ny = nn[1] / s;
                        if (nn[2] < 0) {
                            float t = (1 - Math.abs(ny)) * (nx >= 0 ? 1 : -1);
                            ny = (1 - Math.abs(nx)) * (ny >= 0 ? 1 : -1);
                            nx = t;
                        }
                        v.put(o + 8, (byte) Math.round(nx * 127));
                        v.put(o + 9, (byte) Math.round(ny * 127));
                    }
                }
                for (int k = 0; k < 3; k++) {
                    q[i * 3 + k] = a[k];
                    lo[k] = Math.min(lo[k], a[k]);
                    hi[k] = Math.max(hi[k], a[k]);
                }
            }
            for (int k = 0; k < 3; k++) {
                p.lo[k] = lo[k];
                p.hi[k] = Math.max(hi[k], lo[k] + 1e-6f);
            }
            for (int i = 0; i < p.vn; i++) for (int k = 0; k < 3; k++) v.putShort((p.v0 + i) * STRIDE + k * 2, (short) Math.round((q[i * 3 + k] - lo[k]) / (p.hi[k] - lo[k]) * 65535));
        }
    }

    private void textures(Context c, DataInputStream in) throws Exception {
        int n = 0;
        for (Part p : parts) if (p.tex > 0) n += p.vn;
        uv = ByteBuffer.allocateDirect(nv * 4).order(ByteOrder.nativeOrder());
        for (int k = 0; k < 2; k++) {
            byte[][] z = planes(in, n);
            int x = 0, q = 0;
            for (Part p : parts) if (p.tex > 0) for (int i = p.v0; i < p.v0 + p.vn; i++) {
                x += delta(z, q++);
                uv.putShort(i * 4 + k * 2, (short) x);
            }
        }
        String s = who == WOMAN ? "femme" : "homme";
        try (InputStream a = c.getAssets().open("peau_" + s + ".webp"); InputStream b = c.getAssets().open("poils_" + s + ".webp")) {
            skin = android.graphics.BitmapFactory.decodeStream(a);
            android.graphics.BitmapFactory.Options q = new android.graphics.BitmapFactory.Options();
            q.inPremultiplied = false;       // sinon les mèches fines noircissent
            hair = android.graphics.BitmapFactory.decodeStream(b, null, q);
        }
    }

    private static byte[][] planes(DataInputStream in, int n) throws Exception {
        byte[][] z = {new byte[n], new byte[n], new byte[(n + 7) / 8]};
        for (byte[] b : z) in.readFully(b);
        return z;
    }

    private static int delta(byte[][] z, int i) {
        int a = (z[0][i] & 255) | (z[1][i] & 255) << 8 | (z[2][i >> 3] >> (i & 7) & 1) << 16;
        return (a >>> 1) ^ -(a & 1);
    }

    /** Position d'un sommet (mètres). */
    void vertex(Part p, int i, float[] out) {
        for (int k = 0; k < 3; k++) out[k] = p.lo[k] + (vertices.getShort(i * STRIDE + k * 2) & 0xFFFF) / 65535f * (p.hi[k] - p.lo[k]);
    }
}
