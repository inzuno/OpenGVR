package org.opengvr.launcher;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.content.Context;
import android.content.Intent;
import android.graphics.Path;
import android.hardware.input.InputManager;
import android.media.AudioManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.InputDevice;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;

import org.opengvr.core.ControllerEvents;
import org.opengvr.core.ControllerState;
import org.opengvr.core.GearVrController;
import org.opengvr.core.HeadsetPad;
import org.opengvr.core.VrSettings;

/**
 * Manette Gear VR dans les applications 2D du téléphone (affichées par l'écran virtuel
 * Samsung dans le casque) : le pavé fait défiler, la gâchette ou le clic du pavé touche
 * le centre de l'écran, Retour = retour Android, Home = revenir à OpenGVR.
 *
 * Actif seulement quand le téléphone est dans le casque et qu'une application autre
 * qu'OpenGVR/MoonlightGVR est au premier plan (ces dernières gèrent la manette elles-mêmes).
 */
public class ControllerAccessibilityService extends AccessibilityService
        implements GearVrController.Listener, ControllerEvents.Handler {
    private static final String TAG = "OpenGVR-A11y";

    private final Handler ui = new Handler(Looper.getMainLooper());
    private GearVrController controller;
    private final ControllerEvents events = new ControllerEvents(this);
    private InputManager inputManager;
    private AudioManager audio;
    private boolean active;
    private String foreground = "";

    // Défilement : déplacement accumulé sur le pavé, envoyé par petits gestes
    private float accX, accY;
    private long lastGesture;
    private int screenW, screenH;

    @Override
    protected void onServiceConnected() {
        controller = new GearVrController(this);
        controller.setListener(this);
        controller.applySettings(VrSettings.load(this));
        inputManager = (InputManager) getSystemService(Context.INPUT_SERVICE);
        audio = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        inputManager.registerInputDeviceListener(new InputManager.InputDeviceListener() {
            @Override
            public void onInputDeviceAdded(int id) {
                update();
            }

            @Override
            public void onInputDeviceRemoved(int id) {
                update();
            }

            @Override
            public void onInputDeviceChanged(int id) {
            }
        }, ui);
        update();
    }

    private boolean headsetDocked() {
        for (int id : inputManager.getInputDeviceIds()) {
            InputDevice d = inputManager.getInputDevice(id);
            if (d != null && HeadsetPad.isHeadset(d)) {
                return true;
            }
        }
        return false;
    }

    /** Les applications OpenGVR gèrent elles-mêmes la manette. */
    private static boolean isOwnApp(String pkg) {
        return pkg.startsWith("org.opengvr.");
    }

    /** Fenêtres qui ne changent pas l'application « au premier plan ». */
    private static boolean isTransient(String pkg) {
        return pkg.equals("com.android.systemui") || pkg.contains("inputmethod") || pkg.contains("honeyboard")
                || pkg.equals("android");
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event.getEventType() != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED || event.getPackageName() == null) {
            return;
        }
        String pkg = event.getPackageName().toString();
        if (isTransient(pkg) || pkg.equals("com.samsung.android.hmt.vrsvc")) {
            return;
        }
        foreground = pkg;
        update();
    }

    private void update() {
        // Option « Manette hors d'OpenGVR » (désactivée par défaut : la manette est libérée en quittant)
        boolean allowed = android.preference.PreferenceManager.getDefaultSharedPreferences(this)
                .getBoolean("ctrl_outside", false);
        boolean want = allowed && headsetDocked() && !foreground.isEmpty() && !isOwnApp(foreground);
        if (want == active) {
            return;
        }
        active = want;
        Log.i(TAG, (want ? "Activé" : "Désactivé") + " (premier plan : " + foreground + ")");
        if (want) {
            // Laisse le temps à l'application OpenGVR précédente de libérer la manette
            ui.postDelayed(() -> {
                if (active) {
                    controller.connect();
                }
            }, 800);
        } else {
            controller.disconnect();
        }
    }

    @Override
    public void onInterrupt() {
    }

    @Override
    public void onDestroy() {
        if (controller != null) {
            controller.disconnect();
        }
        super.onDestroy();
    }

    // --- Manette ---

    @Override
    public void onControllerState(ControllerState state) {
        if (active) {
            events.feed(state);
        }
    }

    @Override
    public void onControllerStatus(GearVrController.Status status, String message) {
    }

    private void readScreen() {
        DisplayMetrics dm = new DisplayMetrics();
        ((WindowManager) getSystemService(WINDOW_SERVICE)).getDefaultDisplay().getRealMetrics(dm);
        screenW = dm.widthPixels;
        screenH = dm.heightPixels;
    }

    private void tapCenter() {
        readScreen();
        Path p = new Path();
        p.moveTo(screenW / 2f, screenH / 2f);
        gesture(p, 60);
    }

    private void gesture(Path path, long durationMs) {
        if (Build.VERSION.SDK_INT < 24) {
            return;
        }
        GestureDescription g = new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(path, 0, durationMs)).build();
        dispatchGesture(g, null, null);
    }

    @Override
    public void onTouchStart(float x, float y) {
        accX = accY = 0;
        readScreen();
    }

    @Override
    public void onTouchMove(float dx, float dy) {
        accX += dx;
        accY += dy;
        long now = android.os.SystemClock.uptimeMillis();
        if (now - lastGesture < 120) {
            return;
        }
        // Un glissement sur toute la hauteur du pavé ~ 60 % de l'écran (comme au doigt)
        float mx = accX * screenW * 0.3f, my = accY * screenH * 0.3f;
        if (Math.abs(mx) < 20 && Math.abs(my) < 20) {
            return;
        }
        lastGesture = now;
        accX = accY = 0;
        float cx = screenW / 2f, cy = screenH / 2f;
        Path p = new Path();
        p.moveTo(cx, cy);
        p.lineTo(Math.max(1, Math.min(screenW - 1, cx + mx)), Math.max(1, Math.min(screenH - 1, cy + my)));
        ui.post(() -> gesture(p, 110));
    }

    @Override
    public void onButtonDown(int button) {
        if (button == GearVrController.BTN_VOL_UP || button == GearVrController.BTN_VOL_DOWN) {
            ui.post(() -> audio.adjustStreamVolume(AudioManager.STREAM_MUSIC,
                    button == GearVrController.BTN_VOL_UP ? AudioManager.ADJUST_RAISE : AudioManager.ADJUST_LOWER, 0));
        }
    }

    @Override
    public void onButtonUp(int button, boolean longPress) {
        ui.post(() -> {
            switch (button) {
                case GearVrController.BTN_TRIGGER:
                case GearVrController.BTN_TOUCHPAD:
                    tapCenter();
                    break;
                case GearVrController.BTN_BACK:
                    performGlobalAction(GLOBAL_ACTION_BACK);
                    break;
                case GearVrController.BTN_HOME:
                    // Retour au lanceur OpenGVR
                    Intent i = new Intent(this, LauncherActivity.class);
                    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
                    startActivity(i);
                    break;
                default:
                    break;
            }
        });
    }
}
