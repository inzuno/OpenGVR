package org.opengvr.star;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.MotionEvent;
import android.view.View;

import java.io.BufferedInputStream;
import java.io.DataInputStream;

/**
 * Aperçu du cadrage : le ciel autour d'un astre, à l'échelle réelle dans le champ du montage. Les étoiles viennent
 * du catalogue ; objets du ciel profond, Soleil, Lune et planètes sont dessinés à leur vraie taille apparente.
 */
final class PreviewView extends View {
    /** Rayons équatoriaux (km), dans l'ordre d'Ephemeris. */
    private static final double[] RADIUS = {695700, 1737.4, 2439.7, 6051.8, 3396.2, 71492, 60268, 25559, 24764, 1188.3};
    private static float[] stars;

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float dp;
    boolean night, round;
    private float fw = 5, fh = 5;
    private final float[] f = {0, 0, -1}, u = {0, 1, 0}, r = {1, 0, 0};
    private float[] zenith = {0, 1, 0};
    private Ephemeris eph;
    private float lx, ly;

    PreviewView(Context c) {
        super(c);
        dp = getResources().getDisplayMetrics().density;
        if (stars == null) load(c);
    }

    private static void load(Context c) {
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(c.getAssets().open("ciel/etoiles.bin"), 1 << 16))) {
            int n = in.readInt();
            float[] s = new float[n * 4];
            for (int i = 0; i < n; i++) {
                float[] v = new float[8];
                for (int k = 0; k < 8; k++) v[k] = in.readFloat();
                s[i * 4] = v[0];
                s[i * 4 + 1] = v[1];
                s[i * 4 + 2] = v[2];
                s[i * 4 + 3] = v[7];
            }
            stars = s;
        } catch (Exception e) {
            stars = new float[0];
        }
    }

    /** Centre l'aperçu sur une direction du ciel ; zenith : direction du zénith (haut de l'image). */
    void center(float[] dir, float[] zenith, Ephemeris eph) {
        this.zenith = zenith;
        this.eph = eph;
        System.arraycopy(dir, 0, f, 0, 3);
        basis();
    }

    void field(float w, float h, boolean round) {
        fw = w;
        fh = h;
        this.round = round;
        invalidate();
    }

    private void basis() {
        norm(f);
        float d = dot(zenith, f);
        for (int k = 0; k < 3; k++) u[k] = zenith[k] - d * f[k];
        if (dot(u, u) < 1e-6f) {
            u[0] = 0;
            u[1] = 0;
            u[2] = 1;
        }
        norm(u);
        r[0] = f[1] * u[2] - f[2] * u[1];
        r[1] = f[2] * u[0] - f[0] * u[2];
        r[2] = f[0] * u[1] - f[1] * u[0];
        invalidate();
    }

    private static float dot(float[] a, float[] b) {
        return a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
    }

    private static void norm(float[] a) {
        float l = (float) Math.sqrt(dot(a, a));
        for (int k = 0; k < 3; k++) a[k] /= l;
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_MOVE) {
            float k = 1 / scale(), dx = (e.getX() - lx) * k, dy = (e.getY() - ly) * k;
            for (int i = 0; i < 3; i++) f[i] += -r[i] * dx + u[i] * dy;
            basis();
        }
        lx = e.getX();
        ly = e.getY();
        return true;
    }

    /** Pixels par unité de tangente : le cadre occupe l'essentiel de la vue. */
    private float scale() {
        float tw = (float) Math.tan(Math.toRadians(fw / 2)), th = (float) Math.tan(Math.toRadians(fh / 2));
        return Math.min(getWidth() * 0.44f / tw, getHeight() * 0.44f / th);
    }

    private int col(int rgb, int alpha) {
        if (!night) return rgb & 0xFFFFFF | alpha << 24;
        int l = Math.round(Color.red(rgb) * 0.3f + Color.green(rgb) * 0.59f + Color.blue(rgb) * 0.11f);
        return Color.argb(alpha, Math.min(255, 40 + l * 3 / 4), 0, 0);
    }

    private final float[] at = new float[2];

    private boolean project(float x, float y, float z, float s) {
        float d = x * f[0] + y * f[1] + z * f[2];
        if (d < 0.2f) return false;
        at[0] = getWidth() / 2f + (x * r[0] + y * r[1] + z * r[2]) / d * s;
        at[1] = getHeight() / 2f - (x * u[0] + y * u[1] + z * u[2]) / d * s;
        return true;
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight(), s = scale(), cx = w / 2, cy = h / 2;
        c.drawColor(night ? 0xFF000000 : 0xFF05070F);
        p.setStyle(Paint.Style.FILL);
        // Objets étendus : lueur à leur taille réelle, contour en pointillés
        for (int i = 0; i < DeepSky.ALL.length; i++) {
            float[] v = DeepSky.ALL[i].dir(), z = DeepSky.SIZE[i];
            if (!project(v[0], v[1], v[2], s)) continue;
            float x = at[0], y = at[1], a = (float) Math.toRadians(z[0] / 60) / 2 * s, b = (float) Math.toRadians(z[1] / 60) / 2 * s;
            if (x < -a - 40 || x > w + a + 40 || y < -a - 40 || y > h + a + 40) continue;
            boolean pair = DeepSky.ALL[i].type.startsWith("Étoile");
            // Nord du ciel à cet endroit, pour orienter le grand axe
            float nx = -v[0] * v[1], ny = 1 - v[1] * v[1], nz = -v[2] * v[1], e = 0.002f, x0 = x, y0 = y;
            float turn = 0;
            if (project(v[0] + nx * e, v[1] + ny * e, v[2] + nz * e, s)) turn = (float) Math.toDegrees(Math.atan2(at[0] - x0, y0 - at[1])) - z[2];
            c.save();
            c.rotate(turn, x, y);
            if (!pair) {
                c.save();
                c.translate(x, y);
                c.scale(Math.max(b, 1) / Math.max(a, 1), 1);
                int g = DeepSky.ALL[i].type.startsWith("Nébuleuse") ? 0xE06A8A : 0xAFC4FF;
                p.setShader(new RadialGradient(0, 0, Math.max(a, 1), new int[]{col(g, 190), col(g, 80), col(g, 0)}, new float[]{0, 0.5f, 1}, Shader.TileMode.CLAMP));
                c.drawCircle(0, 0, Math.max(a, 1), p);
                p.setShader(null);
                c.restore();
            }
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(dp);
            p.setColor(col(0x9FD0FF, 150));
            p.setPathEffect(new android.graphics.DashPathEffect(new float[]{5 * dp, 5 * dp}, 0));
            float aa = Math.max(a, 5 * dp), bb = Math.max(b, 5 * dp);
            c.drawOval(new RectF(x - bb, y - aa, x + bb, y + aa), p);
            p.setPathEffect(null);
            p.setStyle(Paint.Style.FILL);
            c.restore();
            label(c, DeepSky.ALL[i].name, x, Math.min(h - 6 * dp, y + aa + 14 * dp));
        }
        // Étoiles : disque d'autant plus gros qu'elles brillent
        for (int i = 0; i < stars.length; i += 4) {
            if (!project(stars[i], stars[i + 1], stars[i + 2], s) || at[0] < 0 || at[0] > w || at[1] < 0 || at[1] > h) continue;
            float m = stars[i + 3];
            p.setColor(col(0xFFFFFF, Math.round(Math.max(130, Math.min(255, 300 - 18 * m)))));
            c.drawCircle(at[0], at[1], Math.max(0.9f, 4f - 0.42f * m) * dp, p);
        }
        for (int i = Math.min(RADIUS.length, Ephemeris.COUNT) - 1; eph != null && i >= 0; i--) {
            float[] v = eph.dir[i];
            if (!project(v[0], v[1], v[2], s)) continue;
            float q = angular(eph, i) / 2 * s, x = at[0], y = at[1];
            if (x < -q || x > w + q || y < -q || y > h + q) continue;
            p.setColor(col(i == Ephemeris.SUN ? 0xFFD36A : i == Ephemeris.MOON ? 0xCFCBC2 : i == Ephemeris.MARS ? 0xE08A5A : 0xF0DFC0, 255));
            c.drawCircle(x, y, Math.max(q, 1.6f * dp), p);
            if (i == Ephemeris.SATURN) {
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(Math.max(dp, q * 0.35f));
                c.drawOval(new RectF(x - q * 2, y - q * 0.6f, x + q * 2, y + q * 0.6f), p);
                p.setStyle(Paint.Style.FILL);
            }
            label(c, Ephemeris.NAMES[i], x, y + Math.max(q, 2 * dp) + 14 * dp);
        }
        // Hors du champ : assombri ; bord du champ
        float a = (float) Math.tan(Math.toRadians(fw / 2)) * s, b = (float) Math.tan(Math.toRadians(fh / 2)) * s;
        Path out = new Path();
        out.setFillType(Path.FillType.EVEN_ODD);
        out.addRect(0, 0, w, h, Path.Direction.CW);
        if (round) out.addCircle(cx, cy, a, Path.Direction.CW);
        else out.addRect(cx - a, cy - b, cx + a, cy + b, Path.Direction.CW);
        p.setColor(0xB0000000);
        c.drawPath(out, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1.6f * dp);
        p.setColor(col(0xFFD25A, 255));
        if (round) c.drawCircle(cx, cy, a, p);
        else c.drawRect(cx - a, cy - b, cx + a, cy + b, p);
        p.setStyle(Paint.Style.FILL);
    }

    private void label(Canvas c, String t, float x, float y) {
        p.setTextSize(12 * dp);
        p.setTextAlign(Paint.Align.CENTER);
        p.setColor(col(0xBFD8FF, 220));
        c.drawText(t, x, y, p);
    }

    /** Diamètre apparent d'un astre du système solaire (radians). */
    static float angular(Ephemeris e, int i) {
        double km = i == Ephemeris.MOON ? e.distance[i] * 6378.137 : e.distance[i] * 149597870.7;
        return i < RADIUS.length && km > 0 ? (float) (2 * Math.asin(Math.min(1, RADIUS[i] / km))) : 0;
    }
}
