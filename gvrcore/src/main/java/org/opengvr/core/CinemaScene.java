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

    /** Caméra arrière utilisable comme fond (BG_CAMERA). À fournir avant l'initialisation GL. */
    public void setPassthrough(PassthroughLayer p) {
        passthrough = p;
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
            passthrough.init(settings.reverseLandscape);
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
        float w = s.screenWidth;
        float h = w / layout.eyeAspect(videoWidth, videoHeight);
        screen.setGeometry(w, h, s.screenDistance, 0f, s.curvedScreen);

        ControllerState cs = controller != null ? controller.getState() : null;
        usingController = cs != null && cs.connected;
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
        for (int i = panels.size() - 1; i >= 0; i--) {
            org.opengvr.core.ui.UiPanel p = panels.get(i);
            Integer b = p.hit(rayOrigin, rayDir, hit);
            if (b != null && hitPanel == null) {
                hitPanel = p;
                hitButton = b;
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
            pointerOnScreen = screen.intersect(rayOrigin, rayDir, uv, hit);
            callbacks.onPointer(pointerOnScreen, uv[0], uv[1]);
        }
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
        screen.setCrop(l.eyeRect(eye));
        screen.draw(view, projection);
        for (org.opengvr.core.ui.UiPanel p : panels) {
            p.draw(view, projection);
        }
        drawOverlay(view, projection);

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
