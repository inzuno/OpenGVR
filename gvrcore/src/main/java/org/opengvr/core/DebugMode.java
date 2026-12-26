package org.opengvr.core;

import android.content.ContentValues;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.SystemClock;
import android.preference.PreferenceManager;
import android.util.Log;

import java.io.File;

/**
 * Mode debug, désactivé par défaut et activable dans les réglages d'une version signée : commandes d'essai par adb,
 * mesures dans le journal Android et fichiers de mesure. Remplace les versions « Debug » à part.
 *
 * Applis du casque : un seul réglage pour toutes, celui du lanceur OpenGVR (comme la diffusion sur la télé).
 * Applis du téléphone (sans l'autorisation partagée) : chacune le sien.
 */
public final class DebugMode {
    private static final String TAG = "DebugMode";
    private static volatile boolean active;
    private static long readAt;

    private DebugMode() {
    }

    /** Relit le réglage (au plus toutes les deux secondes) ; à appeler au démarrage d'un écran. */
    public static synchronized boolean on(Context c) {
        long now = SystemClock.elapsedRealtime();
        if (readAt == 0 || now - readAt > 2000) {
            readAt = now;
            active = (c.getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) != 0 || setting(c);
            if (active) {
                DebugReport.watchCrashes(c);
            }
        }
        return active;
    }

    /** Dernière valeur lue, sans rien relire : pour le dessin, à chaque image. */
    public static boolean active() {
        return active;
    }

    private static boolean shared(Context c) {
        return Build.VERSION.SDK_INT < 23
                || c.checkSelfPermission("org.opengvr.permission.LIBRARY") == PackageManager.PERMISSION_GRANTED;
    }

    private static Uri launcher(Context c) {
        String master = shared(c) ? VrSettings.masterPackage(c) : null;
        return master == null ? null : Uri.parse("content://" + master + ".optics");
    }

    /** Valeur du réglage, sans tenir compte des versions de développement (toujours en mode debug). */
    public static boolean setting(Context c) {
        Uri u = launcher(c);
        if (u != null) {
            try (Cursor q = c.getContentResolver().query(u, null, null, null, null)) {
                int i = q != null && q.moveToFirst() ? q.getColumnIndex(VrSettings.KEY_DEBUG) : -1;
                if (i >= 0) {
                    return q.getInt(i) != 0;
                }
            } catch (Exception e) {
                Log.w(TAG, "Réglage du lanceur inaccessible", e);
            }
        }
        return local(c);
    }

    static boolean local(Context c) {
        return PreferenceManager.getDefaultSharedPreferences(c).getBoolean(VrSettings.KEY_DEBUG, false);
    }

    static void setLocal(Context c, boolean on) {
        PreferenceManager.getDefaultSharedPreferences(c).edit().putBoolean(VrSettings.KEY_DEBUG, on).apply();
    }

    public static void set(Context c, boolean on) {
        setLocal(c, on);
        Uri u = launcher(c);
        if (u != null) {
            try {
                ContentValues v = new ContentValues();
                v.put(VrSettings.KEY_DEBUG, on);
                c.getContentResolver().update(u, v, null, null);
            } catch (Exception e) {
                Log.w(TAG, "Réglage du lanceur non modifié", e);
            }
        }
        synchronized (DebugMode.class) {
            readAt = 0;
        }
        on(c);
    }

    /** « 1.2.3 » ou « 1.2.3 debug », pour les pages de réglages. */
    public static String version(Context c, String name) {
        return on(c) ? name + " debug" : name;
    }

    /**
     * Nouveau fichier de mesures, dans Android/data/(appli)/files/journaux (lisible par adb, même pour une version
     * signée). Les plus anciens sont effacés : il en reste au plus keep, celui-ci compris.
     */
    public static File newLog(Context c, String prefix, String extension, int keep) {
        File dir = c.getExternalFilesDir("journaux");
        if (dir == null) {
            dir = new File(c.getFilesDir(), "journaux");
        }
        dir.mkdirs();
        File[] old = dir.listFiles((d, n) -> n.startsWith(prefix + "_"));
        if (old != null) {
            java.util.Arrays.sort(old);   // date dans le nom
            for (int i = 0; i <= old.length - keep; i++) {
                old[i].delete();
            }
        }
        return new File(dir, prefix + "_" + new java.text.SimpleDateFormat("yyyyMMdd_HHmmss", java.util.Locale.ROOT)
                .format(new java.util.Date()) + extension);
    }
}
