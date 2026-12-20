package org.opengvr.core.gl;

import android.opengl.GLES11Ext;
import android.opengl.GLES20;
import android.opengl.Matrix;

import java.nio.FloatBuffer;
import java.nio.ShortBuffer;

/**
 * Sphère (360°) ou demi-sphère (180°) vue de l'intérieur, texturée par une image
 * équirectangulaire venant d'une SurfaceTexture (vidéo ou photo).
 */
public class MediaSphere {
    private static final String VS =
            "uniform mat4 uMvp;\n" +
            "uniform mat4 uTexM;\n" +
            "attribute vec3 aPos;\n" +
            "attribute vec2 aUv;\n" +
            "varying vec2 vUv;\n" +
            "void main() {\n" +
            "  vUv = (uTexM * vec4(aUv, 0.0, 1.0)).xy;\n" +
            "  gl_Position = uMvp * vec4(aPos, 1.0);\n" +
            "}\n";
    private static final String FS =
            "#extension GL_OES_EGL_image_external : require\n" +
            "precision mediump float;\n" +
            "uniform samplerExternalOES uTex;\n" +
            "varying vec2 vUv;\n" +
            "void main() { gl_FragColor = vec4(texture2D(uTex, vUv).rgb, 1.0); }\n";

    private static final float RADIUS = 20f;
    private static final int LON = 96, LAT = 48;

    private int program, aPos, aUv, uMvp, uTexM, uTex;
    private FloatBuffer vb180, vb360;
    private ShortBuffer ib;
    private int indexCount;
    private final float[] mvp = new float[16];
    private final float[] finalTex = new float[16];
    private final float[] crop = {1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1};
    private final float[] flipY = {1, 0, 0, 0, 0, -1, 0, 0, 0, 0, 1, 0, 0, 1, 0, 1};
    public final float[] texMatrix = new float[16];
    public int texture;

    public MediaSphere() {
        Matrix.setIdentityM(texMatrix, 0);
    }

    public void init() {
        program = GlUtil.program(VS, FS);
        aPos = GLES20.glGetAttribLocation(program, "aPos");
        aUv = GLES20.glGetAttribLocation(program, "aUv");
        uMvp = GLES20.glGetUniformLocation(program, "uMvp");
        uTexM = GLES20.glGetUniformLocation(program, "uTexM");
        uTex = GLES20.glGetUniformLocation(program, "uTex");
        vb360 = build((float) (2 * Math.PI));
        vb180 = build((float) Math.PI);

        short[] idx = new short[LON * LAT * 6];
        int k = 0;
        for (int j = 0; j < LAT; j++) {
            for (int i = 0; i < LON; i++) {
                short a = (short) (j * (LON + 1) + i), b = (short) (a + 1);
                short c = (short) (a + LON + 1), d = (short) (c + 1);
                idx[k++] = a; idx[k++] = c; idx[k++] = b;
                idx[k++] = b; idx[k++] = c; idx[k++] = d;
            }
        }
        indexCount = k;
        ib = GlUtil.shorts(idx);
    }

    /** Maillage couvrant « span » radians en longitude, centré sur -z ; u = 0,5 devant. */
    private static FloatBuffer build(float span) {
        float[] v = new float[(LON + 1) * (LAT + 1) * 5];
        int o = 0;
        for (int j = 0; j <= LAT; j++) {
            float vv = (float) j / LAT;
            double phi = Math.PI / 2 - vv * Math.PI;
            for (int i = 0; i <= LON; i++) {
                float u = (float) i / LON;
                double theta = (u - 0.5) * span;
                v[o++] = (float) (RADIUS * Math.sin(theta) * Math.cos(phi));
                v[o++] = (float) (RADIUS * Math.sin(phi));
                v[o++] = (float) (-RADIUS * Math.cos(theta) * Math.cos(phi));
                v[o++] = u;
                v[o++] = vv;
            }
        }
        return GlUtil.floats(v);
    }

    public void setSurfaceTextureTransform(float[] st) {
        Matrix.multiplyMM(texMatrix, 0, st, 0, flipY, 0);
    }

    public void setCrop(float[] rect) {
        crop[0] = rect[2];
        crop[5] = rect[3];
        crop[12] = rect[0];
        crop[13] = rect[1];
    }

    /** @param view rotation de la tête seulement (pas de décalage des yeux : l'image est « à l'infini »). */
    public void draw(float[] view, float[] proj, boolean half) {
        Matrix.multiplyMM(mvp, 0, proj, 0, view, 0);
        Matrix.multiplyMM(finalTex, 0, texMatrix, 0, crop, 0);
        GLES20.glUseProgram(program);
        GLES20.glUniformMatrix4fv(uMvp, 1, false, mvp, 0);
        GLES20.glUniformMatrix4fv(uTexM, 1, false, finalTex, 0);
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, texture);
        GLES20.glUniform1i(uTex, 0);
        FloatBuffer vb = half ? vb180 : vb360;
        vb.position(0);
        GLES20.glVertexAttribPointer(aPos, 3, GLES20.GL_FLOAT, false, 20, vb);
        GLES20.glEnableVertexAttribArray(aPos);
        vb.position(3);
        GLES20.glVertexAttribPointer(aUv, 2, GLES20.GL_FLOAT, false, 20, vb);
        GLES20.glEnableVertexAttribArray(aUv);
        GLES20.glDisable(GLES20.GL_DEPTH_TEST);
        GLES20.glDrawElements(GLES20.GL_TRIANGLES, indexCount, GLES20.GL_UNSIGNED_SHORT, ib);
        GLES20.glEnable(GLES20.GL_DEPTH_TEST);
        GLES20.glDisableVertexAttribArray(aPos);
        GLES20.glDisableVertexAttribArray(aUv);
    }
}
