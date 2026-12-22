package org.opengvr.blaster;

import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.RectF;

import org.opengvr.core.ui.UiPanel;

import java.util.ArrayList;
import java.util.List;

/** Panneau de menu : titre, quelques lignes de texte et des boutons (visés au pointeur). */
public class MessagePanel extends UiPanel {
    private String title = "";
    private String[] lines = new String[0];
    private int accent = Color.rgb(90, 170, 255);

    public MessagePanel() {
        super(1400, 900);
    }

    /** Contenu (n'importe quel thread) ; boutons numérotés 0, 1, 2... */
    public synchronized void show(String title, int accent, String[] lines, String... buttons) {
        this.title = title;
        this.lines = lines;
        this.accent = accent;
        List<Button> l = new ArrayList<>();
        int w = 1240, h = 110, y = 900 - 30 - buttons.length * (h + 18);
        for (int i = 0; i < buttons.length; i++) {
            l.add(new Button(i, new Rect(80, y, 80 + w, y + h), buttons[i]));
            y += h + 18;
        }
        setButtons(l);
        setVisible(true);
    }

    @Override
    protected void drawBackground() {
        paint.setColor(Color.argb(225, 12, 16, 34));
        canvas.drawRoundRect(new RectF(0, 0, pxW, pxH), 40, 40, paint);
        paint.setColor(accent);
        canvas.drawRoundRect(new RectF(0, 0, pxW, 14), 7, 7, paint);
    }

    @Override
    protected void drawExtra() {
        paint.setColor(accent);
        paint.setFakeBoldText(true);
        paint.setTextSize(84);
        canvas.drawText(title, (pxW - paint.measureText(title)) / 2, 120, paint);
        paint.setFakeBoldText(false);
        paint.setColor(Color.WHITE);
        paint.setTextSize(46);
        int y = 205;
        for (String l : lines) {
            for (String part : wrap(l, pxW - 120)) {
                canvas.drawText(part, (pxW - paint.measureText(part)) / 2, y, paint);
                y += 60;
            }
        }
    }

    private List<String> wrap(String text, float max) {
        List<String> out = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        for (String w : text.split(" ")) {
            String t = cur.length() == 0 ? w : cur + " " + w;
            if (paint.measureText(t) > max && cur.length() > 0) {
                out.add(cur.toString());
                cur = new StringBuilder(w);
            } else {
                cur = new StringBuilder(t);
            }
        }
        if (cur.length() > 0) {
            out.add(cur.toString());
        }
        return out;
    }
}
