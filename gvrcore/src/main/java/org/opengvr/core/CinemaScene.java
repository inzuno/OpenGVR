package org.opengvr.core;

import android.graphics.SurfaceTexture;
import android.view.Surface;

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

    public void setShowPointer(boolean show) {
        showPointer = show;
    }

    public void setShowFloor(boolean show) {
        showFloor = show;
    }

    public Surface getSurface() {
        return surface;
    }

    @Override
    public void onGlInit() {
        shapes.init();
        screen.init();
        screen.texture = TexturedQuad.createExternalTexture();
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
        if (frameAvailable) {
            frameAvailable = false;
            surfaceTexture.updateTexImage();
            surfaceTexture.getTransformMatrix(stMatrix);
            screen.setSurfaceTextureTransform(stMatrix);
        }

        VrSettings s = settings;
        float w = s.screenWidth;
        float h = w * videoHeight / videoWidth;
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
        pointerOnScreen = screen.intersect(rayOrigin, rayDir, uv, hit);
        callbacks.onPointer(pointerOnScreen, uv[0], uv[1]);
    }

    @Override
    public void drawEye(int eye, float[] view, float[] projection) {
        if (showFloor) {
            shapes.drawGrid(view, projection);
        }
        screen.draw(view, projection);

        if (!showPointer) {
            return;
        }
        float[] end = hit;
        if (!pointerOnScreen) {
            // Hors écran : laser de 3 m
            end = new float[]{rayOrigin[0] + rayDir[0] * 3, rayOrigin[1] + rayDir[1] * 3, rayOrigin[2] + rayDir[2] * 3};
        }
        if (usingController) {
            shapes.drawLine(view, projection, rayOrigin, end, LASER);
        }
        shapes.drawPoint(view, projection, end, pointerOnScreen ? 14f : 8f, pointerOnScreen ? CURSOR : CURSOR_OFF);
    }

    public void release() {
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
