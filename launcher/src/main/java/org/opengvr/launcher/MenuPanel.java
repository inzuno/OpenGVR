package org.opengvr.launcher;

import org.opengvr.core.ui.Icons;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.text.TextUtils;
import android.text.TextPaint;

import java.util.ArrayList;
import java.util.List;

/**
 * Panneau de menu dessiné avec Canvas dans une image, affichée ensuite sur un écran
 * incurvé en VR. Une page = un titre + une grille de tuiles (4 x 2), avec pagination.
 */
public class MenuPanel {
    /** Coordonnées logiques du dessin ; l'image réelle fait 2048 x 1024 (puissance de 2, pour les mipmaps). */
    public static final int W = 2400, H = 1200;
    public static final int TEX_W = 2048, TEX_H = 1024;
    private static final int COLS = 4, ROWS = 2, PER_PAGE = COLS * ROWS;
    private static final int MARGIN = 70, HEADER = 170, FOOTER = 110, GAP = 40;

    public static class Tile {
        public final String title;
        /** Modifiable : complété en tâche de fond (format lu dans les métadonnées...). */
        public volatile String subtitle;
        /** Image de la tuile (peut être chargée plus tard, depuis un autre thread). */
        public volatile Bitmap icon;
        public final int color;
        public final Runnable action;

        public Tile(String title, String subtitle, Bitmap icon, int color, Runnable action) {
            this.title = title;
            this.subtitle = subtitle;
            this.icon = icon;
            this.color = color;
            this.action = action;
        }
    }

    public static class Page {
        public final String title;
        public final List<Tile> tiles = new ArrayList<>();
        public String emptyMessage = "";
        public int scroll;

        public Page(String title) {
            this.title = title;
        }
    }

    // Zones cliquables
    public static final int HIT_NONE = -1, HIT_BACK = -2, HIT_PREV = -3, HIT_NEXT = -4, HIT_CENTER = -5,
            HIT_BRIGHT_MINUS = -6, HIT_BRIGHT_PLUS = -7, HIT_QUIT = -8;

    /** Bouton permanent au centre de l'en-tête (raccourci réalité augmentée), ou null. */
    public volatile String centerLabel;
    public volatile boolean centerActive;
    /** Fond transparent : seules les tuiles et les textes sont dessinés (pour voir la réalité augmentée). */
    public volatile boolean transparentBackground;
    /** Luminosité de l'écran (%, -1 = réglage masqué), à droite du titre de l'accueil. */
    public volatile int brightness = -1;
    /** État du téléphone à droite du bouton central : batterie (%), signaux (0..4, -1 = absent). */
    public volatile int battery = -1, wifiLevel = -1, cellLevel = -1;
    public volatile boolean charging;
    /** Volume des médias (%), mode de sonnerie (0 silencieux, 1 vibreur, 2 normal), Bluetooth (0 coupé, 1 activé, 2 connecté). */
    public volatile int volume = -1, ringerMode = 2, bluetooth = -1;

    private final Bitmap bitmap = Bitmap.createBitmap(TEX_W, TEX_H, Bitmap.Config.ARGB_8888);
    private final Canvas canvas = new Canvas(bitmap);

    public MenuPanel() {
        canvas.scale((float) TEX_W / W, (float) TEX_H / H);
    }
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint text = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Rect src = new Rect();
    private final RectF dst = new RectF();

    private final Rect backRect = new Rect(MARGIN, 40, MARGIN + 330, HEADER - 30);
    private final Rect prevRect = new Rect(W - MARGIN - 420, 40, W - MARGIN - 220, HEADER - 30);
    private final Rect nextRect = new Rect(W - MARGIN - 200, 40, W - MARGIN, HEADER - 30);
    private final Rect centerRect = new Rect(W / 2 - 250, 40, W / 2 + 120, HEADER - 30);
    private final Rect brightMinusRect = new Rect(540, 40, 630, HEADER - 30);
    /** Accueil seulement, en bas à droite : loin des tuiles et des flèches, pour ne pas quitter par erreur. */
    private final Rect quitRect = new Rect(W - MARGIN - 320, H - FOOTER + 22, W - MARGIN, H - 12);
    private final Rect brightPlusRect = new Rect(840, 40, 930, HEADER - 30);

    public Bitmap getBitmap() {
        return bitmap;
    }

    private Rect tileRect(int slot) {
        int col = slot % COLS, row = slot / COLS;
        int tw = (W - 2 * MARGIN - (COLS - 1) * GAP) / COLS;
        int th = (H - HEADER - FOOTER - (ROWS - 1) * GAP) / ROWS;
        int x = MARGIN + col * (tw + GAP), y = HEADER + row * (th + GAP);
        return new Rect(x, y, x + tw, y + th);
    }

    /** Ce qui se trouve sous le point (u, v) : index de tuile, ou HIT_*. */
    public int hitTest(Page page, boolean canGoBack, float u, float v) {
        int x = (int) (u * W), y = (int) (v * H);
        if (canGoBack && backRect.contains(x, y)) {
            return HIT_BACK;
        }
        if (brightness >= 0 && !canGoBack && brightMinusRect.contains(x, y)) {
            return HIT_BRIGHT_MINUS;
        }
        if (brightness >= 0 && !canGoBack && brightPlusRect.contains(x, y)) {
            return HIT_BRIGHT_PLUS;
        }
        if (!canGoBack && quitRect.contains(x, y)) {
            return HIT_QUIT;
        }
        if (centerLabel != null && centerRect.contains(x, y)) {
            return HIT_CENTER;
        }
        if (prevRect.contains(x, y)) {
            return HIT_PREV;
        }
        if (nextRect.contains(x, y)) {
            return HIT_NEXT;
        }
        for (int slot = 0; slot < PER_PAGE; slot++) {
            int i = page.scroll + slot;
            if (i < page.tiles.size() && tileRect(slot).contains(x, y)) {
                return i;
            }
        }
        return HIT_NONE;
    }

    // Animation de défilement : l'ancienne page glisse et la nouvelle arrive du côté opposé
    private static final long ANIM_MS = 280;
    private Page animPage;
    /** Animation de défilement verticale (sinon horizontale). */
    public volatile boolean verticalScroll;
    private int animFrom, animDir;
    private long animStart;

    public void scroll(Page page, int dir) {
        int max = Math.max(0, ((page.tiles.size() - 1) / PER_PAGE) * PER_PAGE);
        int before = page.scroll;
        page.scroll = Math.max(0, Math.min(max, page.scroll + dir * PER_PAGE));
        if (page.scroll != before) {
            animPage = page;
            animFrom = before;
            animDir = dir;
            animStart = android.os.SystemClock.uptimeMillis();
        }
    }

    /** Une animation de défilement est en cours (il faut redessiner à chaque image). */
    public boolean animating() {
        return animPage != null && android.os.SystemClock.uptimeMillis() - animStart < ANIM_MS;
    }

    private void drawTiles(Page page, int scroll, float d, int hover) {
        canvas.save();
        if (verticalScroll) {
            canvas.translate(0, d);
        } else {
            canvas.translate(d, 0);
        }
        for (int slot = 0; slot < PER_PAGE; slot++) {
            int i = scroll + slot;
            if (i >= page.tiles.size()) {
                break;
            }
            drawTile(tileRect(slot), page.tiles.get(i), hover == i);
        }
        canvas.restore();
    }

    public void draw(Page page, boolean canGoBack, int hover, String footer) {
        // Fond dégradé, coins arrondis
        canvas.drawColor(Color.TRANSPARENT, android.graphics.PorterDuff.Mode.CLEAR);
        if (transparentBackground) {
            // Ombre portée sous le texte pour rester lisible sur l'image de la caméra
            text.setShadowLayer(8, 0, 0, Color.BLACK);
        } else {
            text.clearShadowLayer();
            fill.setShader(new LinearGradient(0, 0, 0, H, Color.rgb(28, 34, 54), Color.rgb(12, 14, 24), Shader.TileMode.CLAMP));
            dst.set(0, 0, W, H);
            canvas.drawRoundRect(dst, 60, 60, fill);
            fill.setShader(null);
        }

        // En-tête
        text.setColor(Color.WHITE);
        text.setTextSize(84);
        text.setFakeBoldText(true);
        float titleX = canGoBack ? backRect.right + 40 : MARGIN;
        boolean showBright = brightness >= 0 && !canGoBack;
        float titleMax = (showBright ? brightMinusRect.left : centerLabel != null ? centerRect.left - 30 : W - 480) - titleX - 20;
        Icons.drawText(canvas, ellipsize(page.title, titleMax), titleX, HEADER - 60, text);
        text.setFakeBoldText(false);

        if (canGoBack) {
            button(backRect, "← Retour", hover == HIT_BACK);
        }
        if (centerLabel != null) {
            fill.setColor(hover == HIT_CENTER ? Color.rgb(90, 170, 255) : centerActive ? Color.rgb(60, 110, 80) : Color.rgb(50, 60, 90));
            dst.set(centerRect);
            canvas.drawRoundRect(dst, 30, 30, fill);
            text.setColor(Color.WHITE);
            text.setTextSize(40);
            String l = ellipsize(centerLabel, centerRect.width() - 30);
            Icons.drawText(canvas, l, centerRect.centerX() - Icons.measureText(l, text) / 2, centerRect.centerY() + 17, text);
        }
        if (showBright) {
            // Luminosité : −  ☀ 60 %  +
            button(brightMinusRect, "−", hover == HIT_BRIGHT_MINUS);
            button(brightPlusRect, "+", hover == HIT_BRIGHT_PLUS);
            text.setColor(Color.WHITE);
            text.setTextSize(44);
            String b = "☀ " + brightness + " %";
            float cx = (brightMinusRect.right + brightPlusRect.left) / 2f;
            Icons.drawText(canvas, b, cx - Icons.measureText(b, text) / 2, brightMinusRect.centerY() + 15, text);
        }
        drawStatus(centerRect.right + 30, prevRect.left - 20, centerRect.centerY());
        // Flèches de pagination toujours affichées (grisées s'il n'y a pas d'autre page)
        arrow(prevRect, "‹", page.scroll > 0, hover == HIT_PREV);
        arrow(nextRect, "›", page.scroll + PER_PAGE < page.tiles.size(), hover == HIT_NEXT);

        // Tuiles
        if (page.tiles.isEmpty()) {
            text.setColor(Color.rgb(170, 180, 200));
            text.setTextSize(56);
            Icons.drawText(canvas, ellipsize(page.emptyMessage, W - 2 * MARGIN), MARGIN, HEADER + 140, text);
        }
        if (animating() && animPage == page) {
            // Courbe douce (ralentit à l'arrivée)
            float t = (android.os.SystemClock.uptimeMillis() - animStart) / (float) ANIM_MS;
            t = 1 - (1 - t) * (1 - t) * (1 - t);
            float span = verticalScroll ? H - HEADER - FOOTER + GAP : W - MARGIN;
            canvas.save();
            canvas.clipRect(0, HEADER - 10, W, H - FOOTER + 20);
            drawTiles(page, animFrom, -animDir * span * t, HIT_NONE);
            drawTiles(page, page.scroll, animDir * span * (1 - t), HIT_NONE);
            canvas.restore();
        } else {
            animPage = null;
            drawTiles(page, page.scroll, 0, hover);
        }

        // Pied de page
        text.setColor(Color.rgb(140, 150, 175));
        text.setTextSize(44);
        float right = canGoBack ? W - MARGIN : quitRect.left - 40;
        Icons.drawText(canvas, ellipsize(footer, right - MARGIN - 160), MARGIN, H - 40, text);
        if (page.tiles.size() > PER_PAGE) {
            String p = (page.scroll / PER_PAGE + 1) + " / " + ((page.tiles.size() - 1) / PER_PAGE + 1);
            Icons.drawText(canvas, p, right - Icons.measureText(p, text), H - 40, text);
        }
        if (!canGoBack) {
            fill.setColor(hover == HIT_QUIT ? Color.rgb(200, 70, 60) : Color.rgb(50, 60, 90));
            dst.set(quitRect);
            canvas.drawRoundRect(dst, 26, 26, fill);
            text.setColor(Color.WHITE);
            text.setTextSize(44);
            String q = "✕ Quitter";
            Icons.drawText(canvas, q, quitRect.centerX() - Icons.measureText(q, text) / 2, quitRect.centerY() + 15, text);
        }
    }

    /** Flèche simple, sans fond : blanche si utilisable, grise sinon, cerclée quand visée. */
    /**
     * État du téléphone entre x0 et x1, sur deux lignes :
     * batterie · son (niveau et mode) · Bluetooth, puis Wi-Fi · réseau mobile.
     */
    private void drawStatus(float x0, float x1, float cy) {
        float y1 = cy - 26, y2 = cy + 28;
        float x = x0;
        text.setColor(Color.WHITE);
        text.setTextSize(34);
        if (battery >= 0) {
            // Pile dessinée : contour, remplissage selon la charge (rouge sous 20 %, vert en charge)
            float bw = 54, bh = 28, top = y1 - bh / 2;
            fill.setStyle(Paint.Style.STROKE);
            fill.setStrokeWidth(4);
            fill.setColor(Color.WHITE);
            dst.set(x, top, x + bw, top + bh);
            canvas.drawRoundRect(dst, 5, 5, fill);
            fill.setStyle(Paint.Style.FILL);
            canvas.drawRect(x + bw, y1 - 6, x + bw + 6, y1 + 6, fill);
            fill.setColor(charging ? Color.rgb(90, 200, 120) : battery < 20 ? Color.rgb(230, 80, 70) : Color.WHITE);
            canvas.drawRect(x + 5, top + 5, x + 5 + (bw - 10) * battery / 100f, top + bh - 5, fill);
            x += bw + 14;
            String t = battery + "%" + (charging ? "⚡" : "");
            Icons.drawText(canvas, t, x, y1 + 12, text);
            x += Icons.measureText(t, text) + 24;
        }
        if (volume >= 0) {
            String mode = ringerMode == 0 ? "🔕" : ringerMode == 1 ? "📳" : "🔔";
            String t = (volume == 0 ? "🔈" : "🔊") + volume + "% " + mode;
            Icons.drawText(canvas, t, x, y1 + 12, text);
            x += Icons.measureText(t, text) + 24;
        }
        if (bluetooth >= 0) {
            // BT : gris = coupé, blanc = activé, bleu = appareil connecté
            text.setColor(bluetooth == 0 ? Color.argb(110, 255, 255, 255)
                    : bluetooth == 2 ? Color.rgb(90, 170, 255) : Color.WHITE);
            text.setFakeBoldText(true);
            Icons.drawText(canvas, "BT", x, y1 + 12, text);
            text.setFakeBoldText(false);
            text.setColor(Color.WHITE);
        }
        x = bars(x0, y2, wifiLevel, "Wi-Fi", x1);
        bars(x, y2, cellLevel, "Réseau", x1);
    }

    /** Petites barres de signal (0..4) précédées d'un libellé ; renvoie la position suivante. */
    private float bars(float x, float cy, int level, String label, float max) {
        if (level < 0 || x > max - 120) {
            return x;
        }
        text.setTextSize(32);
        Icons.drawText(canvas, label, x, cy + 11, text);
        x += Icons.measureText(label, text) + 10;
        for (int i = 0; i < 4; i++) {
            float h = 10 + i * 7;
            fill.setColor(i < level ? Color.WHITE : Color.argb(90, 255, 255, 255));
            canvas.drawRect(x, cy + 16 - h, x + 8, cy + 16, fill);
            x += 12;
        }
        return x + 30;
    }

    private void arrow(Rect r, String label, boolean enabled, boolean hover) {
        if (hover && enabled) {
            fill.setStyle(Paint.Style.STROKE);
            fill.setStrokeWidth(6);
            fill.setColor(Color.argb(200, 255, 255, 255));
            dst.set(r);
            canvas.drawRoundRect(dst, 40, 40, fill);
            fill.setStyle(Paint.Style.FILL);
        }
        text.setColor(enabled ? Color.WHITE : Color.rgb(80, 88, 110));
        text.setTextSize(120);
        text.setFakeBoldText(true);
        float tw = Icons.measureText(label, text);
        Icons.drawText(canvas, label, r.centerX() - tw / 2, r.centerY() + 40, text);
        text.setFakeBoldText(false);
    }

    private void button(Rect r, String label, boolean hover) {
        fill.setColor(hover ? Color.rgb(90, 170, 255) : Color.rgb(50, 60, 90));
        dst.set(r);
        canvas.drawRoundRect(dst, 30, 30, fill);
        text.setColor(Color.WHITE);
        text.setTextSize(56);
        float tw = Icons.measureText(label, text);
        Icons.drawText(canvas, label, r.centerX() - tw / 2, r.centerY() + 20, text);
    }

    private void drawTile(Rect r, Tile t, boolean hover) {
        dst.set(r);
        if (hover) {
            dst.inset(-12, -12);
        }
        fill.setColor(t.color);
        canvas.drawRoundRect(dst, 36, 36, fill);
        if (hover) {
            fill.setStyle(Paint.Style.STROKE);
            fill.setStrokeWidth(10);
            fill.setColor(Color.WHITE);
            canvas.drawRoundRect(dst, 36, 36, fill);
            fill.setStyle(Paint.Style.FILL);
        }

        int textArea = 130;
        if (t.icon != null) {
            // Image dans la partie haute, proportions conservées
            float availW = dst.width() - 40, availH = dst.height() - textArea - 30;
            float s = Math.min(availW / t.icon.getWidth(), availH / t.icon.getHeight());
            float iw = t.icon.getWidth() * s, ih = t.icon.getHeight() * s;
            float cx = dst.centerX(), top = dst.top + 20 + (availH - ih) / 2;
            src.set(0, 0, t.icon.getWidth(), t.icon.getHeight());
            canvas.drawBitmap(t.icon, src, new RectF(cx - iw / 2, top, cx + iw / 2, top + ih), fill);
        }

        text.setColor(Color.WHITE);
        text.setTextSize(52);
        text.setFakeBoldText(true);
        float baseline = t.icon != null ? dst.bottom - 80 : dst.centerY();
        Icons.drawText(canvas, ellipsize(t.title, dst.width() - 50), dst.left + 25, baseline, text);
        text.setFakeBoldText(false);
        if (t.subtitle != null) {
            text.setColor(Color.argb(200, 255, 255, 255));
            text.setTextSize(38);
            Icons.drawText(canvas, ellipsize(t.subtitle, dst.width() - 50), dst.left + 25, baseline + 55, text);
        }
    }

    private String ellipsize(String s, float width) {
        if (s == null) {
            return "";
        }
        return TextUtils.ellipsize(s, text, width, TextUtils.TruncateAt.END).toString();
    }
}
