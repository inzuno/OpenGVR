package org.opengvr.core;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;

/**
 * Expose les réglages optiques (lentilles, distorsion, prédiction...) de cette application
 * aux autres applications OpenGVR signées avec la même clé. Le lanceur OpenGVR sert de
 * référence : un seul réglage dans la mire vaut pour toutes les applications.
 */
public class OpticsProvider extends ContentProvider {
    static final String[] KEYS = {
            VrSettings.KEY_LENS_SEP, VrSettings.KEY_VERT_OFFSET, VrSettings.KEY_DISTORTION_SCALE,
            VrSettings.KEY_CHROMA, VrSettings.KEY_FOV, VrSettings.KEY_PREDICT, VrSettings.KEY_DPI,
            VrSettings.KEY_REVERSE, VrSettings.KEY_CTRL_DRIFT, VrSettings.KEY_CTRL_CAL,
            VrSettings.KEY_AR_43, VrSettings.KEY_CAM_TURNS,
            VrSettings.KEY_CAM_LENS, VrSettings.KEY_CTRL_AUTO_BIAS, VrSettings.KEY_TV, VrSettings.KEY_DEBUG};

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] selectionArgs, String sortOrder) {
        VrSettings s = VrSettings.loadLocal(getContext());
        MatrixCursor c = new MatrixCursor(KEYS);
        c.addRow(new Object[]{
                Math.round(s.lensSeparation * 1000), Math.round(s.verticalOffset * 1000),
                Math.round(s.distortionScale * 100), s.chromaCorrection ? 1 : 0, Math.round(s.halfFovDeg),
                Math.round(s.predictionSeconds * 1000), Math.round(s.dpiOverride), s.reverseLandscape ? 1 : 0,
                Math.round(s.controllerDrift * 1000), s.controllerCalibrationSeconds,
                s.arFormat43 ? 1 : 0, s.cameraTurns, s.cameraLens,
                s.controllerAutoBias ? 1 : 0, org.opengvr.core.tv.TvLink.local(getContext()) ? 1 : 0,
                DebugMode.local(getContext()) ? 1 : 0});
        return c;
    }

    /** Journaux de débogage de cette appli, pour l'envoi groupé du lanceur ; seulement en mode debug. */
    @Override
    public android.os.ParcelFileDescriptor openFile(Uri uri, String mode) throws java.io.FileNotFoundException {
        if (!DebugReport.ZIP.equals(uri.getLastPathSegment()) || !"r".equals(mode) || !DebugMode.on(getContext())) {
            throw new java.io.FileNotFoundException();
        }
        try {
            return android.os.ParcelFileDescriptor.open(DebugReport.forLauncher(getContext()), android.os.ParcelFileDescriptor.MODE_READ_ONLY);
        } catch (java.io.IOException e) {
            throw new java.io.FileNotFoundException(e.getMessage());
        }
    }

    @Override
    public String getType(Uri uri) {
        return null;
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        throw new UnsupportedOperationException();
    }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) {
        throw new UnsupportedOperationException();
    }

    /** Réglages modifiables depuis une autre application OpenGVR : la diffusion sur la télé et le mode debug. */
    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) {
        Boolean debug = values == null ? null : values.getAsBoolean(VrSettings.KEY_DEBUG);
        if (debug != null) {
            DebugMode.setLocal(getContext(), debug);
            return 1;
        }
        Boolean on = values == null ? null : values.getAsBoolean(VrSettings.KEY_TV);
        if (on == null) return 0;
        org.opengvr.core.tv.TvLink.setLocal(getContext(), on);
        return 1;
    }
}
