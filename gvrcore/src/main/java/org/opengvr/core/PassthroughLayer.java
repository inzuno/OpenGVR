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

    /**
     * Zoom continu fait par le capteur (à la place du choix de l'objectif) et image plus définie ;
     * le premier appel doit précéder init(). N'importe quel thread.
     */
    public void setZoom(float z) {
        camera.targetHeight = 1080;
        camera.setZoom(z);
    }

    /** Champ horizontal de l'objectif principal sans zoom (radians), correction comprise. */
    public float mainHorizontalFov() {
        return camera.mainFov * fovScale;
    }

    /** Permet les photos en pleine définition ; à appeler avant init(). */
    public void enablePhoto() {
        camera.photoEnabled = true;
    }

    /** Prend une photo redressée selon le sens de l'écran. @return faux si la caméra n'est pas prête */
    public boolean takePhoto(PassthroughCamera.PhotoListener l) {
        int turns = displayTurns >= 0 ? displayTurns : reverse ? 3 : 1;
        return wanted && camera.running && camera.takePhoto((camera.sensorOrientation - turns * 90 + 360) % 360, l);
    }

    /** Rotation de la tête à un instant du capteur (thread GL) ; faux si l'historique ne le couvre pas. */
    public boolean rotationAt(long timestampNs, float[] out) {
        long keep = frameTimeNs;
        frameTimeNs = timestampNs;
        int i = captureIndex();
        frameTimeNs = keep;
        if (i < 0) {
            return false;
        }
        System.arraycopy(histRot[i], 0, out, 0, 9);
        return true;
    }

    /** Correction du champ de la caméra. */
    public float fovScale() {
        return fovScale;
    }

    private int fovSeen;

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
        if (camera.fovVersion != fovSeen) {
            fovSeen = camera.fovVersion;
            geometryDirty = true;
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

    // --- Image replacée là où regardait la tête au moment de la prise de vue ---

    private static final int HISTORY = 48;
    private final long[] histTime = new long[HISTORY];
    private final float[][] histRot = new float[HISTORY][9];
    private int histCount;
    private long frameTimeNs;
    /** Retard supposé de l'image (ms) si l'horodatage de la caméra n'est pas exploitable, et ajustement sinon. */
    public volatile int latencyMs = 60, latencyTrimMs = 0;
    private final float[] captureRot = new float[9], captureModel = new float[16], worldView = new float[16];

    /** À appeler à chaque image avec la rotation de la tête (3x3 en lignes), avant drawStabilized. */
    public void recordHead(float[] headRotation) {
        int i = histCount++ % HISTORY;
        histTime[i] = android.os.SystemClock.elapsedRealtimeNanos();
        System.arraycopy(headRotation, 0, histRot[i], 0, 9);
        if (texture != null) {
            frameTimeNs = texture.getTimestamp();
        }
    }

    /** Entrée de l'historique la plus proche de l'instant de la prise de vue, ou -1. */
    private int captureIndex() {
        long now = android.os.SystemClock.elapsedRealtimeNanos(), target = frameTimeNs + latencyTrimMs * 1_000_000L;
        long age = now - target;
        if (frameTimeNs == 0 || age < 0 || age > 400_000_000L) {
            target = now - latencyMs * 1_000_000L;   // horloge de la caméra différente : retard fixe
        }
        int best = -1;
        long bd = Long.MAX_VALUE;
        for (int i = 0; i < Math.min(histCount, HISTORY); i++) {
            long d = Math.abs(histTime[i] - target);
            if (d < bd) {
                bd = d;
                best = i;
            }
        }
        return best;
    }

    /** Rotation de la tête (ou du téléphone) au moment où l'image affichée a été prise ; faux si inconnue. */
    public boolean captureRotation(float[] out) {
        int i = wanted && camera.running ? captureIndex() : -1;
        if (i < 0) {
            return false;
        }
        System.arraycopy(histRot[i], 0, out, 0, 9);
        return true;
    }

    /**
     * Comme draw(), mais l'image est posée dans la direction où regardait la tête quand elle a été
     * prise : le décor réel reste fixe quand on tourne la tête, au lieu de traîner derrière.
     */
    public void drawStabilized(int eye, float[] view, float[] projection) {
        if (!wanted || !camera.running) {
            return;
        }
        int best = captureIndex();
        if (best < 0) {
            draw(eye, projection);
            return;
        }
        System.arraycopy(histRot[best], 0, captureRot, 0, 9);
        for (int r = 0; r < 3; r++) {
            for (int c = 0; c < 3; c++) {
                captureModel[c * 4 + r] = captureRot[r * 3 + c];
            }
        }
        captureModel[3] = captureModel[7] = captureModel[11] = captureModel[12] = captureModel[13] = captureModel[14] = 0;
        captureModel[15] = 1;
        Matrix.multiplyMM(worldView, 0, view, 0, captureModel, 0);
        android.opengl.GLES20.glDisable(android.opengl.GLES20.GL_DEPTH_TEST);
        quad.draw(worldView, projection);
        android.opengl.GLES20.glEnable(android.opengl.GLES20.GL_DEPTH_TEST);
    }

    /** Distance à laquelle est dessinée l'image (m). */
    public static float distance() {
        return DISTANCE;
    }

    /** Dessine l'image de la caméra, fixée par rapport à la tête ; eye = -1 : sans écart entre les yeux (téléphone). */
    public void draw(int eye, float[] projection) {
        if (!wanted || !camera.running) {
            return;
        }
        Matrix.setIdentityM(eyeView, 0);
        Matrix.translateM(eyeView, 0, eye < 0 ? 0 : (eye == 0 ? 1 : -1) * IPD / 2, 0, 0);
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
