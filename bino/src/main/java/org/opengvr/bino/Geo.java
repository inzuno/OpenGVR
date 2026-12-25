package org.opengvr.bino;

/** Géométrie terrestre : distances, azimuts, courbure de la Terre et projection des tuiles. */
public final class Geo {
    public static final double R = 6371008.8;
    /** Réfraction moyenne de l'air : la lumière suit un peu la courbure, on voit plus loin. */
    private static final double REFRACTION = 0.13;

    private Geo() {
    }

    /** Distance au sol (m). */
    public static double distance(double lat1, double lon1, double lat2, double lon2) {
        double p1 = Math.toRadians(lat1), p2 = Math.toRadians(lat2);
        double a = Math.sin((p2 - p1) / 2), b = Math.sin(Math.toRadians(lon2 - lon1) / 2);
        double h = a * a + Math.cos(p1) * Math.cos(p2) * b * b;
        return 2 * R * Math.asin(Math.min(1, Math.sqrt(h)));
    }

    /** Azimut de départ vers le second point (degrés, 0 = nord, 90 = est). */
    public static double bearing(double lat1, double lon1, double lat2, double lon2) {
        double p1 = Math.toRadians(lat1), p2 = Math.toRadians(lat2), dl = Math.toRadians(lon2 - lon1);
        double y = Math.sin(dl) * Math.cos(p2);
        double x = Math.cos(p1) * Math.sin(p2) - Math.sin(p1) * Math.cos(p2) * Math.cos(dl);
        return (Math.toDegrees(Math.atan2(y, x)) + 360) % 360;
    }

    /** Abaissement apparent d'un point à la distance d (courbure moins réfraction, m). */
    public static double drop(double d) {
        return d * d * (1 - REFRACTION) / (2 * R);
    }

    public static double mercX(double lon) {
        return lon / 360 + 0.5;
    }

    public static double mercY(double lat) {
        double s = Math.sin(Math.toRadians(lat));
        return 0.5 - Math.log((1 + s) / (1 - s)) / (4 * Math.PI);
    }

    /** Écart d'angle ramené entre -180 et 180. */
    public static double wrap(double a) {
        a %= 360;
        return a > 180 ? a - 360 : a < -180 ? a + 360 : a;
    }

    /** Direction locale (x est, y haut, -z nord) d'un azimut et d'une hauteur en degrés. */
    public static float[] dir(double azDeg, double elDeg) {
        double a = Math.toRadians(azDeg), e = Math.toRadians(elDeg), c = Math.cos(e);
        return new float[]{(float) (Math.sin(a) * c), (float) Math.sin(e), (float) (-Math.cos(a) * c)};
    }

    private static final String[] CARD = {"N", "NE", "E", "SE", "S", "SO", "O", "NO"};

    public static String cardinal(double az) {
        return CARD[(int) Math.floor((((az % 360) + 382.5) % 360) / 45)];
    }
}
