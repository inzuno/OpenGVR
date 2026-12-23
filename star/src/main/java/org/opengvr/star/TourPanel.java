package org.opengvr.star;

import org.opengvr.core.ui.Icons;

import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.RectF;

import org.opengvr.core.ui.UiPanel;

import java.util.ArrayList;
import java.util.List;

/** Visite guidée : les plus beaux objets visibles maintenant, à choisir pour être guidé jusqu'à eux. */
public class TourPanel extends UiPanel {
    public static final int ID_CLOSE = 999;
    private String subtitle = "";

    public TourPanel() {
        super(1600, 1250);
    }

    /** Une ligne par objet (libellé déjà composé). */
    public synchronized void show(String subtitle, List<String> items) {
        this.subtitle = subtitle;
        List<Button> l = new ArrayList<>();
        int y = 200;
        for (int i = 0; i < items.size() && i < 9; i++) {
            l.add(new Button(i, new Rect(40, y, 1560, y + 92), items.get(i)));
            y += 104;
        }
        l.add(new Button(ID_CLOSE, new Rect(40, 1150, 1560, 1230), "Fermer"));
        setButtons(l);
        setVisible(true);
    }

    @Override
    protected void drawBackground() {
        paint.setColor(Color.argb(225, 12, 16, 34));
        canvas.drawRoundRect(new RectF(0, 0, pxW, pxH), 40, 40, paint);
    }

    @Override
    protected void drawExtra() {
        paint.setColor(Color.rgb(255, 210, 90));
        paint.setFakeBoldText(true);
        paint.setTextSize(68);
        Icons.drawText(canvas, "🌟 Visite guidée : à voir maintenant", 40, 88, paint);
        paint.setFakeBoldText(false);
        paint.setColor(Color.rgb(200, 210, 230));
        paint.setTextSize(40);
        Icons.drawText(canvas, subtitle, 40, 160, paint);
    }
}
