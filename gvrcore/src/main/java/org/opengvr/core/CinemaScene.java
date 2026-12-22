package org.opengvr.core;

import android.graphics.SurfaceTexture;
import android.opengl.GLES20;
import android.view.Surface;

import org.opengvr.core.gl.MediaSphere;
import org.opengvr.core.gl.Shapes;
import org.opengvr.core.gl.TexturedQuad;

/**
 * Salle de cinéma virtuelle : un grand écran qui affiche la vidéo d'une Surface
 * (décodeur Moonlight, lecteur vidéo...), un sol quadrillé, et un pointeur laser
 * piloté par la manette Gear VR (ou par le regard si aucune manette n'est connectée).
 */
public class CinemaScene implements VrScene, SurfaceTexture.OnFrameAvailableListener {

    public interface Callbacks {
        /** La Surface de destination de la vidéo est prête (appelé sur le thread GL). */
        void onVideoSurfaceReady(Surface surface, SurfaceTexture texture);

        /**
         * Position du pointeur sur l'écran (appelé sur le thread GL à chaque image).
         * @param onScreen faux si le pointeur est hors de l'écran
         * @param u        0 (gauche) .. 1 (droite)
         * @param v        0 (haut) .. 1 (bas)
         */
        void onPointer(boolean onScreen, float u, float v);
    }

    private final Callbacks callbacks;
    private final GearVrController controller;
    private volatile VrSettings settings;

    private final Shapes shapes = new Shapes();
    private final TexturedQuad screen = new TexturedQuad(true);
    private final MediaSphere sphere = new MediaSphere();
    private volatile StereoLayout layout = StereoLayout.FLAT_MONO;
    private final float[] sphereView = new float[16];

    // Panneaux cliquables (barre d'outils, clavier, réglages), du dessous vers le dessus
    private final java.util.List<org.opengvr.core.ui.UiPanel> panels = new java.util.concurrent.CopyOnWriteArrayList<>();
    private final java.util.List<org.opengvr.core.ui.UiPanel> pendingInit = new java.util.concurrent.CopyOnWriteArrayList<>();
    private volatile org.opengvr.core.ui.UiPanel pointerPanel;
    private volatile int pointerButton = org.opengvr.core.ui.UiPanel.NONE;

    // Panneau d'informations (texte), affiché sous le regard
    private final TexturedQuad overlay = new TexturedQuad(false);
    private final Object overlayLock = new Object();
    private android.graphics.Bitmap pendingOverlay;
    private volatile long overlayUntil;
    private SurfaceTexture surfaceTexture;
    private Surface surface;
    private volatile boolean frameAvailable;
    private final float[] stMatrix = new float[16];

    private volatile int videoWidth = 1920, videoHeight = 1080;
    private volatile boolean showPointer = true;
    private volatile boolean showFloor = true;

    // Pointeur
    private final float[] rayOrigin = new float[3];
    private final float[] rayDir = new float[3];
    private final float[] hit = new float[3];
    private final float[] uv = new float[2];
    private boolean pointerOnScreen;
    private boolean panelHit;
    private boolean usingController;
    /** Visée manette ou regard (les commandes du casque restent utilisables). */
    private final AimSource aimSource = new AimSource();

    private static final float[] LASER = {0.3f, 0.7f, 1f, 0.6f};
    private static final float[] CURSOR = {1f, 1f, 1f, 0.9f};
    private static final float[] CURSOR_OFF = {0.6f, 0.6f, 0.6f, 0.5f};

    public CinemaScene(VrSettings settings, GearVrController controller, Callbacks callbacks) {
        this.settings = settings;
        this.controller = controller;
        this.callbacks = callbacks;
    }

    public void setSettings(VrSettings s) {
        settings = s;
    }

    public void setVideoSize(int w, int h) {
        if (w > 0 && h > 0) {
            videoWidth = w;
            videoHeight = h;
        }
    }

    /** Format de l'image : plat, 180° ou 360°, mono ou 3D. */
    public void setLayout(StereoLayout layout) {
        this.layout = layout;
    }

    public StereoLayout getLayout() {
        return layout;
    }

    /**
     * Affiche un panneau d'informations (image 1024 x 256) pendant « durationMs ».
     * Utilisable depuis n'importe quel thread.
     */
    public void showOverlay(android.graphics.Bitmap bitmap, long durationMs) {
        synchronized (overlayLock) {
            pendingOverlay = bitmap;
        }
        overlayUntil = android.os.SystemClock.uptimeMillis() + durationMs;
    }

    private volatile PassthroughLayer passthrough;
    private int lastCameraTurns = -1;

    /** Caméra arrière utilisable comme fond (BG_CAMERA). À fournir avant l'initialisation GL. */
    public void setPassthrough(PassthroughLayer p) {
        passthrough = p;
    }

    // Écran « caméra » fixé à la tête (comme la réalité augmentée) et panneaux qui suivent le regard
    private static final float HEAD_LOCK_DIST = 1.5f, IPD = 0.063f;
    private static final float[] REVERSED = {1, 1, -1, -1};
    private volatile float headLockedFov;
    private volatile boolean panelsFollowHead;
    private float uiYaw;
    private boolean uiYawSet, uiFollowing;
    private final float[] uiModel = new float[16];
    private final float[] panelView = new float[16];
    private final float[] eyeView = new float[16];
    private final float[] tmp4 = new float[4], tmp4b = new float[4];

    /**
     * Affiche l'écran comme l'image d'une caméra fixée au casque : il suit la tête et sa taille
     * correspond au champ de vision horizontal réel de la caméra (hfovRad), comme la réalité
     * augmentée. 0 = écran de cinéma normal, fixe dans la pièce.
     */
    public void setHeadLockedScreen(float hfovRad) {
        headLockedFov = hfovRad;
    }

    /**
     * Les panneaux (barre d'outils, réglages, messages) suivent le regard : ils restent en place
     * tant qu'on ne tourne pas trop la tête (pour pouvoir les viser), puis glissent devant soi.
     */
    public void setPanelsFollowHead(boolean follow) {
        panelsFollowHead = follow;
        uiYawSet = false;
    }

    /** Rotation de l'image de l'écran en quarts de tour (image d'une caméra, par exemple). */
    public void setScreenQuarterTurns(int turns) {
        screen.setQuarterTurns(turns);
    }

    /** Ajoute un panneau cliquable (n'importe quel thread). */
    public void addPanel(org.opengvr.core.ui.UiPanel p) {
        panels.add(p);
        pendingInit.add(p);
    }

    /** Panneau visé par le pointeur (ou null si c'est l'écran ou rien). */
    public org.opengvr.core.ui.UiPanel getPointerPanel() {
        return pointerPanel;
    }

    public int getPointerButton() {
        return pointerButton;
    }

    public void setShowPointer(boolean show) {
        showPointer = show;
    }

    public void setShowFloor(boolean show) {
        showFloor = show;
    }

    /** Hauteur actuelle de l'écran virtuel (m), pour placer les panneaux en dessous. */
    public float screenHeight() {
        return settings.screenWidth / layout.eyeAspect(videoWidth, videoHeight);
    }

    public Surface getSurface() {
        return surface;
    }

    @Override
    public void onGlInit() {
        shapes.init();
        screen.init();
        sphere.init();
        if (passthrough != null) {
            passthrough.init(settings);
        }
        screen.texture = TexturedQuad.createExternalTexture();
        sphere.texture = screen.texture;
        overlay.init();
        int[] ot = new int[1];
        GLES20.glGenTextures(1, ot, 0);
        overlay.texture = ot[0];
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, overlay.texture);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);
        overlay.alpha = 0.95f;
        overlay.setGeometry(1.2f, 0.3f, 1.6f, -0.55f, false);
        if (surfaceTexture != null) {
            surfaceTexture.release();
        }
        surfaceTexture = new SurfaceTexture(screen.texture);
        surfaceTexture.setDefaultBufferSize(videoWidth, videoHeight);
        surfaceTexture.setOnFrameAvailableListener(this);
        surface = new Surface(surfaceTexture);
        callbacks.onVideoSurfaceReady(surface, surfaceTexture);
    }

    @Override
    public void onFrameAvailable(SurfaceTexture st) {
        frameAvailable = true;
    }

    @Override
    public void onFrame(float[] headRotation) {
        if (passthrough != null) {
            boolean want = settings.backgroundMode == VrSettings.BG_CAMERA;
            if (want != passthrough.isEnabled()) {
                passthrough.setEnabled(want);
            }
            passthrough.setFormat43(settings.arFormat43);
            passthrough.setLens(settings.cameraLens);
            if (settings.cameraTurns != lastCameraTurns) {
                lastCameraTurns = settings.cameraTurns;
                passthrough.setExtraTurns(lastCameraTurns);
            }
            passthrough.update();
        }
        for (org.opengvr.core.ui.UiPanel p : pendingInit) {
            p.glInit();
            pendingInit.remove(p);
        }
        for (org.opengvr.core.ui.UiPanel p : panels) {
            p.glUpdate();
        }
        synchronized (overlayLock) {
            if (pendingOverlay != null) {
                GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, overlay.texture);
                android.opengl.GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, pendingOverlay, 0);
                pendingOverlay = null;
            }
        }
        if (frameAvailable) {
            frameAvailable = false;
            surfaceTexture.updateTexImage();
            surfaceTexture.getTransformMatrix(stMatrix);
            screen.setSurfaceTextureTransform(stMatrix);
            sphere.setSurfaceTextureTransform(stMatrix);
        }

        VrSettings s = settings;
        float fov = headLockedFov;
        if (fov > 0) {
            float w = (float) (2 * HEAD_LOCK_DIST * Math.tan(fov / 2));
            screen.setGeometry(w, w * videoHeight / videoWidth, HEAD_LOCK_DIST, 0f, false);
        } else {
            float w = s.screenWidth;
            float h = w / layout.eyeAspect(videoWidth, videoHeight);
            screen.setGeometry(w, h, s.screenDistance, 0f, s.curvedScreen);
        }
        updatePanelsYaw(headRotation);

        ControllerState cs = controller != null ? controller.getState() : null;
        usingController = aimSource.useController(cs);
        if (usingController) {
            rayOrigin[0] = s.leftHanded ? -0.2f : 0.2f;
            rayOrigin[1] = -0.45f;
            rayOrigin[2] = -0.15f;
            cs.pointingDirection(rayDir);
        } else {
            // Pointeur au regard : centre du champ de vision
            rayOrigin[0] = rayOrigin[1] = rayOrigin[2] = 0;
            rayDir[0] = -headRotation[2];
            rayDir[1] = -headRotation[5];
            rayDir[2] = -headRotation[8];
        }
        // Les panneaux passent devant l'écran : on teste du dessus vers le dessous
        org.opengvr.core.ui.UiPanel hitPanel = null;
        int hitButton = org.opengvr.core.ui.UiPanel.NONE;
        // Rayon exprimé dans le repère des panneaux (tournés de uiYaw quand ils suivent le regard)
        float[] po = rayOrigin, pd = rayDir;
        if (panelsFollowHead) {
            po = rotate(rayOrigin, true);
            pd = rotate(rayDir, true);
        }
        float[] ph = new float[3];
        for (int i = panels.size() - 1; i >= 0; i--) {
            org.opengvr.core.ui.UiPanel p = panels.get(i);
            if (p.headLocked) {
                continue;
            }
            Integer b = p.hit(po, pd, ph);
            if (b != null && hitPanel == null) {
                hitPanel = p;
                hitButton = b;
                float[] w = panelsFollowHead ? rotate(ph, false) : ph;
                System.arraycopy(w, 0, hit, 0, 3);
            }
        }
        pointerPanel = hitPanel;
        pointerButton = hitButton;
        if (hitPanel != null) {
            pointerOnScreen = false;
            panelHit = true;
            callbacks.onPointer(false, 0, 0);
        } else {
            panelHit = false;
            pointerOnScreen = fov <= 0 && screen.intersect(rayOrigin, rayDir, uv, hit);
            callbacks.onPointer(pointerOnScreen, uv[0], uv[1]);
        }
    }

    /** Lacet des panneaux : ils suivent la tête dès qu'elle s'en écarte de plus de 30°. */
    private void updatePanelsYaw(float[] r) {
        if (!panelsFollowHead) {
            return;
        }
        float yaw = (float) Math.atan2(r[2], r[8]);
        if (!uiYawSet) {
            uiYaw = yaw;
            uiYawSet = true;
        }
        float d = wrap(yaw - uiYaw);
        if (Math.abs(d) > Math.toRadians(30)) {
            uiFollowing = true;
        }
        if (uiFollowing) {
            uiYaw = wrap(uiYaw + d * 0.08f);
            if (Math.abs(d) < Math.toRadians(2)) {
                uiFollowing = false;
            }
        }
        android.opengl.Matrix.setRotateM(uiModel, 0, (float) Math.toDegrees(uiYaw), 0, 1, 0);
    }

    private static float wrap(float a) {
        while (a > Math.PI) a -= 2 * Math.PI;
        while (a < -Math.PI) a += 2 * Math.PI;
        return a;
    }

    /** Applique la rotation des panneaux à un vecteur (inverse = du monde vers les panneaux). */
    private float[] rotate(float[] v, boolean inverse) {
        tmp4[0] = v[0];
        tmp4[1] = v[1];
        tmp4[2] = v[2];
        tmp4[3] = 0;
        float[] m = uiModel;
        if (inverse) {
            float[] t = new float[16];
            android.opengl.Matrix.transposeM(t, 0, uiModel, 0);
            m = t;
        }
        android.opengl.Matrix.multiplyMV(tmp4b, 0, m, 0, tmp4, 0);
        return new float[]{tmp4b[0], tmp4b[1], tmp4b[2]};
    }

    @Override
    public void drawEye(int eye, float[] view, float[] projection) {
        StereoLayout l = layout;
        if (l.projection != StereoLayout.Projection.FLAT) {
            // Image à l'infini : on ne garde que la rotation de la tête
            System.arraycopy(view, 0, sphereView, 0, 16);
            sphereView[12] = sphereView[13] = sphereView[14] = 0;
            sphere.setCrop(l.eyeRect(eye));
            sphere.draw(sphereView, projection, l.projection == StereoLayout.Projection.PANO180);
            drawOverlay(view, projection);
            return;
        }
        drawBackground(eye, view, projection);
        android.opengl.Matrix.setIdentityM(eyeView, 0);
        android.opengl.Matrix.translateM(eyeView, 0, (eye == 0 ? 1 : -1) * IPD / 2, 0, 0);
        if (headLockedFov > 0) {
            // Image de la caméra fixée à la tête ; téléphone retourné : image retournée (comme la RA)
            screen.setCrop(settings.reverseLandscape ? REVERSED : l.eyeRect(eye));
            GLES20.glDisable(GLES20.GL_DEPTH_TEST);
            screen.draw(eyeView, projection);
            GLES20.glEnable(GLES20.GL_DEPTH_TEST);
        } else {
            screen.setCrop(l.eyeRect(eye));
            screen.draw(view, projection);
        }
        float[] pv = view;
        if (panelsFollowHead) {
            android.opengl.Matrix.multiplyMM(panelView, 0, view, 0, uiModel, 0);
            pv = panelView;
        }
        for (org.opengvr.core.ui.UiPanel p : panels) {
            p.draw(p.headLocked ? eyeView : pv, projection);
        }
        drawOverlay(pv, projection);

        if (!showPointer) {
            return;
        }
        float[] end = hit;
        if (!pointerOnScreen && !panelHit) {
            // Hors écran : laser de 3 m
            end = new float[]{rayOrigin[0] + rayDir[0] * 3, rayOrigin[1] + rayDir[1] * 3, rayOrigin[2] + rayDir[2] * 3};
        }
        if (usingController) {
            shapes.drawLine(view, projection, rayOrigin, end, LASER);
        }
        boolean onSomething = pointerOnScreen || panelHit;
        shapes.drawPoint(view, projection, end, onSomething ? 14f : 8f, onSomething ? CURSOR : CURSOR_OFF);
    }

    /** Fond de la scène selon le réglage : quadrillage, couleur unie ou caméra. */
    private void drawBackground(int eye, float[] view, float[] projection) {
        VrSettings s = settings;
        int mode = s.backgroundMode;
        if (mode == VrSettings.BG_CAMERA && passthrough != null && passthrough.isEnabled()) {
            passthrough.draw(eye, projection);
            return;
        }
        int rgb;
        switch (mode) {
            case VrSettings.BG_GREY: rgb = 0x505050; break;
            case VrSettings.BG_WHITE: rgb = 0xF0F0F0; break;
            case VrSettings.BG_COLOR: rgb = s.backgroundColor; break;
            case VrSettings.BG_GRID: rgb = 0x05050A; break;
            default: rgb = 0x000000; break;
        }
        GLES20.glClearColor(((rgb >> 16) & 255) / 255f, ((rgb >> 8) & 255) / 255f, (rgb & 255) / 255f, 1f);
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT | GLES20.GL_DEPTH_BUFFER_BIT);
        if (mode == VrSettings.BG_GRID && showFloor) {
            shapes.drawGrid(view, projection);
        }
    }

    public void release() {
        if (passthrough != null) {
            passthrough.release();
        }
        releaseSurface();
    }

    private void drawOverlay(float[] view, float[] projection) {
        if (android.os.SystemClock.uptimeMillis() < overlayUntil) {
            GLES20.glDisable(GLES20.GL_DEPTH_TEST);
            overlay.draw(view, projection);
            GLES20.glEnable(GLES20.GL_DEPTH_TEST);
        }
    }

    private void releaseSurface() {
        if (surface != null) {
            surface.release();
            surface = null;
        }
        if (surfaceTexture != null) {
            surfaceTexture.release();
            surfaceTexture = null;
        }
    }
}
