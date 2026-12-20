package org.opengvr.core;

import android.os.SystemClock;

/**
 * Transforme le flux d'états de la manette en événements : appui / relâchement de bouton,
 * appui long, glissement (swipe) et déplacement relatif sur le pavé tactile.
 */
public class ControllerEvents {
    public static final int SWIPE_LEFT = 0, SWIPE_RIGHT = 1, SWIPE_UP = 2, SWIPE_DOWN = 3;
    private static final long LONG_PRESS_MS = 700;
    private static final float SWIPE_MIN = 0.45f;

    public interface Handler {
        default void onButtonDown(int button) {}

        /** @param longPress vrai si l'appui a duré plus de 0,7 s */
        default void onButtonUp(int button, boolean longPress) {}

        /** Appui long détecté pendant que le bouton est encore enfoncé. */
        default void onLongPress(int button) {}

        default void onTouchStart(float x, float y) {}

        /** Déplacement relatif sur le pavé (unités normalisées, -1..1 sur toute la largeur). */
        default void onTouchMove(float dx, float dy) {}

        default void onTouchEnd() {}

        /** Glissement terminé, sans clic du pavé. */
        default void onSwipe(int direction) {}
    }

    private final Handler handler;
    private int lastButtons;
    private final long[] downTime = new long[8];
    private final boolean[] longFired = new boolean[8];
    private boolean touching;
    private float startX, startY, lastX, lastY;
    private boolean clickedDuringTouch;

    public ControllerEvents(Handler handler) {
        this.handler = handler;
    }

    public void feed(ControllerState s) {
        long now = SystemClock.uptimeMillis();
        int changed = s.buttons ^ lastButtons;
        for (int i = 0; i < 6; i++) {
            int b = 1 << i;
            if ((changed & b) != 0) {
                if ((s.buttons & b) != 0) {
                    downTime[i] = now;
                    longFired[i] = false;
                    if (b == GearVrController.BTN_TOUCHPAD) {
                        clickedDuringTouch = true;
                    }
                    handler.onButtonDown(b);
                } else {
                    handler.onButtonUp(b, now - downTime[i] >= LONG_PRESS_MS);
                }
            } else if ((s.buttons & b) != 0 && !longFired[i] && now - downTime[i] >= LONG_PRESS_MS) {
                longFired[i] = true;
                handler.onLongPress(b);
            }
        }
        lastButtons = s.buttons;

        if (s.touching) {
            float x = s.touchNormX(), y = s.touchNormY();
            if (!touching) {
                touching = true;
                clickedDuringTouch = s.pressed(GearVrController.BTN_TOUCHPAD);
                startX = lastX = x;
                startY = lastY = y;
                handler.onTouchStart(x, y);
            } else {
                float dx = x - lastX, dy = y - lastY;
                if (dx != 0 || dy != 0) {
                    handler.onTouchMove(dx, dy);
                }
                lastX = x;
                lastY = y;
            }
        } else if (touching) {
            touching = false;
            handler.onTouchEnd();
            float dx = lastX - startX, dy = lastY - startY;
            if (!clickedDuringTouch && Math.max(Math.abs(dx), Math.abs(dy)) > SWIPE_MIN) {
                if (Math.abs(dx) > Math.abs(dy)) {
                    handler.onSwipe(dx > 0 ? SWIPE_RIGHT : SWIPE_LEFT);
                } else {
                    handler.onSwipe(dy > 0 ? SWIPE_DOWN : SWIPE_UP);
                }
            }
        }
    }
}
