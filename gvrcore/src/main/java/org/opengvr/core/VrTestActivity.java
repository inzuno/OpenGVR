package org.opengvr.core;

import android.app.Activity;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.SurfaceTexture;
import android.os.Bundle;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.Surface;
import android.view.View;
import android.view.WindowManager;

import java.util.Locale;

/**
 * Test et réglage dans le casque : une mire est affichée sur l'écran virtuel.
 *
 * Manette : glisser gauche/droite = choisir le réglage, glisser haut/bas = modifier,
 * Home = recentrer, Retour = quitter. Pavé du casque : mêmes gestes (flèches).
 */
public class VrTestActivity extends Activity implements CinemaScene.Callbacks, ControllerEvents.Handler,
        GearVrController.Listener {

    private static final String[] PARAMS = {
            "Distorsion", "Écart des lentilles", "Décalage vertical", "Taille de l'écran",
            "Distance de l'écran", "Écran incurvé", "Aberration chromatique", "Dérive de la manette",
            "Calibration de la manette", "Format de la réalité augmentée",
            "Rotation de la caméra (RA)", "Objectif de la caméra (RA)"};

    private VrView vrView;
    private CinemaScene scene;
    private GearVrController controller;
    private final ControllerEvents events = new ControllerEvents(this);
    private final HeadsetPad headsetPad = new HeadsetPad(new HeadsetPad.Listener() {
        @Override
        public void onHeadsetTap() {
            lastInput = "tape sur le pavé du casque";
            runOnUiThread(() -> selectParam(+1));
        }

        @Override
        public void onHeadsetLongTouch() {
            lastInput = "appui long sur le pavé du casque";
            runOnUiThread(VrTestActivity.this::recenter);
        }

        @Override
        public void onHeadsetSwipe(int direction) {
            lastInput = "glissement casque " + direction;
            runOnUiThread(() -> {
                switch (direction) {
                    case HeadsetPad.SWIPE_FORWARD: selectParam(+1); break;
                    case HeadsetPad.SWIPE_BACKWARD: selectParam(-1); break;
                    case HeadsetPad.SWIPE_UP: adjust(+1); break;
                    default: adjust(-1); break;
                }
            });
        }

        @Override
        public void onHeadsetBack(boolean longPress) {
            runOnUiThread(VrTestActivity.this::finish);
        }

        @Override
        public void onHeadsetHome(boolean longPress) {
            runOnUiThread(VrTestActivity.this::recenter);
        }
    });
    private VrSettings settings;
    private int param;

    private Thread painter;
    private volatile boolean painting;
    private volatile Surface surface;
    private volatile String lastInput = "-";
    private volatile String ctrlStatus = "manette déconnectée";
    private volatile float pointerU = -1, pointerV = -1;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON | WindowManager.LayoutParams.FLAG_FULLSCREEN);
        settings = VrSettings.load(this);
        VrPermissions.check(this);
        if (settings.reverseLandscape) {
            setRequestedOrientation(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE);
        }

        controller = new GearVrController(this);
        controller.applySettings(settings);
        controller.setListener(this);
        scene = new CinemaScene(settings, controller, this);
        scene.setVideoSize(1920, 1080);
        vrView = new VrView(this, scene, settings);
        setContentView(vrView);
        hideSystemUi();
    }

    private void hideSystemUi() {
        vrView.setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN);
    }

    @Override
    protected void onResume() {
        super.onResume();
        vrView.onResume();
        controller.connect();
        startPainter();
    }

    @Override
    protected void onPause() {
        painting = false;
        controller.disconnect();
        vrView.onPause();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        scene.release();
        super.onDestroy();
    }

    // --- Mire ---

    @Override
    public void onVideoSurfaceReady(Surface s, SurfaceTexture texture) {
        surface = s;
    }

    @Override
    public void onPointer(boolean onScreen, float u, float v) {
        headsetPad.poll();
        pointerU = onScreen ? u : -1;
        pointerV = onScreen ? v : -1;
    }

    private void startPainter() {
        painting = true;
        painter = new Thread(() -> {
            Paint line = new Paint();
            line.setColor(Color.rgb(60, 90, 140));
            line.setStrokeWidth(2);
            Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
            text.setColor(Color.WHITE);
            text.setTextSize(44);
            Paint big = new Paint(Paint.ANTI_ALIAS_FLAG);
            big.setColor(Color.rgb(120, 200, 255));
            big.setTextSize(90);
            big.setFakeBoldText(true);
            Paint circle = new Paint(Paint.ANTI_ALIAS_FLAG);
            circle.setStyle(Paint.Style.STROKE);
            circle.setStrokeWidth(4);
            circle.setColor(Color.rgb(255, 200, 80));
            Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
            dot.setColor(Color.rgb(255, 80, 80));

            while (painting) {
                Surface s = surface;
                if (s == null || !s.isValid()) {
                    sleep(50);
                    continue;
                }
                Canvas c;
                try {
                    c = s.lockCanvas(null);
                } catch (Exception e) {
                    sleep(50);
                    continue;
                }
                int w = c.getWidth(), h = c.getHeight();
                c.drawColor(Color.rgb(15, 18, 28));
                for (int i = 0; i <= 16; i++) {
                    c.drawLine(w * i / 16f, 0, w * i / 16f, h, line);
                    c.drawLine(0, h * i / 9f, w, h * i / 9f, line);
                }
                c.drawCircle(w / 2f, h / 2f, h * 0.45f, circle);
                c.drawCircle(w / 2f, h / 2f, h * 0.2f, circle);
                c.drawText("MoonlightGVR — mire de test", w * 0.05f, h * 0.12f, big);

                VrSettings st = settings;
                String[] lines = {
                        String.format(Locale.FRANCE, "> %s : %s", PARAMS[param], valueOf(param, st)),
                        "Manette : glisser ←/→ choisir, ↑/↓ modifier, Home recentrer",
                        "Casque : glisser avant/arrière = choisir, haut/bas = modifier, Retour = quitter",
                        String.format(Locale.FRANCE, "Distorsion %.2f · lentilles %.0f mm · vertical %.0f mm",
                                st.distortionScale, st.lensSeparation * 1000, st.verticalOffset * 1000),
                        String.format(Locale.FRANCE, "Écran %.1f m à %.1f m%s · %.0f i/s",
                                st.screenWidth, st.screenDistance, st.curvedScreen ? " (incurvé)" : "",
                                vrView.getRenderer().fps),
                        "Manette : " + ctrlStatus,
                        "Dernière entrée : " + lastInput,
                };
                for (int i = 0; i < lines.length; i++) {
                    c.drawText(lines[i], w * 0.05f, h * (0.30f + i * 0.09f), text);
                }
                if (pointerU >= 0) {
                    c.drawCircle(pointerU * w, pointerV * h, 12, dot);
                }
                s.unlockCanvasAndPost(c);
                sleep(33);
            }
        }, "Mire");
        painter.start();
    }

    private static void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException ignored) {
        }
    }

    private static String valueOf(int p, VrSettings s) {
        switch (p) {
            case 0: return String.format(Locale.FRANCE, "%.2f", s.distortionScale);
            case 1: return String.format(Locale.FRANCE, "%.0f mm", s.lensSeparation * 1000);
            case 2: return String.format(Locale.FRANCE, "%.0f mm", s.verticalOffset * 1000);
            case 3: return String.format(Locale.FRANCE, "%.1f m", s.screenWidth);
            case 4: return String.format(Locale.FRANCE, "%.1f m", s.screenDistance);
            case 5: return s.curvedScreen ? "oui" : "non";
            case 7: return String.format(Locale.FRANCE, "%+.1f °/s (+ = vers la gauche)", s.controllerDrift);
            case 8: return s.controllerCalibrationSeconds <= 0 ? "désactivée" : s.controllerCalibrationSeconds + " s retournée et immobile";
            case 9: return s.arFormat43 ? "4:3 (image entière du capteur)" : "16:9 (large)";
            case 10: return (s.cameraTurns * 90) + "°" + (s.cameraTurns == 2 ? " (image retournée)" : "");
            case 11: return CameraLenses.NAMES[s.cameraLens] + " (si le téléphone l'a)";
            default: return s.chromaCorrection ? "oui" : "non";
        }
    }

    // --- Réglages ---

    private void selectParam(int delta) {
        param = (param + delta + PARAMS.length) % PARAMS.length;
    }

    private void adjust(int dir) {
        VrSettings s = VrSettings.load(this);
        switch (param) {
            case 0: s.distortionScale = Math.max(0, Math.round((s.distortionScale + dir * 0.05f) * 100) / 100f); break;
            case 1: s.lensSeparation += dir * 0.001f; break;
            case 2: s.verticalOffset += dir * 0.001f; break;
            case 3: s.screenWidth = Math.max(0.5f, s.screenWidth + dir * 0.25f); break;
            case 4: s.screenDistance = Math.max(0.5f, s.screenDistance + dir * 0.25f); break;
            case 5: s.curvedScreen = !s.curvedScreen; break;
            case 7: s.controllerDrift = Math.round((s.controllerDrift + dir * 0.2f) * 10) / 10f; break;
            case 8: {
                int v = s.controllerCalibrationSeconds + dir;
                s.controllerCalibrationSeconds = v < 2 ? (dir < 0 ? 0 : 2) : Math.min(15, v);
                break;
            }
            case 9: s.arFormat43 = !s.arFormat43; break;
            case 10: s.cameraTurns = (s.cameraTurns + dir + 4) & 3; break;
            case 11: s.cameraLens = (s.cameraLens + dir + 3) % 3; break;
            default: s.chromaCorrection = !s.chromaCorrection; break;
        }
        s.save(this);
        android.preference.PreferenceManager.getDefaultSharedPreferences(this).edit()
                .putBoolean(VrSettings.KEY_CURVED, s.curvedScreen)
                .putBoolean(VrSettings.KEY_CHROMA, s.chromaCorrection)
                .apply();
        settings = s;
        controller.applySettings(s);
        scene.setSettings(s);
        vrView.getRenderer().updateSettings(s);
    }

    private void recenter() {
        vrView.getTracker().recenter();
        controller.recenter();
    }

    // --- Manette Gear VR ---

    @Override
    public void onControllerState(ControllerState state) {
        events.feed(state);
    }

    @Override
    public void onControllerStatus(GearVrController.Status status, String message) {
        ctrlStatus = status + (message != null ? " (" + message + ")" : "");
    }

    @Override
    public void onButtonUp(int button, boolean longPress) {
        lastInput = "manette bouton " + button + (longPress ? " (long)" : "");
        runOnUiThread(() -> {
            if (button == GearVrController.BTN_HOME) {
                recenter();
            } else if (button == GearVrController.BTN_BACK) {
                finish();
            } else if (button == GearVrController.BTN_TRIGGER || button == GearVrController.BTN_TOUCHPAD) {
                adjust(+1);
            }
        });
    }

    @Override
    public void onSwipe(int direction) {
        lastInput = "manette glissement " + direction;
        runOnUiThread(() -> {
            switch (direction) {
                case ControllerEvents.SWIPE_LEFT: selectParam(-1); break;
                case ControllerEvents.SWIPE_RIGHT: selectParam(+1); break;
                case ControllerEvents.SWIPE_UP: adjust(+1); break;
                default: adjust(-1); break;
            }
        });
    }

    // --- Pavé et boutons du casque, clavier, manette de jeu ---

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (headsetPad.onKeyEvent(event)) {
            return true;
        }
        lastInput = KeyEvent.keyCodeToString(event.getKeyCode())
                + (event.getDevice() != null ? " <- " + event.getDevice().getName() : "");
        if (event.getAction() != KeyEvent.ACTION_UP) {
            return true;
        }
        switch (event.getKeyCode()) {
            case KeyEvent.KEYCODE_BACK:
            case KeyEvent.KEYCODE_ESCAPE:
            case KeyEvent.KEYCODE_BUTTON_B:
                finish();
                return true;
            case KeyEvent.KEYCODE_DPAD_LEFT: selectParam(-1); return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT: selectParam(+1); return true;
            case KeyEvent.KEYCODE_DPAD_UP: adjust(+1); return true;
            case KeyEvent.KEYCODE_DPAD_DOWN: adjust(-1); return true;
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_BUTTON_A:
                recenter();
                return true;
            case KeyEvent.KEYCODE_VOLUME_UP:
            case KeyEvent.KEYCODE_VOLUME_DOWN:
                return super.dispatchKeyEvent(event);
            default:
                return true;
        }
    }

    @Override
    public boolean dispatchGenericMotionEvent(MotionEvent ev) {
        if (headsetPad.onMotionEvent(ev)) {
            return true;
        }
        lastInput = String.format(Locale.US, "mouvement %s x=%.0f y=%.0f <- %s",
                MotionEvent.actionToString(ev.getAction()), ev.getX(), ev.getY(),
                ev.getDevice() != null ? ev.getDevice().getName() : "?");
        return true;
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        if (headsetPad.onMotionEvent(ev)) {
            return true;
        }
        // Un appui sur l'écran (hors casque) recentre la vue.
        if (ev.getActionMasked() == MotionEvent.ACTION_UP) {
            recenter();
        }
        lastInput = String.format(Locale.US, "tactile %s src=0x%x <- %s",
                MotionEvent.actionToString(ev.getAction()), ev.getSource(),
                ev.getDevice() != null ? ev.getDevice().getName() : "?");
        return true;
    }
}
