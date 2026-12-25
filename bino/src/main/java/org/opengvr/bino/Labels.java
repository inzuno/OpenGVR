package org.opengvr.bino;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.opengl.GLES20;
import android.opengl.GLUtils;
import android.opengl.Matrix;

import org.opengvr.core.gl.GlUtil;
import org.opengvr.core.ui.Icons;

import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Noms posés dans le paysage. La disposition est calculée une fois pour tout le tour d'horizon (elle ne bouge
 * donc pas quand on tourne) et refaite quand le zoom change : plus on grossit, plus il y a de place, et les
 * lieux moins importants apparaissent.
 */
class Labels {
    static final class Item {
        Place place;
        /** Bas de l'étiquette, au-dessus du point (degrés), et taille (degrés). */
        float bottom, w, h;
        /** Décalage de l'étiquette sur le côté (degrés, + à droite) ; le trait reste sur le lieu. */
        float shift;

        double az() {
            return place.az + shift;
        }
    }

    private static final class Tex {
        int id, w, h;
    }

    private static final float GAP = 0.9f;   // trait minimal, en hauteurs d'étiquette
    private final Map<String, Tex> cache = new LinkedHashMap<>(64, 0.75f, true);
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int program, aPos, aUv, uMvp, uAlpha;
    private final FloatBuffer uv = GlUtil.floats(new float[]{0, 1, 1, 1, 0, 0, 1, 0});
    private final FloatBuffer pos = GlUtil.floats(new float[12]);
    private final float[] mvp = new float[16];
    /** Taille du texte dans les textures (pixels). */
    float textPx = 40;
    private int budget;
    volatile List<Item> items = Collections.emptyList();

    void init() {
        cache.clear();
        program = GlUtil.program("uniform mat4 uMvp; attribute vec3 aPos; attribute vec2 aUv; varying vec2 vUv;\n"
                        + "void main() { gl_Position = uMvp * vec4(aPos, 1.0); vUv = aUv; }",
                "precision mediump float; varying vec2 vUv; uniform sampler2D uTex; uniform float uAlpha;\n"
                        + "void main() { gl_FragColor = texture2D(uTex, vUv) * uAlpha; }");
        aPos = GLES20.glGetAttribLocation(program, "aPos");
        aUv = GLES20.glGetAttribLocation(program, "aUv");
        uMvp = GLES20.glGetUniformLocation(program, "uMvp");
        uAlpha = GLES20.glGetUniformLocation(program, "uAlpha");
    }

    // --- Disposition ---

    private float nameSize() {
        return textPx;
    }

    private float[] measure(Place p) {
        paint.setTypeface(Typeface.DEFAULT_BOLD);
        paint.setTextSize(nameSize());
        float w = paint.measureText(p.name);
        paint.setTypeface(Typeface.DEFAULT);
        paint.setTextSize(nameSize() * 0.78f);
        w = Math.max(w, paint.measureText(p.details()));
        return new float[]{w + textPx * 0.7f, textPx * 2.35f};
    }

    /**
     * @param places  lieux triés du plus au moins important
     * @param degPx   degrés par pixel de texture au zoom actuel
     * @param rows    nombre d'étages d'étiquettes permis
     * @param kinds   familles affichées (un bit par famille)
     * @param always  lieu toujours étiqueté (cible), ou null
     */
    void layout(List<Place> places, float degPx, int rows, int kinds, double minDist, double maxDist, Place always) {
        List<Item> out = new ArrayList<>();
        List<List<Item>> buckets = new ArrayList<>();   // par tranche de 5° : évite de tout comparer
        for (int i = 0; i < 72; i++) {
            buckets.add(new ArrayList<>());
        }
        for (Place p : places) {
            boolean forced = p == always;
            if (!forced && (!p.visible || (kinds >> p.kind & 1) == 0 || p.dist > maxDist || p.dist < minDist) || out.size() >= 500) {
                continue;
            }
            float[] m = measure(p);
            Item it = new Item();
            it.place = p;
            it.w = m[0] * degPx;
            it.h = m[1] * degPx;
            int from = (int) Math.floor((p.az - it.w) / 5), to = (int) Math.floor((p.az + it.w) / 5);
            boolean placed = false;
            for (int r = 0; r < rows && !placed; r++) {
                it.bottom = it.h * (GAP * 0.6f + r * 1.08f);
                for (int k = 0; k < SIDE.length && !placed; k++) {
                    it.shift = SIDE[k] * it.w;
                    placed = forced || free(it, buckets, from, to);
                }
            }
            if (!placed) {
                continue;
            }
            out.add(it);
            for (int b = from; b <= to; b++) {
                buckets.get(Math.floorMod(b, 72)).add(it);
            }
        }
        items = out;
    }

    /** Décalages essayés, en largeurs d'étiquette (moins de la moitié : le trait touche toujours l'étiquette). */
    static final float[] SIDE = {0, -0.4f, 0.4f};

    private static boolean free(Item a, List<List<Item>> buckets, int from, int to) {
        float lo = a.place.el + a.bottom, hi = lo + a.h;
        for (int k = from; k <= to; k++) {
            for (Item b : buckets.get(Math.floorMod(k, 72))) {
                float blo = b.place.el + b.bottom, bhi = blo + b.h;
                double d = Math.abs(Geo.wrap(a.az() - b.az()));
                if (d < (a.w + b.w) / 2 * 1.04f && lo < bhi && hi > blo) {
                    return false;
                }
                // Le trait d'un lieu ne doit pas traverser le nom d'un autre
                if (Math.abs(Geo.wrap(a.place.az - b.az())) < b.w / 2 && a.place.el < bhi && lo > blo
                        || Math.abs(Geo.wrap(b.place.az - a.az())) < a.w / 2 && b.place.el < hi && blo > lo) {
                    return false;
                }
            }
        }
        return true;
    }

    // --- Dessin ---

    void frame() {
        budget = 5;   // nouvelles étiquettes dessinées par image, pour rester fluide
    }

    void begin(float[] view, float[] proj) {
        Matrix.multiplyMM(mvp, 0, proj, 0, view, 0);
        GLES20.glUseProgram(program);
        GLES20.glUniformMatrix4fv(uMvp, 1, false, mvp, 0);
        GLES20.glDisable(GLES20.GL_DEPTH_TEST);
        GLES20.glEnable(GLES20.GL_BLEND);
        GLES20.glBlendFunc(GLES20.GL_ONE, GLES20.GL_ONE_MINUS_SRC_ALPHA);   // couleurs prémultipliées
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
        GLES20.glEnableVertexAttribArray(aPos);
        GLES20.glEnableVertexAttribArray(aUv);
        uv.position(0);
        GLES20.glVertexAttribPointer(aUv, 2, GLES20.GL_FLOAT, false, 8, uv);
    }

    void end() {
        GLES20.glDisableVertexAttribArray(aPos);
        GLES20.glDisableVertexAttribArray(aUv);
        GLES20.glDisable(GLES20.GL_BLEND);
    }

    void draw(Item it, boolean highlight) {
        Place p = it.place;
        Tex t = label(p, highlight);
        if (t != null) {
            quad(t.id, it.az(), p.el + it.bottom + it.h / 2, it.w, it.h, 1);
        }
    }

    /** Icône au trait (recalage, repère) centrée sur une direction. */
    void icon(int kind, int color, double az, double el, float sizeDeg, float alpha) {
        String key = "#" + kind + "/" + color;
        Tex t = cache.get(key);
        if (t == null) {
            Bitmap b = Bitmap.createBitmap(192, 192, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(b);
            paint.setColor(color);
            Icons.draw(c, kind, 6, 6, 180, paint);
            t = upload(b);
            cache.put(key, t);
        }
        quad(t.id, az, el, sizeDeg, sizeDeg, alpha);
    }

    /** Repère de recalage : croix ouverte dont le centre exact reste dégagé. */
    void sight(int color, double az, double el, float sizeDeg) {
        String key = "#sight/" + color;
        Tex t = cache.get(key);
        if (t == null) {
            Bitmap b = Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(b);
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setStyle(Paint.Style.STROKE);
            for (int pass = 0; pass < 2; pass++) {
                p.setColor(pass == 0 ? Color.argb(150, 0, 0, 0) : color);
                p.setStrokeWidth(pass == 0 ? 13 : 6);
                c.drawCircle(128, 128, 74, p);
                for (int i = 0; i < 4; i++) {
                    c.save();
                    c.rotate(90 * i, 128, 128);
                    c.drawLine(128, 8, 128, 100, p);
                    c.restore();
                }
            }
            t = upload(b);
            cache.put(key, t);
        }
        quad(t.id, az, el, sizeDeg, sizeDeg, 1);
    }

    private void quad(int tex, double az, double el, float w, float h, float alpha) {
        float[] c = Geo.dir(az, el);
        double a = Math.toRadians(az), e = Math.toRadians(el);
        float s = Panorama.SPHERE, hw = (float) Math.toRadians(w) / 2 * s, hh = (float) Math.toRadians(h) / 2 * s;
        float rx = (float) Math.cos(a), rz = (float) Math.sin(a);
        float ux = (float) (-Math.sin(a) * Math.sin(e)), uy = (float) Math.cos(e), uz = (float) (Math.cos(a) * Math.sin(e));
        pos.position(0);
        for (int i = 0; i < 4; i++) {
            float x = (i & 1) == 0 ? -hw : hw, y = i < 2 ? -hh : hh;
            pos.put(c[0] * s + rx * x + ux * y).put(c[1] * s + uy * y).put(c[2] * s + rz * x + uz * y);
        }
        pos.position(0);
        GLES20.glVertexAttribPointer(aPos, 3, GLES20.GL_FLOAT, false, 12, pos);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, tex);
        GLES20.glUniform1f(uAlpha, alpha);
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
    }

    private Tex label(Place p, boolean highlight) {
        String key = (highlight ? "*" : "") + p.kind + p.name + "|" + p.details();
        Tex t = cache.get(key);
        if (t != null || budget <= 0) {
            return t;
        }
        budget--;
        float[] m = measure(p);
        int w = (int) Math.ceil(m[0]), h = (int) Math.ceil(m[1]);
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        int color = Place.COLORS[p.kind];
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(highlight ? Color.argb(235, 30, 70, 130) : Color.argb(165, 8, 14, 30));
        c.drawRoundRect(new RectF(0, 0, w, h), textPx * 0.35f, textPx * 0.35f, paint);
        paint.setColor(color);
        c.drawRect(textPx * 0.3f, h - textPx * 0.12f, w - textPx * 0.3f, h, paint);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setTypeface(Typeface.DEFAULT_BOLD);
        paint.setTextSize(nameSize());
        c.drawText(p.name, w / 2f, textPx * 1.08f, paint);
        paint.setTypeface(Typeface.DEFAULT);
        paint.setTextSize(nameSize() * 0.78f);
        paint.setColor(Color.rgb(215, 224, 240));
        c.drawText(p.details(), w / 2f, textPx * 1.98f, paint);
        paint.setTextAlign(Paint.Align.LEFT);
        t = upload(b);
        cache.put(key, t);
        while (cache.size() > 260) {
            String old = cache.keySet().iterator().next();
            GLES20.glDeleteTextures(1, new int[]{cache.remove(old).id}, 0);
        }
        return t;
    }

    private static Tex upload(Bitmap b) {
        Tex t = new Tex();
        int[] id = new int[1];
        GLES20.glGenTextures(1, id, 0);
        t.id = id[0];
        t.w = b.getWidth();
        t.h = b.getHeight();
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, t.id);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);
        GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, b, 0);
        b.recycle();
        return t;
    }
}
