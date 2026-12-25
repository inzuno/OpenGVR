package org.opengvr.core;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.InputDevice;

/**
 * Mode développeur du service Samsung Gear VR (vrmode_developer_mode) : nécessaire pour que nos
 * applications s'ouvrent dans le casque (sinon c'est l'accueil Oculus qui démarre), mais Samsung garde
 * alors l'écran allumé en permanence (verrou « VRService:DeveloperMode »). On l'active dès que le
 * processus d'une application OpenGVR démarre (Samsung le lance au toucher de l'icône, avant même de
 * demander le casque), et on le coupe quelques minutes après la dernière, téléphone hors du casque.
 *
 * La coupure passe par une alarme : elle a lieu même si Samsung a arrêté l'application entre-temps.
 *
 * Nécessite WRITE_SECURE_SETTINGS (accordée par adb :
 * adb shell pm grant <paquet> android.permission.WRITE_SECURE_SETTINGS) ; sans elle, rien ne change.
 */
public final class VrDevMode extends BroadcastReceiver {
    private static final String KEY = "vrmode_developer_mode";
    /** Dernière application OpenGVR à l'avoir activé (pour ne pas le couper sous les pieds d'une autre). */
    private static final String OWNER = "opengvr_vr_owner";
    /** Le temps de fermer le casque et de le mettre sur la tête. */
    private static final long OFF_DELAY_MS = 5 * 60_000;
    private static volatile boolean resumed;

    /** Démarrage du processus : l'utilisateur vient sans doute de toucher l'icône. */
    static void onProcessStart(Context context) {
        try {
            android.content.ContentResolver r = context.getContentResolver();
            boolean on = Settings.Global.getInt(r, KEY, 0) == 1;
            // Déjà activé par une autre application : c'est elle qui s'occupe de le couper
            if (on && !context.getPackageName().equals(Settings.Global.getString(r, OWNER))) {
                return;
            }
            if (enable(context)) {
                scheduleOff(context);
            }
        } catch (Exception ignored) {
            // Au démarrage, rien ne doit empêcher l'application de s'ouvrir
        }
    }

    /** Au premier plan : mode développeur activé, cette application en devient « propriétaire ». */
    public static void onResume(Context context) {
        resumed = true;
        if (enable(context)) {
            alarms(context).cancel(off(context));
        }
    }

    /** Quitte le premier plan : coupe le mode après un délai, si aucune autre appli OpenGVR ne l'a repris. */
    public static void onPause(Context context) {
        resumed = false;
        scheduleOff(context);
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        if (resumed) {
            return;
        }
        try {
            if (!context.getPackageName().equals(Settings.Global.getString(context.getContentResolver(), OWNER))) {
                return;
            }
            if (docked()) {
                scheduleOff(context);   // encore dans le casque : on repassera
            } else {
                Settings.Global.putInt(context.getContentResolver(), KEY, 0);
                // L'alarme a pu relancer le processus, qui vient d'en programmer une autre
                alarms(context).cancel(off(context));
            }
        } catch (Exception ignored) {
            // Pas de permission : on laisse le réglage tel quel
        }
    }

    private static boolean enable(Context context) {
        try {
            Settings.Global.putString(context.getContentResolver(), OWNER, context.getPackageName());
            if (Settings.Global.getInt(context.getContentResolver(), KEY, 0) != 1) {
                Settings.Global.putInt(context.getContentResolver(), KEY, 1);
            }
            return true;
        } catch (Exception e) {
            return false;   // pas de permission, ou téléphone sans service Gear VR
        }
    }

    private static boolean docked() {
        for (int id : InputDevice.getDeviceIds()) {
            InputDevice d = InputDevice.getDevice(id);
            if (d != null && HeadsetPad.isHeadset(d)) {
                return true;
            }
        }
        return false;
    }

    private static void scheduleOff(Context context) {
        alarms(context).set(AlarmManager.ELAPSED_REALTIME_WAKEUP, SystemClock.elapsedRealtime() + OFF_DELAY_MS, off(context));
    }

    private static AlarmManager alarms(Context context) {
        return (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
    }

    private static PendingIntent off(Context context) {
        return PendingIntent.getBroadcast(context, 0, new Intent(context, VrDevMode.class),
                PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0));
    }
}
