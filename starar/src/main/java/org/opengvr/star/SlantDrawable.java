package org.opengvr.star;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;

/**
 * Fond de bouton en parallélogramme penché « /____/ » : angles obtus arrondis (en haut à gauche
 * et en bas à droite), angles aigus saillants (en bas à gauche et en haut à droite).
 */
public class SlantDrawable extends Drawable {
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private boolean pressed;

    public SlantDrawable(int fillColor, int strokeColor, float strokeWidth) {
        fill.setColor(fillColor);
        stroke.setColor(strokeColor);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeWidth(strokeWidth);
        stroke.setStrokeJoin(Paint.Join.MITER);
    }

    /** Décalage horizontal de la pente pour une hauteur donnée (pour laisser la place au texte). */
    public static float slant(float height) {
        return height * 0.42f;
    }

    @Override
    protected void onBoundsChange(Rect b) {
        float sw = stroke.getStrokeWidth();
        float l = b.left + sw, t = b.top + sw, r = b.right - sw, btm = b.bottom - sw;
        float h = btm - t, k = slant(h);
        float rad = h * 0.28f;   // arrondi des angles obtus
        float len = (float) Math.hypot(k, h), dx = k / len, dy = h / len;
        // Sommets : D (l, bas) aigu, A (l+k, haut) obtus, B (r, haut) aigu, C (r-k, bas) obtus
        path.reset();
        path.moveTo(l, btm);
        path.lineTo(l + k - dx * rad, t + dy * rad);
        path.quadTo(l + k, t, l + k + rad, t);
        path.lineTo(r, t);
        path.lineTo(r - k + dx * rad, btm - dy * rad);
        path.quadTo(r - k, btm, r - k - rad, btm);
        path.close();
    }

    @Override
    protected boolean onStateChange(int[] state) {
        boolean p = false;
        for (int s : state) {
            if (s == android.R.attr.state_pressed) {
                p = true;
            }
        }
        if (p != pressed) {
            pressed = p;
            invalidateSelf();
            return true;
        }
        return false;
    }

    @Override
    public boolean isStateful() {
        return true;
    }

    @Override
    public void draw(Canvas c) {
        int a = fill.getAlpha();
        if (pressed) {
            fill.setAlpha(Math.min(255, a + 80));
        }
        c.drawPath(path, fill);
        fill.setAlpha(a);
        c.drawPath(path, stroke);
    }

    @Override
    public void setAlpha(int alpha) {
    }

    @Override
    public void setColorFilter(ColorFilter cf) {
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
