package org.opengvr.blaster;

import android.app.Activity;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.preference.PreferenceManager;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;

import org.opengvr.core.ControllerEvents;
import org.opengvr.core.ControllerState;
import org.opengvr.core.GearVrController;
import org.opengvr.core.HeadsetPad;
import org.opengvr.core.VrPermissions;
import org.opengvr.core.VrSettings;
import org.opengvr.core.VrView;
import org.opengvr.core.ui.UiPanel;

/**
 * BlasterGVR : défendre le système solaire contre des drones aliens, planète par planète.
 *
 * Manette : viser, gâchette = tirer (maintenir = tir continu), Retour = pause (appui long =
 * quitter), Home = recentrer. Sans manette : viser au regard, tape sur le casque = tirer.
 */
public class BlasterActivity extends Activity implements Game.Listener, GearVrController.Listener,
        ControllerEvents.Handler, HeadsetPad.Listener, OptionsPanel.Listener {
    private static final int ACCENT = Color.rgb(90, 170, 255), DANGER = Color.rgb(255, 90, 80),
            GOLD = Color.rgb(255, 200, 80);

    private final Handler ui = new Handler(Looper.getMainLooper());
    private VrView vrView;
    private Game game;
    private Audio audio;
    private GearVrController controller;
    private final ControllerEvents events = new ControllerEvents(this);
    private final HeadsetPad headsetPad = new HeadsetPad(this);
    private SharedPreferences prefs;

    private final HudPanel hud = new HudPanel();
    private final RadarPanel radar = new RadarPanel();
    private final MessagePanel banner = new MessagePanel();
    private final MessagePanel menu = new MessagePanel();
    // Réglages : volumes, difficulté, bord rouge, constellations
    private static final int O_GUIDE = 0, O_EFFECTS = 1, O_ANNOUNCE = 2, O_DIFF = 3, O_EDGE = 4, O_CONST = 5,
            O_CONST_LIGHT = 6, O_BLACK_HOLE = 7;
    private final OptionsPanel options = new OptionsPanel(this, "Voix de guidage", "Effets (tirs, explosions)",
            "Annonces", "Difficulté", "Bord rouge (alerte)", "Constellations", "Luminosité des lignes", "Trou noir");
    private final DestPanel dests = new DestPanel();
    /** Fiche de la destination : texte plus grand, croix pour la fermer (gâchette : la rouvrir). */
    private final MessagePanel info = new MessagePanel(1400, 1150, 58);
    private final LabelPanel label = new LabelPanel();
    /** Page du menu principal : accueil ou « Jouer ». */
    private boolean playPage;
    private boolean triggerOnMenu;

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
        audio = new Audio(this);
        game = new Game(audio, controller, this);
        game.setPassthrough(new org.opengvr.core.PassthroughLayer(this), settings);
        game.setContext(this);
        if (checkSelfPermission(android.Manifest.permission.CAMERA) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{android.Manifest.permission.CAMERA}, 7);
        }
        // Voix robot de l'assistant : enregistrée une fois, puis prête instantanément
        audio.prepareVoice(Game.allPhrases());
        audio.setGuidePhrases(Game.guidePhrases());
        applyOptions();

        hud.setPlacement(1.5f, 2.0f, -0.66f);
        hud.setVisible(false);
        banner.setPlacement(1.3f, 2.3f, 0.15f);
        banner.setVisible(false);
        menu.setPlacement(1.6f, 2.2f, 0.05f);
        radar.setPlacement(0.55f, 1.9f, -0.12f);
        radar.setVisible(false);
        game.addPanel(hud, true);
        game.addPanel(radar, true);
        game.addPanel(banner, true);
        game.addPanel(menu, false);
        options.setPlacement(1.5f, 2.1f, 0.05f);
        options.setVisible(false);
        game.addPanel(options, false);
        dests.setPlacement(1.7f, 2.2f, 0.05f);
        dests.setVisible(false);
        game.addPanel(dests, false);
        // Fiche de la destination, sur la gauche pour laisser l'astre au centre
        info.setPlacement(1.3f, 2.2f, 0.05f);
        info.yawDeg = 42;
        info.setClosable(true);
        info.setVisible(false);
        game.addPanel(info, false);
        label.setPlacement(0.7f, 2.0f, 0.42f);
        label.setVisible(false);
        game.addPanel(label, true);

        vrView = new VrView(this, game, settings);
        setContentView(vrView);
        vrView.setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN);
        showMenu();
        if (org.opengvr.core.DebugMode.on(this) && getIntent().hasExtra("start_level")) {
            // Essai à distance (version de test) : démarre directement une planète
            start(getIntent().getIntExtra("start_level", 0), true);
        }
        if (org.opengvr.core.DebugMode.on(this) && getIntent().hasExtra("visit")) {
            // Essai à distance : voyage direct vers une destination de la visite
            int d = getIntent().getIntExtra("visit", 0);
            hideMenus();
            game.post(() -> game.travelTo(d));
        }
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
        game.post(game::pause);
        game.releaseCamera();
        ui.removeCallbacks(refresh);
        controller.disconnect();
        vrView.onPause();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        audio.release();
        super.onDestroy();
    }

    private final Runnable refresh = new Runnable() {
        @Override
        public void run() {
            hud.set(game.hud, game.hudHull, game.hudWeapon, game.bossBar, "Classe " + Planets.ALL[game.level].boss,
                    game.stationBar);
            hud.setPad(game.hudShield, game.hudSpecial, game.hudCharge);
            String c = game.constellationName;
            label.setVisible(c != null);
            if (c != null) {
                label.setText(c);
            }
            boolean showRadar = game.radarOn() && game.playing();
            radar.setVisible(showRadar);
            if (showRadar) {
                radar.set(game.radar);
            }
            ui.postDelayed(this, 60);
        }
    };

    // --- Écrans ---

    private int unlocked() {
        return prefs.getInt("blaster_level", 0);
    }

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
        if (playPage) {
            int u = unlocked();
            String[] lines = {"Libérez le système solaire des drones aliens, de Mercure à Neptune.",
                    "Gâchette : tir · pad : pouce posé = radar, clic bas = bouclier, clic haut = tir chargé,"
                            + " glisser vers le haut = frappe",
                    "Meilleur score : " + prefs.getInt("blaster_best", 0)};
            String diff = "Difficulté : " + Game.DIFFICULTIES[game.difficulty] + " ›";
            if (u > 0) {
                menu.show("Jouer", ACCENT, lines, "▶ Continuer : " + Planets.ALL[u].name,
                        "▶ Nouvelle partie (Mercure)", diff, "← Retour");
            } else {
                menu.show("Jouer", ACCENT, lines, "▶ Nouvelle partie", diff, "← Retour");
            }
        } else {
            menu.show("BlasterGVR", ACCENT, new String[]{"Combat dans l'espace et voyage dans le système solaire.",
                            "Textures : Solar System Scope (CC BY 4.0), NASA, USGS · ciel : d3-celestial (BSD)"},
                    "▶ Jouer", "🌌 Visite du système solaire et des étoiles", "⚙ Réglages", "✕ Quitter");
        }
        hud.setVisible(false);
        banner.setVisible(false);
        recenter();
    }

    private void showDestinations() {
        hideMenus();
        hud.setVisible(false);
        banner.setVisible(false);
        dests.showTab(dests.starsTab());
        recenter();
    }

    private void showInfo() {
        Destinations.Dest d = Destinations.ALL[game.destination];
        String[] lines = new String[d.facts.length + 1];
        lines[0] = d.distance.substring(0, 1).toUpperCase() + d.distance.substring(1) + ".";
        System.arraycopy(d.facts, 0, lines, 1, d.facts.length);
        info.show(d.name, Color.rgb(140, 190, 255), lines, "◀ Autres destinations", "⌂ Menu principal");
    }

    @Override
    public void onGameState(int state) {
        ui.post(() -> show(state));
    }

    private void show(int state) {
        Planets.Planet p = Planets.ALL[game.level];
        switch (state) {
            case Game.MENU:
                showMenu();
                break;
            case Game.VISIT_MENU:
                showDestinations();
                break;
            case Game.TRAVEL:
                hideMenus();
                break;
            case Game.VISIT:
                hideMenus();
                showInfo();
                break;
            case Game.INTRO:
                menu.setVisible(false);
                hud.setVisible(true);
                recenter();
                banner.show("Planète " + p.name, ACCENT, new String[]{"Niveau " + (game.level + 1) + " sur "
                        + Planets.ALL.length + " · vaisseau lourd : classe " + p.boss, Planets.HAZARDS[game.level],
                        "Tirez sur les caisses pour changer d'arme."});
                break;
            case Game.PLAY:
            case Game.BOSS:
                menu.setVisible(false);
                banner.setVisible(false);
                hud.setVisible(true);
                break;
            case Game.BOSS_INTRO:
                banner.show("⚠ Vaisseau lourd", DANGER, new String[]{"Classe " + p.boss + " en approche.",
                        "Il " + p.ability + ".", p.tip});
                break;
            case Game.CLEAR: {
                banner.setVisible(false);
                int next = game.level + 1;
                prefs.edit().putInt("blaster_level", Math.max(unlocked(), next)).apply();
                saveBest();
                recenter();
                menu.show(p.name + " libérée !", GOLD, new String[]{"Score : " + game.score,
                        "Prochaine étape : " + Planets.ALL[next].name + "."}, "▶ Cap sur " + Planets.ALL[next].name, "Menu");
                break;
            }
            case Game.OVER:
                banner.setVisible(false);
                saveBest();
                recenter();
                menu.show("Vaisseau détruit", DANGER, new String[]{"Score : " + game.score,
                        "Planète " + p.name + "."}, "↻ Recommencer " + p.name, "Menu");
                break;
            case Game.VICTORY:
                banner.setVisible(false);
                saveBest();
                prefs.edit().putInt("blaster_level", 0).apply();
                recenter();
                menu.show("Victoire !", GOLD, new String[]{"Le système solaire est libéré.",
                        "Score final : " + game.score}, "Menu");
                break;
            case Game.PAUSE:
                recenter();
                menu.show("Pause", ACCENT, new String[]{"Planète " + p.name + " · " + game.score + " pts"},
                        "▶ Reprendre", "⚙ Réglages", "Menu", "✕ Quitter");
                break;
            default:
                break;
        }
    }

    // --- Réglages ---

    private int pref(String key, int def) {
        return prefs.getInt(key, def);
    }

    private static final String[] VOL_KEYS = {"blaster_vol_guide", "blaster_vol_effects", "blaster_vol_announce"};
    private static final String[] CONST_NAMES = {"Non", "Oui, toutes", "Oui, visée"};

    /** Applique les réglages enregistrés au jeu et au son, et met à jour le panneau. */
    private void applyOptions() {
        int g = pref(VOL_KEYS[0], 100), e = pref(VOL_KEYS[1], 100), a = pref(VOL_KEYS[2], 100);
        audio.volGuide = g / 100f;
        audio.volEffects = e / 100f;
        audio.volAnnounce = a / 100f;
        game.difficulty = Math.max(0, Math.min(2, pref("blaster_difficulty", 1)));
        int edge = pref("blaster_edge", 100), cm = pref("blaster_constellations", 0), cl = pref("blaster_const_light", 60);
        game.edgeLight = edge / 100f;
        game.constellationMode = cm;
        game.constellationLight = cl / 100f;
        options.setValue(O_GUIDE, g + " %", g / 100f);
        options.setValue(O_EFFECTS, e + " %", e / 100f);
        options.setValue(O_ANNOUNCE, a + " %", a / 100f);
        options.setValue(O_DIFF, Game.DIFFICULTIES[game.difficulty], -1);
        options.setValue(O_EDGE, edge + " %", edge / 100f);
        options.setValue(O_CONST, CONST_NAMES[cm], -1);
        options.setValue(O_CONST_LIGHT, cl + " %", cl / 100f);
        game.blackHoleEnhanced = pref("blaster_black_hole", 1) == 1;
        options.setValue(O_BLACK_HOLE, game.blackHoleEnhanced ? "Amélioré" : "Simple", -1);
    }

    private void openOptions() {
        hideMenus();
        applyOptions();
        options.setVisible(true);
    }

    private void step(String key, int def, int dir, int stepSize, int min, int max) {
        prefs.edit().putInt(key, Math.max(min, Math.min(max, pref(key, def) + dir * stepSize))).apply();
    }

    @Override
    public void onOption(int row, int dir) {
        switch (row) {
            case O_GUIDE:
            case O_EFFECTS:
            case O_ANNOUNCE:
                step(VOL_KEYS[row], 100, dir, 10, 0, 100);
                break;
            case O_DIFF:
                prefs.edit().putInt("blaster_difficulty", (pref("blaster_difficulty", 1) + dir + 3) % 3).apply();
                break;
            case O_EDGE:
                step("blaster_edge", 100, dir, 10, 0, 100);
                break;
            case O_CONST:
                prefs.edit().putInt("blaster_constellations", (pref("blaster_constellations", 0) + dir + 3) % 3).apply();
                break;
            case O_BLACK_HOLE:
                prefs.edit().putInt("blaster_black_hole", 1 - pref("blaster_black_hole", 1)).apply();
                break;
            default:
                step("blaster_const_light", 60, dir, 10, 10, 100);
                break;
        }
        applyOptions();
        // Échantillon pour entendre le nouveau niveau
        if (row == O_GUIDE) {
            audio.say(Game.V_LEFT, -0.8f, 0, true);
        } else if (row == O_EFFECTS) {
            audio.play(Audio.LASER, 0.3f, false, 0.6f);
        } else if (row == O_ANNOUNCE) {
            audio.say(Game.V_REINF, 0, 0, true);
        }
    }

    @Override
    public void onOptionsClose() {
        options.setVisible(false);
        show(game.getState());   // revient au menu d'où l'on vient
    }

    private void saveBest() {
        if (game.score > prefs.getInt("blaster_best", 0)) {
            prefs.edit().putInt("blaster_best", game.score).apply();
        }
    }

    /** Bouton du menu choisi. */
    private void menuButton(int b) {
        int state = game.getState();
        switch (state) {
            case Game.MENU:
                if (!playPage) {
                    if (b == 0) {
                        playPage = true;
                        showMenu();
                    } else if (b == 1) {
                        hideMenus();
                        game.post(game::startVisit);
                    } else if (b == 2) {
                        openOptions();
                    } else {
                        finish();
                    }
                    break;
                }
                int u = unlocked();
                int k = u > 0 ? b : b + 1;   // sans « Continuer », les boutons sont décalés
                if (k == 0) {
                    start(u, true);
                } else if (k == 1) {
                    start(0, true);
                } else if (k == 2) {
                    prefs.edit().putInt("blaster_difficulty", (game.difficulty + 1) % 3).apply();
                    applyOptions();
                    showMenu();
                } else {
                    playPage = false;
                    showMenu();
                }
                break;
            case Game.CLEAR:
                if (b == 0) start(game.level + 1, false);
                else game.post(game::toMenu);
                break;
            case Game.OVER:
                if (b == 0) start(game.level, false);
                else game.post(game::toMenu);
                break;
            case Game.VICTORY:
                game.post(game::toMenu);
                break;
            case Game.PAUSE:
                if (b == 0) {
                    menu.setVisible(false);
                    game.post(game::resume);
                } else if (b == 1) {
                    openOptions();
                } else if (b == 2) {
                    game.post(game::toMenu);
                } else {
                    finish();
                }
                break;
            default:
                break;
        }
    }

    private void start(int level, boolean newGame) {
        hideMenus();
        playPage = false;
        game.post(() -> game.startLevel(level, newGame));
    }

    private void back(boolean longPress) {
        if (longPress) {
            finish();
            return;
        }
        int s = game.getState();
        if (options.isVisible()) {
            onOptionsClose();
        } else if (s == Game.VISIT) {
            game.post(game::startVisit);
        } else if (s == Game.VISIT_MENU || s == Game.TRAVEL) {
            game.post(game::toMenu);
        } else if (s == Game.MENU && playPage) {
            playPage = false;
            showMenu();
        } else if (s == Game.PAUSE) {
            menu.setVisible(false);
            game.post(game::resume);
        } else if (game.playing()) {
            game.post(game::pause);
        } else if (s == Game.MENU) {
            finish();
        } else {
            game.post(game::toMenu);
        }
    }

    /** Gâchette (ou tape) : bouton du menu visé, sinon tir. */
    private void pressDown() {
        UiPanel p = game.getPointerPanel();
        if ((p == menu && menu.isVisible()) || (p == options && options.isVisible())
                || (p == dests && dests.isVisible()) || (p == info && info.isVisible())) {
            triggerOnMenu = true;
        } else {
            triggerOnMenu = false;
            game.setTrigger(true);
        }
    }

    private void pressUp() {
        game.setTrigger(false);
        // Visite, fiche fermée : un simple clic (sans faire tourner la scène) la rouvre
        if (!triggerOnMenu && game.getState() == Game.VISIT && !info.isVisible() && game.grabAmount() < 3) {
            showInfo();
        }
        if (triggerOnMenu) {
            triggerOnMenu = false;
            UiPanel p = game.getPointerPanel();
            int b = game.getPointerButton();
            if (p == menu && b != UiPanel.NONE) {
                menuButton(b);
            } else if (p == options && b != UiPanel.NONE) {
                options.press(b);
            } else if (p == dests && b != UiPanel.NONE) {
                if (b == DestPanel.ID_TAB_SOLAR || b == DestPanel.ID_TAB_STARS) {
                    dests.showTab(b == DestPanel.ID_TAB_STARS);
                } else if (b == DestPanel.ID_MENU) {
                    game.post(game::toMenu);
                } else {
                    hideMenus();
                    game.post(() -> game.travelTo(b));
                }
            } else if (p == info && b != UiPanel.NONE) {
                if (b == MessagePanel.ID_CLOSE) {
                    info.setVisible(false);
                } else if (b == 0) {
                    game.post(game::startVisit);
                } else {
                    game.post(game::toMenu);
                }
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

    /** Clic du pad tenu : moitié haute = tir chargé, moitié basse = bouclier. */
    private volatile boolean padCharge, padShield;

    @Override
    public void onButtonDown(int button) {
        if (button == GearVrController.BTN_TRIGGER) {
            ui.post(this::pressDown);
        } else if (button == GearVrController.BTN_TOUCHPAD) {
            ui.post(() -> {
                if (menu.isVisible() || options.isVisible() || dests.isVisible() || info.isVisible()) {
                    pressDown();   // dans les menus, le clic du pad choisit aussi
                    return;
                }
                ControllerState s = controller.getState();
                boolean top = s != null && s.touching && s.touchNormY() < 0.5f;
                padCharge = top;
                padShield = !top;
                game.setCharge(top);
                game.setShield(!top);
            });
        }
    }

    @Override
    public void onTouchStart(float x, float y) {
        game.setRadar(true);
    }

    @Override
    public void onTouchEnd() {
        game.setRadar(false);
    }

    @Override
    public void onSwipe(int direction) {
        if (direction == ControllerEvents.SWIPE_UP) {
            game.special();
        }
    }

    @Override
    public void onButtonUp(int button, boolean longPress) {
        ui.post(() -> {
            switch (button) {
                case GearVrController.BTN_TRIGGER:
                    pressUp();
                    break;
                case GearVrController.BTN_TOUCHPAD:
                    if (padCharge || padShield) {
                        padCharge = padShield = false;
                        game.setCharge(false);
                        game.setShield(false);
                    } else {
                        pressUp();
                    }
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
        if (direction == HeadsetPad.SWIPE_UP) {
            game.special();
        }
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
            onHeadsetTap();   // hors du casque : toucher l'écran = comme une tape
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
