package org.opengvr.core.ui;

import android.graphics.Rect;

import java.util.Arrays;

/** Petite barre sous l'écran virtuel : boutons « Clavier » et « Réglages ». */
public class ToolbarPanel extends UiPanel {
    public static final int ID_KEYBOARD = 1, ID_SETTINGS = 2;

    public ToolbarPanel() {
        super(640, 140);
        setButtons(Arrays.asList(
                new Button(ID_KEYBOARD, new Rect(16, 16, 312, 124), "⌨ Clavier"),
                new Button(ID_SETTINGS, new Rect(328, 16, 624, 124), "⚙ Réglages")));
    }
}
