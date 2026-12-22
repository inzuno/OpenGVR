package org.opengvr.blaster;

import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;

import org.opengvr.core.ui.UiPanel;

/**
 * Radar 360° vu de dessus (le haut = devant le regard) : ennemis, tirs, bonus, station.
 * Un petit triangle indique si la cible est au-dessus (pointe en haut) ou en dessous.
 */
public class RadarPanel extends UiPanel {
    private static final float RANGE = 20f;
    private float[] pts = new float[0];

    public RadarPanel() {
        super(600, 600);
        clickThrough = true;
    }

    public void set(float[] p) {
        pts = p;
        invalidate();
    }

    @Override
    protected void drawBackground() {
        float c = pxW / 2f, r = c - 10;
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.argb(170, 5, 20, 15));
        canvas.drawCircle(c, c, r, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(3);
        paint.setColor(Color.argb(200, 60, 220, 120));
        canvas.drawCircle(c, c, r, paint);
        canvas.drawCircle(c, c, r * 0.5f, paint);
        canvas.drawLine(c, 10, c, pxH - 10, paint);
        canvas.drawLine(10, c, pxW - 10, c, paint);
        // Champ de vision (cône vers le haut)
        paint.setColor(Color.argb(120, 60, 220, 120));
        canvas.drawLine(c, c, c - r * 0.6f, c - r * 0.8f, paint);
        canvas.drawLine(c, c, c + r * 0.6f, c - r * 0.8f, paint);
        paint.setStyle(Paint.Style.FILL);
    }

    @Override
    protected void drawExtra() {
        float c = pxW / 2f, r = c - 24;
        float[] p = pts;
        for (int i = 0; i + 3 < p.length; i += 4) {
            float x = p[i], z = p[i + 1], y = p[i + 2];
            int type = (int) p[i + 3];
            float d = (float) Math.sqrt(x * x + z * z);
            float k = Math.min(1f, d / RANGE) / Math.max(0.001f, d);
            float sx = c + x * k * r, sy = c - z * k * r;
            int col;
            float size;
            switch (type) {
                case 2: col = Color.rgb(230, 70, 230); size = 22; break;   // vaisseau lourd
                case 3: col = Color.rgb(120, 200, 255); size = 9; break;   // satellite
                case 4: col = Color.rgb(230, 140, 50); size = 13; break;   // météorite
                case 5: col = Color.rgb(255, 160, 60); size = 6; break;    // tir ennemi
                case 6: col = Color.rgb(80, 255, 120); size = 10; break;   // bonus / caisse
                case 7: col = Color.rgb(90, 170, 255); size = 16; break;   // station
                default: col = Color.rgb(255, 60, 50); size = 12; break;   // ennemi
            }
            paint.setColor(col);
            canvas.drawCircle(sx, sy, size, paint);
            // Au-dessus / en dessous
            if (Math.abs(y) > 1.5f && type != 5) {
                Path t = new Path();
                float o = size + 8, h = 9;
                if (y > 0) {
                    t.moveTo(sx, sy - o - h);
                    t.lineTo(sx - h, sy - o);
                    t.lineTo(sx + h, sy - o);
                } else {
                    t.moveTo(sx, sy + o + h);
                    t.lineTo(sx - h, sy + o);
                    t.lineTo(sx + h, sy + o);
                }
                t.close();
                canvas.drawPath(t, paint);
            }
        }
        // Le joueur au centre
        paint.setColor(Color.WHITE);
        canvas.drawCircle(c, c, 8, paint);
    }
}
