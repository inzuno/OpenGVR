package org.opengvr.anato;

import static android.opengl.GLES30.*;

import android.content.Context;
import android.opengl.GLSurfaceView;
import android.opengl.Matrix;
import android.view.GestureDetector;
import android.view.MotionEvent;

import javax.microedition.khronos.egl.EGL10;
import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.egl.EGLDisplay;
import javax.microedition.khronos.opengles.GL10;

/** Vue 3D du téléphone : un doigt tourne, deux doigts déplacent et zooment, toucher désigne. */
class BodyView extends GLSurfaceView implements GLSurfaceView.Renderer {
    interface Listener {
        void onPick(int part);
    }

    private final BodyGl gl = new BodyGl();
    private volatile Model model;
    Listener listener;
    // Caméra en orbite
    private volatile float yaw = 0.35f, pitch = 0.05f, dist = 2.9f, tx = 0, ty = 0.9f, tz = 0;
    private volatile float gYaw = 0.35f, gPitch = 0.05f, gDist = 2.9f, gx = 0, gy = 0.9f, gz = 0;
    private float spinV;
    /** Partie de l'écran cachée par la fiche (0..1), en bas ou à droite. */
    volatile float coverBottom, coverRight;
    private float cb, cr;
    private int w = 1, h = 1;
    private long last;
    volatile boolean night;
    private final float[] proj = new float[16], view = new float[16], vp = new float[16], inv = new float[16], eye = new float[3], key = new float[3], fill = new float[3];

    BodyView(Context c) {
        super(c);
        setEGLContextClientVersion(3);
        setEGLConfigChooser((EGL10 egl, EGLDisplay d) -> {
            for (int s : new int[]{4, 2, 0}) {
                int[] a = {EGL10.EGL_RED_SIZE, 8, EGL10.EGL_GREEN_SIZE, 8, EGL10.EGL_BLUE_SIZE, 8, EGL10.EGL_DEPTH_SIZE, 24, EGL10.EGL_RENDERABLE_TYPE, 0x40, EGL10.EGL_SAMPLE_BUFFERS, s > 0 ? 1 : 0, EGL10.EGL_SAMPLES, s, EGL10.EGL_NONE};
                EGLConfig[] o = new EGLConfig[1];
                int[] n = new int[1];
                if (egl.eglChooseConfig(d, a, o, 1, n) && n[0] > 0) return o[0];
            }
            throw new IllegalStateException("Aucune configuration OpenGL ES 3");
        });
        setPreserveEGLContextOnPause(true);
        setRenderer(this);
        // Écran très fin et téléphone ancien : image calculée un peu moins finement, boutons inchangés
        android.util.DisplayMetrics dm = new android.util.DisplayMetrics();
        ((android.app.Activity) c).getWindowManager().getDefaultDisplay().getRealMetrics(dm);
        shrink = BodyGl.OLD && Math.min(dm.widthPixels, dm.heightPixels) > 1100 ? 0.72f : 1;
        gestures = new GestureDetector(c, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onSingleTapUp(MotionEvent e) {
                if (!multi) tap(e.getX(), e.getY(), false);
                return true;
            }

            @Override
            public boolean onDoubleTap(MotionEvent e) {
                tap(e.getX(), e.getY(), true);
                return true;
            }
        });
    }

    private final float shrink;

    @Override
    protected void onSizeChanged(int nw, int nh, int ow, int oh) {
        super.onSizeChanged(nw, nh, ow, oh);
        if (shrink < 1) getHolder().setFixedSize(Math.round(nw * shrink), Math.round(nh * shrink));
    }

    void setModel(Model m) {
        model = m;
    }

    /** Cadre une structure. */
    void focus(Body.Part p) {
        gx = (p.lo[0] + p.hi[0]) / 2;
        gy = (p.lo[1] + p.hi[1]) / 2;
        gz = (p.lo[2] + p.hi[2]) / 2;
        gDist = Math.max(0.2f, Math.min(3.0f, p.size() * 2.6f + 0.14f));
        if (model != null && model.body.animal()) {
            float end = model.body.who == Body.DOG ? 0.36f : 0.55f;
            // Quadrupède : de profil, de face pour la tête, de dos pour la croupe
            float a = (float) Math.atan2(gx >= -0.01f ? 1 : -1, Math.max(0, gz - end) * 3 - Math.max(0, -gz - end) * 2);
            while (a - yaw > Math.PI) a -= 2 * (float) Math.PI;
            while (a - yaw < -Math.PI) a += 2 * (float) Math.PI;
            gYaw = a;
            gPitch = 0.12f;
            spinV = 0;
            return;
        }
        // Regarder depuis le côté où la structure est la plus proche de la surface
        float a = (float) Math.atan2(gx, gz + 0.03f);
        if (Math.hypot(gx, gz + 0.03f) > 0.03f) {
            while (a - yaw > Math.PI) a -= 2 * (float) Math.PI;
            while (a - yaw < -Math.PI) a += 2 * (float) Math.PI;
            gYaw = a;
        }
        gPitch = 0.08f;
        spinV = 0;
    }

    void home() {
        gx = gz = 0;
        Model m = model;
        if (m != null && m.body.animal()) {
            float[] a = m.body.lo, b = m.body.hi;
            float len = Math.max(b[2] - a[2], (b[1] - a[1]) * 1.1f), asp = getHeight() > 0 ? (float) getWidth() / getHeight() : 0.5f;
            gz = (a[2] + b[2]) / 2;
            gy = (a[1] + b[1]) / 2;
            // En hauteur, le chat est vu de trois quarts : il tient mieux dans l'écran
            gYaw = (float) (Math.round(yaw / (2 * Math.PI)) * 2 * Math.PI) + (asp < 0.8f ? 0.8f : 1.2f);
            gDist = asp < 0.8f ? len * 2.75f : len * 1.35f;
            gPitch = 0.12f;
            spinV = 0;
            return;
        }
        gy = 0.88f;
        gDist = 2.9f;
        gYaw = Math.round(yaw / (2 * Math.PI)) * 2 * (float) Math.PI;
        gPitch = 0.03f;
        spinV = 0;
    }

    void aim(float x, float y, float z) {
        gx = tx = x;
        gy = ty = y;
        gz = tz = z;
    }

    void look(float y, float p, float d) {
        gYaw = yaw = y;
        gPitch = pitch = p;
        gDist = dist = d;
    }

    // --- Gestes ---

    private final GestureDetector gestures;
    private boolean multi;
    private float lx, ly, ld;
    private int count;

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        gestures.onTouchEvent(e);
        int n = e.getPointerCount(), act = e.getActionMasked();
        if (act == MotionEvent.ACTION_DOWN) multi = false;
        if (n > 1) multi = true;
        float cx = 0, cy = 0, d = 0;
        int up = act == MotionEvent.ACTION_POINTER_UP ? e.getActionIndex() : -1, m = 0;
        for (int i = 0; i < n; i++) if (i != up) {
            cx += e.getX(i);
            cy += e.getY(i);
            m++;
        }
        cx /= m;
        cy /= m;
        for (int i = 0; i < n; i++) if (i != up) d += Math.hypot(e.getX(i) - cx, e.getY(i) - cy) / m;
        if (act == MotionEvent.ACTION_MOVE && m == count) {
            float dx = cx - lx, dy = cy - ly, u = Math.min(getWidth(), getHeight());
            if (m == 1 && !multi) {
                float k = 3.4f / u * Math.min(1, 0.35f + dist * 0.4f);
                gYaw = yaw = yaw - dx * k;
                gPitch = pitch = clamp(pitch + dy * k, -1.45f, 1.45f);
                spinV = -dx * k * 20;
            } else if (m >= 2) {
                float s = 2 * dist * (float) Math.tan(FOV / 2) / getHeight(), c = (float) Math.cos(yaw), sn = (float) Math.sin(yaw);
                gx = tx = clamp(tx - dx * s * c, -0.6f, 0.6f);
                gz = tz = clamp(tz + dx * s * sn, -1f, 1f);
                gy = ty = clamp(ty + dy * s, -0.05f, 1.8f);
                if (ld > 10 && d > 10) gDist = dist = clamp(dist * ld / d, 0.07f, 4.5f);
                spinV = 0;
            }
        } else if (act == MotionEvent.ACTION_DOWN) spinV = 0;
        lx = cx;
        ly = cy;
        ld = d;
        count = m;
        return true;
    }

    private static final float FOV = (float) Math.toRadians(38);

    static float clamp(float v, float a, float b) {
        return Math.max(a, Math.min(b, v));
    }

    private void tap(float px, float py, boolean twice) {
        float x = 2 * px / getWidth() - 1, y = 1 - 2 * py / getHeight();
        queueEvent(() -> {
            Model m = model;
            if (m == null || !Matrix.invertM(inv, 0, vp, 0)) return;
            float[] a = new float[4], in = {x, y, 1, 1};
            Matrix.multiplyMV(a, 0, inv, 0, in, 0);
            float dx = a[0] / a[3] - eye[0], dy = a[1] / a[3] - eye[1], dz = a[2] / a[3] - eye[2], l = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
            int hit = m.pick(eye.clone(), new float[]{dx / l, dy / l, dz / l});
            if (hit >= 0 && twice) post(() -> focus(m.body.parts[hit]));
            post(() -> {
                if (listener != null) listener.onPick(hit);
            });
        });
    }

    // --- Rendu ---

    @Override
    public void onSurfaceCreated(GL10 u, EGLConfig c) {
        gl.init();
    }

    @Override
    public void onSurfaceChanged(GL10 u, int width, int height) {
        w = width;
        h = height;
    }

    volatile float fps;

    @Override
    public void onDrawFrame(GL10 u) {
        long now = System.nanoTime();
        float dt = last == 0 ? 0.016f : Math.min(0.08f, (now - last) / 1e9f);
        last = now;
        fps += (1 / dt - fps) * 0.05f;
        if (BuildConfig.DEBUG && now / 3_000_000_000L != (now - (long) (dt * 1e9)) / 3_000_000_000L) android.util.Log.i("AnatoGVR", Math.round(fps) + " images/s, " + gl.triangles / 1000 + " k triangles, " + gl.calls() + " traces");
        float k = 1 - (float) Math.exp(-dt * 7);
        if (Math.abs(spinV) > 0.01f && count == 0) {
            gYaw += spinV * dt;
            spinV *= (float) Math.exp(-dt * 3.5f);
        }
        yaw += (gYaw - yaw) * k;
        pitch += (gPitch - pitch) * k;
        dist *= (float) Math.pow(gDist / dist, k);
        tx += (gx - tx) * k;
        ty += (gy - ty) * k;
        tz += (gz - tz) * k;
        cb += (coverBottom - cb) * k;
        cr += (coverRight - cr) * k;
        glViewport(0, 0, w, h);
        if (night) glClearColor(0.05f, 0.004f, 0.002f, 1);
        else glClearColor(0.055f, 0.066f, 0.085f, 1);
        glClear(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT);
        Model m = model;
        gl.set(m);
        if (m == null) return;
        gl.update(dt);
        float cp = (float) Math.cos(pitch), sp = (float) Math.sin(pitch), cy = (float) Math.cos(yaw), sy = (float) Math.sin(yaw);
        // Écran étroit : on recule pour garder la même largeur visible
        float asp = (float) w / h, dd = dist * (asp < 0.55f ? 0.55f / asp : 1) / (1 - 0.55f * Math.max(cb, cr * 0.6f));
        eye[0] = tx + dd * cp * sy;
        eye[1] = ty + dd * sp;
        eye[2] = tz + dd * cp * cy;
        Matrix.setLookAtM(view, 0, eye[0], eye[1], eye[2], tx, ty, tz, 0, 1, 0);
        float near = Math.max(0.004f, dd * 0.05f), t = near * (float) Math.tan(FOV / 2);
        // Le centre de l'image se décale pour rester dans la partie libre
        float ox = cr * t * asp, oy = -cb * t;
        Matrix.frustumM(proj, 0, -t * asp + ox, t * asp + ox, -t + oy, t + oy, near, dd + 3);
        Matrix.multiplyMM(vp, 0, proj, 0, view, 0);
        dir(key, -0.45f, 0.55f, 0.75f);
        dir(fill, 0.8f, -0.05f, 0.45f);
        gl.dim = 1;
        gl.cull(vp, eye, h / 2f * proj[5], 0);
        gl.draw(vp, eye, key, fill);
        if (night) redden();
    }

    /** Direction donnée dans le repère de la caméra -> repère du corps. */
    private void dir(float[] o, float x, float y, float z) {
        float l = (float) Math.sqrt(x * x + y * y + z * z);
        for (int i = 0; i < 3; i++) o[i] = (view[i * 4] * x + view[i * 4 + 1] * y + view[i * 4 + 2] * z) / l;
    }

    private int pRed;

    private void redden() {
        if (pRed == 0 || !glIsProgram(pRed)) {
            pRed = org.opengvr.core.gl.GlUtil.program("#version 300 es\nvoid main(){gl_Position=vec4(gl_VertexID==1?3.:-1.,gl_VertexID==2?3.:-1.,0.,1.);}\n", "#version 300 es\nprecision mediump float;out vec4 o;void main(){o=vec4(.8,.17,.1,1.);}\n");
        }
        glUseProgram(pRed);
        glDisable(GL_DEPTH_TEST);
        glEnable(GL_BLEND);
        glBlendFunc(GL_DST_COLOR, GL_ZERO);
        glDrawArrays(GL_TRIANGLES, 0, 3);
        glDisable(GL_BLEND);
    }
}
