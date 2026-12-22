package org.opengvr.star;
public class EphLocal {
    public static void main(String[] a) {
        long t = Long.parseLong(a[0]);
        double lat = Double.parseDouble(a[1]), lon = Double.parseDouble(a[2]);
        Ephemeris e = new Ephemeris();
        e.compute(t);
        float[] m = new float[16];
        double lst = Ephemeris.localSiderealDeg(t, lon);
        Ephemeris.skyToLocal(lat, lst, m, t);
        // zénith dans le repère ciel = transposée * (0,1,0)
        float[] zen = {m[1], m[5], m[9]};
        e.topocentricMoon(zen);
        for (int i = 0; i < Ephemeris.COUNT; i++) {
            float[] v = e.dir[i];
            float x = m[0] * v[0] + m[4] * v[1] + m[8] * v[2];
            float y = m[1] * v[0] + m[5] * v[1] + m[9] * v[2];
            float z = m[2] * v[0] + m[6] * v[1] + m[10] * v[2];
            double alt = Math.toDegrees(Math.asin(y));
            double az = (Math.toDegrees(Math.atan2(x, -z)) + 360) % 360;
            System.out.printf(java.util.Locale.US, "%d %.4f %.4f%n", i, alt, az);
        }
    }
}
