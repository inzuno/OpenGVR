package org.opengvr.core;

import java.util.Locale;

/**
 * Format d'une image ou d'une vidéo : projection (plat, 180°, 360°) et disposition stéréo
 * (mono, côte à côte, haut/bas).
 */
public enum StereoLayout {
    FLAT_MONO("Plat", Projection.FLAT, Stereo.MONO),
    FLAT_SBS("Plat 3D côte à côte", Projection.FLAT, Stereo.SBS),
    FLAT_TB("Plat 3D haut/bas", Projection.FLAT, Stereo.TB),
    PANO360_MONO("360°", Projection.PANO360, Stereo.MONO),
    PANO360_TB("360° 3D haut/bas", Projection.PANO360, Stereo.TB),
    PANO360_SBS("360° 3D côte à côte", Projection.PANO360, Stereo.SBS),
    PANO180_SBS("180° 3D côte à côte", Projection.PANO180, Stereo.SBS),
    PANO180_TB("180° 3D haut/bas", Projection.PANO180, Stereo.TB),
    PANO180_MONO("180°", Projection.PANO180, Stereo.MONO);

    public enum Projection { FLAT, PANO180, PANO360 }

    public enum Stereo { MONO, SBS, TB }

    public final String label;
    public final Projection projection;
    public final Stereo stereo;

    StereoLayout(String label, Projection projection, Stereo stereo) {
        this.label = label;
        this.projection = projection;
        this.stereo = stereo;
    }

    /**
     * Rectangle de texture (u0, v0, largeur, hauteur) vu par un œil (0 = gauche).
     * v = 0 en haut de l'image.
     */
    public float[] eyeRect(int eye) {
        switch (stereo) {
            case SBS:
                return new float[]{eye == 0 ? 0f : 0.5f, 0f, 0.5f, 1f};
            case TB:
                return new float[]{0f, eye == 0 ? 0f : 0.5f, 1f, 0.5f};
            default:
                return new float[]{0f, 0f, 1f, 1f};
        }
    }

    /** Rapport largeur / hauteur d'une vue (un œil) à partir des dimensions du fichier. */
    public float eyeAspect(int width, int height) {
        float a = height > 0 ? (float) width / height : 16f / 9f;
        if (stereo == Stereo.SBS) {
            a /= 2;
        } else if (stereo == Stereo.TB) {
            a *= 2;
        }
        return a;
    }

    public StereoLayout next() {
        StereoLayout[] v = values();
        return v[(ordinal() + 1) % v.length];
    }

    public StereoLayout previous() {
        StereoLayout[] v = values();
        return v[(ordinal() + v.length - 1) % v.length];
    }

    /**
     * Devine le format d'après le nom du fichier (conventions courantes : _360, _180,
     * _TB / _OU / _3DV pour haut/bas, _SBS / _LR / _3DH pour côte à côte) et ses dimensions.
     */
    /** Comme guess(), mais les métadonnées sphériques du fichier passent avant les devinettes. */
    public static StereoLayout guess(String name, int width, int height, SphericalMeta.Result meta) {
        if (meta != null && meta.spherical) {
            boolean tb = meta.stereo == SphericalMeta.STEREO_TB, sbs = meta.stereo == SphericalMeta.STEREO_SBS;
            if (meta.half) {
                return tb ? PANO180_TB : sbs ? PANO180_SBS : PANO180_MONO;
            }
            return tb ? PANO360_TB : sbs ? PANO360_SBS : PANO360_MONO;
        }
        return guess(name, width, height);
    }

    public static StereoLayout guess(String name, int width, int height) {
        String n = name == null ? "" : name.toLowerCase(Locale.ROOT);
        boolean tb = has(n, "tb", "ou", "3dv", "overunder", "over_under", "topbottom", "top_bottom");
        boolean sbs = has(n, "sbs", "lr", "3dh", "sidebyside", "side_by_side", "hsbs", "fsbs");
        boolean p180 = has(n, "180", "vr180");
        boolean p360 = has(n, "360", "vr360", "equirect", "pano");

        if (!p180 && !p360 && width > 0 && height > 0) {
            float a = (float) width / height;
            // Équirectangulaire 2:1 : photos et vidéos 360° (Gear 360 : vidéos 2560 x 1280 et 3840 x 1920)
            if (Math.abs(a - 2f) < 0.02f && width >= 1900) {
                p360 = true;
            }
        }
        if (p180) {
            if (tb) {
                return PANO180_TB;
            }
            // Le VR180 est presque toujours en côte à côte (image 2:1)
            return sbs || width >= 2 * height ? PANO180_SBS : PANO180_MONO;
        }
        if (p360) {
            return sbs ? PANO360_SBS : tb ? PANO360_TB : PANO360_MONO;
        }
        if (sbs) {
            return FLAT_SBS;
        }
        if (tb) {
            return FLAT_TB;
        }
        return FLAT_MONO;
    }

    private static boolean has(String n, String... tags) {
        for (String t : tags) {
            // Le motif doit être séparé par un caractère non alphanumérique (ex. « film_sbs.mp4 »)
            int i = n.indexOf(t);
            while (i >= 0) {
                boolean before = i == 0 || !Character.isLetterOrDigit(n.charAt(i - 1));
                int e = i + t.length();
                boolean after = e >= n.length() || !Character.isLetterOrDigit(n.charAt(e));
                if (before && after) {
                    return true;
                }
                i = n.indexOf(t, i + 1);
            }
        }
        return false;
    }
}
