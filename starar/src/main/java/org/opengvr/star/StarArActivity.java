package org.opengvr.star;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.hardware.GeomagneticField;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.location.Location;
import android.location.LocationManager;
import android.net.Uri;
import android.opengl.GLES20;
import android.opengl.GLSurfaceView;
import android.opengl.Matrix;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.preference.PreferenceManager;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.opengvr.core.GearVrController;
import org.opengvr.core.HeadTracker;
import org.opengvr.core.PassthroughLayer;
import org.opengvr.core.VrSettings;

import java.util.ArrayList;
import java.util.List;

import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.opengles.GL10;

/**
 * StarAR : StarGVR sans casque. On lève le téléphone vers le ciel : l'écran montre les étoiles,
 * les constellations et les planètes là où elles sont, sur l'image de la caméra ou seules.
 * Toucher un astre ouvre sa fiche ; boutons : vue, recherche vocale, visite guidée, voyage, réglages.
 */
public class StarArActivity extends Activity implements StarScene.Listener, SensorEventListener {
    private final Handler ui = new Handler(Looper.getMainLooper());
    private StarScene scene;
    private GLSurfaceView glView;
    private HeadTracker tracker;
    private PassthroughLayer passthrough;
    private SensorManager sensors;
    private SharedPreferences prefs;
    private final float[] rotMatrix = new float[9];
    private TextView label, hint;
    private Button viewButton;
    /** Champ de vision vertical de l'écran (degrés), modifiable en pinçant. */
    private volatile float fovY = 55;
    private volatile float aspect = 2f;
    private final float[] head = new float[9], view = new float[16], proj = new float[16], invVp = new float[16];
    /** Visite : cap au moment de l'arrivée, pour mettre l'astre devant le téléphone. */
    private volatile float visitYaw;
    private List<SkyGuide.TourItem> tour = new ArrayList<>();
    private int tourIndex = -1;
    private SpeechRecognizer recognizer;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON | WindowManager.LayoutParams.FLAG_FULLSCREEN);
        prefs = PreferenceManager.getDefaultSharedPreferences(this);
        VrSettings settings = VrSettings.load(this);
        // Pas de manette ici : l'objet existe mais n'est jamais connecté
        scene = new StarScene(new GearVrController(this), this);
        passthrough = new PassthroughLayer(this);
        scene.setPassthrough(passthrough, settings);
        scene.setContext(this);
        scene.addCardinals(new String[]{"N", "NE", "E", "SE", "S", "SW", "W", "NW"});
        sensors = (SensorManager) getSystemService(SENSOR_SERVICE);
        tracker = new HeadTracker(this);
        List<String> perms = new ArrayList<>();
        for (String p : new String[]{Manifest.permission.CAMERA, Manifest.permission.ACCESS_COARSE_LOCATION}) {
            if (checkSelfPermission(p) != PackageManager.PERMISSION_GRANTED) {
                perms.add(p);
            }
        }
        if (!perms.isEmpty()) {
            requestPermissions(perms.toArray(new String[0]), 7);
        }
        loadLocation();
        applyOptions();
        buildUi();
        scene.post(scene::startObserve);
    }

    // --- Interface ---

    private Button button(String text, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextColor(Color.WHITE);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.argb(150, 15, 25, 50));
        bg.setCornerRadius(40);
        bg.setStroke(2, Color.argb(160, 120, 170, 255));
        b.setBackground(bg);
        b.setPadding(30, 10, 30, 10);
        b.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(10, 10, 10, 10);
        b.setLayoutParams(lp);
        return b;
    }

    private TextView text(float sp) {
        TextView t = new TextView(this);
        t.setTextColor(Color.rgb(200, 220, 255));
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setShadowLayer(6, 0, 0, Color.BLACK);
        t.setGravity(Gravity.CENTER);
        return t;
    }

    private void buildUi() {
        FrameLayout root = new FrameLayout(this);
        glView = new GLSurfaceView(this);
        glView.setEGLContextClientVersion(2);
        glView.setRenderer(renderer);
        root.addView(glView);

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_HORIZONTAL);
        viewButton = button("", v -> cycleView());
        bar.addView(viewButton);
        bar.addView(button("🎤 Rechercher", v -> startVoiceSearch()));
        bar.addView(button("🌟 Visite guidée", v -> showTour()));
        bar.addView(button("🚀 Voyage", v -> showDestinations()));
        bar.addView(button("⚙", v -> showOptions()));
        root.addView(bar, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP));

        TextView cross = text(30);
        cross.setText("＋");
        cross.setTextColor(Color.argb(170, 255, 255, 255));
        root.addView(cross, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER));

        label = text(20);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
        lp.bottomMargin = 90;
        root.addView(label, lp);
        hint = text(15);
        root.addView(hint, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));
        setContentView(root);
        updateViewButton();
    }

    private void updateViewButton() {
        viewButton.setText("👁 " + StarScene.VIEW_NAMES[scene.viewMode].replace("VR totale", "Ciel seul"));
    }

    private final Runnable refresh = new Runnable() {
        @Override
        public void run() {
            String t = scene.aimLabel;
            String target = scene.targetName;
            if (target != null && scene.getState() == StarScene.OBSERVE) {
                t = scene.targetCentered ? "🎯 " + target : "› " + target + " · " + Math.round(scene.targetOff) + "°";
            }
            label.setText(t == null ? "" : t);
            ui.postDelayed(this, 80);
        }
    };

    private void showHint(String text) {
        hint.setText(text);
        ui.removeCallbacks(clearHint);
        ui.postDelayed(clearHint, 5000);
    }

    private final Runnable clearHint = () -> hint.setText("");

    // --- Rendu : une seule vue, plein écran, orientée par les capteurs du téléphone ---

    private final GLSurfaceView.Renderer renderer = new GLSurfaceView.Renderer() {
        @Override
        public void onSurfaceCreated(GL10 gl, EGLConfig config) {
            scene.onGlInit();
        }

        @Override
        public void onSurfaceChanged(GL10 gl, int w, int h) {
            GLES20.glViewport(0, 0, w, h);
            aspect = (float) w / Math.max(1, h);
        }

        @Override
        public void onDrawFrame(GL10 gl) {
            tracker.getHeadRotation(head, 0.02f);
            if (scene.getState() == StarScene.TRAVEL || scene.getState() == StarScene.VISIT) {
                // Voyage : l'astre est posé devant la direction du téléphone à l'arrivée
                rotateYaw(head, -visitYaw);
            }
            scene.onFrame(head);
            // Vue = transposée de la rotation tête → monde
            for (int i = 0; i < 3; i++) {
                for (int j = 0; j < 3; j++) {
                    view[j * 4 + i] = head[j * 3 + i];
                }
            }
            view[3] = view[7] = view[11] = view[12] = view[13] = view[14] = 0;
            view[15] = 1;
            float fy = fovY;
            if (scene.getState() == StarScene.OBSERVE && scene.viewMode != StarScene.VIEW_VR && passthrough.isAvailable()) {
                // Réalité augmentée : même champ que la caméra, l'image remplit l'écran
                double hf = passthrough.horizontalFov();
                fy = (float) Math.toDegrees(2 * Math.atan(Math.tan(hf / 2) / aspect));
            }
            Matrix.perspectiveM(proj, 0, fy, aspect, 0.1f, 100f);
            Matrix.multiplyMM(invVp, 0, proj, 0, view, 0);
            Matrix.invertM(invVp, 0, invVp, 0);
            scene.drawEye(0, view, proj);
        }
    };

    private static void rotateYaw(float[] m, float deg) {
        double a = Math.toRadians(deg);
        float c = (float) Math.cos(a), s = (float) Math.sin(a);
        // Rotation du monde autour de la verticale : lignes x et z de la matrice tête → monde
        for (int col = 0; col < 3; col++) {
            float x = m[col], z = m[6 + col];
            m[col] = c * x + s * z;
            m[6 + col] = -s * x + c * z;
        }
    }

    /** Direction (repère monde) sous un point de l'écran. */
    private float[] rayAt(float sx, float sy) {
        float nx = 2 * sx / glView.getWidth() - 1, ny = 1 - 2 * sy / glView.getHeight();
        float[] near = {nx, ny, -1, 1}, far = {nx, ny, 1, 1}, a = new float[4], b = new float[4];
        Matrix.multiplyMV(a, 0, invVp, 0, near, 0);
        Matrix.multiplyMV(b, 0, invVp, 0, far, 0);
        float dx = b[0] / b[3] - a[0] / a[3], dy = b[1] / b[3] - a[1] / a[3], dz = b[2] / b[3] - a[2] / a[3];
        float l = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        return new float[]{dx / l, dy / l, dz / l};
    }

    // --- Toucher : toucher un astre = sa fiche ; pincer = zoom ; glisser en voyage = tourner l'astre ---

    private ScaleGestureDetector scaler;
    private float lastX, lastY, downX, downY;
    private long downTime;

    @Override
    public boolean onTouchEvent(MotionEvent ev) {
        if (scaler == null) {
            scaler = new ScaleGestureDetector(this, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                @Override
                public boolean onScale(ScaleGestureDetector d) {
                    fovY = Math.max(15, Math.min(100, fovY / d.getScaleFactor()));
                    return true;
                }
            });
        }
        scaler.onTouchEvent(ev);
        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                lastX = downX = ev.getX();
                lastY = downY = ev.getY();
                downTime = SystemClock.uptimeMillis();
                break;
            case MotionEvent.ACTION_MOVE:
                if (scene.getState() == StarScene.VISIT && ev.getPointerCount() == 1) {
                    float k = fovY / glView.getHeight();
                    float dx = (ev.getX() - lastX) * k, dy = (ev.getY() - lastY) * k;
                    scene.post(() -> scene.rotateScene(dx * 1.5f, dy * 1.5f));
                }
                lastX = ev.getX();
                lastY = ev.getY();
                break;
            case MotionEvent.ACTION_UP:
                boolean tap = Math.hypot(ev.getX() - downX, ev.getY() - downY) < 30
                        && SystemClock.uptimeMillis() - downTime < 400 && !scaler.isInProgress();
                if (tap) {
                    onTap(ev.getX(), ev.getY());
                }
                break;
            default:
                break;
        }
        return true;
    }

    private void onTap(float x, float y) {
        int s = scene.getState();
        if (s == StarScene.VISIT) {
            showVisitInfo();
            return;
        }
        if (s != StarScene.OBSERVE) {
            return;
        }
        // Le point touché devient la visée le temps d'une image, puis on lit ce qui s'y trouve
        scene.aimOverride = rayAt(x, y);
        ui.postDelayed(() -> {
            showObserveInfo();
            scene.aimOverride = null;
        }, 120);
    }

    // --- Lieu et boussole ---

    private void loadLocation() {
        double lat = Double.longBitsToDouble(prefs.getLong("star_lat", Double.doubleToLongBits(48.85)));
        double lon = Double.longBitsToDouble(prefs.getLong("star_lon", Double.doubleToLongBits(2.35)));
        if (checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
            try {
                LocationManager lm = (LocationManager) getSystemService(LOCATION_SERVICE);
                Location best = null;
                for (String p : lm.getProviders(true)) {
                    Location l = lm.getLastKnownLocation(p);
                    if (l != null && (best == null || l.getTime() > best.getTime())) {
                        best = l;
                    }
                }
                if (best != null) {
                    lat = best.getLatitude();
                    lon = best.getLongitude();
                    prefs.edit().putLong("star_lat", Double.doubleToLongBits(lat))
                            .putLong("star_lon", Double.doubleToLongBits(lon)).apply();
                }
            } catch (SecurityException ignored) {
            }
        }
        scene.latitude = lat;
        scene.longitude = lon;
        scene.declination = new GeomagneticField((float) lat, (float) lon, 0, System.currentTimeMillis()).getDeclination();
    }

    @Override
    public void onSensorChanged(SensorEvent e) {
        SensorManager.getRotationMatrixFromVector(rotMatrix, e.values);
        // Direction de la caméra arrière (-z du téléphone) : azimut depuis le nord magnétique
        float east = -rotMatrix[2], north = -rotMatrix[5];
        if (east * east + north * north > 0.04f) {
            scene.compassAzimuth = (float) Math.toDegrees(Math.atan2(east, north));
            scene.compassTimeMs = SystemClock.uptimeMillis();
        }
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {
    }

    @Override
    protected void onResume() {
        super.onResume();
        tracker.setDisplayRotation(getWindowManager().getDefaultDisplay().getRotation());
        tracker.start();
        Sensor rv = sensors.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR);
        if (rv != null) {
            sensors.registerListener(this, rv, SensorManager.SENSOR_DELAY_GAME);
        }
        loadLocation();
        glView.onResume();
        ui.post(refresh);
    }

    @Override
    protected void onPause() {
        scene.releaseCamera();
        sensors.unregisterListener(this);
        tracker.stop();
        ui.removeCallbacks(refresh);
        glView.onPause();
        super.onPause();
    }

    @Override
    public void onBackPressed() {
        int s = scene.getState();
        if (s == StarScene.VISIT || s == StarScene.TRAVEL || s == StarScene.VISIT_MENU) {
            scene.post(scene::startObserve);
        } else {
            super.onBackPressed();
        }
    }

    // --- Réglages ---

    private int pref(String key, int def) {
        return prefs.getInt(key, def);
    }

    private void applyOptions() {
        scene.viewMode = Math.max(0, Math.min(2, pref("star_view", 1)));
        scene.constellationMode = pref("star_constellations", 1);
        scene.constellationLight = pref("star_const_light", 60) / 100f;
        scene.showGround = pref("star_ground", 1) == 1;
        scene.compassOn = true;
        scene.manualYaw = pref("star_north", 0);
        scene.blackHoleEnhanced = pref("star_black_hole", 1) == 1;
    }

    private void cycleView() {
        prefs.edit().putInt("star_view", (pref("star_view", 1) + 1) % 3).apply();
        applyOptions();
        updateViewButton();
    }

    private void showOptions() {
        String[] items = {
                "Constellations : " + new String[]{"non", "toutes", "seulement la visée"}[scene.constellationMode],
                "Luminosité des lignes : " + Math.round(scene.constellationLight * 100) + " %",
                "Sol (vue ciel seul) : " + (scene.showGround ? "oui" : "non"),
                "Nord : réglage fin " + Math.round(scene.manualYaw) + "° (+2°)",
                "Nord : réglage fin (−2°)",
                "Calibrer : je vise l'étoile Polaire (centre de l'écran)",
                "Calibrer : je vise le nord (approximatif)",
                "Trou noir : " + (scene.blackHoleEnhanced ? "amélioré" : "simple")};
        new AlertDialog.Builder(this).setTitle("Réglages").setItems(items, (d, w) -> {
            switch (w) {
                case 0:
                    prefs.edit().putInt("star_constellations", (pref("star_constellations", 1) + 1) % 3).apply();
                    break;
                case 1:
                    int l = pref("star_const_light", 60) + 20;
                    prefs.edit().putInt("star_const_light", l > 100 ? 20 : l).apply();
                    break;
                case 2:
                    prefs.edit().putInt("star_ground", 1 - pref("star_ground", 1)).apply();
                    break;
                case 3:
                case 4:
                    prefs.edit().putInt("star_north", pref("star_north", 0) + (w == 3 ? 2 : -2)).apply();
                    break;
                case 5:
                case 6:
                    boolean north = w == 6;
                    scene.post(() -> {
                        float yaw = north ? scene.calibrateOnNorth() : scene.calibrateOnPole();
                        ui.post(() -> {
                            prefs.edit().putInt("star_north", Math.round(yaw)).apply();
                            showHint("Nord calibré (réglage fin : " + Math.round(yaw) + "°)");
                        });
                    });
                    break;
                default:
                    prefs.edit().putInt("star_black_hole", 1 - pref("star_black_hole", 1)).apply();
                    break;
            }
            applyOptions();
            if (w < 5) {
                ui.post(this::showOptions);
            }
        }).setNegativeButton("Fermer", null).show();
    }

    // --- Fiches ---

    private void showObserveInfo() {
        if (scene.aimedBody >= 0) {
            showObjectInfo(SkyGuide.K_BODY, scene.aimedBody, null, false);
        } else if (scene.aimedDso >= 0) {
            showObjectInfo(SkyGuide.K_DSO, scene.aimedDso, null, false);
        } else if (scene.aimedStar != null) {
            showObjectInfo(SkyGuide.K_STAR, 0, scene.aimedStar, false);
        } else if (scene.aimedConstellation >= 0) {
            showObjectInfo(SkyGuide.K_CONST, scene.aimedConstellation, null, false);
        }
    }

    private void showObjectInfo(int kind, int index, SkyInfo.Star star, boolean guide) {
        SkyGuide.Sheet sh = SkyGuide.sheet(scene, kind, index, star);
        if (guide) {
            scene.setTarget(sh.title, kind == SkyGuide.K_BODY ? index : -1, kind == SkyGuide.K_BODY ? null : sh.dir);
        }
        List<String> b = new ArrayList<>();
        List<Runnable> a = new ArrayList<>();
        if (!guide) {
            b.add("🎯 Me guider vers " + sh.title);
            a.add(() -> scene.setTarget(sh.title, kind == SkyGuide.K_BODY ? index : -1,
                    kind == SkyGuide.K_BODY ? null : sh.dir));
        }
        if (tourIndex >= 0 && tourIndex + 1 < tour.size()) {
            b.add("▶ Suivant de la visite (" + (tourIndex + 2) + "/" + tour.size() + ")");
            a.add(() -> startTourItem(tourIndex + 1));
        }
        b.add("📖 Page Wikipédia");
        a.add(() -> startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(sh.wiki))));
        if (sh.travel >= 0) {
            b.add("🚀 Voyager vers " + Destinations.ALL[sh.travel].name);
            a.add(() -> travel(sh.travel));
        }
        if (guide || scene.targetName != null) {
            b.add("✕ Arrêter le guidage");
            a.add(() -> {
                scene.clearTarget();
                tourIndex = -1;
            });
        }
        showSheet(sh.title, String.join("\n\n", sh.lines), b, a);
    }

    private void showSheet(String title, String message, List<String> buttons, List<Runnable> actions) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(50, 20, 50, 10);
        TextView msg = new TextView(this);
        msg.setText(message);
        msg.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        box.addView(msg);
        android.widget.ScrollView sv = new android.widget.ScrollView(this);
        sv.addView(box);
        AlertDialog dlg = new AlertDialog.Builder(this).setTitle(title).setView(sv)
                .setNegativeButton("Fermer", null).create();
        for (int i = 0; i < buttons.size(); i++) {
            Runnable r = actions.get(i);
            Button bt = new Button(this);
            bt.setAllCaps(false);
            bt.setText(buttons.get(i));
            bt.setOnClickListener(v -> {
                dlg.dismiss();
                r.run();
            });
            box.addView(bt);
        }
        dlg.show();
    }

    // --- Visite guidée ---

    private void showTour() {
        if (scene.getState() != StarScene.OBSERVE) {
            scene.post(scene::startObserve);
        }
        tour = SkyGuide.tour(scene);
        String[] labels = new String[tour.size()];
        for (int i = 0; i < labels.length; i++) {
            labels[i] = tour.get(i).label;
        }
        AlertDialog.Builder b = new AlertDialog.Builder(this).setTitle("🌟 Visite guidée : à voir maintenant")
                .setNegativeButton("Fermer", null);
        if (labels.length == 0) {
            b.setMessage(SkyGuide.tourSubtitle(scene, tour));
        } else {
            b.setItems(labels, (d, w) -> startTourItem(w));
        }
        b.show();
    }

    private void startTourItem(int i) {
        if (i < 0 || i >= tour.size()) {
            return;
        }
        tourIndex = i;
        SkyGuide.TourItem t = tour.get(i);
        showObjectInfo(t.kind, t.index, null, true);
        showHint("Suivez le repère jusqu'à " + t.name);
    }

    // --- Recherche vocale ---

    private void startVoiceSearch() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 8);
            return;
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            showHint("Reconnaissance vocale indisponible sur ce téléphone");
            return;
        }
        if (recognizer == null) {
            recognizer = SpeechRecognizer.createSpeechRecognizer(this);
            recognizer.setRecognitionListener(new RecognitionListener() {
                @Override
                public void onResults(Bundle results) {
                    voiceResult(results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION));
                }

                @Override
                public void onError(int error) {
                    showHint("Je n'ai pas compris : touchez 🎤 pour réessayer");
                }

                @Override
                public void onReadyForSpeech(Bundle params) {
                    hint.setText("🎤 Dites le nom d'un astre…");
                }

                @Override
                public void onBeginningOfSpeech() {
                }

                @Override
                public void onRmsChanged(float rmsdB) {
                }

                @Override
                public void onBufferReceived(byte[] buffer) {
                }

                @Override
                public void onEndOfSpeech() {
                    hint.setText("🎤 Recherche…");
                }

                @Override
                public void onPartialResults(Bundle partialResults) {
                }

                @Override
                public void onEvent(int eventType, Bundle params) {
                }
            });
        }
        if (scene.getState() != StarScene.OBSERVE) {
            scene.post(scene::startObserve);
        }
        Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "fr-FR");
        i.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5);
        recognizer.startListening(i);
    }

    private void voiceResult(List<String> results) {
        SkyGuide.Hit h = SkyGuide.search(scene, results);
        if (h == null) {
            showHint(results == null || results.isEmpty() ? "Je n'ai pas compris"
                    : "« " + results.get(0) + " » : astre introuvable");
            return;
        }
        tourIndex = -1;
        showObjectInfo(h.kind, h.index, h.star, true);
        showHint("« " + results.get(0) + " » : suivez le repère");
    }

    // --- Voyage ---

    private void showDestinations() {
        String[] names = new String[Destinations.ALL.length];
        for (int i = 0; i < names.length; i++) {
            names[i] = Destinations.ALL[i].name;
        }
        new AlertDialog.Builder(this).setTitle("🚀 Voyage : choisissez une destination")
                .setItems(names, (d, w) -> travel(w)).setNegativeButton("Fermer", null).show();
    }

    private void travel(int dest) {
        // L'astre apparaîtra dans la direction où pointe le téléphone
        float[] h = new float[9];
        tracker.getHeadRotation(h, 0);
        // Lacet qui amène -z sur la direction du téléphone ; la vue tournera de l'opposé
        visitYaw = (float) Math.toDegrees(Math.atan2(h[2], h[8]));
        scene.post(() -> scene.travelTo(dest));
        showHint("Glissez le doigt pour tourner l'astre · Retour : revenir au ciel");
    }

    private void showVisitInfo() {
        Destinations.Dest d = Destinations.ALL[scene.destination];
        List<String> lines = new ArrayList<>();
        lines.add(d.distance.substring(0, 1).toUpperCase() + d.distance.substring(1) + ".");
        java.util.Collections.addAll(lines, d.facts);
        List<String> b = new ArrayList<>();
        List<Runnable> a = new ArrayList<>();
        b.add("🚀 Autre destination");
        a.add(this::showDestinations);
        b.add("🔭 Retour au ciel");
        a.add(() -> scene.post(scene::startObserve));
        showSheet(d.name, String.join("\n\n", lines), b, a);
    }

    @Override
    public void onStateChanged(int state) {
    }

    @Override
    public void onArrival(Destinations.Dest d) {
        ui.post(this::showVisitInfo);
    }
}
