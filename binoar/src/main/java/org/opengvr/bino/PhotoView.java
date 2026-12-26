package org.opengvr.bino;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;

import java.util.ArrayList;
import java.util.List;

/** Photo avec les noms et les crêtes par-dessus : pincer et glisser pour explorer, toucher un nom pour sa fiche. */
class PhotoView extends View {
    interface Listener {
        void onPlace(Place p);

        /** Photo suivante (1) ou précédente (-1). @return faux s'il n'y en a pas */
        boolean onSwipe(int direction);

        /** Toucher hors d'un nom : montrer ou cacher les boutons. */
        void onEmptyTap();
    }

    private final Listener listener;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final float dp;
    private Bitmap photo;
    private PhotoData data;
    double minDist, maxDist = 1e9;
    /** Familles affichées. */
    int kinds = Place.FILTERS[0];
    boolean names = true, crests = true;
    /** Recalage : glisser déplace les noms et les crêtes sur la photo fixe. */
    boolean aligning;
    private float scale = 1, panX, panY;
    /** Déplacement pendant un balayage vers la photo voisine. */
    private float slide;
    private final List<RectF> boxes = new ArrayList<>();
    private final List<Place> boxed = new ArrayList<>();

    PhotoView(Context c, Listener l) {
        super(c);
        listener = l;
        dp = getResources().getDisplayMetrics().density;
    }

    void show(Bitmap b, PhotoData d) {
        photo = b;
        data = d;
        scale = 1;
        panX = panY = slide = 0;
        invalidate();
    }

    /** Lieu choisi pour caler une photo importée : mis en évidence. */
    Place focus;

    void setData(PhotoData d) {
        data = d;
        focus = null;
        invalidate();
    }

    Bitmap bitmap() {
        return photo;
    }

    int imageWidth() {
        return photo.getWidth();
    }

    int imageHeight() {
        return photo.getHeight();
    }

    private float fit(int w, int h) {
        return Math.min((float) w / photo.getWidth(), (float) h / photo.getHeight());
    }

    @Override
    protected void onDraw(Canvas c) {
        c.drawColor(Color.BLACK);
        if (photo == null) {
            return;
        }
        float k = fit(getWidth(), getHeight()) * scale, w = photo.getWidth() * k, h = photo.getHeight() * k;
        // L'image ne sort pas de l'écran
        panX = w <= getWidth() ? 0 : Math.max(-(w - getWidth()) / 2, Math.min((w - getWidth()) / 2, panX));
        panY = h <= getHeight() ? 0 : Math.max(-(h - getHeight()) / 2, Math.min((h - getHeight()) / 2, panY));
        float cx = getWidth() / 2f + panX + slide, cy = getHeight() / 2f + panY;
        c.drawBitmap(photo, null, new RectF(cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2), paint);
        c.save();
        c.clipRect(cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2);
        overlay(c, cx, cy, w, h, dp);
        c.restore();
    }

    /** Position d'une direction dans l'image centrée en (cx, cy), ou null derrière la caméra. */
    private float[] project(double az, double el, float cx, float cy, float f) {
        float[] v = Align.mul(data.view, Geo.dir(az, el));
        return v[2] > -0.1f ? null : new float[]{cx - f * v[0] / v[2], cy + f * v[1] / v[2]};
    }

    private void overlay(Canvas c, float cx, float cy, float w, float h, float unit) {
        boxes.clear();
        boxed.clear();
        if (data == null) {
            return;
        }
        float f = Math.max(w, h) / 2 / data.tan;
        if (crests) {
            Path sky = new Path(), near = new Path(), far = new Path();
            // Pendant un calage, tout le tour d'horizon est chargé : on saute vite ce qui est hors de l'image
            float centre = data.angles()[0];
            double reach = Math.abs(data.angles()[1]) > 40 ? 180 : Math.toDegrees(Math.atan(data.tan)) * 1.3 + 8;
            for (int i = 0; i + 4 < data.crests.length; i += 5) {
                if (Math.abs(Geo.wrap(data.crests[i] / 10.0 - centre)) > reach) {
                    continue;
                }
                float[] a = project(data.crests[i] / 10.0, data.crests[i + 1] / 100.0, cx, cy, f);
                float[] b = project((data.crests[i] + 1) / 10.0, data.crests[i + 2] / 100.0, cx, cy, f);
                if (a != null && b != null) {
                    Path p = data.crests[i + 4] == 1 ? sky : data.crests[i + 3] < 100 ? near : far;
                    p.moveTo(a[0], a[1]);
                    p.lineTo(b[0], b[1]);
                }
            }
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND);
            Path[] all = {near, far, sky};
            int[] colors = {Color.argb(190, 255, 200, 80), Color.argb(190, 170, 230, 255), Color.argb(235, 255, 225, 140)};
            for (int i = 0; i < 3; i++) {
                paint.setStrokeWidth(3.2f * unit);
                paint.setColor(Color.argb(90, 0, 0, 0));
                c.drawPath(all[i], paint);
                paint.setStrokeWidth(1.4f * unit);
                paint.setColor(colors[i]);
                c.drawPath(all[i], paint);
            }
            paint.setStyle(Paint.Style.FILL);
        }
        if (!names) {
            return;
        }
        float[] mark = focus == null || !aligning ? null : project(focus.az, focus.el, cx, cy, f);
        if (mark != null) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(2 * unit);
            paint.setColor(Color.rgb(255, 224, 96));
            c.drawCircle(mark[0], mark[1], 14 * unit, paint);
            paint.setStyle(Paint.Style.FILL);
        }
        float t = 13 * unit, bh = t * 2.3f;
        RectF image = new RectF(cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2);
        List<Place> order = data.places;
        if (mark != null) {
            order = new ArrayList<>(order.size() + 1);   // le lieu qui sert au calage a toujours son nom
            order.add(focus);
            order.addAll(data.places);
        }
        boolean first = mark != null;
        for (Place p : order) {
            if (p == focus && mark != null && !first) {
                continue;
            }
            first = false;
            float[] a = project(p.az, p.el, cx, cy, f);
            if (p != focus && (kinds >> p.kind & 1) == 0 || p.dist < minDist || p.dist > maxDist || a == null || !image.contains(a[0], a[1])) {
                continue;
            }
            paint.setTypeface(Typeface.DEFAULT_BOLD);
            paint.setTextSize(t);
            float bw = paint.measureText(p.name);
            paint.setTypeface(Typeface.DEFAULT);
            paint.setTextSize(t * 0.8f);
            bw = Math.max(bw, paint.measureText(p.details())) + t * 0.8f;
            // Étiquette gardée entière dans l'image, même pour un lieu au bord
            RectF box = null;
            for (int n = 0; n < 15 && box == null; n++) {
                float bx = Math.max(image.left + bw / 2, Math.min(image.right - bw / 2, a[0] + Labels.SIDE[n % 3] * bw));
                float bottom = a[1] - bh * (0.5f + n / 3 * 1.08f);
                RectF b = new RectF(bx - bw / 2, bottom - bh, bx + bw / 2, bottom);
                boolean free = b.top >= image.top;
                for (RectF o : boxes) {
                    free &= !RectF.intersects(o, b) && !(a[0] > o.left && a[0] < o.right && o.bottom > b.bottom && o.top < a[1]);
                }
                box = free ? b : null;
            }
            if (box == null) {
                continue;
            }
            boxes.add(box);
            boxed.add(p);
            int color = Place.COLORS[p.kind];
            paint.setStrokeWidth(3 * unit);
            paint.setColor(Color.argb(110, 0, 0, 0));
            c.drawLine(a[0], a[1], a[0], box.bottom, paint);
            paint.setStrokeWidth(1.3f * unit);
            paint.setColor(color);
            c.drawLine(a[0], a[1], a[0], box.bottom, paint);
            c.drawCircle(a[0], a[1], 2.6f * unit, paint);
            paint.setColor(Color.argb(175, 8, 14, 30));
            c.drawRoundRect(box, t * 0.35f, t * 0.35f, paint);
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setColor(color);
            paint.setTypeface(Typeface.DEFAULT_BOLD);
            paint.setTextSize(t);
            c.drawText(p.name, box.centerX(), box.top + t * 1.08f, paint);
            paint.setTypeface(Typeface.DEFAULT);
            paint.setTextSize(t * 0.8f);
            paint.setColor(Color.rgb(215, 224, 240));
            c.drawText(p.details(), box.centerX(), box.top + t * 1.98f, paint);
            paint.setTextAlign(Paint.Align.LEFT);
        }
    }

    /** Copie de la photo avec les noms dessinés dedans (sans aucune donnée de position). */
    Bitmap flatten() {
        Bitmap b = photo.copy(Bitmap.Config.ARGB_8888, true);
        float w = b.getWidth(), h = b.getHeight();
        overlay(new Canvas(b), w / 2, h / 2, w, h, Math.min(w, h) / 400);
        invalidate();
        return b;
    }

    // --- Gestes ---

    private float lastX, lastY, downX, downY;
    private boolean single;
    private final ScaleGestureDetector scaler = new ScaleGestureDetector(getContext(), new ScaleGestureDetector.SimpleOnScaleGestureListener() {
        @Override
        public boolean onScale(ScaleGestureDetector d) {
            float old = scale;
            scale = Math.max(1, Math.min(12, scale * d.getScaleFactor()));
            // Le point pincé reste sous les doigts
            float k = scale / old, fx = d.getFocusX() - getWidth() / 2f, fy = d.getFocusY() - getHeight() / 2f;
            panX = fx - (fx - panX) * k;
            panY = fy - (fy - panY) * k;
            invalidate();
            return true;
        }
    });

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        scaler.onTouchEvent(e);
        float x = e.getX(), y = e.getY();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                single = true;
                downX = x;
                downY = y;
                break;
            case MotionEvent.ACTION_CANCEL:
                slide = 0;
                invalidate();
                break;
            case MotionEvent.ACTION_POINTER_DOWN:
                single = false;
                slide = 0;
                break;
            case MotionEvent.ACTION_MOVE:
                if (single && photo != null) {
                    if (aligning && data != null) {
                        shift(x - lastX, y - lastY);
                    } else if (scale < 1.02f) {
                        slide = Math.abs(x - downX) > 12 * dp ? x - downX : 0;
                    } else {
                        panX += x - lastX;
                        panY += y - lastY;
                    }
                    invalidate();
                }
                break;
            case MotionEvent.ACTION_UP:
                if (slide != 0) {
                    boolean far = Math.abs(slide) > Math.min(getWidth() * 0.18f, 90 * dp) && Math.abs(slide) > Math.abs(y - downY);
                    if (!far || !listener.onSwipe(slide < 0 ? 1 : -1)) {
                        slide = 0;
                        invalidate();
                    }
                } else if (single && !aligning && Math.hypot(x - downX, y - downY) < 10 * dp) {
                    boolean hit = false;
                    for (int i = 0; i < boxes.size(); i++) {
                        if (boxes.get(i).contains(x, y)) {
                            listener.onPlace(boxed.get(i));
                            hit = true;
                            break;
                        }
                    }
                    if (!hit) {
                        listener.onEmptyTap();
                    }
                }
                break;
            default:
                break;
        }
        lastX = x;
        lastY = y;
        return true;
    }

    /** Tourne le décor (cap et hauteur) pour qu'il suive le doigt. */
    private void shift(float dx, float dy) {
        float k = fit(getWidth(), getHeight()) * scale;
        float f = Math.max(photo.getWidth(), photo.getHeight()) * k / 2 / data.tan;
        float[] g = data.angles();
        double r = Math.toRadians(g[2]), x = dx * Math.cos(r) - dy * Math.sin(r), y = dx * Math.sin(r) + dy * Math.cos(r);
        double az = g[0] - Math.toDegrees(Math.atan(x / f)) / Math.max(0.2, Math.cos(Math.toRadians(g[1])));
        double el = Math.max(-60, Math.min(60, g[1] + Math.toDegrees(Math.atan(y / f))));
        data.orient(az, el, g[2]);
    }
}
