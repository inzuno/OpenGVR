package org.opengvr.star;

import android.content.Context;

import java.io.BufferedReader;
import java.io.DataInputStream;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.List;

/**
 * Noms des étoiles brillantes (magnitude ≤ 4,5) et fiches des constellations, d'après
 * d3-celestial (BSD) : voir tools/make_star_info.py.
 */
public final class SkyInfo {
    public static class Star {
        public final float x, y, z, mag;
        public final String name, constellation;

        Star(float x, float y, float z, float mag, String name, String constellation) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.mag = mag;
            this.name = name;
            this.constellation = constellation;
        }
    }

    public static class Constellation {
        public final String abbr, fr, latin, genitive;
        /** Centre approximatif (degrés). */
        public final double ra, dec;

        Constellation(String[] f) {
            abbr = f[0];
            fr = f.length > 1 ? f[1] : f[0];
            latin = f.length > 2 ? f[2] : "";
            genitive = f.length > 3 ? f[3] : "";
            ra = f.length > 9 ? Double.parseDouble(f[8]) : 0;
            dec = f.length > 9 ? Double.parseDouble(f[9]) : 0;
        }

        public float[] dir() {
            double r = Math.toRadians(ra), d = Math.toRadians(dec);
            return new float[]{(float) (Math.cos(d) * Math.cos(r)), (float) Math.sin(d),
                    (float) (-Math.cos(d) * Math.sin(r))};
        }
    }

    public final List<Star> stars = new ArrayList<>();
    /** Dans l'ordre des groupes de constellations.bin (Gfx.constNames). */
    public final List<Constellation> constellations = new ArrayList<>();

    public SkyInfo(Context c) {
        try (DataInputStream in = new DataInputStream(new java.io.BufferedInputStream(
                c.getAssets().open("ciel/etoiles_noms.bin")))) {
            int n = in.readInt();
            for (int i = 0; i < n; i++) {
                float x = in.readFloat(), y = in.readFloat(), z = in.readFloat(), m = in.readFloat();
                String name = in.readUTF(), cons = in.readUTF();
                stars.add(new Star(x, y, z, m, name, cons));
            }
        } catch (Exception ignored) {
        }
        try (BufferedReader r = new BufferedReader(new InputStreamReader(
                c.getAssets().open("ciel/constellations_info.tsv"), "UTF-8"))) {
            String line;
            while ((line = r.readLine()) != null) {
                constellations.add(new Constellation(line.split("\t")));
            }
        } catch (Exception ignored) {
        }
    }

    /** Étoile nommée la plus proche de la direction (repère ciel), à moins de maxDeg, ou null. */
    public Star starAt(float dx, float dy, float dz, float maxDeg) {
        float best = (float) Math.cos(Math.toRadians(maxDeg));
        Star found = null;
        for (Star s : stars) {
            float d = s.x * dx + s.y * dy + s.z * dz;
            // Légère préférence pour les plus brillantes
            float score = d + (4.5f - s.mag) * 0.00004f;
            if (d > best && (found == null || score > best)) {
                best = score;
                found = s;
            }
        }
        return found;
    }

    /** Les étoiles les plus brillantes d'une constellation (abréviation), au plus n. */
    public List<Star> brightest(String abbr, int n) {
        List<Star> out = new ArrayList<>();
        for (Star s : stars) {   // déjà triées par éclat
            if (abbr.equals(s.constellation)) {
                out.add(s);
                if (out.size() >= n) {
                    break;
                }
            }
        }
        return out;
    }
}
