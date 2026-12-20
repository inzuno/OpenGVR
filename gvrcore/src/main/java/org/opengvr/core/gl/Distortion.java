package org.opengvr.core.gl;

import android.opengl.GLES20;

import org.opengvr.core.VrSettings;

import java.nio.FloatBuffer;
import java.nio.ShortBuffer;

/**
 * Correction de la distorsion des lentilles du Gear VR (pré-déformation en barillet
 * et correction des aberrations chromatiques), par un maillage par œil.
 *
 * Modèle (SDK Oculus Mobile, profil Gear VR) : un point de l'écran à une distance d (m)
 * du centre de la lentille correspond à la tangente d'angle
 *     tan = (d / 0.036) * K((d / 0.036)²)
 * où K est une spline de Catmull-Rom à 11 coefficients.
 */
public class Distortion {
    private static final float METERS_PER_TAN_AT_CENTER = 0.036f;
    private static final float[] K = {1.0f, 1.021f, 1.051f, 1.086f, 1.128f, 1.177f,
            1.232f, 1.295f, 1.368f, 1.452f, 1.560f};
    private static final float MAX_R = 1.0f;
    private static final float[] CHROMA = {-0.006f, 0.0f, 0.014f, 0.0f};

    private static final int GRID = 40;
    // position (2), uv rouge (2), uv vert (2), uv bleu (2), vignette (1)
    private static final int STRIDE_FLOATS = 9;

    private static final String VS =
            "attribute vec2 aPos;\n" +
            "attribute vec2 aR;\n" +
            "attribute vec2 aG;\n" +
            "attribute vec2 aB;\n" +
            "attribute float aVig;\n" +
            "varying vec2 vR;\n" +
            "varying vec2 vG;\n" +
            "varying vec2 vB;\n" +
            "varying float vVig;\n" +
            "void main() {\n" +
            "  vR = aR; vG = aG; vB = aB; vVig = aVig;\n" +
            "  gl_Position = vec4(aPos, 0.0, 1.0);\n" +
            "}\n";

    private static final String FS =
            "precision mediump float;\n" +
            "uniform sampler2D uTex;\n" +
            "varying vec2 vR;\n" +
            "varying vec2 vG;\n" +
            "varying vec2 vB;\n" +
            "varying float vVig;\n" +
            "void main() {\n" +
            "  float r = texture2D(uTex, vR).r;\n" +
            "  float g = texture2D(uTex, vG).g;\n" +
            "  float b = texture2D(uTex, vB).b;\n" +
            "  // Assombrissement des bords calculé par pixel (bord net, sans escalier)\n" +
            "  vec2 e = min(vB, 1.0 - vB);\n" +
            "  float vig = clamp(min(e.x, e.y) / 0.03, 0.0, 1.0);\n" +
            "  gl_FragColor = vec4(vec3(r, g, b) * vig, 1.0);\n" +
            "}\n";

    private int program;
    private int aPos, aR, aG, aB, aVig, uTex;
    private final FloatBuffer[] vertices = new FloatBuffer[2];
    private ShortBuffer indices;
    private int indexCount;

    /** Tangente du demi-champ couvert par la texture de chaque œil. */
    public final float tanHalfFov;

    /**
     * @param widthPx  largeur de l'écran en paysage (pixels)
     * @param heightPx hauteur
     * @param xdpi     densité horizontale réelle (pixels par pouce)
     * @param ydpi     densité verticale
     */
    public Distortion(int widthPx, int heightPx, float xdpi, float ydpi, VrSettings s) {
        tanHalfFov = (float) Math.tan(Math.toRadians(s.halfFovDeg));
        float widthM = widthPx / xdpi * 0.0254f;
        float heightM = heightPx / ydpi * 0.0254f;

        for (int eye = 0; eye < 2; eye++) {
            float lensX = widthM / 2 + (eye == 0 ? -1 : 1) * s.lensSeparation / 2;
            float lensY = heightM / 2 + s.verticalOffset;
            float x0 = eye == 0 ? 0 : widthM / 2;
            float[] v = new float[(GRID + 1) * (GRID + 1) * STRIDE_FLOATS];
            int o = 0;
            for (int j = 0; j <= GRID; j++) {
                for (int i = 0; i <= GRID; i++) {
                    float xm = x0 + (widthM / 2) * i / GRID;
                    float ym = heightM * j / GRID;
                    float sx = (xm - lensX) / METERS_PER_TAN_AT_CENTER;
                    float sy = (ym - lensY) / METERS_PER_TAN_AT_CENTER;
                    float rsq = sx * sx + sy * sy;
                    float scale = 1f + (catmullRom(rsq / MAX_R) - 1f) * s.distortionScale;
                    float tx = sx * scale, ty = sy * scale;
                    float tsq = tx * tx + ty * ty;
                    float cr = s.chromaCorrection ? 1f + CHROMA[0] + CHROMA[1] * tsq : 1f;
                    float cb = s.chromaCorrection ? 1f + CHROMA[2] + CHROMA[3] * tsq : 1f;

                    v[o++] = xm / widthM * 2f - 1f;
                    v[o++] = ym / heightM * 2f - 1f;
                    o = putUv(v, o, tx * cr, ty * cr);
                    o = putUv(v, o, tx, ty);
                    o = putUv(v, o, tx * cb, ty * cb);
                    v[o++] = vignette(tx * cb, ty * cb);
                }
            }
            vertices[eye] = GlUtil.floats(v);
        }

        short[] idx = new short[GRID * GRID * 6];
        int k = 0;
        for (int j = 0; j < GRID; j++) {
            for (int i = 0; i < GRID; i++) {
                short a = (short) (j * (GRID + 1) + i);
                short b = (short) (a + 1);
                short c = (short) (a + GRID + 1);
                short d = (short) (c + 1);
                idx[k++] = a; idx[k++] = b; idx[k++] = c;
                idx[k++] = b; idx[k++] = d; idx[k++] = c;
            }
        }
        indexCount = k;
        indices = GlUtil.shorts(idx);
    }

    private int putUv(float[] v, int o, float tx, float ty) {
        v[o++] = (tx / tanHalfFov + 1f) * 0.5f;
        v[o++] = (ty / tanHalfFov + 1f) * 0.5f;
        return o;
    }

    /** Assombrit doucement les bords de l'image (et met à zéro hors de la texture). */
    private float vignette(float tx, float ty) {
        float ux = (tx / tanHalfFov + 1f) * 0.5f;
        float uy = (ty / tanHalfFov + 1f) * 0.5f;
        float m = Math.min(Math.min(ux, 1f - ux), Math.min(uy, 1f - uy));
        float f = m / 0.03f;
        return Math.max(0f, Math.min(1f, f));
    }

    static float catmullRom(float x) {
        int n = K.length;
        float scaled = (n - 1) * x;
        float floor = (float) Math.floor(scaled);
        floor = Math.max(0, Math.min(n - 1, floor));
        float t = scaled - floor;
        int k = (int) floor;
        float p0, p1, m0, m1;
        if (k == 0) {
            p0 = 1.0f;
            m0 = K[1] - K[0];
            p1 = K[1];
            m1 = 0.5f * (K[2] - K[0]);
        } else if (k < n - 2) {
            p0 = K[k];
            m0 = 0.5f * (K[k + 1] - K[k - 1]);
            p1 = K[k + 1];
            m1 = 0.5f * (K[k + 2] - K[k]);
        } else if (k == n - 2) {
            p0 = K[n - 2];
            m0 = 0.5f * (K[n - 1] - K[n - 3]);
            p1 = K[n - 1];
            m1 = K[n - 1] - K[n - 2];
        } else {
            p0 = K[n - 1];
            m0 = K[n - 1] - K[n - 2];
            p1 = p0 + m0;
            m1 = m0;
        }
        float omt = 1f - t;
        return (p0 * (1f + 2f * t) + m0 * t) * omt * omt
                + (p1 * (1f + 2f * omt) - m1 * omt) * t * t;
    }

    public void init() {
        program = GlUtil.program(VS, FS);
        aPos = GLES20.glGetAttribLocation(program, "aPos");
        aR = GLES20.glGetAttribLocation(program, "aR");
        aG = GLES20.glGetAttribLocation(program, "aG");
        aB = GLES20.glGetAttribLocation(program, "aB");
        aVig = GLES20.glGetAttribLocation(program, "aVig");
        uTex = GLES20.glGetUniformLocation(program, "uTex");
    }

    public void draw(int eye, int eyeTexture) {
        GLES20.glUseProgram(program);
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, eyeTexture);
        GLES20.glUniform1i(uTex, 0);

        FloatBuffer vb = vertices[eye];
        int stride = STRIDE_FLOATS * 4;
        attrib(vb, aPos, 2, 0, stride);
        attrib(vb, aR, 2, 2, stride);
        attrib(vb, aG, 2, 4, stride);
        attrib(vb, aB, 2, 6, stride);
        attrib(vb, aVig, 1, 8, stride);

        GLES20.glDrawElements(GLES20.GL_TRIANGLES, indexCount, GLES20.GL_UNSIGNED_SHORT, indices);

        GLES20.glDisableVertexAttribArray(aPos);
        GLES20.glDisableVertexAttribArray(aR);
        GLES20.glDisableVertexAttribArray(aG);
        GLES20.glDisableVertexAttribArray(aB);
        GLES20.glDisableVertexAttribArray(aVig);
    }

    private static void attrib(FloatBuffer vb, int loc, int size, int offsetFloats, int stride) {
        if (loc < 0) {
            return;
        }
        vb.position(offsetFloats);
        GLES20.glVertexAttribPointer(loc, size, GLES20.GL_FLOAT, false, stride, vb);
        GLES20.glEnableVertexAttribArray(loc);
    }
}
