package org.opengvr.star;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

/**
 * Icônes plates au trait, dans la couleur du texte du bouton (bleu-blanc le jour, rouge la nuit),
 * dessinées dans une grille de 24 × 24. Elles remplacent les émojis du prototype.
 */
public class LineIcon extends Drawable {
    public static final int EYE = 0, MIC = 1, STAR = 2, ROCKET = 3, GEAR = 4, TARGET = 5, BOOK = 6,
            TELESCOPE = 7, PLAY = 8, BACK = 9;

    private final int kind, size;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();

    public LineIcon(int kind, int color, int sizePx) {
        this.kind = kind;
        this.size = sizePx;
        p.setColor(color);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
        setBounds(0, 0, sizePx, sizePx);
    }

    /** Icône correspondant à l'émoji en tête d'un libellé, ou -1. */
    public static int forLabel(String t) {
        if (t == null || t.isEmpty()) {
            return -1;
        }
        int c = t.codePointAt(0);
        switch (c) {
            case 0x1F441: return EYE;        // 👁
            case 0x1F3A4: return MIC;        // 🎤
            case 0x1F31F: case 0x2B50: return STAR;   // 🌟 ⭐
            case 0x1F680: return ROCKET;     // 🚀
            case 0x2699: return GEAR;        // ⚙
            case 0x1F3AF: return TARGET;     // 🎯
            case 0x1F4D6: return BOOK;       // 📖
            case 0x1F52D: return TELESCOPE;  // 🔭
            case 0x25B6: return PLAY;        // ▶
            case 0x25C0: return BACK;        // ◀
            default: return -1;
        }
    }

    @Override
    public int getIntrinsicWidth() {
        return size;
    }

    @Override
    public int getIntrinsicHeight() {
        return size;
    }

    @Override
    public void draw(Canvas c) {
        float k = getBounds().width() / 24f;
        c.save();
        c.translate(getBounds().left, getBounds().top);
        c.scale(k, k);
        p.setStrokeWidth(1.9f);
        path.reset();
        switch (kind) {
            case EYE:
                path.moveTo(2, 12);
                path.quadTo(12, 3, 22, 12);
                path.quadTo(12, 21, 2, 12);
                c.drawPath(path, p);
                c.drawCircle(12, 12, 3.2f, p);
                break;
            case MIC:
                c.drawRoundRect(new RectF(8.5f, 2.5f, 15.5f, 14.5f), 3.5f, 3.5f, p);
                path.moveTo(5, 11);
                path.quadTo(5, 18.5f, 12, 18.5f);
                path.quadTo(19, 18.5f, 19, 11);
                c.drawPath(path, p);
                c.drawLine(12, 18.5f, 12, 22, p);
                c.drawLine(8.5f, 22, 15.5f, 22, p);
                break;
            case STAR:
                for (int i = 0; i < 10; i++) {
                    double a = Math.PI / 2 + i * Math.PI / 5;
                    float r = i % 2 == 0 ? 10 : 4.2f;
                    float x = 12 + (float) Math.cos(a) * r, y = 12.8f - (float) Math.sin(a) * r;
                    if (i == 0) {
                        path.moveTo(x, y);
                    } else {
                        path.lineTo(x, y);
                    }
                }
                path.close();
                c.drawPath(path, p);
                break;
            case ROCKET:
                // Fusée penchée à 45° : corps, hublot, ailerons, flamme
                c.save();
                c.rotate(45, 12, 12);
                path.moveTo(12, 1.5f);
                path.quadTo(16.5f, 6, 16, 15);
                path.lineTo(8, 15);
                path.quadTo(7.5f, 6, 12, 1.5f);
                c.drawPath(path, p);
                c.drawCircle(12, 8.5f, 1.8f, p);
                path.reset();
                path.moveTo(8, 11.5f);
                path.lineTo(5, 16.5f);
                path.lineTo(8.2f, 15.5f);
                path.moveTo(16, 11.5f);
                path.lineTo(19, 16.5f);
                path.lineTo(15.8f, 15.5f);
                c.drawPath(path, p);
                c.drawLine(10.5f, 18, 10, 21, p);
                c.drawLine(13.5f, 18, 14, 21, p);
                c.restore();
                break;
            case GEAR:
                for (int i = 0; i < 8; i++) {
                    double a = i * Math.PI / 4;
                    float cs = (float) Math.cos(a), sn = (float) Math.sin(a);
                    c.drawLine(12 + cs * 7.3f, 12 + sn * 7.3f, 12 + cs * 10, 12 + sn * 10, p);
                }
                c.drawCircle(12, 12, 7, p);
                c.drawCircle(12, 12, 2.8f, p);
                break;
            case TARGET:
                c.drawCircle(12, 12, 9, p);
                c.drawCircle(12, 12, 4.5f, p);
                c.drawLine(12, 1, 12, 5, p);
                c.drawLine(12, 19, 12, 23, p);
                c.drawLine(1, 12, 5, 12, p);
                c.drawLine(19, 12, 23, 12, p);
                break;
            case BOOK:
                path.moveTo(12, 6);
                path.quadTo(7.5f, 3.5f, 2.5f, 5);
                path.lineTo(2.5f, 19);
                path.quadTo(7.5f, 17.5f, 12, 20);
                path.quadTo(16.5f, 17.5f, 21.5f, 19);
                path.lineTo(21.5f, 5);
                path.quadTo(16.5f, 3.5f, 12, 6);
                path.lineTo(12, 20);
                c.drawPath(path, p);
                break;
            case TELESCOPE:
                c.save();
                c.rotate(-25, 12, 10);
                c.drawRoundRect(new RectF(3, 7, 19, 12), 1.5f, 1.5f, p);
                c.drawLine(19, 6.2f, 19, 12.8f, p);
                c.restore();
                c.drawLine(12, 12.5f, 7, 22, p);
                c.drawLine(12, 12.5f, 17, 22, p);
                c.drawLine(12, 12.5f, 12, 22, p);
                break;
            case PLAY:
                path.moveTo(7, 4.5f);
                path.lineTo(19, 12);
                path.lineTo(7, 19.5f);
                path.close();
                c.drawPath(path, p);
                break;
            case BACK:
                path.moveTo(17, 4.5f);
                path.lineTo(5, 12);
                path.lineTo(17, 19.5f);
                path.close();
                c.drawPath(path, p);
                break;
            default:
                break;
        }
        c.restore();
    }

    @Override
    public void setAlpha(int alpha) {
        p.setAlpha(alpha);
    }

    @Override
    public void setColorFilter(ColorFilter cf) {
        p.setColorFilter(cf);
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
