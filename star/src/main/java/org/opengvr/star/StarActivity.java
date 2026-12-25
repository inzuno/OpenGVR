package org.opengvr.star;

import org.opengvr.core.Turn;
import android.Manifest;
import android.app.Activity;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.hardware.GeomagneticField;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.location.Location;
import android.location.LocationManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.preference.PreferenceManager;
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
 * StarGVR : observer le ciel en temps réel (VR totale, ou caméra avec ou sans superposition),
 * viser une constellation, une étoile ou une planète, et voyager jusqu'aux astres.
 *
 * Manette : viser, gâchette = choisir / fiche de l'astre visé (en voyage : tenir pour tourner la
 * scène), glisser vers le haut = changer de vue, glisser à gauche / à droite = régler le nord,
 * Retour = menu (appui long : quitter), Home = recentrer. Sans manette : le regard vise, tape
 * sur le casque = gâchette, mêmes glissements sur le pavé du casque.
 */
public class StarActivity extends Activity implements StarScene.Listener, GearVrController.Listener,
        ControllerEvents.Handler, HeadsetPad.Listener, OptionsPanel.Listener, SensorEventListener {
    private static final int ACCENT = Color.rgb(140, 190, 255);
    /** Directions dans les textes (français) et lettres posées sur l'horizon. */
    private static final String[] CARDINALS = {"N", "NE", "E", "SE", "S", "SO", "O", "NO"};
    private static final String[] HORIZON_LETTERS = {"N", "NE", "E", "SE", "S", "SW", "W", "NW"};
    private static final String[] CONST_NAMES = {"Non", "Oui, toutes", "Oui, visée"};

    private final Handler ui = new Handler(Looper.getMainLooper());
    private VrView vrView;
    private StarScene scene;
    private GearVrController controller;
    private final ControllerEvents events = new ControllerEvents(this);
    private final HeadsetPad headsetPad = new HeadsetPad(this);
    private SharedPreferences prefs;
    private SensorManager sensors;
    private final float[] rotMatrix = new float[9];

    private final MessagePanel menu = new MessagePanel(1400, 1500, 46);
    private static final int O_VIEW = 0, O_CONST = 1, O_CONST_LIGHT = 2, O_GROUND = 3, O_COMPASS = 4,
            O_NORTH = 5, O_BLACK_HOLE = 6, O_ECLIPTIC = 7, O_SHOWERS = 8, O_NIGHT = 9, O_LIMIT = 10, O_SPIN = 11;
    private final OptionsPanel options = new OptionsPanel(this, "Vue d'observation", "Constellations",
            "Luminosité des lignes", "Sol (VR)", "Boussole", "Réglage fin du nord", "Trou noir", "Écliptique", "Étoiles filantes", "Mode nuit (rouge)", "Étoiles visibles (magnitude)", "Étalonner sur un tour");
    private final DestPanel dests = new DestPanel();
    private final MessagePanel info = new MessagePanel(1400, 1500, 52);
    private final LabelPanel label = new LabelPanel();
    private final LabelPanel hint = new LabelPanel(1800);
    /** Menu : accueil, ou menu de l'observation (Retour pendant l'observation). */
    private boolean observeMenu;
    private boolean triggerOnMenu;
    /** Fiche ouverte en observation : astre que l'on peut rejoindre en voyage (index de destination), ou -1. */

    /** Calibration en cours : la prochaine gâchette indique où est le pôle céleste réel. */
    private boolean calibrating;
    /** Étalonnage sur un tour : 0 = non, 1 = premier repère, 2 = on tourne ; anneau au centre pour viser. */
    private int spin;
    private long pressedAt;
    private String spinText;
    private final GuidePanel aimRing = new GuidePanel(true);
    /** Calibration sur le nord approximatif (sinon sur le pôle céleste). */
    private boolean calibrateNorth;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON | WindowManager.LayoutParams.FLAG_FULLSCREEN);
        VrPermissions.check(this);
        prefs = PreferenceManager.getDefaultSharedPreferences(this);
        VrSettings settings = VrSettings.load(this);
        controller = new GearVrController(this);
        controller.applySettings(settings);
        controller.setListener(this);
        scene = new StarScene(controller, this);
        scene.setPassthrough(new PassthroughLayer(this), settings);
        scene.setContext(this);
        sensors = (SensorManager) getSystemService(SENSOR_SERVICE);
        List<String> perms = new ArrayList<>();
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            perms.add(Manifest.permission.CAMERA);
        }
        if (checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            perms.add(Manifest.permission.ACCESS_COARSE_LOCATION);
        }
        if (!perms.isEmpty()) {
            requestPermissions(perms.toArray(new String[0]), 7);
        }
        loadLocation();
        applyOptions();

        menu.setPlacement(1.4f, 2.2f, 0.05f);
        scene.addPanel(menu, false);
        options.setPlacement(1.5f, 2.1f, 0.05f);
        options.setVisible(false);
        scene.addPanel(options, false);
        dests.setPlacement(1.7f, 2.2f, 0.05f);
        dests.setVisible(false);
        scene.addPanel(dests, false);
        info.setPlacement(1.25f, 2.2f, 0.05f);
        info.yawDeg = 42;
        info.setClosable(true);
        info.setVisible(false);
        scene.addPanel(info, false);
        label.setPlacement(0.9f, 2.0f, 0.42f);
        label.setVisible(false);
        scene.addPanel(label, true);
        hint.setPlacement(1.8f, 2.0f, -0.55f);
        hint.setVisible(false);
        scene.addPanel(hint, true);
        aimRing.setPlacement(0.06f, 2f, 0);
        aimRing.setVisible(false);
        scene.addPanel(aimRing, true);
        scene.heading.inHeadset();
        scene.heading.setScale(prefs.getFloat("star_scale", 0));
        scene.addCardinals(HORIZON_LETTERS);
        tourPanel.setPlacement(1.7f, 2.2f, 0.05f);
        tourPanel.setVisible(false);
        scene.addPanel(tourPanel, false);

        vrView = new VrView(this, scene, settings);
        setContentView(vrView);
        vrView.setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN);
        showMenu();
        if (org.opengvr.core.DebugMode.on(this) && getIntent().hasExtra("observe")) {
            // Essai à distance : observation directe dans la vue donnée
            int v = getIntent().getIntExtra("observe", 0);
            prefs.edit().putInt("star_view", v).apply();
            applyOptions();
            startObserve();
        }
        if (org.opengvr.core.DebugMode.on(this) && getIntent().hasExtra("search")) {
            // Essai à distance : comme si l'on avait dit ce nom
            String q = getIntent().getStringExtra("search");
            ui.postDelayed(() -> voiceResult(java.util.Collections.singletonList(q)), 7000);
        }
        if (org.opengvr.core.DebugMode.on(this) && getIntent().hasExtra("tour")) {
            ui.postDelayed(this::showTour, 7000);
        }
        if (org.opengvr.core.DebugMode.on(this) && getIntent().hasExtra("visit")) {
            int d = getIntent().getIntExtra("visit", 0);
            hideMenus();
            scene.post(() -> scene.travelTo(d));
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        vrView.onResume();
        scene.resumeHeading();
        stopSpin();
        controller.connect();
        Sensor rv = sensors.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR);
        if (rv != null) {
            sensors.registerListener(this, rv, SensorManager.SENSOR_DELAY_GAME);
        }
        loadLocation();
        ui.post(refresh);
    }

    @Override
    protected void onPause() {
        scene.releaseCamera();
        sensors.unregisterListener(this);
        ui.removeCallbacks(refresh);
        controller.disconnect();
        vrView.onPause();
        super.onPause();
    }

    private final Runnable refresh = new Runnable() {
        @Override
        public void run() {
            String t = scene.aimLabel;
            String target = scene.targetName;
            if (target != null && scene.getState() == StarScene.OBSERVE) {
                // Astre recherché : son nom et l'écart restant, jusqu'à ce qu'on le regarde
                t = scene.targetCentered ? "🎯 " + target : "› " + target + " · " + Math.round(scene.targetOff) + "°";
            }
            boolean show = t != null && !t.isEmpty() && !info.isVisible() && !options.isVisible() && !menu.isVisible()
                    && !tourPanel.isVisible();
            label.setVisible(show);
            if (show) {
                label.setText(t);
            }
            if (spin == 2) {
                String s = Turn.progressText(scene.spinProgress(), "point") + (scene.spinProgress() < Turn.ENOUGH ? "" : ", puis gâchette");
                if (!s.equals(spinText)) {
                    spinText = s;
                    hint.setText(s);
                    hint.setVisible(true);
                }
            }
            ui.postDelayed(this, 60);
        }
    };

    // --- Lieu et boussole ---

    /** Dernière position connue du téléphone (réseau ou GPS), sinon la dernière enregistrée. */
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
        // Regard = -z du téléphone (l'écran fait face aux yeux) ; azimut depuis le nord magnétique
        float east = -rotMatrix[2], north = -rotMatrix[5];
        if (east * east + north * north > 0.04f) {
            scene.compassAzimuth = (float) Math.toDegrees(Math.atan2(east, north));
            scene.compassTimeMs = SystemClock.uptimeMillis();
        }
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {
    }

    // --- Réglages ---

    private int pref(String key, int def) {
        return prefs.getInt(key, def);
    }

    private void applyOptions() {
        int v = Math.max(0, Math.min(2, pref("star_view", 0)));
        int cm = pref("star_constellations", 1), cl = pref("star_const_light", 60);
        boolean ground = pref("star_ground", 1) == 1, compass = pref("star_compass", 1) == 1;
        float exact = north();
        int north = Math.round(exact);
        scene.viewMode = v;
        scene.constellationMode = cm;
        scene.constellationLight = cl / 100f;
        scene.showGround = ground;
        scene.showEcliptic = pref("star_ecliptic", 1) == 1;
        scene.showerMode = pref("star_showers", 1);
        scene.nightMode = pref("star_night", 0) == 1;
        options.setValue(O_NIGHT, scene.nightMode ? "Oui" : "Non", -1);
        int li = StarScene.limitIndex(pref("star_limit", 60));
        scene.starLimit = StarScene.LIMITS[li] / 10f;
        options.setValue(O_LIMIT, StarScene.LIMIT_NAMES[li].replace(" (heure et Lune)", ""), -1);
        options.setValue(O_SHOWERS, new String[]{"Masquées", "Actives", "Toutes"}[scene.showerMode], -1);
        options.setValue(O_ECLIPTIC, scene.showEcliptic ? "Oui" : "Non", -1);
        scene.compassOn = compass;
        scene.manualYaw = exact;
        options.setValue(O_SPIN, Turn.value(scene.heading.scale()), -1);
        scene.blackHoleEnhanced = pref("star_black_hole", 1) == 1;
        options.setValue(O_VIEW, StarScene.VIEW_NAMES[v], -1);
        options.setValue(O_CONST, CONST_NAMES[cm], -1);
        options.setValue(O_CONST_LIGHT, cl + " %", cl / 100f);
        options.setValue(O_GROUND, ground ? "Oui" : "Non", -1);
        options.setValue(O_COMPASS, compass ? "Automatique" : "Figée", -1);
        options.setValue(O_NORTH, (north > 0 ? "+" : "") + north + "°", -1);
        options.setValue(O_BLACK_HOLE, scene.blackHoleEnhanced ? "Amélioré" : "Simple", -1);
    }

    @Override
    public void onOption(int row, int dir) {
        switch (row) {
            case O_VIEW:
                prefs.edit().putInt("star_view", (pref("star_view", 0) + dir + 3) % 3).apply();
                break;
            case O_CONST:
                prefs.edit().putInt("star_constellations", (pref("star_constellations", 1) + dir + 3) % 3).apply();
                break;
            case O_CONST_LIGHT:
                prefs.edit().putInt("star_const_light", Math.max(10, Math.min(100, pref("star_const_light", 60) + dir * 10))).apply();
                break;
            case O_GROUND:
                prefs.edit().putInt("star_ground", 1 - pref("star_ground", 1)).apply();
                break;
            case O_COMPASS:
                prefs.edit().putInt("star_compass", 1 - pref("star_compass", 1)).apply();
                break;
            case O_NORTH:
                setNorth(north() + dir * 2);
                break;
            case O_SPIN:
                startSpin();
                return;
            case O_LIMIT: {
                int n = StarScene.LIMITS.length, k = (StarScene.limitIndex(pref("star_limit", 60)) + dir + n) % n;
                prefs.edit().putInt("star_limit", StarScene.LIMITS[k]).apply();
                break;
            }
            case O_NIGHT:
                prefs.edit().putInt("star_night", 1 - pref("star_night", 0)).apply();
                break;
            case O_SHOWERS:
                prefs.edit().putInt("star_showers", (pref("star_showers", 1) + dir + 3) % 3).apply();
                break;
            case O_ECLIPTIC:
                prefs.edit().putInt("star_ecliptic", 1 - pref("star_ecliptic", 1)).apply();
                break;
            default:
                prefs.edit().putInt("star_black_hole", 1 - pref("star_black_hole", 1)).apply();
                break;
        }
        applyOptions();
    }

    @Override
    public void onOptionsClose() {
        options.setVisible(false);
        if (scene.getState() == StarScene.HOME) {
            showMenu();
        }
    }

    private void openOptions() {
        hideMenus();
        applyOptions();
        options.setVisible(true);
    }

    // --- Écrans ---

    private void recenter() {
        vrView.getTracker().recenter();
        controller.recenter();
    }

    private void hideMenus() {
        tourPanel.setVisible(false);
        menu.setVisible(false);
        options.setVisible(false);
        dests.setVisible(false);
        info.setVisible(false);
    }

    private void showMenu() {
        hideMenus();
        observeMenu = false;
        menu.show("✦ StarGVR", ACCENT, new String[]{
                        "Le ciel en temps réel autour de vous, et le voyage jusqu'aux astres.",
                        String.format(Locale.FRANCE, "Lieu : %.2f°, %.2f°", scene.latitude, scene.longitude),
                        "Étoiles : d3-celestial (BSD) · textures : Solar System Scope (CC BY 4.0), NASA, USGS"},
                "🔭 Observer le ciel", "🚀 Voyage dans l'espace", "⚙ Réglages", "✕ Quitter");
        recenter();
    }

    private void showObserveMenu() {
        hideMenus();
        observeMenu = true;
        menu.show("🔭 Observation", ACCENT, new String[]{
                        "Vue : " + StarScene.VIEW_NAMES[scene.viewMode] + " · gâchette : fiche de l'astre visé.",
                        "Glisser vers le haut : vue · vers le bas : recherche vocale · à gauche / à droite : nord."},
                "▶ Reprendre", "🌟 Visite guidée", "🎤 Rechercher un astre (voix)", "👁 Changer de vue",
                "🧭 Calibrer sur l'étoile Polaire", "🧭 Calibrer en visant le nord (approximatif)", "⚙ Réglages",
                "⌂ Menu principal");
    }

    private void startObserve() {
        hideMenus();
        scene.post(scene::startObserve);
        showHint("Glissez vers le haut pour changer de vue · Retour : menu");
    }

    private void startCalibration(boolean north) {
        hideMenus();
        calibrating = true;
        calibrateNorth = north;
        ui.removeCallbacks(hideHint);
        if (north) {
            // Sans étoile visible : on vise le nord à l'horizon (repère connu, boussole d'un autre appareil...)
            hint.setText("Visez le nord, à l'horizon, puis gâchette · Retour : annuler");
            hint.setVisible(true);
            return;
        }
        hint.setText(scene.latitude >= 0
                ? "Visez l'étoile Polaire réelle (vue AR) puis gâchette · Retour : annuler"
                : "Visez le pôle Sud céleste réel puis gâchette · Retour : annuler");
        hint.setVisible(true);
        if (scene.viewMode == StarScene.VIEW_VR) {
            // Il faut voir le vrai ciel : passage à la caméra avec superposition
            prefs.edit().putInt("star_view", StarScene.VIEW_AR_OVERLAY).apply();
            applyOptions();
        }
    }

    /** Réglage fin du nord (degrés) ; l'ancienne valeur entière sert de départ. */
    private float north() {
        return prefs.getFloat("star_north_f", pref("star_north", 0));
    }

    private void setNorth(float v) {
        prefs.edit().putFloat("star_north_f", Math.max(-180, Math.min(180, v))).apply();
    }

    // --- Étalonnage sur un tour (facultatif) ---

    private void startSpin() {
        if (scene.getState() != StarScene.OBSERVE) {
            startObserve();
        }
        hideMenus();
        options.setVisible(false);
        if (scene.viewMode == StarScene.VIEW_VR) {
            prefs.edit().putInt("star_view", StarScene.VIEW_AR_OVERLAY).apply();
            applyOptions();
        }
        spin = 1;
        aimRing.setVisible(true);
        ui.removeCallbacks(hideHint);
        hint.setText("Mettez l'anneau sur un point réel, fixe et lointain, puis gâchette · Retour : annuler");
        hint.setVisible(true);
    }

    private void stopSpin() {
        spin = 0;
        aimRing.setVisible(false);
    }

    private void spinStep(long pressed) {
        scene.post(() -> {
            if (spin == 1) {
                scene.beginSpin(pressed);
                spinText = "Point enregistré. Faites un tour complet sur vous-même";
                spin = 2;
                ui.post(() -> hint.setText(spinText));
            } else if (spin == 2 && scene.spinProgress() >= Turn.ENOUGH) {
                int k = scene.validateSpin(pressed);
                String r = Turn.text(k, scene.heading.scale(), "point");
                if (k == Turn.DONE || k == Turn.WRONG_PLACE) {
                    if (k == Turn.DONE) {
                        prefs.edit().putFloat("star_scale", (float) scene.heading.scale()).apply();
                    }
                    spin = 0;
                    ui.post(() -> {
                        stopSpin();
                        applyOptions();
                        showHint(r);
                    });
                } else {
                    spinText = r;
                    ui.post(() -> hint.setText(r));
                }
            }
        });
    }

    private void finishCalibration() {
        calibrating = false;
        scene.post(() -> {
            float yaw = calibrateNorth ? scene.calibrateOnNorth() : scene.calibrateOnPole();
            ui.post(() -> {
                setNorth(yaw);
                applyOptions();
                showHint("Nord calibré (réglage fin : " + (yaw > 0 ? "+" : "") + Math.round(yaw) + "°)");
            });
        });
    }

    private void showHint(String text) {
        hint.setText(text);
        hint.setVisible(true);
        ui.removeCallbacks(hideHint);
        ui.postDelayed(hideHint, 5000);
    }

    private final Runnable hideHint = () -> hint.setVisible(false);

    private void cycleView() {
        prefs.edit().putInt("star_view", (pref("star_view", 0) + 1) % 3).apply();
        applyOptions();
        showHint("Vue : " + StarScene.VIEW_NAMES[scene.viewMode]);
    }

    private void nudgeNorth(int deg) {
        setNorth(north() + deg);
        applyOptions();
        showHint("Nord réglé de " + (scene.manualYaw > 0 ? "+" : "") + (int) scene.manualYaw + "°");
    }

    private void showDestinations() {
        hideMenus();
        dests.showTab(dests.starsTab());
        recenter();
    }

    /** Actions des boutons de la fiche ouverte (dans l'ordre des boutons). */
    private final List<Runnable> infoActions = new ArrayList<>();

    private void showInfo(String title, List<String> lines, List<String> buttons, List<Runnable> actions) {
        infoActions.clear();
        infoActions.addAll(actions);
        info.show(title, ACCENT, lines.toArray(new String[0]), buttons.toArray(new String[0]));
    }

    /** Fiche de la destination du voyage. */
    private void showVisitInfo() {
        Destinations.Dest d = Destinations.ALL[scene.destination];
        List<String> lines = new ArrayList<>();
        lines.add(d.distance.substring(0, 1).toUpperCase() + d.distance.substring(1) + ".");
        java.util.Collections.addAll(lines, d.facts);
        List<String> b = new ArrayList<>();
        List<Runnable> a = new ArrayList<>();
        b.add("◀ Autres destinations");
        a.add(() -> scene.post(scene::startVisit));
        b.add("🔭 Retour à l'observation");
        a.add(this::startObserve);
        b.add("⌂ Menu principal");
        a.add(() -> scene.post(scene::toHome));
        showInfo(d.name, lines, b, a);
    }

    private static String cardinal(float az) {
        return CARDINALS[(int) Math.floor(((az + 22.5f) % 360) / 45)];
    }

    private static String fmt(double v, int decimals) {
        return String.format(Locale.FRANCE, "%." + decimals + "f", v);
    }

    // Objet affiché dans la fiche d'observation (et recherché)
    private static final int K_NONE = SkyGuide.K_NONE, K_BODY = SkyGuide.K_BODY, K_STAR = SkyGuide.K_STAR,
            K_CONST = SkyGuide.K_CONST, K_DSO = SkyGuide.K_DSO;

    /** Fiche de ce que l'on vise pendant l'observation. */
    private void showObserveInfo() {
        if (scene.aimedBody >= 0) {
            showObjectInfo(K_BODY, scene.aimedBody, null, false);
        } else if (scene.aimedDso >= 0) {
            showObjectInfo(K_DSO, scene.aimedDso, null, false);
        } else if (scene.aimedShower >= 0) {
            showObjectInfo(SkyGuide.K_SHOWER, scene.aimedShower, null, false);
        } else if (scene.aimedStar != null) {
            showObjectInfo(K_STAR, 0, scene.aimedStar, false);
        } else if (scene.aimedConstellation >= 0) {
            showObjectInfo(K_CONST, scene.aimedConstellation, null, false);
        } else {
            List<String> lines = new ArrayList<>();
            lines.add("Hauteur " + Math.round(scene.aimAlt) + "° · direction " + cardinal(scene.aimAz) + ".");
            lines.add("Visez une étoile, une planète ou une constellation, puis appuyez sur la gâchette.");
            lines.add("Glisser vers le bas : recherche vocale d'un astre.");
            List<String> b = new ArrayList<>();
            List<Runnable> a = new ArrayList<>();
            b.add("🌟 Visite guidée");
            a.add(this::showTour);
            b.add("▶ Continuer l'observation");
            a.add(() -> { });
            showInfo("Ciel", lines, b, a);
        }
    }

    /**
     * Fiche d'un objet : position, éclat, conseil d'observation, page Wikipédia ; guide = l'objet
     * vient d'être recherché (voix ou visite guidée) : le chevron mène jusqu'à lui.
     */
    private void showObjectInfo(int kind, int index, SkyInfo.Star star, boolean guide) {
        SkyGuide.Sheet sh = SkyGuide.sheet(scene, kind, index, star);
        String title = sh.title, wiki = sh.wiki;
        int travel = sh.travel;
        float[] dir = sh.dir;
        List<String> lines = sh.lines;
        if (guide) {
            scene.setTarget(title, kind == K_BODY ? index : -1, kind == K_BODY ? null : dir);
        }
        List<String> b = new ArrayList<>();
        List<Runnable> a = new ArrayList<>();
        if (!guide) {
            b.add("🎯 Me guider vers " + title);
            String t = title;
            int k = kind, idx = index;
            a.add(() -> scene.setTarget(t, k == K_BODY ? idx : -1, k == K_BODY ? null : dir));
        }
        if (tourIndex >= 0 && tourIndex + 1 < tour.size()) {
            b.add("▶ Suivant de la visite (" + (tourIndex + 2) + "/" + tour.size() + ")");
            a.add(() -> startTourItem(tourIndex + 1));
        }
        String w = wiki;
        b.add("📖 Page Wikipédia (WebGVR)");
        a.add(() -> openWeb(w));
        if (travel >= 0) {
            b.add("🚀 Voyager vers " + Destinations.ALL[travel].name);
            int d = travel;
            a.add(() -> scene.post(() -> scene.travelTo(d)));
        }
        if (guide || scene.targetName != null) {
            b.add("✕ Arrêter le guidage");
            a.add(() -> {
                scene.clearTarget();
                tourIndex = -1;
            });
        }
        b.add("▶ Continuer l'observation");
        a.add(() -> { });
        showInfo(title, lines, b, a);
    }

    /** Ouvre une page dans WebGVR (dans le casque), sinon dans le navigateur du téléphone. */
    private void openWeb(String url) {
        android.content.Intent i = new android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url));
        for (String pkg : VrSettings.variants(this, "org.opengvr.web")) {
            if (getPackageManager().getLaunchIntentForPackage(pkg) != null) {
                i.setPackage(pkg);
                break;
            }
        }
        try {
            startActivity(i);
        } catch (Exception e) {
            showHint("Page : " + url);
        }
    }

    // --- Recherche vocale ---

    private android.speech.SpeechRecognizer recognizer;

    /** Écoute un nom d'astre (reconnaissance vocale d'Android, sans fenêtre : invisible dans le casque). */
    private void startVoiceSearch() {
        if (scene.getState() != StarScene.OBSERVE) {
            return;
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 8);
            showHint("Autorisez le micro (hors du casque) puis réessayez");
            return;
        }
        if (!android.speech.SpeechRecognizer.isRecognitionAvailable(this)) {
            showHint("Reconnaissance vocale indisponible sur ce téléphone");
            return;
        }
        if (recognizer == null) {
            recognizer = android.speech.SpeechRecognizer.createSpeechRecognizer(this);
            recognizer.setRecognitionListener(new android.speech.RecognitionListener() {
                @Override
                public void onResults(Bundle results) {
                    List<String> r = results.getStringArrayList(android.speech.SpeechRecognizer.RESULTS_RECOGNITION);
                    voiceResult(r);
                }

                @Override
                public void onError(int error) {
                    showHint(error == android.speech.SpeechRecognizer.ERROR_NO_MATCH
                            || error == android.speech.SpeechRecognizer.ERROR_SPEECH_TIMEOUT
                            ? "Je n'ai pas compris : glissez vers le bas pour réessayer"
                            : "Reconnaissance vocale impossible (erreur " + error + ")");
                }

                @Override
                public void onReadyForSpeech(Bundle params) {
                    ui.removeCallbacks(hideHint);
                    hint.setText("🎤 Dites le nom d'un astre…");
                    hint.setVisible(true);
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
        android.content.Intent i = new android.content.Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        i.putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        i.putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE, "fr-FR");
        i.putExtra(android.speech.RecognizerIntent.EXTRA_MAX_RESULTS, 5);
        i.putExtra(android.speech.RecognizerIntent.EXTRA_PREFER_OFFLINE, true);
        recognizer.startListening(i);
    }

    private void voiceResult(List<String> results) {
        if (results == null || results.isEmpty()) {
            showHint("Je n'ai pas compris : glissez vers le bas pour réessayer");
            return;
        }
        SkyGuide.Hit h = SkyGuide.search(scene, results);
        if (h == null) {
            showHint("« " + results.get(0) + " » : astre introuvable");
            return;
        }
        tourIndex = -1;
        showObjectInfo(h.kind, h.index, h.star, true);
        showHint("« " + results.get(0) + " » : suivez le chevron");
    }

    // --- Visite guidée ---

    private final List<SkyGuide.TourItem> tour = new ArrayList<>();
    private int tourIndex = -1;
    private final TourPanel tourPanel = new TourPanel();

    /** Liste les plus beaux objets au-dessus de l'horizon maintenant, du plus spectaculaire au moins. */
    private void showTour() {
        scene.refreshSky();
        hideMenus();
        tour.clear();
        tour.addAll(SkyGuide.tour(scene));
        List<String> labels = new ArrayList<>();
        for (SkyGuide.TourItem t : tour) {
            labels.add(t.label);
        }
        String sub = SkyGuide.tourSubtitle(scene, tour);
        tourPanel.show(sub, labels);
    }

    private void startTourItem(int i) {
        if (i < 0 || i >= tour.size()) {
            return;
        }
        tourIndex = i;
        hideMenus();
        SkyGuide.TourItem t = tour.get(i);
        showObjectInfo(t.kind, t.index, null, true);
        showHint("Suivez le chevron jusqu'à " + t.name);
    }


    @Override
    public void onStateChanged(int state) {
        ui.post(() -> {
            switch (state) {
                case StarScene.HOME:
                    showMenu();
                    break;
                case StarScene.VISIT_MENU:
                    showDestinations();
                    break;
                case StarScene.TRAVEL:
                case StarScene.OBSERVE:
                    hideMenus();
                    break;
                default:
                    break;
            }
        });
    }

    @Override
    public void onArrival(Destinations.Dest d) {
        ui.post(this::showVisitInfo);
    }

    private void menuButton(int b) {
        if (observeMenu) {
            if (b == 0) {
                hideMenus();
            } else if (b == 1) {
                showTour();
            } else if (b == 2) {
                hideMenus();
                startVoiceSearch();
            } else if (b == 3) {
                hideMenus();
                cycleView();
            } else if (b == 4) {
                startCalibration(false);
            } else if (b == 5) {
                startCalibration(true);
            } else if (b == 6) {
                openOptions();
            } else {
                scene.post(scene::toHome);
            }
            return;
        }
        if (b == 0) {
            startObserve();
        } else if (b == 1) {
            hideMenus();
            scene.post(scene::startVisit);
        } else if (b == 2) {
            openOptions();
        } else {
            finish();
        }
    }

    private void back(boolean longPress) {
        if (longPress) {
            finish();
            return;
        }
        int s = scene.getState();
        if (spin > 0) {
            stopSpin();
            showHint("Étalonnage annulé");
        } else if (calibrating) {
            calibrating = false;
            showHint("Calibration annulée");
        } else if (options.isVisible()) {
            onOptionsClose();
        } else if (info.isVisible()) {
            info.setVisible(false);
        } else if (s == StarScene.OBSERVE) {
            if (menu.isVisible()) {
                hideMenus();
            } else {
                showObserveMenu();
            }
        } else if (s == StarScene.VISIT) {
            scene.post(scene::startVisit);
        } else if (s == StarScene.VISIT_MENU || s == StarScene.TRAVEL) {
            scene.post(scene::toHome);
        } else {
            finish();
        }
    }

    /** Gâchette (ou tape) : bouton visé, sinon action de la scène. */
    private void pressDown() {
        pressedAt = SystemClock.uptimeMillis();
        UiPanel p = scene.getPointerPanel();
        if ((p == menu && menu.isVisible()) || (p == options && options.isVisible())
                || (p == dests && dests.isVisible()) || (p == info && info.isVisible())
                || (p == tourPanel && tourPanel.isVisible())) {
            triggerOnMenu = true;
        } else {
            triggerOnMenu = false;
            scene.setTrigger(true);
        }
    }

    private void pressUp() {
        scene.setTrigger(false);
        int s = scene.getState();
        if (!triggerOnMenu) {
            if (s == StarScene.VISIT && !info.isVisible() && scene.grabAmount() < 3) {
                showVisitInfo();
            } else if (s == StarScene.OBSERVE && spin > 0) {
                spinStep(pressedAt);
            } else if (s == StarScene.OBSERVE && calibrating) {
                finishCalibration();
            } else if (s == StarScene.OBSERVE && !menu.isVisible() && !options.isVisible()) {
                showObserveInfo();
            }
            return;
        }
        triggerOnMenu = false;
        UiPanel p = scene.getPointerPanel();
        int b = scene.getPointerButton();
        if (b == UiPanel.NONE) {
            return;
        }
        if (p == menu) {
            menuButton(b);
        } else if (p == options) {
            options.press(b);
        } else if (p == dests) {
            if (b == DestPanel.ID_TAB_SOLAR || b == DestPanel.ID_TAB_STARS) {
                dests.showTab(b == DestPanel.ID_TAB_STARS);
            } else if (b == DestPanel.ID_MENU) {
                scene.post(scene::toHome);
            } else {
                hideMenus();
                scene.post(() -> scene.travelTo(b));
            }
        } else if (p == info) {
            info.setVisible(false);
            if (b != MessagePanel.ID_CLOSE && b < infoActions.size()) {
                infoActions.get(b).run();
            }
        } else if (p == tourPanel) {
            tourPanel.setVisible(false);
            if (b != TourPanel.ID_CLOSE) {
                startTourItem(b);
            }
        }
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
        if (button == GearVrController.BTN_TRIGGER || button == GearVrController.BTN_TOUCHPAD) {
            ui.post(this::pressDown);
        }
    }

    @Override
    public void onButtonUp(int button, boolean longPress) {
        ui.post(() -> {
            switch (button) {
                case GearVrController.BTN_TRIGGER:
                case GearVrController.BTN_TOUCHPAD:
                    pressUp();
                    break;
                case GearVrController.BTN_BACK:
                    if (!longPress) {
                        back(false);
                    }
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
        ui.post(() -> swipe(direction == ControllerEvents.SWIPE_UP ? 0 : direction == ControllerEvents.SWIPE_LEFT ? -1
                : direction == ControllerEvents.SWIPE_RIGHT ? 1 : 2));
    }

    /** Glissement : 0 haut (vue), -1 / 1 gauche / droite (nord), 2 bas (recherche vocale). */
    private void swipe(int what) {
        if (scene.getState() != StarScene.OBSERVE || menu.isVisible() || options.isVisible()) {
            return;
        }
        if (what == 0) {
            cycleView();
        } else if (what == 2) {
            startVoiceSearch();
        } else if (what == -1) {
            nudgeNorth(-2);
        } else if (what == 1) {
            nudgeNorth(2);
        }
    }

    // --- Casque ---

    @Override
    public void onHeadsetTap() {
        ui.post(() -> {
            pressDown();
            ui.postDelayed(this::pressUp, 90);
        });
    }

    @Override
    public void onHeadsetSwipe(int direction) {
        ui.post(() -> swipe(direction == HeadsetPad.SWIPE_UP ? 0 : direction == HeadsetPad.SWIPE_FORWARD ? 1
                : direction == HeadsetPad.SWIPE_BACKWARD ? -1 : 2));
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
