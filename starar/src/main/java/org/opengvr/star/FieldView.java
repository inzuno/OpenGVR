package org.opengvr.star;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

/** Cadre du montage choisi, dessiné à l'échelle au centre du ciel en direct. */
final class FieldView extends View {
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float dp;
    private float w, h;
    private boolean round;
    private String text;
    private int color;

    FieldView(Context c) {
        super(c);
        dp = getResources().getDisplayMetrics().density;
        setClickable(false);
    }

    /** Champ en degrés ; scaleX, scaleY : termes de la projection (échelle du ciel à l'écran). */
    void set(float fieldW, float fieldH, boolean round, float scaleX, float scaleY, String text, int color) {
        float nw = (float) Math.tan(Math.toRadians(Math.min(170, fieldW) / 2)) * scaleX * getWidth() / 2;
        float nh = (float) Math.tan(Math.toRadians(Math.min(170, fieldH) / 2)) * scaleY * getHeight() / 2;
        if (Math.abs(nw - w) < 0.3f && Math.abs(nh - h) < 0.3f && text.equals(this.text) && color == this.color && round == this.round) return;
        w = nw;
        h = nh;
        this.round = round;
        this.text = text;
        this.color = color;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
        if (text == null) return;
        float cx = getWidth() / 2f, cy = getHeight() / 2f;
        p.setStyle(Paint.Style.STROKE);
        p.setColor(color);
        p.setStrokeWidth(1.4f * dp);
        if (round) c.drawCircle(cx, cy, Math.max(w, dp), p);
        else c.drawRect(cx - w, cy - h, cx + w, cy + h, p);
        boolean tiny = Math.max(w, h) < 14 * dp, huge = w > cx && h > cy;
        if (tiny) {
            // Champ minuscule à cette échelle : quatre traits pour le repérer
            float a = 20 * dp, b = 30 * dp;
            c.drawLine(cx - b, cy, cx - a, cy, p);
            c.drawLine(cx + a, cy, cx + b, cy, p);
            c.drawLine(cx, cy - b, cx, cy - a, p);
            c.drawLine(cx, cy + a, cx, cy + b, p);
        }
        p.setStyle(Paint.Style.FILL);
        p.setTextAlign(Paint.Align.CENTER);
        p.setTextSize(12.5f * dp);
        p.setShadowLayer(4 * dp, 0, 0, 0xFF000000);
        String t = huge ? text + " · plus large que l'écran" : tiny ? text + " · zoomez, ou ouvrez l'aperçu" : text;
        float y = Math.min(getHeight() - 96 * dp, cy + Math.max(h, tiny ? 30 * dp : 0) + 18 * dp);
        while (p.measureText(t) > getWidth() - 16 * dp && p.getTextSize() > 8 * dp) p.setTextSize(p.getTextSize() - 0.5f * dp);
        c.drawText(t, cx, y, p);
        p.clearShadowLayer();
    }
}
