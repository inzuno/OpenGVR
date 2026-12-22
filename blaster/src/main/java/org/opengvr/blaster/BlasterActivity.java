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
        ControllerEvents.Handler, HeadsetPad.Listener, SoundPanel.Listener {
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
    private final SoundPanel sound = new SoundPanel(this);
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
        applyVolumes();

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
        sound.setPlacement(1.5f, 2.1f, 0.05f);
        sound.setVisible(false);
        game.addPanel(sound, false);

        vrView = new VrView(this, game, settings);
        setContentView(vrView);
        vrView.setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN);
        showMenu();
        if (BuildConfig.DEBUG && getIntent().hasExtra("start_level")) {
            // Essai à distance (version de test) : démarre directement une planète
            start(getIntent().getIntExtra("start_level", 0), true);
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

    private void showMenu() {
        int u = unlocked();
        String[] lines = {"Libérez le système solaire des drones aliens, de Mercure à Neptune.",
                "Gâchette : tir · pad : pouce posé = radar, clic bas = bouclier, clic haut = tir chargé,"
                        + " glisser vers le haut = frappe",
                "Meilleur score : " + prefs.getInt("blaster_best", 0),
                "Textures des planètes : Solar System Scope (CC BY 4.0), d'après la NASA"};
        if (u > 0) {
            menu.show("BlasterGVR", ACCENT, lines, "▶ Continuer : " + Planets.ALL[u].name,
                    "▶ Nouvelle partie (Mercure)", "🔊 Son", "✕ Quitter");
        } else {
            menu.show("BlasterGVR", ACCENT, lines, "▶ Jouer", "🔊 Son", "✕ Quitter");
        }
        hud.setVisible(false);
        banner.setVisible(false);
        recenter();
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
                        "▶ Reprendre", "🔊 Son", "Menu", "✕ Quitter");
                break;
            default:
                break;
        }
    }

    // --- Son ---

    private static final String[] VOL_KEYS = {"blaster_vol_guide", "blaster_vol_effects", "blaster_vol_announce"};

    private int volume(int row) {
        return prefs.getInt(VOL_KEYS[row], 100);
    }

    private void applyVolumes() {
        audio.volGuide = volume(SoundPanel.GUIDE) / 100f;
        audio.volEffects = volume(SoundPanel.EFFECTS) / 100f;
        audio.volAnnounce = volume(SoundPanel.ANNOUNCE) / 100f;
        sound.setValues(volume(0), volume(1), volume(2));
    }

    private void openSound() {
        menu.setVisible(false);
        applyVolumes();
        sound.setVisible(true);
    }

    @Override
    public void onVolume(int row, int dir) {
        int v = Math.max(0, Math.min(100, volume(row) + dir * 10));
        prefs.edit().putInt(VOL_KEYS[row], v).apply();
        applyVolumes();
        // Échantillon pour entendre le nouveau niveau
        if (row == SoundPanel.GUIDE) {
            audio.say(Game.V_LEFT, -0.8f, 0, true);
        } else if (row == SoundPanel.EFFECTS) {
            audio.play(Audio.LASER, 0.3f, false, 0.6f);
        } else {
            audio.say(Game.V_REINF, 0, 0, true);
        }
    }

    @Override
    public void onSoundClose() {
        sound.setVisible(false);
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
                int u = unlocked();
                if (u > 0) {
                    if (b == 0) start(u, true);
                    else if (b == 1) start(0, true);
                    else if (b == 2) openSound();
                    else finish();
                } else {
                    if (b == 0) start(0, true);
                    else if (b == 1) openSound();
                    else finish();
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
                    openSound();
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
        menu.setVisible(false);
        game.post(() -> game.startLevel(level, newGame));
    }

    private void back(boolean longPress) {
        if (longPress) {
            finish();
            return;
        }
        int s = game.getState();
        if (s == Game.PAUSE) {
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
        if ((p == menu && menu.isVisible()) || (p == sound && sound.isVisible())) {
            triggerOnMenu = true;
        } else {
            triggerOnMenu = false;
            game.setTrigger(true);
        }
    }

    private void pressUp() {
        game.setTrigger(false);
        if (triggerOnMenu) {
            triggerOnMenu = false;
            UiPanel p = game.getPointerPanel();
            int b = game.getPointerButton();
            if (p == menu && b != UiPanel.NONE) {
                menuButton(b);
            } else if (p == sound && b != UiPanel.NONE) {
                sound.press(b);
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
                if (menu.isVisible() || sound.isVisible()) {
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
