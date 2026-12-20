package org.opengvr.core.ui;

import android.graphics.Rect;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Clavier virtuel AZERTY dans la scène VR. Les caractères sont transmis tels quels
 * (texte Unicode), ce qui évite les problèmes de disposition de clavier ; les touches
 * spéciales (Entrée, Effacer, flèches...) sont transmises en codes de touches Windows.
 */
public class VrKeyboard extends UiPanel {
    public interface Listener {
        void onKeyboardText(String text);

        /** Code de touche virtuelle Windows (VK_*). */
        void onKeyboardVirtualKey(int vk);

        void onKeyboardClose();
    }

    public static final int VK_BACK = 0x08, VK_TAB = 0x09, VK_RETURN = 0x0D, VK_ESCAPE = 0x1B,
            VK_LEFT = 0x25, VK_UP = 0x26, VK_RIGHT = 0x27, VK_DOWN = 0x28, VK_DELETE = 0x2E, VK_LWIN = 0x5B;

    private static final int ID_SHIFT = 1000, ID_LAYER = 1001, ID_CLOSE = 1002, ID_SPACE = 1003;

    private static final String[][] LETTERS = {
            {"a", "z", "e", "r", "t", "y", "u", "i", "o", "p"},
            {"q", "s", "d", "f", "g", "h", "j", "k", "l", "m"},
            {"w", "x", "c", "v", "b", "n", "'", "é", "è", "à"},
    };
    private static final String[][] SYMBOLS = {
            {"1", "2", "3", "4", "5", "6", "7", "8", "9", "0"},
            {"@", "#", "€", "&", "*", "-", "+", "=", "(", ")"},
            {"!", "\"", ":", ";", "/", "?", "_", "%", "ç", "ù"},
    };

    private final Listener listener;
    private boolean shift, symbols;
    private final Map<Integer, String> texts = new HashMap<>();
    private final Map<Integer, Integer> vks = new HashMap<>();

    public VrKeyboard(Listener listener) {
        super(2000, 800);
        this.listener = listener;
        rebuild();
    }

    private void rebuild() {
        List<Button> list = new ArrayList<>();
        texts.clear();
        vks.clear();
        int margin = 30, gap = 14, rows = 5;
        int rowH = (pxH - 2 * margin - (rows - 1) * gap) / rows;
        int id = 1;

        // Rangée 0 : touches spéciales
        String[] specLabels = {"Échap", "Tab", "◀", "▲", "▼", "▶", "Suppr", "Win"};
        int[] specVk = {VK_ESCAPE, VK_TAB, VK_LEFT, VK_UP, VK_DOWN, VK_RIGHT, VK_DELETE, VK_LWIN};
        int y = margin;
        int w = (pxW - 2 * margin - (specLabels.length - 1) * gap) / specLabels.length;
        for (int i = 0; i < specLabels.length; i++) {
            int x = margin + i * (w + gap);
            vks.put(id, specVk[i]);
            list.add(new Button(id++, new Rect(x, y, x + w, y + rowH), specLabels[i]));
        }

        // Rangées 1 à 3 : caractères
        String[][] layer = symbols ? SYMBOLS : LETTERS;
        for (int r = 0; r < 3; r++) {
            y = margin + (r + 1) * (rowH + gap);
            int n = layer[r].length;
            int extra = r == 2 ? 2 : 0;   // ⇧ à gauche et ⌫ à droite sur la 3e rangée
            int cells = n + extra;
            int cw = (pxW - 2 * margin - (cells - 1) * gap) / cells;
            int x = margin;
            if (r == 2) {
                list.add(new Button(ID_SHIFT, new Rect(x, y, x + cw, y + rowH), "⇧"));
                x += cw + gap;
            }
            for (String c : layer[r]) {
                String label = shift && !symbols ? c.toUpperCase() : c;
                texts.put(id, label);
                list.add(new Button(id++, new Rect(x, y, x + cw, y + rowH), label));
                x += cw + gap;
            }
            if (r == 2) {
                vks.put(id, VK_BACK);
                list.add(new Button(id++, new Rect(x, y, x + cw, y + rowH), "⌫"));
            }
        }

        // Rangée 4 : ?123, virgule, espace, point, Entrée, fermer
        y = margin + 4 * (rowH + gap);
        int unit = (pxW - 2 * margin - 5 * gap) / 12;
        int x = margin;
        list.add(new Button(ID_LAYER, new Rect(x, y, x + 2 * unit, y + rowH), symbols ? "ABC" : "?123"));
        x += 2 * unit + gap;
        texts.put(id, ",");
        list.add(new Button(id++, new Rect(x, y, x + unit, y + rowH), ","));
        x += unit + gap;
        list.add(new Button(ID_SPACE, new Rect(x, y, x + 5 * unit, y + rowH), "espace"));
        x += 5 * unit + gap;
        texts.put(id, ".");
        list.add(new Button(id++, new Rect(x, y, x + unit, y + rowH), "."));
        x += unit + gap;
        vks.put(id, VK_RETURN);
        list.add(new Button(id++, new Rect(x, y, x + 2 * unit, y + rowH), "Entrée ↵"));
        x += 2 * unit + gap;
        list.add(new Button(ID_CLOSE, new Rect(x, y, pxW - margin, y + rowH), "✕"));

        for (Button b : list) {
            if (b.id == ID_SHIFT) {
                b.active = shift;
            }
        }
        setButtons(list);
    }

    /** Appui sur le bouton visé (appelé quand la gâchette est pressée). */
    public void press(int id) {
        if (id == ID_SHIFT) {
            shift = !shift;
            rebuild();
        } else if (id == ID_LAYER) {
            symbols = !symbols;
            shift = false;
            rebuild();
        } else if (id == ID_CLOSE) {
            listener.onKeyboardClose();
        } else if (id == ID_SPACE) {
            listener.onKeyboardText(" ");
        } else if (texts.containsKey(id)) {
            listener.onKeyboardText(texts.get(id));
            if (shift) {
                shift = false;   // majuscule pour une seule lettre
                rebuild();
            }
        } else if (vks.containsKey(id)) {
            listener.onKeyboardVirtualKey(vks.get(id));
        }
    }
}
