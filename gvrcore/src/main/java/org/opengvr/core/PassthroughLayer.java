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
    /** Rotation de l'image de la caméra en quarts de tour (vérifiée sur le Galaxy S9 dans le casque). */
    public static final int BASE_TURNS = 1;

    private final PassthroughCamera camera;
    private final TexturedQuad quad = new TexturedQuad(true);
    private SurfaceTexture texture;
    private Size size;
    private volatile boolean frameAvailable;
    private volatile boolean wanted;
    private boolean reverse;
    private float width;
    private volatile int extraTurns;
    private boolean format43;
    private volatile boolean wantedFormat43;
    private int lens;
    private volatile int wantedLens;
    private volatile boolean geometryDirty;
    private final float[] st = new float[16];
    private final float[] eyeView = new float[16];

    public PassthroughLayer(android.content.Context context) {
        camera = new PassthroughCamera(context);
    }

    /** À appeler sur le thread GL (création de la surface). */
    public void init(VrSettings settings) {
        wantedFormat43 = settings.arFormat43;
        extraTurns = settings.cameraTurns & 3;
        wantedLens = settings.cameraLens;
        init(settings.reverseLandscape);
    }

    /** À appeler sur le thread GL (création de la surface). */
    public void init(boolean reverseLandscape) {
        reverse = reverseLandscape;
        quad.init();
        quad.texture = TexturedQuad.createExternalTexture();
        texture = new SurfaceTexture(quad.texture);
        texture.setOnFrameAvailableListener(this);
        format43 = wantedFormat43;
        lens = wantedLens;
        size = camera.prepare(format43, lens);
        width = (float) (2 * DISTANCE * Math.tan(camera.horizontalFov / 2));
        // Téléphone tenu dans l'autre sens : l'image de la caméra est retournée
        quad.setCrop(reverse ? new float[]{1, 1, -1, -1} : new float[]{0, 0, 1, 1});
        applyGeometry();
        if (wanted) {
            camera.start(texture, size);
        }
    }

    /** Rotation de l'image : correction constante + réglage manuel en quarts de tour. */
    /** Rotation de l'écran imposée (StarAR : téléphone tenu dans tous les sens), -1 = paysage du casque. */
    private volatile int displayTurns = -1;

    /**
     * Téléphone hors casque, écran qui tourne : rotation de l'écran (Surface.ROTATION_*). L'image
     * de la caméra est redressée pour le portrait ; chaque quart de tour de l'écran en ajoute un.
     */
    public void setDisplayRotation(int rotation) {
        displayTurns = rotation & 3;
        geometryDirty = true;
    }

    /** Correction du champ de la caméra (1 = valeur annoncée par le téléphone), pour caler un ciel simulé dessus. */
    private volatile float fovScale = 1f;

    public void setFovScale(float k) {
        fovScale = Math.max(0.5f, Math.min(1.5f, k));
        geometryDirty = true;
    }

    private void applyGeometry() {
        width = (float) (2 * DISTANCE * Math.tan(camera.horizontalFov * fovScale / 2));
        // La caméra livre une image redressée pour un téléphone tenu en portrait. OpenGVR est
        // toujours en paysage (imposé), donc la correction est une constante : BASE_TURNS ;
        // l'option « Image à l'envers » retourne l'image par setCrop().
        // Aucune lecture de l'orientation du téléphone.
        int base = displayTurns >= 0 ? displayTurns : BASE_TURNS;
        int turns = (base + extraTurns) & 3;
        quad.setQuarterTurns(turns);
        boolean portrait = displayTurns >= 0 && displayTurns % 2 == 0;
        float w = width, h = width / camera.aspect;
        quad.setGeometry(portrait ? h : w, portrait ? w : h, DISTANCE, 0f, false);
    }

    /** Fait tourner l'image d'un quart de tour (réglage manuel, n'importe quel thread). */
    public void setExtraTurns(int turns) {
        extraTurns = turns & 3;
        geometryDirty = true;
    }

    /** Objectif (CameraLenses.MAIN, WIDE, TELE), n'importe quel thread. */
    public void setLens(int kind) {
        wantedLens = kind;
    }

    /** Format de l'image : 4:3 ou 16:9 (n'importe quel thread ; appliqué à l'image suivante). */
    public void setFormat43(boolean f) {
        wantedFormat43 = f;
    }

    /** Champ horizontal de la caméra (radians), pour caler une vue plein écran dessus. */
    public float horizontalFov() {
        return (float) camera.horizontalFov * fovScale;
    }

    /** Facteur de l'objectif réellement ouvert (0,6 grand-angle, 1 principal, 3 téléobjectif...). */
    public float activeZoomRatio() {
        return camera.zoomRatio;
    }

    /** Largeur / hauteur de l'image de la caméra. */
    public float aspect() {
        return (float) camera.aspect;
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
        if (texture != null && (wantedFormat43 != format43 || wantedLens != lens)) {
            // Changement de format ou d'objectif : la caméra est rouverte
            format43 = wantedFormat43;
            lens = wantedLens;
            boolean was = camera.running;
            camera.stop();
            size = camera.prepare(format43, lens);
            width = (float) (2 * DISTANCE * Math.tan(camera.horizontalFov / 2));
            applyGeometry();
            if (was && wanted) {
                camera.start(texture, size);
            }
        }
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
