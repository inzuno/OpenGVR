package org.opengvr.core;

import android.content.Context;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.SystemClock;
import android.view.Surface;

/**
 * Orientation du téléphone d'après le gyroscope brut, redressée par la gravité. Le suivi tout fait d'Android
 * corrige le gyroscope par paliers trop grossiers sur certains téléphones (0,21°/s sur un Galaxy S24+ : le cap
 * dérive de plusieurs degrés par minute). Ici la dérive est petite et régulière, donc mesurable : Heading
 * l'estime avec le magnétomètre brut, les moments où le téléphone est immobile et les amers visés.
 *
 * Mêmes repères que HeadTracker : monde GL (x droite, y haut, -z devant), cap de départ quelconque.
 */
public class SteadyTracker implements SensorEventListener {
    /** Journal des capteurs, pour les essais. */
    public interface Log {
        void sensor(int type, long time, float[] values);
    }

    public interface Listener {
        /** Direction du nord magnétique dans le repère du suivi (degrés, sens horaire depuis « devant »). */
        void onNorth(double az, float microTesla);

        /** Une seconde s'est écoulée : vitesse du cap (degrés/s), et plus grand écart à cette vitesse. */
        void onSecond(double rate, double agitation);
    }

    private final SensorManager sensors;
    private final Listener listener;
    private HandlerThread thread;
    private final Object lock = new Object();
    // Quaternion appareil → monde (x est, y nord, z haut, au cap près) ; w, x, y, z
    private final double[] q = {1, 0, 0, 0};
    private final double[] bias = new double[3];
    private final double[] rate = new double[3];
    private boolean ready;
    private long lastGyro;
    private volatile int displayRotation = Surface.ROTATION_90;
    // Moyennes
    private final double[] mag = new double[3];
    private int magCount;
    private long magTime;
    private long secondStart;
    private double secondAz, agitation;
    /** Journal des capteurs (versions de test), ou null. */
    public volatile Log log;

    public SteadyTracker(Context c, Listener l) {
        sensors = (SensorManager) c.getSystemService(Context.SENSOR_SERVICE);
        listener = l;
    }

    /** Vrai si le téléphone a les capteurs nécessaires ; sinon utiliser HeadTracker. */
    public static boolean supported(Context c) {
        SensorManager s = (SensorManager) c.getSystemService(Context.SENSOR_SERVICE);
        return s.getDefaultSensor(Sensor.TYPE_GYROSCOPE_UNCALIBRATED) != null
                && s.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) != null
                && s.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD) != null;
    }

    public void setDisplayRotation(int r) {
        displayRotation = r;
    }

    public void start() {
        if (thread != null) {
            return;
        }
        ready = false;
        lastGyro = 0;
        secondStart = 0;
        thread = new HandlerThread("SteadyTracker", android.os.Process.THREAD_PRIORITY_URGENT_DISPLAY);
        thread.start();
        Handler h = new Handler(thread.getLooper());
        sensors.registerListener(this, sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER), 10000, h);
        sensors.registerListener(this, sensors.getDefaultSensor(Sensor.TYPE_GYROSCOPE_UNCALIBRATED), 5000, h);
        sensors.registerListener(this, sensors.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD), 20000, h);
    }

    public void stop() {
        sensors.unregisterListener(this);
        if (thread != null) {
            thread.quitSafely();
            thread = null;
        }
    }

    @Override
    public void onAccuracyChanged(Sensor s, int accuracy) {
    }

    @Override
    public void onSensorChanged(SensorEvent e) {
        Log g = log;
        if (g != null) {
            g.sensor(e.sensor.getType(), e.timestamp, e.values);
        }
        switch (e.sensor.getType()) {
            case Sensor.TYPE_ACCELEROMETER: gravity(e.values); break;
            case Sensor.TYPE_GYROSCOPE_UNCALIBRATED: gyro(e.timestamp, e.values); break;
            default: magnet(e.values); break;
        }
    }

    private double dtAccel = 0.01;

    private void gravity(float[] a) {
        double n = Math.sqrt(a[0] * a[0] + a[1] * a[1] + a[2] * a[2]);
        if (n < 1) {
            return;
        }
        double x = a[0] / n, y = a[1] / n, z = a[2] / n;
        synchronized (lock) {
            if (!ready) {
                // Départ : la verticale mesurée, cap quelconque
                double w = 1 + z;
                if (w < 1e-6) {
                    q[0] = 0; q[1] = 1; q[2] = 0; q[3] = 0;
                } else {
                    double s = Math.sqrt(w * w + y * y + x * x);
                    q[0] = w / s; q[1] = y / s; q[2] = -x / s; q[3] = 0;
                }
                ready = true;
                return;
            }
            if (Math.abs(n - 9.81) > 0.7) {
                return;   // téléphone secoué : la mesure n'est pas la gravité
            }
            // Verticale prévue dans le repère de l'appareil : troisième ligne de la matrice de rotation
            double ux = 2 * (q[1] * q[3] - q[0] * q[2]), uy = 2 * (q[2] * q[3] + q[0] * q[1]),
                    uz = 1 - 2 * (q[1] * q[1] + q[2] * q[2]);
            double ex = y * uz - z * uy, ey = z * ux - x * uz, ez = x * uy - y * ux;
            rotate(ex * 0.6 * dtAccel, ey * 0.6 * dtAccel, ez * 0.6 * dtAccel);
            bias[0] -= 0.02 * ex * dtAccel;
            bias[1] -= 0.02 * ey * dtAccel;
            bias[2] -= 0.02 * ez * dtAccel;
        }
    }

    private void gyro(long t, float[] v) {
        double az = Double.NaN;
        synchronized (lock) {
            if (lastGyro == 0) {
                if (v.length >= 6) {
                    for (int i = 0; i < 3; i++) {
                        bias[i] = v[3 + i];   // premier biais : celui du système, assez bon pour commencer
                    }
                }
                lastGyro = t;
                return;
            }
            double dt = (t - lastGyro) / 1e9;
            lastGyro = t;
            for (int i = 0; i < 3; i++) {
                rate[i] = v[i] - bias[i];
            }
            if (!ready || dt <= 0 || dt > 0.5) {
                secondStart = 0;
                return;
            }
            rotate(rate[0] * dt, rate[1] * dt, rate[2] * dt);
            az = azimuth();
        }
        if (az != az) {
            secondStart = 0;
            return;
        }
        // Vitesse du cap, seconde par seconde
        if (secondStart == 0 || t - secondStart > 1_500_000_000L) {
            secondStart = t;
            secondAz = az;
            agitation = 0;
            return;
        }
        agitation = Math.max(agitation, Math.abs(Turn.wrap(az - secondAz)));
        if (t - secondStart >= 1_000_000_000L) {
            listener.onSecond(Turn.wrap(az - secondAz) / ((t - secondStart) / 1e9), agitation);
            secondStart = t;
            secondAz = az;
            agitation = 0;
        }
    }

    private void magnet(float[] m) {
        double wx, wy;
        long now = SystemClock.uptimeMillis();
        synchronized (lock) {
            if (!ready) {
                return;
            }
            double[] r = matrix(q);
            wx = r[0] * m[0] + r[1] * m[1] + r[2] * m[2];
            wy = r[3] * m[0] + r[4] * m[1] + r[5] * m[2];
        }
        mag[0] += wx;
        mag[1] += wy;
        mag[2] += Math.sqrt(m[0] * m[0] + m[1] * m[1] + m[2] * m[2]);
        magCount++;
        if (now - magTime >= 200) {
            listener.onNorth(Math.toDegrees(Math.atan2(mag[0], mag[1])), (float) (mag[2] / magCount));
            mag[0] = mag[1] = mag[2] = 0;
            magCount = 0;
            magTime = now;
        }
    }

    /** Petite rotation exprimée dans le repère de l'appareil (radians). */
    private void rotate(double x, double y, double z) {
        double a = Math.sqrt(x * x + y * y + z * z), s = a < 1e-9 ? 0.5 : Math.sin(a / 2) / a, c = Math.cos(a / 2);
        multiply(q, c, x * s, y * s, z * s);
    }

    private static void multiply(double[] q, double w, double x, double y, double z) {
        double a = q[0] * w - q[1] * x - q[2] * y - q[3] * z, b = q[0] * x + q[1] * w + q[2] * z - q[3] * y;
        double c = q[0] * y - q[1] * z + q[2] * w + q[3] * x, d = q[0] * z + q[1] * y - q[2] * x + q[3] * w;
        double n = Math.sqrt(a * a + b * b + c * c + d * d);
        q[0] = a / n;
        q[1] = b / n;
        q[2] = c / n;
        q[3] = d / n;
    }

    private static double[] matrix(double[] q) {
        double w = q[0], x = q[1], y = q[2], z = q[3];
        return new double[]{1 - 2 * (y * y + z * z), 2 * (x * y - z * w), 2 * (x * z + y * w),
                2 * (x * y + z * w), 1 - 2 * (x * x + z * z), 2 * (y * z - x * w),
                2 * (x * z - y * w), 2 * (y * z + x * w), 1 - 2 * (x * x + y * y)};
    }

    /** Cap de la caméra arrière dans le repère du suivi (degrés), ou NaN si elle vise trop haut ou trop bas. */
    private double azimuth() {
        double[] r = matrix(q);
        double e = -r[2], n = -r[5];
        return e * e + n * n < 0.1 ? Double.NaN : Math.toDegrees(Math.atan2(e, n));
    }

    /** Rotation caméra → monde GL (3×3 en lignes), prolongée jusqu'à l'instant de l'affichage. */
    public void getHeadRotation(float[] out, float prediction) {
        double[] p;
        synchronized (lock) {
            p = q.clone();
            double dt = prediction;
            if (lastGyro != 0) {
                dt += Math.max(0, (SystemClock.elapsedRealtimeNanos() - lastGyro) / 1e9);
            }
            dt = Math.min(dt, 0.1);
            double x = rate[0] * dt, y = rate[1] * dt, z = rate[2] * dt, a = Math.sqrt(x * x + y * y + z * z);
            if (a > 1e-6) {
                double s = Math.sin(a / 2) / a;
                multiply(p, Math.cos(a / 2), x * s, y * s, z * s);
            }
        }
        double[] r = matrix(p);
        // Axes de l'écran dans le repère de l'appareil, selon le sens de tenue
        double[][] axes;
        switch (displayRotation) {
            case Surface.ROTATION_0: axes = new double[][]{{1, 0, 0}, {0, 1, 0}, {0, 0, 1}}; break;
            case Surface.ROTATION_180: axes = new double[][]{{-1, 0, 0}, {0, -1, 0}, {0, 0, 1}}; break;
            case Surface.ROTATION_270: axes = new double[][]{{0, 1, 0}, {-1, 0, 0}, {0, 0, 1}}; break;
            default: axes = new double[][]{{0, -1, 0}, {1, 0, 0}, {0, 0, 1}}; break;
        }
        for (int c = 0; c < 3; c++) {
            double[] v = axes[c];
            double e = r[0] * v[0] + r[1] * v[1] + r[2] * v[2], n = r[3] * v[0] + r[4] * v[1] + r[5] * v[2],
                    u = r[6] * v[0] + r[7] * v[1] + r[8] * v[2];
            out[c] = (float) e;
            out[3 + c] = (float) u;
            out[6 + c] = (float) -n;
        }
    }
}
