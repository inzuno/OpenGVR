package org.opengvr.core;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayDeque;
import java.util.Locale;

/**
 * Écran de diagnostic : état de la manette Gear VR en direct et journal des événements
 * d'entrée (pavé tactile et boutons du casque, manettes de jeu...).
 */
public class DiagnosticActivity extends Activity implements GearVrController.Listener {
    private GearVrController controller;
    private TextView statusView, stateView, eventsView;
    private final ArrayDeque<String> events = new ArrayDeque<>();
    private String statusText = "Déconnectée";
    private long lastUiUpdate;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (12 * getResources().getDisplayMetrics().density);
        root.setPadding(pad, pad, pad, pad);
        // Android 15+ affiche les applis « bord à bord » : la barre de titre système recouvrait
        // le haut de la page. On la remplace par un titre dans la page, décalé sous la barre d'état.
        if (getActionBar() != null) {
            getActionBar().hide();
        }
        TextView header = new TextView(this);
        header.setText("Diagnostic Gear VR");
        header.setTextSize(22);
        header.setTypeface(Typeface.DEFAULT_BOLD);
        header.setPadding(0, 0, 0, pad);
        root.addView(header);

        Button connect = new Button(this);
        connect.setText("Connecter la manette Gear VR");
        connect.setOnClickListener(v -> connectController());
        root.addView(connect);

        Button test = new Button(this);
        test.setText("Lancer le test VR (mire)");
        test.setOnClickListener(v -> startActivity(new Intent(this, VrTestActivity.class)));
        root.addView(test);

        statusView = new TextView(this);
        statusView.setTextSize(16);
        root.addView(statusView);

        stateView = new TextView(this);
        stateView.setTypeface(Typeface.MONOSPACE);
        stateView.setTextSize(12);
        root.addView(stateView);

        TextView title = new TextView(this);
        title.setText("\nÉvénements d'entrée (touchez le pavé du casque, appuyez sur les boutons) :");
        root.addView(title);

        eventsView = new TextView(this);
        eventsView.setTypeface(Typeface.MONOSPACE);
        eventsView.setTextSize(11);
        root.addView(eventsView);

        ScrollView scroll = new ScrollView(this);
        scroll.addView(root);
        scroll.setOnApplyWindowInsetsListener((v, insets) -> {
            @SuppressWarnings("deprecation")
            int l = insets.getSystemWindowInsetLeft(), t = insets.getSystemWindowInsetTop(),
                    r = insets.getSystemWindowInsetRight(), b = insets.getSystemWindowInsetBottom();
            root.setPadding(pad + l, pad + t, pad + r, pad + b);
            return insets;
        });
        setContentView(scroll);

        controller = new GearVrController(this);
        controller.setListener(this);
        updateStatus();
    }

    private void connectController() {
        if (!VrPermissions.check(this)) {
            return;
        }
        controller.connect();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        controller.connect();
    }

    @Override
    protected void onDestroy() {
        controller.disconnect();
        super.onDestroy();
    }

    @Override
    public void onControllerStatus(GearVrController.Status status, String message) {
        statusText = status + (message != null ? " — " + message : "");
        runOnUiThread(this::updateStatus);
    }

    private void updateStatus() {
        statusView.setText("Manette : " + statusText);
    }

    private int lastButtons = -1;
    private boolean lastTouching;

    @Override
    public void onControllerState(ControllerState s) {
        if (s.buttons != lastButtons || s.touching != lastTouching
                || (s.touching && s.packets % 10 == 0)) {
            android.util.Log.i("GvrDiag", String.format(Locale.US,
                    "boutons=0x%02x octet58=0x%02x pave=%s x=%d y=%d gyro=%.2f,%.2f,%.2f",
                    s.buttons, s.lastRaw != null ? s.lastRaw[58] & 0xFF : 0,
                    s.touching ? "oui" : "non", s.touchX, s.touchY, s.gyro[0], s.gyro[1], s.gyro[2]));
            lastButtons = s.buttons;
            lastTouching = s.touching;
        }
        long now = System.currentTimeMillis();
        if (now - lastUiUpdate < 50) {
            return;
        }
        lastUiUpdate = now;
        float[] dir = new float[3];
        s.pointingDirection(dir);
        StringBuilder sb = new StringBuilder();
        sb.append(String.format(Locale.US, "paquets %d   batterie %d%%%n", s.packets, s.battery));
        sb.append("boutons : ");
        if (s.pressed(GearVrController.BTN_TRIGGER)) sb.append("[GÂCHETTE] ");
        if (s.pressed(GearVrController.BTN_HOME)) sb.append("[HOME] ");
        if (s.pressed(GearVrController.BTN_BACK)) sb.append("[RETOUR] ");
        if (s.pressed(GearVrController.BTN_TOUCHPAD)) sb.append("[CLIC PAVÉ] ");
        if (s.pressed(GearVrController.BTN_VOL_UP)) sb.append("[VOL+] ");
        if (s.pressed(GearVrController.BTN_VOL_DOWN)) sb.append("[VOL-] ");
        sb.append('\n');
        sb.append(String.format(Locale.US, "pavé : %s x=%d y=%d (max %d)%n",
                s.touching ? "TOUCHÉ" : "-", s.touchX, s.touchY, s.touchMax));
        sb.append(String.format(Locale.US, "accél : %6.2f %6.2f %6.2f m/s²%n", s.accel[0], s.accel[1], s.accel[2]));
        sb.append(String.format(Locale.US, "gyro  : %6.2f %6.2f %6.2f rad/s%n", s.gyro[0], s.gyro[1], s.gyro[2]));
        sb.append(String.format(Locale.US, "visée : %5.2f %5.2f %5.2f%n", dir[0], dir[1], dir[2]));
        if (s.lastRaw != null) {
            sb.append("brut :\n");
            for (int i = 0; i < s.lastRaw.length; i++) {
                sb.append(String.format("%02x", s.lastRaw[i] & 0xFF));
                sb.append(i % 16 == 15 ? '\n' : ' ');
            }
        }
        String text = sb.toString();
        runOnUiThread(() -> stateView.setText(text));

        if (s.pressed(GearVrController.BTN_HOME)) {
            controller.recenter();
        }
    }

    private void logEvent(String e) {
        events.addFirst(e);
        while (events.size() > 40) {
            events.removeLast();
        }
        StringBuilder sb = new StringBuilder();
        for (String s : events) {
            sb.append(s).append('\n');
        }
        eventsView.setText(sb.toString());
    }

    private static String deviceName(InputDevice d) {
        if (d == null) {
            return "?";
        }
        return String.format(Locale.US, "%s [%04x:%04x]", d.getName(), d.getVendorId(), d.getProductId());
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        logEvent(String.format(Locale.US, "TOUCHE %s %s  <- %s",
                KeyEvent.keyCodeToString(event.getKeyCode()),
                event.getAction() == KeyEvent.ACTION_DOWN ? "bas" : "haut",
                deviceName(event.getDevice())));
        if (event.getKeyCode() == KeyEvent.KEYCODE_BACK && event.getAction() == KeyEvent.ACTION_UP
                && event.getDevice() != null && event.getDevice().isVirtual()) {
            finish();
        }
        return true;
    }

    @Override
    public boolean dispatchGenericMotionEvent(MotionEvent ev) {
        logMotion("MOUVEMENT", ev);
        return true;
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        if (ev.getSource() != InputDevice.SOURCE_TOUCHSCREEN) {
            logMotion("TACTILE", ev);
            return true;
        }
        return super.dispatchTouchEvent(ev);
    }

    private void logMotion(String kind, MotionEvent ev) {
        if (ev.getActionMasked() == MotionEvent.ACTION_MOVE && System.currentTimeMillis() - lastUiUpdate < 30) {
            return;
        }
        logEvent(String.format(Locale.US, "%s %s x=%.1f y=%.1f src=0x%x  <- %s", kind,
                MotionEvent.actionToString(ev.getAction()), ev.getX(), ev.getY(), ev.getSource(),
                deviceName(ev.getDevice())));
    }
}
