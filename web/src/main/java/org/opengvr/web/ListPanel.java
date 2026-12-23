package org.opengvr.web;

import org.opengvr.core.ui.Icons;

import android.graphics.Color;
import android.graphics.Rect;

import org.opengvr.core.ui.UiPanel;

import java.util.ArrayList;
import java.util.List;

/**
 * Liste de choix visée au pointeur : favoris, ou options d'une liste déroulante d'une page.
 * 8 éléments par page, flèches ‹ › pour les suivants, deux boutons d'action facultatifs.
 */
public class ListPanel extends UiPanel {
    public interface Listener {
        void onListItem(ListPanel panel, int index);

        /** Bouton d'action (0 ou 1). */
        void onListAction(ListPanel panel, int action);

        void onListClose(ListPanel panel);
    }

    private static final int PER_PAGE = 8, ROW_H = 96, STEP = 106, TOP = 110;
    private static final int ID_PREV = 100, ID_NEXT = 101, ID_CLOSE = 102, ID_ACTION0 = 103, ID_ACTION1 = 104;

    private final Listener listener;
    private String title = "";
    private List<String> items = new ArrayList<>();
    private String[] actions = new String[0];
    private int page;
    private int highlighted = -1;

    public ListPanel(Listener listener) {
        super(1400, 1200);
        this.listener = listener;
    }

    /** Affiche une liste (n'importe quel thread). actions : 0 à 2 libellés de boutons. */
    public synchronized void show(String title, List<String> items, int highlighted, String... actions) {
        this.title = title;
        this.items = new ArrayList<>(items);
        this.actions = actions;
        this.highlighted = highlighted;
        page = highlighted > 0 ? highlighted / PER_PAGE : 0;
        rebuild();
        setVisible(true);
    }

    private int pages() {
        return Math.max(1, (items.size() + PER_PAGE - 1) / PER_PAGE);
    }

    private void rebuild() {
        List<Button> l = new ArrayList<>();
        for (int i = 0; i < PER_PAGE; i++) {
            int idx = page * PER_PAGE + i;
            if (idx >= items.size()) {
                break;
            }
            Button b = new Button(idx, new Rect(30, TOP + i * STEP, 1370, TOP + i * STEP + ROW_H), items.get(idx));
            b.active = idx == highlighted;
            l.add(b);
        }
        int y = TOP + PER_PAGE * STEP + 10;
        if (pages() > 1) {
            l.add(new Button(ID_PREV, new Rect(30, y, 230, y + ROW_H), "‹"));
            l.add(new Button(ID_NEXT, new Rect(250, y, 450, y + ROW_H), "›"));
        }
        int x = 470;
        for (int a = 0; a < actions.length && a < 2; a++) {
            l.add(new Button(a == 0 ? ID_ACTION0 : ID_ACTION1, new Rect(x, y, x + 300, y + ROW_H), actions[a]));
            x += 320;
        }
        l.add(new Button(ID_CLOSE, new Rect(1130, y, 1370, y + ROW_H), "Fermer"));
        setButtons(l);
    }

    @Override
    protected void drawExtra() {
        paint.setColor(Color.WHITE);
        paint.setTextSize(56);
        paint.setFakeBoldText(true);
        String t = title + (pages() > 1 ? "  (" + (page + 1) + "/" + pages() + ")" : "");
        Icons.drawText(canvas, t, 30, 76, paint);
        paint.setFakeBoldText(false);
        if (items.isEmpty()) {
            paint.setTextSize(44);
            paint.setColor(Color.rgb(170, 200, 255));
            Icons.drawText(canvas, "(vide)", 30, TOP + 60, paint);
        }
    }

    public synchronized void press(int id) {
        switch (id) {
            case NONE:
                return;
            case ID_PREV:
                page = (page - 1 + pages()) % pages();
                rebuild();
                return;
            case ID_NEXT:
                page = (page + 1) % pages();
                rebuild();
                return;
            case ID_CLOSE:
                listener.onListClose(this);
                return;
            case ID_ACTION0:
                listener.onListAction(this, 0);
                return;
            case ID_ACTION1:
                listener.onListAction(this, 1);
                return;
            default:
                if (id >= 0 && id < items.size()) {
                    listener.onListItem(this, id);
                }
        }
    }
}
