package org.opengvr.blaster;

import android.graphics.Color;
import android.graphics.RectF;

import org.opengvr.core.ui.UiPanel;

/**
 * Bandeau fixé sous le regard : vies, score, planète, drones restants ; barre de vie du boss ;
 * grand message au centre (début de niveau, boss...).
 */
public class HudPanel extends UiPanel {
    private volatile String line = "";
    private volatile float boss = -1;
    private volatile String bossName = "";

    public HudPanel() {
        super(1600, 200);
        clickThrough = true;
    }

    public void set(String line, float bossLife, String bossName) {
        boolean changed = !line.equals(this.line) || Math.abs(bossLife - boss) > 0.004f;
        this.line = line;
        this.boss = bossLife;
        this.bossName = bossName;
        if (changed) {
            invalidate();
        }
    }

    @Override
    protected void drawBackground() {
        paint.setColor(Color.argb(150, 10, 14, 30));
        canvas.drawRoundRect(new RectF(0, 0, pxW, pxH), 30, 30, paint);
    }

    @Override
    protected void drawExtra() {
        paint.setColor(Color.WHITE);
        paint.setTextSize(58);
        paint.setFakeBoldText(true);
        String l = line;
        canvas.drawText(l, (pxW - paint.measureText(l)) / 2, 78, paint);
        paint.setFakeBoldText(false);
        if (boss >= 0) {
            paint.setColor(Color.argb(200, 60, 20, 60));
            canvas.drawRoundRect(new RectF(80, 115, pxW - 80, 175), 20, 20, paint);
            paint.setColor(Color.rgb(220, 60, 200));
            canvas.drawRoundRect(new RectF(80, 115, 80 + (pxW - 160) * boss, 175), 20, 20, paint);
            paint.setColor(Color.WHITE);
            paint.setTextSize(40);
            canvas.drawText(bossName, (pxW - paint.measureText(bossName)) / 2, 160, paint);
        }
    }
}
