package org.opengvr.bino;

import org.opengvr.core.Turn;
import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.hardware.GeomagneticField;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.location.Location;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.preference.PreferenceManager;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;

import org.opengvr.core.ControllerEvents;
import org.opengvr.core.ControllerState;
import org.opengvr.core.GearVrController;
import org.opengvr.core.HeadsetPad;
import org.opengvr.core.PassthroughLayer;
import org.opengvr.core.VrPermissions;
import org.opengvr.core.VrSettings;
import org.opengvr.core.VrView;
import org.opengvr.core.ui.UiPanel;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * BinoGVR : le paysage annoté dans le casque. Gâchette (ou tape) : fiche du lieu regardé ; gâchette tenue :
 * jumelles ; glisser haut / bas : grossissement ; avant / arrière : caméra ou relief 3D ; Retour : menu.
 */
public class BinoActivity extends Activity implements GearVrController.Listener, ControllerEvents.Handler,
        HeadsetPad.Listener, SensorEventListener, OptionsPanel.Listener, BinoEngine.Listener {
    private static final int ACCENT = Color.rgb(255, 210, 122);
    private static final int O_VIEW = 0, O_BINO = 1, O_KINDS = 2, O_ROWS = 3, O_CRESTS = 4, O_DIST = 5, O_EYE = 6, O_TURN = 7, O_RESET = 8;
    private static final int[] BINO = {2, 4, 6, 8, 12, 16}, ROWS = {2, 4, 8}, KM = {10, 25, 50, 100, 150, 250}, EYES = {2, 5, 10, 20, 50, 100};
    private static final String[] ROW_NAMES = {"Peu", "Normal", "Beaucoup"};
    private static final String[] GROUPS = {"Tous", "Montagne", "Villes, monuments", "Mer et lacs"};
    private static final int[] GROUP_MASKS = {-1,
            1 << Place.PEAK | 1 << Place.PASS | 1 << Place.HUT | 1 << Place.GLACIER | 1 << Place.WATER,
            1 << Place.TOWN | 1 << Place.CASTLE | 1 << Place.CHURCH | 1 << Place.TOWER | 1 << Place.DAM | 1 << Place.WIND,
            1 << Place.COAST | 1 << Place.WATER};

    private final Handler ui = new Handler(Looper.getMainLooper());
    private VrView vrView;
    private BinoScene scene;
    private BinoEngine engine;
    private Locator locator;
    private GearVrController controller;
    private final ControllerEvents events = new ControllerEvents(this);
    private final HeadsetPad headsetPad = new HeadsetPad(this);
    private SharedPreferences prefs;
    private SensorManager sensors;
    private final float[] rotMatrix = new float[9];

    private final MessagePanel menu = new MessagePanel(1400, 1430, 46);
    private final MessagePanel info = new MessagePanel(1400, 1100, 52);
    private final OptionsPanel options = new OptionsPanel(this, "Vue", "Jumelles", "Lieux affichés", "Quantité de noms",
            "Lignes de crête", "Distance des noms", "Hauteur (étage, tour)", "Étalonner sur un tour", "Effacer le recalage");
    private final LabelPanel label = new LabelPanel(1500), hint = new LabelPanel(2100);
    private final List<Runnable> infoActions = new ArrayList<>();
    private final List<Runnable> menuActions = new ArrayList<>();
    /** Recalage : 0 = non, 1 = choisir le lieu à figer, 2 = amener le vrai lieu dessous. */
    private int recal;
    /** Étalonnage sur un tour : 0 = non, 1 = premier amer, 2 = tour en cours (recal = 3 : on tourne). */
    private int spin;
    private volatile float steadyZoom = 1;
    private boolean triggerOnPanel, held;
    private long pressedAt;
    private boolean fixed;
    private String status;

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON | WindowManager.LayoutParams.FLAG_FULLSCREEN);
        VrPermissions.check(this);
        prefs = PreferenceManager.getDefaultSharedPreferences(this);
        VrSettings settings = VrSettings.load(this);
        controller = new GearVrController(this);
        controller.applySettings(settings);
        controller.setListener(this);
        scene = new BinoScene(controller);
        scene.setPassthrough(new PassthroughLayer(this), settings);
        scene.labels.textPx = 44;
        engine = new BinoEngine(this, this);
        locator = new Locator(this, this::onPlace);
        sensors = (SensorManager) getSystemService(SENSOR_SERVICE);
        List<String> perms = new ArrayList<>();
        for (String p : new String[]{Manifest.permission.CAMERA, Manifest.permission.ACCESS_COARSE_LOCATION,
                Manifest.permission.ACCESS_FINE_LOCATION}) {
            if (checkSelfPermission(p) != PackageManager.PERMISSION_GRANTED) {
                perms.add(p);
            }
        }
        if (!perms.isEmpty()) {
            requestPermissions(perms.toArray(new String[0]), 7);
        }
        menu.setPlacement(1.4f, 2.2f, 0.05f);
        info.setPlacement(1.25f, 2.2f, 0.05f);
        info.setClosable(true);
        options.setPlacement(1.5f, 2.1f, 0.05f);
        label.setPlacement(1.5f, 2.0f, -0.42f);
        hint.setPlacement(1.9f, 2.0f, -0.62f);
        for (UiPanel p : new UiPanel[]{menu, info, options}) {
            p.setVisible(false);
            scene.addPanel(p, false);
        }
        label.setVisible(false);
        hint.setVisible(false);
        scene.addPanel(label, true);
        scene.addPanel(hint, true);
        scene.heading.inHeadset();
        CompassMemory.load(prefs, scene.heading);
        scene.heading.setScale(prefs.getFloat("bino_scale", 0));
        scene.alignPitch = prefs.getFloat("bino_pitch", 0);
        applyOptions();

        vrView = new VrView(this, scene, settings);
        setContentView(vrView);
        vrView.setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN);
        onStatus("En attente de la position…");
        if (org.opengvr.core.DebugMode.on(this)) {
            debugExtras(getIntent());
        }
        if (!fixed) {
            showHint("Gâchette : fiche · tenue : jumelles · Retour : menu");
        }
    }

    /** Essais à distance : lat, lon, cap, site, vue, zoom, menu, options, fiche, fige. */
    private void debugExtras(Intent i) {
        if (i.hasExtra("lat")) {
            fixed = true;
            moveTo(i.getFloatExtra("lat", 0), i.getFloatExtra("lon", 0));
        }
        if (i.hasExtra("cap")) {
            scene.compassOn = false;
            scene.alignPitch = 0;
            scene.heading.landmark(SystemClock.uptimeMillis(), 0);
            testLook(i.getFloatExtra("cap", 0), i.getFloatExtra("site", 0));
        }
        if (i.hasExtra("vue")) scene.viewMode = i.getIntExtra("vue", 0);
        if (i.hasExtra("zoom")) setZoom(i.getFloatExtra("zoom", 1));
        if (i.hasExtra("menu")) ui.postDelayed(this::showMenu, i.getIntExtra("menu", 3000));
        if (i.hasExtra("options")) ui.postDelayed(this::openOptions, i.getIntExtra("options", 3000));
        if (i.hasExtra("cherche")) ui.postDelayed(() -> found(i.getStringExtra("cherche")), 9000);
        if (i.hasExtra("fige")) {
            ui.postDelayed(() -> {
                startRecal();
                recalStep(SystemClock.uptimeMillis());
            }, 9000);
        }
    }

    private void testLook(float az, float el) {
        double y = Math.toRadians(az), p = Math.toRadians(el);
        float cy = (float) Math.cos(y), sy = (float) Math.sin(y), cp = (float) Math.cos(p), sp = (float) Math.sin(p);
        scene.testHead = new float[]{cy, -sy * sp, -sy * cp, 0, cp, -sp, sy, cy * sp, cy * cp};
    }

    // --- Position, boussole, calcul ---

    private void onPlace(Location l) {
        if (!fixed) {
            moveTo(l.getLatitude(), l.getLongitude());
        }
    }

    private void moveTo(double lat, double lon) {
        scene.declination = new GeomagneticField((float) lat, (float) lon, 0, System.currentTimeMillis()).getDeclination();
        engine.moveTo(lat, lon);
    }

    @Override
    public void onPanorama(Panorama p) {
        scene.setPanorama(p);
    }

    @Override
    public void onStatus(String text) {
        ui.post(() -> {
            status = text;
            if (text != null) {
                hint.setText(text);
                hint.setVisible(true);
            } else if (recal == 0) {
                hint.setVisible(false);
            }
        });
    }

    @Override
    public void onSensorChanged(SensorEvent e) {
        SensorManager.getRotationMatrixFromVector(rotMatrix, e.values);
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
    public void onRequestPermissionsResult(int code, String[] names, int[] results) {
        scene.releaseCamera();   // rouverte à l'image suivante, avec l'autorisation
        locator.start();
    }

    @Override
    protected void onResume() {
        super.onResume();
        vrView.onResume();
        scene.resumeHeading(scene.testHead == null);
        recal = spin = 0;
        controller.connect();
        Sensor rv = sensors.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR);
        if (rv != null) {
            sensors.registerListener(this, rv, SensorManager.SENSOR_DELAY_GAME);
        }
        locator.start();
        ui.post(refresh);
    }

    @Override
    protected void onPause() {
        scene.pause();
        sensors.unregisterListener(this);
        locator.stop();
        ui.removeCallbacks(refresh);
        controller.disconnect();
        vrView.onPause();
        scene.releaseCamera();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        engine.release();
        if (recognizer != null) {
            recognizer.destroy();
        }
        super.onDestroy();
    }

    private final Runnable refresh = new Runnable() {
        @Override
        public void run() {
            Place a = scene.aimed;
            String t = recal == 2 ? null : Finder.guide(scene);
            if (t == null && recal != 2) {
                double az = scene.aimAz;
                t = a != null ? a.name + " · " + a.details() : Geo.cardinal(az) + " " + Math.round(az) % 360 + "°";
                if (a == null && scene.panorama() != null && Math.abs(scene.aimEl) < 45) {
                    double[] r = scene.panorama().reliefAt(az, scene.aimEl);
                    if (r != null) {
                        t += " · relief à " + Place.km(r[0]);
                    }
                }
                if (scene.zoom > 1.05f) {
                    t += " · ×" + Math.round(scene.zoom);
                }
            }
            if (recal == 3) {
                String s = Turn.progressText(scene.turnProgress(), "lieu") + (scene.turnProgress() < Turn.ENOUGH ? "" : ", puis gâchette");
                if (!s.equals(spinText)) {
                    spinText = s;
                    hint.setText(s);
                }
            }
            label.setVisible(t != null && !panelOpen());
            if (t != null) {
                label.setText(t);
            }
            if (org.opengvr.core.DebugMode.active() && SystemClock.uptimeMillis() / 100 % 50 == 0) {
                android.util.Log.i("Bino", "Fluidité : " + Math.round(vrView.getRenderer().fps) + " images/s");
            }
            ui.postDelayed(this, 100);
        }
    };

    private void showHint(String text) {
        hint.setText(text);
        hint.setVisible(true);
        ui.removeCallbacks(hideHint);
        ui.postDelayed(hideHint, 5000);
    }

    /** Le message passager s'efface ; un message de fond encore valable (réseau, position) revient. */
    private final Runnable hideHint = () -> {
        if (recal == 0) {
            hint.setVisible(status != null);
            if (status != null) {
                hint.setText(status);
            }
        }
    };

    // --- Photo (à relire dans BinoclAR) ---

    private void photoSoon() {
        if (!PhotoStore.supported()) {
            showHint("Les photos demandent Android 10 ou plus récent");
            return;
        }
        if (scene.viewMode != BinoScene.VIEW_AR) {
            toggleView();
        }
        showHint("Photo dans 3 secondes : regardez le paysage");
        ui.postDelayed(() -> {
            boolean ok = scene.takePhoto((jpeg, data) -> new Thread(() -> {
                String t = "Photo impossible, réessayez";
                if (jpeg != null) {
                    try {
                        PhotoStore.save(this, jpeg, data);
                        t = "Photo enregistrée";
                    } catch (java.io.IOException | RuntimeException e) {
                        android.util.Log.w("Bino", "Photo", e);
                        t = "Photo non enregistrée";
                    }
                }
                String r = t;
                ui.post(() -> showHint(r));
            }).start());
            if (!ok) {
                showHint("La caméra n'est pas prête");
            }
        }, 3000);
    }

    // --- Recalage ---

    private void startRecal() {
        hidePanels();
        scene.viewMode = BinoScene.VIEW_AR;
        ui.removeCallbacks(hideHint);
        recal = 1;
        hint.setText("Regardez un lieu affiché, puis gâchette : il se fige");
        hint.setVisible(true);
    }

    private String spinText;

    /** Étalonnage facultatif : le même lieu avant et après un tour complet donne l'erreur du gyroscope. */
    private void startSpin() {
        startRecal();
        spin = 1;
        hint.setText("Regardez un lieu net et lointain, puis gâchette : il se fige");
    }

    private void spinTurning(String before) {
        recal = 3;
        spinText = before;   // le message reste jusqu'aux premiers degrés
        ui.post(() -> hint.setText(before));
    }

    private void recalStep(long pressed) {
        scene.post(() -> {
            if (recal == 3) {
                if (scene.turnProgress() >= Turn.ENOUGH) {
                    scene.freeze(scene.turnPlace());
                    recal = 2;
                    ui.post(() -> hint.setText("Amenez le vrai lieu sous la cible, puis gâchette · Retour : annuler"));
                }
                return;
            }
            if (recal == 2 && spin == 2) {
                int k = scene.validateTurn(pressed);
                String r = Turn.text(k, scene.heading.scale(), "lieu");
                if (k == -1) {
                    ui.post(() -> hint.setText(r));
                } else if (k == Turn.DONE || k == Turn.WRONG_PLACE) {
                    recal = spin = 0;
                    if (k == Turn.DONE) {
                        prefs.edit().putFloat("bino_scale", (float) scene.heading.scale()).putFloat("bino_pitch", scene.alignPitch).apply();
                    }
                    ui.post(() -> showHint(r));
                } else {
                    spinTurning(r);
                }
                return;
            }
            if (recal == 1) {
                Place p = scene.aimed != null ? scene.aimed : scene.nearestLabel();
                if (p == null) {
                    ui.post(() -> hint.setText("Aucun lieu près du centre : visez un nom, puis gâchette"));
                    return;
                }
                scene.freeze(p);
                recal = 2;
                ui.post(() -> hint.setText("Amenez le vrai lieu sous la cible, puis gâchette · Retour : annuler"));
            } else if (recal == 2) {
                float[] c = scene.validate(pressed);
                if (c == null) {
                    ui.post(() -> hint.setText("Hauteur trop différente : est-ce le bon lieu ? · Retour : annuler"));
                    return;
                }
                recal = 0;
                prefs.edit().putFloat("bino_pitch", scene.alignPitch).apply();
                CompassMemory.save(prefs, scene.heading);
                if (spin == 1) {
                    spin = 2;
                    scene.beginTurn();
                    spinTurning("Lieu enregistré. Faites un tour complet sur vous-même");
                    return;
                }
                ui.post(() -> showHint(Finder.corrected(c, scene.heading)));
            }
        });
    }

    private void cancelRecal() {
        showHint(spin > 0 ? "Étalonnage annulé" : "Recalage annulé");
        recal = spin = 0;
        scene.post(scene::cancelFreeze);
    }

    // --- Réglages ---

    private int pref(String key, int def) {
        return prefs.getInt(key, def);
    }

    private void applyOptions() {
        int g = pref("bino_group", 0), r = pref("bino_rows", 1), d = pref("bino_dist", 5), e = pref("bino_eye", 0);
        scene.viewMode = pref("bino_view", 0);
        scene.kinds = GROUP_MASKS[g];
        scene.rows = ROWS[r];
        scene.showCrests = pref("bino_crests", 1) == 1;
        scene.maxDist = KM[d] * 1000.0;
        engine.setEyeHeight(e == 0 ? 1.7f : EYES[e]);
        scene.refreshLabels();
        options.setValue(O_VIEW, scene.viewMode == 0 ? "Caméra" : "Relief 3D", -1);
        options.setValue(O_BINO, "×" + BINO[pref("bino_power", 2)], -1);
        options.setValue(O_KINDS, GROUPS[g], -1);
        options.setValue(O_ROWS, ROW_NAMES[r], -1);
        options.setValue(O_CRESTS, scene.showCrests ? "Oui" : "Non", -1);
        options.setValue(O_DIST, KM[d] + " km", -1);
        options.setValue(O_EYE, EYES[e] + " m", -1);
        options.setValue(O_TURN, Turn.value(scene.heading.scale()), -1);
        options.setValue(O_RESET, String.format(Locale.FRANCE, "cap ±%.1f°", Math.min(99, scene.heading.sigma())), -1);
    }

    private void cycle(String key, int def, int count, int dir) {
        prefs.edit().putInt(key, Math.floorMod(pref(key, def) + dir, count)).apply();
    }

    @Override
    public void onOption(int row, int dir) {
        switch (row) {
            case O_VIEW: cycle("bino_view", 0, 2, dir); break;
            case O_BINO: cycle("bino_power", 2, BINO.length, dir); break;
            case O_KINDS: cycle("bino_group", 0, GROUPS.length, dir); break;
            case O_ROWS: cycle("bino_rows", 1, ROWS.length, dir); break;
            case O_CRESTS: cycle("bino_crests", 1, 2, dir); break;
            case O_DIST: cycle("bino_dist", 5, KM.length, dir); break;
            case O_EYE: cycle("bino_eye", 0, EYES.length, dir); break;
            case O_TURN: startSpin(); return;
            default:
                scene.manualYaw = scene.alignPitch = 0;
                scene.heading.reset();
                CompassMemory.clear(prefs);
                prefs.edit().remove("bino_pitch").apply();
                break;
        }
        applyOptions();
    }

    @Override
    public void onOptionsClose() {
        options.setVisible(false);
    }

    private void openOptions() {
        hidePanels();
        applyOptions();
        options.setVisible(true);
        recenter();
    }

    // --- Panneaux ---

    private boolean panelOpen() {
        return menu.isVisible() || info.isVisible() || options.isVisible();
    }

    private void hidePanels() {
        menu.setVisible(false);
        info.setVisible(false);
        options.setVisible(false);
    }

    /** Remet les panneaux devant le regard sans toucher au cap : seule la direction des panneaux change. */
    private void recenter() {
        scene.post(scene::facePanels);
    }

    private void showMenu() {
        hidePanels();
        setZoom(1);
        menuActions.clear();
        List<String> b = new ArrayList<>();
        add(b, menuActions, "▶ Reprendre", () -> { });
        add(b, menuActions, "⌖ Recalage sur un lieu", this::startRecal);
        add(b, menuActions, "🎤 Chercher un lieu (voix)", this::startVoice);
        add(b, menuActions, scene.viewMode == 0 ? "⛰ Voir le relief en 3D" : "👁 Voir la caméra", this::toggleView);
        add(b, menuActions, "📷 Photo avec le nom des lieux (dans 3 s)", this::photoSoon);
        if (scene.target != null) {
            add(b, menuActions, "✖ Arrêter le guidage", () -> guideTo(null));
        } else {
            add(b, menuActions, "⚡ Recharger le paysage", engine::retry);
        }
        add(b, menuActions, "⚙ Réglages", this::openOptions);
        add(b, menuActions, "✖ Quitter", this::finish);
        menu.show("⛰ BinoGVR", ACCENT, new String[]{"Glisser haut / bas : grossir · avant / arrière : caméra ou relief.",
                "OpenStreetMap (ODbL) · IGN · Mapzen — v" + BuildConfig.VERSION_NAME}, b.toArray(new String[0]));
        recenter();
    }

    private static void add(List<String> names, List<Runnable> actions, String name, Runnable r) {
        names.add(name);
        actions.add(r);
    }

    private void showPlace(Place p) {
        hidePanels();
        infoActions.clear();
        List<String> b = new ArrayList<>();
        if (scene.target == p) {
            add(b, infoActions, "✖ Arrêter le guidage", () -> guideTo(null));
        } else {
            add(b, infoActions, "🎯 Me guider vers ce lieu", () -> guideTo(p));
        }
        info.show(p.name, ACCENT, Finder.lines(p).toArray(new String[0]), b.toArray(new String[0]));
        recenter();
    }

    private void guideTo(Place p) {
        scene.target = p;
        scene.refreshLabels();
    }

    private void toggleView() {
        cycle("bino_view", 0, 2, 1);
        applyOptions();
        showHint(scene.viewMode == 0 ? "Caméra" : "Relief 3D");
    }

    private void setZoom(float z) {
        steadyZoom = z;
        scene.zoom = z;
    }

    private void stepZoom(int dir) {
        float[] steps = {1, 2, 4, 6, 8, 12, 16};
        int k = 0;
        while (k < steps.length - 1 && steps[k + 1] <= steadyZoom + 0.01f) {
            k++;
        }
        setZoom(steps[Math.max(0, Math.min(steps.length - 1, k + dir))]);
    }

    // --- Recherche vocale ---

    private SpeechRecognizer recognizer;

    private void startVoice() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            showHint("Autorisez le micro hors du casque, puis recommencez");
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
                public void onResults(Bundle r) {
                    List<String> l = r.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                    for (String s : l == null ? new ArrayList<String>() : l) {
                        if (!Finder.search(scene.panorama(), s, 1).isEmpty()) {
                            found(s);
                            return;
                        }
                    }
                    showHint(l == null || l.isEmpty() ? "Je n'ai pas compris" : "« " + l.get(0) + " » : introuvable par ici");
                }

                @Override
                public void onError(int error) {
                    showHint("Je n'ai pas compris");
                }

                @Override
                public void onReadyForSpeech(Bundle p) {
                    showHint("🎤 Dites le nom d'un lieu…");
                }

                @Override
                public void onBeginningOfSpeech() {
                }

                @Override
                public void onRmsChanged(float v) {
                }

                @Override
                public void onBufferReceived(byte[] b) {
                }

                @Override
                public void onEndOfSpeech() {
                }

                @Override
                public void onPartialResults(Bundle b) {
                }

                @Override
                public void onEvent(int t, Bundle b) {
                }
            });
        }
        Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "fr-FR");
        i.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5);
        recognizer.startListening(i);
    }

    private void found(String name) {
        List<Place> l = Finder.search(scene.panorama(), name, 1);
        if (l.isEmpty()) {
            showHint("« " + name + " » : introuvable par ici");
            return;
        }
        guideTo(l.get(0));
        showHint(l.get(0).name + " : suivez les indications" + (l.get(0).visible ? "" : " (caché par le relief)"));
    }

    // --- Gâchette ---

    private final Runnable holdBino = () -> {
        held = true;
        scene.zoom = BINO[pref("bino_power", 2)];
    };

    private void pressDown(boolean canHold) {
        pressedAt = SystemClock.uptimeMillis();
        held = false;
        triggerOnPanel = panelOpen();
        if (!triggerOnPanel && canHold && recal == 0) {
            ui.postDelayed(holdBino, 350);
        }
    }

    private void pressUp() {
        ui.removeCallbacks(holdBino);
        if (held) {
            held = false;
            scene.zoom = steadyZoom;
            return;
        }
        if (recal > 0) {
            recalStep(pressedAt);
            return;
        }
        if (!triggerOnPanel) {
            Place p = scene.aimed;
            if (p != null) {
                showPlace(p);
            }
            return;
        }
        UiPanel p = scene.getPointerPanel();
        int b = scene.getPointerButton();
        if (p == null) {
            hidePanels();   // gâchette à côté du panneau : on revient au paysage
        } else if (b != UiPanel.NONE) {
            if (p == options) {
                options.press(b);
            } else {
                List<Runnable> actions = p == menu ? menuActions : infoActions;
                hidePanels();
                if (b < actions.size()) {
                    actions.get(b).run();
                }
            }
        }
    }

    private void back(boolean longPress) {
        if (longPress) {
            finish();
        } else if (recal > 0) {
            cancelRecal();
        } else if (panelOpen()) {
            hidePanels();
        } else {
            showMenu();
        }
    }

    /** Glissement : 1 haut, -1 bas (grossissement) ; 0 avant ou arrière (caméra / relief). */
    private void swipe(int what) {
        if (panelOpen()) {
            return;
        }
        if (what != 0) {
            stepZoom(what);
        } else if (recal == 0) {
            toggleView();
        }
    }

    // --- Manette ---

    @Override
    public void onControllerState(ControllerState state) {
        events.feed(state);
    }

    @Override
    public void onControllerStatus(GearVrController.Status s, String message) {
    }

    @Override
    public void onButtonDown(int button) {
        if (button == GearVrController.BTN_TRIGGER || button == GearVrController.BTN_TOUCHPAD) {
            ui.post(() -> pressDown(true));
        }
    }

    @Override
    public void onButtonUp(int button, boolean longPress) {
        ui.post(() -> {
            if (button == GearVrController.BTN_TRIGGER || button == GearVrController.BTN_TOUCHPAD) {
                pressUp();
            } else if (button == GearVrController.BTN_BACK && !longPress) {
                back(false);
            } else if (button == GearVrController.BTN_HOME) {
                controller.recenter();
                recenter();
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
    public void onSwipe(int d) {
        ui.post(() -> swipe(d == ControllerEvents.SWIPE_UP ? 1 : d == ControllerEvents.SWIPE_LEFT
                || d == ControllerEvents.SWIPE_RIGHT ? 0 : -1));
    }

    // --- Casque ---

    @Override
    public void onHeadsetTap() {
        ui.post(() -> {
            pressDown(false);
            pressUp();
        });
    }

    @Override
    public void onHeadsetSwipe(int d) {
        ui.post(() -> swipe(d == HeadsetPad.SWIPE_UP ? 1 : d == HeadsetPad.SWIPE_FORWARD || d == HeadsetPad.SWIPE_BACKWARD ? 0 : -1));
    }

    @Override
    public void onHeadsetLongTouch() {
        ui.post(this::recenter);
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
            onHeadsetTap();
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
            return super.dispatchKeyEvent(e);
        }
        if (e.getAction() == KeyEvent.ACTION_UP && code == KeyEvent.KEYCODE_BACK) {
            back(e.getEventTime() - e.getDownTime() > 700);
        }
        return true;
    }
}
