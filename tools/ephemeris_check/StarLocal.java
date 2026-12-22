package org.opengvr.star;
public class StarLocal {
    public static void main(String[] a) {
        long t = Long.parseLong(a[0]);
        double lat = Double.parseDouble(a[1]), lon = Double.parseDouble(a[2]);
        float[] m = new float[16];
        Ephemeris.skyToLocal(lat, Ephemeris.localSiderealDeg(t, lon), m, t);
        for (int i = 3; i + 1 < a.length; i += 2) {
            double ra = Math.toRadians(Double.parseDouble(a[i])), de = Math.toRadians(Double.parseDouble(a[i + 1]));
            // vecteur du repère ciel, comme etoiles.bin (tools/make_sky.py)
            float[] v = {(float) (Math.cos(de) * Math.cos(ra)), (float) Math.sin(de), (float) (-Math.cos(de) * Math.sin(ra))};
            float x = m[0] * v[0] + m[4] * v[1] + m[8] * v[2];
            float y = m[1] * v[0] + m[5] * v[1] + m[9] * v[2];
            float z = m[2] * v[0] + m[6] * v[1] + m[10] * v[2];
            System.out.printf(java.util.Locale.US, "%.5f %.5f%n", Math.toDegrees(Math.asin(y)), (Math.toDegrees(Math.atan2(x, -z)) + 360) % 360);
        }
    }
}
