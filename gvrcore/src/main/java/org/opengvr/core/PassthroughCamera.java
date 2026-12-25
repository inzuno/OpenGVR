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

    /** Hauteur d'image visée (720 par défaut : latence faible ; 1080 pour une image qu'on agrandit). */
    public volatile int targetHeight = 720;
    /** Champ horizontal de l'objectif principal, sans zoom (radians). */
    public volatile float mainFov = (float) Math.toRadians(66);
    /** Change à chaque nouveau champ réellement appliqué par la caméra (zoom continu). */
    public volatile int fovVersion;
    // Zoom continu (BinoclAR, BinoGVR) : fait par le capteur, plus net qu'un agrandissement de l'image
    private volatile boolean continuous;
    private volatile float zoomWanted = 1f;
    private float zoomMin = 1f, zoomMax = 1f;
    private boolean zoomByRatio;
    private android.graphics.Rect activeArray;
    private CaptureRequest.Builder request;

    /** Passe en zoom continu (remplace le choix de l'objectif) ; n'importe quel thread. */
    public void setZoom(float z) {
        boolean first = !continuous;
        continuous = true;
        if (!first && Math.abs(z / zoomWanted - 1) < 0.01f) {
            return;
        }
        zoomWanted = z;
        Handler h = handler;
        if (h != null) {
            h.post(this::sendRequest);
        }
    }

    // --- Photo en pleine définition, sans arrêter l'image en direct ---

    public interface PhotoListener {
        /** Début de l'exposition (horloge du capteur, ns). */
        void onExposure(long timestampNs);

        /** Photo JPEG et son champ horizontal, grand côté du capteur (radians) ; null en cas d'échec. */
        void onPhoto(byte[] jpeg, float horizontalFov);
    }

    /** À activer avant l'ouverture de la caméra. */
    public volatile boolean photoEnabled;
    private android.media.ImageReader reader;
    private Size photoSize;
    private PhotoListener photoListener;
    private float photoFov;

    /** @param orientation rotation à appliquer à l'image du capteur (degrés). @return faux si impossible maintenant */
    public boolean takePhoto(int orientation, PhotoListener l) {
        Handler h = handler;
        if (h == null || session == null || reader == null || photoListener != null) {
            return false;
        }
        h.post(() -> {
            try {
                CaptureRequest.Builder b = device.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE);
                b.addTarget(reader.getSurface());
                b.set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO);
                b.set(CaptureRequest.JPEG_ORIENTATION, orientation);
                b.set(CaptureRequest.JPEG_QUALITY, (byte) 95);
                if (Build.VERSION.SDK_INT >= 26) {
                    // Pas d'image prise à l'avance : l'instant de la photo doit être celui de la pose retenue
                    b.set(CaptureRequest.CONTROL_ENABLE_ZSL, false);
                }
                if (request != null && zoomByRatio) {
                    b.set(CaptureRequest.CONTROL_ZOOM_RATIO, request.get(CaptureRequest.CONTROL_ZOOM_RATIO));
                } else if (request != null) {
                    b.set(CaptureRequest.SCALER_CROP_REGION, request.get(CaptureRequest.SCALER_CROP_REGION));
                }
                photoListener = l;
                photoFov = CameraLenses.fovForRatio(mainFov, continuous ? clampedZoom() : zoomRatio);
                session.capture(b.build(), new CameraCaptureSession.CaptureCallback() {
                    @Override
                    public void onCaptureStarted(CameraCaptureSession s, CaptureRequest r, long timestamp, long frame) {
                        l.onExposure(timestamp);
                    }

                    @Override
                    public void onCaptureFailed(CameraCaptureSession s, CaptureRequest r, android.hardware.camera2.CaptureFailure f) {
                        photoDone(null);
                    }
                }, h);
            } catch (Exception e) {
                Log.w(TAG, "Photo impossible", e);
                photoListener = l;
                photoDone(null);
            }
        });
        return true;
    }

    private void photoDone(byte[] jpeg) {
        PhotoListener l = photoListener;
        photoListener = null;
        if (l != null) {
            l.onPhoto(jpeg, photoFov);
        }
    }

    private void openReader() {
        reader = android.media.ImageReader.newInstance(photoSize.getWidth(), photoSize.getHeight(), android.graphics.ImageFormat.JPEG, 2);
        reader.setOnImageAvailableListener(r -> {
            try (android.media.Image i = r.acquireNextImage()) {
                java.nio.ByteBuffer b = i.getPlanes()[0].getBuffer();
                byte[] d = new byte[b.remaining()];
                b.get(d);
                photoDone(d);
            } catch (Exception e) {
                Log.w(TAG, "Photo illisible", e);
                photoDone(null);
            }
        }, handler);
    }

    private float clampedZoom() {
        return Math.max(zoomMin, Math.min(zoomMax, zoomWanted));
    }

    /** Envoie la demande d'images avec le zoom courant (thread de la caméra). */
    private void sendRequest() {
        CameraCaptureSession s = session;
        CaptureRequest.Builder b = request;
        if (s == null || b == null) {
            return;
        }
        float z = clampedZoom();
        if (zoomByRatio) {
            b.set(CaptureRequest.CONTROL_ZOOM_RATIO, z);
        } else if (activeArray != null) {
            int w = Math.round(activeArray.width() / z), h = Math.round(activeArray.height() / z);
            int x = (activeArray.width() - w) / 2, y = (activeArray.height() - h) / 2;
            b.set(CaptureRequest.SCALER_CROP_REGION, new android.graphics.Rect(x, y, x + w, y + h));
        }
        try {
            s.setRepeatingRequest(b.build(), zoomResult, handler);
        } catch (Exception e) {
            Log.w(TAG, "Zoom refusé", e);
        }
    }

    /** Zoom réellement appliqué à chaque image : le champ affiché le suit. */
    private final CameraCaptureSession.CaptureCallback zoomResult = new CameraCaptureSession.CaptureCallback() {
        @Override
        public void onCaptureCompleted(CameraCaptureSession s, CaptureRequest r, android.hardware.camera2.TotalCaptureResult result) {
            float z = 0;
            if (zoomByRatio) {
                Float v = result.get(android.hardware.camera2.CaptureResult.CONTROL_ZOOM_RATIO);
                z = v != null ? v : 0;
            } else if (activeArray != null) {
                android.graphics.Rect c = result.get(android.hardware.camera2.CaptureResult.SCALER_CROP_REGION);
                z = c != null && c.width() > 0 ? (float) activeArray.width() / c.width() : 0;
            }
            if (z > 0 && Math.abs(z - zoomRatio) > 1e-3f) {
                zoomRatio = z;
                horizontalFov = CameraLenses.fovForRatio(mainFov, z);
                fovVersion++;
            }
        }
    };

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
                // Autour de 720 pixels de haut (réglable) : assez net dans le casque, faible latence
                if (Math.abs((float) s.getWidth() / s.getHeight() - ratio) < 0.02f && s.getWidth() <= 1920) {
                    if (best == null || Math.abs(s.getHeight() - targetHeight) < Math.abs(best.getHeight() - targetHeight)) {
                        best = s;
                    }
                }
            }
            if (best == null) {
                best = map.getOutputSizes(SurfaceTexture.class)[0];
            }
            aspect = (float) best.getWidth() / best.getHeight();
            photoSize = null;
            if (photoEnabled) {
                // Tout le capteur (4:3), jusqu'à 16 millions de pixels
                for (Size s : map.getOutputSizes(android.graphics.ImageFormat.JPEG)) {
                    long n = (long) s.getWidth() * s.getHeight();
                    if (Math.abs((float) s.getWidth() / s.getHeight() - 4f / 3) < 0.02f && n < 16_500_000L
                            && (photoSize == null || n > (long) photoSize.getWidth() * photoSize.getHeight())) {
                        photoSize = s;
                    }
                }
            }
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
            mainFov = horizontalFov;
            if (continuous) {
                android.util.Range<Float> zr = CameraLenses.zoomRange(ch);
                zoomByRatio = zr != null;
                Float digital = ch.get(CameraCharacteristics.SCALER_AVAILABLE_MAX_DIGITAL_ZOOM);
                zoomMin = zr != null ? zr.getLower() : 1f;
                zoomMax = zr != null ? zr.getUpper() : digital != null ? digital : 1f;
                activeArray = ch.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE);
                zoomRatio = clampedZoom();
            }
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
                        java.util.List<Surface> outputs = Collections.singletonList(surface);
                        if (photoSize != null) {
                            openReader();
                            outputs = java.util.Arrays.asList(surface, reader.getSurface());
                        }
                        d.createCaptureSession(outputs, new CameraCaptureSession.StateCallback() {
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
                                    if (continuous) {
                                        request = b;
                                        sendRequest();
                                        return;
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
        if (reader != null) {
            reader.close();
            reader = null;
        }
        photoDone(null);
        session = null;
        request = null;
        device = null;
        if (surface != null) {
            surface.release();
            surface = null;
        }
        if (thread != null) {
            thread.quitSafely();
            thread = null;
            handler = null;
        }
    }
}
