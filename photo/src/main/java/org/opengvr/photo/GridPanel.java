package org.opengvr.photo;

import android.graphics.Color;
import android.graphics.Paint;

import org.opengvr.core.ui.UiPanel;

/** Grille de cadrage (règle des tiers), posée sur l'image de la caméra ; elle ne capte pas le pointeur. */
public class GridPanel extends UiPanel {
    /** @param format43 grille pour une image 4:3 (sinon 16:9) */
    public GridPanel(boolean format43) {
        super(1600, format43 ? 1200 : 900);
        clickThrough = true;
        headLocked = true;   // posée sur l'image de la caméra, qui suit la tête
    }

    @Override
    protected void drawBackground() {
        paint.setColor(Color.argb(150, 255, 255, 255));
        paint.setStrokeWidth(4);
        paint.setStyle(Paint.Style.STROKE);
        for (int i = 1; i < 3; i++) {
            canvas.drawLine(pxW * i / 3f, 0, pxW * i / 3f, pxH, paint);
            canvas.drawLine(0, pxH * i / 3f, pxW, pxH * i / 3f, paint);
        }
        paint.setStyle(Paint.Style.FILL);
    }
}
