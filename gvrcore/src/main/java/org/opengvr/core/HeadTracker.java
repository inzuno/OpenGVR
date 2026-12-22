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
 * Suivi de l'orientation de la tête avec les capteurs du téléphone.
 *
 * Repères :
 *  - appareil Android : x à droite, y vers le haut du téléphone (portrait), z sortant de l'écran ;
 *  - monde Android (ENU) : x est, y nord, z haut ;
 *  - monde GL : x droite, y haut, -z devant ; la caméra regarde vers -z.
 */
public class HeadTracker implements SensorEventListener {
    private final SensorManager sensorManager;
    private HandlerThread thread;

    private final Object lock = new Object();
    // Quaternion appareil -> monde (w, x, y, z)
    private final float[] q = {1, 0, 0, 0};
    private final float[] gyro = new float[3];
    private long sampleTimeNs;
    private boolean hasSample;

    private int displayRotation = Surface.ROTATION_90;
    private float yawOffset;
    private boolean recenterPending = true;

    public HeadTracker(Context context) {
        sensorManager = (SensorManager) context.getSystemService(Context.SENSOR_SERVICE);
    }

    public void setDisplayRotation(int rotation) {
        displayRotation = rotation;
    }

    public void start() {
        if (thread != null) {
            return;
        }
        thread = new HandlerThread("HeadTracker", android.os.Process.THREAD_PRIORITY_URGENT_DISPLAY);
        thread.start();
        Handler handler = new Handler(thread.getLooper());

        Sensor rot = sensorManager.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR);
        if (rot == null) {
            rot = sensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR);
        }
        if (rot != null) {
            sensorManager.registerListener(this, rot, SensorManager.SENSOR_DELAY_FASTEST, handler);
        }
        Sensor g = sensorManager.getDefaultSensor(Sensor.TYPE_GYROSCOPE);
        if (g != null) {
            sensorManager.registerListener(this, g, SensorManager.SENSOR_DELAY_FASTEST, handler);
        }
    }

    public void stop() {
        sensorManager.unregisterListener(this);
        if (thread != null) {
            thread.quitSafely();
            thread = null;
        }
    }

    /** Le prochain calcul de pose prendra la direction actuelle du regard comme « devant ». */
    public void recenter() {
        recenterPending = true;
    }

    public boolean hasSample() {
        return hasSample;
    }

    @Override
    public void onSensorChanged(SensorEvent event) {
        synchronized (lock) {
            if (event.sensor.getType() == Sensor.TYPE_GYROSCOPE) {
                gyro[0] = event.values[0];
                gyro[1] = event.values[1];
                gyro[2] = event.values[2];
            } else {
                SensorManager.getQuaternionFromVector(q, event.values);
                sampleTimeNs = event.timestamp;
                hasSample = true;
            }
        }
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {
    }

    /**
     * Calcule la rotation tête -> monde GL (matrice 3x3 en lignes) prédite à l'instant
     * de l'affichage.
     */
    public void getHeadRotation(float[] out3x3, float predictionSeconds) {
        float qw, qx, qy, qz, wx, wy, wz;
        long t;
        synchronized (lock) {
            qw = q[0]; qx = q[1]; qy = q[2]; qz = q[3];
            wx = gyro[0]; wy = gyro[1]; wz = gyro[2];
            t = sampleTimeNs;
        }

        // Prédiction : on fait tourner l'orientation à la vitesse angulaire mesurée.
        float dt = predictionSeconds;
        if (t != 0) {
            dt += Math.max(0, (SystemClock.elapsedRealtimeNanos() - t) / 1e9f);
        }
        dt = Math.min(dt, 0.1f);
        float angle = (float) Math.sqrt(wx * wx + wy * wy + wz * wz) * dt;
        if (angle > 1e-6f) {
            float s = (float) Math.sin(angle / 2) / (angle / dt);
            float dw = (float) Math.cos(angle / 2), dx = wx * s, dy = wy * s, dz = wz * s;
            // q = q * dq (rotation exprimée dans le repère de l'appareil)
            float nw = qw * dw - qx * dx - qy * dy - qz * dz;
            float nx = qw * dx + qx * dw + qy * dz - qz * dy;
            float ny = qw * dy - qx * dz + qy * dw + qz * dx;
            float nz = qw * dz + qx * dy - qy * dx + qz * dw;
            qw = nw; qx = nx; qy = ny; qz = nz;
        }

        // Matrice appareil -> ENU
        float[] r = new float[9];
        quatToMatrix(qw, qx, qy, qz, r);

        // Axes de la caméra (écran en paysage) exprimés dans le repère de l'appareil
        float[] cx, cy;
        if (displayRotation == Surface.ROTATION_270) {
            cx = new float[]{0, 1, 0};
            cy = new float[]{-1, 0, 0};
        } else if (displayRotation == Surface.ROTATION_0) {
            cx = new float[]{1, 0, 0};
            cy = new float[]{0, 1, 0};
        } else if (displayRotation == Surface.ROTATION_180) {
            cx = new float[]{-1, 0, 0};
            cy = new float[]{0, -1, 0};
        } else {
            cx = new float[]{0, -1, 0};
            cy = new float[]{1, 0, 0};
        }
        float[] cz = {0, 0, 1};

        // Colonnes de la rotation caméra -> GL : W * R * axe ; W : (e, n, u) -> (e, u, -n)
        float[][] cols = {mulEnuToGl(r, cx), mulEnuToGl(r, cy), mulEnuToGl(r, cz)};

        if (recenterPending) {
            // Lacet de la direction de regard (-z caméra)
            float fx = -cols[2][0], fz = -cols[2][2];
            yawOffset = (float) Math.atan2(-fx, -fz);
            recenterPending = false;
        }
        float c = (float) Math.cos(-yawOffset), s = (float) Math.sin(-yawOffset);
        for (int i = 0; i < 3; i++) {
            float x = cols[i][0], z = cols[i][2];
            cols[i][0] = c * x + s * z;
            cols[i][2] = -s * x + c * z;
        }
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 3; col++) {
                out3x3[row * 3 + col] = cols[col][row];
            }
        }
    }

    /**
     * Matrice de vue GL (colonne majeure, 4x4) : inverse de la rotation de la tête.
     */
    public void getHeadView(float[] view16, float predictionSeconds) {
        float[] r = new float[9];
        getHeadRotation(r, predictionSeconds);
        // vue = R^T ; en colonne majeure, l'élément (ligne i, colonne j) est en [j*4+i]
        for (int i = 0; i < 3; i++) {
            for (int j = 0; j < 3; j++) {
                view16[j * 4 + i] = r[j * 3 + i];
            }
        }
        view16[3] = view16[7] = view16[11] = 0;
        view16[12] = view16[13] = view16[14] = 0;
        view16[15] = 1;
    }

    private static float[] mulEnuToGl(float[] r, float[] v) {
        float e = r[0] * v[0] + r[1] * v[1] + r[2] * v[2];
        float n = r[3] * v[0] + r[4] * v[1] + r[5] * v[2];
        float u = r[6] * v[0] + r[7] * v[1] + r[8] * v[2];
        return new float[]{e, u, -n};
    }

    static void quatToMatrix(float w, float x, float y, float z, float[] m) {
        float n = w * w + x * x + y * y + z * z;
        float s = n > 0 ? 2f / n : 0;
        float xx = x * x * s, yy = y * y * s, zz = z * z * s;
        float xy = x * y * s, xz = x * z * s, yz = y * z * s;
        float wx = w * x * s, wy = w * y * s, wz = w * z * s;
        m[0] = 1 - yy - zz; m[1] = xy - wz;     m[2] = xz + wy;
        m[3] = xy + wz;     m[4] = 1 - xx - zz; m[5] = yz - wx;
        m[6] = xz - wy;     m[7] = yz + wx;     m[8] = 1 - xx - yy;
    }
}
