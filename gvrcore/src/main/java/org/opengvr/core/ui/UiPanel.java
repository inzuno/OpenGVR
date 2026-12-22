package org.opengvr.core.ui;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.Rect;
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

    protected void drawButton(Button b, boolean hovered) {
        paint.setColor(hovered ? Color.rgb(90, 170, 255) : b.active ? Color.rgb(60, 110, 80) : Color.rgb(50, 60, 90));
        canvas.drawRoundRect(new RectF(b.rect), 18, 18, paint);
        paint.setColor(Color.WHITE);
        paint.setTextSize(Math.min(b.rect.height() * 0.5f, 64));
        float tw = paint.measureText(b.label);
        if (tw > b.rect.width() - 16) {
            paint.setTextSize(paint.getTextSize() * (b.rect.width() - 16) / tw);
            tw = paint.measureText(b.label);
        }
        canvas.drawText(b.label, b.rect.centerX() - tw / 2, b.rect.centerY() + paint.getTextSize() * 0.36f, paint);
    }

    /** Dessin supplémentaire (textes, valeurs) au-dessus des boutons. */
    protected void drawExtra() {
    }
}
