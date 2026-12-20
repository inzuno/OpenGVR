package org.opengvr.photo;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Shader;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * Panorama horizontal simple : des photos prises en tournant la tête (la caméra est fixée au
 * casque) sont posées côte à côte selon l'angle de la tête au moment de la prise, avec un
 * fondu sur les bords pour masquer les raccords (projection cylindrique approchée).
 */
public class Panorama {
    private static final int SHOT_WIDTH = 1600;

    private static class Shot {
        final Bitmap bitmap;
        final float yawDeg;

        Shot(Bitmap b, float y) {
            bitmap = b;
            yawDeg = y;
        }
    }

    private final List<Shot> shots = new ArrayList<>();
    private final float hfovDeg;

    public Panorama(float horizontalFovRad) {
        hfovDeg = (float) Math.toDegrees(horizontalFovRad);
    }

    public int count() {
        return shots.size();
    }

    /** Ajoute une photo prise avec la tête tournée de yawDeg (positif = vers la gauche). */
    public void add(byte[] jpeg, float yawDeg) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(jpeg, 0, jpeg.length, o);
        int sample = 1;
        while (o.outWidth / sample > SHOT_WIDTH * 1.5f) {
            sample *= 2;
        }
        o.inJustDecodeBounds = false;
        o.inSampleSize = sample;
        Bitmap b = BitmapFactory.decodeByteArray(jpeg, 0, jpeg.length, o);
        if (b == null) {
            return;
        }
        int rot = exifRotation(jpeg);
        if (rot != 0) {
            // Orientation indiquée seulement dans l'EXIF (téléphone retourné) : on l'applique
            android.graphics.Matrix m = new android.graphics.Matrix();
            m.postRotate(rot);
            Bitmap r = Bitmap.createBitmap(b, 0, 0, b.getWidth(), b.getHeight(), m, true);
            b.recycle();
            b = r;
        }
        if (b.getWidth() > SHOT_WIDTH) {
            Bitmap s = Bitmap.createScaledBitmap(b, SHOT_WIDTH, b.getHeight() * SHOT_WIDTH / b.getWidth(), true);
            b.recycle();
            b = s;
        }
        shots.add(new Shot(b, yawDeg));
    }

    private static int exifRotation(byte[] jpeg) {
        if (android.os.Build.VERSION.SDK_INT < 24) {
            return 0;
        }
        try {
            android.media.ExifInterface e = new android.media.ExifInterface(new java.io.ByteArrayInputStream(jpeg));
            switch (e.getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, 1)) {
                case android.media.ExifInterface.ORIENTATION_ROTATE_90: return 90;
                case android.media.ExifInterface.ORIENTATION_ROTATE_180: return 180;
                case android.media.ExifInterface.ORIENTATION_ROTATE_270: return 270;
                default: return 0;
            }
        } catch (Exception ex) {
            return 0;
        }
    }

    /** Assemble les photos et renvoie le JPEG du panorama (ou null). */
    public byte[] build() {
        if (shots.isEmpty()) {
            return null;
        }
        int w = shots.get(0).bitmap.getWidth(), h = shots.get(0).bitmap.getHeight();
        float pxPerDeg = w / hfovDeg;
        float maxYaw = -Float.MAX_VALUE, minYaw = Float.MAX_VALUE;
        for (Shot s : shots) {
            maxYaw = Math.max(maxYaw, s.yawDeg);
            minYaw = Math.min(minYaw, s.yawDeg);
        }
        int total = Math.min(16000, Math.round((maxYaw - minYaw) * pxPerDeg) + w);
        Bitmap out = Bitmap.createBitmap(total, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        c.drawColor(Color.BLACK);

        int feather = w / 6;
        Paint maskPaint = new Paint();
        maskPaint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));
        Paint draw = new Paint(Paint.FILTER_BITMAP_FLAG);
        boolean first = true;
        // Tourner la tête vers la droite fait diminuer le lacet : x croît vers la droite
        for (Shot s : shots) {
            float x = (maxYaw - s.yawDeg) * pxPerDeg;
            Bitmap piece = s.bitmap.copy(Bitmap.Config.ARGB_8888, true);
            if (!first) {
                // Fondu sur les deux bords pour se mêler aux voisines
                Canvas pc = new Canvas(piece);
                maskPaint.setShader(new LinearGradient(0, 0, feather, 0, 0x00000000, 0xFF000000, Shader.TileMode.CLAMP));
                pc.drawRect(0, 0, feather, h, maskPaint);
                maskPaint.setShader(new LinearGradient(w - feather, 0, w, 0, 0xFF000000, 0x00000000, Shader.TileMode.CLAMP));
                pc.drawRect(w - feather, 0, w, h, maskPaint);
            }
            c.drawBitmap(piece, x, 0, draw);
            piece.recycle();
            first = false;
        }
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        out.compress(Bitmap.CompressFormat.JPEG, 92, bos);
        out.recycle();
        for (Shot s : shots) {
            s.bitmap.recycle();
        }
        shots.clear();
        return bos.toByteArray();
    }

    public void clear() {
        for (Shot s : shots) {
            s.bitmap.recycle();
        }
        shots.clear();
    }
}
