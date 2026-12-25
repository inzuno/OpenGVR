package org.opengvr.anato;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.MotionEvent;
import android.view.View;

/** Réglette verticale des couches : glisser de la peau (en haut) au squelette (en bas). */
class StageBar extends View {
    interface Listener {
        void onStage(int s);
    }

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float dp;
    private int stage;
    private final Listener listener;
    private static final int[] COLOR = {0xFFD9A07F, 0xFFE8C878, 0xFFE0685A, 0xFFC4483C, 0xFF96302A, 0xFFF0CC50, 0xFFE79AA0, 0xFFE6DCC0};

    StageBar(Context c, Listener l) {
        super(c);
        listener = l;
        dp = getResources().getDisplayMetrics().density;
        setContentDescription("Couche affichée");
        setFocusable(true);
    }

    /** Les noms de toutes les couches s'effacent quand on ne touche plus la réglette, pour dégager le corps. */
    private long shownAt = android.os.SystemClock.uptimeMillis() + 2500;

    /** Première couche proposée (1 quand le pelage est masqué). */
    private int first;

    void set(int s, int first) {
        this.first = first;
        set(Math.max(first, s));
    }

    private void set(int s) {
        stage = s;
        setContentDescription("Couche affichée : " + Model.STAGES[s]);
        invalidate();
    }

    private float y(int i) {
        float m = 20 * dp;
        return m + (getHeight() - 2 * m) * (i - first) / (Model.LAST - first);
    }

    @Override
    protected void onMeasure(int ws, int hs) {
        setMeasuredDimension(Math.round(150 * dp), resolveSize(Math.round(380 * dp), hs));
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN && e.getX() > (shownAt > android.os.SystemClock.uptimeMillis() - 500 ? 140 : 52) * dp) return false;
        shownAt = android.os.SystemClock.uptimeMillis() + 900;
        invalidate();
        float m = 20 * dp;
        int s = first + Math.round((e.getY() - m) / (getHeight() - 2 * m) * (Model.LAST - first));
        s = Math.max(first, Math.min(Model.LAST, s));
        if (s != stage) {
            set(s);
            performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
            listener.onStage(s);
        }
        return true;
    }

    @Override
    protected void onDraw(Canvas c) {
        float x = 20 * dp, fade = Math.max(0, Math.min(1, 1 - (android.os.SystemClock.uptimeMillis() - shownAt) / 500f));
        if (fade > 0) postInvalidateDelayed(16);
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xAA1A2632);
        c.drawRoundRect(new RectF(x - 3 * dp, y(first), x + 3 * dp, y(Model.LAST)), 3 * dp, 3 * dp, p);
        for (int i = first; i <= Model.LAST; i++) {
            boolean on = i == stage;
            float r = (on ? 11 : 6) * dp;
            p.setColor(COLOR[i]);
            p.setAlpha(on ? 255 : 170);
            c.drawCircle(x, y(i), r, p);
            if (on) {
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(2.4f * dp);
                p.setColor(0xFFFFFFFF);
                c.drawCircle(x, y(i), r, p);
                p.setStyle(Paint.Style.FILL);
            }
            if (!on && fade <= 0) continue;
            p.setTypeface(Typeface.create("sans-serif-medium", on ? Typeface.BOLD : Typeface.NORMAL));
            p.setTextSize((on ? 14 : 11.5f) * dp);
            String t = Model.STAGES[i];
            p.setShadowLayer(4 * dp, 0, 0, 0xFF000000);
            p.setColor(on ? 0xFFFFFFFF : 0xFFA9BBC9);
            if (!on) p.setAlpha((int) (255 * fade));
            float w = p.measureText(t), room = getWidth() - x - 18 * dp;
            if (w > room) p.setTextSize(p.getTextSize() * room / w);
            c.drawText(t, x + 17 * dp, y(i) + p.getTextSize() * 0.36f, p);
            p.clearShadowLayer();
        }
    }
}
