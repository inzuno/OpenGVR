package org.opengvr.star;

import android.opengl.GLES20;
import android.opengl.Matrix;

import org.opengvr.core.gl.GlUtil;

import java.nio.FloatBuffer;
import java.nio.ShortBuffer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Rendu du jeu, sans aucun fichier d'image : sphères et anneaux éclairés (drones, boss,
 * planète), étoiles et lueurs (points additifs), et lueur rouge sur le bord du champ de vision.
 * Toutes les méthodes s'appellent sur le thread GL.
 */
public class Gfx {
    // --- Maillages éclairés ---
    private static final String MESH_VS =
            "uniform mat4 uMvp;\n" +
            "uniform mat4 uModel;\n" +
            "attribute vec3 aPos;\n" +
            "attribute vec3 aNor;\n" +
            "varying vec3 vN;\n" +
            "varying vec3 vP;\n" +
            "void main() {\n" +
            "  vN = (uModel * vec4(aNor, 0.0)).xyz;\n" +
            "  vP = aPos;\n" +
            "  gl_Position = uMvp * vec4(aPos, 1.0);\n" +
            "}\n";
    private static final String MESH_FS =
            "#ifdef GL_FRAGMENT_PRECISION_HIGH\n" +
            "precision highp float;\n" +
            "#else\n" +
            "precision mediump float;\n" +
            "#endif\n" +
            "uniform sampler2D uTex;\n" +
            "uniform float uTexMode;\n" +   // 0 : couleur, 1 : carte de planète, 2 : anneaux
            "uniform vec3 uColor;\n" +
            "uniform vec3 uColor2;\n" +
            "uniform vec3 uEmit;\n" +
            "uniform vec3 uLight;\n" +
            "uniform float uAlpha;\n" +
            "uniform float uAmbient;\n" +
            "uniform float uTerm;\n" +
            "uniform float uBands;\n" +
            "varying vec3 vN;\n" +
            "varying vec3 vP;\n" +
            "void main() {\n" +
            "  vec3 base = uColor;\n" +
            "  if (uBands > 0.0) {\n" +
            "    float n = sin(vP.y * uBands + sin(vP.x * 5.0 + vP.z * 3.0) * 1.3) * 0.5 + 0.5;\n" +
            "    float m = sin(vP.x * 11.0 + vP.y * 7.0) * sin(vP.z * 9.0) * 0.5 + 0.5;\n" +
            "    base = mix(uColor, uColor2, n * 0.8 + m * 0.2);\n" +
            "  }\n" +
            "  float alpha = uAlpha;\n" +
            "  float d = max(dot(normalize(vN), uLight), 0.0);\n" +
            // Terminateur net (Lune) : face éclairée presque uniforme, bascule franche vers l'ombre
            "  if (uTerm > 0.0) {\n" +
            "    float c = dot(normalize(vN), uLight);\n" +
            "    d = smoothstep(-uTerm * 0.25, uTerm, c) * (0.82 + 0.18 * max(c, 0.0));\n" +
            "  }\n" +
            "  if (uTexMode > 6.5) {\n" +   // 7 : sol (moitié basse de la sphère, plus sombre vers le bas)
            "    if (vP.y > 0.0) discard;\n" +
            "    gl_FragColor = vec4(uColor * (0.55 + 0.45 * (1.0 + vP.y)), 1.0);\n" +
            "    return;\n" +
            "  }\n" +
            "  if (uTexMode > 5.5) {\n" +   // 6 : halo d'atmosphère (anneau face au joueur, dégradé)
            "    float u = (length(vP.xz) - 1.24) / (2.27 - 1.24);\n" +
            "    float k = exp(-u * 7.0);\n" +
            "    gl_FragColor = vec4(uColor, k * uAlpha);\n" +
            "    return;\n" +
            "  }\n" +
            "  if (uTexMode > 4.5) {\n" +   // 5 : nuages (blancs, opacité = luminance de la carte)
            "    vec3 n = normalize(vP);\n" +
            "    float u = atan(-n.z, n.x) / 6.2831853 + 0.5;\n" +
            "    float v = acos(clamp(n.y, -1.0, 1.0)) / 3.1415927;\n" +
            "    float c = texture2D(uTex, vec2(u, v)).r;\n" +
            "    gl_FragColor = vec4(uColor * (0.12 + 0.88 * d), c * uAlpha);\n" +
            "    return;\n" +
            "  }\n" +
            "  if (uTexMode > 3.5) {\n" +
            "    vec3 n = normalize(vP);\n" +
            "    float u = atan(-n.z, n.x) / 6.2831853 + 0.5;\n" +
            "    float v = acos(clamp(n.y, -1.0, 1.0)) / 3.1415927;\n" +
            "    gl_FragColor = vec4(texture2D(uTex, vec2(u, v)).rgb * uColor + uEmit, 1.0);\n" +
            "    return;\n" +
            "  }\n" +
            "  if (uTexMode > 2.5) {\n" +
            "    vec3 n = normalize(vP);\n" +
            "    vec3 e = vec3(n.x, -n.z, n.y);\n" +
            "    float gx = dot(vec3(-0.0548756, -0.8734371, -0.4838350), e);\n" +
            "    float gy = dot(vec3(0.4941094, -0.4448296, 0.7469822), e);\n" +
            "    float gz = dot(vec3(-0.8676661, -0.1980764, 0.4559838), e);\n" +
            "    float u = fract(0.5 - atan(gy, gx) / 6.2831853);\n" +
            "    float v = 0.5 + asin(clamp(gz, -1.0, 1.0)) / 3.1415927;\n" +
            "    gl_FragColor = vec4(texture2D(uTex, vec2(u, v)).rgb * uColor, 1.0);\n" +
            "    return;\n" +
            "  }\n" +
            "  if (uTexMode > 1.5) {\n" +
            "    float u = (length(vP.xz) - 1.24) / (2.27 - 1.24);\n" +
            "    vec4 t = texture2D(uTex, vec2(clamp(u, 0.0, 1.0), 0.5));\n" +
            "    base = t.rgb * uColor;\n" +
            "    alpha *= t.a;\n" +
            "    d = abs(dot(normalize(vN), uLight));\n" +
            "  } else if (uTexMode > 0.5) {\n" +
            "    vec3 n = normalize(vP);\n" +
            "    float u = atan(-n.z, n.x) / 6.2831853 + 0.5;\n" +
            "    float v = acos(clamp(n.y, -1.0, 1.0)) / 3.1415927;\n" +
            "    base = texture2D(uTex, vec2(u, v)).rgb * uColor;\n" +
            "  }\n" +
            "  gl_FragColor = vec4(base * (uAmbient + (1.0 - uAmbient) * d) + uEmit, alpha);\n" +
            "}\n";

    // --- Points (étoiles, tirs, explosions) ---
    private static final String PT_VS =
            "uniform mat4 uMvp;\n" +
            "uniform float uScale;\n" +
            "attribute vec3 aPos;\n" +
            "attribute vec4 aCol;\n" +
            "attribute float aSize;\n" +
            "varying vec4 vCol;\n" +
            "void main() {\n" +
            "  vec4 p = uMvp * vec4(aPos, 1.0);\n" +
            "  gl_Position = p;\n" +
            "  gl_PointSize = aSize > 0.0 ? clamp(aSize * uScale / max(p.w, 0.1), 1.0, 160.0) : -aSize;\n" +
            "  vCol = aCol;\n" +
            "}\n";
    private static final String PT_FS =
            "precision mediump float;\n" +
            "uniform float uBright;\n" +
            "varying vec4 vCol;\n" +
            "void main() {\n" +
            "  float d = length(gl_PointCoord - vec2(0.5)) * 2.0;\n" +
            "  float a = clamp(1.0 - d, 0.0, 1.0);\n" +
            "  gl_FragColor = vec4(vCol.rgb * vCol.a * a * a * 1.6 * uBright, 1.0);\n" +
            "}\n";

    // --- Lignes de couleur unie (constellations, traînées du voyage) ---
    private static final String LINE_VS =
            "uniform mat4 uMvp;\n" +
            "attribute vec3 aPos;\n" +
            "void main() { gl_Position = uMvp * vec4(aPos, 1.0); }\n";
    private static final String LINE_FS =
            "precision mediump float;\n" +
            "uniform vec4 uColor;\n" +
            "void main() { gl_FragColor = vec4(uColor.rgb * uColor.a, 1.0); }\n";

    // --- Lueur rouge sur le bord de la vue (dans la direction des menaces) ---
    private static final String EDGE_VS =
            "attribute vec2 aPos;\n" +
            "varying vec2 vP;\n" +
            "void main() { vP = aPos; gl_Position = vec4(aPos, 0.0, 1.0); }\n";
    private static final String EDGE_FS =
            "precision mediump float;\n" +
            "uniform vec3 uDir[4];\n" +   // xy = direction à l'écran, z = intensité
            "uniform vec3 uFlash;\n" +    // couleur du flash sur le bord (dégât)
            "uniform vec3 uBlind;\n" +    // voile plein écran (éblouissement, éclair)
            "varying vec2 vP;\n" +
            "void main() {\n" +
            "  float r = length(vP);\n" +
            "  float edge = smoothstep(0.35, 0.85, r);\n" +
            "  vec2 n = r > 0.001 ? vP / r : vec2(0.0);\n" +
            "  float a = 0.0;\n" +
            "  for (int i = 0; i < 4; i++) {\n" +
            "    float t = max(dot(n, uDir[i].xy), 0.0);\n" +
            "    a += edge * pow(t, 4.0) * uDir[i].z;\n" +
            "  }\n" +
            "  vec3 c = vec3(1.0, 0.1, 0.05) * min(a, 0.9) + uFlash * edge + uBlind;\n" +
            "  gl_FragColor = vec4(c, 1.0);\n" +
            "}\n";

    public static class Mesh {
        final FloatBuffer data;
        final ShortBuffer idx;
        final int count;

        Mesh(float[] v, short[] i) {
            data = GlUtil.floats(v);
            idx = GlUtil.shorts(i);
            count = i.length;
        }
    }

    /** Lumière ambiante des objets éclairés (0,22 par défaut ; presque nulle pour voir les phases). */
    public float ambient = 0.22f;
    private int mAmbient, mTerm;
    /** Largeur du terminateur (0 = éclairage mat ordinaire ; petite valeur = limite jour/nuit nette). */
    public float terminator;
    private int mesh, mPos, mNor, mMvp, mModel, mColor, mColor2, mEmit, mLight, mAlpha, mBands, mTex, mTexMode;
    private int nextTex, nextTexMode;
    private int pts, pPos, pCol, pSize, pMvp, pScale, pBright;
    /** Éclat des points (étoiles, lueurs) : 1 = normal ; baissé en plein jour. */
    public float pointBrightness = 1f;
    private int edge, ePos, eDir, eFlash, eBlind;
    private int line, lPos, lMvp, lColor;
    private FloatBuffer constellations;
    private float[] constellationPts = new float[0];
    private int constellationVerts;
    /** Constellations : premier segment, nombre de segments, nom (français). */
    private int[] constStart = new int[0], constCount = new int[0];
    public String[] constNames = new String[0];
    public int milkyWay;
    public Mesh sphere, smallSphere, ring, thinRing, planet, cube, annulus;
    private FloatBuffer stars;
    private int starCount;
    private float[] starMag = new float[0], starData;
    private float starScaleUsed;
    /** Magnitude de l'étoile la plus faible dessinée (6 = à l'œil nu sous un bon ciel ; le catalogue va à 8). */
    public float starLimit = 6;
    /** Grosseur des étoiles : 1 pour une image de casque, plus sur un écran de téléphone très fin. */
    public float starScale = 1;
    private final FloatBuffer quad = GlUtil.floats(new float[]{-1, -1, 1, -1, -1, 1, 1, 1});
    private final float[] mvp = new float[16];
    private final float[] tmp = new float[16], tmp2 = new float[16];
    /** Rotation appliquée à chaque objet autour de son centre (scène « prise » à la gâchette), ou null. */
    private float[] preRot;

    public void setPreRotation(float[] m) {
        preRot = m;
    }
    /** Pixels par mètre à 1 m : taille des points selon la distance. */
    public float pointScale = 900f;
    private final float[] light = {0.45f, 0.55f, 0.7f};

    /** Direction de la lumière (vers le Soleil), normalisée. */
    public void setLight(float x, float y, float z) {
        float l = (float) Math.sqrt(x * x + y * y + z * z);
        if (l > 1e-6f) {
            light[0] = x / l;
            light[1] = y / l;
            light[2] = z / l;
        }
    }

    // Lot de points additifs (tirs, explosions), rempli puis dessiné à chaque œil
    private final List<float[]> batch = new ArrayList<>();
    private FloatBuffer batchBuf = GlUtil.floats(new float[8 * 512]);

    public void init() {
        mesh = GlUtil.program(MESH_VS, MESH_FS);
        mPos = GLES20.glGetAttribLocation(mesh, "aPos");
        mNor = GLES20.glGetAttribLocation(mesh, "aNor");
        mMvp = GLES20.glGetUniformLocation(mesh, "uMvp");
        mModel = GLES20.glGetUniformLocation(mesh, "uModel");
        mColor = GLES20.glGetUniformLocation(mesh, "uColor");
        mColor2 = GLES20.glGetUniformLocation(mesh, "uColor2");
        mEmit = GLES20.glGetUniformLocation(mesh, "uEmit");
        mLight = GLES20.glGetUniformLocation(mesh, "uLight");
        mAlpha = GLES20.glGetUniformLocation(mesh, "uAlpha");
        mAmbient = GLES20.glGetUniformLocation(mesh, "uAmbient");
        mTerm = GLES20.glGetUniformLocation(mesh, "uTerm");
        mBands = GLES20.glGetUniformLocation(mesh, "uBands");
        mTex = GLES20.glGetUniformLocation(mesh, "uTex");
        mTexMode = GLES20.glGetUniformLocation(mesh, "uTexMode");

        pts = GlUtil.program(PT_VS, PT_FS);
        pPos = GLES20.glGetAttribLocation(pts, "aPos");
        pCol = GLES20.glGetAttribLocation(pts, "aCol");
        pSize = GLES20.glGetAttribLocation(pts, "aSize");
        pMvp = GLES20.glGetUniformLocation(pts, "uMvp");
        pScale = GLES20.glGetUniformLocation(pts, "uScale");
        pBright = GLES20.glGetUniformLocation(pts, "uBright");

        line = GlUtil.program(LINE_VS, LINE_FS);
        lPos = GLES20.glGetAttribLocation(line, "aPos");
        lMvp = GLES20.glGetUniformLocation(line, "uMvp");
        lColor = GLES20.glGetUniformLocation(line, "uColor");

        edge = GlUtil.program(EDGE_VS, EDGE_FS);
        ePos = GLES20.glGetAttribLocation(edge, "aPos");
        eDir = GLES20.glGetUniformLocation(edge, "uDir");
        eFlash = GLES20.glGetUniformLocation(edge, "uFlash");
        eBlind = GLES20.glGetUniformLocation(edge, "uBlind");

        sphere = icosphere(3);
        planet = icosphere(5);
        cube = box();
        annulus = annulus(1.24f, 2.27f, 128);
        smallSphere = icosphere(1);
        ring = torus(1f, 0.12f, 40, 8);
        thinRing = torus(1f, 0.03f, 64, 6);
        buildStars();
    }

    // --- Géométrie ---

    private static Mesh icosphere(int subdiv) {
        float t = (float) ((1 + Math.sqrt(5)) / 2);
        List<float[]> v = new ArrayList<>();
        float[][] base = {{-1, t, 0}, {1, t, 0}, {-1, -t, 0}, {1, -t, 0}, {0, -1, t}, {0, 1, t}, {0, -1, -t}, {0, 1, -t},
                {t, 0, -1}, {t, 0, 1}, {-t, 0, -1}, {-t, 0, 1}};
        for (float[] p : base) {
            v.add(norm(p));
        }
        int[][] faces = {{0, 11, 5}, {0, 5, 1}, {0, 1, 7}, {0, 7, 10}, {0, 10, 11}, {1, 5, 9}, {5, 11, 4}, {11, 10, 2},
                {10, 7, 6}, {7, 1, 8}, {3, 9, 4}, {3, 4, 2}, {3, 2, 6}, {3, 6, 8}, {3, 8, 9}, {4, 9, 5}, {2, 4, 11},
                {6, 2, 10}, {8, 6, 7}, {9, 8, 1}};
        List<int[]> f = new ArrayList<>();
        for (int[] x : faces) {
            f.add(x);
        }
        for (int s = 0; s < subdiv; s++) {
            Map<Long, Integer> mid = new HashMap<>();
            List<int[]> nf = new ArrayList<>();
            for (int[] x : f) {
                int a = midpoint(v, mid, x[0], x[1]), b = midpoint(v, mid, x[1], x[2]), c = midpoint(v, mid, x[2], x[0]);
                nf.add(new int[]{x[0], a, c});
                nf.add(new int[]{x[1], b, a});
                nf.add(new int[]{x[2], c, b});
                nf.add(new int[]{a, b, c});
            }
            f = nf;
        }
        float[] data = new float[v.size() * 6];
        for (int i = 0; i < v.size(); i++) {
            float[] p = v.get(i);
            System.arraycopy(p, 0, data, i * 6, 3);
            System.arraycopy(p, 0, data, i * 6 + 3, 3);
        }
        short[] idx = new short[f.size() * 3];
        for (int i = 0; i < f.size(); i++) {
            idx[i * 3] = (short) f.get(i)[0];
            idx[i * 3 + 1] = (short) f.get(i)[1];
            idx[i * 3 + 2] = (short) f.get(i)[2];
        }
        return new Mesh(data, idx);
    }

    private static int midpoint(List<float[]> v, Map<Long, Integer> cache, int a, int b) {
        long key = a < b ? ((long) a << 32) | b : ((long) b << 32) | a;
        Integer k = cache.get(key);
        if (k != null) {
            return k;
        }
        float[] p = v.get(a), q = v.get(b);
        v.add(norm(new float[]{(p[0] + q[0]) / 2, (p[1] + q[1]) / 2, (p[2] + q[2]) / 2}));
        cache.put(key, v.size() - 1);
        return v.size() - 1;
    }

    private static float[] norm(float[] p) {
        float l = (float) Math.sqrt(p[0] * p[0] + p[1] * p[1] + p[2] * p[2]);
        return new float[]{p[0] / l, p[1] / l, p[2] / l};
    }

    /** Disque troué plat (anneaux de planète), dans le plan horizontal. */
    private static Mesh annulus(float inner, float outer, int seg) {
        float[] data = new float[(seg + 1) * 2 * 6];
        short[] idx = new short[seg * 6];
        int o = 0;
        for (int i = 0; i <= seg; i++) {
            double a = 2 * Math.PI * i / seg;
            float c = (float) Math.cos(a), s = (float) Math.sin(a);
            for (float r : new float[]{inner, outer}) {
                data[o++] = c * r;
                data[o++] = 0;
                data[o++] = s * r;
                data[o++] = 0;
                data[o++] = 1;
                data[o++] = 0;
            }
        }
        o = 0;
        for (int i = 0; i < seg; i++) {
            int a = i * 2;
            idx[o++] = (short) a;
            idx[o++] = (short) (a + 1);
            idx[o++] = (short) (a + 2);
            idx[o++] = (short) (a + 1);
            idx[o++] = (short) (a + 3);
            idx[o++] = (short) (a + 2);
        }
        return new Mesh(data, idx);
    }

    /** Charge une image des « assets » comme texture (thread GL) ; 0 si absente. */
    public static int loadTexture(android.content.Context c, String asset) {
        try (java.io.InputStream in = c.getAssets().open(asset)) {
            android.graphics.Bitmap b = android.graphics.BitmapFactory.decodeStream(in);
            if (b == null) {
                return 0;
            }
            int[] t = new int[1];
            GLES20.glGenTextures(1, t, 0);
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, t[0]);
            // Pas de mipmaps : évite une ligne visible à la jointure de la carte
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR);
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_REPEAT);
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);
            android.opengl.GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, b, 0);
            b.recycle();
            return t[0];
        } catch (Exception e) {
            return 0;
        }
    }

    public static void deleteTexture(int t) {
        if (t != 0) {
            GLES20.glDeleteTextures(1, new int[]{t}, 0);
        }
    }

    /** Texture pour le prochain drawMesh seulement (mode 1 : planète, 2 : anneaux). */
    public void useTexture(int tex, int mode) {
        nextTex = tex;
        nextTexMode = tex != 0 ? mode : 0;
    }

    /** Cube de côté 2 (de -1 à 1), faces plates. */
    private static Mesh box() {
        float[][] n = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
        float[] data = new float[6 * 4 * 6];
        short[] idx = new short[6 * 6];
        int o = 0, k = 0;
        for (int f = 0; f < 6; f++) {
            float[] a = n[f];
            // Deux axes perpendiculaires à la normale
            float[] u = Math.abs(a[1]) > 0.5f ? new float[]{1, 0, 0} : new float[]{0, 1, 0};
            float[] v = {a[1] * u[2] - a[2] * u[1], a[2] * u[0] - a[0] * u[2], a[0] * u[1] - a[1] * u[0]};
            int base = f * 4;
            float[][] corners = {{-1, -1}, {1, -1}, {1, 1}, {-1, 1}};
            for (float[] c : corners) {
                data[o++] = a[0] + u[0] * c[0] + v[0] * c[1];
                data[o++] = a[1] + u[1] * c[0] + v[1] * c[1];
                data[o++] = a[2] + u[2] * c[0] + v[2] * c[1];
                data[o++] = a[0];
                data[o++] = a[1];
                data[o++] = a[2];
            }
            idx[k++] = (short) base;
            idx[k++] = (short) (base + 1);
            idx[k++] = (short) (base + 2);
            idx[k++] = (short) base;
            idx[k++] = (short) (base + 2);
            idx[k++] = (short) (base + 3);
        }
        return new Mesh(data, idx);
    }

    /** Anneau dans le plan horizontal (rayon R, épaisseur r). */
    private static Mesh torus(float R, float r, int seg, int sides) {
        float[] data = new float[(seg + 1) * (sides + 1) * 6];
        int o = 0;
        for (int i = 0; i <= seg; i++) {
            double u = 2 * Math.PI * i / seg;
            for (int j = 0; j <= sides; j++) {
                double w = 2 * Math.PI * j / sides;
                float nx = (float) (Math.cos(u) * Math.cos(w)), ny = (float) Math.sin(w), nz = (float) (Math.sin(u) * Math.cos(w));
                data[o++] = (float) (Math.cos(u) * R) + nx * r;
                data[o++] = ny * r;
                data[o++] = (float) (Math.sin(u) * R) + nz * r;
                data[o++] = nx;
                data[o++] = ny;
                data[o++] = nz;
            }
        }
        short[] idx = new short[seg * sides * 6];
        o = 0;
        for (int i = 0; i < seg; i++) {
            for (int j = 0; j < sides; j++) {
                int a = i * (sides + 1) + j, b = (i + 1) * (sides + 1) + j;
                idx[o++] = (short) a;
                idx[o++] = (short) b;
                idx[o++] = (short) (a + 1);
                idx[o++] = (short) (a + 1);
                idx[o++] = (short) b;
                idx[o++] = (short) (b + 1);
            }
        }
        return new Mesh(data, idx);
    }

    /** Vrai ciel : étoiles et constellations du catalogue, Voie lactée (thread GL, après init). */
    public void loadSky(android.content.Context c) {
        try (java.io.DataInputStream in = new java.io.DataInputStream(new java.io.BufferedInputStream(
                c.getAssets().open("ciel/etoiles.bin")))) {
            int n = in.readInt();
            float[] s = new float[n * 8];
            for (int i = 0; i < n; i++) {
                for (int k = 0; k < 8; k++) {
                    s[i * 8 + k] = in.readFloat();
                }
                // Position à 90 m ; dernier champ : magnitude (étoiles triées de la plus brillante à la plus faible)
                s[i * 8] *= 90;
                s[i * 8 + 1] *= 90;
                s[i * 8 + 2] *= 90;
            }
            starMag = new float[n];
            for (int i = 0; i < n; i++) {
                starMag[i] = s[i * 8 + 7];
            }
            starData = s;
            starScaleUsed = 0;
            starCount = n;
        } catch (Exception ignored) {
        }
        try (java.io.DataInputStream in = new java.io.DataInputStream(new java.io.BufferedInputStream(
                c.getAssets().open("ciel/constellations.bin")))) {
            int groups = in.readInt(), n = in.readInt();
            constStart = new int[groups];
            constCount = new int[groups];
            constNames = new String[groups];
            for (int g = 0; g < groups; g++) {
                constStart[g] = in.readInt();
                constCount[g] = in.readInt();
                in.readFloat();
                in.readFloat();
                in.readFloat();
                constNames[g] = in.readUTF();
            }
            float[] s = new float[n * 6];
            for (int i = 0; i < n * 6; i++) {
                s[i] = in.readFloat();
            }
            constellationPts = s.clone();
            for (int i = 0; i < s.length; i++) {
                s[i] *= 89;
            }
            constellations = GlUtil.floats(s);
            constellationVerts = n * 2;
        } catch (Exception ignored) {
        }
        milkyWay = loadTexture(c, "ciel/voie_lactee.jpg");
    }

    /** Ciel complet (carte en coordonnées galactiques, comme la Voie lactée) à l'infini. */
    public void drawSkyTexture(float[] rotationOnlyView, float[] proj, int texture, float brightness) {
        useTexture(texture, 3);
        drawMesh(rotationOnlyView, proj, planet, 0, 0, 0, 95, 95, 95, 0, 0,
                new float[]{brightness, brightness, brightness}, null, new float[]{0, 0, 0}, 1f, 0);
    }

    /** Voie lactée en fond (sphère vue de l'intérieur, à l'infini). */
    public void drawMilkyWay(float[] rotationOnlyView, float[] proj, float brightness) {
        if (milkyWay == 0) {
            return;
        }
        if (brightness <= 0.01f) {
            return;
        }
        useTexture(milkyWay, 3);
        // Alpha à peine sous 1 : lumière ajoutée au fond, sans effacer un ciel bleu ou crépusculaire
        drawMesh(rotationOnlyView, proj, planet, 0, 0, 0, 95, 95, 95, 0, 0,
                new float[]{brightness, brightness, brightness}, null, new float[]{0, 0, 0}, 0.999f, 0);
    }

    /** Lignes des constellations (à l'infini) : toutes (only = -1) ou une seule. */
    public void drawConstellations(float[] rotationOnlyView, float[] proj, float alpha, int only) {
        if (constellations == null || alpha <= 0.001f) {
            return;
        }
        if (only < 0) {
            drawLines(rotationOnlyView, proj, constellations, 0, constellationVerts, 0.35f, 0.55f, 1f, alpha);
        } else if (only < constStart.length) {
            drawLines(rotationOnlyView, proj, constellations, constStart[only] * 2, constCount[only] * 2,
                    0.45f, 0.7f, 1f, alpha);
        }
    }

    /** Constellation dont une étoile est la plus proche de la direction (à moins de 12°), ou -1. */
    public int constellationAt(float dx, float dy, float dz) {
        float best = (float) Math.cos(Math.toRadians(12));
        int bestPt = -1;
        float[] p = constellationPts;
        for (int i = 0; i + 2 < p.length; i += 3) {
            float d = p[i] * dx + p[i + 1] * dy + p[i + 2] * dz;
            if (d > best) {
                best = d;
                bestPt = i / 6;   // segment
            }
        }
        if (bestPt < 0) {
            return -1;
        }
        for (int g = 0; g < constStart.length; g++) {
            if (bestPt >= constStart[g] && bestPt < constStart[g] + constCount[g]) {
                return g;
            }
        }
        return -1;
    }

    /** Segments (paires de points) d'une couleur, en un seul appel. */
    public void drawLines(float[] view, float[] proj, FloatBuffer pts, int first, int vertexCount,
                          float r, float g, float b, float a) {
        Matrix.multiplyMM(mvp, 0, proj, 0, view, 0);
        GLES20.glUseProgram(line);
        GLES20.glUniformMatrix4fv(lMvp, 1, false, mvp, 0);
        GLES20.glUniform4f(lColor, r, g, b, a);
        GLES20.glEnable(GLES20.GL_BLEND);
        GLES20.glBlendFunc(GLES20.GL_ONE, GLES20.GL_ONE);
        pts.position(0);
        GLES20.glVertexAttribPointer(lPos, 3, GLES20.GL_FLOAT, false, 12, pts);
        GLES20.glEnableVertexAttribArray(lPos);
        GLES20.glLineWidth(2f);
        GLES20.glDrawArrays(GLES20.GL_LINES, first, vertexCount);
        GLES20.glDisableVertexAttribArray(lPos);
        GLES20.glDisable(GLES20.GL_BLEND);
    }

    private void buildStars() {
        Random rnd = new Random(42);
        starCount = 1800;
        float[] s = new float[starCount * 8];
        for (int i = 0; i < starCount; i++) {
            float z = rnd.nextFloat() * 2 - 1, a = (float) (rnd.nextFloat() * 2 * Math.PI);
            float rr = (float) Math.sqrt(1 - z * z);
            float b = 0.35f + rnd.nextFloat() * 0.65f;
            float tint = rnd.nextFloat();
            int o = i * 8;
            s[o] = rr * (float) Math.cos(a) * 90;
            s[o + 1] = z * 90;
            s[o + 2] = rr * (float) Math.sin(a) * 90;
            s[o + 3] = tint < 0.2f ? 0.7f : 1f;
            s[o + 4] = tint > 0.85f ? 0.85f : 1f;
            s[o + 5] = tint > 0.85f ? 0.6f : 1f;
            s[o + 6] = b;
            s[o + 7] = -(1.5f + rnd.nextFloat() * rnd.nextFloat() * 4.5f);   // taille fixe en pixels
        }
        stars = GlUtil.floats(s);
    }

    // --- Dessin ---

    /**
     * Maillage éclairé : position, échelle (x, y, z), rotation autour de y puis x (degrés).
     * bands > 0 : surface de planète (deux couleurs en bandes).
     */
    public void drawMesh(float[] view, float[] proj, Mesh m, float x, float y, float z, float sx, float sy, float sz,
                         float rotY, float rotX, float[] color, float[] color2, float[] emit, float alpha, float bands) {
        float[] model = tmp;
        Matrix.setIdentityM(model, 0);
        Matrix.translateM(model, 0, x, y, z);
        if (preRot != null) {
            Matrix.multiplyMM(tmp2, 0, model, 0, preRot, 0);
            System.arraycopy(tmp2, 0, model, 0, 16);
        }
        Matrix.rotateM(model, 0, rotY, 0, 1, 0);
        Matrix.rotateM(model, 0, rotX, 1, 0, 0);
        Matrix.scaleM(model, 0, sx, sy, sz);
        Matrix.multiplyMM(mvp, 0, view, 0, model, 0);
        Matrix.multiplyMM(mvp, 0, proj, 0, mvp, 0);
        GLES20.glUseProgram(mesh);
        GLES20.glUniformMatrix4fv(mMvp, 1, false, mvp, 0);
        // Normales : rotation seule (l'échelle déforme peu l'éclairage)
        Matrix.setIdentityM(model, 0);
        if (preRot != null) {
            System.arraycopy(preRot, 0, model, 0, 16);
        }
        Matrix.rotateM(model, 0, rotY, 0, 1, 0);
        Matrix.rotateM(model, 0, rotX, 1, 0, 0);
        GLES20.glUniformMatrix4fv(mModel, 1, false, model, 0);
        GLES20.glUniform3f(mColor, color[0], color[1], color[2]);
        float[] c2 = color2 != null ? color2 : color;
        GLES20.glUniform3f(mColor2, c2[0], c2[1], c2[2]);
        GLES20.glUniform3f(mEmit, emit[0], emit[1], emit[2]);
        GLES20.glUniform3f(mLight, light[0], light[1], light[2]);
        GLES20.glUniform1f(mAlpha, alpha);
        GLES20.glUniform1f(mAmbient, ambient);
        GLES20.glUniform1f(mTerm, terminator);
        GLES20.glUniform1f(mBands, nextTexMode == 1 ? 0 : bands);
        GLES20.glUniform1f(mTexMode, nextTexMode);
        boolean ringTex = nextTexMode == 2 || nextTexMode == 5 || nextTexMode == 6;
        if (nextTexMode != 0 && nextTex != 0) {
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, nextTex);
            GLES20.glUniform1i(mTex, 0);
        }
        nextTexMode = 0;
        nextTex = 0;
        boolean blend = alpha < 1f || ringTex;
        if (blend) {
            GLES20.glEnable(GLES20.GL_BLEND);
            // Anneaux : transparence normale ; le reste (boucliers, fantômes) : additif
            GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, ringTex ? GLES20.GL_ONE_MINUS_SRC_ALPHA : GLES20.GL_ONE);
            GLES20.glDepthMask(false);
        }
        m.data.position(0);
        GLES20.glVertexAttribPointer(mPos, 3, GLES20.GL_FLOAT, false, 24, m.data);
        GLES20.glEnableVertexAttribArray(mPos);
        m.data.position(3);
        GLES20.glVertexAttribPointer(mNor, 3, GLES20.GL_FLOAT, false, 24, m.data);
        GLES20.glEnableVertexAttribArray(mNor);
        m.idx.position(0);
        GLES20.glDrawElements(GLES20.GL_TRIANGLES, m.count, GLES20.GL_UNSIGNED_SHORT, m.idx);
        GLES20.glDisableVertexAttribArray(mPos);
        GLES20.glDisableVertexAttribArray(mNor);
        if (blend) {
            GLES20.glDepthMask(true);
            GLES20.glDisable(GLES20.GL_BLEND);
        }
    }

    /** Étoiles, à l'infini (la vue sans translation). */
    public void drawStars(float[] rotationOnlyView, float[] proj) {
        if (starData == null) {
            return;
        }
        if (starScaleUsed != starScale) {
            // Taille en pixels fixe (négative = taille fixe pour le shader)
            starScaleUsed = starScale;
            float[] d = starData.clone();
            for (int i = 0; i < starCount; i++) {
                float size = Math.max(1.2f, Math.min(7f, 5.6f - 0.72f * starMag[i]));
                d[i * 8 + 7] = -Math.max(1.2f, size * starScale);
            }
            stars = GlUtil.floats(d);
        }
        // Étoiles triées : on s'arrête à la magnitude limite
        int lo = 0, hi = starCount;
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (starMag[mid] <= starLimit) {
                lo = mid + 1;
            } else {
                hi = mid;
            }
        }
        if (lo > 0) {
            drawPoints(rotationOnlyView, proj, stars, lo);
        }
    }

    /** Ajoute une lueur au lot de l'image (rayon en mètres). */
    public void glow(float x, float y, float z, float r, float g, float b, float a, float radius) {
        batch.add(new float[]{x, y, z, r, g, b, a, radius * 2});
    }

    public void clearBatch() {
        batch.clear();
    }

    public void drawBatch(float[] view, float[] proj) {
        int n = Math.min(batch.size(), 512);
        if (n == 0) {
            return;
        }
        batchBuf.position(0);
        for (int i = 0; i < n; i++) {
            batchBuf.put(batch.get(i));
        }
        GLES20.glDepthMask(false);
        drawPoints(view, proj, batchBuf, n);
        GLES20.glDepthMask(true);
    }

    private void drawPoints(float[] view, float[] proj, FloatBuffer buf, int n) {
        Matrix.multiplyMM(mvp, 0, proj, 0, view, 0);
        GLES20.glUseProgram(pts);
        GLES20.glUniformMatrix4fv(pMvp, 1, false, mvp, 0);
        GLES20.glUniform1f(pScale, pointScale);
        GLES20.glUniform1f(pBright, pointBrightness);
        GLES20.glEnable(GLES20.GL_BLEND);
        GLES20.glBlendFunc(GLES20.GL_ONE, GLES20.GL_ONE);
        buf.position(0);
        GLES20.glVertexAttribPointer(pPos, 3, GLES20.GL_FLOAT, false, 32, buf);
        GLES20.glEnableVertexAttribArray(pPos);
        buf.position(3);
        GLES20.glVertexAttribPointer(pCol, 4, GLES20.GL_FLOAT, false, 32, buf);
        GLES20.glEnableVertexAttribArray(pCol);
        buf.position(7);
        GLES20.glVertexAttribPointer(pSize, 1, GLES20.GL_FLOAT, false, 32, buf);
        GLES20.glEnableVertexAttribArray(pSize);
        GLES20.glDrawArrays(GLES20.GL_POINTS, 0, n);
        GLES20.glDisableVertexAttribArray(pPos);
        GLES20.glDisableVertexAttribArray(pCol);
        GLES20.glDisableVertexAttribArray(pSize);
        GLES20.glDisable(GLES20.GL_BLEND);
    }

    /**
     * Lueur rouge sur le bord de la vue : dirs = jusqu'à 4 menaces {x, y, intensité} (x à
     * droite, y en haut, dans le repère de la tête) ; flash = couleur d'un éclair plein bord.
     */
    public void drawEdge(float[] dirs, float[] flash, float[] blind) {
        GLES20.glDisable(GLES20.GL_DEPTH_TEST);
        GLES20.glEnable(GLES20.GL_BLEND);
        GLES20.glBlendFunc(GLES20.GL_ONE, GLES20.GL_ONE);
        GLES20.glUseProgram(edge);
        GLES20.glUniform3fv(eDir, 4, dirs, 0);
        GLES20.glUniform3f(eFlash, flash[0], flash[1], flash[2]);
        GLES20.glUniform3f(eBlind, blind[0], blind[1], blind[2]);
        quad.position(0);
        GLES20.glVertexAttribPointer(ePos, 2, GLES20.GL_FLOAT, false, 8, quad);
        GLES20.glEnableVertexAttribArray(ePos);
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
        GLES20.glDisableVertexAttribArray(ePos);
        GLES20.glDisable(GLES20.GL_BLEND);
        GLES20.glEnable(GLES20.GL_DEPTH_TEST);
    }
}
