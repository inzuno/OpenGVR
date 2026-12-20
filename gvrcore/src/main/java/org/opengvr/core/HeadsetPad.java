package org.opengvr.core;

import android.os.SystemClock;
import android.view.InputDevice;
import android.view.MotionEvent;

/**
 * Pavé tactile latéral du casque Gear VR, tel qu'Android le voit sans le service Samsung :
 * une souris « sec_hmt Gear VR » qui envoie seulement
 *  - un déplacement relatif (-127, -127) quand le doigt se pose,
 *  - un déplacement (+127, +127) quand il se lève,
 *  - un clic (BTN_MOUSE) pour une tape.
 * Les coordonnées du doigt ne sont pas disponibles : on en tire une tape et un appui long.
 */
public class HeadsetPad {
    private static final long LONG_TOUCH_MS = 900;

    public interface Listener {
        void onHeadsetTap();

        void onHeadsetLongTouch();
    }

    private final Listener listener;
    private long touchDownAt;
    private boolean longFired;
    private long lastTap;

    public HeadsetPad(Listener listener) {
        this.listener = listener;
    }

    public static boolean isHeadset(InputDevice d) {
        if (d == null || d.getName() == null) {
            return false;
        }
        String n = d.getName().toLowerCase();
        return n.contains("sec_hmt") || n.contains("gear vr");
    }

    /** @return vrai si l'événement venait du casque (et a été consommé). */
    public boolean onMotionEvent(MotionEvent ev) {
        if (!isHeadset(ev.getDevice())) {
            return false;
        }
        int action = ev.getActionMasked();
        if (action == MotionEvent.ACTION_BUTTON_PRESS || action == MotionEvent.ACTION_DOWN) {
            return true;
        }
        if (action == MotionEvent.ACTION_BUTTON_RELEASE || action == MotionEvent.ACTION_UP) {
            // Android peut livrer le clic sous deux formes : on n'en garde qu'une.
            long now = SystemClock.uptimeMillis();
            touchDownAt = 0;
            if (now - lastTap > 200) {
                lastTap = now;
                listener.onHeadsetTap();
            }
            return true;
        }
        float rx = ev.getAxisValue(MotionEvent.AXIS_RELATIVE_X);
        if (rx < -60) {
            touchDownAt = SystemClock.uptimeMillis();
            longFired = false;
        } else if (rx > 60) {
            touchDownAt = 0;
        }
        return true;
    }

    /** À appeler régulièrement (par exemple à chaque image) pour détecter l'appui long. */
    public void poll() {
        if (touchDownAt != 0 && !longFired && SystemClock.uptimeMillis() - touchDownAt > LONG_TOUCH_MS) {
            longFired = true;
            listener.onHeadsetLongTouch();
        }
    }
}
