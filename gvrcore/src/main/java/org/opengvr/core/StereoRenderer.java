package org.opengvr.core;

import android.opengl.GLES20;
import android.opengl.GLSurfaceView;
import android.opengl.Matrix;
import android.util.Log;

import org.opengvr.core.gl.Distortion;
import org.opengvr.core.gl.EyeBuffer;

import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.opengles.GL10;

/**
 * Rendu stéréoscopique pour le Gear VR : chaque œil est rendu dans une texture,
 * puis déformé à l'écran pour compenser les lentilles.
 */
public class StereoRenderer implements GLSurfaceView.Renderer {
    private static final String TAG = "StereoRenderer";
    private static final float NEAR = 0.1f, FAR = 100f;
    /** Écart interpupillaire moyen utilisé pour la parallaxe (m). */
    private static final float IPD = 0.063f;

    private final HeadTracker tracker;
    private final VrScene scene;
    private final float xdpi, ydpi;
    private VrSettings settings;

    private Distortion distortion;
    private final EyeBuffer[] eyes = new EyeBuffer[2];
    private int width, height;

    private final float[] headRot = new float[9];
    private final float[] headView = new float[16];
    private final float[] eyeView = new float[16];
    private final float[] eyeShift = new float[16];
    private final float[] proj = new float[16];

    private volatile boolean settingsChanged;
    private long frames, lastFpsNs;
    public volatile float fps;
    /** Diffusion sur la télé, ou null. */
    volatile org.opengvr.core.tv.TvLink tv;

    public StereoRenderer(HeadTracker tracker, VrScene scene, VrSettings settings, float xdpi, float ydpi) {
        this.tracker = tracker;
        this.scene = scene;
        this.settings = settings;
        this.xdpi = xdpi;
        this.ydpi = ydpi;
    }

    /** Applique de nouveaux réglages optiques à l'image suivante. */
    public void updateSettings(VrSettings s) {
        settings = s;
        settingsChanged = true;
    }

    public VrSettings getSettings() {
        return settings;
    }

    @Override
    public void onSurfaceCreated(GL10 unused, EGLConfig config) {
        scene.onGlInit();
    }

    @Override
    public void onSurfaceChanged(GL10 unused, int w, int h) {
        width = w;
        height = h;
        // Résolution par œil : environ la moitié de l'écran, arrondie, au plus 1536
        int size = Math.min(1536, Math.max(512, Math.round(Math.max(w / 2f, h) * 0.75f / 64) * 64));
        size = Math.max(512, Math.min(2048, Math.round(size * scene.renderScale() / 32) * 32));
        for (int i = 0; i < 2; i++) {
            if (eyes[i] != null) {
                eyes[i].release();
            }
            eyes[i] = new EyeBuffer(size, scene.samples());
        }
        buildDistortion();
        Log.i(TAG, "Surface " + w + "x" + h + ", texture par œil " + size + ", dpi " + xdpi + "x" + ydpi);
    }

    private void buildDistortion() {
        float dx = settings.dpiOverride > 0 ? settings.dpiOverride : xdpi;
        float dy = settings.dpiOverride > 0 ? settings.dpiOverride : ydpi;
        distortion = new Distortion(width, height, dx, dy, settings);
        distortion.init();
        float t = distortion.tanHalfFov * NEAR;
        Matrix.frustumM(proj, 0, -t, t, -t, t, NEAR, FAR);
    }

    /** Petit point rouge en haut de chaque œil, dans le casque seulement : l'image est visible sur la télé. */
    private void tvLight() {
        int d = Math.max(6, height / 130);
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0);
        GLES20.glEnable(GLES20.GL_SCISSOR_TEST);
        GLES20.glClearColor(0.9f, 0.12f, 0.1f, 1);
        for (int eye = 0; eye < 2; eye++) {
            GLES20.glScissor((eye * 2 + 1) * width / 4 - d / 2, Math.round(height * 0.80f), d, d);
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT);
        }
        GLES20.glDisable(GLES20.GL_SCISSOR_TEST);
    }

    @Override
    public void onDrawFrame(GL10 unused) {
        if (settingsChanged) {
            settingsChanged = false;
            buildDistortion();
        }

        tracker.getHeadRotation(headRot, settings.predictionSeconds);
        // vue = R^T (colonne majeure)
        for (int i = 0; i < 3; i++) {
            for (int j = 0; j < 3; j++) {
                headView[j * 4 + i] = headRot[j * 3 + i];
            }
        }
        headView[3] = headView[7] = headView[11] = 0;
        headView[12] = headView[13] = headView[14] = 0;
        headView[15] = 1;

        scene.onFrame(headRot);

        GLES20.glEnable(GLES20.GL_DEPTH_TEST);
        for (int eye = 0; eye < 2; eye++) {
            eyes[eye].bind();
            GLES20.glClearColor(0.02f, 0.02f, 0.03f, 1f);
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT | GLES20.GL_DEPTH_BUFFER_BIT);
            Matrix.setIdentityM(eyeShift, 0);
            Matrix.translateM(eyeShift, 0, (eye == 0 ? 1 : -1) * IPD / 2, 0, 0);
            Matrix.multiplyMM(eyeView, 0, eyeShift, 0, headView, 0);
            scene.drawEye(eye, eyeView, proj);
            eyes[eye].resolve();
        }

        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0);
        GLES20.glViewport(0, 0, width, height);
        GLES20.glDisable(GLES20.GL_DEPTH_TEST);
        GLES20.glClearColor(0, 0, 0, 1);
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT);
        for (int eye = 0; eye < 2; eye++) {
            distortion.draw(eye, eyes[eye].texture);
        }
        org.opengvr.core.tv.TvLink t = tv;
        if (t != null) {
            t.frame(eyes[0].texture);
            if (t.isLive()) tvLight();
        }

        frames++;
        long now = System.nanoTime();
        if (now - lastFpsNs > 1_000_000_000L) {
            fps = frames * 1e9f / (now - lastFpsNs);
            frames = 0;
            lastFpsNs = now;
        }
    }
}
