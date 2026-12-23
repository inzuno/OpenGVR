package org.opengvr.blaster;

import org.opengvr.core.ui.Icons;

import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.RectF;

import org.opengvr.core.ui.UiPanel;

import java.util.ArrayList;
import java.util.List;

/** Choix d'une destination de la visite : onglets « Système solaire » et « Étoiles et galaxie ». */
public class DestPanel extends UiPanel {
    public static final int ID_TAB_SOLAR = 1000, ID_TAB_STARS = 1001, ID_MENU = 1002;
    private boolean stars;

    public DestPanel() {
        super(1600, 1080);
        rebuild();
    }

    public void showTab(boolean starsTab) {
        stars = starsTab;
        rebuild();
        setVisible(true);
    }

    private void rebuild() {
        List<Button> l = new ArrayList<>();
        Button a = new Button(ID_TAB_SOLAR, new Rect(40, 120, 790, 210), "Système solaire");
        Button b = new Button(ID_TAB_STARS, new Rect(810, 120, 1560, 210), "Étoiles et galaxie");
        a.active = !stars;
        b.active = stars;
        l.add(a);
        l.add(b);
        int first = stars ? Destinations.SOLAR_COUNT : 0;
        int last = stars ? Destinations.ALL.length : Destinations.SOLAR_COUNT;
        int cols = 3, w = 490, h = 92, gap = 15, x0 = 40, y0 = 235;
        for (int i = first; i < last; i++) {
            int k = i - first, cx = k % cols, cy = k / cols;
            int x = x0 + cx * (w + gap), y = y0 + cy * (h + 12);
            l.add(new Button(i, new Rect(x, y, x + w, y + h), Destinations.ALL[i].name));
        }
        l.add(new Button(ID_MENU, new Rect(40, 980, 1560, 1060), "⌂ Menu principal"));
        setButtons(l);
    }

    public boolean starsTab() {
        return stars;
    }

    @Override
    protected void drawBackground() {
        paint.setColor(Color.argb(225, 12, 16, 34));
        canvas.drawRoundRect(new RectF(0, 0, pxW, pxH), 40, 40, paint);
    }

    @Override
    protected void drawExtra() {
        paint.setColor(Color.rgb(140, 190, 255));
        paint.setFakeBoldText(true);
        paint.setTextSize(68);
        Icons.drawText(canvas, "🌌 Visite : choisissez une destination", 40, 88, paint);
        paint.setFakeBoldText(false);
    }
}
