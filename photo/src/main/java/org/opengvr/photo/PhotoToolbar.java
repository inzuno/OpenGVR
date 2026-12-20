package org.opengvr.photo;

import android.graphics.Rect;

import org.opengvr.core.ui.UiPanel;

import java.util.ArrayList;
import java.util.List;

/** Barre de raccourcis sous l'aperçu : mode, déclencheur, flash, zoom, paramètres, dernière photo, quitter. */
public class PhotoToolbar extends UiPanel {
    public static final int ID_MODE = 1, ID_SHUTTER = 2, ID_FLASH = 3, ID_ZOOM_OUT = 4, ID_ZOOM_IN = 5,
            ID_SETTINGS = 6, ID_LAST = 7, ID_QUIT = 8;

    public PhotoToolbar() {
        super(2200, 150);
    }

    /** Met à jour les libellés selon l'état courant. */
    public void update(String mode, String shutter, boolean shutterActive, String flash, String zoom) {
        List<Button> l = new ArrayList<>();
        int[] widths = {300, 400, 280, 120, 200, 120, 280, 220, 200};
        String[] labels = {mode, shutter, flash, "−", zoom, "+", "⚙ Paramètres", "🖼 Dernière", "✕ Quitter"};
        int[] ids = {ID_MODE, ID_SHUTTER, ID_FLASH, ID_ZOOM_OUT, -1, ID_ZOOM_IN, ID_SETTINGS, ID_LAST, ID_QUIT};
        int gap = 14, x = 14;
        for (int i = 0; i < labels.length; i++) {
            Rect r = new Rect(x, 14, x + widths[i], 136);
            if (ids[i] >= 0) {
                Button b = new Button(ids[i], r, labels[i]);
                b.active = ids[i] == ID_SHUTTER && shutterActive;
                l.add(b);
            } else {
                // Libellé seul (niveau de zoom) : bouton non cliquable
                Button b = new Button(1000, r, labels[i]);
                l.add(b);
            }
            x += widths[i] + gap;
        }
        setButtons(l);
    }
}
