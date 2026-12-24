package org.opengvr.star;

import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;

import org.opengvr.core.ui.UiPanel;

/** Guidage vers l'astre recherché : chevron « › » (au bord de la vue) ou cercle autour de l'astre. */
public class GuidePanel extends UiPanel {
    private final boolean ring;

    public GuidePanel(boolean ring) {
        super(256, 256);
        this.ring = ring;
        clickThrough = true;
    }

    @Override
    protected void drawBackground() {
    }

    @Override
    protected void drawExtra() {
        paint.setAntiAlias(true);
        if (ring) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(9);
            paint.setColor(Color.argb(170, 0, 10, 25));
            canvas.drawCircle(128, 128, 100, paint);
            paint.setStrokeWidth(4.5f);
            paint.setColor(Color.rgb(255, 210, 90));
            canvas.drawCircle(128, 128, 100, paint);
        } else {
            // Chevron qui pointe vers la droite (+x) ; la scène le fait tourner vers l'astre
            Path p = new Path();
            p.moveTo(60, 30);
            p.lineTo(200, 128);
            p.lineTo(60, 226);
            p.lineTo(100, 128);
            p.close();
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(18);
            paint.setColor(Color.argb(200, 0, 10, 25));
            canvas.drawPath(p, paint);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.rgb(255, 210, 90));
            canvas.drawPath(p, paint);
        }
        paint.setStyle(Paint.Style.FILL);
    }
}
