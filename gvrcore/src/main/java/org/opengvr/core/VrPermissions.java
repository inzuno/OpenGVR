package org.opengvr.core;

import android.Manifest;
import android.app.Activity;
import android.content.pm.PackageManager;
import android.os.Build;

import java.util.ArrayList;
import java.util.List;

/** Permissions nécessaires pour trouver et utiliser la manette Gear VR. */
public final class VrPermissions {
    private VrPermissions() {
    }

    /** Demande les permissions manquantes. @return vrai si tout est déjà accordé. */
    public static boolean check(Activity a) {
        if (Build.VERSION.SDK_INT < 23) {
            return true;
        }
        List<String> missing = new ArrayList<>();
        if (Build.VERSION.SDK_INT >= 31) {
            add(a, missing, Manifest.permission.BLUETOOTH_CONNECT);
            add(a, missing, Manifest.permission.BLUETOOTH_SCAN);
        } else {
            add(a, missing, Manifest.permission.ACCESS_FINE_LOCATION);
        }
        if (missing.isEmpty()) {
            return true;
        }
        a.requestPermissions(missing.toArray(new String[0]), 4242);
        return false;
    }

    private static void add(Activity a, List<String> missing, String p) {
        if (a.checkSelfPermission(p) != PackageManager.PERMISSION_GRANTED) {
            missing.add(p);
        }
    }
}
