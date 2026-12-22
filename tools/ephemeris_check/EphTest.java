package org.opengvr.star;
public class EphTest {
    public static void main(String[] a) {
        long[] ts = {Long.parseLong(a[0])};
        Ephemeris e = new Ephemeris();
        for (long t : ts) {
            e.compute(t);
            for (int i = 0; i < Ephemeris.COUNT; i++) {
                float[] v = e.dir[i];
                // repère jeu : x = AD 0, y = pôle, -z = AD 6h
                double ra = Math.toDegrees(Math.atan2(-v[2], v[0]));
                if (ra < 0) ra += 360;
                double dec = Math.toDegrees(Math.asin(v[1]));
                System.out.printf(java.util.Locale.US, "%d %.4f %.4f %.5f%n", i, ra, dec, e.distance[i]);
            }
        }
    }
}
