package org.opengvr.bino;

import org.opengvr.core.Heading;
import org.opengvr.core.SteadyTracker;
import org.opengvr.core.Turn;
import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.hardware.GeomagneticField;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.location.Address;
import android.location.Geocoder;
import android.location.Location;
import android.net.Uri;
import android.opengl.GLES20;
import android.opengl.GLSurfaceView;
import android.opengl.Matrix;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.preference.PreferenceManager;
import android.speech.RecognizerIntent;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.DisplayMetrics;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

import org.opengvr.core.CameraLenses;
import org.opengvr.core.HeadTracker;
import org.opengvr.core.PassthroughLayer;
import org.opengvr.core.VrSettings;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.opengles.GL10;

/**
 * BinoclAR : on pointe le téléphone vers l'horizon, les sommets, villages, lacs, phares… sont nommés sur
 * l'image. Pincer pour grossir, toucher un nom pour sa fiche, « Recalage » pour caler le décor virtuel sur
 * le réel.
 */
public class BinoArActivity extends Activity implements SensorEventListener, BinoEngine.Listener {
    private static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT, FULL = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final int BLUE = Color.rgb(150, 195, 255), PALE = Color.rgb(225, 230, 240);
    private static final float MAX_ZOOM = 30;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private SharedPreferences prefs;
    private BinoScene scene;
    private BinoEngine engine;
    private Locator locator;
    /** Suivi d'après le gyroscope brut ; ou celui d'Android si le téléphone n'a pas les capteurs (l'un des deux est nul). */
    private SteadyTracker steady;
    private HeadTracker tracker;
    private SensorLog sensorLog;
    private PassthroughLayer passthrough;
    private SensorManager sensors;
    private final float[] rotMatrix = new float[9];
    private volatile float zoom = 1, aspect = 2;
    private volatile int viewHeight = 1000;
    private float minZoom = 1;
    /** Lieu d'observation choisi à la main (nom), ou null : position du téléphone. */
    private String elsewhere;
    private boolean located, warned;
    private Location fix;
    /** Essais : direction imposée au téléphone {cap, hauteur}. */
    private volatile float[] testAim;

    // Interface
    private FrameLayout root;
    private GLSurfaceView glView;
    private TextView cross, label, detail, status;
    private View toolbar;
    private Button viewButton;
    private FollowButton follow;
    private View shutter;
    private RangeBar range;
    private LinearLayout sheet, sheetButtons, settingsRows;
    private TextView sheetTitle, sheetText, settingsTitle;
    private FrameLayout settingsPanel;
    private boolean barFrozen;

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON | WindowManager.LayoutParams.FLAG_FULLSCREEN);
        prefs = PreferenceManager.getDefaultSharedPreferences(this);
        for (CameraLenses.Lens l : CameraLenses.available(this)) {
            minZoom = Math.min(minZoom, l.ratio);
        }
        scene = new BinoScene(null);
        passthrough = new PassthroughLayer(this);
        scene.setPassthrough(passthrough, VrSettings.load(this));
        scene.labels.textPx = sp(14);
        scene.lineWidth = dp(1.3f);
        engine = new BinoEngine(this, this);
        locator = new Locator(this, this::onPlace);
        sensors = (SensorManager) getSystemService(SENSOR_SERVICE);
        if (SteadyTracker.supported(this) && !getIntent().hasExtra("suivi_android")) {
            steady = new SteadyTracker(this, new SteadyTracker.Listener() {
                @Override
                public void onNorth(double az, float strength) {
                    scene.north(az, strength);
                }

                @Override
                public void onSecond(double rate, double agitation) {
                    // Main presque immobile pendant une seconde : ce qui tourne encore est la dérive
                    if (agitation < 0.6 && !manual) {
                        scene.heading.still(SystemClock.uptimeMillis(), rate);
                    }
                    SensorLog l = sensorLog;
                    if (l != null) {
                        l.note("cap %.2f suivi %.2f derive %.3f sigma %.2f", scene.aimAz, scene.heading.angle(SystemClock.uptimeMillis()),
                                scene.heading.drift(), scene.heading.sigma());
                    }
                }
            });
            scene.heading.driftNoise = 0.001;
            if (org.opengvr.core.DebugMode.on(this)) {
                startSensorLog();
            }
        } else {
            tracker = new HeadTracker(this);
        }
        buildUi();
        CompassMemory.load(prefs, scene.heading);
        scene.heading.setScale(prefs.getFloat("bino_scale", 0));
        applyOptions();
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
        if (org.opengvr.core.DebugMode.on(this)) {
            Net.outage = getIntent().hasExtra("panne");
            debugExtras(getIntent());
        }
        if (!located) {
            onStatus("En attente de la position…");
        }
    }

    /** Essais à distance : lat, lon, cap, site, vue, zoom, cherche, filtre (numéro), fige (ms), reglages. */
    private void debugExtras(Intent i) {
        if (i.hasExtra("lat")) {
            observeFrom(i.getFloatExtra("lat", 0), i.getFloatExtra("lon", 0), "Essai", false);
        }
        if (i.hasExtra("cap")) {
            testAim = new float[]{i.getFloatExtra("cap", 0), i.getFloatExtra("site", 0)};
            scene.compassOn = false;
            scene.alignPitch = 0;
            scene.heading.landmark(SystemClock.uptimeMillis(), 0);
        }
        if (i.hasExtra("de")) {
            range.set(i.getFloatExtra("de", 0), i.getFloatExtra("a", 1));
            applyOptions();
        }
        if (i.hasExtra("vue")) scene.viewMode = i.getIntExtra("vue", 0);
        zoom = i.getFloatExtra("zoom", 1);
        updateViewButton();
        if (i.hasExtra("cherche")) {
            ui.postDelayed(() -> {
                List<Place> l = Finder.search(scene.panorama(), i.getStringExtra("cherche"), 5);
                Log.i("Bino", "Recherche : " + l.size() + " résultats");
                for (Place x : l) {
                    Log.i("Bino", "  " + x.name + " cap " + x.az + " hauteur " + x.el + " alt " + x.alt + " à " + x.dist + " visible " + x.visible
                            + " score " + x.score + " crête " + scene.panorama().skylineDeg(x.az));
                }
                if (!l.isEmpty()) {
                    guideTo(l.get(0));
                    showPlace(l.get(0));
                }
            }, i.getIntExtra("attente", 9000));
        }
        if (i.hasExtra("fige")) {
            int t = i.getIntExtra("fige", 9000);
            ui.postDelayed(() -> startRecal(null), t);
            // Le téléphone tourne de 3° et monte de 0,5° pour mettre l'amer réel sous le repère
            ui.postDelayed(() -> testAim = new float[]{testAim[0] + 3, testAim[1] + 0.5f}, t + 1500);
            if (i.hasExtra("valide")) ui.postDelayed(() -> validateRecal(SystemClock.uptimeMillis()), t + 4000);
        }
        if (i.hasExtra("etalonne")) ui.postDelayed(() -> startCalibration(SPIN_START), 9000);
        if (i.hasExtra("etalonnage")) ui.postDelayed(this::startCalibration, 9000);
        if (i.hasExtra("photo")) ui.postDelayed(this::takePhoto, 10000);
        if (i.hasExtra("filtre")) setKinds(Place.FILTERS[i.getIntExtra("filtre", 0)]);
        if (i.hasExtra("reglages")) ui.postDelayed(this::showOptions, 2000);
    }

    // --- Position ---

    private void onPlace(Location l) {
        if (elsewhere != null) {
            return;
        }
        located = true;
        fix = l;
        moveTo(l.getLatitude(), l.getLongitude());
        if (l.getAccuracy() > 300 && !warned) {
            warned = true;
            ui.postDelayed(() -> {
                if (fix != null && fix.getAccuracy() > 300) {
                    showHint(checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
                            ? "Position encore approximative : les noms se placeront mieux dans un instant"
                            : "Position approximative seulement : autorisez la position précise, sinon tout est décalé");
                }
            }, 6000);
        }
    }

    private void moveTo(double lat, double lon) {
        GeomagneticField f = new GeomagneticField((float) lat, (float) lon, 0, System.currentTimeMillis());
        scene.declination = f.getDeclination();
        scene.fieldStrength = f.getFieldStrength() / 1000;
        engine.moveTo(lat, lon);
    }

    /** Regarder le paysage comme si l'on était ailleurs (relief en 3D). */
    private void observeFrom(double lat, double lon, String name, boolean relief) {
        elsewhere = name;
        located = true;
        moveTo(lat, lon);
        if (relief) {
            scene.viewMode = BinoScene.VIEW_RELIEF;
            updateViewButton();
        }
    }

    private void backHere() {
        elsewhere = null;
        located = false;
        scene.viewMode = pref("bino_view", 0);
        updateViewButton();
        onStatus("En attente de la position…");
        locator.stop();
        locator = new Locator(this, this::onPlace);
        locator.start();
    }

    @Override
    public void onPanorama(Panorama p) {
        scene.setPanorama(p);
    }

    @Override
    public void onStatus(String text) {
        ui.post(() -> {
            ui.removeCallbacks(clearStatus);
            status.setText(text == null ? "" : text);
            status.setVisibility(text == null ? View.GONE : View.VISIBLE);
        });
    }

    private final Runnable clearStatus = () -> status.setVisibility(View.GONE);

    private void showHint(String text) {
        onStatus(text);
        ui.post(() -> ui.postDelayed(clearStatus, 5000));
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] names, int[] results) {
        if (code == 7) {
            scene.releaseCamera();   // rouverte à l'image suivante, avec l'autorisation
            locator.start();
            if (!locator.allowed()) {
                onStatus("Position refusée : choisissez un lieu dans les réglages");
            }
        }
    }

    // --- Capteurs et cycle de vie ---

    @Override
    public void onSensorChanged(SensorEvent e) {
        SensorManager.getRotationMatrixFromVector(rotMatrix, e.values);
        float east = -rotMatrix[2], north = -rotMatrix[5];   // direction de la caméra arrière
        if (east * east + north * north > 0.04f) {
            scene.compassAzimuth = (float) Math.toDegrees(Math.atan2(east, north));
            scene.compassTimeMs = SystemClock.uptimeMillis();
        }
    }

    @Override
    public void onAccuracyChanged(Sensor s, int accuracy) {
        if (s.getType() == Sensor.TYPE_MAGNETIC_FIELD && accuracy <= SensorManager.SENSOR_STATUS_ACCURACY_LOW && scene.heading.landmarks() == 0
                && located && testAim == null) {
            showHint("Boussole imprécise : dessinez un 8 avec le téléphone, ou faites un recalage");
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        applyRotation();
        ui.removeCallbacks(stopTracking);
        boolean restarted = !tracking && testAim == null;
        if (steady != null) {
            steady.start();
        } else {
            tracker.start();
        }
        tracking = true;
        scene.resumeHeading(restarted);
        for (int t : new int[]{Sensor.TYPE_ROTATION_VECTOR, Sensor.TYPE_MAGNETIC_FIELD}) {
            Sensor s = sensors.getDefaultSensor(t);
            if (s != null && t == Sensor.TYPE_ROTATION_VECTOR) {
                if (steady == null) {
                    sensors.registerListener(this, s, SensorManager.SENSOR_DELAY_GAME);
                }
            } else if (s != null) {
                sensors.registerListener(accuracyOnly, s, SensorManager.SENSOR_DELAY_NORMAL);
            }
        }
        locator.start();
        glView.onResume();
        ui.post(refresh);
    }

    /** Magnétomètre : seulement pour savoir si la boussole est fiable. */
    private final SensorEventListener accuracyOnly = new SensorEventListener() {
        @Override
        public void onSensorChanged(SensorEvent e) {
        }

        @Override
        public void onAccuracyChanged(Sensor s, int a) {
            BinoArActivity.this.onAccuracyChanged(s, a);
        }
    };

    @Override
    protected void onPause() {
        scene.pause();
        sensors.unregisterListener(this);
        sensors.unregisterListener(accuracyOnly);
        // Passage par la galerie ou une autre appli : le suivi continue un moment, le recalage n'est pas perdu
        ui.postDelayed(stopTracking, 180000);
        CompassMemory.save(prefs, scene.heading);
        locator.stop();
        ui.removeCallbacks(refresh);
        glView.onPause();
        scene.releaseCamera();   // le dessin est arrêté : plus rien ne la rouvrira
        super.onPause();
    }

    /** Mode debug : enregistre les capteurs, pour régler le calcul du cap sur de vraies mesures. */
    private void startSensorLog() {
        if (steady != null && sensorLog == null) {
            sensorLog = new SensorLog(org.opengvr.core.DebugMode.newLog(this, "capteurs", ".gz", 5));
            steady.log = sensorLog;
        }
    }

    private void stopSensorLog() {
        SensorLog l = sensorLog;
        sensorLog = null;
        if (l != null) {
            steady.log = null;
            l.close();
        }
    }

    private boolean tracking;
    private final Runnable stopTracking = () -> {
        if (steady != null) {
            steady.stop();
        } else {
            tracker.stop();
        }
        tracking = false;
    };

    @Override
    protected void onDestroy() {
        ui.removeCallbacks(stopTracking);
        stopTracking.run();
        stopSensorLog();
        engine.release();
        super.onDestroy();
    }

    private void applyRotation() {
        int rot = getWindowManager().getDefaultDisplay().getRotation();
        if (steady != null) {
            steady.setDisplayRotation(rot);
        } else {
            tracker.setDisplayRotation(rot);
        }
        passthrough.setDisplayRotation(rot);
        // L'écart entre la caméra et les capteurs dépend du sens de tenue : une hauteur par orientation
        if (testAim == null) {
            scene.alignPitch = prefs.getFloat(pitchKey(), 0);
        }
    }

    private String pitchKey() {
        return portrait() ? "bino_pitch_p" : "bino_pitch_l";
    }

    @Override
    public void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);
        scene.post(scene::cancelFreeze);
        scene.heading.turned();
        applyRotation();
        layoutForOrientation();
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        if (scene.isFrozen()) {
            cancelRecal();
        } else if (step > 0) {
            stopCalibration();
        } else if (settingsPanel.getVisibility() == View.VISIBLE) {
            settingsPanel.setVisibility(View.GONE);
        } else if (sheet.getVisibility() == View.VISIBLE) {
            sheet.setVisibility(View.GONE);
        } else {
            super.onBackPressed();
        }
    }

    // --- Photo ---

    private void takePhoto() {
        if (!PhotoStore.supported()) {
            showHint("Les photos demandent Android 10 ou plus récent");
            return;
        }
        if (elsewhere != null && testAim == null) {
            showHint("Revenez à votre position (réglages) : ce paysage n'est pas celui de la caméra");
            return;
        }
        boolean ok = scene.takePhoto((jpeg, data) -> new Thread(() -> {
            if (jpeg == null) {
                showHint("Photo impossible, réessayez");
                return;
            }
            try {
                Uri u = PhotoStore.save(this, jpeg, data);
                Log.i("Bino", "Photo " + u + " : " + data.places.size() + " lieux, " + data.crests.length / 5 + " segments");
                showHint("Photo enregistrée" + (data.places.isEmpty() ? " (aucun lieu connu ici)" : " avec le nom des lieux"));
            } catch (java.io.IOException | RuntimeException e) {
                Log.w("Bino", "Photo", e);
                showHint("Photo non enregistrée : " + e.getMessage());
            }
        }).start());
        if (ok) {
            // Éclair bref : la photo est partie
            glView.setAlpha(0.3f);
            ui.postDelayed(() -> glView.setAlpha(1), 90);
            root.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
        } else {
            showHint("La caméra n'est pas prête");
        }
    }

    @Override
    public boolean onKeyDown(int code, android.view.KeyEvent e) {
        // Calage : les deux touches de volume figent puis valident, sans toucher l'écran
        boolean volume = code == android.view.KeyEvent.KEYCODE_VOLUME_DOWN || code == android.view.KeyEvent.KEYCODE_VOLUME_UP;
        if (volume && (scene.isFrozen() || step > 0)) {
            if (e.getRepeatCount() == 0) {
                if (scene.isFrozen()) {
                    validateRecal(e.getEventTime());
                } else {
                    startRecal(null);
                }
            }
            return true;
        }
        // Volume bas : déclencheur, comme dans l'appareil photo
        if (code == android.view.KeyEvent.KEYCODE_VOLUME_DOWN && scene.viewMode == BinoScene.VIEW_AR && !scene.isFrozen()) {
            if (e.getRepeatCount() == 0) {
                takePhoto();
            }
            return true;
        }
        return super.onKeyDown(code, e);
    }

    // --- Recalage ---

    /** Étape 1 : l'amer virtuel (le lieu visé) est figé à l'écran. */
    private void startRecal(Place wanted) {
        if (manual) {
            stopManual();
            showHint("Suivi du téléphone rétabli : visez un lieu puis recommencez");
            return;
        }
        if (scene.viewMode != BinoScene.VIEW_AR) {
            scene.viewMode = BinoScene.VIEW_AR;   // il faut voir le vrai paysage
            updateViewButton();
        }
        sheet.setVisibility(View.GONE);
        settingsPanel.setVisibility(View.GONE);
        if (step == SPIN_TURN && scene.turnProgress() < Turn.ENOUGH) {
            return;   // les touches de volume ne figent rien avant la fin du tour
        }
        scene.post(() -> {
            if (step == SPIN_TURN) {
                scene.freeze(scene.turnPlace());
                ui.post(this::layoutForOrientation);
                return;
            }
            Place p = wanted != null ? wanted : scene.landmark();
            if (p == null) {
                showHint("Visez d'abord un lieu affiché (un sommet bien net, par exemple)");
                return;
            }
            frozenAz = p.az;
            scene.freeze(p);
            ui.post(this::layoutForOrientation);
        });
    }

    /** Étape 2 : l'amer réel est sous le repère, la correction est calculée. */
    private void validateRecal(long pressed) {
        scene.post(() -> {
            if (step == SPIN_TURN) {
                int k = scene.validateTurn(pressed);
                String r = Turn.text(k, scene.heading.scale(), "lieu");
                Log.i("Bino", String.format(Locale.ROOT, "Tour : %s, échelle %.3f %%", r, scene.heading.scale() * 100));
                if (k == Turn.DONE && testAim == null) {
                    prefs.edit().putFloat("bino_scale", (float) scene.heading.scale()).putFloat(pitchKey(), scene.alignPitch).apply();
                }
                if (k == Turn.DONE || k == Turn.WRONG_PLACE) {
                    step = 0;
                }
                showHint(r);
                ui.post(this::layoutForOrientation);
                return;
            }
            float[] c = scene.validate(pressed);
            if (c == null) {
                showHint("Hauteur trop différente : est-ce bien le même lieu ?");
                return;
            }
            Log.i("Bino", String.format(Locale.ROOT, "Recalage : cap %+.3f hauteur %+.3f, attendu ±%.2f, dérive %.2f°/min", c[0], c[1], c[2],
                    scene.heading.drift()));
            if (sensorLog != null) {
                sensorLog.note("amer %.2f ecart %.3f hauteur %.3f", frozenAz, c[0], c[1]);
            }
            if (testAim == null) {
                prefs.edit().putFloat(pitchKey(), scene.alignPitch).apply();
                CompassMemory.save(prefs, scene.heading);
            }
            if (step == SPIN_START) {
                scene.beginTurn();
                step = SPIN_TURN;
                showHint("Lieu enregistré. Faites un tour complet sur vous-même");
            } else if (step > 0) {
                ui.post(() -> nextLandmark(c));
            } else {
                showHint(Finder.corrected(c, scene.heading));
            }
            ui.post(this::layoutForOrientation);
        });
    }

    // --- Étalonnage avancé : trois amers, pour connaître aussi la dérive du gyroscope et l'erreur de la boussole ---

    /** Amer attendu (1 à 3), ou 0 hors étalonnage ; caps des amers déjà pris. */
    private int step;
    /** Étalonnage sur un tour (voir Turn) : valeurs de step à part. */
    private static final int SPIN_START = 11, SPIN_TURN = 12;
    private final List<Double> taken = new ArrayList<>();
    private double frozenAz;

    private void startCalibration() {
        startCalibration(1);
    }

    private void startCalibration(int first) {
        if (elsewhere != null && testAim == null) {
            settingsPanel.setVisibility(View.GONE);
            showHint("Revenez d'abord à votre position");
            return;
        }
        if (manual) {
            stopManual();
        }
        settingsPanel.setVisibility(View.GONE);
        sheet.setVisibility(View.GONE);
        scene.viewMode = BinoScene.VIEW_AR;
        updateViewButton();
        guideTo(null);
        taken.clear();
        step = first;
        layoutForOrientation();
    }

    private void stopCalibration() {
        step = 0;
        layoutForOrientation();
    }

    /** Écart avec le plus proche des amers déjà pris (degrés). */
    private double gap(double az) {
        double g = 180;
        for (double t : taken) {
            g = Math.min(g, Math.abs(Geo.wrap(az - t)));
        }
        return g;
    }

    private void nextLandmark(float[] c) {
        if (step == 0) {
            return;
        }
        boolean odd = !taken.isEmpty() && Math.abs(c[0]) > 4 * c[2] + 2;
        taken.add(frozenAz);
        step++;
        if (step <= 3) {
            showHint(odd ? "Écart inhabituel : était-ce bien le bon lieu ? En cas de doute, arrêtez et recommencez"
                    : "Amer " + (step - 1) + " enregistré");
            layoutForOrientation();
            return;
        }
        step = 0;
        layoutForOrientation();
        Heading h = scene.heading;
        new AlertDialog.Builder(this).setTitle("Étalonnage terminé").setMessage(String.format(Locale.FRANCE,
                "Dérive du gyroscope : %.1f° par minute, maintenant compensée.\n\nErreur de la boussole : jusqu'à %.0f°, corrigée selon la direction.\n\n"
                        + "Cap précis à environ %.1f°. Cette valeur s'affiche en bas de l'écran ; si elle dépasse 1 ou 2°, un simple recalage suffit.",
                Math.abs(h.drift()), h.compassError(), Math.max(0.2, h.sigma()))).setPositiveButton("OK", null).show();
    }

    private void cancelRecal() {
        scene.post(() -> {
            scene.cancelFreeze();
            ui.post(this::layoutForOrientation);
        });
    }

    // --- Interface ---

    private int dp(float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()));
    }

    private int sp(float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, v, getResources().getDisplayMetrics()));
    }

    private boolean portrait() {
        return getResources().getConfiguration().orientation == Configuration.ORIENTATION_PORTRAIT;
    }

    private SlantDrawable slant() {
        return new SlantDrawable(Color.argb(170, 14, 24, 52), Color.rgb(120, 175, 255), dp(1.6f));
    }

    private void withIcon(TextView v, String text) {
        int kind = LineIcon.forLabel(text);
        String plain = kind < 0 ? text : text.substring(text.offsetByCodePoints(0, 1)).trim();
        if (kind < 0) {
            v.setText(plain);
            return;
        }
        android.text.SpannableString s = new android.text.SpannableString("  " + plain);
        s.setSpan(new android.text.style.ImageSpan(new LineIcon(kind, Color.WHITE, dp(20)), android.os.Build.VERSION.SDK_INT >= 29
                ? android.text.style.DynamicDrawableSpan.ALIGN_CENTER : android.text.style.DynamicDrawableSpan.ALIGN_BOTTOM),
                0, 1, android.text.Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
        v.setText(s);
    }

    private Button button(String text, Runnable r) {
        Button b = new Button(this);
        withIcon(b, text);
        b.setAllCaps(false);
        b.setTextColor(Color.WHITE);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        b.setBackground(slant());
        b.setSingleLine(true);
        b.setEllipsize(android.text.TextUtils.TruncateAt.END);
        int h = dp(44), pad = Math.round(SlantDrawable.slant(h)) + dp(5);
        b.setPadding(pad, 0, pad, 0);
        b.setMinHeight(h);
        b.setMinimumHeight(h);
        b.setStateListAnimator(null);
        b.setOnClickListener(v -> r.run());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(WRAP, h);
        lp.setMargins(dp(3), dp(4), dp(3), dp(4));
        b.setLayoutParams(lp);
        return b;
    }

    private TextView text(float size, int color) {
        TextView t = new TextView(this);
        t.setTextColor(color);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, size);
        return t;
    }

    private static GradientDrawable card(int color, int stroke, float radius, int width) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(radius);
        g.setStroke(width, stroke);
        return g;
    }

    private void buildUi() {
        root = new FrameLayout(this);
        glView = new GLSurfaceView(this);
        glView.setEGLContextClientVersion(2);
        glView.setEGLConfigChooser(8, 8, 8, 8, 24, 0);
        glView.setRenderer(renderer);
        root.addView(glView);

        cross = text(30, Color.argb(190, 255, 255, 255));
        cross.setText("＋");
        cross.setShadowLayer(5, 0, 0, Color.BLACK);
        root.addView(cross, new FrameLayout.LayoutParams(WRAP, WRAP, Gravity.CENTER));

        LinearLayout low = new LinearLayout(this);
        low.setOrientation(LinearLayout.VERTICAL);
        low.setGravity(Gravity.CENTER_HORIZONTAL);
        low.setPadding(dp(8), 0, dp(8), dp(12));
        status = text(14, Color.WHITE);
        status.setBackground(card(Color.argb(200, 20, 40, 80), Color.argb(200, 120, 175, 255), dp(12), dp(1)));
        status.setPadding(dp(14), dp(7), dp(14), dp(7));
        status.setGravity(Gravity.CENTER);
        status.setVisibility(View.GONE);
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(WRAP, WRAP);
        sl.bottomMargin = dp(8);
        low.addView(status, sl);
        label = text(20, Color.WHITE);
        detail = text(14, Color.rgb(210, 225, 250));
        for (TextView t : new TextView[]{label, detail}) {
            t.setGravity(Gravity.CENTER);
            t.setShadowLayer(8, 0, 0, Color.BLACK);
            low.addView(t);
        }
        range = new RangeBar(this, (min, max, done) -> {
            scene.minDist = min;
            scene.maxDist = max;
            scene.refreshLabels();
            if (done) {
                prefs.edit().putFloat("bino_from", range.from()).putFloat("bino_to", range.to()).apply();
            }
        });
        range.set(prefs.getFloat("bino_from", 0), prefs.getFloat("bino_to", 1));
        low.addView(range);
        root.addView(low, new FrameLayout.LayoutParams(FULL, WRAP, Gravity.BOTTOM));

        follow = new FollowButton(this);
        follow.colors(Color.WHITE, Color.argb(180, 14, 24, 52));
        follow.setVisibility(View.GONE);
        follow.setOnClickListener(v -> stopManual());
        root.addView(follow, new FrameLayout.LayoutParams(dp(48), dp(48), Gravity.TOP | Gravity.START));

        shutter = new View(this);
        shutter.setContentDescription("Prendre une photo");
        android.graphics.drawable.GradientDrawable ring = card(Color.argb(60, 255, 255, 255), Color.WHITE, dp(34), dp(3));
        android.graphics.drawable.GradientDrawable disc = card(Color.WHITE, Color.TRANSPARENT, dp(34), 0);
        android.graphics.drawable.LayerDrawable face = new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{ring, disc});
        face.setLayerInset(1, dp(7), dp(7), dp(7), dp(7));
        shutter.setBackground(face);
        shutter.setOnClickListener(v -> takePhoto());
        root.addView(shutter, new FrameLayout.LayoutParams(dp(68), dp(68)));

        sheet = new LinearLayout(this);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setPadding(dp(18), dp(12), dp(18), dp(12));
        sheet.setBackground(card(Color.argb(230, 10, 16, 36), Color.argb(200, 120, 175, 255), dp(14), dp(1)));
        sheet.setClickable(true);
        sheetTitle = text(22, BLUE);
        sheet.addView(header(sheetTitle, () -> sheet.setVisibility(View.GONE)));
        LinearLayout inner = column();
        sheetText = text(15, PALE);
        sheetText.setLineSpacing(0, 1.15f);
        inner.addView(sheetText);
        sheetButtons = column();
        sheetButtons.setPadding(0, dp(8), 0, 0);
        inner.addView(sheetButtons);
        sheet.addView(scroll(inner), new LinearLayout.LayoutParams(FULL, 0, 1));
        sheet.setVisibility(View.GONE);
        root.addView(sheet);

        settingsPanel = new FrameLayout(this);
        settingsPanel.setClickable(true);
        settingsPanel.setBackground(card(Color.argb(240, 8, 13, 30), Color.argb(200, 120, 175, 255), dp(16), dp(1)));
        LinearLayout box = column();
        box.setPadding(dp(16), dp(12), dp(16), dp(12));
        settingsTitle = text(22, BLUE);
        box.addView(header(settingsTitle, () -> settingsPanel.setVisibility(View.GONE)));
        TextView version = text(11, Color.argb(150, 255, 255, 255));
        version.setText("BinoclAR " + BuildConfig.VERSION_NAME + (org.opengvr.core.DebugMode.on(this) ? " debug · " + BuildConfig.BUILD_ID + " · "
                + BuildConfig.BUILD_DATE : ""));
        box.addView(version);
        settingsRows = column();
        box.addView(scroll(settingsRows), new LinearLayout.LayoutParams(FULL, 0, 1));
        settingsPanel.addView(box);
        settingsPanel.setVisibility(View.GONE);
        FrameLayout.LayoutParams pp = new FrameLayout.LayoutParams(FULL, FULL);
        pp.setMargins(dp(10), dp(10), dp(10), dp(10));
        root.addView(settingsPanel, pp);

        setContentView(root);
        fullScreen();
        layoutForOrientation();
    }

    private void fullScreen() {
        root.setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN);
    }

    @Override
    public void onWindowFocusChanged(boolean focus) {
        super.onWindowFocusChanged(focus);
        if (focus) {
            fullScreen();   // les barres du système reviennent après une autre appli ou une boîte de dialogue
        }
    }

    private LinearLayout column() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    private ScrollView scroll(View v) {
        ScrollView s = new ScrollView(this);
        s.addView(v);
        return s;
    }

    private LinearLayout header(TextView title, Runnable close) {
        LinearLayout h = new LinearLayout(this);
        h.setGravity(Gravity.CENTER_VERTICAL);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        h.addView(title, new LinearLayout.LayoutParams(0, WRAP, 1));
        h.addView(button("✕", close));
        return h;
    }

    /** Boutons en haut : une rangée en paysage, deux en portrait ; pendant le recalage, valider ou annuler. */
    private void layoutForOrientation() {
        boolean port = portrait(), frozen = scene.isFrozen();
        barFrozen = frozen;
        if (toolbar != null) {
            root.removeView(toolbar);
        }
        List<Button> all = new ArrayList<>();
        if (frozen) {
            long[] down = {0};
            Button ok = button("✔ Valider", () -> validateRecal(down[0]));
            ok.setOnTouchListener((v, e) -> {
                if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
                    down[0] = e.getEventTime();
                }
                return false;
            });
            all.add(ok);
            all.add(button("✖ Annuler", this::cancelRecal));
        } else if (step > 0) {
            all.add(button(step >= SPIN_START ? "⌖ Figer le lieu" : "⌖ Figer l'amer " + step, () -> startRecal(null)));
            all.add(button("✖ Arrêter", this::stopCalibration));
        } else {
            viewButton = button("", this::cycleView);
            updateViewButton();
            all.add(viewButton);
            all.add(button("⌖ Recalage", () -> startRecal(null)));
            filterButton = button("", this::showKinds);
            updateFilterButton();
            all.add(filterButton);
            all.add(button("🔍 Chercher", () -> showSearch(0)));
            all.add(button("🖼 Photos", () -> startActivity(new Intent(this, PhotoActivity.class))));
            all.add(button("⚙ Réglages", this::showOptions));
        }
        if (frozen || step > 0) {
            toolbar = sideButtons(all.get(0), all.get(1), port);
            root.addView(toolbar, root.indexOfChild(follow), new FrameLayout.LayoutParams(FULL, FULL));
            finishLayout(port, frozen);
            return;
        }
        LinearLayout bar = column();
        bar.setPadding(dp(4), dp(4), dp(4), 0);
        int perRow = frozen || step > 0 ? 2 : port ? 3 : 6;
        LinearLayout row = null;
        for (int i = 0; i < all.size(); i++) {
            if (i % perRow == 0) {
                row = new LinearLayout(this);
                row.setGravity(Gravity.CENTER_HORIZONTAL);
                bar.addView(row, new LinearLayout.LayoutParams(FULL, WRAP));
            }
            Button b = all.get(i);
            if (port || !frozen && step == 0) {
                LinearLayout.LayoutParams p = (LinearLayout.LayoutParams) b.getLayoutParams();
                p.width = 0;
                p.weight = 1;
                b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
                b.setPadding(dp(13), 0, dp(13), 0);
            }
            row.addView(b);
        }
        toolbar = bar;
        // Sous les panneaux : une fiche ou les réglages ouverts restent devant
        root.addView(bar, root.indexOfChild(follow), new FrameLayout.LayoutParams(FULL, WRAP, Gravity.TOP));
        finishLayout(port, frozen);
    }

    /** Calage : gros boutons sous les pouces, l'action à droite et l'abandon à gauche, sans masquer le centre. */
    private View sideButtons(Button action, Button cancel, boolean port) {
        FrameLayout f = new FrameLayout(this);
        for (Button b : new Button[]{action, cancel}) {
            boolean right = b == action;
            b.setMinimumHeight(dp(68));
            b.setMinHeight(dp(68));
            b.setTextSize(TypedValue.COMPLEX_UNIT_SP, right ? 17 : 14);
            b.setPadding(dp(26), 0, dp(26), 0);
            if (right) {
                b.setBackground(new SlantDrawable(Color.argb(210, 20, 80, 50), Color.rgb(120, 230, 150), dp(2)));
            }
            FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(WRAP, dp(68), (right ? Gravity.END : Gravity.START)
                    | (port ? Gravity.BOTTOM : Gravity.CENTER_VERTICAL));
            p.setMargins(dp(10), dp(port ? 0 : 60), dp(10), port ? dp(150) : 0);
            f.addView(b, p);
        }
        return f;
    }

    private void finishLayout(boolean port, boolean frozen) {
        DisplayMetrics dm = getResources().getDisplayMetrics();
        FrameLayout.LayoutParams sp = port ? new FrameLayout.LayoutParams(FULL, dm.heightPixels * 45 / 100, Gravity.BOTTOM)
                : new FrameLayout.LayoutParams(dm.widthPixels * 42 / 100, FULL, Gravity.END);
        sp.setMargins(dp(6), port ? dp(6) : dp(60), dp(6), dp(6));
        sheet.setLayoutParams(sp);
        FrameLayout.LayoutParams fp = (FrameLayout.LayoutParams) follow.getLayoutParams();
        fp.setMargins(dp(10), dp(port ? 116 : 62), 0, 0);
        follow.setLayoutParams(fp);
        FrameLayout.LayoutParams hp = (FrameLayout.LayoutParams) shutter.getLayoutParams();
        hp.gravity = port ? Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL : Gravity.END | Gravity.CENTER_VERTICAL;
        hp.setMargins(0, 0, port ? 0 : dp(18), port ? dp(162) : 0);
        shutter.setLayoutParams(hp);
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(port ? FULL : dp(460), WRAP);
        rp.gravity = Gravity.CENTER_HORIZONTAL;
        range.setLayoutParams(rp);
        range.setVisibility(frozen || step > 0 ? View.GONE : View.VISIBLE);
        cross.setVisibility(frozen ? View.GONE : View.VISIBLE);
    }

    private Button filterButton;

    /** Le filtre en service se lit sur le bouton : on ne cherche pas pourquoi des noms manquent. */
    private void updateFilterButton() {
        if (filterButton != null) {
            String n = Place.filterName(scene.kinds);
            withIcon(filterButton, "▽ " + (n == null ? "Mon choix" : n.equals(Place.FILTER_NAMES[0]) ? "Filtrer" : n));
            filterButton.setTextColor(n != null && n.equals(Place.FILTER_NAMES[0]) ? Color.WHITE : Color.rgb(255, 224, 96));
        }
    }

    private void updateViewButton() {
        if (viewButton != null) {
            withIcon(viewButton, scene.viewMode == BinoScene.VIEW_AR ? "👁 Caméra" : "⛰ Relief");
        }
    }

    private void cycleView() {
        scene.viewMode = 1 - scene.viewMode;
        prefs.edit().putInt("bino_view", scene.viewMode).apply();
        if (scene.viewMode == BinoScene.VIEW_AR && manual) {
            stopManual();
        }
        updateViewButton();
        if (scene.viewMode == BinoScene.VIEW_RELIEF) {
            showHint("Relief 3D : glissez le doigt pour regarder autour");
        }
    }

    private final Runnable refresh = new Runnable() {
        @Override
        public void run() {
            follow.setVisibility(manual ? View.VISIBLE : View.GONE);
            shutter.setVisibility(scene.viewMode == BinoScene.VIEW_AR && !scene.isFrozen() && step == 0 ? View.VISIBLE : View.GONE);
            if (scene.isFrozen() != barFrozen) {
                layoutForOrientation();
            }
            Panorama p = scene.panorama();
            if (scene.isFrozen()) {
                label.setText("Amenez le vrai lieu sous la cible jaune");
                detail.setText("Bougez le téléphone, le décor reste figé, puis Valider ou une touche de volume");
            } else {
                Place a = scene.aimed;
                if (step >= SPIN_START) {
                    label.setText(step == SPIN_TURN ? "Étalonnage sur un tour" : a == null ? "Visez un lieu net et lointain" : a.name);
                    detail.setText(step == SPIN_START ? "Un lieu que vous reconnaissez bien, à plus de 500 m, puis touchez Figer"
                            : Turn.progressText(scene.turnProgress(), "lieu") + (scene.turnProgress() < Turn.ENOUGH ? "" : ", puis touchez Figer"));
                    ui.postDelayed(this, 100);
                    return;
                }
                if (step > 0) {
                    label.setText("Amer " + step + " sur 3" + (a == null ? "" : " : " + a.name));
                    detail.setText(step == 1 ? "Visez un lieu que vous reconnaissez bien, puis touchez Figer"
                            : gap(scene.aimAz) < 30 ? "Tournez-vous encore : il faut une autre direction que les amers déjà pris"
                            : "Bien : visez un lieu reconnaissable par ici, puis touchez Figer");
                    ui.postDelayed(this, 100);
                    return;
                }
                String g = Finder.guide(scene);
                withIcon(label, g != null ? g : a != null ? a.name : "");
                StringBuilder d = new StringBuilder();
                double az = scene.aimAz, el = scene.aimEl;
                d.append(Geo.cardinal(az)).append(' ').append(Math.round(az) % 360).append('°');
                if (scene.compassOn && !manual && scene.heading.known()) {
                    double e = scene.heading.sigma();
                    d.append(e < 9.5 ? String.format(Locale.FRANCE, e < 1.95 ? " ±%.1f°" : " ±%.0f°", e) : " (cap incertain)");
                }
                if (zoom > 1.05f || zoom < 0.95f) {
                    d.append(" · ×").append(String.format(Locale.FRANCE, "%.1f", zoom));
                }
                if (a != null) {
                    d.append(" · ").append(a.what).append(" · ").append(a.details());
                } else if (p != null && Math.abs(el) < 45) {
                    double[] r = p.reliefAt(az, el);
                    if (r != null) {
                        d.append(" · relief à ").append(Place.km(r[0])).append(", ").append(Place.metres(r[1]));
                    }
                }
                if (elsewhere != null) {
                    d.append("\nVu depuis : ").append(elsewhere);
                }
                detail.setText(d);
            }
            ui.postDelayed(this, 100);
        }
    };

    // --- Rendu ---

    private final GLSurfaceView.Renderer renderer = new GLSurfaceView.Renderer() {
        private final float[] head = new float[9], view = new float[16], proj = new float[16];

        @Override
        public void onSurfaceCreated(GL10 gl, EGLConfig config) {
            scene.onGlInit();
            passthrough.setFovScale(prefs.getFloat("bino_fov", 1f));
        }

        @Override
        public void onSurfaceChanged(GL10 gl, int w, int h) {
            GLES20.glViewport(0, 0, w, h);
            aspect = (float) w / Math.max(1, h);
            viewHeight = h;
        }

        @Override
        public void onDrawFrame(GL10 gl) {
            float[] t = testAim;
            if (manual) {
                manualHead(head, manYaw, manPitch);
            } else if (t != null) {
                manualHead(head, (float) Math.toRadians(t[0]), (float) Math.toRadians(t[1]));
            } else {
                float ahead = scene.viewMode == BinoScene.VIEW_AR ? 0 : 0.02f;
                if (steady != null) {
                    steady.getHeadRotation(head, ahead);
                } else {
                    tracker.getHeadRotation(head, ahead);
                }
            }
            // Même champ que la caméra (son grand côté suit celui de l'écran), divisé par le zoom
            double half = Math.tan(passthrough.mainHorizontalFov() / 2);
            double v = Math.atan((aspect < 1 ? half : half / aspect) / zoom);
            float fovY = (float) Math.toDegrees(2 * v);
            scene.zoom = zoom;
            scene.degPx = fovY / viewHeight;
            Matrix.perspectiveM(proj, 0, fovY, aspect, 0.1f, 100f);
            scene.onFrame(head);
            Matrix.setIdentityM(view, 0);
            scene.drawEye(0, view, proj);
        }
    };

    private static void manualHead(float[] m, float yaw, float pitch) {
        float cy = (float) Math.cos(yaw), sy = (float) Math.sin(yaw), cp = (float) Math.cos(pitch), sp = (float) Math.sin(pitch);
        float[] v = {cy, -sy * sp, -sy * cp, 0, cp, -sp, sy, cy * sp, cy * cp};
        System.arraycopy(v, 0, m, 0, 9);
    }

    // --- Toucher : un nom = sa fiche ; pincer = zoom ; glisser (relief 3D) = regarder autour ---

    private volatile boolean manual;
    private volatile float manYaw, manPitch;
    private ScaleGestureDetector scaler;
    private float downX, downY, lastX, lastY;
    private boolean single, dragging;

    private void startManual() {
        // Même direction qu'à l'écran : la vue ne saute pas
        manYaw = (float) Math.toRadians(scene.aimAz);
        manPitch = (float) Math.toRadians(scene.aimEl - scene.alignPitch);
        scene.post(scene::holdHeading);
        manual = true;
    }

    private void stopManual() {
        manual = false;
        scene.post(scene::releaseHeading);
    }

    @Override
    public boolean onTouchEvent(MotionEvent ev) {
        if (scaler == null) {
            scaler = new ScaleGestureDetector(this, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                @Override
                public boolean onScale(ScaleGestureDetector d) {
                    zoom = Math.max(minZoom, Math.min(MAX_ZOOM, zoom * d.getScaleFactor()));
                    return true;
                }
            });
        }
        scaler.onTouchEvent(ev);
        float x = ev.getX(), y = ev.getY();
        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                single = true;
                dragging = false;
                downX = x;
                downY = y;
                break;
            case MotionEvent.ACTION_POINTER_DOWN:
                single = false;
                break;
            case MotionEvent.ACTION_MOVE:
                if (!single || scene.viewMode != BinoScene.VIEW_RELIEF || scene.isFrozen()) {
                    break;
                }
                if (!dragging && Math.hypot(x - downX, y - downY) > dp(10)) {
                    dragging = true;
                    if (!manual) {
                        startManual();
                    }
                } else if (dragging) {
                    float k = (float) Math.toRadians(scene.degPx);
                    manYaw -= (x - lastX) * k / Math.max(0.2f, (float) Math.cos(manPitch));
                    manPitch = Math.max(-1.5f, Math.min(1.5f, manPitch + (y - lastY) * k));
                }
                break;
            case MotionEvent.ACTION_UP:
                if (single && !dragging && Math.hypot(x - downX, y - downY) < dp(12) && !scene.isFrozen()) {
                    double[] a = scene.localAngles(2 * x / glView.getWidth() - 1, 1 - 2 * y / glView.getHeight());
                    Place p = scene.pick(a[0], a[1], 1);
                    if (p != null) {
                        showPlace(p);
                    } else {
                        sheet.setVisibility(View.GONE);
                    }
                }
                break;
            default:
                break;
        }
        lastX = x;
        lastY = y;
        return true;
    }

    // --- Fiche ---

    private void guideTo(Place p) {
        scene.target = p;
        scene.refreshLabels();
    }

    private void showPlace(Place p) {
        sheetTitle.setText(p.name);
        sheetText.setText(android.text.TextUtils.join("\n", Finder.lines(p)));
        sheetButtons.removeAllViews();
        if (scene.target == p) {
            action("✖ Arrêter le guidage", () -> guideTo(null));
        } else {
            action("🎯 Me guider vers ce lieu", () -> guideTo(p));
        }
        if (!p.isLine() && (p.visible && elsewhere == null || testAim != null)) {
            action("⌖ Recaler sur ce lieu", () -> recalOn(p));
        }
        String w = Finder.wiki(p);
        if (w != null) {
            action("📖 Page Wikipédia", () -> open(w));
        }
        action("🧭 Voir sur la carte", () -> open(String.format(Locale.ROOT, "geo:%.6f,%.6f?q=%.6f,%.6f(%s)", p.lat, p.lon,
                p.lat, p.lon, Uri.encode(p.name))));
        sheet.setVisibility(View.VISIBLE);
    }

    /** Recalage depuis une fiche : le lieu doit être à l'écran pour servir de repère. */
    private void recalOn(Place p) {
        double limit = 25 / Math.max(1, zoom);
        if (Math.abs(Geo.wrap(p.az - scene.aimAz)) < limit && Math.abs(p.el - scene.aimEl) < limit) {
            startRecal(p);
        } else {
            guideTo(p);
            showHint("Visez d'abord " + p.name + ", puis touchez Recalage");
        }
    }

    private void action(String text, Runnable r) {
        Button b = button(text, () -> {
            sheet.setVisibility(View.GONE);
            r.run();
        });
        b.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        ((LinearLayout.LayoutParams) b.getLayoutParams()).width = FULL;
        sheetButtons.addView(b);
    }

    private void open(String uri) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(uri)));
        } catch (android.content.ActivityNotFoundException e) {
            showHint("Aucune appli pour ouvrir ce lien");
        }
    }

    // --- Recherche ---

    private EditText searchBox;

    /** @param first famille à lister d'emblée (un bit), ou 0 pour chercher par nom */
    private void showSearch(int first) {
        LinearLayout box = column();
        box.setPadding(dp(20), dp(8), dp(20), 0);
        LinearLayout line = new LinearLayout(this);
        line.setGravity(Gravity.CENTER_VERTICAL);
        searchBox = new EditText(this);
        searchBox.setHint("Sommet, village, lac…");
        searchBox.setSingleLine(true);
        searchBox.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        line.addView(searchBox, new LinearLayout.LayoutParams(0, WRAP, 1));
        line.addView(button("🎤 Voix", this::voice));
        box.addView(line);
        LinearLayout chips = new LinearLayout(this);
        android.widget.HorizontalScrollView strip = new android.widget.HorizontalScrollView(this);
        strip.setHorizontalScrollBarEnabled(false);
        strip.addView(chips);
        box.addView(strip);
        LinearLayout found = column();
        box.addView(scroll(found), new LinearLayout.LayoutParams(FULL, dp(portrait() ? 320 : 150)));
        AlertDialog dlg = new AlertDialog.Builder(this).setTitle("Chercher dans le paysage").setView(box)
                .setNegativeButton("Fermer", null).create();
        int[] only = {first};
        Runnable list = () -> {
            found.removeAllViews();
            String q = searchBox.getText().toString();
            List<Place> l = only[0] == 0 ? Finder.search(scene.panorama(), q, 60) : Finder.near(scene.panorama(), only[0], q, 60);
            for (Place p : l) {
                TextView t = text(16, p.visible ? Color.WHITE : Color.rgb(150, 160, 180));
                t.setText(p.name + "\n" + (p.isLine() ? p.what + " · au plus près " + Place.km(p.closest()) + " " + Geo.cardinal(p.nearestAz)
                        : p.what + " · " + p.details() + " " + Geo.cardinal(p.az)) + (p.visible ? "" : " · caché"));
                t.setPadding(dp(4), dp(9), dp(4), dp(9));
                t.setOnClickListener(v -> {
                    dlg.dismiss();
                    settingsPanel.setVisibility(View.GONE);
                    guideTo(p);
                    showPlace(p);
                });
                found.addView(t);
            }
            if (l.isEmpty() && (only[0] != 0 || q.length() > 1)) {
                TextView t = text(15, PALE);
                t.setText(scene.panorama() == null ? "Le paysage n'est pas encore chargé"
                        : !tracesNote(only[0]).isEmpty() ? "Rivières et sentiers en téléchargement…"
                        : q.isEmpty() ? "Rien de ce genre dans les environs" : "Rien de ce nom dans les environs");
                found.addView(t);
            }
        };
        List<Button> kindButtons = new ArrayList<>();
        for (int k : KIND_ORDER) {
            Button b = button(Place.SHORT_NAMES[k], null);
            b.setTag(1 << k);
            b.setOnClickListener(v -> {
                only[0] = only[0] == 1 << k ? 0 : 1 << k;
                for (Button o : kindButtons) {
                    o.setTextColor((int) o.getTag() == only[0] ? Color.rgb(255, 224, 96) : Color.WHITE);
                }
                list.run();
            });
            b.setTextColor(first == 1 << k ? Color.rgb(255, 224, 96) : Color.WHITE);
            kindButtons.add(b);
            chips.addView(b);
            if (first == 1 << k) {
                strip.post(() -> strip.scrollTo(Math.max(0, b.getLeft() - dp(40)), 0));
            }
        }
        list.run();
        searchBox.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override
            public void onTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override
            public void afterTextChanged(Editable e) {
                list.run();
            }
        });
        dlg.show();
    }

    @SuppressWarnings("deprecation")
    private void voice() {
        Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "fr-FR");
        i.putExtra(RecognizerIntent.EXTRA_PROMPT, "Quel lieu cherchez-vous ?");
        try {
            startActivityForResult(i, 9);
        } catch (android.content.ActivityNotFoundException e) {
            showHint("Reconnaissance vocale indisponible");
        }
    }

    @Override
    @SuppressWarnings("deprecation")
    protected void onActivityResult(int code, int result, Intent data) {
        super.onActivityResult(code, result, data);
        List<String> l = data == null ? null : data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
        if (code == 9 && l != null && !l.isEmpty() && searchBox != null) {
            searchBox.setText(l.get(0));
        }
    }

    // --- Réglages ---

    private static final int[] ROWS = {2, 4, 8}, EYES = {2, 5, 10, 20, 50, 100};
    private static final String[] ROW_NAMES = {"peu", "normal", "beaucoup"};

    private int pref(String k, int def) {
        return prefs.getInt(k, def);
    }

    private void applyOptions() {
        if (elsewhere == null) {
            scene.viewMode = pref("bino_view", 0);
        }
        scene.showCrests = pref("bino_crests", 1) == 1;
        scene.rows = ROWS[pref("bino_rows", 1)];
        scene.minDist = range.min();
        scene.maxDist = range.max();
        // Réglage d'avant les cascades, sentiers… : les familles masquées le restent, les nouvelles suivent l'habituel
        int old = (1 << Place.FALLS) - 1;
        scene.kinds = pref("bino_filter", Place.FILTERS[0] & (pref("bino_kinds", -1) | ~old));
        updateFilterButton();
        if (testAim == null && !manual) {
            scene.alignPitch = prefs.getFloat(pitchKey(), 0);
        }
        passthrough.setFovScale(prefs.getFloat("bino_fov", 1f));
        engine.setEyeHeight(pref("bino_eye", 2) == 2 ? 1.7f : pref("bino_eye", 2));
        scene.refreshLabels();
        updateViewButton();
    }

    private void page(String title) {
        settingsTitle.setText(title);
        settingsRows.removeAllViews();
        settingsPanel.setVisibility(View.VISIBLE);
    }

    private void section(String name) {
        TextView t = text(12, Color.rgb(140, 190, 255));
        t.setText(name.toUpperCase(Locale.FRANCE));
        t.setLetterSpacing(0.1f);
        t.setPadding(dp(12), dp(14), 0, dp(4));
        settingsRows.addView(t);
    }

    private void row(String name, String value, Runnable r) {
        LinearLayout l = new LinearLayout(this);
        l.setGravity(Gravity.CENTER_VERTICAL);
        l.setBackground(slant());
        int h = dp(48), pad = Math.round(SlantDrawable.slant(h)) + dp(8);
        l.setPadding(pad, dp(7), pad, dp(7));
        l.setMinimumHeight(h);
        l.setOnClickListener(v -> r.run());
        TextView n = text(15, Color.WHITE);
        withIcon(n, name);
        l.addView(n, new LinearLayout.LayoutParams(0, WRAP, 1));
        if (value != null) {
            TextView v = text(14, BLUE);
            v.setText(value);
            v.setPadding(dp(8), 0, 0, 0);
            l.addView(v);
        }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(FULL, WRAP);
        lp.setMargins(0, dp(3), 0, dp(3));
        settingsRows.addView(l, lp);
    }

    private void choose(String title, String[] names, String key, int current) {
        page(title);
        for (int i = 0; i < names.length; i++) {
            int k = i;
            row((i == current ? "●  " : "○  ") + names[i], null, () -> {
                prefs.edit().putInt(key, k).apply();
                applyOptions();
                showOptions();
            });
        }
        section("");
        row("◀ Retour aux réglages", null, this::showOptions);
    }

    private void showOptions() {
        page("Réglages");
        section("Affichage");
        row("Quantité de noms", ROW_NAMES[pref("bino_rows", 1)], () -> choose("Quantité de noms",
                new String[]{"Peu", "Normal", "Beaucoup"}, "bino_rows", pref("bino_rows", 1)));
        row("Lieux affichés", Place.filterName(scene.kinds) != null ? Place.filterName(scene.kinds)
                : Integer.bitCount(scene.kinds & (1 << Place.KINDS) - 1) + " sur " + Place.KINDS, this::showKinds);
        row("Lignes de crête", scene.showCrests ? "oui" : "non", () -> choose("Lignes de crête",
                new String[]{"Non", "Oui"}, "bino_crests", pref("bino_crests", 1)));

        section("Recalage");
        row("Étalonnage avancé (3 amers)", scene.heading.known() ? String.format(Locale.FRANCE, "cap ±%.1f°",
                Math.min(99, scene.heading.sigma())) : "›", this::startCalibration);
        row("Étalonner sur un tour (facultatif)", Turn.value(scene.heading.scale()), () -> startCalibration(SPIN_START));
        row("Réglage fin à la main", "›", this::showFineTuning);
        row("Remettre à zéro", null, () -> {
            CompassMemory.clear(prefs);
            prefs.edit().remove("bino_pitch_p").remove("bino_pitch_l").apply();
            scene.manualYaw = 0;
            scene.heading.reset();
            applyOptions();
            settingsPanel.setVisibility(View.GONE);
            showHint("Recalage effacé : la boussole seule donne le cap");
        });

        section("Lieu d'observation");
        Panorama here = scene.panorama();
        row("Ma position", fix == null || elsewhere != null ? "›" : "à " + Math.round(fix.getAccuracy()) + " m près"
                + (here == null ? "" : ", sol à " + Place.metres(here.ground)), () -> {
            settingsPanel.setVisibility(View.GONE);
            if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION}, 7);
            } else {
                backHere();
            }
        });
        row("Hauteur au-dessus du sol", pref("bino_eye", 2) + " m", () -> {
            page("Hauteur au-dessus du sol");
            for (int e : EYES) {
                row((e == pref("bino_eye", 2) ? "●  " : "○  ") + (e == 2 ? "Debout (2 m)" : e + " m (étage, tour…)"), null, () -> {
                    prefs.edit().putInt("bino_eye", e).apply();
                    applyOptions();
                    showOptions();
                });
            }
        });
        row("Regarder depuis un autre lieu", elsewhere == null ? "›" : elsewhere, () -> askPlace("Regarder depuis…",
                (a, n) -> observeFrom(a.getLatitude(), a.getLongitude(), n, true)));
        if (elsewhere != null) {
            row("Revenir à ma position", null, () -> {
                settingsPanel.setVisibility(View.GONE);
                backHere();
            });
        }

        section("Sans réseau");
        row("Préparer un lieu à l'avance", "›", () -> askPlace("Préparer un lieu",
                (a, n) -> engine.prepare(a.getLatitude(), a.getLongitude(), n)));
        row("Recharger le paysage", null, () -> {
            settingsPanel.setVisibility(View.GONE);
            engine.retry();
        });
        row("🗑 Effacer les données gardées", engine.dataSize() / 1000000 + " Mo", () -> new AlertDialog.Builder(this)
                .setMessage("Effacer le relief et les lieux gardés sur le téléphone ? Il faudra du réseau pour les retrouver.")
                .setNegativeButton("Annuler", null).setPositiveButton("Effacer", (d, w) -> {
                    engine.clearData();
                    settingsPanel.setVisibility(View.GONE);
                }).show());

        section("Dépannage");
        boolean debug = org.opengvr.core.DebugMode.setting(this);
        row("Mode debug (journal des capteurs)", debug ? "oui" : "non", () -> {
            org.opengvr.core.DebugMode.set(this, !debug);
            if (debug) {
                stopSensorLog();
            } else {
                startSensorLog();
            }
            showOptions();
        });
        if (org.opengvr.core.DebugReport.available(this)) {
            row("Envoyer les journaux au développeur", "›", () -> {
                settingsPanel.setVisibility(View.GONE);
                if (sensorLog != null) {
                    // Le journal en cours est fermé pour partir complet, puis un nouveau commence
                    stopSensorLog();
                    startSensorLog();
                }
                org.opengvr.core.DebugReport.ask(this, (ok, m) -> showHint(m));
            });
        }

        TextView credits = text(12, Color.argb(170, 255, 255, 255));
        credits.setText("Lieux : © contributeurs OpenStreetMap (ODbL). Relief : IGN (France, Licence Ouverte), Mapzen Terrain Tiles (SRTM, EU-DEM, USGS et autres).\n"
                + "La demande de lieux porte sur une case d'environ 10 km, jamais sur votre position exacte."
                + (Net.BACKUP.isEmpty() ? "" : "\nSi ces services ne répondent pas, une copie de secours est utilisée (France)."));
        credits.setPadding(dp(12), dp(16), dp(12), dp(8));
        settingsRows.addView(credits);
    }

    private void showKinds() {
        page("Filtrer le paysage");
        int[][] n = Finder.count(scene.panorama());
        section("Afficher seulement");
        int per = portrait() ? 2 : 4;
        LinearLayout line = null;
        for (int i = 0; i < Place.FILTERS.length; i++) {
            if (i % per == 0) {
                line = new LinearLayout(this);
                settingsRows.addView(line);
            }
            int k = i;
            boolean on = Place.FILTER_NAMES[i].equals(Place.filterName(scene.kinds));
            Button b = button((on ? "✔ " : "") + Place.FILTER_NAMES[i], () -> {
                setKinds(Place.FILTERS[k]);
                settingsPanel.setVisibility(View.GONE);
                int seen = 0;
                for (int j = 0; j < Place.KINDS; j++) {
                    seen += (Place.FILTERS[k] >> j & 1) * n[j][0];
                }
                showHint(Place.FILTER_NAMES[k] + " : " + (seen == 0 ? "rien de visible d'ici" : seen == 1 ? "1 lieu visible d'ici"
                        : seen + " lieux visibles d'ici") + tracesNote(Place.FILTERS[k]));
            });
            LinearLayout.LayoutParams p = (LinearLayout.LayoutParams) b.getLayoutParams();
            p.width = 0;
            p.weight = 1;
            if (on) {
                b.setTextColor(Color.rgb(255, 224, 96));
            }
            line.addView(b);
        }
        section("Par famille · visibles / connus");
        for (int k : KIND_ORDER) {
            int bit = 1 << k;
            boolean on = (scene.kinds & bit) != 0;
            LinearLayout l = new LinearLayout(this);
            l.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout left = new LinearLayout(this);
            left.setGravity(Gravity.CENTER_VERTICAL);
            left.setBackground(slant());
            int h = dp(44), pad = Math.round(SlantDrawable.slant(h)) + dp(6);
            left.setPadding(pad, 0, pad, 0);
            left.setContentDescription(Place.KIND_NAMES[k] + (on ? ", affichés" : ", masqués"));
            left.setOnClickListener(v -> {
                setKinds(scene.kinds ^ bit);
                showKinds();
            });
            TextView dot = text(18, Place.COLORS[k]);
            dot.setText(on ? "●" : "○");
            dot.setPadding(0, 0, dp(10), 0);
            left.addView(dot);
            TextView name = text(15, on ? Color.WHITE : Color.rgb(150, 160, 180));
            name.setText(Place.KIND_NAMES[k]);
            left.addView(name, new LinearLayout.LayoutParams(0, WRAP, 1));
            TextView count = text(14, BLUE);
            boolean waiting = n[k][1] == 0 && !tracesNote(bit).isEmpty();
            count.setText(waiting ? "en attente" : n[k][0] + " / " + n[k][1]);
            left.addView(count);
            l.addView(left, new LinearLayout.LayoutParams(0, h, 1));
            Button list = button("Liste", () -> showSearch(bit));
            list.setEnabled(n[k][1] > 0);
            list.setAlpha(n[k][1] > 0 ? 1 : 0.4f);
            l.addView(list);
            settingsRows.addView(l);
        }
        section("");
        row("◀ Retour aux réglages", null, this::showOptions);
    }

    /** Les plus demandées d'abord. */
    private static final int[] KIND_ORDER = {Place.PEAK, Place.WATER, Place.RIVER, Place.FALLS, Place.TRAIL, Place.CLIMB, Place.VIEW, Place.PASS,
            Place.HUT, Place.GLACIER, Place.TOWN, Place.CASTLE, Place.CHURCH, Place.TOWER, Place.WIND, Place.COAST, Place.DAM};

    private void setKinds(int kinds) {
        prefs.edit().putInt("bino_filter", kinds & (1 << Place.KINDS) - 1).apply();
        applyOptions();
    }

    /** Précision si ces familles attendent encore les tracés du serveur. */
    private String tracesNote(int kinds) {
        return engine.tracesMissing && (kinds & (1 << Place.RIVER | 1 << Place.TRAIL)) != 0 ? "\nRivières et sentiers en téléchargement…" : "";
    }

    private interface PlaceChosen {
        void chosen(Address a, String name);
    }

    /** Nom d'un lieu → coordonnées (service de recherche d'Android). */
    private void askPlace(String title, PlaceChosen done) {
        EditText e = new EditText(this);
        e.setHint("Ville, sommet, adresse…");
        e.setSingleLine(true);
        FrameLayout f = new FrameLayout(this);
        f.setPadding(dp(20), dp(8), dp(20), 0);
        f.addView(e);
        new AlertDialog.Builder(this).setTitle(title).setView(f).setNegativeButton("Annuler", null)
                .setPositiveButton("Chercher", (d, w) -> {
                    String q = e.getText().toString().trim();
                    if (q.isEmpty()) {
                        return;
                    }
                    onStatus("Recherche de « " + q + " »…");
                    new Thread(() -> {
                        List<Address> l = null;
                        try {
                            l = new Geocoder(this, Locale.FRANCE).getFromLocationName(q, 5);
                        } catch (Exception ex) {
                            Log.w("Bino", "Géocodage", ex);
                        }
                        List<Address> r = l;
                        ui.post(() -> placeResults(q, r, done));
                    }).start();
                }).show();
    }

    private void placeResults(String q, List<Address> l, PlaceChosen done) {
        if (isFinishing()) {
            return;
        }
        onStatus(null);
        if (l == null || l.isEmpty()) {
            showHint(l == null ? "Recherche impossible : pas de réseau ?" : "« " + q + " » introuvable");
            return;
        }
        String[] names = new String[l.size()];
        for (int i = 0; i < names.length; i++) {
            String s = l.get(i).getAddressLine(0);
            names[i] = s != null ? s : q;
        }
        new AlertDialog.Builder(this).setTitle("Quel lieu ?").setItems(names, (d, w) -> {
            settingsPanel.setVisibility(View.GONE);
            String n = l.get(w).getFeatureName();
            done.chosen(l.get(w), n != null && !n.matches("[0-9 ]*") ? n : q);
        }).setNegativeButton("Annuler", null).show();
    }

    /** Curseurs : cap, hauteur et champ de la caméra, en direct sur l'image. */
    private void showFineTuning() {
        settingsPanel.setVisibility(View.GONE);
        if (manual) {
            stopManual();
            showHint("Suivi du téléphone rétabli : rouvrez le réglage fin");
            return;
        }
        LinearLayout box = column();
        box.setPadding(dp(20), dp(8), dp(20), 0);
        slider(box, "Direction", "°", -30, 30, scene.manualYaw, v -> {
            scene.manualYaw = v;
        });
        slider(box, "Hauteur", "°", -10, 10, scene.alignPitch, v -> {
            scene.alignPitch = v;
            prefs.edit().putFloat(pitchKey(), v).apply();
        });
        slider(box, "Champ de la caméra", " %", 80, 120, prefs.getFloat("bino_fov", 1f) * 100, v -> {
            passthrough.setFovScale(v / 100);
            prefs.edit().putFloat("bino_fov", v / 100).apply();
        });
        AlertDialog d = new AlertDialog.Builder(this).setTitle("Réglage fin").setView(box).setPositiveButton("OK", null).create();
        d.show();
        if (d.getWindow() != null) {
            d.getWindow().setGravity(Gravity.BOTTOM);
            d.getWindow().setDimAmount(0);
        }
    }

    private interface Setter {
        void set(float v);
    }

    private void slider(LinearLayout box, String name, String unit, float min, float max, float value, Setter s) {
        TextView t = text(14, Color.WHITE);
        t.setPadding(0, dp(8), 0, 0);
        SeekBar b = new SeekBar(this);
        b.setMax(Math.round((max - min) * 10));
        b.setProgress(Math.round((Math.max(min, Math.min(max, value)) - min) * 10));
        t.setText(String.format(Locale.FRANCE, "%s : %.1f%s", name, value, unit));
        b.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar bar, int p, boolean user) {
                float v = min + p / 10f;
                t.setText(String.format(Locale.FRANCE, "%s : %.1f%s", name, v, unit));
                if (user) {
                    s.set(v);
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar bar) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar bar) {
            }
        });
        box.addView(t);
        box.addView(b);
    }
}
