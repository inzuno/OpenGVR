package org.opengvr.core.gl;

import android.opengl.GLES11Ext;
import android.opengl.GLES20;
import android.opengl.Matrix;

import java.nio.FloatBuffer;
import java.nio.ShortBuffer;

/**
 * Écran virtuel texturé, plat ou incurvé (portion de cylindre centrée sur l'utilisateur).
 * La texture peut être externe (vidéo d'un décodeur via SurfaceTexture) ou 2D classique.
 */
public class TexturedQuad {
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
    private static final String FS_OES =
            "#extension GL_OES_EGL_image_external : require\n" +
            "precision mediump float;\n" +
            "uniform samplerExternalOES uTex;\n" +
            "uniform float uAlpha;\n" +
            "varying vec2 vUv;\n" +
            "void main() { gl_FragColor = vec4(texture2D(uTex, vUv).rgb, uAlpha); }\n";
    private static final String FS_2D =
            "precision mediump float;\n" +
            "uniform sampler2D uTex;\n" +
            "uniform float uAlpha;\n" +
            "varying vec2 vUv;\n" +
            "void main() { vec4 c = texture2D(uTex, vUv); gl_FragColor = vec4(c.rgb, c.a * uAlpha); }\n";

    private final boolean external;
    private int program, aPos, aUv, uMvp, uTexM, uTex, uAlpha;
    private FloatBuffer vb;
    private ShortBuffer ib;
    private int indexCount;

    // Géométrie courante
    private float width, height, distance, centerY;
    private boolean curved;
    private final float[] mvp = new float[16];
    public final float[] texMatrix = new float[16];
    public int texture;
    public float alpha = 1f;
    private final float[] crop = {1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1};
    private final float[] finalTex = new float[16];

    /**
     * Ne montre qu'une partie de l'image (u0, v0, largeur, hauteur ; v = 0 en haut),
     * par exemple la moitié d'une vidéo 3D destinée à un œil.
     */
    /** Rotation supplémentaire de l'image, en quarts de tour (0 à 3), autour de son centre. */
    public void setQuarterTurns(int turns) {
        Matrix.setIdentityM(rot, 0);
        Matrix.translateM(rot, 0, 0.5f, 0.5f, 0);
        Matrix.rotateM(rot, 0, 90f * (turns & 3), 0, 0, 1);
        Matrix.translateM(rot, 0, -0.5f, -0.5f, 0);
    }

    private final float[] rot = {1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1};
    private final float[] tmpTex = new float[16];

    public void setCrop(float[] rect) {
        crop[0] = rect[2];
        crop[5] = rect[3];
        crop[12] = rect[0];
        crop[13] = rect[1];
    }

    public TexturedQuad(boolean external) {
        this.external = external;
        Matrix.setIdentityM(texMatrix, 0);
    }

    public void init() {
        program = GlUtil.program(VS, external ? FS_OES : FS_2D);
        aPos = GLES20.glGetAttribLocation(program, "aPos");
        aUv = GLES20.glGetAttribLocation(program, "aUv");
        uMvp = GLES20.glGetUniformLocation(program, "uMvp");
        uTexM = GLES20.glGetUniformLocation(program, "uTexM");
        uTex = GLES20.glGetUniformLocation(program, "uTex");
        uAlpha = GLES20.glGetUniformLocation(program, "uAlpha");
    }

    private final float[] flipY = {1, 0, 0, 0, 0, -1, 0, 0, 0, 0, 1, 0, 0, 1, 0, 1};

    /**
     * Applique la matrice fournie par SurfaceTexture.getTransformMatrix(). Le maillage utilise
     * v = 0 en haut de l'image, alors que SurfaceTexture attend v = 0 en bas : on retourne en Y.
     */
    public void setSurfaceTextureTransform(float[] st) {
        Matrix.multiplyMM(texMatrix, 0, st, 0, flipY, 0);
    }

    /** Crée une texture externe pour recevoir les images d'une SurfaceTexture. */
    public static int createExternalTexture() {
        int[] t = new int[1];
        GLES20.glGenTextures(1, t, 0);
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, t[0]);
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);
        return t[0];
    }

    /**
     * Place l'écran devant l'utilisateur.
     * @param width    largeur (m) ; pour un écran incurvé, longueur de l'arc
     * @param height   hauteur (m)
     * @param distance distance (m)
     * @param centerY  hauteur du centre par rapport aux yeux (m)
     */
    public void setGeometry(float width, float height, float distance, float centerY, boolean curved) {
        if (vb != null && width == this.width && height == this.height && distance == this.distance
                && centerY == this.centerY && curved == this.curved) {
            return;
        }
        this.width = width;
        this.height = height;
        this.distance = distance;
        this.centerY = centerY;
        this.curved = curved;

        int cols = curved ? 32 : 1;
        float[] v = new float[(cols + 1) * 2 * 5];
        int o = 0;
        float arc = width / distance;
        for (int i = 0; i <= cols; i++) {
            float u = (float) i / cols;
            float x, z;
            if (curved) {
                float a = (u - 0.5f) * arc;
                x = (float) Math.sin(a) * distance;
                z = -(float) Math.cos(a) * distance;
            } else {
                x = (u - 0.5f) * width;
                z = -distance;
            }
            // bas puis haut ; v = 0 en haut de l'image
            v[o++] = x; v[o++] = centerY - height / 2; v[o++] = z; v[o++] = u; v[o++] = 1;
            v[o++] = x; v[o++] = centerY + height / 2; v[o++] = z; v[o++] = u; v[o++] = 0;
        }
        short[] idx = new short[cols * 6];
        int k = 0;
        for (int i = 0; i < cols; i++) {
            short a = (short) (i * 2), b = (short) (i * 2 + 1), c = (short) (i * 2 + 2), d = (short) (i * 2 + 3);
            idx[k++] = a; idx[k++] = c; idx[k++] = b;
            idx[k++] = b; idx[k++] = c; idx[k++] = d;
        }
        indexCount = k;
        vb = GlUtil.floats(v);
        ib = GlUtil.shorts(idx);
    }

    public void draw(float[] view, float[] proj) {
        if (vb == null) {
            return;
        }
        Matrix.multiplyMM(mvp, 0, proj, 0, view, 0);
        GLES20.glUseProgram(program);
        GLES20.glUniformMatrix4fv(uMvp, 1, false, mvp, 0);
        Matrix.multiplyMM(tmpTex, 0, texMatrix, 0, crop, 0);
        Matrix.multiplyMM(finalTex, 0, tmpTex, 0, rot, 0);
        GLES20.glUniformMatrix4fv(uTexM, 1, false, finalTex, 0);
        GLES20.glUniform1f(uAlpha, alpha);
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
        GLES20.glBindTexture(external ? GLES11Ext.GL_TEXTURE_EXTERNAL_OES : GLES20.GL_TEXTURE_2D, texture);
        GLES20.glUniform1i(uTex, 0);
        vb.position(0);
        GLES20.glVertexAttribPointer(aPos, 3, GLES20.GL_FLOAT, false, 20, vb);
        GLES20.glEnableVertexAttribArray(aPos);
        vb.position(3);
        GLES20.glVertexAttribPointer(aUv, 2, GLES20.GL_FLOAT, false, 20, vb);
        GLES20.glEnableVertexAttribArray(aUv);
        if (alpha < 1f) {
            GLES20.glEnable(GLES20.GL_BLEND);
            GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA);
        }
        GLES20.glDrawElements(GLES20.GL_TRIANGLES, indexCount, GLES20.GL_UNSIGNED_SHORT, ib);
        GLES20.glDisable(GLES20.GL_BLEND);
        GLES20.glDisableVertexAttribArray(aPos);
        GLES20.glDisableVertexAttribArray(aUv);
    }

    /**
     * Intersection d'un rayon avec l'écran.
     * @return true si touché ; uv reçoit les coordonnées (0..1, v = 0 en haut), hit le point 3D.
     */
    public boolean intersect(float[] origin, float[] dir, float[] uv, float[] hit) {
        float t;
        float u;
        if (curved) {
            // Cylindre vertical de rayon distance centré sur l'origine
            float a = dir[0] * dir[0] + dir[2] * dir[2];
            float b = 2 * (origin[0] * dir[0] + origin[2] * dir[2]);
            float c = origin[0] * origin[0] + origin[2] * origin[2] - distance * distance;
            float disc = b * b - 4 * a * c;
            if (a < 1e-9f || disc < 0) {
                return false;
            }
            t = (-b + (float) Math.sqrt(disc)) / (2 * a);
            if (t <= 0) {
                return false;
            }
            float hx = origin[0] + dir[0] * t, hz = origin[2] + dir[2] * t;
            float ang = (float) Math.atan2(hx, -hz);
            u = ang / (width / distance) + 0.5f;
        } else {
            if (Math.abs(dir[2]) < 1e-6f) {
                return false;
            }
            t = (-distance - origin[2]) / dir[2];
            if (t <= 0) {
                return false;
            }
            u = (origin[0] + dir[0] * t) / width + 0.5f;
        }
        float y = origin[1] + dir[1] * t;
        float vv = 0.5f - (y - centerY) / height;
        hit[0] = origin[0] + dir[0] * t;
        hit[1] = y;
        hit[2] = origin[2] + dir[2] * t;
        uv[0] = u;
        uv[1] = vv;
        return u >= 0 && u <= 1 && vv >= 0 && vv <= 1;
    }
}
