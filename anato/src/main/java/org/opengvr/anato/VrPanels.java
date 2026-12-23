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
        static final int SEX = 100, CUT = 101, CAMERA = 102, WHOLE = 103, QUIT = 104;
        private int stage;

        Stages() {
            super(760, 1180);
        }

        void set(int stage, boolean female, int cut, boolean camera) {
            this.stage = stage;
            List<Button> l = new ArrayList<>();
            for (int i = 0; i < Model.STAGES.length; i++) {
                Button b = new Button(i, new Rect(40, 36 + i * 84, 720, 36 + i * 84 + 76), Model.STAGES[i]);
                b.active = i == stage;
                l.add(b);
            }
            int y = 730;
            l.add(new Button(SEX, new Rect(40, y, 372, y + 84), female ? "Femme" : "Homme"));
            l.add(new Button(CUT, new Rect(388, y, 720, y + 84), new String[]{"Coupe : non", "Coupe : profil", "Coupe : hauteur", "Coupe : face"}[cut]));
            l.add(new Button(WHOLE, new Rect(40, y + 98, 372, y + 182), "⌂ Entier"));
            Button c = new Button(CAMERA, new Rect(388, y + 98, 720, y + 182), "📷 Ma pièce");
            c.active = camera;
            l.add(c);
            l.add(new Button(QUIT, new Rect(40, y + 196, 720, y + 280), "✖ Quitter"));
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
        static final int CLOSE = 0, FOCUS = 1, ISOLATE = 2, HIDE = 3, MORE = 4;
        private String title = "", sub = "", text = "", src = "";
        private int color;
        private int from, next;

        Sheet() {
            super(1000, 1180);
        }

        void show(Body.Part p, Texts t, boolean isolated) {
            Texts.Entry e = t.of(p);
            title = t.title(p);
            sub = (e.latin == null ? "" : e.latin + " · ") + Body.SYS[p.sys];
            text = e.text.isEmpty() ? "Pas encore de description pour cette structure." : e.text;
            src = e.translated ? "Wikipédia en anglais (CC BY-SA), traduction automatique" : e.page == null ? "" : e.near ? "Page la plus proche : " + e.page : "Wikipédia (CC BY-SA) : " + e.page;
            color = Body.SYS_COLOR[p.sys];
            from = 0;
            List<Button> l = new ArrayList<>();
            l.add(new Button(CLOSE, new Rect(850, 30, 970, 120), "✖"));
            l.add(new Button(FOCUS, new Rect(30, 1060, 340, 1150), "🔭 Centrer"));
            l.add(new Button(ISOLATE, new Rect(350, 1060, 660, 1150), isolated ? "👁 Tout" : "🎯 Isoler"));
            l.add(new Button(HIDE, new Rect(670, 1060, 970, 1150), "Masquer"));
            l.add(new Button(MORE, new Rect(670, 950, 970, 1036), "Suite ›"));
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
                int j = i, good = i;
                while (j < s.length()) {
                    int k = s.indexOf(' ', j + 1);
                    if (k < 0) k = s.length();
                    if (Icons.measureText(s.substring(i, k), paint) > w) break;
                    good = k;
                    j = k;
                }
                if (good == i) good = Math.min(s.length(), i + 20);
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
