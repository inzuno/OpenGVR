package org.opengvr.core;

import org.opengvr.core.ui.Icons;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.SurfaceTexture;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.Surface;
import android.view.View;
import android.view.WindowManager;

import org.opengvr.core.ui.UiPanel;

import java.util.ArrayDeque;
import java.util.Locale;

/**
 * Diagnostic dans le casque : état de la manette en direct (boutons, pavé, capteurs, visée,
 * batterie), événements du pavé et des boutons du casque, suivi de la tête.
 * Retour (manette) ou appui long sur Retour (casque) : quitter. Home : recentrer.
 */
public class DiagnosticVrActivity extends Activity implements CinemaScene.Callbacks, GearVrController.Listener {
    private final Handler ui = new Handler(Looper.getMainLooper());
    private VrView vrView;
    private CinemaScene scene;
    private GearVrController controller;
    private final DiagPanel panel = new DiagPanel();
    private volatile String status = "recherche…";
    private volatile ControllerState state;
    private final ArrayDeque<String> events = new ArrayDeque<>();
    private long backDown;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON | WindowManager.LayoutParams.FLAG_FULLSCREEN);
        VrPermissions.check(this);
        VrSettings settings = VrSettings.load(this);
        controller = new GearVrController(this);
        controller.applySettings(settings);
        controller.setListener(this);
        scene = new CinemaScene(settings, controller, this);
        scene.setVideoSize(16, 9);
        panel.setPlacement(2.4f, 2.0f, 0f);
        scene.addPanel(panel);
        vrView = new VrView(this, scene, settings);
        setContentView(vrView);
        vrView.setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN);
        event("Diagnostic lancé — Retour (manette) ou appui long Retour (casque) pour quitter");
    }

    @Override
    protected void onResume() {
        super.onResume();
        vrView.onResume();
        controller.connect();
        ui.post(refresh);
    }

    @Override
    protected void onPause() {
        ui.removeCallbacks(refresh);
        controller.disconnect();
        vrView.onPause();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        scene.release();
        super.onDestroy();
    }

    private final Runnable refresh = new Runnable() {
        @Override
        public void run() {
            panel.invalidate();
            ui.postDelayed(this, 100);
        }
    };

    private void event(String e) {
        synchronized (events) {
            events.addFirst(e);
            while (events.size() > 7) {
                events.removeLast();
            }
        }
        panel.invalidate();
    }

    // --- Scène ---

    @Override
    public void onVideoSurfaceReady(Surface surface, SurfaceTexture texture) {
        // Écran vidéo inutilisé : on le remplit de noir
        try {
            android.graphics.Canvas c = surface.lockCanvas(null);
            c.drawColor(Color.BLACK);
            surface.unlockCanvasAndPost(c);
        } catch (Exception ignored) {
        }
    }

    @Override
    public void onPointer(boolean onScreen, float u, float v) {
    }

    // --- Manette ---

    @Override
    public void onControllerStatus(GearVrController.Status s, String message) {
        status = s + (message != null ? " — " + message : "");
        event("Manette : " + status);
    }

    private int lastButtons;

    @Override
    public void onControllerState(ControllerState s) {
        state = s.copy();
        if (s.buttons != lastButtons) {
            int changed = s.buttons ^ lastButtons;
            lastButtons = s.buttons;
            if ((changed & s.buttons & GearVrController.BTN_BACK) != 0) {
                ui.post(this::finish);
            }
            if ((changed & s.buttons & GearVrController.BTN_HOME) != 0) {
                ui.post(() -> {
                    vrView.getTracker().recenter();
                    controller.recenter();
                });
            }
        }
    }

    // --- Casque (pavé et boutons) ---

    private static String device(InputDevice d) {
        return d == null ? "?" : d.getName();
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        if (e.getRepeatCount() == 0) {
            event(String.format(Locale.FRANCE, "Touche %s %s (%s)", KeyEvent.keyCodeToString(e.getKeyCode())
                    .replace("KEYCODE_", ""), e.getAction() == KeyEvent.ACTION_DOWN ? "appuyée" : "relâchée", device(e.getDevice())));
        }
        if (e.getKeyCode() == KeyEvent.KEYCODE_BACK) {
            if (e.getAction() == KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0) {
                backDown = e.getEventTime();
            } else if (e.getAction() == KeyEvent.ACTION_UP && e.getEventTime() - backDown > 700) {
                finish();
            }
        } else if (e.getKeyCode() == KeyEvent.KEYCODE_FORWARD && e.getAction() == KeyEvent.ACTION_UP) {
            vrView.getTracker().recenter();
        }
        return true;
    }

    private void motion(MotionEvent ev) {
        int a = ev.getActionMasked();
        if (a == MotionEvent.ACTION_DOWN || a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_SCROLL
                || a == MotionEvent.ACTION_BUTTON_PRESS) {
            String name = a == MotionEvent.ACTION_DOWN ? "pavé touché" : a == MotionEvent.ACTION_UP ? "pavé relâché"
                    : a == MotionEvent.ACTION_SCROLL ? "défilement" : "clic";
            event(String.format(Locale.FRANCE, "Casque : %s x=%.0f y=%.0f (%s)", name, ev.getX(), ev.getY(),
                    device(ev.getDevice())));
        }
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        motion(ev);
        return true;
    }

    @Override
    public boolean dispatchGenericMotionEvent(MotionEvent ev) {
        motion(ev);
        return true;
    }

    /** Panneau affiché devant soi, redessiné 10 fois par seconde. */
    private class DiagPanel extends UiPanel {
        private final float[] head = new float[9];

        DiagPanel() {
            super(2000, 1100);
        }

        @Override
        protected void drawExtra() {
            ControllerState s = state;
            paint.setColor(Color.WHITE);
            paint.setFakeBoldText(true);
            paint.setTextSize(64);
            Icons.drawText(canvas, "Diagnostic Gear VR", 40, 80, paint);
            paint.setFakeBoldText(false);
            paint.setTextSize(40);
            Icons.drawText(canvas, "Manette : " + status, 40, 150, paint);

            // Boutons : pastilles allumées quand appuyés
            String[] names = {"Gâchette", "Home", "Retour", "Clic pavé", "Vol +", "Vol −"};
            int[] bits = {GearVrController.BTN_TRIGGER, GearVrController.BTN_HOME, GearVrController.BTN_BACK,
                    GearVrController.BTN_TOUCHPAD, GearVrController.BTN_VOL_UP, GearVrController.BTN_VOL_DOWN};
            float x = 40;
            for (int i = 0; i < names.length; i++) {
                boolean on = s != null && s.pressed(bits[i]);
                paint.setColor(on ? Color.rgb(90, 200, 120) : Color.rgb(50, 60, 90));
                float w = Icons.measureText(names[i], paint) + 50;
                canvas.drawRoundRect(new RectF(x, 190, x + w, 260), 20, 20, paint);
                paint.setColor(Color.WHITE);
                Icons.drawText(canvas, names[i], x + 25, 240, paint);
                x += w + 20;
            }

            // Pavé : cercle avec la position du doigt
            float cx = 1700, cy = 470, r = 190;
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(5);
            paint.setColor(Color.rgb(120, 140, 190));
            canvas.drawCircle(cx, cy, r, paint);
            paint.setStyle(Paint.Style.FILL);
            if (s != null && s.touching) {
                paint.setColor(Color.rgb(90, 170, 255));
                canvas.drawCircle(cx + (s.touchNormX() - 0.5f) * 2 * r, cy + (s.touchNormY() - 0.5f) * 2 * r, 26, paint);
            }
            paint.setColor(Color.WHITE);
            paint.setTextSize(34);
            Icons.drawText(canvas, "Pavé de la manette", cx - 150, cy + r + 50, paint);

            // Valeurs
            paint.setTextSize(38);
            float y = 330;
            if (s != null) {
                float[] dir = new float[3];
                s.pointingDirection(dir);
                line(String.format(Locale.FRANCE, "Batterie %s · paquets %d · calibrations %d",
                        s.battery >= 0 ? s.battery + " %" : "?", s.packets, s.calibrations), y);
                y += 52;
                line(String.format(Locale.FRANCE, "Pavé : %s  x=%d  y=%d", s.touching ? "touché" : "—", s.touchX, s.touchY), y);
                y += 52;
                line(String.format(Locale.FRANCE, "Accéléromètre : %6.2f %6.2f %6.2f m/s²", s.accel[0], s.accel[1], s.accel[2]), y);
                y += 52;
                line(String.format(Locale.FRANCE, "Gyroscope : %6.2f %6.2f %6.2f rad/s", s.gyro[0], s.gyro[1], s.gyro[2]), y);
                y += 52;
                line(String.format(Locale.FRANCE, "Visée : %5.2f %5.2f %5.2f", dir[0], dir[1], dir[2]), y);
                y += 52;
            } else {
                line("Pas de données de la manette (allumez-la : appui sur Home)", y);
                y += 52;
            }
            vrView.getTracker().getHeadRotation(head, 0);
            line(String.format(Locale.FRANCE, "Tête : lacet %4.0f°  tangage %4.0f°",
                    Math.toDegrees(Math.atan2(head[2], head[8])), Math.toDegrees(Math.asin(Math.max(-1, Math.min(1, -head[5]))))), y);
            y += 70;

            paint.setColor(Color.rgb(170, 200, 255));
            paint.setTextSize(34);
            Icons.drawText(canvas, "Derniers événements (pavé et boutons du casque, manette) :", 40, y, paint);
            y += 46;
            paint.setColor(Color.WHITE);
            synchronized (events) {
                for (String e : events) {
                    Icons.drawText(canvas, e.length() > 95 ? e.substring(0, 94) + "…" : e, 40, y, paint);
                    y += 44;
                }
            }
        }

        private void line(String t, float y) {
            paint.setColor(Color.WHITE);
            Icons.drawText(canvas, t, 40, y, paint);
        }
    }
}
