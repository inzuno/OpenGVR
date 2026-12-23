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

        float size() {
            return Math.max(hi[0] - lo[0], Math.max(hi[1] - lo[1], hi[2] - lo[2]));
        }

        boolean is(String regex) {
            return java.util.regex.Pattern.compile(regex).matcher(key).find();
        }
    }

    static final int STRIDE = 12;
    final boolean female;
    final Part[] parts;
    final ByteBuffer vertices;
    final IntBuffer indices;
    final int nv, ni;

    private Body(boolean f, Part[] p, ByteBuffer v, IntBuffer i, int nv, int ni) {
        female = f;
        parts = p;
        vertices = v;
        indices = i;
        this.nv = nv;
        this.ni = ni;
    }

    static Body load(Context c, boolean female) throws Exception {
        try (InputStream raw = c.getAssets().open(female ? "femme.ana" : "homme.ana");
             DataInputStream in = new DataInputStream(new BufferedInputStream(new GZIPInputStream(raw, 1 << 16), 1 << 16))) {
            byte[] h = new byte[16];
            in.readFully(h);
            ByteBuffer hb = ByteBuffer.wrap(h).order(ByteOrder.LITTLE_ENDIAN);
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
                Look.paint(p);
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
            for (int k = 0; k < 3; k++) {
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
            return new Body(female, parts, v, ib, nv, ni);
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
