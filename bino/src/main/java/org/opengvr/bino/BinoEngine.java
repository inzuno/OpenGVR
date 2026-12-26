package org.opengvr.bino;

import android.content.Context;
import android.os.Handler;
import android.os.HandlerThread;
import android.util.Log;

import java.io.File;
import java.io.IOException;
import java.util.List;

/**
 * Prépare le paysage en arrière-plan : relief et panorama sur un thread, téléchargement des lieux sur un
 * autre (un serveur lent ne doit pas retarder une correction de position).
 */
public class BinoEngine {
    public interface Listener {
        void onPanorama(Panorama p);

        /** Message d'avancement ou de problème (null : plus rien à dire). Thread de calcul. */
        void onStatus(String text);
    }

    private static final String TAG = "Bino";
    private final Context context;
    private final File dir;
    private final Listener listener;
    private final HandlerThread thread = new HandlerThread("BinoCalcul", android.os.Process.THREAD_PRIORITY_BACKGROUND);
    private final HandlerThread netThread = new HandlerThread("BinoLieux", android.os.Process.THREAD_PRIORITY_BACKGROUND);
    private final Handler handler, net;
    private volatile double wantLat = Double.NaN, wantLon;
    private volatile float eyeHeight = 1.7f;
    // Thread de calcul
    private Terrain terrain;
    private Panorama current;
    private float currentEye;
    private String zone = "";
    private List<Place> zonePlaces;
    private Routes zoneRoutes;
    /** Rivières et sentiers de la zone pas encore reçus. */
    public volatile boolean tracesMissing;
    /** Problème de relief et problème de lieux en cours (null si aucun). */
    private String reliefProblem, placesProblem;
    private int failures;

    public BinoEngine(Context c, Listener l) {
        context = c.getApplicationContext();
        dir = c.getFilesDir();
        listener = l;
        thread.start();
        netThread.start();
        handler = new Handler(thread.getLooper());
        net = new Handler(netThread.getLooper());
    }

    public void release() {
        handler.removeCallbacksAndMessages(null);
        net.removeCallbacksAndMessages(null);
        thread.quitSafely();
        netThread.quitSafely();
    }

    /** Nouvelle position (n'importe quel thread) ; recalcule seulement si l'on a assez bougé. */
    public void moveTo(double lat, double lon) {
        wantLat = lat;
        wantLon = lon;
        update();
    }

    public void setEyeHeight(float m) {
        eyeHeight = m;
        update();
    }

    /** Nouvel essai tout de suite, ou recalcul. */
    public void retry() {
        Net.retry();
        handler.post(() -> {
            current = null;
            terrain = null;
            zone = "";
            failures = 0;
        });
        update();
    }

    private void update() {
        handler.removeCallbacks(job);
        handler.post(job);
    }

    private final Runnable job = this::compute;

    private static String zoneOf(double lat, double lon) {
        return Math.round(lat * 10) + "_" + Math.round(lon * 10);
    }

    private void compute() {
        double lat = wantLat, lon = wantLon;
        if (lat != lat) {
            return;
        }
        boolean here = current != null && currentEye == eyeHeight && Geo.distance(lat, lon, current.lat, current.lon) < 40;
        if (here && terrain.missing == 0) {
            return;
        }
        long t0 = System.currentTimeMillis();
        try {
            boolean first = current == null;
            Terrain t = Terrain.load(dir, lat, lon, terrain, true, (done, total) -> {
                if (first && done % 5 == 0) {
                    listener.onStatus("Relief : " + 100 * done / total + " %");
                }
            });
            terrain = t;
            long t1 = System.currentTimeMillis();
            Panorama p = new Panorama(t, lat, lon, eyeHeight);
            long t2 = System.currentTimeMillis();
            String z = zoneOf(lat, lon);
            if (!z.equals(zone)) {
                zonePlaces = Places.known(dir, context.getAssets(), lat, lon);
                zoneRoutes = Routes.load(dir, lat, lon);
                zone = z;
            }
            p.locate(zonePlaces, zoneRoutes);
            current = p;
            currentEye = eyeHeight;
            listener.onPanorama(p);
            report(p, "relief " + (t1 - t0) + " ms, calcul " + (t2 - t1) + " ms, noms " + (System.currentTimeMillis() - t2) + " ms");
            reliefProblem = t.missing > 0 ? "Relief incomplet : pas de réseau ?" : null;
            if (t.missing > 0) {
                handler.removeCallbacks(job);
                handler.postDelayed(job, 30000);
            }
            if (!Places.has(dir, lat, lon)) {
                if (placesProblem == null) {
                    placesProblem = "Noms principaux affichés · détails en téléchargement…";
                }
                net.removeCallbacks(fetch);
                net.post(fetch);
            } else {
                placesProblem = null;
            }
            tracesMissing = !Routes.has(dir, lat, lon);
            if (tracesMissing) {
                net.removeCallbacks(fetchTraces);
                net.post(fetchTraces);   // après les noms : même thread
            }
            status();
        } catch (Exception e) {
            Log.e(TAG, "Calcul impossible", e);
            listener.onStatus("Calcul du paysage impossible");
        } catch (OutOfMemoryError e) {
            Log.e(TAG, "Mémoire insuffisante", e);
            listener.onStatus("Mémoire insuffisante pour le relief");
        }
    }

    private void status() {
        listener.onStatus(reliefProblem != null ? reliefProblem : placesProblem);
    }

    private static void report(Panorama p, String times) {
        int seen = 0;
        for (Place q : p.places) {
            seen += q.visible ? 1 : 0;
        }
        Log.i(TAG, "Panorama : " + times + ", œil à " + Math.round(p.eye) + " m, " + p.places.size() + " lieux dont "
                + seen + " visibles, tuiles manquantes " + p.terrain.missing);
    }

    /** Lieux détaillés de la zone (thread réseau) ; en cas d'échec, nouvel essai de plus en plus espacé. */
    private final Runnable fetch = this::fetchPlaces;

    private void fetchPlaces() {
        double lat = wantLat, lon = wantLon;
        try {
            Places.fetch(dir, lat, lon);
            handler.post(() -> {
                failures = 0;
                placesProblem = null;
                refreshPlaces();
                status();
            });
        } catch (IOException e) {
            Log.w(TAG, "Lieux : " + e);
            handler.post(() -> {
                failures++;
                placesProblem = "Noms principaux seulement · serveurs injoignables, nouvel essai automatique";
                status();
                net.removeCallbacks(fetch);
                net.postDelayed(fetch, Math.min(300, 15 << Math.min(failures, 5)) * 1000L);
            });
        }
    }

    /** Rivières et sentiers (thread réseau) : plus lourds, donc demandés à part et sans rien bloquer. */
    private final Runnable fetchTraces = this::fetchRoutes;
    private int traceFailures;

    private void fetchRoutes() {
        double lat = wantLat, lon = wantLon;
        try {
            Routes.fetch(dir, lat, lon);
            traceFailures = 0;
            handler.post(() -> {
                refreshPlaces();
                tracesMissing = !Routes.has(dir, wantLat, wantLon);
            });
        } catch (IOException e) {
            Log.w(TAG, "Tracés : " + e);
            traceFailures++;
            net.removeCallbacks(fetchTraces);
            net.postDelayed(fetchTraces, Math.min(600, 30 << Math.min(traceFailures, 5)) * 1000L);
        }
    }

    private void refreshPlaces() {
        Panorama p = current;
        if (p == null) {
            return;
        }
        try {
            zonePlaces = Places.known(dir, context.getAssets(), p.lat, p.lon);
            zoneRoutes = Routes.load(dir, p.lat, p.lon);
            zone = zoneOf(p.lat, p.lon);
            p.locate(zonePlaces, zoneRoutes);
            listener.onPanorama(p);
            report(p, "détails reçus");
        } catch (IOException e) {
            Log.w(TAG, "Lieux", e);
        }
    }

    /** Télécharge un endroit pour s'en servir plus tard sans réseau. */
    public void prepare(double lat, double lon, String name) {
        net.post(() -> {
            Terrain t = Terrain.load(dir, lat, lon, null, false, (done, total) -> {
                if (done % 5 == 0) {
                    listener.onStatus(name + " : relief " + 100 * done / total + " %");
                }
            });
            listener.onStatus(name + " : recherche des lieux…");
            boolean ok = false;
            for (int i = 0; i < 3 && !ok; i++) {
                try {
                    Places.fetch(dir, lat, lon);
                    ok = true;
                } catch (IOException e) {
                    Log.w(TAG, "Lieux : " + e);
                }
            }
            boolean traces = false;
            listener.onStatus(name + " : rivières et sentiers…");
            for (int i = 0; i < 2 && !traces; i++) {
                try {
                    Routes.fetch(dir, lat, lon);
                    traces = true;
                } catch (IOException e) {
                    Log.w(TAG, "Tracés : " + e);
                }
            }
            listener.onStatus(t.missing > 0 ? name + " : relief incomplet, à refaire"
                    : ok ? name + (traces ? " : prêt, utilisable sans réseau" : " : prêt, sauf rivières et sentiers (à refaire)")
                    : name + " : relief prêt, noms principaux seulement (serveur occupé, à refaire)");
        });
    }

    /** Taille des données gardées (octets). */
    public long dataSize() {
        return size(new File(dir, "relief")) + size(new File(dir, "lieux"));
    }

    public void clearData() {
        handler.post(() -> {
            delete(new File(dir, "relief"));
            delete(new File(dir, "lieux"));
            listener.onStatus("Données effacées");
        });
    }

    private static long size(File f) {
        long s = f.length();
        File[] l = f.listFiles();
        for (File c : l == null ? new File[0] : l) {
            s += size(c);
        }
        return s;
    }

    private static void delete(File f) {
        File[] l = f.listFiles();
        for (File c : l == null ? new File[0] : l) {
            delete(c);
        }
        f.delete();
    }
}
