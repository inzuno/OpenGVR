package org.opengvr.blaster;

import org.opengvr.core.ui.Icons;

import android.graphics.Color;
import android.graphics.RectF;

import org.opengvr.core.ui.UiPanel;

/** Petite étiquette fixée au regard (nom de la constellation visée). */
public class LabelPanel extends UiPanel {
    private volatile String text = "";

    public LabelPanel() {
        super(800, 120);
        clickThrough = true;
    }

    public void setText(String t) {
        if (!t.equals(text)) {
            text = t;
            invalidate();
        }
    }

    @Override
    protected void drawBackground() {
        paint.setTextSize(64);
        float w = Icons.measureText(text, paint) + 60;
        paint.setColor(Color.argb(140, 10, 20, 45));
        canvas.drawRoundRect(new RectF((pxW - w) / 2, 10, (pxW + w) / 2, pxH - 10), 50, 50, paint);
    }

    @Override
    protected void drawExtra() {
        paint.setColor(Color.rgb(160, 200, 255));
        paint.setTextSize(64);
        Icons.drawText(canvas, text, (pxW - Icons.measureText(text, paint)) / 2, 85, paint);
    }
}
