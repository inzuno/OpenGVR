package org.opengvr.core;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.hardware.input.InputManager;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.InputDevice;

/**
 * Détecte le branchement du téléphone dans le casque (apparition du périphérique d'entrée
 * « sec_hmt Gear VR ») et reprend alors le focus, pour que le système Samsung retire son
 * écran virtuel noir et affiche notre rendu VR.
 */
public class DockWatcher implements InputManager.InputDeviceListener {
    private static final String TAG = "DockWatcher";
    private final Activity activity;
    private final InputManager inputManager;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean registered;

    public DockWatcher(Activity activity) {
        this.activity = activity;
        this.inputManager = (InputManager) activity.getSystemService(Context.INPUT_SERVICE);
    }

    public void start() {
        if (!registered) {
            inputManager.registerInputDeviceListener(this, handler);
            registered = true;
        }
    }

    public void stop() {
        if (registered) {
            inputManager.unregisterInputDeviceListener(this);
            registered = false;
        }
        handler.removeCallbacksAndMessages(null);
    }

    @Override
    public void onInputDeviceAdded(int deviceId) {
        InputDevice d = inputManager.getInputDevice(deviceId);
        if (d == null || !HeadsetPad.isHeadset(d)) {
            return;
        }
        Log.i(TAG, "Casque branché : reprise du focus dans 1,5 s");
        handler.removeCallbacksAndMessages(null);
        // Le système démarre son écran virtuel juste après le branchement : on attend un peu,
        // puis on refait un changement de focus (deux fois, par sécurité).
        handler.postDelayed(this::refocus, 1500);
        handler.postDelayed(this::refocus, 4000);
    }

    private void refocus() {
        if (activity.isFinishing() || activity.isDestroyed()) {
            return;
        }
        try {
            Intent i = new Intent(activity, RefocusActivity.class);
            i.addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION | Intent.FLAG_ACTIVITY_NO_HISTORY);
            activity.startActivity(i);
        } catch (Exception e) {
            Log.w(TAG, e);
        }
    }

    @Override
    public void onInputDeviceRemoved(int deviceId) {
    }

    @Override
    public void onInputDeviceChanged(int deviceId) {
    }
}
