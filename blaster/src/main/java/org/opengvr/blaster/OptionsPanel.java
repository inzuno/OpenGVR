package org.opengvr.blaster;

import org.opengvr.core.ui.Icons;

import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.RectF;

import org.opengvr.core.ui.UiPanel;

import java.util.ArrayList;
import java.util.List;

/** Réglages du jeu : une rangée par réglage, avec ‹ › (ou − +) et sa valeur (jauge facultative). */
public class OptionsPanel extends UiPanel {
    public interface Listener {
        /** Un réglage a changé (rangée, sens -1 / +1). */
        void onOption(int row, int dir);

        void onOptionsClose();
    }

    private static final int ROW_H = 92, STEP = 104, TOP = 130, ID_CLOSE = 999;
    private final Listener listener;
    private final String[] labels;
    private final String[] values;
    private final float[] bars;

    public OptionsPanel(Listener listener, String... labels) {
        super(1400, TOP + labels.length * STEP + 130);
        this.listener = listener;
        this.labels = labels;
        values = new String[labels.length];
        bars = new float[labels.length];
        List<Button> l = new ArrayList<>();
        for (int r = 0; r < labels.length; r++) {
            int y = TOP + r * STEP;
            l.add(new Button(r * 2, new Rect(760, y, 880, y + ROW_H), "‹"));
            l.add(new Button(r * 2 + 1, new Rect(1220, y, 1340, y + ROW_H), "›"));
        }
        int y = TOP + labels.length * STEP + 15;
        l.add(new Button(ID_CLOSE, new Rect(60, y, 1340, y + ROW_H), "Fermer"));
        setButtons(l);
    }

    /** Valeur affichée d'une rangée ; bar = remplissage 0..1, ou -1 pour du texte seul. */
    public void setValue(int row, String value, float bar) {
        values[row] = value;
        bars[row] = bar;
        invalidate();
    }

    @Override
    protected void drawBackground() {
        paint.setColor(Color.argb(230, 12, 16, 34));
        canvas.drawRoundRect(new RectF(0, 0, pxW, pxH), 40, 40, paint);
    }

    @Override
    protected void drawExtra() {
        paint.setColor(Color.rgb(90, 170, 255));
        paint.setFakeBoldText(true);
        paint.setTextSize(72);
        Icons.drawText(canvas, "⚙ Réglages", 60, 96, paint);
        paint.setFakeBoldText(false);
        for (int r = 0; r < labels.length; r++) {
            int y = TOP + r * STEP;
            paint.setColor(Color.WHITE);
            paint.setTextSize(42);
            Icons.drawText(canvas, labels[r], 60, y + 60, paint);
            if (bars[r] >= 0) {
                paint.setColor(Color.argb(200, 40, 40, 55));
                canvas.drawRoundRect(new RectF(900, y + 22, 1200, y + 70), 18, 18, paint);
                paint.setColor(Color.rgb(90, 170, 255));
                canvas.drawRoundRect(new RectF(900, y + 22, 900 + 300 * bars[r], y + 70), 18, 18, paint);
            }
            paint.setColor(Color.WHITE);
            paint.setTextSize(38);
            String v = values[r] == null ? "" : values[r];
            Icons.drawText(canvas, v, 1050 - Icons.measureText(v, paint) / 2, y + 59, paint);
        }
    }

    public void press(int id) {
        if (id == ID_CLOSE) {
            listener.onOptionsClose();
        } else if (id >= 0 && id < labels.length * 2) {
            listener.onOption(id / 2, id % 2 == 0 ? -1 : 1);
        }
    }
}
