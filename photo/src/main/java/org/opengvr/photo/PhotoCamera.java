package org.opengvr.photo;

import android.annotation.SuppressLint;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.graphics.ImageFormat;
import android.graphics.Rect;
import android.graphics.SurfaceTexture;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraDevice;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CaptureRequest;
import android.hardware.camera2.params.StreamConfigurationMap;
import android.media.Image;
import android.media.ImageReader;
import android.media.MediaRecorder;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.ParcelFileDescriptor;
import android.provider.MediaStore;
import android.util.Log;
import android.util.Range;
import android.util.Size;
import android.view.Surface;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Caméra arrière pour PhotoGVR (Camera2) : aperçu vers une Surface, photos JPEG, vidéos
 * (MediaRecorder), zoom numérique, flash / torche. Fichiers enregistrés dans DCIM/PhotoGVR.
 */
public class PhotoCamera {
    private static final String TAG = "PhotoGVR";

    public interface Listener {
        /** Photo enregistrée (uri), ou null en cas d'échec. Pour le panorama : données brutes. */
        void onPhotoSaved(Uri uri, String name);

        void onPhotoBytes(byte[] jpeg);

        void onVideoSaved(Uri uri, String name);

        void onCameraError(String message);
    }

    public static final int FLASH_OFF = 0, FLASH_AUTO = 1, FLASH_ON = 2, FLASH_TORCH = 3;
    public static final String[] FLASH_NAMES = {"Flash : non", "Flash : auto", "Flash : oui", "Torche"};

    private final Context context;
    private final Listener listener;
    private HandlerThread thread;
    private Handler handler;
    private CameraManager manager;
    private String cameraId;
    private CameraCharacteristics chars;
    private CameraDevice device;
    private CameraCaptureSession session;
    private Surface previewSurface;
    private SurfaceTexture previewTexture;
    private ImageReader jpegReader;
    private MediaRecorder recorder;
    private Uri videoUri;
    private String videoName;
    private ParcelFileDescriptor videoFd;
    private File videoFile;

    // Réglages
    public volatile float zoom = 1f;
    public volatile int flash = FLASH_OFF;
    public volatile boolean stabilization = true;
    private Size photoSize;
    private Size videoSize = new Size(1920, 1080);
    public volatile Size previewSize = new Size(1920, 1080);
    private List<Size> allPhotoSizes = new ArrayList<>();
    private List<Size> photoSizes = new ArrayList<>();
    private List<Size> previewSizes = new ArrayList<>();
    private boolean format43 = true;
    /** Téléphone tenu dans l'autre sens dans le casque : photos et vidéos à retourner de 180°. */
    public volatile boolean upsideDown;
    private List<Size> videoSizes = new ArrayList<>();
    private volatile boolean recording;
    private volatile boolean panoramaShot;
    public float horizontalFov = (float) Math.toRadians(66);
    /** Objectifs disponibles (grand-angle, principal, téléobjectif) et plage du rapport de zoom. */
    public List<org.opengvr.core.CameraLenses.Lens> lenses = new ArrayList<>();
    private Range<Float> zoomRange;

    public PhotoCamera(Context context, Listener listener) {
        this.context = context.getApplicationContext();
        this.listener = listener;
    }

    // --- Ouverture ---

    /** Choisit la caméra arrière et liste les résolutions possibles. */
    public boolean prepare() {
        try {
            manager = (CameraManager) context.getSystemService(Context.CAMERA_SERVICE);
            for (String id : manager.getCameraIdList()) {
                CameraCharacteristics c = manager.getCameraCharacteristics(id);
                Integer facing = c.get(CameraCharacteristics.LENS_FACING);
                if (facing != null && facing == CameraCharacteristics.LENS_FACING_BACK) {
                    cameraId = id;
                    chars = c;
                    break;
                }
            }
            if (cameraId == null) {
                return false;
            }
            StreamConfigurationMap map = chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
            allPhotoSizes = new ArrayList<>(Arrays.asList(map.getOutputSizes(ImageFormat.JPEG)));
            Collections.sort(allPhotoSizes, (a, b) -> Long.compare((long) b.getWidth() * b.getHeight(), (long) a.getWidth() * a.getHeight()));
            previewSizes = new ArrayList<>(Arrays.asList(map.getOutputSizes(SurfaceTexture.class)));
            filterPhotoSizes();
            photoSize = photoSizes.get(0);
            videoSizes.clear();
            for (Size s : map.getOutputSizes(MediaRecorder.class)) {
                if ((s.getWidth() == 3840 && s.getHeight() == 2160) || (s.getWidth() == 1920 && s.getHeight() == 1080)
                        || (s.getWidth() == 1280 && s.getHeight() == 720)) {
                    videoSizes.add(s);
                }
            }
            if (videoSizes.isEmpty()) {
                videoSizes.add(new Size(1280, 720));
            }
            videoSize = videoSizes.contains(new Size(1920, 1080)) ? new Size(1920, 1080) : videoSizes.get(0);
            zoomRange = org.opengvr.core.CameraLenses.zoomRange(chars);
            lenses = org.opengvr.core.CameraLenses.list(manager, chars);
            StringBuilder ls = new StringBuilder();
            for (org.opengvr.core.CameraLenses.Lens l : lenses) {
                ls.append(l.name()).append("  ");
            }
            Log.i(TAG, "Objectifs : " + ls + "zoom " + zoomRange);
            android.util.SizeF sensor = chars.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE);
            float[] focals = chars.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS);
            if (sensor != null && focals != null && focals.length > 0) {
                horizontalFov = (float) (2 * Math.atan(sensor.getWidth() / (2 * focals[0])));
            }
            return true;
        } catch (Exception e) {
            Log.w(TAG, e);
            return false;
        }
    }

    private static boolean ratio(Size s, float r) {
        return Math.abs((float) s.getWidth() / s.getHeight() - r) < 0.03f;
    }

    private void filterPhotoSizes() {
        float r = format43 ? 4f / 3f : 16f / 9f;
        photoSizes = new ArrayList<>();
        for (Size s : allPhotoSizes) {
            if (ratio(s, r)) {
                photoSizes.add(s);
            }
        }
        if (photoSizes.isEmpty()) {
            photoSizes.addAll(allPhotoSizes);
        }
    }

    public boolean isFormat43() {
        return format43;
    }

    /**
     * Choisit le format des photos (4:3 = capteur entier, 16:9 = recadré) et la taille de
     * l'aperçu qui va avec (16:9 en vidéo). Renvoie vrai si l'aperçu change de taille : il faut
     * alors fermer puis rouvrir la caméra.
     */
    public boolean configure(boolean photo43, boolean videoMode) {
        if (photo43 != format43 || photoSizes.isEmpty()) {
            format43 = photo43;
            filterPhotoSizes();
            if (photoSize == null || !photoSizes.contains(photoSize)) {
                photoSize = photoSizes.get(0);
            }
        }
        float r = format43 && !videoMode ? 4f / 3f : 16f / 9f;
        Size best = null;
        for (Size s : previewSizes) {
            // Autour de 1080 pixels de haut, pas plus large que 1920 : net et fluide
            if (ratio(s, r) && s.getWidth() <= 1920) {
                if (best == null || Math.abs(s.getHeight() - 1080) < Math.abs(best.getHeight() - 1080)) {
                    best = s;
                }
            }
        }
        if (best == null) {
            best = new Size(1920, 1080);
        }
        boolean changed = !best.equals(previewSize);
        previewSize = best;
        return changed;
    }

    public List<Size> getPhotoSizes() {
        return photoSizes;
    }

    public List<Size> getVideoSizes() {
        return videoSizes;
    }

    public Size getPhotoSize() {
        return photoSize;
    }

    public Size getVideoSize() {
        return videoSize;
    }

    public void setPhotoSize(Size s) {
        photoSize = s;
        restartSession();
    }

    public void setVideoSize(Size s) {
        videoSize = s;
    }

    public boolean hasFlash() {
        Boolean f = chars != null ? chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) : null;
        return f != null && f;
    }

    public float maxZoom() {
        if (zoomRange != null) {
            return Math.min(zoomRange.getUpper(), 10f);
        }
        Float z = chars != null ? chars.get(CameraCharacteristics.SCALER_AVAILABLE_MAX_DIGITAL_ZOOM) : null;
        return z != null ? Math.min(z, 8f) : 4f;
    }

    /** Zoom minimal : en dessous de 1, c'est l'objectif grand-angle. */
    public float minZoom() {
        return zoomRange != null ? Math.max(zoomRange.getLower(), 0.5f) : 1f;
    }

    public boolean isRecording() {
        return recording;
    }

    @SuppressLint("MissingPermission")
    public void open(SurfaceTexture texture) {
        previewTexture = texture;
        texture.setDefaultBufferSize(previewSize.getWidth(), previewSize.getHeight());
        previewSurface = new Surface(texture);
        thread = new HandlerThread("PhotoCamera");
        thread.start();
        handler = new Handler(thread.getLooper());
        try {
            manager.openCamera(cameraId, new CameraDevice.StateCallback() {
                @Override
                public void onOpened(CameraDevice d) {
                    device = d;
                    startPreviewSession();
                }

                @Override
                public void onDisconnected(CameraDevice d) {
                    d.close();
                    device = null;
                }

                @Override
                public void onError(CameraDevice d, int error) {
                    d.close();
                    device = null;
                    listener.onCameraError("Erreur caméra " + error);
                }
            }, handler);
        } catch (Exception e) {
            listener.onCameraError("Caméra inaccessible : " + e.getMessage());
        }
    }

    public void close() {
        if (recording) {
            stopVideo();
        }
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
        if (jpegReader != null) {
            jpegReader.close();
            jpegReader = null;
        }
        if (previewSurface != null) {
            previewSurface.release();
            previewSurface = null;
        }
        if (thread != null) {
            thread.quitSafely();
            thread = null;
        }
    }

    // --- Sessions ---

    private void restartSession() {
        if (device != null && !recording && handler != null) {
            handler.post(this::startPreviewSession);
        }
    }

    /** Aperçu + lecteur JPEG (mode photo et panorama). */
    private void startPreviewSession() {
        if (device == null) {
            return;
        }
        try {
            if (session != null) {
                session.close();
            }
            if (jpegReader != null) {
                jpegReader.close();
            }
            jpegReader = ImageReader.newInstance(photoSize.getWidth(), photoSize.getHeight(), ImageFormat.JPEG, 2);
            jpegReader.setOnImageAvailableListener(this::onJpeg, handler);
            device.createCaptureSession(Arrays.asList(previewSurface, jpegReader.getSurface()),
                    new CameraCaptureSession.StateCallback() {
                        @Override
                        public void onConfigured(CameraCaptureSession s) {
                            session = s;
                            updateRepeating();
                        }

                        @Override
                        public void onConfigureFailed(CameraCaptureSession s) {
                            listener.onCameraError("Configuration de la caméra impossible");
                        }
                    }, handler);
        } catch (Exception e) {
            listener.onCameraError("Aperçu impossible : " + e.getMessage());
        }
    }

    private Rect cropRegion() {
        Rect active = chars.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE);
        float z = Math.max(1f, Math.min(zoom, maxZoom()));
        int w = (int) (active.width() / z), h = (int) (active.height() / z);
        int x = active.left + (active.width() - w) / 2, y = active.top + (active.height() - h) / 2;
        return new Rect(x, y, x + w, y + h);
    }

    private void applyCommon(CaptureRequest.Builder b, boolean still) {
        if (zoomRange != null && Build.VERSION.SDK_INT >= 30) {
            // Rapport de zoom : le téléphone choisit lui-même l'objectif (0,6× grand-angle, 3× télé...)
            b.set(CaptureRequest.CONTROL_ZOOM_RATIO, Math.max(minZoom(), Math.min(zoom, maxZoom())));
        } else {
            b.set(CaptureRequest.SCALER_CROP_REGION, cropRegion());
        }
        b.set(CaptureRequest.CONTROL_AF_MODE, still || !recording
                ? CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE : CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO);
        switch (flash) {
            case FLASH_TORCH:
                b.set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON);
                b.set(CaptureRequest.FLASH_MODE, CaptureRequest.FLASH_MODE_TORCH);
                break;
            case FLASH_ON:
                b.set(CaptureRequest.CONTROL_AE_MODE, still ? CaptureRequest.CONTROL_AE_MODE_ON_ALWAYS_FLASH
                        : CaptureRequest.CONTROL_AE_MODE_ON);
                b.set(CaptureRequest.FLASH_MODE, CaptureRequest.FLASH_MODE_OFF);
                break;
            case FLASH_AUTO:
                b.set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON_AUTO_FLASH);
                b.set(CaptureRequest.FLASH_MODE, CaptureRequest.FLASH_MODE_OFF);
                break;
            default:
                b.set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON);
                b.set(CaptureRequest.FLASH_MODE, CaptureRequest.FLASH_MODE_OFF);
                break;
        }
    }

    /** Applique zoom et flash à l'aperçu (ou à l'enregistrement en cours). */
    public void updateRepeating() {
        if (session == null || device == null) {
            return;
        }
        try {
            CaptureRequest.Builder b = device.createCaptureRequest(recording ? CameraDevice.TEMPLATE_RECORD
                    : CameraDevice.TEMPLATE_PREVIEW);
            b.addTarget(previewSurface);
            if (recording && recorder != null) {
                b.addTarget(recorder.getSurface());
                b.set(CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE, stabilization
                        ? CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_ON : CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_OFF);
            }
            applyCommon(b, false);
            session.setRepeatingRequest(b.build(), null, handler);
        } catch (Exception e) {
            Log.w(TAG, e);
        }
    }

    // --- Photo ---

    /** Prend une photo (panorama = vrai : l'image est renvoyée brute, pas enregistrée). */
    public void takePicture(boolean panorama) {
        if (session == null || device == null || recording) {
            return;
        }
        panoramaShot = panorama;
        try {
            CaptureRequest.Builder b = device.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE);
            b.addTarget(jpegReader.getSurface());
            applyCommon(b, true);
            // Le téléphone est en paysage dans le casque : orientation du capteur - 90°
            Integer so = chars.get(CameraCharacteristics.SENSOR_ORIENTATION);
            // (+180° si le téléphone est retourné dans le casque)
            b.set(CaptureRequest.JPEG_ORIENTATION, ((so != null ? so : 90) - 90 + (upsideDown ? 180 : 0) + 360) % 360);
            b.set(CaptureRequest.JPEG_QUALITY, (byte) 95);
            session.capture(b.build(), null, handler);
        } catch (CameraAccessException e) {
            listener.onCameraError("Photo impossible : " + e.getMessage());
        }
    }

    private void onJpeg(ImageReader r) {
        Image img = r.acquireNextImage();
        if (img == null) {
            return;
        }
        ByteBuffer buf = img.getPlanes()[0].getBuffer();
        byte[] data = new byte[buf.remaining()];
        buf.get(data);
        img.close();
        if (panoramaShot) {
            listener.onPhotoBytes(data);
            return;
        }
        String name = "PhotoGVR_" + stamp() + ".jpg";
        Uri uri = saveJpeg(context, data, name);
        listener.onPhotoSaved(uri, name);
    }

    static String stamp() {
        return new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.FRANCE).format(new Date());
    }

    /** Enregistre un JPEG dans DCIM/PhotoGVR (visible dans la Galerie et dans OpenGVR). */
    static Uri saveJpeg(Context context, byte[] data, String name) {
        try {
            ContentResolver cr = context.getContentResolver();
            if (Build.VERSION.SDK_INT >= 29) {
                ContentValues v = new ContentValues();
                v.put(MediaStore.Images.Media.DISPLAY_NAME, name);
                v.put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg");
                v.put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_DCIM + "/PhotoGVR");
                Uri uri = cr.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v);
                try (OutputStream out = cr.openOutputStream(uri)) {
                    out.write(data);
                }
                return uri;
            }
            File dir = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DCIM), "PhotoGVR");
            dir.mkdirs();
            File f = new File(dir, name);
            try (FileOutputStream out = new FileOutputStream(f)) {
                out.write(data);
            }
            context.sendBroadcast(new android.content.Intent(android.content.Intent.ACTION_MEDIA_SCANNER_SCAN_FILE, Uri.fromFile(f)));
            return Uri.fromFile(f);
        } catch (Exception e) {
            Log.w(TAG, "Enregistrement impossible", e);
            return null;
        }
    }

    // --- Vidéo ---

    public void startVideo() {
        if (device == null || recording) {
            return;
        }
        try {
            recorder = new MediaRecorder();
            recorder.setAudioSource(MediaRecorder.AudioSource.CAMCORDER);
            recorder.setVideoSource(MediaRecorder.VideoSource.SURFACE);
            recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
            videoName = "PhotoGVR_" + stamp() + ".mp4";
            if (Build.VERSION.SDK_INT >= 29) {
                ContentValues v = new ContentValues();
                v.put(MediaStore.Video.Media.DISPLAY_NAME, videoName);
                v.put(MediaStore.Video.Media.MIME_TYPE, "video/mp4");
                v.put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_DCIM + "/PhotoGVR");
                videoUri = context.getContentResolver().insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, v);
                videoFd = context.getContentResolver().openFileDescriptor(videoUri, "w");
                recorder.setOutputFile(videoFd.getFileDescriptor());
            } else {
                File dir = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DCIM), "PhotoGVR");
                dir.mkdirs();
                videoFile = new File(dir, videoName);
                recorder.setOutputFile(videoFile.getAbsolutePath());
            }
            recorder.setVideoEncodingBitRate(videoSize.getWidth() >= 3840 ? 40_000_000 : videoSize.getWidth() >= 1920 ? 16_000_000 : 8_000_000);
            recorder.setVideoFrameRate(30);
            recorder.setVideoSize(videoSize.getWidth(), videoSize.getHeight());
            recorder.setVideoEncoder(MediaRecorder.VideoEncoder.H264);
            recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
            recorder.setAudioEncodingBitRate(128_000);
            recorder.setAudioSamplingRate(48000);
            recorder.setOrientationHint(upsideDown ? 180 : 0);   // paysage
            recorder.prepare();
        } catch (Exception e) {
            listener.onCameraError("Vidéo impossible : " + e.getMessage());
            releaseRecorder();
            return;
        }
        try {
            if (session != null) {
                session.close();
            }
            device.createCaptureSession(Arrays.asList(previewSurface, recorder.getSurface()),
                    new CameraCaptureSession.StateCallback() {
                        @Override
                        public void onConfigured(CameraCaptureSession s) {
                            session = s;
                            recording = true;
                            updateRepeating();
                            recorder.start();
                        }

                        @Override
                        public void onConfigureFailed(CameraCaptureSession s) {
                            listener.onCameraError("Enregistrement vidéo impossible");
                            releaseRecorder();
                        }
                    }, handler);
        } catch (Exception e) {
            listener.onCameraError("Enregistrement vidéo impossible : " + e.getMessage());
            releaseRecorder();
        }
    }

    public void stopVideo() {
        if (!recording) {
            return;
        }
        recording = false;
        try {
            recorder.stop();
        } catch (Exception e) {
            Log.w(TAG, e);
        }
        Uri uri = videoUri != null ? videoUri : (videoFile != null ? Uri.fromFile(videoFile) : null);
        if (videoFile != null) {
            context.sendBroadcast(new android.content.Intent(android.content.Intent.ACTION_MEDIA_SCANNER_SCAN_FILE, uri));
        }
        String name = videoName;
        releaseRecorder();
        listener.onVideoSaved(uri, name);
        restartSession();
    }

    private void releaseRecorder() {
        if (recorder != null) {
            recorder.release();
            recorder = null;
        }
        try {
            if (videoFd != null) {
                videoFd.close();
            }
        } catch (Exception ignored) {
        }
        videoFd = null;
        videoUri = null;
        videoFile = null;
    }

    /** Images par seconde visées, pour l'aperçu. */
    public static Range<Integer> previewFps() {
        return new Range<>(30, 30);
    }
}
