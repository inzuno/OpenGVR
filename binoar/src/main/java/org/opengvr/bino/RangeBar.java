package org.opengvr.bino;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.view.MotionEvent;
import android.view.View;

/**
 * Curseur de distance à deux poignées : seuls les lieux entre les deux sont nommés. Échelle logarithmique,
 * de 200 m à 250 km : autant de course pour les lieux proches que pour les lointains.
 */
class RangeBar extends View {
    interface Listener {
        /** Distances en mètres ; done : doigt levé. */
        void onRange(double min, double max, boolean done);
    }

    private static final double LOW = 200, HIGH = 255e3, GAP = 0.06;
    private final Listener listener;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float dp;
    private float from = 0, to = 1;
    /** Poignée tenue : 0, 1, ou -1. */
    private int held = -1;

    RangeBar(Context c, Listener l) {
        super(c);
        listener = l;
        dp = getResources().getDisplayMetrics().density;
        setContentDescription("Distance des lieux affichés");
    }

    void set(float from, float to) {
        this.from = Math.max(0, Math.min((float) (1 - GAP), from));
        this.to = Math.max((float) (this.from + GAP), Math.min(1, to));
        invalidate();
    }

    float from() {
        return from;
    }

    float to() {
        return to;
    }

    /** Aux deux bouts, la limite est levée. */
    double min() {
        return from <= 0 ? 0 : metres(from);
    }

    double max() {
        return to >= 1 ? 1e9 : metres(to);
    }

    private static double metres(float t) {
        return LOW * Math.pow(HIGH / LOW, t);
    }

    private static String text(double m) {
        return m < 950 ? Math.round(m / 50) * 50 + " m" : m < 9500 ? String.format(java.util.Locale.FRANCE, "%.1f km", m / 1000)
                : Math.round(m / 1000) + " km";
    }

    private float x(float t) {
        return 22 * dp + t * (getWidth() - 44 * dp);
    }

    @Override
    protected void onMeasure(int w, int h) {
        setMeasuredDimension(MeasureSpec.getSize(w), Math.round(52 * dp));
    }

    @Override
    protected void onDraw(Canvas c) {
        float y = 36 * dp, a = x(from), b = x(to);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeWidth(7 * dp);
        p.setColor(Color.argb(130, 0, 0, 0));
        c.drawLine(x(0), y, x(1), y, p);
        p.setStrokeWidth(3 * dp);
        p.setColor(Color.argb(150, 200, 215, 240));
        c.drawLine(x(0), y, x(1), y, p);
        p.setStrokeWidth(4 * dp);
        p.setColor(Color.rgb(120, 175, 255));
        c.drawLine(a, y, b, y, p);
        for (int i = 0; i < 2; i++) {
            float x = i == 0 ? a : b;
            p.setColor(Color.argb(150, 0, 0, 0));
            c.drawCircle(x, y, 11.5f * dp, p);
            p.setColor(held == i ? Color.rgb(255, 210, 122) : Color.WHITE);
            c.drawCircle(x, y, 10 * dp, p);
        }
        String s = from <= 0 && to >= 1 ? "Lieux à toutes distances" : from <= 0 ? "Lieux jusqu'à " + text(max())
                : to >= 1 ? "Lieux au-delà de " + text(min()) : "Lieux de " + text(min()) + " à " + text(max());
        p.setTextSize(13 * dp);
        p.setTextAlign(Paint.Align.CENTER);
        p.setColor(Color.WHITE);
        p.setShadowLayer(4 * dp, 0, 0, Color.BLACK);
        c.drawText(s, getWidth() / 2f, 15 * dp, p);
        p.clearShadowLayer();
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        float t = (e.getX() - 22 * dp) / Math.max(1, getWidth() - 44 * dp);
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                held = Math.abs(t - from) < Math.abs(t - to) ? 0 : 1;
                getParent().requestDisallowInterceptTouchEvent(true);
                break;
            case MotionEvent.ACTION_MOVE:
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                held = -1;
                listener.onRange(min(), max(), true);
                invalidate();
                return true;
            default:
                return true;
        }
        if (held == 0) {
            from = t < 0.02f ? 0 : (float) Math.min(to - GAP, t);
        } else if (held == 1) {
            to = t > 0.98f ? 1 : (float) Math.max(from + GAP, t);
        }
        listener.onRange(min(), max(), false);
        invalidate();
        return true;
    }
}
