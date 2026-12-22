package org.opengvr.core;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;

/**
 * Mode développeur du service Samsung Gear VR (vrmode_developer_mode) : nécessaire pour que nos
 * applications s'ouvrent dans le casque, mais Samsung garde alors l'écran allumé en permanence
 * (verrou « VRService:DeveloperMode »). On ne l'active donc que pendant qu'une application
 * OpenGVR est au premier plan, et on le coupe 20 s après la dernière.
 *
 * Nécessite WRITE_SECURE_SETTINGS (accordée par adb :
 * adb shell pm grant <paquet> android.permission.WRITE_SECURE_SETTINGS) ; sans elle, rien ne change.
 */
public final class VrDevMode {
    private static final String KEY = "vrmode_developer_mode";
    /** Dernière application OpenGVR à l'avoir activé (pour ne pas le couper sous les pieds d'une autre). */
    private static final String OWNER = "opengvr_vr_owner";
    private static final long OFF_DELAY_MS = 20000;
    private static final Handler handler = new Handler(Looper.getMainLooper());
    private static Runnable pendingOff;

    private VrDevMode() {
    }

    /** Au premier plan : mode développeur activé, cette application en devient « propriétaire ». */
    public static void onResume(Context context) {
        if (pendingOff != null) {
            handler.removeCallbacks(pendingOff);
            pendingOff = null;
        }
        try {
            Settings.Global.putString(context.getContentResolver(), OWNER, context.getPackageName());
            if (Settings.Global.getInt(context.getContentResolver(), KEY, 0) != 1) {
                Settings.Global.putInt(context.getContentResolver(), KEY, 1);
            }
        } catch (Exception ignored) {
            // Pas de permission (ou téléphone sans service Gear VR) : on laisse le réglage tel quel
        }
    }

    /** Quitte le premier plan : coupe le mode après un délai, si aucune autre appli OpenGVR ne l'a repris. */
    public static void onPause(Context context) {
        Context app = context.getApplicationContext();
        String me = context.getPackageName();
        if (pendingOff != null) {
            handler.removeCallbacks(pendingOff);
        }
        pendingOff = () -> {
            pendingOff = null;
            try {
                String owner = Settings.Global.getString(app.getContentResolver(), OWNER);
                if (me.equals(owner)) {
                    Settings.Global.putInt(app.getContentResolver(), KEY, 0);
                }
            } catch (Exception ignored) {
            }
        };
        handler.postDelayed(pendingOff, OFF_DELAY_MS);
    }
}
