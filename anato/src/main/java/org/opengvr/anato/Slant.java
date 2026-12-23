package org.opengvr.anato;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.MotionEvent;
import android.view.View;

import org.opengvr.core.ui.Icons;
import org.opengvr.core.ui.UiPanel;

/** Bouton en parallélogramme « /____/ » d'OpenGVR, avec icônes plates. */
class Slant extends View {
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private String label;
    boolean on;
    int color = 0xFF63D8FF;
    private final float dp;
    float textDp = 15;

    Slant(Context c, String label, Runnable r) {
        super(c);
        this.label = label;
        dp = getResources().getDisplayMetrics().density;
        setClickable(true);
        setFocusable(true);
        setContentDescription(label.replaceAll("[^\\p{L}\\p{N} ']", "").trim());
        if (r != null) setOnClickListener(v -> r.run());
    }

    void setLabel(String s) {
        label = s;
        setContentDescription(s.replaceAll("[^\\p{L}\\p{N} ']", "").trim());
        requestLayout();
        invalidate();
    }

    void setOn(boolean o) {
        on = o;
        setSelected(o);
        invalidate();
    }

    static boolean night;

    static int tint(int c) {
        if (!night) return c;
        int l = (((c >> 16) & 255) * 3 + ((c >> 8) & 255) * 4 + (c & 255)) / 8;
        return c & 0xFF000000 | l << 16 | (l / 6) << 8 | l / 9;
    }

    @Override
    protected void onMeasure(int ws, int hs) {
        p.setTextSize(textDp * dp * getResources().getConfiguration().fontScale);
        p.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        int h = Math.round(46 * dp), w = Math.round(Icons.measureText(label, p) + 40 * dp);
        setMeasuredDimension(resolveSize(w, ws), resolveSize(h, hs));
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        boolean r = super.onTouchEvent(e);
        invalidate();
        return r;
    }

    @Override
    protected void onDraw(Canvas c) {
        float in = 2 * dp;
        android.graphics.Path q = UiPanel.slantPath(new RectF(0, 0, getWidth(), getHeight()), in);
        p.setStyle(Paint.Style.FILL);
        p.setColor(tint(isPressed() ? 0xF0305C80 : on ? 0xE6205070 : 0xD9121C28));
        c.drawPath(q, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth((on ? 2.2f : 1.3f) * dp);
        p.setColor(tint(on ? color : 0xFF4E6E86));
        c.drawPath(q, p);
        p.setStyle(Paint.Style.FILL);
        p.setColor(tint(on ? 0xFFFFFFFF : 0xFFE2EAF2));
        p.setTextSize(textDp * dp * getResources().getConfiguration().fontScale);
        p.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        float tw = Icons.measureText(label, p), room = getWidth() - 26 * dp;
        if (tw > room) {
            p.setTextSize(p.getTextSize() * room / tw);
            tw = Icons.measureText(label, p);
        }
        Icons.drawText(c, label, (getWidth() - tw) / 2, getHeight() / 2f + p.getTextSize() * 0.36f, p);
    }
}
