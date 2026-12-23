package org.opengvr.core;

import org.opengvr.core.ui.Icons;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.text.TextUtils;

/** Dessine un panneau de message (titre + texte sur quelques lignes) pour CinemaScene.showOverlay(). */
public final class OverlayText {
    private OverlayText() {
    }

    public static Bitmap render(String title, String text) {
        Bitmap b = Bitmap.createBitmap(1024, 256, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
        bg.setColor(Color.argb(225, 20, 24, 38));
        c.drawRoundRect(new RectF(0, 0, 1024, 256), 40, 40, bg);

        TextPaint p = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(Color.WHITE);
        p.setTextSize(52);
        p.setFakeBoldText(true);
        String t = title == null ? "" : TextUtils.ellipsize(title, p, 960, TextUtils.TruncateAt.END).toString();
        Icons.drawText(c, t, 32, 72, p);

        p.setFakeBoldText(false);
        p.setColor(Color.rgb(170, 200, 255));
        String body = text == null ? "" : text.replace("\n\n", "\n");
        // Taille de police réduite si le texte est long (3 lignes au plus)
        for (float size = 40; size >= 24; size -= 4) {
            p.setTextSize(size);
            StaticLayout l = new StaticLayout(body, p, 960, Layout.Alignment.ALIGN_NORMAL, 1f, 0f, false);
            if (l.getHeight() <= 150 || size <= 24) {
                c.save();
                c.translate(32, 96);
                c.clipRect(0, 0, 960, 150);
                l.draw(c);
                c.restore();
                break;
            }
        }
        return b;
    }
}
