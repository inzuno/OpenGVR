package org.opengvr.core;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.preference.PreferenceManager;
import android.provider.Settings;
import android.util.Log;
import android.view.Surface;

/**
 * Force tout le téléphone en paysage (rotation automatique coupée, écran à 90°) pendant
 * l'utilisation du casque, pour que les applications 2D s'ouvrent aussi en paysage.
 * Les réglages d'origine sont mémorisés et rétablis par release().
 * Nécessite l'autorisation « Modifier les paramètres système » (WRITE_SETTINGS).
 */
public final class LandscapeLock {
    private static final String TAG = "LandscapeLock";
    private static final String KEY_SAVED = "landscape_lock_saved";
    private static final String KEY_ACCEL = "landscape_lock_accel";
    private static final String KEY_USER = "landscape_lock_user";

    private LandscapeLock() {
    }

    public static boolean canWrite(Context c) {
        return Build.VERSION.SDK_INT < 23 || Settings.System.canWrite(c);
    }

    public static void acquire(Context c, boolean reverse) {
        if (!canWrite(c)) {
            Log.i(TAG, "Autorisation « Modifier les paramètres système » absente : paysage non forcé");
            return;
        }
        try {
            SharedPreferences p = PreferenceManager.getDefaultSharedPreferences(c);
            if (!p.getBoolean(KEY_SAVED, false)) {
                p.edit().putBoolean(KEY_SAVED, true)
                        .putInt(KEY_ACCEL, Settings.System.getInt(c.getContentResolver(), Settings.System.ACCELEROMETER_ROTATION, 1))
                        .putInt(KEY_USER, Settings.System.getInt(c.getContentResolver(), Settings.System.USER_ROTATION, 0))
                        .apply();
            }
            Settings.System.putInt(c.getContentResolver(), Settings.System.ACCELEROMETER_ROTATION, 0);
            Settings.System.putInt(c.getContentResolver(), Settings.System.USER_ROTATION,
                    reverse ? Surface.ROTATION_270 : Surface.ROTATION_90);
        } catch (Exception e) {
            Log.w(TAG, "Impossible de forcer le paysage", e);
        }
    }

    public static void release(Context c) {
        SharedPreferences p = PreferenceManager.getDefaultSharedPreferences(c);
        if (!p.getBoolean(KEY_SAVED, false) || !canWrite(c)) {
            return;
        }
        try {
            Settings.System.putInt(c.getContentResolver(), Settings.System.USER_ROTATION, p.getInt(KEY_USER, 0));
            Settings.System.putInt(c.getContentResolver(), Settings.System.ACCELEROMETER_ROTATION, p.getInt(KEY_ACCEL, 1));
        } catch (Exception e) {
            Log.w(TAG, e);
        }
        p.edit().putBoolean(KEY_SAVED, false).apply();
    }
}
