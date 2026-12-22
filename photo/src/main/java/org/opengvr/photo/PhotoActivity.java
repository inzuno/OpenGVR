package org.opengvr.photo;

import android.Manifest;
import android.app.Activity;
import android.content.ComponentName;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.SurfaceTexture;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.preference.PreferenceManager;
import android.util.Log;
import android.util.Size;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.Surface;
import android.view.View;
import android.view.WindowManager;

import org.opengvr.core.CinemaScene;
import org.opengvr.core.ControllerEvents;
import org.opengvr.core.ControllerState;
import org.opengvr.core.GearVrController;
import org.opengvr.core.HeadsetPad;
import org.opengvr.core.OverlayText;
import org.opengvr.core.VrSettings;
import org.opengvr.core.VrView;
import org.opengvr.core.ui.UiPanel;

import java.util.Locale;

/**
 * PhotoGVR : appareil photo et caméra dans le casque Gear VR. L'image de la caméra arrière est
 * affichée sur un écran virtuel ; les raccourcis (mode, déclencheur, flash, zoom...) sont sur
 * une barre sous l'écran et les paramètres dans un panneau à part.
 *
 * Manette : gâchette = déclencher (ou bouton visé), glisser haut/bas = zoom, Retour = fermer /
 * quitter, Home = recentrer. Casque : tape = déclencher (ou bouton visé), glisser haut/bas = zoom.
 */
public class PhotoActivity extends Activity implements CinemaScene.Callbacks, GearVrController.Listener,
        ControllerEvents.Handler, HeadsetPad.Listener, PhotoCamera.Listener, PhotoSettingsPanel.Listener {
    private static final String TAG = "PhotoGVR";
    private static final int MODE_PHOTO = 0, MODE_VIDEO = 1, MODE_PANO = 2;
    private static final String[] MODE_NAMES = {"📷 Photo", "🎥 Vidéo", "🌄 Panorama"};
    private static final int[] TIMERS = {0, 3, 5, 10};

    private final Handler ui = new Handler(Looper.getMainLooper());
    private VrView vrView;
    private CinemaScene scene;
    private GearVrController controller;
    private final ControllerEvents events = new ControllerEvents(this);
    private final HeadsetPad headsetPad = new HeadsetPad(this);
    private PhotoCamera camera;
    private VrSettings settings;
    private SharedPreferences prefs;

    private final PhotoToolbar toolbar = new PhotoToolbar();
    private PhotoSettingsPanel settingsPanel;
    private final GridPanel grid169 = new GridPanel(false);
    private final GridPanel grid43 = new GridPanel(true);
    private boolean format43;

    private volatile SurfaceTexture previewTexture;
    private boolean cameraOpen;
    private int mode;
    private int timerIndex;
    private boolean gridOn;
    private Uri lastUri;
    private boolean lastIsVideo;
    private long recordStart;
    private boolean countingDown;

    // Panorama
    private Panorama panorama;
    private boolean panoActive;
    private float panoStartYaw, panoLastYaw;
    private volatile boolean panoWaiting;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON | WindowManager.LayoutParams.FLAG_FULLSCREEN);
        prefs = PreferenceManager.getDefaultSharedPreferences(this);
        settings = VrSettings.load(this);
        mode = prefs.getInt("photo_mode", MODE_PHOTO);
        timerIndex = prefs.getInt("photo_timer", 0);
        gridOn = prefs.getBoolean("photo_grid", false);

        controller = new GearVrController(this);
        controller.applySettings(settings);
        controller.setListener(this);
        camera = new PhotoCamera(this, this);
        if (!camera.prepare()) {
            Log.w(TAG, "Pas de caméra arrière");
        }
        camera.flash = prefs.getInt("photo_flash", PhotoCamera.FLASH_OFF);
        camera.zoom = Math.max(camera.minZoom(), Math.min(camera.maxZoom(), prefs.getFloat("photo_zoom", 1f)));
        camera.stabilization = prefs.getBoolean("photo_stab", true);
        // Téléphone retourné dans le casque : photos et vidéos remises à l'endroit
        camera.upsideDown = settings.reverseLandscape ^ (settings.cameraTurns == 2);
        format43 = prefs.getBoolean("photo_4_3", true);
        camera.configure(format43, mode == MODE_VIDEO);
        try {
            Size saved = Size.parseSize(prefs.getString("photo_size", ""));
            if (camera.getPhotoSizes().contains(saved)) {
                camera.setPhotoSize(saved);
            }
        } catch (Exception ignored) {
        }
        int vi = prefs.getInt("video_size_idx", -1);
        if (vi >= 0 && vi < camera.getVideoSizes().size()) {
            camera.setVideoSize(camera.getVideoSizes().get(vi));
        }

        scene = new CinemaScene(settings, controller, this);
        scene.setVideoSize(camera.previewSize.getWidth(), camera.previewSize.getHeight());
        // Comme la réalité augmentée : même correction d'orientation (image livrée pour le
        // portrait), image fixée à la tête et à sa taille réelle ; l'interface suit le regard
        scene.setScreenQuarterTurns((org.opengvr.core.PassthroughLayer.BASE_TURNS + settings.cameraTurns) & 3);
        scene.setHeadLockedScreen(camera.horizontalFov);
        scene.setPanelsFollowHead(true);
        settingsPanel = new PhotoSettingsPanel(this);
        settingsPanel.setVisible(false);
        scene.addPanel(grid169);
        scene.addPanel(grid43);
        showGrid();
        scene.addPanel(toolbar);
        scene.addPanel(settingsPanel);
        layoutPanels();
        refreshToolbar();
        refreshSettings();

        vrView = new VrView(this, scene, settings);
        setContentView(vrView);
        vrView.setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN);
        requestPermissionsIfNeeded();
    }

    private void requestPermissionsIfNeeded() {
        java.util.List<String> wanted = new java.util.ArrayList<>(java.util.Arrays.asList(
                Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO));
        if (android.os.Build.VERSION.SDK_INT <= 30) {
            // Recherche Bluetooth : localisation exigée jusqu'à Android 11 seulement
            wanted.add(Manifest.permission.ACCESS_FINE_LOCATION);
        }
        if (android.os.Build.VERSION.SDK_INT >= 31) {
            // Manette Gear VR (Bluetooth) : « Appareils à proximité » depuis Android 12
            wanted.add(Manifest.permission.BLUETOOTH_SCAN);
            wanted.add(Manifest.permission.BLUETOOTH_CONNECT);
        }
        java.util.List<String> missing = new java.util.ArrayList<>();
        for (String p : wanted) {
            if (checkSelfPermission(p) != PackageManager.PERMISSION_GRANTED) {
                missing.add(p);
            }
        }
        if (!missing.isEmpty()) {
            requestPermissions(missing.toArray(new String[0]), 1);
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        openCameraIfReady();
        controller.connect();
    }

    @Override
    protected void onResume() {
        super.onResume();
        vrView.onResume();
        controller.connect();
        openCameraIfReady();
        ui.post(tick);
    }

    @Override
    protected void onPause() {
        ui.removeCallbacks(tick);
        if (panoActive) {
            panoActive = false;
            panorama.clear();
        }
        camera.close();
        cameraOpen = false;
        controller.disconnect();
        vrView.onPause();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        scene.release();
        super.onDestroy();
    }

    private void openCameraIfReady() {
        if (!cameraOpen && previewTexture != null
                && checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            cameraOpen = true;
            camera.open(previewTexture);
        }
    }

    // --- Mise en page ---

    /** Image de la caméra : à 1,5 m, à sa taille réelle (voir CinemaScene.setHeadLockedScreen). */
    private static final float CAMERA_DIST = 1.5f;

    private void layoutPanels() {
        float w = (float) (2 * CAMERA_DIST * Math.tan(camera.horizontalFov / 2));
        float h = w * camera.previewSize.getHeight() / camera.previewSize.getWidth();
        grid169.setPlacement(w, CAMERA_DIST - 0.01f, 0f);
        grid43.setPlacement(w, CAMERA_DIST - 0.01f, 0f);
        // Barre d'outils juste sous l'image (regarder un peu vers le bas pour la viser)
        float d = 1.4f;
        toolbar.setPlacement(1.5f, d, -(h / 2) * d / CAMERA_DIST - 0.13f);
        settingsPanel.setPlacement(1.1f, 1.3f, -0.05f);
    }

    private void showGrid() {
        boolean four3 = (float) camera.previewSize.getWidth() / camera.previewSize.getHeight() < 1.5f;
        grid169.setVisible(gridOn && !four3);
        grid43.setVisible(gridOn && four3);
    }

    /** Applique le format (4:3 / 16:9) : rouvre la caméra si la taille de l'aperçu change. */
    private void applyCameraConfig() {
        if (camera.isRecording()) {
            return;
        }
        if (camera.configure(format43, mode == MODE_VIDEO)) {
            if (cameraOpen) {
                camera.close();
                cameraOpen = false;
            }
            scene.setVideoSize(camera.previewSize.getWidth(), camera.previewSize.getHeight());
            openCameraIfReady();
        } else {
            camera.setPhotoSize(camera.getPhotoSize());
        }
        showGrid();
        layoutPanels();
        refreshSettings();
    }

    private void refreshToolbar() {
        String shutter;
        boolean active = false;
        switch (mode) {
            case MODE_VIDEO:
                active = camera.isRecording();
                shutter = active ? "■ Arrêter" : "● Enregistrer";
                break;
            case MODE_PANO:
                active = panoActive;
                shutter = panoActive ? "■ Terminer" : "● Panorama";
                break;
            default:
                shutter = TIMERS[timerIndex] > 0 ? "● Photo (" + TIMERS[timerIndex] + " s)" : "● Photo";
                break;
        }
        toolbar.update(MODE_NAMES[mode], shutter, active, PhotoCamera.FLASH_NAMES[camera.flash],
                "🔭 " + currentLens().label(), String.format(Locale.FRANCE, "×%.1f", camera.zoom));
    }

    private void refreshSettings() {
        Size ps = camera.getPhotoSize(), vs = camera.getVideoSize();
        String[] v = {
                format43 ? "4:3 (capteur entier)" : "16:9 (large)",
                ps == null ? "—" : String.format(Locale.FRANCE, "%d × %d (%.0f Mpx)", ps.getWidth(), ps.getHeight(),
                        ps.getWidth() * (float) ps.getHeight() / 1e6f),
                vs == null ? "—" : vs.getHeight() >= 2160 ? "4K (2160p)" : vs.getHeight() + "p",
                TIMERS[timerIndex] == 0 ? "aucun" : TIMERS[timerIndex] + " s",
                gridOn ? "oui" : "non",
                camera.stabilization ? "oui" : "non",
                PhotoSettingsPanel.bgName(settings)};
        settingsPanel.setValues(v);
    }

    private void message(String title, String text, long ms) {
        scene.showOverlay(OverlayText.render(title, text), ms);
    }

    // --- Scène ---

    @Override
    public void onVideoSurfaceReady(Surface surface, SurfaceTexture texture) {
        previewTexture = texture;
        ui.post(() -> {
            cameraOpen = false;
            openCameraIfReady();
        });
    }

    @Override
    public void onPointer(boolean onScreen, float u, float v) {
        headsetPad.poll();
    }

    /** Lacet de la tête (degrés, positif = vers la gauche). */
    private float headYaw() {
        float[] r = new float[9];
        vrView.getTracker().getHeadRotation(r, 0);
        return (float) Math.toDegrees(Math.atan2(r[2], r[8]));
    }

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            if (camera.isRecording()) {
                long s = (SystemClock.uptimeMillis() - recordStart) / 1000;
                message("● Enregistrement", String.format(Locale.FRANCE, "%d:%02d", s / 60, s % 60), 1500);
            }
            if (panoActive) {
                float yaw = headYaw();
                float turned = Math.abs(angle(panoStartYaw - yaw));
                float step = (float) Math.toDegrees(effectiveFov()) * 0.5f;
                if (!panoWaiting && Math.abs(angle(yaw - panoLastYaw)) >= step) {
                    panoLastYaw = yaw;
                    panoWaiting = true;
                    camera.takePicture(true);
                }
                message("🌄 Panorama : tournez lentement la tête vers la droite",
                        String.format(Locale.FRANCE, "%d photos · %.0f° · gâchette ou tape pour terminer",
                                panorama.count(), turned), 1500);
                if (turned > 340) {
                    finishPanorama();
                }
            }
            ui.postDelayed(this, 200);
        }
    };

    private static float angle(float a) {
        while (a > 180) a -= 360;
        while (a < -180) a += 360;
        return a;
    }

    // --- Actions ---

    private void shutter() {
        switch (mode) {
            case MODE_VIDEO:
                if (camera.isRecording()) {
                    camera.stopVideo();
                } else {
                    recordStart = SystemClock.uptimeMillis();
                    camera.startVideo();
                    message("● Enregistrement", "Gâchette ou tape pour arrêter", 2000);
                }
                ui.postDelayed(this::refreshToolbar, 300);
                break;
            case MODE_PANO:
                if (panoActive) {
                    finishPanorama();
                } else {
                    panorama = new Panorama(effectiveFov());
                    panoActive = true;
                    panoStartYaw = panoLastYaw = headYaw();
                    panoWaiting = true;
                    camera.takePicture(true);
                    refreshToolbar();
                }
                break;
            default:
                if (countingDown) {
                    return;
                }
                int t = TIMERS[timerIndex];
                if (t == 0) {
                    camera.takePicture(false);
                } else {
                    countingDown = true;
                    for (int i = t; i > 0; i--) {
                        final int left = i;
                        ui.postDelayed(() -> message("⏱ Minuteur", left + " s", 1100), (t - i) * 1000L);
                    }
                    ui.postDelayed(() -> {
                        countingDown = false;
                        camera.takePicture(false);
                    }, t * 1000L);
                }
                break;
        }
    }

    private void finishPanorama() {
        if (!panoActive) {
            return;
        }
        panoActive = false;
        refreshToolbar();
        Panorama p = panorama;
        message("🌄 Panorama", "Assemblage de " + p.count() + " photos…", 10000);
        new Thread(() -> {
            byte[] jpeg = p.build();
            if (jpeg == null) {
                ui.post(() -> message("🌄 Panorama", "Aucune photo prise", 3000));
                return;
            }
            String name = "PhotoGVR_pano_" + PhotoCamera.stamp() + ".jpg";
            Uri uri = PhotoCamera.saveJpeg(this, jpeg, name);
            ui.post(() -> onPhotoSaved(uri, name));
        }, "Panorama").start();
    }

    private void cycleMode() {
        if (camera.isRecording() || panoActive) {
            return;
        }
        mode = (mode + 1) % MODE_NAMES.length;
        prefs.edit().putInt("photo_mode", mode).apply();
        applyCameraConfig();   // la vidéo est toujours en 16:9
        refreshToolbar();
    }

    private void cycleFlash() {
        camera.flash = (camera.flash + 1) % PhotoCamera.FLASH_NAMES.length;
        prefs.edit().putInt("photo_flash", camera.flash).apply();
        camera.updateRepeating();
        refreshToolbar();
    }

    /** Champ horizontal réellement photographié avec le zoom (ou l'objectif) actuel. */
    private float effectiveFov() {
        return org.opengvr.core.CameraLenses.fovForRatio(camera.horizontalFov, camera.zoom);
    }

    /** Objectif correspondant au zoom actuel (le plus serré dont le rapport est atteint). */
    private org.opengvr.core.CameraLenses.Lens currentLens() {
        org.opengvr.core.CameraLenses.Lens best = camera.lenses.isEmpty() ? null : camera.lenses.get(0);
        for (org.opengvr.core.CameraLenses.Lens l : camera.lenses) {
            if (camera.zoom + 0.01f >= l.ratio) {
                best = l;
            }
        }
        return best != null ? best : new org.opengvr.core.CameraLenses.Lens(org.opengvr.core.CameraLenses.MAIN, 1f);
    }

    /** Objectif suivant (grand-angle → principal → téléobjectif → grand-angle). */
    private void cycleLens() {
        if (camera.lenses.size() < 2) {
            message("🔭 Objectif", "Un seul objectif sur ce téléphone", 2000);
            return;
        }
        int i = camera.lenses.indexOf(currentLens());
        org.opengvr.core.CameraLenses.Lens next = camera.lenses.get((i + 1) % camera.lenses.size());
        camera.zoom = next.ratio;
        prefs.edit().putFloat("photo_zoom", camera.zoom).apply();
        camera.updateRepeating();
        refreshToolbar();
        message("🔭 " + next.name(), "", 1500);
    }

    private void zoom(float factor) {
        camera.zoom = Math.max(camera.minZoom(), Math.min(camera.maxZoom(), Math.round(camera.zoom * factor * 10) / 10f));
        prefs.edit().putFloat("photo_zoom", camera.zoom).apply();
        camera.updateRepeating();
        refreshToolbar();
    }

    private void openLast() {
        if (lastUri == null) {
            message("🖼 Dernière", "Pas encore de photo ni de vidéo", 2500);
            return;
        }
        Intent i = new Intent(Intent.ACTION_VIEW);
        i.setDataAndType(lastUri, lastIsVideo ? "video/mp4" : "image/jpeg");
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        // Lecteur VR d'OpenGVR s'il est installé
        for (String pkg : org.opengvr.core.VrSettings.variants(this, "org.opengvr.launcher")) {
            try {
                getPackageManager().getPackageInfo(pkg, 0);
                i.setComponent(new ComponentName(pkg, "org.opengvr.launcher.PlayerActivity"));
                break;
            } catch (PackageManager.NameNotFoundException ignored) {
            }
        }
        try {
            startActivity(i);
        } catch (Exception e) {
            message("🖼 Dernière", "Lecteur introuvable (installez OpenGVR)", 3000);
        }
    }

    private void recenter() {
        vrView.getTracker().recenter();
        controller.recenter();
    }

    /** Bouton visé par le pointeur : action ; sinon déclencheur. */
    private void select() {
        UiPanel p = scene.getPointerPanel();
        int b = scene.getPointerButton();
        if (p == toolbar) {
            switch (b) {
                case PhotoToolbar.ID_MODE: cycleMode(); break;
                case PhotoToolbar.ID_SHUTTER: shutter(); break;
                case PhotoToolbar.ID_FLASH: cycleFlash(); break;
                case PhotoToolbar.ID_LENS: cycleLens(); break;
                case PhotoToolbar.ID_ZOOM_OUT: zoom(1 / 1.25f); break;
                case PhotoToolbar.ID_ZOOM_IN: zoom(1.25f); break;
                case PhotoToolbar.ID_SETTINGS: settingsPanel.setVisible(!settingsPanel.isVisible()); break;
                case PhotoToolbar.ID_LAST: openLast(); break;
                case PhotoToolbar.ID_QUIT: finish(); break;
                default: break;
            }
        } else if (p == settingsPanel) {
            if (b != UiPanel.NONE) {
                settingsPanel.press(b);
            }
        } else {
            shutter();
        }
    }

    private void back(boolean longPress) {
        if (longPress) {
            finish();
        } else if (settingsPanel.isVisible()) {
            settingsPanel.setVisible(false);
        } else if (panoActive) {
            finishPanorama();
        } else if (camera.isRecording()) {
            shutter();
        } else {
            finish();
        }
    }

    // --- Paramètres ---

    @Override
    public void onPhotoSetting(int row, int dir) {
        switch (row) {
            case PhotoSettingsPanel.ROW_FORMAT:
                format43 = !format43;
                prefs.edit().putBoolean("photo_4_3", format43).apply();
                applyCameraConfig();
                break;
            case PhotoSettingsPanel.ROW_PHOTO: {
                int n = camera.getPhotoSizes().size();
                int i = (camera.getPhotoSizes().indexOf(camera.getPhotoSize()) - dir + n) % n;   // ‹ = plus grand
                camera.setPhotoSize(camera.getPhotoSizes().get(i));
                prefs.edit().putString("photo_size", camera.getPhotoSize().toString()).apply();
                break;
            }
            case PhotoSettingsPanel.ROW_VIDEO: {
                int n = camera.getVideoSizes().size();
                int i = (camera.getVideoSizes().indexOf(camera.getVideoSize()) + dir + n) % n;
                camera.setVideoSize(camera.getVideoSizes().get(i));
                prefs.edit().putInt("video_size_idx", i).apply();
                break;
            }
            case PhotoSettingsPanel.ROW_TIMER:
                timerIndex = (timerIndex + dir + TIMERS.length) % TIMERS.length;
                prefs.edit().putInt("photo_timer", timerIndex).apply();
                break;
            case PhotoSettingsPanel.ROW_GRID:
                gridOn = !gridOn;
                showGrid();
                prefs.edit().putBoolean("photo_grid", gridOn).apply();
                break;
            case PhotoSettingsPanel.ROW_STAB:
                camera.stabilization = !camera.stabilization;
                prefs.edit().putBoolean("photo_stab", camera.stabilization).apply();
                break;
            case PhotoSettingsPanel.ROW_BG: {
                int[] order = {VrSettings.BG_BLACK, VrSettings.BG_GREY, VrSettings.BG_WHITE, VrSettings.BG_GRID};
                int k = 0;
                for (int i = 0; i < order.length; i++) {
                    if (order[i] == settings.backgroundMode) k = i;
                }
                settings.backgroundMode = order[(k + dir + order.length) % order.length];
                break;
            }
            default:
                break;
        }
        settings.save(this);
        scene.setSettings(settings);
        layoutPanels();
        refreshSettings();
        refreshToolbar();
    }

    @Override
    public void onPhotoSettingsClose() {
        settingsPanel.setVisible(false);
    }

    // --- Caméra ---

    @Override
    public void onPhotoSaved(Uri uri, String name) {
        ui.post(() -> {
            if (uri != null) {
                lastUri = uri;
                lastIsVideo = false;
                message("✔ Photo enregistrée", "DCIM/PhotoGVR/" + name, 2500);
            } else {
                message("✖ Photo", "Enregistrement impossible", 3000);
            }
        });
    }

    @Override
    public void onPhotoBytes(byte[] jpeg) {
        // Photo d'un panorama : on la range avec l'angle de la tête du moment
        float yaw = headYaw();
        Panorama p = panorama;
        new Thread(() -> {
            p.add(jpeg, yaw);
            panoWaiting = false;
        }, "PanoramaPhoto").start();
    }

    @Override
    public void onVideoSaved(Uri uri, String name) {
        ui.post(() -> {
            if (uri != null) {
                lastUri = uri;
                lastIsVideo = true;
                message("✔ Vidéo enregistrée", "DCIM/PhotoGVR/" + name, 3000);
            }
            refreshToolbar();
        });
    }

    @Override
    public void onCameraError(String messageText) {
        ui.post(() -> message("✖ Caméra", messageText, 4000));
    }

    // --- Manette ---

    @Override
    public void onControllerState(ControllerState state) {
        events.feed(state);
    }

    @Override
    public void onControllerStatus(GearVrController.Status status, String message) {
    }

    @Override
    public void onButtonDown(int button) {
        if (button == GearVrController.BTN_VOL_UP || button == GearVrController.BTN_VOL_DOWN) {
            // Volume de la manette : zoom, comme un appareil photo
            ui.post(() -> zoom(button == GearVrController.BTN_VOL_UP ? 1.25f : 1 / 1.25f));
        }
    }

    @Override
    public void onButtonUp(int button, boolean longPress) {
        ui.post(() -> {
            switch (button) {
                case GearVrController.BTN_TRIGGER:
                case GearVrController.BTN_TOUCHPAD:
                    select();
                    break;
                case GearVrController.BTN_BACK:
                    back(false);
                    break;
                case GearVrController.BTN_HOME:
                    recenter();
                    break;
                default:
                    break;
            }
        });
    }

    @Override
    public void onLongPress(int button) {
        if (button == GearVrController.BTN_BACK) {
            ui.post(this::finish);
        }
    }

    @Override
    public void onSwipe(int direction) {
        ui.post(() -> {
            if (direction == ControllerEvents.SWIPE_UP) {
                zoom(1.25f);
            } else if (direction == ControllerEvents.SWIPE_DOWN) {
                zoom(1 / 1.25f);
            } else {
                cycleMode();
            }
        });
    }

    // --- Casque ---

    @Override
    public void onHeadsetTap() {
        ui.post(this::select);
    }

    @Override
    public void onHeadsetLongTouch() {
        ui.post(this::recenter);
    }

    @Override
    public void onHeadsetSwipe(int direction) {
        ui.post(() -> {
            switch (direction) {
                case HeadsetPad.SWIPE_UP: zoom(1.25f); break;
                case HeadsetPad.SWIPE_DOWN: zoom(1 / 1.25f); break;
                default: cycleMode(); break;
            }
        });
    }

    @Override
    public void onHeadsetBack(boolean longPress) {
        ui.post(() -> back(longPress));
    }

    @Override
    public void onHeadsetHome(boolean longPress) {
        ui.post(this::recenter);
    }

    @Override
    public boolean dispatchGenericMotionEvent(MotionEvent ev) {
        return headsetPad.onMotionEvent(ev) || super.dispatchGenericMotionEvent(ev);
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        if (!headsetPad.onMotionEvent(ev) && ev.getActionMasked() == MotionEvent.ACTION_UP) {
            select();   // hors du casque : toucher l'écran = comme une tape
        }
        return true;
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        if (headsetPad.onKeyEvent(e)) {
            return true;
        }
        int code = e.getKeyCode();
        if (code == KeyEvent.KEYCODE_VOLUME_UP || code == KeyEvent.KEYCODE_VOLUME_DOWN) {
            if (e.getAction() == KeyEvent.ACTION_DOWN) {
                zoom(code == KeyEvent.KEYCODE_VOLUME_UP ? 1.25f : 1 / 1.25f);
            }
            return true;
        }
        if (e.getAction() == KeyEvent.ACTION_UP) {
            if (code == KeyEvent.KEYCODE_BACK) {
                back(e.getEventTime() - e.getDownTime() > 700);
            } else if (code == KeyEvent.KEYCODE_CAMERA || code == KeyEvent.KEYCODE_ENTER
                    || code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_BUTTON_A) {
                shutter();
            }
        }
        return true;
    }
}
