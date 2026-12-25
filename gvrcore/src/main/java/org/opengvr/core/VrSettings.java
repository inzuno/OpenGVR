package org.opengvr.core;

import android.content.Context;
import android.content.SharedPreferences;
import android.preference.PreferenceManager;

/**
 * Réglages Gear VR, lus dans les SharedPreferences par défaut de l'application
 * (ce qui permet de les exposer dans l'écran de préférences de l'appli hôte).
 */
public class VrSettings {
    public static final String KEY_ENABLED = "gvr_enabled";
    public static final String KEY_LENS_SEP = "gvr_lens_sep_mm";
    public static final String KEY_VERT_OFFSET = "gvr_vert_offset_mm";
    public static final String KEY_DISTORTION_SCALE = "gvr_distortion_scale";
    public static final String KEY_CHROMA = "gvr_chroma";
    public static final String KEY_FOV = "gvr_fov_deg";
    public static final String KEY_PREDICT = "gvr_predict_ms";
    public static final String KEY_SCREEN_DIST = "gvr_screen_dist_cm";
    public static final String KEY_SCREEN_SIZE = "gvr_screen_width_cm";
    public static final String KEY_REVERSE = "gvr_reverse_landscape";
    public static final String KEY_CTRL_MODE = "gvr_ctrl_mode";
    public static final String KEY_CTRL_HAND = "gvr_ctrl_left_hand";
    public static final String KEY_DPI = "gvr_dpi";
    public static final String KEY_CURVED = "gvr_curved";
    public static final String KEY_CTRL_DRIFT = "gvr_ctrl_drift_mdeg";
    public static final String KEY_CTRL_CAL = "gvr_ctrl_cal_s";
    public static final String KEY_BG_MODE = "gvr_bg_mode";
    public static final String KEY_BG_COLOR = "gvr_bg_color";
    public static final String KEY_AR_43 = "gvr_ar_4_3";
    public static final String KEY_CAM_TURNS = "gvr_cam_turns";
    public static final String KEY_CAM_LENS = "gvr_cam_lens";
    public static final String KEY_CTRL_AUTO_BIAS = "gvr_ctrl_auto_bias";
    public static final String KEY_TV = "gvr_tv";
    public static final String KEY_DEBUG = "gvr_debug";

    /** Fonds possibles de la scène cinéma. */
    public static final int BG_GRID = 0, BG_BLACK = 1, BG_GREY = 2, BG_WHITE = 3, BG_COLOR = 4, BG_CAMERA = 5;
    public static final String[] BG_NAMES = {"Sol quadrillé", "Noir", "Gris", "Blanc", "Couleur", "Réalité augmentée"};

    public static final String CTRL_MODE_POINTER = "pointer";
    public static final String CTRL_MODE_TRACKPAD = "trackpad";

    /** Écart entre les centres des lentilles (m). Gear VR : 62 mm. */
    public float lensSeparation;
    /** Décalage vertical du centre des lentilles par rapport au centre de l'écran (m). */
    public float verticalOffset;
    /** Facteur multiplicatif appliqué à la courbe de distorsion (1 = profil Gear VR d'origine). */
    public float distortionScale;
    public boolean chromaCorrection;
    /** Demi-champ de vision rendu par œil (degrés). */
    public float halfFovDeg;
    /** Prédiction de mouvement de la tête (secondes). */
    public float predictionSeconds;
    /** Distance de l'écran virtuel (m). */
    public float screenDistance;
    /** Largeur de l'écran virtuel (m). */
    public float screenWidth;
    public boolean reverseLandscape;
    public String controllerMode;
    public boolean leftHanded;
    /** Densité de l'écran forcée (0 = valeur fournie par Android). */
    public float dpiOverride;
    public boolean curvedScreen;
    /** Correction de la dérive de la manette autour de la verticale (degrés par seconde, + = vers la gauche). */
    public float controllerDrift;
    /** Durée (s) pendant laquelle la manette doit rester retournée et immobile pour se calibrer. */
    public int controllerCalibrationSeconds;
    /** Correction automatique de la dérive quand la manette est immobile. */
    public boolean controllerAutoBias;
    /** Fond de la scène (BG_*) et couleur choisie (0xRRGGBB) pour BG_COLOR. */
    public int backgroundMode;
    public int backgroundColor;
    /** Format de l'image de la réalité augmentée : 4:3 (capteur entier) ou 16:9. */
    public boolean arFormat43;
    /** Rotation supplémentaire de l'image de la caméra (quarts de tour, 0..3), selon le téléphone. */
    public int cameraTurns;
    /** Objectif de la caméra pour le fond « réalité augmentée » de cette appli (CameraLenses.MAIN, WIDE, TELE). */
    public int cameraLens;

    public static boolean isEnabled(Context context) {
        return PreferenceManager.getDefaultSharedPreferences(context).getBoolean(KEY_ENABLED, false);
    }

    /** Applications dont les réglages optiques font référence (le lanceur OpenGVR). */
    public static final String[] MASTER_PACKAGES = {"org.opengvr.launcher.debug", "org.opengvr.launcher"};

    /**
     * Noms de paquet d'une appli OpenGVR, la variante du même type que l'appli courante en
     * premier : une version signée cherche les versions signées, une version de test (.debug) les
     * versions de test (seules celles signées avec la même clé peuvent partager leurs réglages).
     */
    public static String[] variants(Context context, String basePackage) {
        boolean debug = context.getPackageName().endsWith(".debug");
        return debug ? new String[]{basePackage + ".debug", basePackage}
                : new String[]{basePackage, basePackage + ".debug"};
    }

    /** Paquet de référence installé (autre que l'application courante), ou null. */
    public static String masterPackage(Context context) {
        if (context.getPackageName().startsWith("org.opengvr.launcher")) {
            return null;   // le lanceur est lui-même la référence
        }
        for (String pkg : variants(context, "org.opengvr.launcher")) {
            try {
                context.getPackageManager().getPackageInfo(pkg, 0);
                return pkg;
            } catch (Exception ignored) {
            }
        }
        return null;
    }

    /**
     * Réglages de l'application, avec les réglages optiques du lanceur OpenGVR s'il est
     * installé (pour qu'un seul réglage de la mire vaille partout).
     */
    public static VrSettings load(Context context) {
        VrSettings s = loadLocal(context);
        String master = masterPackage(context);
        if (master == null) {
            return s;
        }
        try (android.database.Cursor c = context.getContentResolver().query(
                android.net.Uri.parse("content://" + master + ".optics"), null, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                s.lensSeparation = c.getInt(0) / 1000f;
                s.verticalOffset = c.getInt(1) / 1000f;
                s.distortionScale = c.getInt(2) / 100f;
                s.chromaCorrection = c.getInt(3) != 0;
                s.halfFovDeg = c.getInt(4);
                s.predictionSeconds = c.getInt(5) / 1000f;
                s.dpiOverride = c.getInt(6);
                s.reverseLandscape = c.getInt(7) != 0;
                if (c.getColumnCount() > 8) {
                    s.controllerDrift = c.getInt(8) / 1000f;
                }
                if (c.getColumnCount() > 9) {
                    s.controllerCalibrationSeconds = c.getInt(9);
                }
                if (c.getColumnCount() > 10) {
                    s.arFormat43 = c.getInt(10) != 0;
                }
                if (c.getColumnCount() > 11) {
                    s.cameraTurns = c.getInt(11) & 3;
                }
                // Colonne 12 (objectif) : n'est plus partagée, chaque appli garde le sien (fond RA)
                if (c.getColumnCount() > 13) {
                    s.controllerAutoBias = c.getInt(13) != 0;
                }
            }
        } catch (Exception e) {
            android.util.Log.w("VrSettings", "Réglages du lanceur OpenGVR inaccessibles", e);
        }
        return s;
    }

    /** Réglages enregistrés dans cette application uniquement. */
    public static VrSettings loadLocal(Context context) {
        SharedPreferences p = PreferenceManager.getDefaultSharedPreferences(context);
        VrSettings s = new VrSettings();
        s.lensSeparation = getInt(p, KEY_LENS_SEP, 62) / 1000f;
        s.verticalOffset = getInt(p, KEY_VERT_OFFSET, 0) / 1000f;
        s.distortionScale = getInt(p, KEY_DISTORTION_SCALE, 100) / 100f;
        s.chromaCorrection = p.getBoolean(KEY_CHROMA, true);
        s.halfFovDeg = getInt(p, KEY_FOV, 50);
        s.predictionSeconds = getInt(p, KEY_PREDICT, 30) / 1000f;
        s.screenDistance = getInt(p, KEY_SCREEN_DIST, 250) / 100f;
        s.screenWidth = getInt(p, KEY_SCREEN_SIZE, 350) / 100f;
        s.reverseLandscape = p.getBoolean(KEY_REVERSE, false);
        s.controllerMode = p.getString(KEY_CTRL_MODE, CTRL_MODE_POINTER);
        s.leftHanded = p.getBoolean(KEY_CTRL_HAND, false);
        s.dpiOverride = getInt(p, KEY_DPI, 0);
        s.curvedScreen = p.getBoolean(KEY_CURVED, false);
        s.controllerDrift = getInt(p, KEY_CTRL_DRIFT, 0) / 1000f;
        s.controllerCalibrationSeconds = getInt(p, KEY_CTRL_CAL, 5);
        s.controllerAutoBias = p.getBoolean(KEY_CTRL_AUTO_BIAS, true);
        s.backgroundMode = getInt(p, KEY_BG_MODE, BG_BLACK);
        s.backgroundColor = getInt(p, KEY_BG_COLOR, 0x203048);
        s.arFormat43 = p.getBoolean(KEY_AR_43, false);
        s.cameraTurns = getInt(p, KEY_CAM_TURNS, 0) & 3;
        s.cameraLens = getInt(p, KEY_CAM_LENS, CameraLenses.MAIN);
        return s;
    }

    public void save(Context context) {
        PreferenceManager.getDefaultSharedPreferences(context).edit()
                .putInt(KEY_LENS_SEP, Math.round(lensSeparation * 1000))
                .putInt(KEY_VERT_OFFSET, Math.round(verticalOffset * 1000))
                .putInt(KEY_DISTORTION_SCALE, Math.round(distortionScale * 100))
                .putInt(KEY_SCREEN_DIST, Math.round(screenDistance * 100))
                .putInt(KEY_SCREEN_SIZE, Math.round(screenWidth * 100))
                .putBoolean(KEY_CURVED, curvedScreen)
                .putInt(KEY_CTRL_DRIFT, Math.round(controllerDrift * 1000))
                .putInt(KEY_CTRL_CAL, controllerCalibrationSeconds)
                .putBoolean(KEY_CTRL_AUTO_BIAS, controllerAutoBias)
                .putInt(KEY_BG_MODE, backgroundMode)
                .putInt(KEY_BG_COLOR, backgroundColor)
                .putBoolean(KEY_AR_43, arFormat43)
                .putInt(KEY_CAM_TURNS, cameraTurns)
                .putInt(KEY_CAM_LENS, cameraLens)
                .apply();
    }

    // Les préférences numériques peuvent avoir été enregistrées en texte
    // (EditTextPreference) ou en entier (SeekBarPreference) : on accepte les deux.
    private static int getInt(SharedPreferences p, String key, int def) {
        try {
            return p.getInt(key, def);
        } catch (ClassCastException e) {
            try {
                return Integer.parseInt(p.getString(key, Integer.toString(def)).trim());
            } catch (Exception e2) {
                return def;
            }
        }
    }
}
