package org.opengvr.anato;

import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;

import org.opengvr.core.ui.Icons;
import org.opengvr.core.ui.UiPanel;

import java.util.ArrayList;
import java.util.List;

/** Panneaux du mode casque : couches à gauche, fiche à droite. */
final class VrPanels {
    private VrPanels() {
    }

    private static final Typeface BOLD = Typeface.create("sans-serif-condensed", Typeface.BOLD), PLAIN = Typeface.create("sans-serif", Typeface.NORMAL);

    static final class Stages extends UiPanel {
        static final int SEX = 100, CUT = 101, CAMERA = 102, WHOLE = 103, QUIT = 104, RACE = 105, SYSTEMS = 106;
        private int stage;

        Stages() {
            super(760, 1180);
        }

        void set(int stage, int who, String race, boolean real, int cut, boolean camera) {
            this.stage = stage;
            List<Button> l = new ArrayList<>();
            int first = Model.first(who);
            for (int i = first; i < Model.STAGES.length; i++) {
                int at = 36 + (i - first) * 84;
                Button b = new Button(i, new Rect(40, at, 720, at + 76), Model.STAGES[i]);
                b.active = i == stage;
                l.add(b);
            }
            int y = 730;
            l.add(new Button(SEX, new Rect(40, y, 372, y + 84), new String[]{"Homme ›", "Femme ›", "Chat ›", "Chien ›"}[who]));
            l.add(new Button(CUT, new Rect(388, y, 720, y + 84), new String[]{"Coupe : non", "Coupe : profil", "Coupe : hauteur", "Coupe : face"}[cut]));
            l.add(new Button(WHOLE, new Rect(40, y + 98, 372, y + 182), who >= Body.CAT ? real ? "⌂ Agrandi" : "⌂ Taille réelle" : "⌂ Entier"));
            Button c = new Button(CAMERA, new Rect(388, y + 98, 720, y + 182), "📷 Ma pièce");
            c.active = camera;
            l.add(c);
            if (who >= Body.CAT) l.add(new Button(RACE, new Rect(40, y + 196, 480, y + 280), race + " ›"));
            l.add(new Button(QUIT, new Rect(who >= Body.CAT ? 496 : 40, y + 196, 720, y + 280), "✖ Quitter"));
            setButtons(l);
        }

        @Override
        protected void drawExtra() {
            paint.setTypeface(PLAIN);
            paint.setTextSize(30);
            paint.setColor(Color.rgb(170, 190, 206));
            String[] t = {"Gâchette : désigner, ou tenir pour tourner", "Glisser ↑ ↓ : couche   ·   ← → : tourner"};
            for (int i = 0; i < 2; i++) Icons.drawText(canvas, t[i], 40, 1072 + i * 44, paint);
        }
    }

    static final class Sheet extends UiPanel {
        static final int CLOSE = 0, FOCUS = 1, ISOLATE = 2, HIDE = 3, MORE = 4, SYSTEM = 5, NEXT = 6;
        private String title = "", sub = "", text = "", src = "";
        private int color;
        private int from, next;

        Sheet() {
            super(1000, 1180);
        }

        void show(Body.Part p, Texts t, boolean isolated) {
            Texts.Entry e = t.of(p);
            title = t.title(p);
            sub = (e.latin == null ? "" : e.latin + " · ") + (e.cat ? Body.sysName(Body.CAT, p.sys) : Body.SYS[p.sys]);
            text = e.text.isEmpty() ? "Pas encore de description pour cette structure." : e.text;
            src = e.cat ? Texts.source(e) : e.translated ? "Wikipédia en anglais (CC BY-SA), traduction automatique" : e.page == null ? "" : e.near ? "Page la plus proche : " + e.page : "Wikipédia (CC BY-SA) : " + e.page;
            color = Body.SYS_COLOR[p.sys];
            from = 0;
            List<Button> l = new ArrayList<>();
            l.add(new Button(CLOSE, new Rect(850, 30, 970, 120), "✖"));
            l.add(new Button(FOCUS, new Rect(30, 1060, 270, 1150), "Centrer"));
            l.add(new Button(ISOLATE, new Rect(276, 1060, 496, 1150), isolated ? "Tout" : "Isoler"));
            l.add(new Button(HIDE, new Rect(502, 1060, 742, 1150), "Masquer"));
            l.add(new Button(SYSTEM, new Rect(748, 1060, 970, 1150), "Système"));
            l.add(new Button(MORE, new Rect(670, 950, 970, 1036), "Suite ›"));
            setButtons(l);
            setVisible(true);
        }

        /** Fiche générale : race ou système du corps. */
        void page(String title, String sub, int color, String text, String src, String nextLabel) {
            this.title = title;
            this.sub = sub;
            this.color = color;
            this.text = text;
            this.src = src;
            from = 0;
            List<Button> l = new ArrayList<>();
            l.add(new Button(CLOSE, new Rect(850, 30, 970, 120), "✖"));
            l.add(new Button(MORE, new Rect(670, 950, 970, 1036), "Suite ›"));
            l.add(new Button(NEXT, new Rect(30, 1060, 970, 1150), nextLabel));
            setButtons(l);
            setVisible(true);
        }

        void more() {
            from = next;
            invalidate();
        }

        private int wrap(String s, int start, float x, float y, float w, float size, int max, int c) {
            paint.setTextSize(size);
            paint.setColor(c);
            int i = start, line = 0;
            while (i < s.length() && line < max) {
                while (i < s.length() && (s.charAt(i) == '\n' || s.charAt(i) == ' ')) i++;
                int j = i, good = i, stop = s.indexOf('\n', i);
                if (stop < 0) stop = s.length();
                while (j < stop) {
                    int k = s.indexOf(' ', j + 1);
                    if (k < 0 || k > stop) k = stop;
                    if (Icons.measureText(s.substring(i, k), paint) > w) break;
                    good = k;
                    j = k;
                }
                if (good == i) good = Math.min(stop, i + 20);
                Icons.drawText(canvas, s.substring(i, good).trim(), x, y + line * size * 1.28f, paint);
                i = good;
                line++;
            }
            lines = line;
            return i >= s.length() ? 0 : i;
        }

        private int lines;

        @Override
        protected void drawExtra() {
            paint.setStyle(Paint.Style.FILL);
            paint.setTypeface(BOLD);
            float s = 62;
            paint.setTextSize(s);
            wrap(title, 0, 40, 92, 780, title.length() > 46 ? 46 : 62, 2, Color.WHITE);
            float y = 92 + lines * (title.length() > 46 ? 59 : 79);
            paint.setTypeface(PLAIN);
            wrap(sub, 0, 40, y, 900, 34, 2, color);
            y += lines * 44 + 34;
            next = wrap(text, from, 40, y, 920, 42, (int) ((930 - y) / 54), Color.rgb(228, 236, 244));
            wrap(src, 0, 40, 990, 610, 28, 2, Color.rgb(160, 180, 196));
        }

        @Override
        protected void drawBackground() {
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.argb(236, 14, 20, 30));
            canvas.drawRoundRect(new RectF(0, 0, pxW, pxH), 40, 40, paint);
        }
    }
}
