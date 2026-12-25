package org.opengvr.exo;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.media.AudioManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.preference.PreferenceManager;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;

import org.opengvr.core.CameraLenses;
import org.opengvr.core.ControllerEvents;
import org.opengvr.core.ControllerState;
import org.opengvr.core.GearVrController;
import org.opengvr.core.HeadsetPad;
import org.opengvr.core.VrPermissions;
import org.opengvr.core.VrSettings;
import org.opengvr.core.VrView;
import org.opengvr.core.ui.UiPanel;

import java.util.LinkedHashSet;
import java.util.Set;

/** ExoGVR : tir en réalité augmentée ou virtuelle, vu depuis une combinaison blindée. */
public class ExoActivity extends Activity implements ExoScene.Host, GearVrController.Listener, ControllerEvents.Handler, HeadsetPad.Listener {
    private final Handler ui = new Handler(Looper.getMainLooper());
    private VrView vrView;
    private ExoScene scene;
    private Sound sound;
    private Profile profile;
    private Pages pages;
    private GearVrController controller;
    private Vibrator vibrator;
    private final ControllerEvents events = new ControllerEvents(this);
    private final HeadsetPad headsetPad = new HeadsetPad(this);
    private int mode = Director.CAMPAIGN;

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON | WindowManager.LayoutParams.FLAG_FULLSCREEN);
        setVolumeControlStream(AudioManager.STREAM_MUSIC);
        VrPermissions.check(this);
        if (checkSelfPermission(android.Manifest.permission.CAMERA) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{android.Manifest.permission.CAMERA}, 7);
        }
        Sim.ensureRigs();
        profile = new Profile(PreferenceManager.getDefaultSharedPreferences(this));
        VrSettings settings = VrSettings.load(this);
        controller = new GearVrController(this);
        controller.applySettings(settings);
        controller.setListener(this);
        vibrator = (Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
        sound = new Sound(this);
        if (debug("mute")) sound.mute = true;
        scene = new ExoScene(this, sound, controller, settings, this);
        if (org.opengvr.core.DebugMode.on(this) && getIntent().hasExtra("ar")) profile.set("r_ar", getIntent().getIntExtra("ar", 1));
        settings.cameraLens = lens();
        settings.arFormat43 = Settings.value(profile, "cam43") == 1;
        applySettings();
        pages = new Pages(profile);
        pages.setPlacement(2.42f, 2.05f, 0.02f);
        scene.panels.add(pages);
        vrView = new VrView(this, scene, settings);
        setContentView(vrView);
        vrView.setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                | View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN);
        sound.prepare(phrases());
        open(Pages.HOME);
        remote(getIntent());
    }

    private boolean debug(String extra) {
        return org.opengvr.core.DebugMode.on(this) && getIntent().getBooleanExtra(extra, false);
    }

    /** Essais à distance (version de test) : mission, démonstration automatique, page de menu. */
    private void remote(Intent i) {
        if (!org.opengvr.core.DebugMode.on(this)) return;
        if (i.getBooleanExtra("still", false)) scene.opt.vibration = false;
        scene.fixedHead = i.getBooleanExtra("flat", false);
        scene.demo = i.getBooleanExtra("demo", false);
        if (i.hasExtra("skill")) scene.demoSkill = i.getIntExtra("skill", 60) / 100f;
        if (i.hasExtra("page")) {
            pages.enemy = i.getIntExtra("enemy", 0);
            pages.fem = i.getBooleanExtra("fem", false);
            pages.weapon = i.getIntExtra("weapon", 0);
            pages.tab = i.getIntExtra("tab", 0);
            pages.mission = i.getIntExtra("sel", 0);
            open(i.getIntExtra("page", 0));
        }
        if (i.hasExtra("mission")) {
            pages.mission = i.getIntExtra("mission", 0);
            mode = Director.CAMPAIGN;
            launch();
        } else if (i.hasExtra("mode")) {
            mode = i.getIntExtra("mode", 1);
            pages.survivalArena = i.getIntExtra("arena", 0);
            launch();
        }
    }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        setIntent(i);
        remote(i);
    }

    private static Set<String> phrases() {
        Set<String> l = new LinkedHashSet<>();
        for (String s : Director.LESSONS) l.add(s);
        l.add("Bienvenue, pilote. Vérification de la combinaison.");
        l.add("Combinaison validée. Bonne chasse, pilote.");
        l.add("Faille refermée.");
        l.add("Signature massive en approche.");
        l.add("Survie. Tenez le plus longtemps possible.");
        for (Missions.Mission m : Missions.CAMPAIGN) {
            l.add(m.start);
            l.add(m.end);
        }
        return l;
    }

    private int lens() {
        int v = Settings.value(profile, "lens");
        return v == 1 ? CameraLenses.WIDE : v == 2 ? CameraLenses.TELE : CameraLenses.MAIN;
    }

    private void applySettings() {
        Settings.apply(profile, scene.opt, sound);
        if (debug("still")) scene.opt.vibration = false;
        scene.camera().setLens(lens());
        scene.camera().setFormat43(Settings.value(profile, "cam43") == 1);
        scene.camera().latencyTrimMs = -Settings.value(profile, "latency");
        scene.camera().latencyMs = 60 + Settings.value(profile, "latency");
        scene.fx.density = new float[]{0.45f, 0.75f, 1}[scene.opt.quality];
        sound.ar = scene.opt.ar;
    }

    @Override
    protected void onResume() {
        super.onResume();
        vrView.onResume();
        controller.connect();
        sound.start();
    }

    @Override
    protected void onPause() {
        if (scene.state == ExoScene.PLAY) scene.state = ExoScene.PAUSE;
        ui.post(() -> {
            if (scene.state == ExoScene.PAUSE) onState(ExoScene.PAUSE);
        });
        scene.camera().setEnabled(false);
        controller.disconnect();
        sound.stop();
        vrView.onPause();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        sound.release();
        super.onDestroy();
    }

    // --- Menus ---

    private void open(int page) {
        pages.show(page);
        pages.setVisible(true);
        showModel();
    }

    private void showModel() {
        scene.showEnemy = pages.isVisible() && pages.page == Pages.BESTIARY ? pages.enemy : -1;
        scene.showFem = pages.fem;
        scene.showWeapon = pages.isVisible() && pages.page == Pages.ARMORY ? pages.weapon : -1;
    }

    private void hide() {
        pages.setVisible(false);
        showModel();
    }

    private void recenter() {
        vrView.getTracker().recenter();
        controller.recenter();
    }

    @Override
    public void onState(int st) {
        ui.post(() -> {
            pages.lastSim = scene.sim;
            pages.lastDir = scene.dir;
            sound.simRef = scene.sim;
            switch (st) {
                case ExoScene.MENU:
                    recenter();
                    open(Pages.HOME);
                    break;
                case ExoScene.PLAY:
                    hide();
                    break;
                case ExoScene.PAUSE:
                    recenter();
                    open(Pages.PAUSE);
                    break;
                case ExoScene.DOWN:
                    if (mode == Director.SURVIVAL || mode == Director.DAILY) {
                        finishGame();
                        break;
                    }
                    // La balise détruite ne se redémarre pas
                    pages.canReboot = scene.sim != null && (scene.sim.beacon == null || scene.sim.beacon.hp > 0);
                    ui.postDelayed(() -> {
                        if (scene.state != ExoScene.DOWN) return;
                        recenter();
                        open(Pages.DOWN);
                    }, 1200);
                    break;
                case ExoScene.END:
                    finishGame();
                    break;
                default:
                    break;
            }
        });
    }

    private void finishGame() {
        Sim s = scene.sim;
        Director d = scene.dir;
        if (s == null || d == null) return;
        if (!scene.demo) pages.result = profile.finish(s, d, pages.mission);
        else {
            pages.result = new Profile.Result();
            pages.result.score = s.score;
            pages.result.win = !s.over;
            pages.result.grade = "A";
        }
        recenter();
        open(Pages.RESULT);
    }

    private void launch() {
        Sim.Config c = mode == Director.DAILY ? profile.dailyConfig(scene.opt.difficulty) : profile.config(scene.opt.difficulty);
        Missions.Mission m = mode == Director.CAMPAIGN ? Missions.CAMPAIGN[pages.mission] : null;
        if (m != null) Missions.scale(c, pages.mission);
        int arena = m != null ? m.arena : mode == Director.DAILY ? Profile.daily().arena : mode == Director.TRAINING ? Arenas.STATION : pages.survivalArena;
        if (mode == Director.TRAINING) {
            c.difficulty = 0;
            c.loadout = new int[]{0, 1, 2};
        }
        if (scene.demo && org.opengvr.core.DebugMode.on(this) && getIntent().hasExtra("loadout")) c.loadout = new int[]{getIntent().getIntExtra("loadout", 0)};
        sound.arena = arena;
        sound.mixer.restartMusic();
        recenter();
        hide();
        int md = mode;
        scene.post(() -> scene.begin(c, md, m, arena));
    }

    private void press(int id) {
        sound.ui(Synth.CLICK);
        Pages p = pages;
        if (id >= Pages.B_MORE && id < Pages.B_MORE + 20) {
            setting(id - Pages.B_MORE, 1);
            return;
        }
        if (id >= Pages.B_LESS && id < Pages.B_LESS + 20) {
            setting(id - Pages.B_LESS, -1);
            return;
        }
        if (id >= Pages.B_TAB && id < Pages.B_TAB + 10) {
            p.tab = id - Pages.B_TAB;
        } else if (id >= Pages.B_SUIT) {
            int i = id - Pages.B_SUIT;
            if (profile.buy(Weapons.suitPrice(profile.suit(i)))) {
                profile.set("suit" + i, profile.suit(i) + 1);
                sound.ui(Synth.PICKUP);
            }
        } else if (id >= Pages.B_UP) {
            int a = id - Pages.B_UP;
            if (profile.buy(Weapons.upgradePrice(p.weapon, profile.up(p.weapon, a)))) {
                profile.set("up" + p.weapon + "_" + a, profile.up(p.weapon, a) + 1);
                sound.ui(Synth.PICKUP);
            }
        } else if (id >= Pages.B_WEAPON) {
            p.weapon = id - Pages.B_WEAPON;
        } else if (id >= Pages.B_MISSION) {
            p.mission = id - Pages.B_MISSION;
        } else switch (id) {
            case Pages.B_CAMPAIGN:
                mode = Director.CAMPAIGN;
                p.mission = 0;
                while (p.mission < 15 && profile.done(p.mission)) p.mission++;
                p.page = Pages.CAMPAIGN;
                break;
            case Pages.B_SURVIVAL:
                mode = Director.SURVIVAL;
                p.page = Pages.SURVIVAL;
                break;
            case Pages.B_DAILY:
                mode = Director.DAILY;
                launch();
                return;
            case Pages.B_TRAIN:
                mode = Director.TRAINING;
                launch();
                return;
            case Pages.B_ARENA:
                p.survivalArena = (p.survivalArena + 1) % 4;
                scene.arena = p.survivalArena;
                break;
            case Pages.B_AR:
                profile.set("r_ar", 1 - Settings.value(profile, "ar"));
                applySettings();
                break;
            case Pages.B_ARMORY: p.page = Pages.ARMORY; break;
            case Pages.B_SUITPAGE: p.page = Pages.SUIT; break;
            case Pages.B_BESTIARY: p.page = Pages.BESTIARY; break;
            case Pages.B_HELP: p.page = Pages.HELP; break;
            case Pages.B_SETTINGS:
                p.from = p.page;
                p.page = Pages.SETTINGS;
                break;
            case Pages.B_PREV_E: p.enemy = (p.enemy + Sim.TYPES - 1) % Sim.TYPES; break;
            case Pages.B_NEXT_E: p.enemy = (p.enemy + 1) % Sim.TYPES; break;
            case Pages.B_SEX: p.fem = !p.fem; break;
            case Pages.B_CARRY: profile.toggle(p.weapon); break;
            case Pages.B_BUY:
                if (profile.buy(Weapons.ALL[p.weapon].price)) {
                    profile.set("arme" + p.weapon, 1);
                    if (!profile.carried(p.weapon) && profile.loadout().length < 3) profile.toggle(p.weapon);
                    sound.ui(Synth.PICKUP);
                }
                break;
            case Pages.B_PLAY:
                launch();
                return;
            case Pages.B_RESUME:
                resume();
                return;
            case Pages.B_RESTART:
                launch();
                return;
            case Pages.B_NEXT:
                p.mission++;
                p.page = Pages.CAMPAIGN;
                scene.post(scene::toMenuQuiet);
                break;
            case Pages.B_REBOOT:
                hide();
                scene.post(() -> {
                    if (scene.sim != null) scene.sim.reboot();
                    scene.setState(ExoScene.PLAY);
                });
                return;
            case Pages.B_MENU:
                scene.post(scene::toMenu);
                return;
            case Pages.B_QUIT:
                finish();
                return;
            default:
                back(false);
                return;
        }
        p.rebuild();
        showModel();
    }

    private void setting(int row, int dir) {
        Settings.Row[] r = Settings.ROWS[pages.tab];
        if (row >= r.length) return;
        Settings.change(profile, r[row], dir);
        applySettings();
        pages.rebuild();
        if (r[row].key.equals("vfx")) sound.fx(Sim.FX_CRIT, 0, 0, -2, 1);
        if (r[row].key.equals("vvoice")) sound.say("Faille refermée.", true);
        if (r[row].key.equals("vib")) vibrate(60, 200);
    }

    private void resume() {
        hide();
        scene.post(() -> scene.setState(ExoScene.PLAY));
    }

    private void back(boolean longPress) {
        if (longPress) {
            finish();
            return;
        }
        if (scene.state == ExoScene.PLAY) {
            scene.post(() -> scene.setState(ExoScene.PAUSE));
            return;
        }
        switch (pages.page) {
            case Pages.SETTINGS:
                open(pages.from == Pages.PAUSE ? Pages.PAUSE : Pages.HOME);
                break;
            case Pages.SUIT:
                open(Pages.ARMORY);
                break;
            case Pages.HOME:
                finish();
                break;
            case Pages.PAUSE:
                resume();
                break;
            case Pages.DOWN:
            case Pages.RESULT:
                scene.post(scene::toMenu);
                break;
            default:
                open(Pages.HOME);
        }
    }

    // --- Commandes ---

    private boolean onMenu;

    private void down() {
        if (pages.isVisible()) {
            onMenu = true;
        } else {
            onMenu = false;
            scene.triggerDown = true;
        }
    }

    private void up() {
        scene.triggerDown = false;
        if (onMenu && pages.isVisible()) {
            UiPanel p = scene.getPointerPanel();
            int b = scene.getPointerButton();
            if (p == pages && b != UiPanel.NONE) press(b);
        }
        onMenu = false;
    }

    private void swipe(int dir) {
        if (scene.state != ExoScene.PLAY) return;
        scene.post(() -> {
            Sim s = scene.sim;
            if (s == null || s.over) return;
            if (dir == ControllerEvents.SWIPE_LEFT) s.nextWeapon(-1);
            else if (dir == ControllerEvents.SWIPE_RIGHT) s.nextWeapon(1);
            else if (dir == ControllerEvents.SWIPE_UP) s.activateOverdrive();
            else s.launchSalvo();
        });
    }

    @Override
    public void vibrate(int ms, int strength) {
        if (vibrator == null || !vibrator.hasVibrator()) return;
        try {
            if (Build.VERSION.SDK_INT >= 26) vibrator.vibrate(VibrationEffect.createOneShot(ms, Math.max(1, Math.min(255, strength))));
            else vibrator.vibrate(ms);
        } catch (Exception ignored) {
        }
    }

    @Override
    public void onControllerState(ControllerState state) {
        events.feed(state);
    }

    @Override
    public void onControllerStatus(GearVrController.Status status, String message) {
    }

    @Override
    public void onButtonDown(int button) {
        if (button == GearVrController.BTN_TRIGGER) ui.post(this::down);
        else if (button == GearVrController.BTN_TOUCHPAD) ui.post(() -> {
            if (pages.isVisible()) down();
            else scene.padDown = true;
        });
    }

    @Override
    public void onButtonUp(int button, boolean longPress) {
        ui.post(() -> {
            if (button == GearVrController.BTN_TRIGGER) up();
            else if (button == GearVrController.BTN_TOUCHPAD) {
                if (scene.padDown) scene.padDown = false;
                else up();
            } else if (button == GearVrController.BTN_BACK) {
                if (!longPress) back(false);
            } else if (button == GearVrController.BTN_HOME) recenter();
        });
    }

    @Override
    public void onLongPress(int button) {
        if (button == GearVrController.BTN_BACK) ui.post(this::finish);
    }

    @Override
    public void onSwipe(int direction) {
        swipe(direction);
    }

    private final Runnable release = this::up;

    @Override
    public void onHeadsetTap() {
        ui.post(() -> {
            ui.removeCallbacks(release);
            down();
            // Une tape vaut une courte rafale ; pour l'Aiguille, le temps de charger
            Sim s = scene.sim;
            ui.postDelayed(release, onMenu ? 60 : s != null && s.weapon() == Weapons.NEEDLE ? 700 : 260);
        });
    }

    @Override
    public void onHeadsetSwipe(int direction) {
        swipe(direction);
    }

    @Override
    public void onHeadsetLongTouch() {
        ui.post(() -> {
            if (scene.state != ExoScene.PLAY) {
                recenter();
                return;
            }
            // En jeu : Gantelet pendant une seconde et demie
            scene.padDown = true;
            ui.postDelayed(() -> scene.padDown = false, 1500);
        });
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
        if (!headsetPad.onMotionEvent(ev) && ev.getActionMasked() == MotionEvent.ACTION_UP) onHeadsetTap();
        return true;
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        if (headsetPad.onKeyEvent(e)) return true;
        int code = e.getKeyCode();
        if (code == KeyEvent.KEYCODE_VOLUME_UP || code == KeyEvent.KEYCODE_VOLUME_DOWN) return super.dispatchKeyEvent(e);
        if (e.getAction() == KeyEvent.ACTION_UP && code == KeyEvent.KEYCODE_BACK) back(e.getEventTime() - e.getDownTime() > 700);
        return true;
    }
}
