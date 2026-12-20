package org.opengvr.core.ui;

import android.graphics.Color;
import android.graphics.Rect;

import org.opengvr.core.VrSettings;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Réglages de l'écran virtuel pendant le stream : taille (zoom), distance, écran incurvé,
 * recentrer, quitter. Les changements sont signalés au Listener, qui les applique.
 */
public class SettingsPanel extends UiPanel {
    public interface Listener {
        void onSettingsChanged(VrSettings s);

        void onSettingsRecenter();

        void onSettingsQuit();

        void onSettingsClose();
    }

    private static final int ID_SIZE_MINUS = 1, ID_SIZE_PLUS = 2, ID_DIST_MINUS = 3, ID_DIST_PLUS = 4,
            ID_CURVED = 5, ID_RECENTER = 6, ID_QUIT = 7, ID_CLOSE = 8, ID_DRIFT_MINUS = 9, ID_DRIFT_PLUS = 10;
    private static final int ROW_H = 120, LABEL_W = 560, BTN_W = 150;

    private final Listener listener;
    private VrSettings settings;

    public SettingsPanel(VrSettings settings, Listener listener) {
        super(1200, 890);
        this.settings = settings;
        this.listener = listener;
        rebuild();
    }

    public void setSettings(VrSettings s) {
        settings = s;
        rebuild();
    }

    private void rebuild() {
        List<Button> l = new ArrayList<>();
        int x0 = 30 + LABEL_W;
        l.add(new Button(ID_SIZE_MINUS, row(x0, 0), "−"));
        l.add(new Button(ID_SIZE_PLUS, row(x0 + BTN_W + 230, 0), "+"));
        l.add(new Button(ID_DIST_MINUS, row(x0, 1), "−"));
        l.add(new Button(ID_DIST_PLUS, row(x0 + BTN_W + 230, 1), "+"));
        Button curved = new Button(ID_CURVED, new Rect(x0, y(2), x0 + 2 * BTN_W + 230, y(2) + ROW_H - 16),
                settings.curvedScreen ? "Incurvé : oui" : "Incurvé : non");
        curved.active = settings.curvedScreen;
        l.add(curved);
        l.add(new Button(ID_DRIFT_MINUS, row(x0, 3), "−"));
        l.add(new Button(ID_DRIFT_PLUS, row(x0 + BTN_W + 230, 3), "+"));
        l.add(new Button(ID_RECENTER, new Rect(30, y(4), 590, y(4) + ROW_H - 16), "Recentrer la vue"));
        l.add(new Button(ID_QUIT, new Rect(610, y(4), 1170, y(4) + ROW_H - 16), "Quitter le stream"));
        l.add(new Button(ID_CLOSE, new Rect(30, y(5) + 10, 1170, y(5) + ROW_H), "Fermer"));
        setButtons(l);
    }

    private static int y(int row) {
        return 110 + row * (ROW_H + 10);
    }

    private static Rect row(int x, int row) {
        return new Rect(x, y(row), x + BTN_W, y(row) + ROW_H - 16);
    }

    @Override
    protected void drawExtra() {
        paint.setColor(Color.WHITE);
        paint.setTextSize(60);
        paint.setFakeBoldText(true);
        canvas.drawText("Réglages de l'écran", 30, 80, paint);
        paint.setFakeBoldText(false);
        paint.setTextSize(50);
        canvas.drawText("Taille (zoom)", 30, y(0) + 70, paint);
        canvas.drawText("Distance", 30, y(1) + 70, paint);
        canvas.drawText("Forme", 30, y(2) + 70, paint);
        canvas.drawText("Dérive manette", 30, y(3) + 70, paint);
        paint.setColor(Color.rgb(170, 200, 255));
        int vx = 30 + LABEL_W + BTN_W + 115;
        drawCentered(String.format(Locale.FRANCE, "%.1f m", settings.screenWidth), vx, y(0) + 70);
        drawCentered(String.format(Locale.FRANCE, "%.1f m", settings.screenDistance), vx, y(1) + 70);
        drawCentered(String.format(Locale.FRANCE, "%+.1f °/s", settings.controllerDrift), vx, y(3) + 70);
    }

    private void drawCentered(String s, int cx, int baseline) {
        canvas.drawText(s, cx - paint.measureText(s) / 2, baseline, paint);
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
            case ID_RECENTER: listener.onSettingsRecenter(); return;
            case ID_QUIT: listener.onSettingsQuit(); return;
            case ID_CLOSE: listener.onSettingsClose(); return;
            default: return;
        }
        rebuild();
        listener.onSettingsChanged(settings);
    }
}
