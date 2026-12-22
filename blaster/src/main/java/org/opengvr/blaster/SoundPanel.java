package org.opengvr.blaster;

import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.RectF;

import org.opengvr.core.ui.UiPanel;

import java.util.ArrayList;
import java.util.List;

/** Réglage du son : volume du guidage, des effets et des annonces (0 à 100 %). */
public class SoundPanel extends UiPanel {
    public interface Listener {
        /** Un volume a changé (rangée 0 guidage, 1 effets, 2 annonces ; sens -1 / +1). */
        void onVolume(int row, int dir);

        void onSoundClose();
    }

    public static final int GUIDE = 0, EFFECTS = 1, ANNOUNCE = 2;
    private static final String[] LABELS = {"Guidage (directions)", "Effets (tirs, explosions)", "Annonces (vaisseaux...)"};
    private static final int ID_CLOSE = 99;
    private final Listener listener;
    private final int[] values = {100, 100, 100};

    public SoundPanel(Listener listener) {
        super(1400, 700);
        this.listener = listener;
        List<Button> l = new ArrayList<>();
        for (int r = 0; r < 3; r++) {
            int y = 150 + r * 150;
            l.add(new Button(r * 2, new Rect(760, y, 900, y + 110), "−"));
            l.add(new Button(r * 2 + 1, new Rect(1200, y, 1340, y + 110), "+"));
        }
        l.add(new Button(ID_CLOSE, new Rect(60, 600, 1340, 690), "Fermer"));
        setButtons(l);
    }

    public void setValues(int guide, int effects, int announce) {
        values[0] = guide;
        values[1] = effects;
        values[2] = announce;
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
        canvas.drawText("🔊 Son", 60, 100, paint);
        paint.setFakeBoldText(false);
        for (int r = 0; r < 3; r++) {
            int y = 150 + r * 150;
            paint.setColor(Color.WHITE);
            paint.setTextSize(46);
            canvas.drawText(LABELS[r], 60, y + 72, paint);
            // Jauge entre les boutons
            paint.setColor(Color.argb(200, 40, 40, 55));
            canvas.drawRoundRect(new RectF(920, y + 30, 1180, y + 80), 18, 18, paint);
            paint.setColor(Color.rgb(90, 170, 255));
            canvas.drawRoundRect(new RectF(920, y + 30, 920 + 260 * values[r] / 100f, y + 80), 18, 18, paint);
            paint.setColor(Color.WHITE);
            paint.setTextSize(38);
            String v = values[r] + " %";
            canvas.drawText(v, 1050 - paint.measureText(v) / 2, y + 68, paint);
        }
    }

    public void press(int id) {
        if (id == ID_CLOSE) {
            listener.onSoundClose();
        } else if (id >= 0 && id < 6) {
            listener.onVolume(id / 2, id % 2 == 0 ? -1 : 1);
        }
    }
}
