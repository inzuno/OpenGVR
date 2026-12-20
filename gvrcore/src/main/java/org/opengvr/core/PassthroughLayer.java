package org.opengvr.core;

import android.graphics.SurfaceTexture;
import android.opengl.Matrix;
import android.util.Size;

import org.opengvr.core.gl.TexturedQuad;

/**
 * Affichage de la caméra arrière devant les yeux (réalité augmentée). L'image suit la tête
 * (la caméra est fixée au casque) et sa taille correspond au champ de vision réel de la
 * caméra, pour que les objets aient leur taille réelle.
 */
public class PassthroughLayer implements SurfaceTexture.OnFrameAvailableListener {
    /** Distance à laquelle l'image est placée (m) : donne une légère profondeur aux deux yeux. */
    private static final float DISTANCE = 1.5f;
    private static final float IPD = 0.063f;

    private final PassthroughCamera camera;
    private final android.view.WindowManager windowManager;
    private int displayQuarter = -1;
    private final TexturedQuad quad = new TexturedQuad(true);
    private SurfaceTexture texture;
    private Size size;
    private volatile boolean frameAvailable;
    private volatile boolean wanted;
    private boolean reverse;
    private float width;
    private volatile int extraTurns;
    private volatile boolean geometryDirty;
    private final float[] st = new float[16];
    private final float[] eyeView = new float[16];

    public PassthroughLayer(android.content.Context context) {
        camera = new PassthroughCamera(context);
        windowManager = (android.view.WindowManager) context.getSystemService(android.content.Context.WINDOW_SERVICE);
    }

    /** À appeler sur le thread GL (création de la surface). */
    public void init(boolean reverseLandscape) {
        reverse = reverseLandscape;
        quad.init();
        quad.texture = TexturedQuad.createExternalTexture();
        texture = new SurfaceTexture(quad.texture);
        texture.setOnFrameAvailableListener(this);
        size = camera.prepare();
        width = (float) (2 * DISTANCE * Math.tan(camera.horizontalFov / 2));
        // Téléphone tenu dans l'autre sens : l'image de la caméra est retournée
        quad.setCrop(reverse ? new float[]{1, 1, -1, -1} : new float[]{0, 0, 1, 1});
        readDisplayRotation();
        applyGeometry();
        if (wanted) {
            camera.start(texture, size);
        }
    }

    /**
     * Rotation de l'image : celle du capteur (paysage = 90° de moins que le portrait), plus un
     * réglage manuel en quarts de tour si l'image apparaît quand même tournée.
     */
    private void applyGeometry() {
        // La caméra livre une image redressée pour un téléphone tenu en portrait
        // (rotation d'écran 0) : on compense la rotation de l'écran, lue UNE fois à
        // l'ouverture de la caméra puis figée (elle ne doit pas suivre les mouvements de tête).
        // Le paysage étant forcé (LandscapeLock), c'est normalement toujours 90°.
        // Calé sur les essais du Galaxy S9 : rotation 90° -> 3 quarts de tour, 270° -> 1.
        int q = displayQuarter < 0 ? 1 : displayQuarter;
        int turns = (4 - q + extraTurns) & 3;
        quad.setQuarterTurns(turns);
        quad.setGeometry(width, width / camera.aspect, DISTANCE, 0f, false);
    }

    /** Rotation de l'écran : seules 90° et 270° (paysage) sont prises en compte. */
    private void readDisplayRotation() {
        int q = windowManager.getDefaultDisplay().getRotation();
        int fixed = (q == android.view.Surface.ROTATION_270) ? 3 : 1;
        if (fixed != displayQuarter) {
            displayQuarter = fixed;
            geometryDirty = true;
        }
    }

    /** Fait tourner l'image d'un quart de tour (réglage manuel, n'importe quel thread). */
    public void setExtraTurns(int turns) {
        extraTurns = turns & 3;
        geometryDirty = true;
    }

    public boolean isAvailable() {
        return size != null;
    }

    /** Active ou coupe la caméra (n'importe quel thread). */
    public void setEnabled(boolean enabled) {
        wanted = enabled;
        if (texture == null) {
            return;
        }
        if (enabled) {
            readDisplayRotation();
            camera.start(texture, size);
        } else {
            camera.stop();
        }
    }

    public boolean isEnabled() {
        return wanted;
    }

    @Override
    public void onFrameAvailable(SurfaceTexture t) {
        frameAvailable = true;
    }

    /** Thread GL, une fois par image. */
    public void update() {
        if (geometryDirty && texture != null) {
            geometryDirty = false;
            applyGeometry();
        }
        if (frameAvailable && texture != null) {
            frameAvailable = false;
            texture.updateTexImage();
            texture.getTransformMatrix(st);
            quad.setSurfaceTextureTransform(st);
        }
    }

    /** Dessine l'image de la caméra, fixée par rapport à la tête. */
    public void draw(int eye, float[] projection) {
        if (!wanted || !camera.running) {
            return;
        }
        Matrix.setIdentityM(eyeView, 0);
        Matrix.translateM(eyeView, 0, (eye == 0 ? 1 : -1) * IPD / 2, 0, 0);
        android.opengl.GLES20.glDisable(android.opengl.GLES20.GL_DEPTH_TEST);
        quad.draw(eyeView, projection);
        android.opengl.GLES20.glEnable(android.opengl.GLES20.GL_DEPTH_TEST);
    }

    public void release() {
        camera.stop();
        if (texture != null) {
            texture.release();
            texture = null;
        }
    }
}
