package org.opengvr.star;

import org.opengvr.core.ui.Icons;

import android.graphics.Color;
import android.graphics.Paint;

import org.opengvr.core.ui.UiPanel;

/** Point cardinal posé au-dessus de l'horizon : grande lettre lisible de loin. */
public class CardinalPanel extends UiPanel {
    private final String text;
    private final boolean major;

    public CardinalPanel(String text, boolean major) {
        super(320, 220);
        this.text = text;
        this.major = major;
        clickThrough = true;
    }

    @Override
    protected void drawBackground() {
    }

    @Override
    protected void drawExtra() {
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setFakeBoldText(major);
        paint.setTextSize(major ? 190 : 120);
        // Contour sombre puis lettre : lisible sur le ciel comme sur l'image de la caméra
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(14);
        paint.setColor(Color.argb(200, 0, 10, 25));
        Icons.drawText(canvas, text, pxW / 2f, major ? 185 : 160, paint);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(text.equals("N") ? Color.rgb(255, 110, 90) : Color.rgb(255, 225, 150));
        Icons.drawText(canvas, text, pxW / 2f, major ? 185 : 160, paint);
        paint.setTextAlign(Paint.Align.LEFT);
        paint.setFakeBoldText(false);
    }
}
