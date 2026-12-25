package org.opengvr.core;

import android.app.Activity;
import android.app.AlarmManager;
import android.app.Application;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.Log;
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
    /** Samsung ferme les applications VR ouvertes quand ce mode change : on rouvre la nôtre si c'est arrivé à cause de nous. */
    private static final long REOPEN_MS = 8000;
    private static volatile long switchedOn;

    /** Démarrage du processus : l'utilisateur vient sans doute de toucher l'icône. */
    static void onProcessStart(Context context) {
        if (context.getApplicationContext() instanceof Application) {
            ((Application) context.getApplicationContext()).registerActivityLifecycleCallbacks(new Reopen());
        }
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

    /** L'utilisateur quitte de lui-même : ne pas rouvrir l'application. */
    public static void leaving() {
        switchedOn = 0;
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
                switchedOn = SystemClock.elapsedRealtime();
                Settings.Global.putInt(context.getContentResolver(), KEY, 1);
            }
            return true;
        } catch (Exception e) {
            return false;   // pas de permission, ou téléphone sans service Gear VR
        }
    }

    /** Rouvre une seule fois l'activité que Samsung vient de fermer. */
    private static final class Reopen implements Application.ActivityLifecycleCallbacks {
        @Override
        public void onActivityDestroyed(Activity a) {
            long t = switchedOn;
            if (t == 0 || SystemClock.elapsedRealtime() - t > REOPEN_MS || a.isChangingConfigurations()
                    || a instanceof RefocusActivity) {
                return;
            }
            switchedOn = 0;
            Intent i = new Intent(a.getIntent()).setComponent(a.getComponentName()).setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            Context app = a.getApplicationContext();
            new Handler(Looper.getMainLooper()).postDelayed(() -> {
                try {
                    app.startActivity(i);
                } catch (RuntimeException e) {
                    Log.w("VrDevMode", "Réouverture impossible", e);
                }
            }, 700);
        }

        @Override
        public void onActivityPaused(Activity a) {
        }

        @Override
        public void onActivityCreated(Activity a, Bundle b) {
        }

        @Override
        public void onActivityStarted(Activity a) {
        }

        @Override
        public void onActivityResumed(Activity a) {
        }

        @Override
        public void onActivityStopped(Activity a) {
        }

        @Override
        public void onActivitySaveInstanceState(Activity a, Bundle b) {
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
