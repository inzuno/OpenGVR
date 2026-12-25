package org.opengvr.core.ui;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

/**
 * Icônes plates au trait des applis OpenGVR, à la place des émojis (toujours en couleur, et de
 * style différent d'un téléphone à l'autre). Dessinées dans une grille de 24 × 24, dans la couleur
 * du pinceau. drawText / measureText remplacent les émojis d'un texte par ces icônes.
 */
public final class Icons {
    public static final int EYE = 0, MIC = 1, STAR = 2, ROCKET = 3, GEAR = 4, TARGET = 5, BOOK = 6,
            TELESCOPE = 7, PLAY = 8, BACK = 9, CLOSE = 10, CHECK = 11, FOLDER = 12, BOLT = 13, CAMERA = 14,
            VIDEO = 15, PANORAMA = 16, IMAGE = 17, DESKTOP = 18, PHONE = 19, GALAXY = 20, COMET = 21,
            KEYBOARD = 22, HOME = 23, COMPASS = 24, TRASH = 25, BELL = 26, BELL_OFF = 27, VIBRATE = 28,
            SPEAKER = 29, SPEAKER_LOW = 30, SUN = 31, PLUS = 32, TIMER = 33, GAMEPAD = 34, GUN = 35,
            SHIELD = 36, WARNING = 37, RECAL = 38, MOUNTAIN = 39, SEARCH = 40;

    private Icons() {
    }

    /** Icône d'un caractère (point de code), ou -1 si c'est du texte ordinaire. */
    public static int kindOf(int cp) {
        switch (cp) {
            case 0x1F441: return EYE;
            case 0x1F3A4: return MIC;
            case 0x1F31F: case 0x2B50: return STAR;
            case 0x1F680: return ROCKET;
            case 0x2699: return GEAR;
            case 0x1F3AF: return TARGET;
            case 0x1F4D6: return BOOK;
            case 0x1F52D: return TELESCOPE;
            case 0x25B6: return PLAY;
            case 0x25C0: return BACK;
            case 0x2716: return CLOSE;
            case 0x2714: return CHECK;
            case 0x1F4C1: return FOLDER;
            case 0x26A1: return BOLT;
            case 0x1F4F7: return CAMERA;
            case 0x1F3A5: return VIDEO;
            case 0x1F304: return PANORAMA;
            case 0x1F5BC: return IMAGE;
            case 0x1F5A5: return DESKTOP;
            case 0x1F4F1: return PHONE;
            case 0x1F30C: return GALAXY;
            case 0x2604: return COMET;
            case 0x2328: return KEYBOARD;
            case 0x2302: return HOME;
            case 0x1F9ED: return COMPASS;
            case 0x1F5D1: return TRASH;
            case 0x1F514: return BELL;
            case 0x1F515: return BELL_OFF;
            case 0x1F4F3: return VIBRATE;
            case 0x1F50A: return SPEAKER;
            case 0x1F508: return SPEAKER_LOW;
            case 0x2600: return SUN;
            case 0x2795: return PLUS;
            case 0x23F1: return TIMER;
            case 0x1F3AE: return GAMEPAD;
            case 0x1F52B: return GUN;
            case 0x1F6E1: return SHIELD;
            case 0x26A0: return WARNING;
            case 0x2316: return RECAL;
            case 0x26F0: return MOUNTAIN;
            case 0x1F50D: return SEARCH;
            default: return -1;
        }
    }

    /** Sélecteurs de variante et liants invisibles des émojis, à ignorer. */
    private static boolean invisible(int cp) {
        return cp == 0xFE0F || cp == 0xFE0E || cp == 0x200D;
    }

    /** Autre émoji inconnu (non dessiné) : on le supprime plutôt que de l'afficher en couleur. */
    private static boolean otherEmoji(int cp) {
        return (cp >= 0x1F000 && cp <= 0x1FAFF);
    }

    /** Largeur d'un texte dont les émojis sont remplacés par des icônes. */
    public static float measureText(String t, Paint p) {
        if (t == null) {
            return 0;
        }
        float w = 0, icon = p.getTextSize() * 1.1f;
        StringBuilder run = new StringBuilder();
        for (int i = 0; i < t.length(); ) {
            int cp = t.codePointAt(i);
            i += Character.charCount(cp);
            if (invisible(cp) || otherEmoji(cp) && kindOf(cp) < 0) {
                continue;
            }
            if (kindOf(cp) >= 0) {
                w += p.measureText(run.toString()) + icon;
                run.setLength(0);
            } else {
                run.appendCodePoint(cp);
            }
        }
        return w + p.measureText(run.toString());
    }

    /** Comme Canvas.drawText (alignement du pinceau respecté), avec les icônes à la place des émojis. */
    public static void drawText(Canvas c, String t, float x, float y, Paint p) {
        if (t == null) {
            return;
        }
        boolean plain = true;
        for (int i = 0; i < t.length(); ) {
            int cp = t.codePointAt(i);
            i += Character.charCount(cp);
            if (kindOf(cp) >= 0 || invisible(cp) || otherEmoji(cp)) {
                plain = false;
                break;
            }
        }
        if (plain) {
            c.drawText(t, x, y, p);
            return;
        }
        Paint.Align align = p.getTextAlign();
        float total = measureText(t, p);
        float cx = align == Paint.Align.CENTER ? x - total / 2 : align == Paint.Align.RIGHT ? x - total : x;
        p.setTextAlign(Paint.Align.LEFT);
        float size = p.getTextSize(), icon = size * 1.1f;
        StringBuilder run = new StringBuilder();
        for (int i = 0; i < t.length(); ) {
            int cp = t.codePointAt(i);
            i += Character.charCount(cp);
            if (invisible(cp) || otherEmoji(cp) && kindOf(cp) < 0) {
                continue;
            }
            int k = kindOf(cp);
            if (k >= 0) {
                String r = run.toString();
                c.drawText(r, cx, y, p);
                cx += p.measureText(r);
                run.setLength(0);
                // Icône centrée sur la hauteur des minuscules, un peu plus grande que le texte
                float s = size * 0.95f;
                draw(c, k, cx + (icon - s) / 2, y - size * 0.36f - s / 2, s, p);
                cx += icon;
            } else {
                run.appendCodePoint(cp);
            }
        }
        c.drawText(run.toString(), cx, y, p);
        p.setTextAlign(align);
    }

    /** Dessine l'icône kind dans le carré (x, y, size), à la couleur du pinceau (style restauré ensuite). */
    public static void draw(Canvas c, int kind, float x, float y, float size, Paint paint) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(paint.getColor());
        p.setAlpha(paint.getAlpha());
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
        p.setStrokeWidth(1.9f);
        Paint f = new Paint(p);
        f.setStyle(Paint.Style.FILL);
        Path path = new Path();
        c.save();
        c.translate(x, y);
        c.scale(size / 24f, size / 24f);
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
            case RECAL:
                // Cible (amer virtuel figé) et cercle décalé (amer réel, pas encore dessous)
                c.drawCircle(9.5f, 13.5f, 5, p);
                c.drawCircle(9.5f, 13.5f, 1.3f, f);
                c.drawLine(9.5f, 5.5f, 9.5f, 8.5f, p);
                c.drawLine(9.5f, 18.5f, 9.5f, 21.5f, p);
                c.drawLine(1.5f, 13.5f, 4.5f, 13.5f, p);
                c.drawCircle(14, 9.5f, 7.8f, p);
                break;
            case MOUNTAIN:
                path.moveTo(1.5f, 20);
                path.lineTo(9, 6);
                path.lineTo(13.5f, 14);
                path.lineTo(16, 10.5f);
                path.lineTo(22.5f, 20);
                path.close();
                c.drawPath(path, p);
                break;
            case SEARCH:
                c.drawCircle(10, 10, 6.5f, p);
                c.drawLine(15, 15, 21, 21, p);
                break;
            case STAR:
                star(path, 12, 12.8f, 10, 4.2f);
                c.drawPath(path, p);
                break;
            case ROCKET:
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
                c.drawPath(path, f);
                break;
            case BACK:
                path.moveTo(17, 4.5f);
                path.lineTo(5, 12);
                path.lineTo(17, 19.5f);
                path.close();
                c.drawPath(path, f);
                break;
            case CLOSE:
                c.drawLine(5, 5, 19, 19, p);
                c.drawLine(19, 5, 5, 19, p);
                break;
            case CHECK:
                path.moveTo(4, 12.5f);
                path.lineTo(9.5f, 18);
                path.lineTo(20, 6);
                c.drawPath(path, p);
                break;
            case FOLDER:
                path.moveTo(2.5f, 7);
                path.lineTo(2.5f, 19.5f);
                path.lineTo(21.5f, 19.5f);
                path.lineTo(21.5f, 8);
                path.lineTo(11, 8);
                path.lineTo(9, 5);
                path.lineTo(3.5f, 5);
                path.close();
                c.drawPath(path, p);
                break;
            case BOLT:
                path.moveTo(13.5f, 2);
                path.lineTo(5, 13.5f);
                path.lineTo(11.5f, 13.5f);
                path.lineTo(10.5f, 22);
                path.lineTo(19, 10.5f);
                path.lineTo(12.5f, 10.5f);
                path.close();
                c.drawPath(path, p);
                break;
            case CAMERA:
                path.moveTo(2.5f, 8);
                path.lineTo(7, 8);
                path.lineTo(9, 5);
                path.lineTo(15, 5);
                path.lineTo(17, 8);
                path.lineTo(21.5f, 8);
                path.lineTo(21.5f, 19.5f);
                path.lineTo(2.5f, 19.5f);
                path.close();
                c.drawPath(path, p);
                c.drawCircle(12, 13.3f, 3.8f, p);
                break;
            case VIDEO:
                c.drawRoundRect(new RectF(2.5f, 6.5f, 15.5f, 17.5f), 2, 2, p);
                path.moveTo(15.5f, 10.5f);
                path.lineTo(21.5f, 7);
                path.lineTo(21.5f, 17);
                path.lineTo(15.5f, 13.5f);
                c.drawPath(path, p);
                break;
            case PANORAMA:
                c.drawRoundRect(new RectF(2, 5, 22, 19), 2, 2, p);
                path.moveTo(2, 16);
                path.lineTo(8, 10);
                path.lineTo(12, 14);
                path.lineTo(15, 11);
                path.lineTo(22, 17);
                c.drawPath(path, p);
                c.drawCircle(17, 8.5f, 1.5f, p);
                break;
            case IMAGE:
                c.drawRoundRect(new RectF(3, 3.5f, 21, 20.5f), 2, 2, p);
                path.moveTo(3, 17);
                path.lineTo(9, 11);
                path.lineTo(14, 16);
                path.lineTo(17, 13);
                path.lineTo(21, 17);
                c.drawPath(path, p);
                c.drawCircle(15.5f, 8, 1.6f, p);
                break;
            case DESKTOP:
                c.drawRoundRect(new RectF(2.5f, 3.5f, 21.5f, 16), 1.5f, 1.5f, p);
                c.drawLine(12, 16, 12, 20.5f, p);
                c.drawLine(7.5f, 20.5f, 16.5f, 20.5f, p);
                break;
            case PHONE:
                c.drawRoundRect(new RectF(7, 2.5f, 17, 21.5f), 2.5f, 2.5f, p);
                c.drawLine(10.5f, 18.5f, 13.5f, 18.5f, p);
                break;
            case GALAXY:
                // Spirale à deux bras autour d'un noyau
                for (int arm = 0; arm < 2; arm++) {
                    path.reset();
                    for (int i = 0; i <= 24; i++) {
                        double a = arm * Math.PI + i * 0.22, r = 1.5 + i * 0.36;
                        float px = 12 + (float) (Math.cos(a) * r), py = 12 + (float) (Math.sin(a) * r * 0.65);
                        if (i == 0) {
                            path.moveTo(px, py);
                        } else {
                            path.lineTo(px, py);
                        }
                    }
                    c.drawPath(path, p);
                }
                c.drawCircle(12, 12, 1.6f, f);
                break;
            case COMET:
                c.drawCircle(16.5f, 7.5f, 3.2f, p);
                c.drawLine(14, 10, 3, 21, p);
                c.drawLine(13.2f, 6.5f, 5, 14.5f, p);
                c.drawLine(17.5f, 10.8f, 9.5f, 19, p);
                break;
            case KEYBOARD:
                c.drawRoundRect(new RectF(2, 6, 22, 18), 2, 2, p);
                for (int i = 0; i < 4; i++) {
                    c.drawPoint(6 + i * 4, 10, f);
                    c.drawCircle(6 + i * 4, 10, 0.9f, f);
                }
                c.drawLine(8, 14.5f, 16, 14.5f, p);
                break;
            case HOME:
                path.moveTo(3, 11.5f);
                path.lineTo(12, 3.5f);
                path.lineTo(21, 11.5f);
                path.moveTo(5.5f, 9.5f);
                path.lineTo(5.5f, 20.5f);
                path.lineTo(18.5f, 20.5f);
                path.lineTo(18.5f, 9.5f);
                c.drawPath(path, p);
                c.drawRect(10, 14.5f, 14, 20.5f, p);
                break;
            case COMPASS:
                c.drawCircle(12, 12, 9.5f, p);
                path.moveTo(12, 4.5f);
                path.lineTo(14.5f, 12);
                path.lineTo(12, 19.5f);
                path.lineTo(9.5f, 12);
                path.close();
                c.drawPath(path, p);
                path.reset();
                path.moveTo(12, 4.5f);
                path.lineTo(14.5f, 12);
                path.lineTo(9.5f, 12);
                path.close();
                c.drawPath(path, f);
                break;
            case TRASH:
                c.drawLine(3.5f, 6, 20.5f, 6, p);
                path.moveTo(9, 6);
                path.lineTo(9.5f, 3.5f);
                path.lineTo(14.5f, 3.5f);
                path.lineTo(15, 6);
                path.moveTo(5.5f, 6);
                path.lineTo(7, 21);
                path.lineTo(17, 21);
                path.lineTo(18.5f, 6);
                c.drawPath(path, p);
                c.drawLine(10, 10, 10.3f, 17, p);
                c.drawLine(14, 10, 13.7f, 17, p);
                break;
            case BELL:
            case BELL_OFF:
                path.moveTo(5, 17);
                path.lineTo(19, 17);
                path.quadTo(17, 15, 17, 11);
                path.quadTo(17, 4.5f, 12, 4.5f);
                path.quadTo(7, 4.5f, 7, 11);
                path.quadTo(7, 15, 5, 17);
                c.drawPath(path, p);
                c.drawLine(10.5f, 20, 13.5f, 20, p);
                if (kind == BELL_OFF) {
                    c.drawLine(3.5f, 3.5f, 20.5f, 20.5f, p);
                }
                break;
            case VIBRATE:
                c.drawRoundRect(new RectF(8, 3, 16, 21), 2, 2, p);
                c.drawLine(4.5f, 8, 4.5f, 16, p);
                c.drawLine(19.5f, 8, 19.5f, 16, p);
                c.drawLine(2, 10, 2, 14, p);
                c.drawLine(22, 10, 22, 14, p);
                break;
            case SPEAKER:
            case SPEAKER_LOW:
                path.moveTo(3, 9.5f);
                path.lineTo(7, 9.5f);
                path.lineTo(12, 5);
                path.lineTo(12, 19);
                path.lineTo(7, 14.5f);
                path.lineTo(3, 14.5f);
                path.close();
                c.drawPath(path, p);
                if (kind == SPEAKER) {
                    c.drawArc(new RectF(10, 8, 18, 16), -55, 110, false, p);
                    c.drawArc(new RectF(9, 4, 22, 20), -55, 110, false, p);
                }
                break;
            case SUN:
                c.drawCircle(12, 12, 4.5f, p);
                for (int i = 0; i < 8; i++) {
                    double a = i * Math.PI / 4;
                    float cs = (float) Math.cos(a), sn = (float) Math.sin(a);
                    c.drawLine(12 + cs * 7.5f, 12 + sn * 7.5f, 12 + cs * 10.5f, 12 + sn * 10.5f, p);
                }
                break;
            case PLUS:
                c.drawLine(12, 4, 12, 20, p);
                c.drawLine(4, 12, 20, 12, p);
                break;
            case TIMER:
                c.drawCircle(12, 13.5f, 8, p);
                c.drawLine(12, 13.5f, 12, 9, p);
                c.drawLine(12, 13.5f, 15, 15.5f, p);
                c.drawLine(10, 2.5f, 14, 2.5f, p);
                c.drawLine(12, 2.5f, 12, 5.5f, p);
                break;
            case GAMEPAD:
                c.drawRoundRect(new RectF(2, 7, 22, 18), 5.5f, 5.5f, p);
                c.drawLine(7, 10.5f, 7, 14.5f, p);
                c.drawLine(5, 12.5f, 9, 12.5f, p);
                c.drawCircle(15.5f, 11, 1, f);
                c.drawCircle(18, 13.5f, 1, f);
                break;
            case GUN:
                // Pistolet laser stylisé
                path.moveTo(3, 8);
                path.lineTo(20, 8);
                path.lineTo(20, 12);
                path.lineTo(10, 12);
                path.lineTo(8, 19);
                path.lineTo(4.5f, 19);
                path.lineTo(5.5f, 12);
                path.lineTo(3, 12);
                path.close();
                c.drawPath(path, p);
                c.drawLine(21.5f, 10, 23, 10, p);
                break;
            case SHIELD:
                path.moveTo(12, 2.5f);
                path.lineTo(20, 5.5f);
                path.quadTo(20, 17, 12, 21.5f);
                path.quadTo(4, 17, 4, 5.5f);
                path.close();
                c.drawPath(path, p);
                break;
            case WARNING:
                path.moveTo(12, 3);
                path.lineTo(22, 20.5f);
                path.lineTo(2, 20.5f);
                path.close();
                c.drawPath(path, p);
                c.drawLine(12, 9.5f, 12, 14.5f, p);
                c.drawCircle(12, 17.5f, 0.9f, f);
                break;
            default:
                break;
        }
        c.restore();
    }

    private static void star(Path path, float cx, float cy, float r1, float r2) {
        for (int i = 0; i < 10; i++) {
            double a = Math.PI / 2 + i * Math.PI / 5;
            float r = i % 2 == 0 ? r1 : r2;
            float x = cx + (float) Math.cos(a) * r, y = cy - (float) Math.sin(a) * r;
            if (i == 0) {
                path.moveTo(x, y);
            } else {
                path.lineTo(x, y);
            }
        }
        path.close();
    }
}
