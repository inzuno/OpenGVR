package org.opengvr.core.ui;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.Rect;
import android.graphics.Path;
import android.graphics.RectF;
import android.opengl.GLES20;
import android.opengl.GLUtils;

import org.opengvr.core.gl.TexturedQuad;

import java.util.ArrayList;
import java.util.List;

/**
 * Panneau cliquable affiché dans la scène VR (barre d'outils, clavier, réglages) :
 * une image dessinée avec Canvas sur un rectangle plat, avec des boutons visés au pointeur.
 * Les méthodes de dessin/GL sont appelées sur le thread GL ; le reste est protégé.
 */
public class UiPanel {
    public static class Button {
        public final int id;
        public final Rect rect;
        public String label;
        public boolean active;

        public Button(int id, Rect rect, String label) {
            this.id = id;
            this.rect = rect;
            this.label = label;
        }
    }

    public static final int NONE = -1;

    protected final int pxW, pxH;
    private final Bitmap bitmap;
    protected final Canvas canvas;
    protected final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    protected final List<Button> buttons = new ArrayList<>();
    private final TexturedQuad quad = new TexturedQuad(false);
    private boolean glReady;
    private volatile boolean dirty = true;
    private volatile boolean visible = true;
    private volatile int hover = NONE;
    /** Panneau seulement décoratif (grille, cadre) : il ne capte jamais le pointeur. */
    protected boolean clickThrough;
    /** Panneau fixé à la tête (dessiné devant les yeux, jamais visé), ex. grille sur l'image caméra. */
    public boolean headLocked;
    /** Rotation du panneau autour de la verticale (degrés, + = vers la gauche), si la scène la gère. */
    public volatile float yawDeg;

    // Position dans le monde (devant l'utilisateur, plan perpendiculaire à -z)
    private float width, height, distance, centerY;

    public UiPanel(int pxW, int pxH) {
        this.pxW = pxW;
        this.pxH = pxH;
        bitmap = Bitmap.createBitmap(pxW, pxH, Bitmap.Config.ARGB_8888);
        canvas = new Canvas(bitmap);
    }

    public void setPlacement(float width, float distance, float centerY) {
        this.width = width;
        this.height = width * pxH / pxW;
        this.distance = distance;
        this.centerY = centerY;
        if (glReady) {
            quad.setGeometry(this.width, this.height, distance, centerY, false);
        }
    }

    public float getHeight() {
        return height;
    }

    public void setVisible(boolean v) {
        visible = v;
        if (!v) {
            hover = NONE;
        }
    }

    public boolean isVisible() {
        return visible;
    }

    public void invalidate() {
        dirty = true;
    }

    public synchronized void setButtons(List<Button> list) {
        buttons.clear();
        buttons.addAll(list);
        dirty = true;
    }

    /** Thread GL. */
    public void glInit() {
        quad.init();
        int[] t = new int[1];
        GLES20.glGenTextures(1, t, 0);
        quad.texture = t[0];
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, quad.texture);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);
        quad.alpha = 0.97f;
        quad.setGeometry(width, height, distance, centerY, false);
        glReady = true;
        dirty = true;
    }

    /** Thread GL, une fois par image : met à jour la texture si besoin. */
    public void glUpdate() {
        if (!dirty || !visible) {
            return;
        }
        dirty = false;
        synchronized (this) {
            canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR);
            drawBackground();
            for (Button b : buttons) {
                drawButton(b, b.id == hover);
            }
            drawExtra();
        }
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, quad.texture);
        GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bitmap, 0);
    }

    public void draw(float[] view, float[] proj) {
        if (!visible || !glReady) {
            return;
        }
        GLES20.glDisable(GLES20.GL_DEPTH_TEST);
        quad.draw(view, proj);
        GLES20.glEnable(GLES20.GL_DEPTH_TEST);
    }

    /**
     * Intersection avec le rayon du pointeur.
     * @return identifiant du bouton visé, NONE si le panneau est visé hors bouton,
     *         ou null si le panneau n'est pas touché.
     */
    public Integer hit(float[] origin, float[] dir, float[] hitOut) {
        if (!visible || !glReady || clickThrough) {
            return null;
        }
        float[] uv = new float[2];
        if (!quad.intersect(origin, dir, uv, hitOut)) {
            if (hover != NONE) {
                hover = NONE;
                dirty = true;
            }
            return null;
        }
        int x = (int) (uv[0] * pxW), y = (int) (uv[1] * pxH);
        int id = NONE;
        synchronized (this) {
            for (Button b : buttons) {
                if (b.rect.contains(x, y)) {
                    id = b.id;
                    break;
                }
            }
        }
        if (id != hover) {
            hover = id;
            dirty = true;
        }
        return id;
    }

    // --- Dessin (surchargeable) ---

    protected void drawBackground() {
        paint.setColor(Color.argb(225, 20, 24, 38));
        canvas.drawRoundRect(new RectF(0, 0, pxW, pxH), 36, 36, paint);
    }

    /**
     * Parallélogramme penché « /____/ » des boutons OpenGVR : angles obtus arrondis (haut gauche,
     * bas droite), angles aigus saillants ; pente limitée sur les boutons étroits (touches).
     */
    public static Path slantPath(RectF r, float inset) {
        float l = r.left + inset, t = r.top + inset, rr = r.right - inset, bt = r.bottom - inset;
        float h = bt - t, k = Math.min(h * 0.42f, (rr - l) * 0.16f), rad = Math.min(h * 0.28f, k);
        float len = (float) Math.hypot(k, h), dx = k / len, dy = h / len;
        Path p = new Path();
        p.moveTo(l, bt);
        p.lineTo(l + k - dx * rad, t + dy * rad);
        p.quadTo(l + k, t, l + k + rad, t);
        p.lineTo(rr, t);
        p.lineTo(rr - k + dx * rad, bt - dy * rad);
        p.quadTo(rr - k, bt, rr - k - rad, bt);
        p.close();
        return p;
    }

    protected void drawButton(Button b, boolean hovered) {
        RectF r = new RectF(b.rect);
        Path shape = slantPath(r, 2);
        paint.setColor(hovered ? Color.rgb(45, 95, 160) : b.active ? Color.rgb(40, 85, 60) : Color.argb(235, 22, 32, 62));
        canvas.drawPath(shape, paint);
        Paint.Style st = paint.getStyle();
        float sw = paint.getStrokeWidth();
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Math.max(2.5f, r.height() * 0.035f));
        paint.setColor(hovered ? Color.rgb(170, 215, 255) : b.active ? Color.rgb(120, 220, 150) : Color.rgb(110, 165, 245));
        canvas.drawPath(shape, paint);
        paint.setStyle(st);
        paint.setStrokeWidth(sw);
        paint.setColor(Color.WHITE);
        paint.setTextSize(Math.min(b.rect.height() * 0.5f, 64));
        float room = b.rect.width() - 16 - 2 * Math.min(b.rect.height() * 0.42f, b.rect.width() * 0.16f);
        float tw = Icons.measureText(b.label, paint);
        if (tw > room) {
            paint.setTextSize(paint.getTextSize() * room / tw);
            tw = Icons.measureText(b.label, paint);
        }
        Icons.drawText(canvas, b.label, b.rect.centerX() - tw / 2, b.rect.centerY() + paint.getTextSize() * 0.36f, paint);
    }

    /** Dessin supplémentaire (textes, valeurs) au-dessus des boutons. */
    protected void drawExtra() {
    }
}
