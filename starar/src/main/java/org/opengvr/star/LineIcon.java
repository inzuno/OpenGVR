package org.opengvr.star;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.drawable.Drawable;

import org.opengvr.core.ui.Icons;

/** Icône plate (bibliothèque commune org.opengvr.core.ui.Icons) sous forme de Drawable Android. */
public class LineIcon extends Drawable {
    public static final int EYE = Icons.EYE;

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
        return t == null || t.isEmpty() ? -1 : Icons.kindOf(t.codePointAt(0));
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
