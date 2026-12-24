package org.opengvr.core;

import android.content.Context;
import android.opengl.GLSurfaceView;
import android.util.DisplayMetrics;
import android.view.WindowManager;

import org.opengvr.core.tv.TvLink;

/** Vue plein écran qui affiche une VrScene en stéréo pour le Gear VR. */
public class VrView extends GLSurfaceView {
    private final HeadTracker tracker;
    private final StereoRenderer renderer;
    private final boolean reverseLandscape;
    private DockWatcher dockWatcher;

    public VrView(Context context, VrScene scene, VrSettings settings) {
        super(context);
        // Essais à distance (versions de test) : s'afficher par-dessus l'écran verrouillé, sans le déverrouiller
        if (debuggable() && ((android.app.Activity) context).getIntent().getBooleanExtra("essai", false)
                && android.os.Build.VERSION.SDK_INT >= 27) {
            ((android.app.Activity) context).setShowWhenLocked(true);
            ((android.app.Activity) context).setTurnScreenOn(true);
        }
        tracker = new HeadTracker(context);
        DisplayMetrics dm = new DisplayMetrics();
        WindowManager wm = (WindowManager) context.getSystemService(Context.WINDOW_SERVICE);
        wm.getDefaultDisplay().getRealMetrics(dm);
        reverseLandscape = settings.reverseLandscape;
        tracker.setDisplayRotation(landscapeRotation(wm.getDefaultDisplay().getRotation()));

        // Contexte ES 3 seulement si la scène veut l'anticrénelage (les shaders ES 2 y marchent aussi)
        setEGLContextClientVersion(scene.samples() > 0 ? 3 : 2);
        setEGLConfigChooser(8, 8, 8, 8, 16, 0);
        setPreserveEGLContextOnPause(true);
        renderer = new StereoRenderer(tracker, scene, settings, dm.xdpi, dm.ydpi);
        setRenderer(renderer);
        setRenderMode(RENDERMODE_CONTINUOUSLY);
        setKeepScreenOn(true);
        setFocusable(true);
        setFocusableInTouchMode(true);
        // Le pavé du casque est vu comme une souris : on masque son curseur.
        if (android.os.Build.VERSION.SDK_INT >= 24) {
            setPointerIcon(android.view.PointerIcon.getSystemIcon(context, android.view.PointerIcon.TYPE_NULL));
        }
    }

    public HeadTracker getTracker() {
        return tracker;
    }

    public StereoRenderer getRenderer() {
        return renderer;
    }

    /** À appeler quand l'orientation de l'écran a pu changer. */
    public void refreshRotation() {
        WindowManager wm = (WindowManager) getContext().getSystemService(Context.WINDOW_SERVICE);
        tracker.setDisplayRotation(landscapeRotation(wm.getDefaultDisplay().getRotation()));
    }

    /**
     * Mode VR standard d'Android : fait couper par Samsung son écran virtuel (MetaScreen), qui
     * sinon garde le focus et reçoit le pavé et les boutons du casque à notre place.
     */
    private void setAndroidVrMode(boolean enabled) {
        if (android.os.Build.VERSION.SDK_INT < 24 || !(getContext() instanceof android.app.Activity)) {
            return;
        }
        android.app.Activity a = (android.app.Activity) getContext();
        try {
            a.setVrModeEnabled(enabled, new android.content.ComponentName(a, VrListener.class));
            android.util.Log.i("VrView", "Mode VR Android " + (enabled ? "activé" : "désactivé"));
        } catch (Exception e) {
            android.util.Log.w("VrView", "Mode VR Android indisponible (service d'aide VR non autorisé ?) : " + e);
        }
    }

    /**
     * Le rendu VR est toujours en paysage. Si l'écran est encore en portrait (activité lancée
     * depuis l'accueil, rotation pas encore appliquée), on prend le paysage attendu.
     */
    private int landscapeRotation(int rotation) {
        if (rotation == android.view.Surface.ROTATION_90 || rotation == android.view.Surface.ROTATION_270) {
            return rotation;
        }
        return reverseLandscape ? android.view.Surface.ROTATION_270 : android.view.Surface.ROTATION_90;
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        refreshRotation();
    }

    @Override
    public void onResume() {
        super.onResume();
        VrDevMode.onResume(getContext());
        refreshRotation();
        tracker.start();
        if (dockWatcher == null && getContext() instanceof android.app.Activity) {
            dockWatcher = new DockWatcher((android.app.Activity) getContext());
        }
        if (dockWatcher != null) {
            dockWatcher.start();
        }
        setAndroidVrMode(true);
        startTv();
    }

    @Override
    public void onPause() {
        VrDevMode.onPause(getContext());
        stopTv();
        // Le DockWatcher reste actif pendant le court passage de RefocusActivity : on ne
        // l'arrête que si l'activité se termine.
        if (dockWatcher != null && getContext() instanceof android.app.Activity
                && ((android.app.Activity) getContext()).isFinishing()) {
            dockWatcher.stop();
        }
        tracker.stop();
        super.onPause();
    }

    private boolean debuggable() {
        return getContext() instanceof android.app.Activity
                && (getContext().getApplicationInfo().flags & android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0;
    }

    private void startTv() {
        if (renderer.tv != null) {
            return;
        }
        // Essais (versions de test) : « tv » = hôte:port, oui ou non, sans toucher au réglage enregistré
        String test = null;
        if (debuggable()) {
            test = ((android.app.Activity) getContext()).getIntent().getStringExtra("tv");
        }
        if (test == null ? !TvLink.isEnabled(getContext()) : test.equals("non")) {
            return;
        }
        TvLink t = new TvLink(getContext());
        t.start(test != null && test.contains(":") ? test : null);
        renderer.tv = t;
    }

    private void stopTv() {
        TvLink t = renderer.tv;
        if (t != null) {
            renderer.tv = null;
            t.stop();
            queueEvent(t::release);
        }
    }

    /** À appeler quand le réglage « Diffuser sur la télé » vient de changer. */
    public void refreshTv() {
        stopTv();
        startTv();
    }
}
