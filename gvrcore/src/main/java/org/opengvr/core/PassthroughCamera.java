package org.opengvr.core;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.SurfaceTexture;
import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraDevice;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CaptureRequest;
import android.hardware.camera2.params.StreamConfigurationMap;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.util.Log;
import android.util.Size;
import android.util.SizeF;
import android.view.Surface;

import java.util.Collections;

/**
 * Caméra arrière du téléphone pour la réalité augmentée (« passthrough ») : l'image est
 * envoyée dans une SurfaceTexture, puis affichée devant les yeux à la bonne échelle.
 */
public class PassthroughCamera {
    private static final String TAG = "Passthrough";

    private final Context context;
    private HandlerThread thread;
    private Handler handler;
    private CameraDevice device;
    private CameraCaptureSession session;
    private Surface surface;

    /** Champ de vision horizontal de la caméra choisie (radians), et rapport largeur/hauteur. */
    public volatile float horizontalFov = (float) Math.toRadians(66);
    public volatile float aspect = 16f / 9f;
    public volatile boolean running;
    /** Orientation du capteur par rapport au téléphone tenu en portrait (degrés). */
    public volatile int sensorOrientation = 90;

    public PassthroughCamera(Context context) {
        this.context = context.getApplicationContext();
    }

    /** Choisit la caméra arrière principale (image 16:9) ; renvoie la taille d'image retenue. */
    public Size prepare() {
        return prepare(false);
    }

    /**
     * Choisit la caméra arrière principale ; renvoie la taille d'image retenue.
     * @param format43 image 4:3 (tout le capteur) au lieu de 16:9 (recadrée en hauteur)
     */
    public Size prepare(boolean format43) {
        return prepare(format43, CameraLenses.MAIN);
    }

    /** Rapport de zoom appliqué (choix de l'objectif : 0,6 = grand-angle, 3 = téléobjectif...). */
    public volatile float zoomRatio = 1f;

    /**
     * @param format43 image 4:3 (tout le capteur) au lieu de 16:9
     * @param lensKind objectif voulu (CameraLenses.MAIN, WIDE, TELE) ; le principal s'il n'existe pas
     */
    public Size prepare(boolean format43, int lensKind) {
        try {
            CameraManager cm = (CameraManager) context.getSystemService(Context.CAMERA_SERVICE);
            String id = backCameraId(cm);
            if (id == null) {
                return null;
            }
            CameraCharacteristics ch = cm.getCameraCharacteristics(id);
            StreamConfigurationMap map = ch.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
            Size best = null;
            float ratio = format43 ? 4f / 3f : 16f / 9f;
            for (Size s : map.getOutputSizes(SurfaceTexture.class)) {
                // Autour de 720 pixels de haut : assez net dans le casque, faible latence
                if (Math.abs((float) s.getWidth() / s.getHeight() - ratio) < 0.02f && s.getWidth() <= 1920) {
                    if (best == null || Math.abs(s.getHeight() - 720) < Math.abs(best.getHeight() - 720)) {
                        best = s;
                    }
                }
            }
            if (best == null) {
                best = map.getOutputSizes(SurfaceTexture.class)[0];
            }
            aspect = (float) best.getWidth() / best.getHeight();
            Integer so = ch.get(CameraCharacteristics.SENSOR_ORIENTATION);
            if (so != null) {
                sensorOrientation = so;
            }

            SizeF sensor = ch.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE);
            float[] focals = ch.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS);
            if (sensor != null && focals != null && focals.length > 0) {
                // Capteur 4:3 : le 16:9 est recadré en hauteur, la largeur (donc le champ horizontal) ne change pas
                horizontalFov = (float) (2 * Math.atan(sensor.getWidth() / (2 * focals[0])));
            }
            CameraLenses.Lens lens = CameraLenses.find(CameraLenses.list(cm, ch), lensKind);
            zoomRatio = lens.ratio;
            // L'image reste à l'échelle réelle : le champ affiché suit l'objectif
            horizontalFov = CameraLenses.fovForRatio(horizontalFov, zoomRatio);
            Log.i(TAG, "Caméra " + id + " " + best + " objectif ×" + zoomRatio + " champ " + Math.toDegrees(horizontalFov) + "° capteur "
                    + sensorOrientation + "°");
            return best;
        } catch (Exception e) {
            Log.w(TAG, "Caméra indisponible", e);
            return null;
        }
    }

    private static String backCameraId(CameraManager cm) throws Exception {
        for (String id : cm.getCameraIdList()) {
            Integer facing = cm.getCameraCharacteristics(id).get(CameraCharacteristics.LENS_FACING);
            if (facing != null && facing == CameraCharacteristics.LENS_FACING_BACK) {
                return id;
            }
        }
        return null;
    }

    @SuppressLint("MissingPermission")
    public void start(SurfaceTexture texture, Size size) {
        if (running || size == null) {
            return;
        }
        running = true;
        thread = new HandlerThread("Passthrough");
        thread.start();
        handler = new Handler(thread.getLooper());
        texture.setDefaultBufferSize(size.getWidth(), size.getHeight());
        surface = new Surface(texture);
        try {
            CameraManager cm = (CameraManager) context.getSystemService(Context.CAMERA_SERVICE);
            cm.openCamera(backCameraId(cm), new CameraDevice.StateCallback() {
                @Override
                public void onOpened(CameraDevice d) {
                    device = d;
                    try {
                        d.createCaptureSession(Collections.singletonList(surface), new CameraCaptureSession.StateCallback() {
                            @Override
                            public void onConfigured(CameraCaptureSession s) {
                                session = s;
                                try {
                                    CaptureRequest.Builder b = d.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW);
                                    b.addTarget(surface);
                                    b.set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO);
                                    b.set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, new android.util.Range<>(30, 30));
                                    if (Build.VERSION.SDK_INT >= 30 && zoomRatio != 1f) {
                                        b.set(CaptureRequest.CONTROL_ZOOM_RATIO, zoomRatio);
                                    }
                                    if (Build.VERSION.SDK_INT >= 21) {
                                        b.set(CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE,
                                                CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE_OFF);
                                    }
                                    s.setRepeatingRequest(b.build(), null, handler);
                                } catch (Exception e) {
                                    Log.w(TAG, e);
                                }
                            }

                            @Override
                            public void onConfigureFailed(CameraCaptureSession s) {
                                Log.w(TAG, "Configuration de la caméra impossible");
                            }
                        }, handler);
                    } catch (Exception e) {
                        Log.w(TAG, e);
                    }
                }

                @Override
                public void onDisconnected(CameraDevice d) {
                    d.close();
                    device = null;
                }

                @Override
                public void onError(CameraDevice d, int error) {
                    Log.w(TAG, "Erreur caméra " + error);
                    d.close();
                    device = null;
                }
            }, handler);
        } catch (Exception e) {
            Log.w(TAG, "Ouverture de la caméra impossible (permission ?)", e);
            running = false;
        }
    }

    public void stop() {
        running = false;
        try {
            if (session != null) {
                session.close();
            }
            if (device != null) {
                device.close();
            }
        } catch (Exception ignored) {
        }
        session = null;
        device = null;
        if (surface != null) {
            surface.release();
            surface = null;
        }
        if (thread != null) {
            thread.quitSafely();
            thread = null;
        }
    }
}
