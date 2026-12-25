package org.opengvr.bino;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Bundle;

/** Position du téléphone (GPS et réseau), tenue à jour tant que l'appli est ouverte. */
class Locator implements LocationListener {
    interface Listener {
        void onPlace(Location l);
    }

    private final Context context;
    private final LocationManager lm;
    private final Listener listener;
    private Location last;

    Locator(Context c, Listener l) {
        context = c;
        listener = l;
        lm = (LocationManager) c.getSystemService(Context.LOCATION_SERVICE);
    }

    boolean allowed() {
        return context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
                || context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    void start() {
        if (!allowed()) {
            return;
        }
        for (String p : lm.getProviders(true)) {
            try {
                Location l = lm.getLastKnownLocation(p);
                if (l != null) {
                    onLocationChanged(l);
                }
                if (!p.equals(LocationManager.PASSIVE_PROVIDER)) {
                    lm.requestLocationUpdates(p, 4000, 10, this);
                }
            } catch (SecurityException | IllegalArgumentException ignored) {
                // Position précise refusée : la position approchée suffit pour commencer
            }
        }
    }

    void stop() {
        lm.removeUpdates(this);
    }

    @Override
    public void onLocationChanged(Location l) {
        // Une position nettement moins précise ne remplace pas une bonne position récente
        if (last != null && l.getTime() - last.getTime() < 60000
                && (l.getTime() < last.getTime() || l.getAccuracy() > Math.max(40, last.getAccuracy() * 1.5f))) {
            return;
        }
        last = l;
        listener.onPlace(l);
    }

    @Override
    public void onProviderEnabled(String provider) {
    }

    @Override
    public void onProviderDisabled(String provider) {
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onStatusChanged(String provider, int status, Bundle extras) {
    }
}
