package org.opengvr.core.ui;

import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.RectF;

import org.opengvr.core.VrSettings;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Réglages de l'écran virtuel pendant le stream : taille (zoom), distance, forme, dérive de
 * la manette, fond de la scène (noir, gris, blanc, couleur R/V/B, réalité augmentée, sol
 * quadrillé), recentrer, quitter. Les changements sont signalés au Listener, qui les applique.
 */
public class SettingsPanel extends UiPanel {
    public interface Listener {
        void onSettingsChanged(VrSettings s);

        void onSettingsRecenter();

        void onSettingsQuit();

        void onSettingsClose();
    }

    private static final int ID_SIZE_MINUS = 1, ID_SIZE_PLUS = 2, ID_DIST_MINUS = 3, ID_DIST_PLUS = 4,
            ID_CURVED = 5, ID_RECENTER = 6, ID_QUIT = 7, ID_CLOSE = 8, ID_DRIFT_MINUS = 9, ID_DRIFT_PLUS = 10,
            ID_BG_PREV = 11, ID_BG_NEXT = 12, ID_R_MINUS = 13, ID_R_PLUS = 14, ID_G_MINUS = 15, ID_G_PLUS = 16,
            ID_B_MINUS = 17, ID_B_PLUS = 18;

    private static final int ROW_H = 96, ROW_STEP = 106, TOP = 100, LABEL_W = 520, BTN_W = 140, VALUE_W = 270;
    /** Ordre de défilement des fonds avec ‹ › (noir d'abord, le quadrillage en dernier). */
    private static final int[] BG_ORDER = {VrSettings.BG_BLACK, VrSettings.BG_GREY, VrSettings.BG_WHITE,
            VrSettings.BG_COLOR, VrSettings.BG_CAMERA, VrSettings.BG_GRID};

    private final Listener listener;
    private VrSettings settings;

    public SettingsPanel(VrSettings settings, Listener listener) {
        super(1200, 1200);
        this.settings = settings;
        this.listener = listener;
        rebuild();
    }

    public void setSettings(VrSettings s) {
        settings = s;
        rebuild();
    }

    private static int y(int row) {
        return TOP + row * ROW_STEP;
    }

    /** Boutons − et + d'une rangée, valeur affichée entre les deux. */
    private void minusPlus(List<Button> l, int row, int idMinus, int idPlus, String minus, String plus) {
        int x0 = 30 + LABEL_W;
        l.add(new Button(idMinus, new Rect(x0, y(row), x0 + BTN_W, y(row) + ROW_H), minus));
        int x1 = x0 + BTN_W + VALUE_W;
        l.add(new Button(idPlus, new Rect(x1, y(row), x1 + BTN_W, y(row) + ROW_H), plus));
    }

    private void rebuild() {
        List<Button> l = new ArrayList<>();
        minusPlus(l, 0, ID_SIZE_MINUS, ID_SIZE_PLUS, "−", "+");
        minusPlus(l, 1, ID_DIST_MINUS, ID_DIST_PLUS, "−", "+");
        int x0 = 30 + LABEL_W;
        Button curved = new Button(ID_CURVED, new Rect(x0, y(2), x0 + 2 * BTN_W + VALUE_W, y(2) + ROW_H),
                settings.curvedScreen ? "Incurvé : oui" : "Incurvé : non");
        curved.active = settings.curvedScreen;
        l.add(curved);
        minusPlus(l, 3, ID_DRIFT_MINUS, ID_DRIFT_PLUS, "−", "+");
        minusPlus(l, 4, ID_BG_PREV, ID_BG_NEXT, "‹", "›");
        if (settings.backgroundMode == VrSettings.BG_COLOR) {
            minusPlus(l, 5, ID_R_MINUS, ID_R_PLUS, "−", "+");
            minusPlus(l, 6, ID_G_MINUS, ID_G_PLUS, "−", "+");
            minusPlus(l, 7, ID_B_MINUS, ID_B_PLUS, "−", "+");
        }
        l.add(new Button(ID_RECENTER, new Rect(30, y(8), 590, y(8) + ROW_H), "Recentrer la vue"));
        l.add(new Button(ID_QUIT, new Rect(610, y(8), 1170, y(8) + ROW_H), quitLabel));
        l.add(new Button(ID_CLOSE, new Rect(30, y(9) + 10, 1170, y(9) + ROW_H + 10), "Fermer"));
        setButtons(l);
    }

    @Override
    protected void drawExtra() {
        paint.setColor(Color.WHITE);
        paint.setTextSize(56);
        paint.setFakeBoldText(true);
        Icons.drawText(canvas, "Réglages", 30, 72, paint);
        paint.setFakeBoldText(false);
        paint.setTextSize(44);
        String[] labels = {"Taille (zoom)", "Distance", "Forme", "Dérive manette", "Fond"};
        for (int i = 0; i < labels.length; i++) {
            Icons.drawText(canvas, labels[i], 30, y(i) + 62, paint);
        }
        boolean color = settings.backgroundMode == VrSettings.BG_COLOR;
        if (color) {
            Icons.drawText(canvas, "   Rouge", 30, y(5) + 62, paint);
            Icons.drawText(canvas, "   Vert", 30, y(6) + 62, paint);
            Icons.drawText(canvas, "   Bleu", 30, y(7) + 62, paint);
        }
        paint.setColor(Color.rgb(170, 200, 255));
        int vx = 30 + LABEL_W + BTN_W + VALUE_W / 2;
        drawCentered(String.format(Locale.FRANCE, "%.1f m", settings.screenWidth), vx, y(0) + 62);
        drawCentered(String.format(Locale.FRANCE, "%.1f m", settings.screenDistance), vx, y(1) + 62);
        drawCentered(String.format(Locale.FRANCE, "%+.1f °/s", settings.controllerDrift), vx, y(3) + 62);
        paint.setTextSize(36);
        drawCentered(backgroundName(), vx, y(4) + 60);
        paint.setTextSize(44);
        if (color) {
            int c = settings.backgroundColor;
            drawCentered(Integer.toString((c >> 16) & 255), vx, y(5) + 62);
            drawCentered(Integer.toString((c >> 8) & 255), vx, y(6) + 62);
            drawCentered(Integer.toString(c & 255), vx, y(7) + 62);
            // Aperçu de la couleur
            paint.setColor(0xFF000000 | c);
            int sx = 30 + LABEL_W + 2 * BTN_W + VALUE_W + 20;
            canvas.drawRoundRect(new RectF(sx, y(5), 1170, y(7) + ROW_H), 20, 20, paint);
        }
    }

    private void drawCentered(String s, int cx, int baseline) {
        Icons.drawText(canvas, s, cx - Icons.measureText(s, paint) / 2, baseline, paint);
    }

    private static int channel(int color, int shift, int delta) {
        int v = Math.max(0, Math.min(255, ((color >> shift) & 255) + delta));
        return (color & ~(255 << shift)) | (v << shift);
    }

    /** Objectifs du téléphone : la réalité augmentée défile avec chacun (0,6×, 1×, 3×...). */
    private java.util.List<org.opengvr.core.CameraLenses.Lens> lenses = new java.util.ArrayList<>();

    private String quitLabel = "Quitter le stream";

    /** Libellé du bouton « quitter » (par défaut celui de MoonlightGVR). */
    public void setQuitLabel(String label) {
        quitLabel = label;
        rebuild();
    }

    public void setLenses(java.util.List<org.opengvr.core.CameraLenses.Lens> l) {
        lenses = l;
        invalidate();
    }

    /** Fonds dans l'ordre de défilement : {mode, objectif} (objectif -1 hors réalité augmentée). */
    private java.util.List<int[]> backgrounds() {
        java.util.List<int[]> out = new java.util.ArrayList<>();
        for (int m : BG_ORDER) {
            if (m == VrSettings.BG_CAMERA && lenses.size() > 1) {
                for (org.opengvr.core.CameraLenses.Lens lens : lenses) {
                    out.add(new int[]{m, lens.kind});
                }
            } else {
                out.add(new int[]{m, m == VrSettings.BG_CAMERA ? org.opengvr.core.CameraLenses.MAIN : -1});
            }
        }
        return out;
    }

    private String backgroundName() {
        String n = VrSettings.BG_NAMES[settings.backgroundMode];
        if (settings.backgroundMode == VrSettings.BG_CAMERA && lenses.size() > 1) {
            n += " " + org.opengvr.core.CameraLenses.find(lenses, settings.cameraLens).label();
        }
        return n;
    }

    private void cycleBackground(int dir) {
        java.util.List<int[]> b = backgrounds();
        int i = 0;
        for (int k = 0; k < b.size(); k++) {
            if (b.get(k)[0] == settings.backgroundMode
                    && (b.get(k)[1] < 0 || b.get(k)[1] == settings.cameraLens || lenses.size() <= 1)) {
                i = k;
                break;
            }
        }
        int[] next = b.get((i + dir + b.size()) % b.size());
        settings.backgroundMode = next[0];
        if (next[1] >= 0) {
            settings.cameraLens = next[1];
        }
    }

    public void press(int id) {
        switch (id) {
            case ID_SIZE_MINUS: settings.screenWidth = Math.max(1f, settings.screenWidth - 0.25f); break;
            case ID_SIZE_PLUS: settings.screenWidth = Math.min(12f, settings.screenWidth + 0.25f); break;
            case ID_DIST_MINUS: settings.screenDistance = Math.max(1f, settings.screenDistance - 0.25f); break;
            case ID_DIST_PLUS: settings.screenDistance = Math.min(10f, settings.screenDistance + 0.25f); break;
            case ID_CURVED: settings.curvedScreen = !settings.curvedScreen; break;
            // + : fait tourner le pointeur vers la gauche (compense une dérive vers la droite)
            case ID_DRIFT_MINUS: settings.controllerDrift = Math.round((settings.controllerDrift - 0.2f) * 10) / 10f; break;
            case ID_DRIFT_PLUS: settings.controllerDrift = Math.round((settings.controllerDrift + 0.2f) * 10) / 10f; break;
            case ID_BG_PREV: cycleBackground(-1); break;
            case ID_BG_NEXT: cycleBackground(+1); break;
            case ID_R_MINUS: settings.backgroundColor = channel(settings.backgroundColor, 16, -16); break;
            case ID_R_PLUS: settings.backgroundColor = channel(settings.backgroundColor, 16, +16); break;
            case ID_G_MINUS: settings.backgroundColor = channel(settings.backgroundColor, 8, -16); break;
            case ID_G_PLUS: settings.backgroundColor = channel(settings.backgroundColor, 8, +16); break;
            case ID_B_MINUS: settings.backgroundColor = channel(settings.backgroundColor, 0, -16); break;
            case ID_B_PLUS: settings.backgroundColor = channel(settings.backgroundColor, 0, +16); break;
            case ID_RECENTER: listener.onSettingsRecenter(); return;
            case ID_QUIT: listener.onSettingsQuit(); return;
            case ID_CLOSE: listener.onSettingsClose(); return;
            default: return;
        }
        rebuild();
        listener.onSettingsChanged(settings);
    }
}
