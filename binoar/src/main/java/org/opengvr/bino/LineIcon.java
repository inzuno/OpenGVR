package org.opengvr.bino;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.drawable.Drawable;

import org.opengvr.core.ui.Icons;

/** Icône plate (bibliothèque commune org.opengvr.core.ui.Icons) sous forme de Drawable Android. */
public class LineIcon extends Drawable {
    public static final int EYE = Icons.EYE;
    /** Entonnoir, propre à cette appli. */
    private static final int FUNNEL = 1000;

    private final int kind, size;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

    public LineIcon(int kind, int color, int sizePx) {
        this.kind = kind;
        this.size = sizePx;
        p.setColor(color);
        setBounds(0, 0, sizePx, sizePx);
    }

    /** Icône correspondant à l'émoji en tête d'un libellé, ou -1. */
    public static int forLabel(String t) {
        return t == null || t.isEmpty() ? -1 : t.charAt(0) == '▽' ? FUNNEL : Icons.kindOf(t.codePointAt(0));
    }

    @Override
    public int getIntrinsicWidth() {
        return size;
    }

    @Override
    public int getIntrinsicHeight() {
        return size;
    }

    @Override
    public void draw(Canvas c) {
        if (kind == FUNNEL) {
            float x = getBounds().left, y = getBounds().top, s = getBounds().width() / 24f;
            android.graphics.Path f = new android.graphics.Path();
            f.moveTo(x + 3 * s, y + 4 * s);
            f.lineTo(x + 21 * s, y + 4 * s);
            f.lineTo(x + 14 * s, y + 12.5f * s);
            f.lineTo(x + 14 * s, y + 18 * s);
            f.lineTo(x + 10 * s, y + 21 * s);
            f.lineTo(x + 10 * s, y + 12.5f * s);
            f.close();
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(1.8f * s);
            p.setStrokeJoin(Paint.Join.ROUND);
            c.drawPath(f, p);
            return;
        }
        Icons.draw(c, kind, getBounds().left, getBounds().top, getBounds().width(), p);
    }

    @Override
    public void setAlpha(int alpha) {
        p.setAlpha(alpha);
    }

    @Override
    public void setColorFilter(ColorFilter cf) {
        p.setColorFilter(cf);
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
