package org.opengvr.photo;

import org.opengvr.core.ui.Icons;

import android.graphics.Color;
import android.graphics.Rect;

import org.opengvr.core.VrSettings;
import org.opengvr.core.ui.UiPanel;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Paramètres de PhotoGVR : format et résolution photo, vidéo, minuteur, grille, fond. */
public class PhotoSettingsPanel extends UiPanel {
    public interface Listener {
        /** Un réglage a changé (id de la rangée, sens -1/+1). */
        void onPhotoSetting(int row, int dir);

        void onPhotoSettingsClose();
    }

    public static final int ROW_FORMAT = 0, ROW_PHOTO = 1, ROW_VIDEO = 2, ROW_TIMER = 3,
            ROW_GRID = 4, ROW_STAB = 5, ROW_BG = 6;
    private static final String[] LABELS = {"Format photo", "Résolution photo", "Qualité vidéo",
            "Minuteur", "Grille", "Stabilisation vidéo", "Fond"};
    private static final int ID_CLOSE = 999;
    private static final int ROW_H = 92, STEP = 102, TOP = 100, LABEL_W = 520, BTN_W = 130, VALUE_W = 360;

    private final Listener listener;
    private final String[] values = new String[LABELS.length];

    public PhotoSettingsPanel(Listener listener) {
        super(1200, 980);
        this.listener = listener;
        rebuild();
    }

    /** Met à jour les valeurs affichées. */
    public void setValues(String[] v) {
        System.arraycopy(v, 0, values, 0, values.length);
        invalidate();
    }

    private static int y(int row) {
        return TOP + row * STEP;
    }

    private void rebuild() {
        List<Button> l = new ArrayList<>();
        int x0 = 30 + LABEL_W;
        for (int r = 0; r < LABELS.length; r++) {
            l.add(new Button(r * 2, new Rect(x0, y(r), x0 + BTN_W, y(r) + ROW_H), "‹"));
            int x1 = x0 + BTN_W + VALUE_W;
            l.add(new Button(r * 2 + 1, new Rect(x1, y(r), x1 + BTN_W, y(r) + ROW_H), "›"));
        }
        l.add(new Button(ID_CLOSE, new Rect(30, y(LABELS.length) + 10, 1170, y(LABELS.length) + ROW_H + 10), "Fermer"));
        setButtons(l);
    }

    @Override
    protected void drawExtra() {
        paint.setColor(Color.WHITE);
        paint.setTextSize(56);
        paint.setFakeBoldText(true);
        Icons.drawText(canvas, "Paramètres PhotoGVR", 30, 72, paint);
        paint.setFakeBoldText(false);
        paint.setTextSize(42);
        int vx = 30 + LABEL_W + BTN_W + VALUE_W / 2;
        for (int r = 0; r < LABELS.length; r++) {
            paint.setColor(Color.WHITE);
            Icons.drawText(canvas, LABELS[r], 30, y(r) + 60, paint);
            paint.setColor(Color.rgb(170, 200, 255));
            String v = values[r] == null ? "" : values[r];
            Icons.drawText(canvas, v, vx - Icons.measureText(v, paint) / 2, y(r) + 60, paint);
        }
    }

    public void press(int id) {
        if (id == ID_CLOSE) {
            listener.onPhotoSettingsClose();
        } else if (id >= 0 && id < LABELS.length * 2) {
            listener.onPhotoSetting(id / 2, id % 2 == 0 ? -1 : +1);
        }
    }

    static String meters(float m) {
        return String.format(Locale.FRANCE, "%.1f m", m);
    }

    static String bgName(VrSettings s) {
        return VrSettings.BG_NAMES[s.backgroundMode];
    }
}
