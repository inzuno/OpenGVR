package org.opengvr.core;

import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.os.Build;
import android.util.Range;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Objectifs arrière disponibles (grand-angle, principal, téléobjectif). Les téléphones récents
 * les regroupent derrière une seule caméra « logique » : on choisit l'objectif par le rapport de
 * zoom (CONTROL_ZOOM_RATIO, Android 11+), et le téléphone bascule lui-même sur le bon capteur,
 * comme l'appareil photo Samsung. Sans ce réglage (Galaxy S9...), seul l'objectif principal existe.
 */
public final class CameraLenses {
    public static final int MAIN = 0, WIDE = 1, TELE = 2;
    public static final String[] NAMES = {"Principal", "Grand-angle", "Téléobjectif"};

    public static class Lens {
        public final int kind;
        public final float ratio;

        public Lens(int kind, float ratio) {
            this.kind = kind;
            this.ratio = ratio;
        }

        /** « 0,6× », « 1× », « 3× ». */
        public String label() {
            return (ratio == Math.round(ratio) ? String.valueOf(Math.round(ratio))
                    : String.format(Locale.FRANCE, "%.1f", ratio)) + "×";
        }

        public String name() {
            return NAMES[kind] + " " + label();
        }
    }

    private CameraLenses() {
    }

    private static List<Lens> cached;

    /** Objectifs de la caméra arrière principale du téléphone (mis en cache). */
    public static synchronized List<Lens> available(android.content.Context context) {
        if (cached == null) {
            try {
                CameraManager cm = (CameraManager) context.getSystemService(android.content.Context.CAMERA_SERVICE);
                for (String id : cm.getCameraIdList()) {
                    CameraCharacteristics ch = cm.getCameraCharacteristics(id);
                    Integer f = ch.get(CameraCharacteristics.LENS_FACING);
                    if (f != null && f == CameraCharacteristics.LENS_FACING_BACK) {
                        cached = list(cm, ch);
                        break;
                    }
                }
            } catch (Exception ignored) {
            }
            if (cached == null) {
                cached = new ArrayList<>();
                cached.add(new Lens(MAIN, 1f));
            }
        }
        return cached;
    }

    /** Plage du rapport de zoom de la caméra (null si le téléphone ne le gère pas). */
    public static Range<Float> zoomRange(CameraCharacteristics ch) {
        if (Build.VERSION.SDK_INT < 30) {
            return null;
        }
        return ch.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE);
    }

    /** Objectifs disponibles, du plus large au plus serré ; le principal est toujours présent. */
    public static List<Lens> list(CameraManager cm, CameraCharacteristics ch) {
        List<Lens> l = new ArrayList<>();
        Range<Float> r = zoomRange(ch);
        if (r != null && r.getLower() < 0.95f) {
            l.add(new Lens(WIDE, Math.round(r.getLower() * 10) / 10f));
        }
        l.add(new Lens(MAIN, 1f));
        float tele = teleRatio(cm, ch);
        if (r != null && tele > 1.8f && tele <= r.getUpper() + 0.01f) {
            l.add(new Lens(TELE, tele));
        }
        return l;
    }

    /** Objectif d'un type donné, ou le principal s'il n'existe pas sur ce téléphone. */
    public static Lens find(List<Lens> lenses, int kind) {
        for (Lens x : lenses) {
            if (x.kind == kind) {
                return x;
            }
        }
        for (Lens x : lenses) {
            if (x.kind == MAIN) {
                return x;
            }
        }
        return lenses.get(0);
    }

    /** Rapport focale du téléobjectif / focale principale, d'après les capteurs physiques. */
    private static float teleRatio(CameraManager cm, CameraCharacteristics ch) {
        if (Build.VERSION.SDK_INT < 28) {
            return 0;
        }
        float main = focal(ch);
        float sensorMain = sensorWidth(ch);
        if (main <= 0 || sensorMain <= 0) {
            return 0;
        }
        // Champ équivalent : focale ramenée à la largeur du capteur principal
        float best = 0;
        try {
            for (String id : ch.getPhysicalCameraIds()) {
                CameraCharacteristics p = cm.getCameraCharacteristics(id);
                float f = focal(p), w = sensorWidth(p);
                if (f > 0 && w > 0) {
                    float ratio = (f / w) / (main / sensorMain);
                    if (ratio > best) {
                        best = ratio;
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return Math.round(best);
    }

    private static float focal(CameraCharacteristics ch) {
        float[] f = ch.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS);
        return f != null && f.length > 0 ? f[0] : 0;
    }

    private static float sensorWidth(CameraCharacteristics ch) {
        android.util.SizeF s = ch.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE);
        return s != null ? s.getWidth() : 0;
    }

    /** Champ horizontal vu à travers un rapport de zoom donné. */
    public static float fovForRatio(float mainFov, float ratio) {
        return (float) (2 * Math.atan(Math.tan(mainFov / 2) / ratio));
    }
}
