package org.opengvr.core.gl;

import android.opengl.GLES20;
import android.opengl.Matrix;

import java.nio.FloatBuffer;

/** Dessin de lignes et de points de couleur unie (sol, laser, curseur). */
public class Shapes {
    private static final String VS =
            "uniform mat4 uMvp;\n" +
            "uniform float uPointSize;\n" +
            "attribute vec3 aPos;\n" +
            "void main() { gl_Position = uMvp * vec4(aPos, 1.0); gl_PointSize = uPointSize; }\n";
    private static final String FS =
            "precision mediump float;\n" +
            "uniform vec4 uColor;\n" +
            "uniform float uRound;\n" +
            "void main() {\n" +
            "  if (uRound > 0.5) {\n" +
            "    vec2 d = gl_PointCoord - vec2(0.5);\n" +
            "    if (dot(d, d) > 0.25) discard;\n" +
            "  }\n" +
            "  gl_FragColor = uColor;\n" +
            "}\n";

    private int program, aPos, uMvp, uColor, uPointSize, uRound;
    private final float[] mvp = new float[16];
    private FloatBuffer grid;
    private int gridCount;
    private final FloatBuffer tmp = GlUtil.floats(new float[6]);

    public void init() {
        program = GlUtil.program(VS, FS);
        aPos = GLES20.glGetAttribLocation(program, "aPos");
        uMvp = GLES20.glGetUniformLocation(program, "uMvp");
        uColor = GLES20.glGetUniformLocation(program, "uColor");
        uPointSize = GLES20.glGetUniformLocation(program, "uPointSize");
        uRound = GLES20.glGetUniformLocation(program, "uRound");

        // Quadrillage au sol, 1,6 m sous les yeux
        int n = 20;
        float[] g = new float[(2 * n + 1) * 2 * 6];
        int o = 0;
        for (int i = -n; i <= n; i++) {
            g[o++] = i; g[o++] = -1.6f; g[o++] = -n;
            g[o++] = i; g[o++] = -1.6f; g[o++] = n;
            g[o++] = -n; g[o++] = -1.6f; g[o++] = i;
            g[o++] = n; g[o++] = -1.6f; g[o++] = i;
        }
        gridCount = o / 3;
        grid = GlUtil.floats(g);
    }

    private void begin(float[] view, float[] proj, float r, float g, float b, float a) {
        Matrix.multiplyMM(mvp, 0, proj, 0, view, 0);
        GLES20.glUseProgram(program);
        GLES20.glUniformMatrix4fv(uMvp, 1, false, mvp, 0);
        GLES20.glUniform4f(uColor, r, g, b, a);
        GLES20.glEnable(GLES20.GL_BLEND);
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA);
    }

    private void end() {
        GLES20.glDisableVertexAttribArray(aPos);
        GLES20.glDisable(GLES20.GL_BLEND);
    }

    public void drawGrid(float[] view, float[] proj) {
        begin(view, proj, 0.25f, 0.35f, 0.6f, 0.5f);
        GLES20.glUniform1f(uRound, 0);
        grid.position(0);
        GLES20.glVertexAttribPointer(aPos, 3, GLES20.GL_FLOAT, false, 12, grid);
        GLES20.glEnableVertexAttribArray(aPos);
        GLES20.glLineWidth(2f);
        GLES20.glDrawArrays(GLES20.GL_LINES, 0, gridCount);
        end();
    }

    public void drawLine(float[] view, float[] proj, float[] a, float[] b, float[] rgba) {
        begin(view, proj, rgba[0], rgba[1], rgba[2], rgba[3]);
        GLES20.glUniform1f(uRound, 0);
        tmp.position(0);
        tmp.put(a[0]).put(a[1]).put(a[2]).put(b[0]).put(b[1]).put(b[2]).position(0);
        GLES20.glVertexAttribPointer(aPos, 3, GLES20.GL_FLOAT, false, 12, tmp);
        GLES20.glEnableVertexAttribArray(aPos);
        GLES20.glLineWidth(3f);
        GLES20.glDrawArrays(GLES20.GL_LINES, 0, 2);
        end();
    }

    public void drawPoint(float[] view, float[] proj, float[] p, float sizePx, float[] rgba) {
        begin(view, proj, rgba[0], rgba[1], rgba[2], rgba[3]);
        GLES20.glUniform1f(uRound, 1);
        GLES20.glUniform1f(uPointSize, sizePx);
        GLES20.glDisable(GLES20.GL_DEPTH_TEST);
        tmp.position(0);
        tmp.put(p[0]).put(p[1]).put(p[2]).position(0);
        GLES20.glVertexAttribPointer(aPos, 3, GLES20.GL_FLOAT, false, 12, tmp);
        GLES20.glEnableVertexAttribArray(aPos);
        GLES20.glDrawArrays(GLES20.GL_POINTS, 0, 1);
        GLES20.glEnable(GLES20.GL_DEPTH_TEST);
        end();
    }
}
