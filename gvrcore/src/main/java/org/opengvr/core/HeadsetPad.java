package org.opengvr.core;

import android.os.SystemClock;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;

/**
 * Pavé tactile et boutons du casque Gear VR (périphérique « sec_hmt Gear VR »).
 *
 * En mode VR Android (VrView l'active), le casque envoie des événements tactiles avec
 * position (mesuré sur Galaxy S9) : le doigt se pose toujours au centre de l'écran
 * (1480, 720), puis les déplacements suivent le doigt sur le pavé :
 *  - glisser vers l'AVANT  : x diminue ; vers l'ARRIÈRE : x augmente ;
 *  - glisser vers le HAUT  : y diminue ; vers le BAS    : y augmente.
 * Boutons : Retour = KEYCODE_BACK, Home = KEYCODE_FORWARD, volume = touches de volume.
 *
 * Sans le mode VR Android, le casque n'envoie qu'un déplacement (-127, -127) au toucher et
 * (+127, +127) au relâcher : on en tire seulement la tape et l'appui long.
 */
public class HeadsetPad {
    private static final long LONG_TOUCH_MS = 900;
    private static final long TAP_MAX_MS = 400;
    /** Déplacement (px) en dessous duquel le geste est une tape. */
    private static final float TAP_SLOP = 40;
    /** Déplacement (px) au-delà duquel le geste est un glissement. */
    private static final float SWIPE_MIN = 120;
    /** Pixels correspondant à « tout le pavé » (pour normaliser les déplacements). */
    private static final float PAD_SPAN = 400;

    public static final int SWIPE_FORWARD = 0, SWIPE_BACKWARD = 1, SWIPE_UP = 2, SWIPE_DOWN = 3;

    public interface Listener {
        void onHeadsetTap();

        void onHeadsetLongTouch();

        /** Glissement terminé (SWIPE_*). */
        default void onHeadsetSwipe(int direction) {}

        /**
         * Déplacement du doigt pendant le glissement, normalisé (1 = tout le pavé) :
         * dx positif vers l'arrière, dy positif vers le bas.
         */
        default void onHeadsetScroll(float dx, float dy) {}

        default void onHeadsetBack(boolean longPress) {}

        default void onHeadsetHome(boolean longPress) {}
    }

    private final Listener listener;
    private long touchDownAt;
    private boolean longFired;
    private float downX, downY, lastX, lastY, maxMove;
    private long lastTap;
    private boolean scrolling;

    public HeadsetPad(Listener listener) {
        this.listener = listener;
    }

    /** Heure (uptimeMillis) du dernier geste sur le pavé ou les boutons du casque (voir AimSource). */
    public static volatile long lastInputMs;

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
        long now = SystemClock.uptimeMillis();
        lastInputMs = now;
        int action = ev.getActionMasked();

        // Mode simplifié (sans mode VR Android) : seulement toucher / relâcher en relatif
        float rx = ev.getAxisValue(MotionEvent.AXIS_RELATIVE_X);
        if (action == MotionEvent.ACTION_HOVER_MOVE || action == MotionEvent.ACTION_BUTTON_PRESS
                || action == MotionEvent.ACTION_BUTTON_RELEASE) {
            if (rx < -60) {
                touchDownAt = now;
                longFired = false;
            } else if (rx > 60) {
                touchDownAt = 0;
            }
            if (action == MotionEvent.ACTION_BUTTON_RELEASE) {
                tap(now);
            }
            return true;
        }

        switch (action) {
            case MotionEvent.ACTION_DOWN:
                touchDownAt = now;
                longFired = false;
                scrolling = false;
                downX = lastX = ev.getX();
                downY = lastY = ev.getY();
                maxMove = 0;
                break;
            case MotionEvent.ACTION_MOVE: {
                float x = ev.getX(), y = ev.getY();
                maxMove = Math.max(maxMove, Math.max(Math.abs(x - downX), Math.abs(y - downY)));
                if (maxMove > TAP_SLOP) {
                    scrolling = true;
                    touchDownAt = 0;   // plus d'appui long une fois que le doigt glisse
                    listener.onHeadsetScroll((x - lastX) / PAD_SPAN, (y - lastY) / PAD_SPAN);
                }
                lastX = x;
                lastY = y;
                break;
            }
            case MotionEvent.ACTION_UP: {
                long held = touchDownAt != 0 ? now - touchDownAt : Long.MAX_VALUE;
                touchDownAt = 0;
                float dx = ev.getX() - downX, dy = ev.getY() - downY;
                if (!scrolling && !longFired && held <= TAP_MAX_MS && maxMove <= TAP_SLOP) {
                    tap(now);
                } else if (Math.max(Math.abs(dx), Math.abs(dy)) >= SWIPE_MIN) {
                    if (Math.abs(dx) > Math.abs(dy)) {
                        listener.onHeadsetSwipe(dx < 0 ? SWIPE_FORWARD : SWIPE_BACKWARD);
                    } else {
                        listener.onHeadsetSwipe(dy < 0 ? SWIPE_UP : SWIPE_DOWN);
                    }
                }
                scrolling = false;
                break;
            }
            default:
                break;
        }
        return true;
    }

    private void tap(long now) {
        if (now - lastTap > 200) {
            lastTap = now;
            listener.onHeadsetTap();
        }
    }

    /**
     * Boutons du casque (Retour, Home). Les touches de volume ne sont pas consommées.
     * @return vrai si l'événement venait du casque et a été consommé
     */
    public boolean onKeyEvent(KeyEvent e) {
        if (!isHeadset(e.getDevice())) {
            return false;
        }
        int code = e.getKeyCode();
        if (code == KeyEvent.KEYCODE_VOLUME_UP || code == KeyEvent.KEYCODE_VOLUME_DOWN) {
            return false;
        }
        lastInputMs = SystemClock.uptimeMillis();
        if (e.getAction() == KeyEvent.ACTION_UP) {
            boolean longPress = e.getEventTime() - e.getDownTime() > 700;
            if (code == KeyEvent.KEYCODE_BACK) {
                listener.onHeadsetBack(longPress);
            } else if (code == KeyEvent.KEYCODE_FORWARD) {
                listener.onHeadsetHome(longPress);
            }
        }
        return code == KeyEvent.KEYCODE_BACK || code == KeyEvent.KEYCODE_FORWARD;
    }

    /** À appeler régulièrement (par exemple à chaque image) pour détecter l'appui long. */
    public void poll() {
        if (touchDownAt != 0 && !longFired && SystemClock.uptimeMillis() - touchDownAt > LONG_TOUCH_MS) {
            longFired = true;
            listener.onHeadsetLongTouch();
        }
    }
}
