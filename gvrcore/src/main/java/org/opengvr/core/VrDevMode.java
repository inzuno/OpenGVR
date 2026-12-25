package org.opengvr.core;

import android.Manifest;
import android.app.Activity;
import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.InputDevice;

/**
 * Mode développeur du service Samsung Gear VR (vrmode_developer_mode) : nécessaire pour que nos
 * applications s'ouvrent dans le casque (sinon c'est l'accueil Oculus qui démarre), mais Samsung garde
 * alors l'écran allumé en permanence (verrou « VRService:DeveloperMode »). On l'active à l'ouverture d'une
 * application OpenGVR et on le coupe quelques minutes après la dernière, téléphone hors du casque.
 *
 * Quand ce mode change, Samsung ferme l'application VR affichée et tue son processus. À l'activation, on
 * s'efface donc de l'écran, on bascule, puis on revient (deux secondes, seulement si le mode était coupé).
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
    /** Le temps que l'activité quitte l'écran, puis que Samsung ait fini de changer de mode. */
    private static final long LEAVE_MS = 500, SETTLE_MS = 1500;
    private static boolean switching;

    /** Au premier plan : mode développeur activé, cette application en devient « propriétaire ». */
    public static void onResume(Context context) {
        resumed = true;
        if (switching) {
            return;
        }
        ContentResolver r = context.getContentResolver();
        if (context.checkCallingOrSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) != PackageManager.PERMISSION_GRANTED) {
            return;   // on laisse le réglage tel quel
        }
        Settings.Global.putString(r, OWNER, context.getPackageName());
        alarms(context).cancel(off(context));
        if (Settings.Global.getInt(r, KEY, 0) == 1) {
            return;
        }
        if (!(context instanceof Activity) || !hasGearVr(context)) {
            Settings.Global.putInt(r, KEY, 1);
            return;
        }
        switching = true;
        Activity a = (Activity) context;
        Context app = a.getApplicationContext();
        Intent again = new Intent(a.getIntent()).setComponent(a.getComponentName()).setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        Handler h = new Handler(Looper.getMainLooper());
        // Chaque délai part de la fin de l'étape d'avant : à l'ouverture, le fil principal est très occupé
        h.post(() -> {
            a.finishAndRemoveTask();
            h.postDelayed(() -> {
                Settings.Global.putInt(r, KEY, 1);
                h.postDelayed(() -> {
                    switching = false;
                    app.startActivity(again);
                }, SETTLE_MS);
            }, LEAVE_MS);
        });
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
            }
        } catch (Exception ignored) {
            // Pas de permission : on laisse le réglage tel quel
        }
    }

    private static boolean hasGearVr(Context context) {
        try {
            context.getPackageManager().getPackageInfo("com.samsung.android.hmt.vrsvc", 0);
            return true;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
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
