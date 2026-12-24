package org.opengvr.star;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;

/** Petit bouton rond, deux flèches circulaires : le ciel suit de nouveau les mouvements du téléphone. */
final class FollowButton extends View {
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int line, back;

    FollowButton(Context c) {
        super(c);
        setContentDescription("Suivre à nouveau le téléphone");
    }

    void colors(int line, int back) {
        this.line = line;
        this.back = back;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
        float s = getWidth() / 48f, m = getWidth() / 2f, r = 10.5f * s;
        p.setStyle(Paint.Style.FILL);
        p.setColor(back);
        c.drawCircle(m, m, 22 * s, p);
        p.setStyle(Paint.Style.STROKE);
        p.setColor(line);
        p.setStrokeWidth(1.6f * s);
        c.drawCircle(m, m, 22 * s, p);
        p.setStrokeWidth(2.4f * s);
        for (int i = 0; i < 2; i++) {
            c.save();
            c.rotate(180 * i, m, m);
            p.setStyle(Paint.Style.STROKE);
            c.drawArc(new RectF(m - r, m - r, m + r, m + r), 200, 125, false, p);
            // Pointe au bout de l'arc, dans le sens des aiguilles d'une montre
            c.rotate(325 + 8, m, m);
            Path t = new Path();
            t.moveTo(m + r, m + 5.5f * s);
            t.lineTo(m + r - 5 * s, m - 2.5f * s);
            t.lineTo(m + r + 5 * s, m - 2.5f * s);
            t.close();
            p.setStyle(Paint.Style.FILL);
            c.drawPath(t, p);
            c.restore();
        }
    }
}
