package org.opengvr.launcher;

import org.opengvr.core.ui.Icons;

import android.app.Activity;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;

import org.opengvr.core.ControllerState;
import org.opengvr.core.GearVrController;
import org.opengvr.core.VrScene;
import org.opengvr.core.VrSettings;
import org.opengvr.core.VrView;
import org.opengvr.core.gl.Shapes;
import org.opengvr.core.ui.UiPanel;

import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Mode test (débogage) : dans le casque, des consignes avec compte à rebours ; tous les
 * événements reçus (pavé et boutons du casque, manette, touches) sont enregistrés dans
 * files/tests/ et dans le journal Android (étiquette OpenGVR-Test). La dernière étape mesure
 * la dérive de la manette immobile et corrige le réglage.
 */
public class DebugActivity extends Activity implements GearVrController.Listener {
    private static final String TAG = "OpenGVR-Test";

    private static final String[][] STEPS = {
            {"Préparation", "Mettez le casque. Le test commence dans quelques secondes.", "8"},
            {"Pavé du casque", "Touchez 3 fois le pavé tactile sur le côté du casque (petites tapes).", "12"},
            {"Pavé du casque", "Glissez le doigt vers l'AVANT, puis vers l'ARRIÈRE, plusieurs fois.", "12"},
            {"Pavé du casque", "Glissez le doigt vers le HAUT, puis vers le BAS, plusieurs fois.", "12"},
            {"Bouton Retour du casque", "Appuyez 3 fois sur le bouton Retour du casque.", "12"},
            {"Autres boutons du casque", "Appuyez sur les autres boutons du casque (Home, volume…), s'il y en a.", "12"},
            {"Manette (si vous en avez une)", "Appuyez sur chaque bouton de la manette, et glissez sur son pavé.", "15"},
            {"Dérive de la manette", "POSEZ la manette à plat et ne la touchez plus. Mesure de la dérive…", "20"},
            {"Calibration de la manette", "RETOURNEZ la manette (face vers le bas), posée à plat, sans la toucher.", "15"},
            {"Terminé", "Merci ! Le journal du test est enregistré. Retour (manette ou téléphone) : quitter.", "0"},
    };

    private final Handler ui = new Handler(Looper.getMainLooper());
    private VrView vrView;
    private GearVrController controller;
    private VrSettings settings;
    private final InstructionPanel panel = new InstructionPanel();
    private org.opengvr.core.PassthroughLayer passthrough;
    private FileWriter log;
    private int step = -1;
    private long stepEnd;
    private volatile String lastEvent = "—";
    private int eventCount;

    // Mesure de la dérive
    private float driftStartYaw = Float.NaN;
    private long driftStartMs;
    private volatile ControllerState lastState;
    private String result = "";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON | WindowManager.LayoutParams.FLAG_FULLSCREEN);
        settings = VrSettings.load(this);
        controller = new GearVrController(this);
        controller.applySettings(settings);
        controller.setListener(this);
        panel.setPlacement(1.6f, 1.6f, 0f);
        passthrough = new org.opengvr.core.PassthroughLayer(this);
        // Réalité augmentée en fond si la caméra est autorisée (on voit ce qu'on fait)
        passthrough.setEnabled(checkSelfPermission(android.Manifest.permission.CAMERA)
                == android.content.pm.PackageManager.PERMISSION_GRANTED);
        vrView = new VrView(this, new TestScene(), settings);
        setContentView(vrView);
        vrView.setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN);
        openLog();
        nextStep();
        ui.post(tick);
    }

    @Override
    protected void onResume() {
        super.onResume();
        vrView.onResume();
        controller.connect();
        passthrough.setEnabled(checkSelfPermission(android.Manifest.permission.CAMERA)
                == android.content.pm.PackageManager.PERMISSION_GRANTED);
    }

    @Override
    protected void onPause() {
        passthrough.setEnabled(false);
        controller.disconnect();
        vrView.onPause();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        ui.removeCallbacksAndMessages(null);
        record("FIN du test, " + eventCount + " événements");
        try {
            if (log != null) {
                log.close();
            }
        } catch (IOException ignored) {
        }
        super.onDestroy();
    }

    // --- Journal ---

    private void openLog() {
        try {
            File dir = new File(getExternalFilesDir(null) != null ? getExternalFilesDir(null) : getFilesDir(), "tests");
            dir.mkdirs();
            String name = "test_" + new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.FRANCE).format(new Date()) + ".txt";
            log = new FileWriter(new File(dir, name));
            record("Test OpenGVR " + name + " — " + android.os.Build.MODEL + " Android " + android.os.Build.VERSION.RELEASE);
            for (int id : android.hardware.input.InputManager.class.cast(getSystemService(INPUT_SERVICE)).getInputDeviceIds()) {
                InputDevice d = InputDevice.getDevice(id);
                if (d != null) {
                    record(String.format(Locale.US, "périphérique %d : %s [%04x:%04x] sources=0x%x", id, d.getName(),
                            d.getVendorId(), d.getProductId(), d.getSources()));
                }
            }
        } catch (IOException e) {
            Log.w(TAG, e);
        }
    }

    private synchronized void record(String line) {
        String l = String.format(Locale.FRANCE, "%8d [étape %d] %s", SystemClock.uptimeMillis() % 100000000, step, line);
        Log.i(TAG, l);
        if (log != null) {
            try {
                log.write(l + "\n");
                log.flush();
            } catch (IOException ignored) {
            }
        }
    }

    private void event(String e) {
        eventCount++;
        lastEvent = e;
        record(e);
        panel.invalidate();
    }

    // --- Déroulé ---

    private void nextStep() {
        if (step == 7) {
            finishDrift();
        }
        step++;
        if (step >= STEPS.length) {
            return;
        }
        int secs = Integer.parseInt(STEPS[step][2]);
        stepEnd = SystemClock.uptimeMillis() + secs * 1000L;
        lastEvent = "—";
        record("=== " + STEPS[step][0] + " : " + STEPS[step][1]);
        if (step == 7) {
            driftStartYaw = Float.NaN;
        }
        panel.invalidate();
    }

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            if (step < STEPS.length - 1 && SystemClock.uptimeMillis() >= stepEnd) {
                nextStep();
            }
            if (step == 7 && Float.isNaN(driftStartYaw) && lastState != null && lastState.connected
                    && SystemClock.uptimeMillis() > stepEnd - 17000) {
                // Mesure après 3 s de stabilisation
                driftStartYaw = yaw(lastState);
                driftStartMs = SystemClock.uptimeMillis();
            }
            panel.invalidate();
            ui.postDelayed(this, 250);
        }
    };

    private static float yaw(ControllerState s) {
        float[] d = new float[3];
        s.pointingDirection(d);
        return (float) Math.toDegrees(Math.atan2(-d[0], -d[2]));
    }

    private void finishDrift() {
        ControllerState s = lastState;
        if (s == null || !s.connected || Float.isNaN(driftStartYaw)) {
            result = "Dérive non mesurée (manette absente ou déconnectée).";
            record(result);
            return;
        }
        float dt = (SystemClock.uptimeMillis() - driftStartMs) / 1000f;
        float dyaw = yaw(s) - driftStartYaw;
        if (dyaw > 180) dyaw -= 360;
        if (dyaw < -180) dyaw += 360;
        float rate = dyaw / Math.max(dt, 1f);      // °/s, positif = vers la gauche
        // Nouvelle correction = ancienne - dérive mesurée (qui est mesurée après correction)
        float newDrift = Math.round((settings.controllerDrift - rate) * 10) / 10f;
        // Mesure seulement : la compensation automatique du gyroscope (manette immobile)
        // fausse une correction fixe ; le réglage manuel reste dans la mire et les réglages.
        result = String.format(Locale.FRANCE, "Dérive mesurée %+.2f °/s sur %.0f s (correction actuelle %+.1f °/s, suggestion %+.1f).",
                rate, dt, settings.controllerDrift, newDrift);
        record(result);
    }

    // --- Événements ---

    private static String dev(InputDevice d) {
        return d == null ? "?" : String.format(Locale.US, "%s [%04x:%04x]", d.getName(), d.getVendorId(), d.getProductId());
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        event(String.format(Locale.US, "TOUCHE %s %s rép=%d scan=%d <- %s", KeyEvent.keyCodeToString(e.getKeyCode()),
                e.getAction() == KeyEvent.ACTION_DOWN ? "bas" : "haut", e.getRepeatCount(), e.getScanCode(), dev(e.getDevice())));
        // Fin du test : Retour quitte ; pendant le test, tout est seulement enregistré
        if (step >= STEPS.length - 1 && e.getKeyCode() == KeyEvent.KEYCODE_BACK && e.getAction() == KeyEvent.ACTION_UP) {
            finish();
        }
        return true;
    }

    @Override
    public boolean dispatchGenericMotionEvent(MotionEvent e) {
        motion("MOUVEMENT", e);
        return true;
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent e) {
        motion("TACTILE", e);
        return true;
    }

    private void motion(String kind, MotionEvent e) {
        event(String.format(Locale.US, "%s %s x=%.0f y=%.0f relX=%.0f relY=%.0f vscroll=%.1f hscroll=%.1f boutons=%d src=0x%x <- %s",
                kind, MotionEvent.actionToString(e.getAction()), e.getX(), e.getY(),
                e.getAxisValue(MotionEvent.AXIS_RELATIVE_X), e.getAxisValue(MotionEvent.AXIS_RELATIVE_Y),
                e.getAxisValue(MotionEvent.AXIS_VSCROLL), e.getAxisValue(MotionEvent.AXIS_HSCROLL),
                e.getButtonState(), e.getSource(), dev(e.getDevice())));
    }

    private int lastButtons = -1;
    private boolean lastTouch;
    private int lastCalibrations;

    @Override
    public void onControllerState(ControllerState s) {
        lastState = s;
        if (s.calibrations != lastCalibrations) {
            lastCalibrations = s.calibrations;
            ui.post(() -> event("MANETTE calibrée (retournée à plat)"));
        }
        // Bouton Retour de la manette : quitter à la fin du test (ou appui en fin d'étape 8)
        if ((s.buttons & GearVrController.BTN_BACK) != 0 && (lastButtons & GearVrController.BTN_BACK) == 0
                && step >= STEPS.length - 1) {
            ui.post(this::finish);
        }
        if (s.buttons != lastButtons || s.touching != lastTouch) {
            lastButtons = s.buttons;
            lastTouch = s.touching;
            ui.post(() -> event(String.format(Locale.US, "MANETTE boutons=0x%02x pavé=%s x=%d y=%d",
                    s.buttons, s.touching ? "oui" : "non", s.touchX, s.touchY)));
        }
    }

    @Override
    public void onControllerStatus(GearVrController.Status status, String message) {
        ui.post(() -> record("MANETTE statut " + status + (message != null ? " " + message : "")));
    }

    // --- Affichage ---

    private class InstructionPanel extends UiPanel {
        InstructionPanel() {
            super(1600, 700);
        }

        @Override
        protected void drawExtra() {
            int i = Math.max(0, Math.min(step, STEPS.length - 1));
            paint.setColor(Color.rgb(120, 200, 255));
            paint.setTextSize(52);
            Icons.drawText(canvas, "Mode test — étape " + i + " / " + (STEPS.length - 1), 50, 90, paint);
            paint.setColor(Color.WHITE);
            paint.setTextSize(80);
            paint.setFakeBoldText(true);
            Icons.drawText(canvas, STEPS[i][0], 50, 200, paint);
            paint.setFakeBoldText(false);
            paint.setTextSize(52);
            android.text.TextPaint tp = new android.text.TextPaint(paint);
            String body = i == STEPS.length - 1 && !result.isEmpty() ? STEPS[i][1] + "\n" + result : STEPS[i][1];
            android.text.StaticLayout sl = new android.text.StaticLayout(body, tp, 1500,
                    android.text.Layout.Alignment.ALIGN_NORMAL, 1f, 0f, false);
            canvas.save();
            canvas.translate(50, 240);
            sl.draw(canvas);
            canvas.restore();
            if (i < STEPS.length - 1) {
                long left = Math.max(0, (stepEnd - SystemClock.uptimeMillis() + 999) / 1000);
                paint.setColor(Color.rgb(255, 210, 90));
                paint.setTextSize(140);
                paint.setFakeBoldText(true);
                String c = Long.toString(left);
                Icons.drawText(canvas, c, 1550 - Icons.measureText(c, paint), 160, paint);
                paint.setFakeBoldText(false);
            }
            paint.setColor(Color.rgb(170, 180, 200));
            paint.setTextSize(40);
            String le = "Dernier événement : " + lastEvent;
            if (Icons.measureText(le, paint) > 1500) {
                le = le.substring(0, Math.min(le.length(), 70)) + "…";
            }
            Icons.drawText(canvas, le, 50, 650, paint);
        }
    }

    /** Scène du test : caméra arrière en fond (réalité augmentée) et consignes devant. */
    private class TestScene implements VrScene {
        private final Shapes shapes = new Shapes();

        @Override
        public void onGlInit() {
            shapes.init();
            passthrough.init(settings);
            panel.glInit();
        }

        @Override
        public void onFrame(float[] headRotation) {
            passthrough.update();
            panel.glUpdate();
        }

        @Override
        public void drawEye(int eye, float[] view, float[] projection) {
            if (passthrough.isEnabled()) {
                passthrough.draw(eye, projection);
            } else {
                shapes.drawGrid(view, projection);
            }
            panel.draw(view, projection);
        }
    }
}
