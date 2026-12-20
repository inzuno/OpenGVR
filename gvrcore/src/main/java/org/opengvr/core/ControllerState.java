package org.opengvr.core;

/** Instantané de l'état de la manette Gear VR. */
public class ControllerState {
    public boolean connected;
    /** Masque des boutons GearVrController.BTN_*. */
    public int buttons;
    public boolean touching;
    /** Position brute sur le pavé (0..~250 mesuré sur SM-R325). */
    public int touchX, touchY;
    /** Plus grande valeur vue, pour normaliser. */
    public int touchMax = 250;
    public final float[] accel = new float[3];
    public final float[] gyro = new float[3];
    /** Quaternion manette -> monde (w, x, y, z). */
    public final float[] orientation = {1, 0, 0, 0};
    public int battery = -1;
    public int packets;
    /** Nombre de calibrations « manette retournée » réussies depuis la connexion. */
    public int calibrations;
    public byte[] lastRaw;

    public boolean pressed(int button) {
        return (buttons & button) != 0;
    }

    /** Position normalisée sur le pavé, de -1 à 1 (0 au centre). */
    public float touchNormX() {
        return touchX * 2f / Math.max(touchMax, 1) - 1f;
    }

    public float touchNormY() {
        return touchY * 2f / Math.max(touchMax, 1) - 1f;
    }

    /** Direction pointée par la manette dans le monde (vecteur unitaire). */
    public void pointingDirection(float[] out) {
        float w = orientation[0], x = orientation[1], y = orientation[2], z = orientation[3];
        // R * (0, 0, -1)
        out[0] = -(2 * (x * z + w * y));
        out[1] = -(2 * (y * z - w * x));
        out[2] = -(1 - 2 * (x * x + y * y));
    }

    public ControllerState copy() {
        ControllerState c = new ControllerState();
        c.connected = connected;
        c.buttons = buttons;
        c.touching = touching;
        c.touchX = touchX;
        c.touchY = touchY;
        c.touchMax = touchMax;
        System.arraycopy(accel, 0, c.accel, 0, 3);
        System.arraycopy(gyro, 0, c.gyro, 0, 3);
        System.arraycopy(orientation, 0, c.orientation, 0, 4);
        c.battery = battery;
        c.packets = packets;
        c.calibrations = calibrations;
        c.lastRaw = lastRaw;
        return c;
    }
}
