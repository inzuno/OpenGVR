package org.opengvr.blaster;

import android.opengl.GLES20;
import android.opengl.Matrix;

import org.opengvr.core.gl.GlUtil;

import java.nio.FloatBuffer;

/**
 * Trou noir « amélioré » : lancer de rayons dans l'espace-temps de Schwarzschild (lumière
 * courbée : on voit le disque au-dessus et au-dessous de l'ombre), disque d'accrétion plus
 * brillant et plus bleu du côté qui vient vers nous (effet Doppler relativiste) et Voie lactée
 * déformée autour. Méthode inspirée de blackhole-simulation (steeltroops-ai, licence MIT) et
 * du principe de « Schwarzschild dans un espace plat » (x'' = -1,5 h² x / r⁵).
 *
 * Le calcul se fait une fois par image dans une texture (les deux yeux la partagent : à 14 m,
 * l'écart entre les yeux ne change presque rien), puis la texture est posée sur un carré
 * face au joueur. Unité du calcul : le rayon de Schwarzschild.
 */
public class BlackHole {
    private static final String TRACE_VS =
            "attribute vec2 aPos;\n" +
            "varying vec2 vUv;\n" +
            "void main() { vUv = aPos; gl_Position = vec4(aPos, 0.0, 1.0); }\n";
    private static final String TRACE_FS =
            "#ifdef GL_FRAGMENT_PRECISION_HIGH\n" +
            "precision highp float;\n" +
            "#else\n" +
            "precision mediump float;\n" +
            "#endif\n" +
            "uniform vec3 uCam;\n" +      // caméra, repère du trou noir
            "uniform float uS;\n" +       // demi-côté du carré (plan z = 0)
            "uniform float uRb;\n" +      // sphère englobante
            "uniform vec3 uN;\n" +        // normale du disque
            "uniform vec3 uE1;\n" +
            "uniform vec3 uE2;\n" +
            "uniform float uTime;\n" +
            "uniform float uSky;\n" +
            "uniform sampler2D uTex;\n" +
            "uniform mat3 uSkyRot;\n" +   // rotation de la scène (gâchette), inverse : vers le repère des étoiles
            "varying vec2 vUv;\n" +
            "const float RIN = 3.0;\n" +
            "const float ROUT = 13.0;\n" +
            "float hash(vec2 p) { return fract(sin(dot(p, vec2(127.1, 311.7))) * 43758.5453); }\n" +
            "float vnoise(vec2 p) {\n" +
            "  vec2 i = floor(p); vec2 f = fract(p); f = f * f * (3.0 - 2.0 * f);\n" +
            "  return mix(mix(hash(i), hash(i + vec2(1.0, 0.0)), f.x),\n" +
            "             mix(hash(i + vec2(0.0, 1.0)), hash(i + vec2(1.0, 1.0)), f.x), f.y);\n" +
            "}\n" +
            // Stries : bruit en (rayon, angle) avec un angle périodique (cos/sin)
            "float streaks(float rr, float ph) {\n" +
            "  vec2 q = vec2(cos(ph), sin(ph)) * 2.2;\n" +
            "  float n = vnoise(vec2(rr * 5.0, 0.0) + q * 1.3) * 0.55\n" +
            "          + vnoise(vec2(rr * 11.0, 7.0) + q * 2.7) * 0.3\n" +
            "          + vnoise(vec2(rr * 23.0, 3.0) + q * 5.0) * 0.15;\n" +
            "  return n;\n" +
            "}\n" +
            "vec3 sky(vec3 n) {\n" +
            "  vec3 e = vec3(n.x, -n.z, n.y);\n" +
            "  float gx = dot(vec3(-0.0548756, -0.8734371, -0.4838350), e);\n" +
            "  float gy = dot(vec3(0.4941094, -0.4448296, 0.7469822), e);\n" +
            "  float gz = dot(vec3(-0.8676661, -0.1980764, 0.4559838), e);\n" +
            "  float u = fract(0.5 - atan(gy, gx) / 6.2831853);\n" +
            "  float v = 0.5 + asin(clamp(gz, -1.0, 1.0)) / 3.1415927;\n" +
            "  return texture2D(uTex, vec2(u, v)).rgb;\n" +
            "}\n" +
            "void main() {\n" +
            "  vec3 v0 = normalize(vec3(vUv * uS, 0.0) - uCam);\n" +
            "  float b = dot(uCam, v0);\n" +
            "  float c = dot(uCam, uCam) - uRb * uRb;\n" +
            "  float disc = b * b - c;\n" +
            "  if (disc < 0.0) { gl_FragColor = vec4(0.0); return; }\n" +
            "  vec3 x = uCam + v0 * (-b - sqrt(disc));\n" +
            "  vec3 v = v0;\n" +
            "  vec3 hv = cross(x, v);\n" +
            "  float h2 = dot(hv, hv);\n" +
            "  vec3 col = vec3(0.0);\n" +
            "  float A = 0.0;\n" +
            "  bool hole = false;\n" +
            "  float img = 1.0;\n" +   // images secondaires (lumière qui a fait le tour) atténuées
            "  for (int i = 0; i < 190; i++) {\n" +
            "    float r2 = dot(x, x);\n" +
            "    float r = sqrt(r2);\n" +
            "    float dt = clamp(0.09 * r, 0.04, 0.5);\n" +
            "    v += -1.5 * h2 * x / (r2 * r2 * r) * dt;\n" +
            "    vec3 xn = x + v * dt;\n" +
            "    float s0 = dot(x, uN), s1 = dot(xn, uN);\n" +
            "    if (s0 * s1 < 0.0) {\n" +
            "      vec3 p = mix(x, xn, s0 / (s0 - s1));\n" +
            "      float rr = length(p);\n" +
            "      if (rr > RIN && rr < ROUT) {\n" +
            "        float ph = atan(dot(p, uE2), dot(p, uE1));\n" +
            "        float om = 0.9 * pow(RIN / rr, 1.5);\n" +
            // Deux couches décalées en fondu : le cisaillement du disque ne s'accumule jamais trop
            "        float ta = mod(uTime, 16.0), tb = mod(uTime + 8.0, 16.0);\n" +
            "        float wa = 1.0 - abs(ta - 8.0) / 8.0;\n" +
            "        float st = mix(streaks(rr, ph - om * tb + 1.7), streaks(rr, ph - om * ta), wa);\n" +
            "        float edge = smoothstep(RIN, RIN + 0.35, rr) * (1.0 - smoothstep(ROUT - 3.0, ROUT, rr));\n" +
            "        float prof = pow(RIN / rr, 1.6) * edge;\n" +
            "        vec3 vel = sqrt(0.5 / rr) * normalize(cross(uN, p));\n" +
            "        float beta = length(vel);\n" +
            "        float cosT = dot(vel / beta, -normalize(v));\n" +
            "        float g = sqrt(1.0 - beta * beta) / (1.0 - beta * cosT) * sqrt(1.0 - 1.0 / rr);\n" +
            "        float I = prof * g * g * g * (0.35 + 1.3 * st * st) * 2.6;\n" +
            "        float tc = clamp(prof * g * 1.2, 0.0, 1.0);\n" +
            "        vec3 dc = mix(vec3(0.85, 0.25, 0.04), vec3(1.0, 0.78, 0.45), tc);\n" +
            "        dc = mix(dc, vec3(0.8, 0.88, 1.0), clamp((g - 1.0) * 1.4, 0.0, 0.75));\n" +
            "        float a = clamp(0.55 + I, 0.0, 0.97) * (0.75 + 0.25 * st) * edge;\n" +
            "        col += (1.0 - A) * dc * min(I, 2.0) * 0.75 * img;\n" +
            "        A += (1.0 - A) * min(1.0, a * 1.4) * img;\n" +
            "        img = 0.12;\n" +
            "      }\n" +
            "    }\n" +
            "    float hh = dot(xn, uN), rn = length(xn);\n" +
            "    float th = 0.05 * rn + 0.12;\n" +
            "    if (rn > RIN && rn < ROUT && abs(hh) < 3.0 * th) {\n" +
            "      float dens = exp(-(hh * hh) / (th * th)) * pow(RIN / rn, 1.2) * (1.0 - smoothstep(ROUT - 4.0, ROUT, rn)) * dt * 0.35 * img;\n" +
            "      col += (1.0 - A) * vec3(1.0, 0.55, 0.18) * dens * 1.2;\n" +
            "      A += (1.0 - A) * min(dens, 1.0);\n" +
            "    }\n" +
            "    x = xn;\n" +
            "    if (r < 1.0) { hole = true; break; }\n" +
            "    if (A > 0.985) { break; }\n" +
            "    if (r > uRb + 0.2 && dot(x, v) > 0.0) { break; }\n" +
            "  }\n" +
            "  if (hole) {\n" +
            "    A = 1.0;\n" +
            "  } else {\n" +
            "    vec3 nv = normalize(v);\n" +
            "    float w = smoothstep(0.0003, 0.012, 1.0 - dot(nv, v0)) * uSky;\n" +
            "    col += (1.0 - A) * sky(uSkyRot * nv) * 0.75 * w;\n" +
            "    A += (1.0 - A) * w;\n" +
            "  }\n" +
            "  gl_FragColor = vec4(min(col, vec3(1.0)), A);\n" +
            "}\n";

    private static final String SHOW_VS =
            "uniform mat4 uMvp;\n" +
            "attribute vec2 aPos;\n" +
            "varying vec2 vUv;\n" +
            "void main() { vUv = aPos * 0.5 + 0.5; gl_Position = uMvp * vec4(aPos, 0.0, 1.0); }\n";
    private static final String SHOW_FS =
            "precision mediump float;\n" +
            "uniform sampler2D uTex;\n" +
            "varying vec2 vUv;\n" +
            "void main() { gl_FragColor = texture2D(uTex, vUv); }\n";

    /** Côté de la texture de calcul (pixels). */
    public static final int SIZE = 768;
    /** Disque : bord extérieur, sphère englobante (rayons de Schwarzschild). */
    private static final float R_BOUND = 13.2f;

    private int trace, tPos, tCam, tS, tRb, tN, tE1, tE2, tTime, tSky, tTex, tSkyRot;
    private final float[] skyRot = new float[9];
    private int show, sPos, sMvp, sTex;
    private int fbo, tex;
    private final FloatBuffer quad = GlUtil.floats(new float[]{-1, -1, 1, -1, -1, 1, 1, 1});
    private final float[] mvp = new float[16], model = new float[16];
    private final int[] savedFbo = new int[1], savedViewport = new int[4];
    private float halfWorld;

    /** À appeler à chaque nouveau contexte GL. */
    public void init() {
        trace = GlUtil.program(TRACE_VS, TRACE_FS);
        tPos = GLES20.glGetAttribLocation(trace, "aPos");
        tCam = GLES20.glGetUniformLocation(trace, "uCam");
        tS = GLES20.glGetUniformLocation(trace, "uS");
        tRb = GLES20.glGetUniformLocation(trace, "uRb");
        tN = GLES20.glGetUniformLocation(trace, "uN");
        tE1 = GLES20.glGetUniformLocation(trace, "uE1");
        tE2 = GLES20.glGetUniformLocation(trace, "uE2");
        tTime = GLES20.glGetUniformLocation(trace, "uTime");
        tSky = GLES20.glGetUniformLocation(trace, "uSky");
        tTex = GLES20.glGetUniformLocation(trace, "uTex");
        tSkyRot = GLES20.glGetUniformLocation(trace, "uSkyRot");
        show = GlUtil.program(SHOW_VS, SHOW_FS);
        sPos = GLES20.glGetAttribLocation(show, "aPos");
        sMvp = GLES20.glGetUniformLocation(show, "uMvp");
        sTex = GLES20.glGetUniformLocation(show, "uTex");
        int[] ids = new int[1];
        GLES20.glGenTextures(1, ids, 0);
        tex = ids[0];
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, tex);
        GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, SIZE, SIZE, 0, GLES20.GL_RGBA,
                GLES20.GL_UNSIGNED_BYTE, null);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);
        GLES20.glGenFramebuffers(1, ids, 0);
        fbo = ids[0];
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fbo);
        GLES20.glFramebufferTexture2D(GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0, GLES20.GL_TEXTURE_2D, tex, 0);
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0);
    }

    /**
     * Calcule l'image (une fois par image affichée). rs : rayon de Schwarzschild (m),
     * dist : distance du joueur (m), tilt : inclinaison du disque (degrés, 0 = par la tranche).
     */
    public void render(float rs, float dist, float tiltDeg, float time, int skyTex, float[] g) {
        GLES20.glGetIntegerv(GLES20.GL_FRAMEBUFFER_BINDING, savedFbo, 0);
        GLES20.glGetIntegerv(GLES20.GL_VIEWPORT, savedViewport, 0);
        boolean depth = GLES20.glIsEnabled(GLES20.GL_DEPTH_TEST);
        boolean blend = GLES20.glIsEnabled(GLES20.GL_BLEND);
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fbo);
        GLES20.glViewport(0, 0, SIZE, SIZE);
        GLES20.glDisable(GLES20.GL_DEPTH_TEST);
        GLES20.glDisable(GLES20.GL_BLEND);
        float d = dist / rs;
        float rb = Math.min(R_BOUND, d * 0.9f);
        float s = rb * d / (float) Math.sqrt(d * d - rb * rb) * 1.02f;
        halfWorld = s * rs;
        double t = Math.toRadians(tiltDeg);
        GLES20.glUseProgram(trace);
        GLES20.glUniform3f(tCam, 0, 0, d);
        GLES20.glUniform1f(tS, s);
        GLES20.glUniform1f(tRb, rb);
        // Disque : plan horizontal incliné vers le joueur (rotation autour de x), puis rotation de la scène
        float c = (float) Math.cos(t), sn = (float) Math.sin(t);
        uniformRotated(tN, g, 0, c, sn);
        uniformRotated(tE1, g, 1, 0, 0);
        uniformRotated(tE2, g, 0, -sn, c);
        // Transposée de la partie 3x3 (matrices en colonnes)
        skyRot[0] = g[0]; skyRot[1] = g[4]; skyRot[2] = g[8];
        skyRot[3] = g[1]; skyRot[4] = g[5]; skyRot[5] = g[9];
        skyRot[6] = g[2]; skyRot[7] = g[6]; skyRot[8] = g[10];
        GLES20.glUniformMatrix3fv(tSkyRot, 1, false, skyRot, 0);
        GLES20.glUniform1f(tTime, time);
        GLES20.glUniform1f(tSky, skyTex != 0 ? 1f : 0f);
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, skyTex);
        GLES20.glUniform1i(tTex, 0);
        drawQuad(tPos);
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, savedFbo[0]);
        GLES20.glViewport(savedViewport[0], savedViewport[1], savedViewport[2], savedViewport[3]);
        if (depth) {
            GLES20.glEnable(GLES20.GL_DEPTH_TEST);
        }
        if (blend) {
            GLES20.glEnable(GLES20.GL_BLEND);
        }
    }

    /** Pose l'image calculée sur un carré face au joueur, centré en (x, y, z). */
    public void draw(float[] view, float[] proj, float x, float y, float z) {
        Matrix.setIdentityM(model, 0);
        Matrix.translateM(model, 0, x, y, z);
        Matrix.scaleM(model, 0, halfWorld, halfWorld, 1);
        Matrix.multiplyMM(mvp, 0, view, 0, model, 0);
        Matrix.multiplyMM(mvp, 0, proj, 0, mvp, 0);
        boolean depth = GLES20.glIsEnabled(GLES20.GL_DEPTH_TEST);
        GLES20.glDisable(GLES20.GL_DEPTH_TEST);
        GLES20.glEnable(GLES20.GL_BLEND);
        GLES20.glBlendFunc(GLES20.GL_ONE, GLES20.GL_ONE_MINUS_SRC_ALPHA);
        GLES20.glUseProgram(show);
        GLES20.glUniformMatrix4fv(sMvp, 1, false, mvp, 0);
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, tex);
        GLES20.glUniform1i(sTex, 0);
        drawQuad(sPos);
        GLES20.glDisable(GLES20.GL_BLEND);
        if (depth) {
            GLES20.glEnable(GLES20.GL_DEPTH_TEST);
        }
    }

    private static void uniformRotated(int loc, float[] g, float x, float y, float z) {
        GLES20.glUniform3f(loc, g[0] * x + g[4] * y + g[8] * z, g[1] * x + g[5] * y + g[9] * z,
                g[2] * x + g[6] * y + g[10] * z);
    }

    private void drawQuad(int attr) {
        quad.position(0);
        GLES20.glVertexAttribPointer(attr, 2, GLES20.GL_FLOAT, false, 0, quad);
        GLES20.glEnableVertexAttribArray(attr);
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
        GLES20.glDisableVertexAttribArray(attr);
    }
}
