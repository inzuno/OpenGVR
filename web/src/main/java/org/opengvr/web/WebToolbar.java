package org.opengvr.web;

import android.graphics.Rect;

import org.opengvr.core.ui.UiPanel;

import java.util.ArrayList;
import java.util.List;

/** Barre sous la page : précédent, suivant, recharger, adresse, favoris, clavier, mode, réglages, quitter. */
public class WebToolbar extends UiPanel {
    public static final int ID_BACK = 1, ID_FORWARD = 2, ID_RELOAD = 3, ID_ADDRESS = 4, ID_BOOKMARKS = 5,
            ID_KEYBOARD = 6, ID_MODE = 7, ID_SETTINGS = 8, ID_QUIT = 9;

    private final Button back, forward, reload, address, mode;

    public WebToolbar() {
        super(2400, 150);
        int y0 = 16, y1 = 134;
        back = new Button(ID_BACK, new Rect(16, y0, 156, y1), "‹");
        forward = new Button(ID_FORWARD, new Rect(168, y0, 308, y1), "›");
        reload = new Button(ID_RELOAD, new Rect(320, y0, 460, y1), "⟳");
        address = new Button(ID_ADDRESS, new Rect(472, y0, 1452, y1), "");
        Button bookmarks = new Button(ID_BOOKMARKS, new Rect(1464, y0, 1664, y1), "★ Favoris");
        Button keyboard = new Button(ID_KEYBOARD, new Rect(1676, y0, 1856, y1), "⌨ Clavier");
        mode = new Button(ID_MODE, new Rect(1868, y0, 2048, y1), "🖥 Ordi");
        Button settings = new Button(ID_SETTINGS, new Rect(2060, y0, 2224, y1), "⚙");
        Button quit = new Button(ID_QUIT, new Rect(2236, y0, 2384, y1), "✕");
        List<Button> l = new ArrayList<>();
        l.add(back);
        l.add(forward);
        l.add(reload);
        l.add(address);
        l.add(bookmarks);
        l.add(keyboard);
        l.add(mode);
        l.add(settings);
        l.add(quit);
        setButtons(l);
    }

    /** Texte de la zone d'adresse (titre de la page, adresse, ou saisie en cours). */
    public synchronized void setAddress(String text, boolean editing) {
        String t = text == null ? "" : text;
        if (t.length() > 60) {
            t = t.substring(0, 58) + "…";
        }
        address.label = t;
        address.active = editing;
        invalidate();
    }

    public synchronized void setNavigation(boolean canBack, boolean canForward, boolean loading) {
        back.label = canBack ? "‹" : "·";
        forward.label = canForward ? "›" : "·";
        reload.label = loading ? "✕" : "⟳";
        invalidate();
    }

    public synchronized void setDesktop(boolean desktop) {
        mode.label = desktop ? "🖥 Ordi" : "📱 Mobile";
        invalidate();
    }
}
