package org.opengvr.core;

import android.os.SystemClock;

/**
 * Choix de la visée : manette ou regard. Même manette connectée, un geste sur le pavé ou les
 * boutons du casque passe au regard (manette posée, casque sur la tête) ; on revient à la
 * manette dès qu'on la reprend : bouton, pavé ou mouvement de plus de 12°.
 * Une instance par scène, appelée à chaque image sur le thread GL.
 */
public final class AimSource {
    private static final float MOVE_COS = (float) Math.cos(Math.toRadians(12));
    private long gazeSince = -1;
    private final float[] ref = new float[3], cur = new float[3];

    /** @return vrai si la visée doit suivre la manette. */
    public boolean useController(ControllerState cs) {
        if (cs == null || !cs.connected) {
            gazeSince = -1;
            return false;
        }
        long headset = HeadsetPad.lastInputMs;
        if (headset > 0 && headset != gazeSince && headset > SystemClock.uptimeMillis() - 1000) {
            // Nouveau geste au casque : passage au regard, on retient où pointait la manette
            gazeSince = headset;
            cs.pointingDirection(ref);
            return false;
        }
        if (gazeSince < 0) {
            return true;
        }
        cs.pointingDirection(cur);
        float dot = cur[0] * ref[0] + cur[1] * ref[1] + cur[2] * ref[2];
        if (cs.buttons != 0 || cs.touching || dot < MOVE_COS) {
            gazeSince = -1;   // manette reprise en main
            return true;
        }
        return false;
    }
}
