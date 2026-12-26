package org.opengvr.bino;

import android.opengl.GLES20;
import android.opengl.Matrix;

import org.opengvr.core.gl.GlUtil;

import java.nio.FloatBuffer;
import java.nio.ShortBuffer;

/** Dessin du relief, des lignes de crête et du masque de jumelles. */
class ReliefGl {
    private int mesh, mPos, mCol, mMvp;
    private int line, lA, lB, lK, lMvp, lScreen, lColor, lFar;
    private final FloatBuffer one = GlUtil.floats(new float[6 * Panorama.RIBBON]);
    private final int[] viewport = new int[4];
    private int mask, kPos, kSize;
    private int indexBuffer, indexCount;
    private final int[] sectors = new int[Panorama.SECTORS], lines = new int[5];
    private final int[] traceCount = new int[3];
    private int lRange;
    private int skyCount, crestCount;
    private boolean loaded;
    private FloatBuffer quad;
    private final float[] mvp = new float[16];

    void init() {
        mesh = GlUtil.program("uniform mat4 uMvp; attribute vec3 aPos; attribute vec4 aCol; varying vec4 vCol;\n"
                        + "void main() { gl_Position = uMvp * vec4(aPos, 1.0); vCol = aCol; }",
                "precision mediump float; varying vec4 vCol; void main() { gl_FragColor = vCol; }");
        mPos = GLES20.glGetAttribLocation(mesh, "aPos");
        mCol = GLES20.glGetAttribLocation(mesh, "aCol");
        mMvp = GLES20.glGetUniformLocation(mesh, "uMvp");
        // Traits : rubans élargis à l'écran (l'épaisseur de ligne d'OpenGL n'est pas garantie), cœur clair et
        // liseré sombre, lisibles sur le ciel comme sur la neige
        line = GlUtil.program("uniform mat4 uMvp; uniform vec3 uScreen; uniform vec2 uRange; attribute vec4 aA; attribute vec3 aB; attribute vec2 aK;\n"
                        + "varying float vD; varying float vS;\n"
                        + "void main() {\n"
                        + "  vec4 a = uMvp * vec4(aA.xyz, 1.0), b = uMvp * vec4(aB, 1.0);\n"
                        + "  vD = clamp(log(aA.w + 1.0) / 5.0, 0.0, 1.0); vS = aK.x;\n"
                        + "  if (a.w < 0.05 || b.w < 0.05 || aA.w < uRange.x || aA.w > uRange.y) { gl_Position = vec4(0.0, 0.0, 2.0, 1.0); return; }\n"
                        + "  vec2 d = (b.xy / b.w - a.xy / a.w) * uScreen.xy;\n"
                        + "  d = d / max(length(d), 0.0001);\n"
                        + "  vec4 p = mix(a, b, aK.y);\n"
                        + "  vec2 o = (vec2(-d.y, d.x) * aK.x + d * (aK.y - 0.5) * 0.6) * uScreen.z / uScreen.xy;\n"
                        + "  gl_Position = vec4(p.xy + o * p.w, p.z, p.w);\n"
                        + "}",
                "precision mediump float; varying float vD; varying float vS; uniform vec4 uColor; uniform vec4 uFar;\n"
                        + "void main() { vec4 c = mix(uColor, uFar, vD); float s = abs(vS);\n"
                        + "  float core = 1.0 - smoothstep(0.42, 0.62, s);\n"
                        + "  float a = mix(0.45 * (1.0 - smoothstep(0.6, 1.0, s)), 1.0, core) * c.a;\n"
                        + "  gl_FragColor = vec4(c.rgb * core, a); }");
        lA = GLES20.glGetAttribLocation(line, "aA");
        lB = GLES20.glGetAttribLocation(line, "aB");
        lK = GLES20.glGetAttribLocation(line, "aK");
        lMvp = GLES20.glGetUniformLocation(line, "uMvp");
        lScreen = GLES20.glGetUniformLocation(line, "uScreen");
        lColor = GLES20.glGetUniformLocation(line, "uColor");
        lFar = GLES20.glGetUniformLocation(line, "uFar");
        lRange = GLES20.glGetUniformLocation(line, "uRange");
        mask = GlUtil.program("attribute vec2 aPos; varying vec2 vP; void main() { gl_Position = vec4(aPos, 0.0, 1.0); vP = aPos; }",
                "precision mediump float; varying vec2 vP; uniform float uSize;\n"
                        + "void main() { gl_FragColor = vec4(0.0, 0.0, 0.0, smoothstep(uSize * 0.97, uSize, length(vP))); }");
        kPos = GLES20.glGetAttribLocation(mask, "aPos");
        kSize = GLES20.glGetUniformLocation(mask, "uSize");
        quad = GlUtil.floats(new float[]{-1, -1, 1, -1, -1, 1, 1, 1});

        int rows = Panorama.ROWS, cols = Panorama.PER_SECTOR;
        short[] idx = new short[cols * (rows - 1) * 6];
        int o = 0;
        for (int c = 0; c < cols; c++) {
            for (int r = 0; r < rows - 1; r++) {
                int a = c * rows + r, b = a + rows;
                idx[o++] = (short) a;
                idx[o++] = (short) b;
                idx[o++] = (short) (a + 1);
                idx[o++] = (short) b;
                idx[o++] = (short) (b + 1);
                idx[o++] = (short) (a + 1);
            }
        }
        indexCount = o;
        ShortBuffer sb = GlUtil.shorts(idx);
        int[] t = new int[1];
        GLES20.glGenBuffers(1, t, 0);
        indexBuffer = t[0];
        GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, indexBuffer);
        GLES20.glBufferData(GLES20.GL_ELEMENT_ARRAY_BUFFER, o * 2, sb, GLES20.GL_STATIC_DRAW);
        GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, 0);
        GLES20.glGenBuffers(sectors.length, sectors, 0);
        GLES20.glGenBuffers(lines.length, lines, 0);
        java.util.Arrays.fill(traceCount, 0);
        loaded = false;
    }

    void upload(Panorama p) {
        for (int i = 0; i < sectors.length; i++) {
            put(sectors[i], p.mesh[i].capacity(), p.mesh[i]);
        }
        skyCount = p.skyLines.capacity() / Panorama.RIBBON;
        crestCount = p.crestLines.capacity() / Panorama.RIBBON;
        put(lines[0], skyCount * 4 * Panorama.RIBBON, p.skyLines);
        put(lines[1], crestCount * 4 * Panorama.RIBBON, p.crestLines);
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0);
        loaded = true;
    }

    /** Tracés d'une famille : 0 rivières, 1 sentiers, 2 itinéraire cherché (null : aucun). */
    void uploadTrace(int i, FloatBuffer b) {
        traceCount[i] = b == null ? 0 : b.capacity() / Panorama.RIBBON;
        if (traceCount[i] > 0) {
            put(lines[2 + i], b.capacity() * 4, b);
            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0);
        }
    }

    /** Dessine une famille de tracés entre deux distances (m). Entre beginLines et endLines. */
    void drawTrace(int i, int color, float alpha, float width, double from, double to) {
        if (traceCount[i] == 0) {
            return;
        }
        float r = (color >> 16 & 255) / 255f, g = (color >> 8 & 255) / 255f, b = (color & 255) / 255f;
        GLES20.glUniform4f(lColor, r, g, b, alpha);
        GLES20.glUniform4f(lFar, r, g, b, alpha * 0.8f);
        GLES20.glUniform2f(lRange, (float) (from / 1000), (float) (to / 1000));
        width(width);
        ribbons(lines[2 + i], traceCount[i]);
        GLES20.glUniform2f(lRange, -1, 1e6f);
    }

    private void ribbons(int buffer, int count) {
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, buffer);
        GLES20.glVertexAttribPointer(lA, 4, GLES20.GL_FLOAT, false, 36, 0);
        GLES20.glVertexAttribPointer(lB, 3, GLES20.GL_FLOAT, false, 36, 16);
        GLES20.glVertexAttribPointer(lK, 2, GLES20.GL_FLOAT, false, 36, 28);
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, count);
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0);
    }

    private static void put(int buffer, int bytes, java.nio.Buffer data) {
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, buffer);
        GLES20.glBufferData(GLES20.GL_ARRAY_BUFFER, bytes, data.position(0), GLES20.GL_STATIC_DRAW);
    }

    /** @param az azimut regardé, half demi-largeur à couvrir (degrés) : les secteurs hors champ sont sautés. */
    void drawMesh(float[] view, float[] proj, double az, double half) {
        if (!loaded) {
            return;
        }
        Matrix.multiplyMM(mvp, 0, proj, 0, view, 0);
        GLES20.glUseProgram(mesh);
        GLES20.glUniformMatrix4fv(mMvp, 1, false, mvp, 0);
        GLES20.glEnable(GLES20.GL_DEPTH_TEST);
        GLES20.glDisable(GLES20.GL_BLEND);
        GLES20.glEnableVertexAttribArray(mPos);
        GLES20.glEnableVertexAttribArray(mCol);
        GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, indexBuffer);
        double w = 360.0 / Panorama.SECTORS;
        for (int i = 0; i < sectors.length; i++) {
            if (Math.abs(Geo.wrap((i + 0.5) * w - az)) > half + w / 2) {
                continue;
            }
            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, sectors[i]);
            GLES20.glVertexAttribPointer(mPos, 3, GLES20.GL_FLOAT, false, 16, 0);
            GLES20.glVertexAttribPointer(mCol, 4, GLES20.GL_UNSIGNED_BYTE, true, 16, 12);
            GLES20.glDrawElements(GLES20.GL_TRIANGLES, indexCount, GLES20.GL_UNSIGNED_SHORT, 0);
        }
        GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, 0);
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0);
        GLES20.glDisableVertexAttribArray(mPos);
        GLES20.glDisableVertexAttribArray(mCol);
        GLES20.glDisable(GLES20.GL_DEPTH_TEST);
    }

    /** Prépare le dessin de rubans ; à terminer par endLines(). */
    void beginLines(float[] view, float[] proj) {
        Matrix.multiplyMM(mvp, 0, proj, 0, view, 0);
        GLES20.glUseProgram(line);
        GLES20.glUniformMatrix4fv(lMvp, 1, false, mvp, 0);
        GLES20.glUniform2f(lRange, -1, 1e6f);
        GLES20.glGetIntegerv(GLES20.GL_VIEWPORT, viewport, 0);
        GLES20.glDisable(GLES20.GL_DEPTH_TEST);
        GLES20.glEnable(GLES20.GL_BLEND);
        GLES20.glBlendFuncSeparate(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA, GLES20.GL_ONE, GLES20.GL_ONE_MINUS_SRC_ALPHA);
        GLES20.glEnableVertexAttribArray(lA);
        GLES20.glEnableVertexAttribArray(lB);
        GLES20.glEnableVertexAttribArray(lK);
    }

    void endLines() {
        GLES20.glDisableVertexAttribArray(lA);
        GLES20.glDisableVertexAttribArray(lB);
        GLES20.glDisableVertexAttribArray(lK);
        GLES20.glDisable(GLES20.GL_BLEND);
    }

    /** Lignes de crête : chaudes et pleines tout près, bleutées et plus légères au loin. */
    void drawLines(float width, boolean strong) {
        if (!loaded) {
            return;
        }
        for (int k = 1; k >= 0; k--) {
            float a = strong ? 1 : k == 0 ? 0.95f : 0.7f;
            GLES20.glUniform4f(lColor, 1f, 0.78f, 0.30f, a);
            GLES20.glUniform4f(lFar, 0.65f, 0.90f, 1f, a * 0.85f);
            width(width * (k == 0 ? 1.25f : 0.9f));
            ribbons(lines[k], k == 0 ? skyCount : crestCount);
        }
    }

    /** Épaisseur du trait clair (pixels) ; le liseré l'élargit. */
    private void width(float w) {
        GLES20.glUniform3f(lScreen, viewport[2] / 2f, viewport[3] / 2f, w);
    }

    /** Un seul trait entre deux points de la sphère. */
    void segment(float[] a, float[] b, float[] rgba, float width) {
        one.position(0);
        for (float[] k : Panorama.CORNERS) {
            one.put(a[0]).put(a[1]).put(a[2]).put(0).put(b[0]).put(b[1]).put(b[2]).put(k[0]).put(k[1]);
        }
        GLES20.glUniform4fv(lColor, 1, rgba, 0);
        width(width);
        one.position(0);
        GLES20.glVertexAttribPointer(lA, 4, GLES20.GL_FLOAT, false, 36, one);
        one.position(4);
        GLES20.glVertexAttribPointer(lB, 3, GLES20.GL_FLOAT, false, 36, one);
        one.position(7);
        GLES20.glVertexAttribPointer(lK, 2, GLES20.GL_FLOAT, false, 36, one);
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, 6);
    }

    /** Vision ronde des jumelles (tout le reste en noir) ; size : rayon, 1 = bord de l'image. */
    void drawMask(float size) {
        GLES20.glUseProgram(mask);
        GLES20.glUniform1f(kSize, size);
        GLES20.glEnable(GLES20.GL_BLEND);
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA);
        GLES20.glDisable(GLES20.GL_DEPTH_TEST);
        GLES20.glVertexAttribPointer(kPos, 2, GLES20.GL_FLOAT, false, 8, quad);
        GLES20.glEnableVertexAttribArray(kPos);
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
        GLES20.glDisableVertexAttribArray(kPos);
        GLES20.glDisable(GLES20.GL_BLEND);
    }
}
