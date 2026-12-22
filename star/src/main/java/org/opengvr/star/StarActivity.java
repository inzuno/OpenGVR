package org.opengvr.star;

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
            O_NORTH = 5, O_BLACK_HOLE = 6;
    private final OptionsPanel options = new OptionsPanel(this, "Vue d'observation", "Constellations",
            "Luminosité des lignes", "Sol (VR)", "Boussole", "Réglage fin du nord", "Trou noir");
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
        if (BuildConfig.DEBUG && getIntent().hasExtra("observe")) {
            // Essai à distance : observation directe dans la vue donnée
            int v = getIntent().getIntExtra("observe", 0);
            prefs.edit().putInt("star_view", v).apply();
            applyOptions();
            startObserve();
        }
        if (BuildConfig.DEBUG && getIntent().hasExtra("search")) {
            // Essai à distance : comme si l'on avait dit ce nom
            String q = getIntent().getStringExtra("search");
            ui.postDelayed(() -> voiceResult(java.util.Collections.singletonList(q)), 7000);
        }
        if (BuildConfig.DEBUG && getIntent().hasExtra("tour")) {
            ui.postDelayed(this::showTour, 7000);
        }
        if (BuildConfig.DEBUG && getIntent().hasExtra("visit")) {
            int d = getIntent().getIntExtra("visit", 0);
            hideMenus();
            scene.post(() -> scene.travelTo(d));
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        vrView.onResume();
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
        int north = pref("star_north", 0);
        scene.viewMode = v;
        scene.constellationMode = cm;
        scene.constellationLight = cl / 100f;
        scene.showGround = ground;
        scene.compassOn = compass;
        scene.manualYaw = north;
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
                prefs.edit().putInt("star_north", Math.max(-180, Math.min(180, pref("star_north", 0) + dir * 2))).apply();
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

    private void finishCalibration() {
        calibrating = false;
        scene.post(() -> {
            float yaw = calibrateNorth ? scene.calibrateOnNorth() : scene.calibrateOnPole();
            ui.post(() -> {
                prefs.edit().putInt("star_north", Math.round(yaw)).apply();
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
        prefs.edit().putInt("star_north", Math.max(-180, Math.min(180, pref("star_north", 0) + deg))).apply();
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
    private static final int K_NONE = 0, K_BODY = 1, K_STAR = 2, K_CONST = 3, K_DSO = 4;

    /** Fiche de ce que l'on vise pendant l'observation. */
    private void showObserveInfo() {
        if (scene.aimedBody >= 0) {
            showObjectInfo(K_BODY, scene.aimedBody, null, false);
        } else if (scene.aimedDso >= 0) {
            showObjectInfo(K_DSO, scene.aimedDso, null, false);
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

    /** Direction (repère ciel) d'un objet, pour le guidage et sa hauteur. */
    private float[] dirOf(int kind, int index, SkyInfo.Star star) {
        switch (kind) {
            case K_BODY:
                return scene.ephemeris().dir[index].clone();
            case K_STAR:
                return new float[]{star.x, star.y, star.z};
            case K_CONST:
                return scene.skyInfo().constellations.get(index).dir();
            case K_DSO:
                return DeepSky.ALL[index].dir();
            default:
                return null;
        }
    }

    /**
     * Fiche d'un objet : position, éclat, conseil d'observation, page Wikipédia ; guide = l'objet
     * vient d'être recherché (voix ou visite guidée) : le chevron mène jusqu'à lui.
     */
    private void showObjectInfo(int kind, int index, SkyInfo.Star star, boolean guide) {
        float[] dir = dirOf(kind, index, star);
        float[] altAz = scene.localOf(dir);
        String where = "Hauteur " + Math.round(altAz[0]) + "° · direction " + cardinal(altAz[1])
                + " (" + Math.round(altAz[1]) + "°)" + (altAz[0] < 0 ? " · sous l'horizon pour l'instant" : "");
        List<String> lines = new ArrayList<>();
        lines.add(where + ".");
        String title, wiki;
        int travel = -1;
        int cons = scene.constellationAt(dir);
        if (kind == K_BODY) {
            Ephemeris e = scene.ephemeris();
            title = Ephemeris.NAMES[index];
            if (index == Ephemeris.MOON) {
                lines.add("Distance : " + fmt(e.distance[index] * 6378, 0) + " km · éclairée à "
                        + Math.round(e.moonPhase * 100) + " %.");
            } else {
                lines.add("Distance : " + fmt(e.distance[index], 2) + " UA (" + fmt(e.distance[index] * 149.6, 0)
                        + " millions de km)" + (index != Ephemeris.SUN ? " · magnitude " + fmt(e.magnitude[index], 1) : "") + ".");
            }
            if (cons >= 0 && index != Ephemeris.SUN) {
                lines.add("Dans la constellation : " + scene.constellationName(cons) + ".");
            }
            lines.add(DeepSky.bodyAdvice(index));
            travel = StarScene.destinationOf(title);
            wiki = DeepSky.bodyWiki(index);
        } else if (kind == K_DSO) {
            DeepSky.Obj o = DeepSky.ALL[index];
            title = o.name;
            lines.add(o.type + " · magnitude " + fmt(o.mag, 1)
                    + (cons >= 0 ? " · " + scene.constellationName(cons) : "") + ".");
            lines.add(o.advice);
            wiki = o.wiki;
        } else if (kind == K_STAR) {
            title = star.name;
            SkyInfo.Constellation c = constellation(star.constellation);
            lines.add("Étoile de magnitude " + fmt(star.mag, 1)
                    + (c != null ? " · constellation " + c.fr + " (" + c.latin + ")" : "") + ".");
            if (star.mag < 1) {
                lines.add("Une des étoiles les plus brillantes du ciel.");
            }
            travel = StarScene.destinationOf(title);
            wiki = DeepSky.search(title + " étoile");
        } else {
            SkyInfo.Constellation c = scene.skyInfo().constellations.get(index);
            title = c.fr;
            lines.add("Nom latin : " + c.latin + " (génitif : " + c.genitive + ", abréviation " + c.abbr + ").");
            List<SkyInfo.Star> br = scene.skyInfo().brightest(c.abbr, 4);
            if (!br.isEmpty()) {
                StringBuilder sb = new StringBuilder("Étoiles principales : ");
                for (int i = 0; i < br.size(); i++) {
                    sb.append(i > 0 ? ", " : "").append(br.get(i).name).append(" (").append(fmt(br.get(i).mag, 1)).append(")");
                }
                lines.add(sb.append(".").toString());
            }
            wiki = DeepSky.search(c.fr + " constellation");
        }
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

    /** Minuscules, sans accents ni ponctuation, « messier 31 » → « m31 ». */
    static String norm(String t) {
        String n = java.text.Normalizer.normalize(t.toLowerCase(Locale.FRANCE), java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "").replaceAll("[^a-z0-9αβγδεζηθικλμνξοπρστυφχψω ]", " ");
        n = n.replaceAll("\\bmessier\\s*", "m").replaceAll("\\bm\\s+(\\d)", "m$1");
        return n.replaceAll("\\s+", " ").trim();
    }

    private static final java.util.Set<String> FILLERS = new java.util.HashSet<>(java.util.Arrays.asList(
            "le", "la", "les", "l", "de", "du", "des", "d", "un", "une", "etoile", "planete", "constellation",
            "montre", "moi", "trouve", "cherche", "ou", "est", "sont", "voir", "astre"));

    private static String strip(String n) {
        StringBuilder b = new StringBuilder();
        for (String w : n.split(" ")) {
            if (!FILLERS.contains(w)) {
                b.append(b.length() > 0 ? " " : "").append(w);
            }
        }
        return b.toString();
    }

    private static int levenshtein(String a, String b) {
        int[] prev = new int[b.length() + 1], cur = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) {
            prev[j] = j;
        }
        for (int i = 1; i <= a.length(); i++) {
            cur[0] = i;
            for (int j = 1; j <= b.length(); j++) {
                int c = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                cur[j] = Math.min(Math.min(cur[j - 1] + 1, prev[j] + 1), prev[j - 1] + c);
            }
            int[] t = prev;
            prev = cur;
            cur = t;
        }
        return prev[b.length()];
    }

    /** Ressemblance entre ce qui a été dit et un nom (0 = rien à voir). */
    private static int score(String q, String qs, String name) {
        String n = norm(name), ns = strip(n);
        if (n.isEmpty()) {
            return 0;
        }
        if (n.equals(q)) {
            return 100;
        }
        if (!ns.isEmpty() && ns.equals(qs)) {
            return 95;
        }
        if (qs.length() >= 4 && (ns.contains(qs) || (ns.length() >= 4 && qs.contains(ns)))) {
            return 70;
        }
        if (qs.length() >= 4 && !ns.isEmpty()) {
            int d = levenshtein(qs, ns);
            if (d <= Math.max(1, ns.length() / 5)) {
                return 60 - d * 5;
            }
        }
        return 0;
    }

    private void voiceResult(List<String> results) {
        if (results == null || results.isEmpty()) {
            showHint("Je n'ai pas compris : glissez vers le bas pour réessayer");
            return;
        }
        int bestScore = 0, bestKind = K_NONE, bestIndex = -1;
        SkyInfo.Star bestStar = null;
        for (String r : results) {
            String q = norm(r), qs = strip(q);
            for (int i = 0; i < Ephemeris.COUNT; i++) {
                int sc = score(q, qs, Ephemeris.NAMES[i]) + 3;
                if (sc > 3 && sc > bestScore) {
                    bestScore = sc; bestKind = K_BODY; bestIndex = i; bestStar = null;
                }
            }
            for (int i = 0; i < DeepSky.ALL.length; i++) {
                DeepSky.Obj o = DeepSky.ALL[i];
                int sc = Math.max(score(q, qs, o.name), 0) + 2;
                for (String al : o.aliases.split(" ")) {
                    if (al.length() >= 2 && (q.equals(al) || qs.equals(al) || (al.length() >= 3 && qs.contains(al) && al.startsWith("m")))) {
                        sc = Math.max(sc, 90);
                    }
                }
                if (sc > 2 && sc > bestScore) {
                    bestScore = sc; bestKind = K_DSO; bestIndex = i; bestStar = null;
                }
            }
            List<SkyInfo.Constellation> cs = scene.skyInfo().constellations;
            for (int i = 0; i < cs.size(); i++) {
                int sc = Math.max(score(q, qs, cs.get(i).fr), score(q, qs, cs.get(i).latin)) + 1;
                if (sc > 1 && sc > bestScore) {
                    bestScore = sc; bestKind = K_CONST; bestIndex = i; bestStar = null;
                }
            }
            for (SkyInfo.Star st : scene.skyInfo().stars) {
                int sc = score(q, qs, st.name);
                if (sc > bestScore) {
                    bestScore = sc; bestKind = K_STAR; bestStar = st;
                }
            }
        }
        if (bestScore < 50) {
            showHint("« " + results.get(0) + " » : astre introuvable");
            return;
        }
        tourIndex = -1;
        showObjectInfo(bestKind, bestIndex, bestStar, true);
        showHint("« " + results.get(0) + " » : suivez le chevron");
    }

    // --- Visite guidée ---

    private static class TourItem {
        final int kind, index, priority;
        final String name, label;

        TourItem(int kind, int index, int priority, String name, String label) {
            this.kind = kind;
            this.index = index;
            this.priority = priority;
            this.name = name;
            this.label = label;
        }
    }

    private final List<TourItem> tour = new ArrayList<>();
    private int tourIndex = -1;
    private final TourPanel tourPanel = new TourPanel();
    private static final int[] BODY_PRIORITY = {0, 9, 5, 8, 8, 10, 10, 4, 3, 0};

    /** Liste les plus beaux objets au-dessus de l'horizon maintenant, du plus spectaculaire au moins. */
    private void showTour() {
        scene.refreshSky();
        hideMenus();
        tour.clear();
        float sunAlt = scene.localOf(scene.ephemeris().dir[Ephemeris.SUN])[0];
        for (int i = Ephemeris.MOON; i <= Ephemeris.NEPTUNE; i++) {
            float[] la = scene.localOf(scene.ephemeris().dir[i]);
            if (la[0] > (i == Ephemeris.MERCURY ? 4 : 12) && (sunAlt < -4 || i <= Ephemeris.VENUS)) {
                tour.add(new TourItem(K_BODY, i, BODY_PRIORITY[i], Ephemeris.NAMES[i],
                        Ephemeris.NAMES[i] + (i == Ephemeris.MOON ? " · satellite" : " · planète") + " · hauteur " + Math.round(la[0]) + "° " + cardinal(la[1])));
            }
        }
        for (int i = 0; i < DeepSky.ALL.length; i++) {
            DeepSky.Obj o = DeepSky.ALL[i];
            float[] la = scene.localOf(o.dir());
            // Ciel profond : nuit noire (Soleil à -12°), ou au crépuscule pour les plus brillants
            boolean dark = sunAlt < -12 || (sunAlt < -6 && o.mag < 4.5f);
            if (la[0] > 15 && dark) {
                tour.add(new TourItem(K_DSO, i, o.priority, o.name,
                        o.name + " · " + o.type.toLowerCase(Locale.FRANCE) + " · hauteur " + Math.round(la[0]) + "° " + cardinal(la[1])));
            }
        }
        tour.sort((x, y) -> y.priority - x.priority);
        while (tour.size() > 9) {
            tour.remove(tour.size() - 1);
        }
        List<String> labels = new ArrayList<>();
        for (TourItem t : tour) {
            labels.add(t.label);
        }
        String sub = sunAlt > -6 ? "Le ciel est encore clair : seuls les astres brillants sont proposés."
                : tour.isEmpty() ? "Rien de remarquable au-dessus de l'horizon pour l'instant."
                : "Choisissez un objet : un chevron vous guide jusqu'à lui.";
        tourPanel.show(sub, labels);
    }

    private void startTourItem(int i) {
        if (i < 0 || i >= tour.size()) {
            return;
        }
        tourIndex = i;
        hideMenus();
        TourItem t = tour.get(i);
        showObjectInfo(t.kind, t.index, null, true);
        showHint("Suivez le chevron jusqu'à " + t.name);
    }

    private SkyInfo.Constellation constellation(String abbr) {
        for (SkyInfo.Constellation c : scene.skyInfo().constellations) {
            if (c.abbr.equals(abbr)) {
                return c;
            }
        }
        return null;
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
        if (calibrating) {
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
