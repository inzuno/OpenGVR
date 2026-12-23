package org.opengvr.blaster;

import org.opengvr.core.ui.Icons;

import android.graphics.Color;
import android.graphics.RectF;

import org.opengvr.core.ui.UiPanel;

/**
 * Bandeau fixé sous le regard : barre de vie de la coque (en temps réel), arme et munitions,
 * score, planète, ennemis restants ; barres du boss et de la station quand il y en a.
 */
public class HudPanel extends UiPanel {
    private volatile String line = "", weapon = "", bossName = "";
    private volatile float hull = 1, boss = -1, station = -1, shield = 1, special = 0, charge = 0;

    public HudPanel() {
        super(1600, 360);
        clickThrough = true;
    }

    /** Jauges du pad : bouclier, frappe (spécial), tir chargé (0..1). */
    public void setPad(float shield, float special, float charge) {
        if (Math.abs(shield - this.shield) > 0.01f || Math.abs(special - this.special) > 0.01f
                || Math.abs(charge - this.charge) > 0.01f) {
            this.shield = shield;
            this.special = special;
            this.charge = charge;
            invalidate();
        }
    }

    public void set(String line, float hull, String weapon, float bossLife, String bossName, float station) {
        boolean changed = !line.equals(this.line) || !weapon.equals(this.weapon) || Math.abs(hull - this.hull) > 0.002f
                || Math.abs(bossLife - boss) > 0.004f || Math.abs(station - this.station) > 0.004f;
        this.line = line;
        this.hull = hull;
        this.weapon = weapon;
        this.boss = bossLife;
        this.bossName = bossName;
        this.station = station;
        if (changed) {
            invalidate();
        }
    }

    @Override
    protected void drawBackground() {
        paint.setColor(Color.argb(150, 10, 14, 30));
        canvas.drawRoundRect(new RectF(0, 0, pxW, pxH), 30, 30, paint);
    }

    /** Barre de 0 à 1, avec libellé à gauche. */
    private void bar(float y, float h, float value, int color, String label) {
        float x0 = 330, x1 = pxW - 40;
        paint.setColor(Color.argb(200, 40, 40, 55));
        canvas.drawRoundRect(new RectF(x0, y, x1, y + h), h / 2, h / 2, paint);
        paint.setColor(color);
        canvas.drawRoundRect(new RectF(x0, y, x0 + (x1 - x0) * Math.max(0, Math.min(1, value)), y + h), h / 2, h / 2, paint);
        paint.setColor(Color.WHITE);
        paint.setTextSize(h * 0.72f);
        Icons.drawText(canvas, label, 40, y + h * 0.78f, paint);
    }

    /** Petite jauge avec son libellé dedans. */
    private void mini(float x, float y, float w, float value, int color, String label) {
        float h = 50;
        paint.setColor(Color.argb(200, 40, 40, 55));
        canvas.drawRoundRect(new RectF(x, y, x + w, y + h), 18, 18, paint);
        paint.setColor(color);
        canvas.drawRoundRect(new RectF(x, y, x + w * Math.max(0, Math.min(1, value)), y + h), 18, 18, paint);
        paint.setColor(Color.WHITE);
        paint.setTextSize(36);
        Icons.drawText(canvas, label, x + 18, y + 37, paint);
    }

    @Override
    protected void drawExtra() {
        // Coque : vert → orange → rouge
        float h = hull;
        int c = h > 0.6f ? Color.rgb(70, 210, 110) : h > 0.3f ? Color.rgb(240, 170, 40) : Color.rgb(235, 60, 50);
        bar(24, 54, h, c, "Coque " + Math.round(h * 100) + " %");

        paint.setColor(Color.WHITE);
        paint.setFakeBoldText(true);
        paint.setTextSize(46);
        String w = "🔫 " + weapon;
        Icons.drawText(canvas, w, 40, 140, paint);
        paint.setFakeBoldText(false);
        paint.setColor(Color.rgb(190, 210, 255));
        String l = line;
        Icons.drawText(canvas, l, pxW - 40 - Icons.measureText(l, paint), 140, paint);

        // Jauges du pad : bouclier et frappe (et charge du tir quand elle monte)
        mini(40, 166, 740, shield, Color.rgb(80, 160, 255), "🛡 Bouclier");
        if (charge > 0) {
            mini(820, 166, 740, charge, Color.rgb(160, 110, 255), charge >= 1f ? "⚡ Chargé !" : "⚡ Charge");
        } else {
            mini(820, 166, 740, special, special >= 1f ? Color.rgb(255, 220, 60) : Color.rgb(200, 160, 40),
                    special >= 1f ? "🚀 Frappe prête ↑" : "🚀 Frappe");
        }

        float y = 232;
        if (station >= 0) {
            bar(y, 46, station, Color.rgb(90, 170, 255), "Station " + Math.round(station * 100) + " %");
            y += 62;
        }
        if (boss >= 0) {
            bar(y, 46, boss, Color.rgb(220, 60, 200), bossName);
        }
    }
}
