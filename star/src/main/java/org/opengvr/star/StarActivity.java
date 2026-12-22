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

    private final MessagePanel menu = new MessagePanel(1400, 1150, 46);
    private static final int O_VIEW = 0, O_CONST = 1, O_CONST_LIGHT = 2, O_GROUND = 3, O_COMPASS = 4,
            O_NORTH = 5, O_BLACK_HOLE = 6;
    private final OptionsPanel options = new OptionsPanel(this, "Vue d'observation", "Constellations",
            "Luminosité des lignes", "Sol (VR)", "Boussole", "Réglage fin du nord", "Trou noir");
    private final DestPanel dests = new DestPanel();
    private final MessagePanel info = new MessagePanel(1400, 1150, 58);
    private final LabelPanel label = new LabelPanel();
    private final LabelPanel hint = new LabelPanel();
    /** Menu : accueil, ou menu de l'observation (Retour pendant l'observation). */
    private boolean observeMenu;
    private boolean triggerOnMenu;
    /** Fiche ouverte en observation : astre que l'on peut rejoindre en voyage (index de destination), ou -1. */
    private int infoTravel = -1;
    private boolean infoObserve;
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

        menu.setPlacement(1.5f, 2.2f, 0.05f);
        scene.addPanel(menu, false);
        options.setPlacement(1.5f, 2.1f, 0.05f);
        options.setVisible(false);
        scene.addPanel(options, false);
        dests.setPlacement(1.7f, 2.2f, 0.05f);
        dests.setVisible(false);
        scene.addPanel(dests, false);
        info.setPlacement(1.3f, 2.2f, 0.05f);
        info.yawDeg = 42;
        info.setClosable(true);
        info.setVisible(false);
        scene.addPanel(info, false);
        label.setPlacement(0.9f, 2.0f, 0.42f);
        label.setVisible(false);
        scene.addPanel(label, true);
        hint.setPlacement(1.3f, 2.0f, -0.55f);
        hint.setVisible(false);
        scene.addPanel(hint, true);
        scene.addCardinals(HORIZON_LETTERS);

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
            boolean show = t != null && !t.isEmpty() && !info.isVisible() && !options.isVisible() && !menu.isVisible();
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
                        "Vue : " + StarScene.VIEW_NAMES[scene.viewMode] + ".",
                        "Gâchette : fiche de l'astre visé · glisser vers le haut : changer de vue,",
                        "à gauche / à droite : régler le nord (si les étoiles ne tombent pas juste)."},
                "▶ Reprendre", "👁 Changer de vue", "🧭 Calibrer sur l'étoile Polaire",
                "🧭 Calibrer en visant le nord (approximatif)", "⚙ Réglages", "⌂ Menu principal");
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

    /** Fiche de la destination du voyage. */
    private void showVisitInfo() {
        Destinations.Dest d = Destinations.ALL[scene.destination];
        String[] lines = new String[d.facts.length + 1];
        lines[0] = d.distance.substring(0, 1).toUpperCase() + d.distance.substring(1) + ".";
        System.arraycopy(d.facts, 0, lines, 1, d.facts.length);
        infoObserve = false;
        info.show(d.name, ACCENT, lines, "◀ Autres destinations", "⌂ Menu principal");
    }

    private static String cardinal(float az) {
        return CARDINALS[(int) Math.floor(((az + 22.5f) % 360) / 45)];
    }

    private static String fmt(double v, int decimals) {
        return String.format(Locale.FRANCE, "%." + decimals + "f", v);
    }

    /** Fiche de ce que l'on vise pendant l'observation. */
    private void showObserveInfo() {
        int body = scene.aimedBody;
        SkyInfo.Star star = scene.aimedStar;
        int cons = scene.aimedConstellation;
        String where = "Hauteur " + Math.round(scene.aimAlt) + "° · direction " + cardinal(scene.aimAz)
                + " (" + Math.round(scene.aimAz) + "°)" + (scene.aimAlt < 0 ? " · sous l'horizon" : "");
        List<String> lines = new ArrayList<>();
        String title;
        infoTravel = -1;
        if (body >= 0) {
            Ephemeris e = scene.ephemeris();
            title = Ephemeris.NAMES[body];
            lines.add(where + ".");
            if (body == Ephemeris.MOON) {
                lines.add("Distance : " + fmt(e.distance[body] * 6378, 0) + " km · éclairée à "
                        + Math.round(e.moonPhase * 100) + " %.");
            } else {
                lines.add("Distance : " + fmt(e.distance[body], 2) + " UA (" + fmt(e.distance[body] * 149.6, 0)
                        + " millions de km).");
            }
            if (body != Ephemeris.SUN) {
                lines.add("Magnitude : " + fmt(e.magnitude[body], 1) + ".");
            }
            if (cons >= 0) {
                lines.add("Dans la constellation : " + scene.constellationName(cons) + ".");
            }
            infoTravel = StarScene.destinationOf(title);
            if (infoTravel >= 0) {
                lines.add(Destinations.ALL[infoTravel].facts[0]);
            }
        } else if (star != null) {
            title = star.name;
            lines.add(where + ".");
            lines.add("Magnitude : " + fmt(star.mag, 1) + (star.mag < 1 ? " : une des plus brillantes du ciel." : "."));
            SkyInfo.Constellation c = constellation(star.constellation);
            if (c != null) {
                lines.add("Constellation : " + c.fr + " (" + c.latin + ").");
            }
            infoTravel = StarScene.destinationOf(title);
        } else if (cons >= 0) {
            SkyInfo.Constellation c = cons < scene.skyInfo().constellations.size()
                    ? scene.skyInfo().constellations.get(cons) : null;
            title = scene.constellationName(cons);
            lines.add(where + ".");
            if (c != null) {
                lines.add("Nom latin : " + c.latin + " (génitif : " + c.genitive + ", abréviation " + c.abbr + ").");
                List<SkyInfo.Star> b = scene.skyInfo().brightest(c.abbr, 4);
                if (!b.isEmpty()) {
                    StringBuilder sb = new StringBuilder("Étoiles principales : ");
                    for (int i = 0; i < b.size(); i++) {
                        sb.append(i > 0 ? ", " : "").append(b.get(i).name).append(" (").append(fmt(b.get(i).mag, 1)).append(")");
                    }
                    lines.add(sb.append(".").toString());
                }
            }
        } else {
            title = "Ciel";
            lines.add(where + ".");
            lines.add("Visez une étoile, une planète ou une constellation, puis appuyez sur la gâchette.");
        }
        infoObserve = true;
        if (infoTravel >= 0) {
            info.show(title, ACCENT, lines.toArray(new String[0]), "🚀 Voyager vers " + Destinations.ALL[infoTravel].name,
                    "▶ Continuer l'observation");
        } else {
            info.show(title, ACCENT, lines.toArray(new String[0]), "▶ Continuer l'observation");
        }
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
                hideMenus();
                cycleView();
            } else if (b == 2) {
                startCalibration(false);
            } else if (b == 3) {
                startCalibration(true);
            } else if (b == 4) {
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
                || (p == dests && dests.isVisible()) || (p == info && info.isVisible())) {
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
            if (b == MessagePanel.ID_CLOSE) {
                info.setVisible(false);
            } else if (infoObserve) {
                info.setVisible(false);
                if (b == 0 && infoTravel >= 0) {
                    int d = infoTravel;
                    scene.post(() -> scene.travelTo(d));
                }
            } else if (b == 0) {
                scene.post(scene::startVisit);
            } else {
                scene.post(scene::toHome);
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

    /** Glissement : 0 haut (vue), -1 / 1 gauche / droite (nord), 2 bas (rien). */
    private void swipe(int what) {
        if (scene.getState() != StarScene.OBSERVE || menu.isVisible() || options.isVisible()) {
            return;
        }
        if (what == 0) {
            cycleView();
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
