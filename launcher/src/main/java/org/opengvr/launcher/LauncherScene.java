package org.opengvr.launcher;

import android.graphics.Bitmap;
import android.opengl.GLES20;
import android.opengl.GLUtils;

import org.opengvr.core.ControllerState;
import org.opengvr.core.GearVrController;
import org.opengvr.core.VrScene;
import org.opengvr.core.VrSettings;
import org.opengvr.core.gl.Shapes;
import org.opengvr.core.gl.TexturedQuad;

/**
 * Scène du lanceur : un grand menu incurvé devant l'utilisateur, un sol quadrillé
 * et un pointeur (laser de la manette, ou regard sans manette).
 */
public class LauncherScene implements VrScene {

    public interface Callbacks {
        /** Position du pointeur sur le menu (thread GL, à chaque image). */
        void onPointer(boolean onMenu, float u, float v);
    }

    private final GearVrController controller;
    private final org.opengvr.core.PassthroughLayer passthrough;
    private volatile boolean menuVisible = true;
    private final Callbacks callbacks;
    private volatile VrSettings settings;

    private final Shapes shapes = new Shapes();
    private final TexturedQuad menu = new TexturedQuad(false);
    private volatile Bitmap pendingBitmap;
    private final Object bitmapLock = new Object();

    private final float[] origin = new float[3];
    private final float[] dir = new float[3];
    private final float[] hit = new float[3];
    private final float[] uv = new float[2];
    private boolean onMenu, usingController;
    /** Visée manette ou regard (les commandes du casque restent utilisables). */
    private final org.opengvr.core.AimSource aimSource = new org.opengvr.core.AimSource();

    private static final float MENU_WIDTH = 3.6f, MENU_HEIGHT = 1.8f, MENU_DIST = 2.6f;
    private static final float[] LASER = {0.3f, 0.7f, 1f, 0.6f};
    private static final float[] CURSOR = {1f, 1f, 1f, 0.95f};
    private static final float[] CURSOR_OFF = {0.6f, 0.6f, 0.6f, 0.5f};

    public LauncherScene(android.content.Context context, VrSettings settings, GearVrController controller,
                         Callbacks callbacks) {
        this.passthrough = new org.opengvr.core.PassthroughLayer(context);
        this.settings = settings;
        this.controller = controller;
        this.callbacks = callbacks;
    }

    /** Réalité augmentée : image de la caméra en fond ; menu affiché ou non. */
    public void setPassthrough(boolean enabled, boolean showMenu) {
        passthrough.setEnabled(enabled);
        menuVisible = showMenu || !enabled;
    }

    public void release() {
        passthrough.release();
    }

    /** Rotation manuelle de l'image de la caméra, en quarts de tour. */
    public void setCameraTurns(int turns) {
        passthrough.setExtraTurns(turns);
    }

    /** Objectif de la caméra de la réalité augmentée, n'importe quel thread. */
    public void setCameraLens(int kind) {
        passthrough.setLens(kind);
    }

    /** Format de l'image de la réalité augmentée (4:3 ou 16:9), n'importe quel thread. */
    public void setArFormat43(boolean f) {
        passthrough.setFormat43(f);
    }

    /** Demande l'envoi d'une nouvelle image du menu (n'importe quel thread). */
    public void updateMenu(Bitmap bitmap) {
        synchronized (bitmapLock) {
            pendingBitmap = bitmap;
        }
    }

    @Override
    public void onGlInit() {
        shapes.init();
        menu.init();
        passthrough.init(settings);
        int[] t = new int[1];
        GLES20.glGenTextures(1, t, 0);
        menu.texture = t[0];
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, menu.texture);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR_MIPMAP_LINEAR);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);
        // Légère transparence : active le mélange pour les coins arrondis du menu
        menu.alpha = 0.99f;
        menu.setGeometry(MENU_WIDTH, MENU_HEIGHT, MENU_DIST, 0.1f, true);
    }

    @Override
    public void onFrame(float[] headRotation) {
        passthrough.update();
        Bitmap b;
        synchronized (bitmapLock) {
            b = pendingBitmap;
            pendingBitmap = null;
            if (b != null) {
                GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, menu.texture);
                GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, b, 0);
                GLES20.glGenerateMipmap(GLES20.GL_TEXTURE_2D);
            }
        }

        ControllerState cs = controller != null ? controller.getState() : null;
        usingController = aimSource.useController(cs);
        if (usingController) {
            origin[0] = settings.leftHanded ? -0.2f : 0.2f;
            origin[1] = -0.45f;
            origin[2] = -0.15f;
            cs.pointingDirection(dir);
        } else {
            origin[0] = origin[1] = origin[2] = 0;
            dir[0] = -headRotation[2];
            dir[1] = -headRotation[5];
            dir[2] = -headRotation[8];
        }
        onMenu = menuVisible && menu.intersect(origin, dir, uv, hit);
        callbacks.onPointer(onMenu, uv[0], uv[1]);
    }

    @Override
    public void drawEye(int eye, float[] view, float[] projection) {
        if (passthrough.isEnabled()) {
            passthrough.draw(eye, projection);
        } else {
            shapes.drawGrid(view, projection);
        }
        if (!menuVisible) {
            return;
        }
        menu.draw(view, projection);
        float[] end = hit;
        if (!onMenu) {
            end = new float[]{origin[0] + dir[0] * 3, origin[1] + dir[1] * 3, origin[2] + dir[2] * 3};
        }
        if (usingController) {
            shapes.drawLine(view, projection, origin, end, LASER);
        }
        shapes.drawPoint(view, projection, end, onMenu ? 14f : 8f, onMenu ? CURSOR : CURSOR_OFF);
    }
}
