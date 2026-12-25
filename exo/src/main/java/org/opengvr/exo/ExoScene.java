package org.opengvr.exo;

import static android.opengl.GLES30.*;

import android.content.Context;
import android.opengl.Matrix;
import android.os.SystemClock;

import org.opengvr.core.AimSource;
import org.opengvr.core.ControllerState;
import org.opengvr.core.GearVrController;
import org.opengvr.core.PassthroughLayer;
import org.opengvr.core.VrScene;
import org.opengvr.core.VrSettings;
import org.opengvr.core.ui.UiPanel;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Queue;

/**
 * Le monde vu depuis la combinaison : caméra ou décor, ennemis, effets, casque et affichage.
 * Tout tourne sur le thread d'affichage ; l'activité dépose ses demandes avec post().
 */
final class ExoScene implements VrScene, Sim.Out {
    static final int MENU = 0, PLAY = 1, PAUSE = 2, DOWN = 3, END = 4;

    interface Host {
        void onState(int state);

        void vibrate(int ms, int strength);
    }

    final Opt opt = new Opt();
    final Hud hud = new Hud();
    final Fx fx = new Fx();
    final SoundApi sound;
    private final Host host;
    private final GearVrController controller;
    private final PassthroughLayer camera;
    private final VrSettings settings;
    private final AimSource aimSource = new AimSource();
    private final Queue<Runnable> queue = new ArrayDeque<>();

    volatile Sim sim;
    volatile Director dir;
    volatile int state = MENU;
    volatile int arena = 0;
    volatile boolean triggerDown, padDown;
    boolean demo;
    /** Essais à distance, téléphone posé à plat : tête supposée droite. */
    boolean fixedHead;
    float demoSkill = 0.6f;

    /** Son : l'activité fournit le mélangeur ; interface pour garder la scène indépendante. */
    interface SoundApi {
        void fx(int id, float x, float y, float z, float power);

        void say(String line, boolean urgent);

        void frame(float[] head, float dt, float tension, int mode, float timeScale, float lowHull);
    }

    ExoScene(Context c, SoundApi sound, GearVrController controller, VrSettings settings, Host host) {
        this.sound = sound;
        this.controller = controller;
        this.settings = settings;
        this.host = host;
        camera = new PassthroughLayer(c);
    }

    void post(Runnable r) {
        synchronized (queue) {
            queue.add(r);
        }
    }

    PassthroughLayer camera() {
        return camera;
    }

    @Override
    public int samples() {
        return Math.max(1, opt.msaa);
    }

    @Override
    public float renderScale() {
        return opt.resolution;
    }

    // --- Ressources ---

    private Gfx.Prog pRobot, pShadow, pScreen, pArena, pSky, pFx, pHud;
    private final java.util.Map<Mesh, Gfx.GpuMesh> meshes = new java.util.HashMap<>();
    private final Gfx.Batch fxBatch = new Gfx.Batch(2600), uiBatch = new Gfx.Batch(64);
    private final Rig[] guns = new Rig[Weapons.COUNT];
    private Rig gauntletRig, beaconRig;
    private Helmet helmet;
    private Gfx.GpuMesh helmetMesh, arenaMesh;
    private int arenaLoaded = -1;
    private float helmetHalf;
    private Arenas.Look look = Arenas.look(0);
    private Arenas.Look arLook;

    @Override
    public void onGlInit() {
        meshes.clear();
        arenaLoaded = -1;
        helmetMesh = null;
        Gfx.noiseTexture();
        helmetSize = 0;
        pCopy = new Gfx.Prog(Gfx.VS_COPY, Gfx.FS_COPY);
        pRobot = new Gfx.Prog(Gfx.VS_ROBOT, Gfx.FS_ROBOT);
        pShadow = new Gfx.Prog(Gfx.VS_SHADOW, Gfx.FS_SHADOW);
        pScreen = new Gfx.Prog(Gfx.VS_SCREEN, Gfx.FS_SCREEN);
        pArena = new Gfx.Prog(Gfx.VS_ARENA, Gfx.FS_ARENA);
        pSky = new Gfx.Prog(Gfx.VS_SKY, Gfx.FS_SKY);
        pFx = new Gfx.Prog(Gfx.VS_FX, Gfx.FS_FX);
        pHud = new Gfx.Prog(Gfx.VS_FX, Gfx.FS_HUD);
        fxBatch.init();
        uiBatch.init();
        hud.init();
        Sim.ensureRigs();
        for (int i = 0; i < Weapons.COUNT; i++) guns[i] = Arms.gun(i);
        gauntletRig = Arms.gauntlet();
        beaconRig = Arms.beacon();
        arLook = new Arenas.Look();
        arLook.sunDir = new float[]{0.3f, 0.86f, 0.41f};
        arLook.sunCol = new float[]{0.85f, 0.82f, 0.78f};
        arLook.ambTop = new float[]{0.42f, 0.43f, 0.46f};
        arLook.ambLow = new float[]{0.2f, 0.19f, 0.18f};
        arLook.fog = new float[]{0, 0, 0};
        arLook.fogNear = 50;
        arLook.fogFar = 100;
        glBindVertexArray(0);
        camera.init(settings);
        for (UiPanel p : panels) p.glInit();
    }

    private Gfx.GpuMesh gpu(Rig r) {
        Gfx.GpuMesh m = meshes.get(r.mesh);
        if (m == null) {
            m = new Gfx.GpuMesh(r.mesh, r.bones);
            meshes.put(r.mesh, m);
        }
        return m;
    }

    // --- Menus ---

    final List<UiPanel> panels = new ArrayList<>();
    private volatile UiPanel pointerPanel;
    private volatile int pointerButton = UiPanel.NONE;
    /** Modèle présenté à côté du menu : ennemi (type, variante) ou arme. */
    volatile int showEnemy = -1, showWeapon = -1;
    volatile boolean showFem;
    private float showT;
    private Sim showSim;
    private Sim.Enemy showE;
    private int showKey = -1;
    private final float[] hit = new float[3];
    private boolean anyPanel;

    UiPanel getPointerPanel() {
        return pointerPanel;
    }

    int getPointerButton() {
        return pointerButton;
    }

    // --- Partie ---

    void begin(Sim.Config cfg, int mode, Missions.Mission m, int arenaId) {
        cfg.floor = Opt.FLOOR[opt.height];
        cfg.arc = Opt.ARC[opt.arc];
        cfg.assist = opt.assist;
        cfg.adaptive = opt.adaptive;
        cfg.ar = opt.ar;
        cfg.window = windowAngle();
        arena = arenaId;
        fx.clear();
        fx.floor = cfg.floor;
        hud.floating.clear();
        hud.bannerT = hud.subtitleT = 0;
        triggerDown = padDown = false;
        Sim s = new Sim(cfg, this);
        sim = s;
        dir = new Director(s, mode, m, cfg.seed);
        setState(PLAY);
        hud.banner(m != null ? m.title.toUpperCase(java.util.Locale.FRENCH) : mode == Director.TRAINING ? "ENTRAÎNEMENT" : mode == Director.DAILY ? "DÉFI DU JOUR" : "SURVIE", Hud.CYAN);
    }

    void setState(int s) {
        state = s;
        host.onState(s);
    }

    /** Quitte la partie sans rouvrir l'accueil (l'activité montre déjà une autre page). */
    void toMenuQuiet() {
        sim = null;
        dir = null;
        fx.clear();
        state = MENU;
    }

    void toMenu() {
        sim = null;
        dir = null;
        fx.clear();
        setState(MENU);
    }

    // --- Une image ---

    private long last;
    private float time;
    private final float[] head = new float[9], bodyYaw = new float[1];
    private final float[] hand = new float[3], aimD = new float[3], gunM = M4.identity(), tmp = new float[3], eye = new float[3];
    private boolean usingController;
    private float gauntletUp, sway, swayV, swayY, lastYaw, lastPitch;
    volatile float frameMs;

    private float windowAngle() {
        float w = Opt.WINDOW[opt.window];
        return opt.ar && opt.panoramic ? (float) Math.toDegrees(Math.atan(Math.tan(Math.toRadians(w)) / worldScale())) : w;
    }

    /** Vue panoramique : le champ entier de la caméra tient dans la vitre (1 = grandeur nature). */
    private float worldScale() {
        if (!opt.ar || !opt.panoramic || !camera.isAvailable()) return 1;
        double half = Math.min(Math.toRadians(56), camera.horizontalFov() / 2);
        return (float) Math.min(1, Math.tan(Math.toRadians(Opt.WINDOW[opt.window])) / Math.tan(half));
    }

    @Override
    public void onFrame(float[] headRotation) {
        long now = System.nanoTime();
        float real = last == 0 ? 0.016f : Math.min(0.1f, (now - last) / 1e9f);
        last = now;
        frameMs += (real * 1000 - frameMs) * 0.05f;
        if (org.opengvr.core.DebugMode.active() && (int) (time / 4) != (int) ((time + real) / 4)) android.util.Log.i("ExoGVR", String.format("%.1f ms/image, %d ennemis, %d débris", frameMs, sim == null ? 0 : sim.enemies.size(), sim == null ? 0 : sim.debris.size()));
        time += real;
        List<Runnable> todo;
        synchronized (queue) {
            todo = new ArrayList<>(queue);
            queue.clear();
        }
        for (Runnable r : todo) r.run();
        glBindVertexArray(0);
        glBindBuffer(GL_ARRAY_BUFFER, 0);
        glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, 0);
        if (camera.isEnabled() != opt.ar) camera.setEnabled(opt.ar);
        camera.update();
        camera.recordHead(headRotation);
        System.arraycopy(fixedHead ? STRAIGHT : headRotation, 0, head, 0, 9);
        Sim s = sim;
        if (demo && s != null && (state == PLAY)) {
            s.bot(real, demoSkill);
            System.arraycopy(s.head, 0, head, 0, 9);
            System.arraycopy(s.aimDir, 0, aimD, 0, 3);
        } else {
            aim();
        }
        placeHand(s, real);

        if (helmet == null || helmetHalf != Opt.WINDOW[opt.window] || helmetMesh == null) {
            helmetHalf = Opt.WINDOW[opt.window];
            helmet = new Helmet(helmetHalf);
            helmetMesh = new Gfx.GpuMesh(helmet.build(), 1);
        }
        if (arenaLoaded != arena && !opt.ar) {
            arenaMesh = new Gfx.GpuMesh(Arenas.build(arena), -1);
            arenaLoaded = arena;
        }
        look = opt.ar ? arLook : Arenas.look(arena);

        if (s != null && state == PLAY) {
            s.cfg.window = windowAngle();
            if (!demo) {
                System.arraycopy(head, 0, s.head, 0, 9);
                System.arraycopy(aimD, 0, s.aimDir, 0, 3);
                s.trigger = triggerDown || opt.autoFire && s.aimed != null && s.weapon() != Weapons.NEEDLE
                        || opt.autoFire && s.weapon() == Weapons.NEEDLE && s.aimed != null && s.charge < 0.98f;
                s.gauntlet = padDown;
            }
            s.gazeAim = !usingController;
            System.arraycopy(hand, 0, s.handPos, 0, 3);
            // Le tir part de l'axe de la visée ; l'image du canon est à côté
            M4.point(gunM, guns[s.weapon()].muzzle[0], guns[s.weapon()].muzzle[1], guns[s.weapon()].muzzle[2], s.muzzlePos);
            Director d = dir;
            s.update(real);
            d.update(Math.min(real, 0.05f));
            if (s.over && state == PLAY) setState(DOWN);
            else if (d.done && state == PLAY) setState(END);
        }
        float dt = s != null && state == PLAY ? real * s.timeScale * (s.hitStop > 0 ? 0.15f : 1) : state == PAUSE ? 0 : real;
        ambient(dt);
        fx.update(dt);
        float lk = s == null ? 0 : opt.ar ? 0.6f : 1;
        eye[0] = s == null ? 0 : s.leanX * lk * opt.dodge;
        eye[1] = s == null ? 0 : s.leanY * lk * opt.dodge;
        eye[2] = s == null ? 0 : s.leanZ * lk * opt.dodge;

        hud.opacity = opt.hud;
        hud.textScale = opt.text;
        hud.colorBlind = opt.colorBlind;
        hud.flashReduced = opt.flashReduced;
        hud.showSubtitles = opt.subtitles;
        hud.begin(dt);
        if (s != null && dir != null) {
            hud.play(s, dir, helmet, eye, time, dt, false);
        } else {
            hud.headFrame(0.965f);
            idleConsole();
        }
        hud.head.upload();
        hud.world.upload();
        fxBatch.clear();
        fillFx(s);
        fxBatch.upload();

        float tension = 0;
        if (s != null) {
            for (Sim.Enemy e : s.enemies) tension += e.boss ? 0.7f : 0.14f;
            tension = Math.min(1, tension + (s.overdrive > 0 ? 0.3f : 0));
        }
        sound.frame(head, real, tension, state, s == null ? 1 : s.timeScale, s == null ? 0 : M4.clamp(1 - s.hull / (s.hullMax * 0.35f), 0, 1));

        pointer();
        glBindVertexArray(0);
        glBindBuffer(GL_ARRAY_BUFFER, 0);
        glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, 0);
        for (UiPanel p : panels) p.glUpdate();
    }

    private void idleConsole() {
        float yb = -(helmet.h + 7.0f), yt = helmet.h + 5;
        hud.text("EXO", -21, yb, 1.6f, 0, Hud.CYAN, opt.hud);
        hud.text("COMBINAISON PRÊTE", 0, yb + 0.6f, 0.85f, 0.5f, Hud.GREEN, opt.hud);
        hud.text(opt.ar ? "VITRE : CAMÉRA" : "VITRE : " + Missions.ARENAS[arena].toUpperCase(java.util.Locale.FRENCH), 0, yb - 1.1f, 0.62f, 0.5f, Hud.DIM, opt.hud);
        for (int i = 0; i < 24; i++) {
            float v = 0.4f + 0.9f * Math.abs((float) (Math.sin(time * 1.7 + i * 0.7) * Math.sin(time * 0.9 + i * 0.31)));
            hud.rect(10 + i * 0.48f, yb - v, 10.3f + i * 0.48f, yb + v, Hud.CYAN, 0.7f * opt.hud);
        }
        hud.text("PILOTE", 0, yt, 0.9f, 0.5f, Hud.WHITE, opt.hud);
    }

    private void aim() {
        ControllerState cs = controller.getState();
        usingController = aimSource.useController(cs);
        if (usingController) {
            cs.pointingDirection(aimD);
        } else {
            aimD[0] = -head[2];
            aimD[1] = -head[5];
            aimD[2] = -head[8];
        }
        M4.norm(aimD);
    }

    /** Bras articulé simplifié : coude fixe par rapport au buste, avant-bras dans l'axe de la visée. */
    private void placeHand(Sim s, float dt) {
        float yaw = (float) Math.atan2(-aimD[0], -aimD[2]), hy = (float) Math.atan2(head[2], head[8]);
        float body = hy + M4.clamp(M4.wrap(yaw - hy), -0.6f, 0.6f) * 0.5f;
        bodyYaw[0] += M4.wrap(body - bodyYaw[0]) * Math.min(1, dt * 14);
        float c = (float) Math.cos(bodyYaw[0]), sn = (float) Math.sin(bodyYaw[0]), side = opt.leftHand ? -0.19f : 0.19f;
        float ex = side * c + -0.06f * sn, ez = -side * sn + -0.06f * c, ey = -0.33f;
        // Au regard, l'arme suit la tête : on la garde assez haut pour la voir
        float pitch = (float) Math.asin(M4.clamp(aimD[1], -1, 1));
        float lx = s == null ? 0 : s.leanX, ly = s == null ? 0 : s.leanY, lz = s == null ? 0 : s.leanZ;
        hand[0] = ex + aimD[0] * 0.36f + lx;
        hand[1] = ey + aimD[1] * 0.36f + 0.07f + ly;
        hand[2] = ez + aimD[2] * 0.36f + lz;
        // Inertie : l'arme traîne un peu derrière le mouvement
        float dy = M4.wrap(yaw - lastYaw), dp = pitch - lastPitch;
        lastYaw = yaw;
        lastPitch = pitch;
        sway += (M4.clamp(-dy * 2.2f, -0.16f, 0.16f) - sway) * Math.min(1, dt * 9);
        swayY += (M4.clamp(-dp * 2.2f, -0.12f, 0.12f) - swayY) * Math.min(1, dt * 9);
        float[] m = gunM;
        float tx = aimD[0], ty = aimD[1], tz = aimD[2];
        if (s != null && s.time > 0.05f) {
            tx = s.aimPoint[0] - hand[0];
            ty = s.aimPoint[1] - hand[1];
            tz = s.aimPoint[2] - hand[2];
        }
        float rec = s == null ? 0 : s.recoil, sw = s == null ? 0 : (float) Math.sin(M4.clamp(s.swap / 0.28f, 0, 1) * Math.PI);
        M4.look(m, hand[0], hand[1] - sw * 0.12f, hand[2], tx, ty, tz);
        M4.rotY(m, sway);
        M4.rotX(m, swayY + rec * 0.11f - sw * 0.5f + (float) Math.sin(time * 1.3f) * 0.006f);
        if (s != null && s.reload > 0) {
            float p = s.reloadProgress(), k = M4.smooth(0, 0.18f, p) * M4.smooth(1, 0.82f, p);
            M4.rotX(m, k * 0.4f);
            M4.rotZ(m, (opt.leftHand ? 0.6f : -0.6f) * k);
        }
        M4.translate(m, 0, 0, rec * 0.05f);
        boolean g = s != null && s.gauntlet && s.gauntletE > 0;
        gauntletUp += ((g ? 1 : 0) - gauntletUp) * Math.min(1, dt * 12);
    }

    private void pointer() {
        anyPanel = false;
        UiPanel best = null;
        int id = UiPanel.NONE;
        float[] o = {hand[0], hand[1], hand[2]}, out = new float[3];
        if (!usingController) o[0] = o[1] = o[2] = 0;
        for (UiPanel p : panels) {
            if (!p.isVisible()) continue;
            anyPanel = true;
            Integer h = p.hit(o, aimD, out);
            if (h != null) {
                best = p;
                id = h;
                System.arraycopy(out, 0, hit, 0, 3);
            }
        }
        pointerPanel = best;
        pointerButton = id;
        uiBatch.clear();
        if (anyPanel) {
            if (best != null) {
                if (usingController) uiBatch.beam(o[0], o[1], o[2], hit[0], hit[1], hit[2], 0, 0, 0, 0.002f, 0.004f, 0.25f, 0.55f, 0.75f, 0, Gfx.BEAM);
                float[] ax = {0.022f, 0, 0}, ay = {0, 0.022f, 0};
                uiBatch.sprite(hit[0], hit[1], hit[2] + 0.01f, ax, ay, 0.6f, 0.95f, 1f, 0, Gfx.GLOW);
                float[] bx = {0.007f, 0, 0}, by = {0, 0.007f, 0};
                uiBatch.sprite(hit[0], hit[1], hit[2] + 0.012f, bx, by, 1, 1, 1, 1, Gfx.DISC);
            } else if (usingController) {
                uiBatch.beam(o[0], o[1], o[2], o[0] + aimD[0] * 3, o[1] + aimD[1] * 3, o[2] + aimD[2] * 3, 0, 0, 0, 0.002f, 0.004f, 0.15f, 0.35f, 0.5f, 0, Gfx.BEAM);
            }
        }
        uiBatch.upload();
    }

    // --- Effets d'ambiance et objets lumineux ---

    private final float[] rain = new float[150 * 3];
    private boolean rainInit;

    private void ambient(float dt) {
        if (opt.ar) return;
        java.util.Random r = fx.rnd;
        float fl = sim != null ? sim.cfg.floor : Opt.FLOOR[opt.height];
        if (arena == Arenas.ROOF) {
            if (!rainInit) {
                for (int i = 0; i < 150; i++) {
                    rain[i * 3] = fx.r(8);
                    rain[i * 3 + 1] = fl + r.nextFloat() * 8;
                    rain[i * 3 + 2] = fx.r(8);
                }
                rainInit = true;
            }
            for (int i = 0; i < 150; i++) {
                rain[i * 3 + 1] -= dt * 10.5f;
                rain[i * 3] -= dt * 1.2f;
                if (rain[i * 3 + 1] < fl) {
                    rain[i * 3] = fx.r(8) + 0.8f;
                    rain[i * 3 + 1] = fl + 7 + r.nextFloat();
                    rain[i * 3 + 2] = fx.r(8);
                }
            }
        } else if (arena == Arenas.CANYON && r.nextFloat() < dt * 9 * fx.density) {
            fx.add(Gfx.GLOW, fx.r(8), fl + r.nextFloat() * 3.5f, fx.r(8), 0.5f, fx.r(0.12f), 0.25f, 5, 0.014f, 0.014f, 0xFFC890, 0.55f, 0, 0, 0);
        } else if (arena == Arenas.FOUNDRY && r.nextFloat() < dt * 22 * fx.density) {
            float a = r.nextFloat() * 6.28f, d = 4 + r.nextFloat() * 9;
            fx.add(Gfx.GLOW, (float) Math.cos(a) * d, fl - 1 + r.nextFloat() * 2, (float) Math.sin(a) * d, fx.r(0.4f), 0.5f + r.nextFloat() * 0.8f, fx.r(0.4f), 5, 0.018f, 0.008f, 0xFF7A28, 1.3f, 0, 0, -0.05f);
        }
    }

    private static float cr(int c) {
        return ((c >> 16) & 255) / 255f;
    }

    private static float cg(int c) {
        return ((c >> 8) & 255) / 255f;
    }

    private static float cb(int c) {
        return (c & 255) / 255f;
    }

    private final float[] sx = new float[3], sy = new float[3];

    private void sprite(int kind, float x, float y, float z, float size, int c, float bright, float alpha) {
        for (int i = 0; i < 3; i++) {
            sx[i] = head[i * 3] * size;
            sy[i] = head[i * 3 + 1] * size;
        }
        fxBatch.sprite(x, y, z, sx, sy, cr(c) * bright, cg(c) * bright, cb(c) * bright, alpha, kind);
    }

    /** Panneau vertical tourné vers le joueur (failles). */
    private void facing(float kind, float x, float y, float z, float w, float h, int c, float bright, float alpha) {
        float l = Math.max(0.01f, (float) Math.hypot(x, z));
        sx[0] = -z / l * w;
        sx[1] = 0;
        sx[2] = x / l * w;
        sy[0] = 0;
        sy[1] = h;
        sy[2] = 0;
        fxBatch.sprite(x, y, z, sx, sy, cr(c) * bright, cg(c) * bright, cb(c) * bright, alpha, kind);
    }

    private void beam(float x0, float y0, float z0, float x1, float y1, float z1, float w0, float w1, int c, float k, int kind) {
        fxBatch.beam(x0, y0, z0, x1, y1, z1, eye[0], eye[1], eye[2], w0, w1, cr(c) * k, cg(c) * k, cb(c) * k, 0, kind);
    }

    private final float[] mz = new float[3];

    private void fillFx(Sim s) {
        if (!opt.ar && arena == Arenas.ROOF && opt.quality > 0) {
            for (int i = 0; i < (opt.quality > 1 ? 150 : 70); i++) {
                float x = rain[i * 3], y = rain[i * 3 + 1], z = rain[i * 3 + 2];
                if (x * x + z * z < 0.5f) continue;
                beam(x, y, z, x + 0.03f, y + 0.32f, z, 0.0022f, 0.0022f, 0x8090B0, 0.5f, Gfx.RAIN);
            }
        }
        if (s == null) {
            fx.draw(fxBatch, head, eye[0], eye[1], eye[2]);
            return;
        }
        float fl = s.cfg.floor;
        for (Sim.Rift f : s.rifts) {
            float open = M4.smooth(0, 0.45f, f.age) * (f.permanent ? 1 : M4.smooth(f.life, f.life - 0.5f, f.age));
            if (f.close > 0) open *= Math.max(0, 1 - f.close / 1.1f);
            if (open <= 0.01f) continue;
            float w = f.size * (0.5f + 0.5f * open) * 0.95f * open, h = f.size * 1.18f;
            facing(Gfx.RIFT, f.x * 1.04f, f.y, f.z * 1.04f, w * 1.2f, h * 1.2f, f.color, 1.15f, M4.clamp(open * 1.4f, 0, 1));
            if (opt.quality > 0) sprite(Gfx.GLOW, f.x, f.y, f.z, f.size * 2.1f, f.color, 0.28f * open, 0);
            // Lueur au sol
            sx[0] = f.size * 1.5f;
            sx[1] = sx[2] = 0;
            sy[0] = sy[1] = 0;
            sy[2] = f.size * 1.5f;
            fxBatch.sprite(f.x * 0.96f, fl + 0.02f, f.z * 0.96f, sx, sy, cr(f.color) * 0.35f * open, cg(f.color) * 0.35f * open, cb(f.color) * 0.35f * open, 0, Gfx.GLOW);
            for (int i = 0; i < f.anchors; i++) {
                if (f.ahp[i] <= 0) continue;
                sprite(Gfx.GLOW, f.ax[i], f.ay[i], f.az[i], 0.42f, 0xFFB040, 0.9f, 0);
                sprite(Gfx.DISC, f.ax[i], f.ay[i], f.az[i], 0.13f, 0xFFD890, 1, 0.9f);
                sprite(Gfx.RING, f.ax[i], f.ay[i], f.az[i], 0.27f + 0.02f * (float) Math.sin(time * 9 + i), 0xFFB040, 0.9f, 0);
                beam(f.ax[i], f.ay[i], f.az[i], f.x, f.y, f.z, 0.05f, 0.12f, f.color, 0.7f, Gfx.BOLT);
            }
        }
        for (Sim.Enemy e : s.enemies) {
            if (e.state == Sim.DEAD) continue;
            // Trait de visée des tireurs d'élite : il clignote puis se fige
            if (e.state == Sim.AIM && (e.type == Sim.LANCER || e.type == Sim.ARCHON && e.attack == 1)) {
                s.muzzle(e, false);
                System.arraycopy(s.mz, 0, mz, 0, 3);
                boolean lock = e.aim >= 0.8f;
                float k = lock ? 1.8f : 0.35f + 0.5f * e.aim;
                beam(mz[0], mz[1], mz[2], e.beamX, e.beamY, e.beamZ, lock ? 0.022f : 0.011f, lock ? 0.03f : 0.006f, lock ? 0xFFFFFF : hud.bad(), k, Gfx.BEAM);
                sprite(Gfx.FLARE, mz[0], mz[1], mz[2], 0.12f + 0.35f * e.aim, hud.tint(e.type), 1.3f, 0);
            } else if (e.attacker && e.aim > 0.05f && e.rig.gunBone >= 0 && e.type != Sim.HOUND && e.type != Sim.URCHIN) {
                s.muzzle(e, false);
                sprite(Gfx.GLOW, s.mz[0], s.mz[1], s.mz[2], (0.07f + 0.22f * e.aim) * Math.max(1, e.size * 0.7f), hud.tint(e.type), 0.6f + e.aim, 0);
            }
            // Lien du Tisseur vers ceux qu'il protège
            if (e.type == Sim.WEAVER) {
                int n = 0;
                for (Sim.Enemy o : s.enemies) {
                    if (o == e || o.shieldBy <= 0 || !o.alive() || n >= 3 || M4.len(o.x - e.x, o.cy() - e.y, o.z - e.z) > 6.5f) continue;
                    beam(e.x, e.y, e.z, o.x, o.cy(), o.z, 0.05f, 0.05f, 0x40FF90, 0.8f, Gfx.BOLT);
                    n++;
                }
            }
            if (e.shieldBy > 0) sprite(Gfx.BUBBLE, e.x, e.cy(), e.z, Math.max(e.rig.radius, e.rig.height * 0.56f) * e.size * 1.08f, 0x40FF90, 0.5f, 0);
            if (e.state == Sim.HELD) sprite(Gfx.BUBBLE, e.x, e.cy(), e.z, 0.5f, 0x60D8FF, 0.7f, 0);
        }
        for (Sim.Shot q : s.shots) {
            int c = q.caught || q.thrown ? 0x70E0FF : q.color;
            float v = M4.len(q.vx, q.vy, q.vz), r = q.r;
            if (!q.caught && v > 0.1f) {
                float tail = q.kind == Sim.Shot.SMALL ? 0.05f : q.kind == Sim.Shot.MISSILE ? 0.05f : 0.075f;
                beam(q.x - q.vx * tail, q.y - q.vy * tail, q.z - q.vz * tail, q.x, q.y, q.z, r * 0.2f, r * 1.3f, c, 1.1f, Gfx.BEAM);
            }
            if (q.kind == Sim.Shot.MISSILE && !q.caught && fx.rnd.nextFloat() < 0.5f) fx.smoke(q.x, q.y, q.z, 1, 0.05f, 0.09f, 0x707070, 0.35f, 0.7f);
            sprite(Gfx.GLOW, q.x, q.y, q.z, r * (q.kind == Sim.Shot.ORB ? 3.2f : 3.8f), c, 1.2f, 0);
            sprite(Gfx.DISC, q.x, q.y, q.z, r * 0.62f, 0xFFFFFF, 1, 0.95f);
            if (q.kind == Sim.Shot.ORB || q.kind == Sim.Shot.SHELL) sprite(Gfx.RING, q.x, q.y, q.z, r * 1.7f, c, 1.1f, 0);
            if (q.kind == Sim.Shot.SHELL && !q.caught && !q.thrown) {
                // Point de chute annoncé au sol
                float k = 0.35f + 0.1f * (float) Math.sin(time * 14);
                sx[0] = 1.1f; sx[1] = sx[2] = 0; sy[0] = sy[1] = 0; sy[2] = 1.1f;
                fxBatch.sprite(s.leanX, fl + 0.03f, s.leanZ - 0.4f, sx, sy, k, k * 0.5f, 0.05f, 0, Gfx.RING);
            }
        }
        for (Sim.Round r : s.rounds) {
            int c = r.missile ? 0xFFB050 : 0x60FF90;
            float l = Math.max(0.1f, M4.len(r.vx, r.vy, r.vz)), t = (r.missile ? 0.45f : 0.6f) / l;
            beam(r.x - r.vx * t, r.y - r.vy * t, r.z - r.vz * t, r.x, r.y, r.z, 0.01f, r.missile ? 0.035f : 0.07f, c, 1.5f, Gfx.BEAM);
            sprite(Gfx.GLOW, r.x, r.y, r.z, r.missile ? 0.16f : 0.34f, c, 1.4f, 0);
            if (fx.rnd.nextFloat() < 0.6f * fx.density) fx.smoke(r.x, r.y, r.z, 1, 0.04f, r.missile ? 0.08f : 0.12f, r.missile ? 0x8A8A90 : 0x3A7A55, 0.4f, 0.6f);
        }
        for (Sim.Trace t : s.traces) {
            float f = 1 - t.age / t.life;
            if (t.kind == 0) {
                float a = t.age / t.life, b = Math.min(1, a + 0.4f);
                beam(M4.lerp(t.x0, t.x1, a * 0.7f), M4.lerp(t.y0, t.y1, a * 0.7f), M4.lerp(t.z0, t.z1, a * 0.7f), M4.lerp(t.x0, t.x1, b), M4.lerp(t.y0, t.y1, b), M4.lerp(t.z0, t.z1, b), t.width * 0.4f, t.width, t.color, 1.4f, Gfx.BEAM);
            } else if (t.kind == 2) {
                beam(t.x0, t.y0, t.z0, t.x1, t.y1, t.z1, t.width * 5, t.width * 6, t.color, 1.5f, Gfx.BOLT);
            } else {
                beam(t.x0, t.y0, t.z0, t.x1, t.y1, t.z1, t.width * f, t.width * 1.6f * f, t.color, 2 * f, Gfx.BEAM);
                if (t.kind == 1) beam(t.x0, t.y0, t.z0, t.x1, t.y1, t.z1, t.width * 4 * (1.2f - f), t.width * 4 * (1.2f - f), t.color, 0.7f * f, Gfx.BOLT);
            }
        }
        for (Sim.Pickup q : s.pickups) {
            int c = (q.kind & 15) == 0 ? 0x70F0A0 : (q.kind & 15) == 1 ? 0xFFD060 : 0xFFA840;
            float b = (float) Math.sin(time * 3 + q.x) * 0.05f;
            sprite(Gfx.GLOW, q.x, q.y + b, q.z, 0.42f, c, 0.8f, 0);
            sprite(Gfx.BUBBLE, q.x, q.y + b, q.z, 0.19f, c, 1.1f, 0);
            sprite(Gfx.DISC, q.x, q.y + b, q.z, 0.07f, 0xFFFFFF, 1, 1);
            if (q.age > 0.5f) beam(q.x, fl, q.z, q.x, q.y + b, q.z, 0.05f, 0.012f, c, 0.35f, Gfx.BEAM);
        }
        if (s.beacon != null && s.beacon.hp > 0) sprite(Gfx.GLOW, s.beacon.x, s.beacon.y + 1.1f, s.beacon.z, 0.5f, s.beacon.flash > 0.1f ? hud.bad() : 0x50E0FF, 0.8f, 0);
        // Visée : fin trait de l'arme au point visé
        if (opt.laser && state == PLAY && s.reload <= 0) {
            float[] m = s.muzzlePos;
            beam(m[0], m[1], m[2], s.aimPoint[0], s.aimPoint[1], s.aimPoint[2], 0.0016f, 0.006f, Weapons.ALL[s.weapon()].color, 0.32f, Gfx.BEAM);
        }
        if (s.muzzle > 0) {
            float[] m = s.muzzlePos;
            int c = Weapons.ALL[s.weapon()].color;
            sprite(Gfx.FLARE, m[0], m[1], m[2], (0.09f + 0.07f * s.muzzle) * (opt.flashReduced ? 0.6f : 1), c, 1.2f * s.muzzle, 0);
        }
        if (s.charge > 0) sprite(Gfx.FLARE, s.muzzlePos[0], s.muzzlePos[1], s.muzzlePos[2], 0.05f + 0.13f * s.charge, Weapons.ALL[s.weapon()].color, 1.3f, 0);
        if (s.held() > 0 || s.gauntlet && s.gauntletE > 0) {
            float cx = s.handPos[0] + s.aimDir[0] * 0.95f, cy = s.handPos[1] + s.aimDir[1] * 0.95f + 0.12f, cz = s.handPos[2] + s.aimDir[2] * 0.95f;
            sprite(Gfx.BUBBLE, cx, cy, cz, 0.36f + 0.02f * (float) Math.sin(time * 12), 0x60D8FF, 0.65f, 0);
        }
        fx.draw(fxBatch, head, eye[0], eye[1], eye[2]);
    }

    // --- Événements de la partie ---

    @Override
    public void fx(int id, float x, float y, float z, float power) {
        sound.fx(id, x, y, z, power);
        Sim s = sim;
        boolean calm = opt.flashReduced;
        switch (id) {
            case Sim.FX_SHOT: {
                int w = Math.min(Weapons.COUNT - 1, (int) power);
                fx.light(x, y, z, Weapons.ALL[w].color, calm ? 0.5f : 1.3f, 2.2f);
                buzz(w == Weapons.THUNDER || w == Weapons.COMET ? 45 : w == Weapons.NEEDLE ? 60 : w == Weapons.ARC ? 12 : 18, w == Weapons.THUNDER ? 255 : w == Weapons.ARC ? 60 : 140);
                if (w == Weapons.THUNDER) fx.smoke(x, y, z, 2, 0.15f, 0.1f, 0x606060, 0.3f, 0.5f);
                break;
            }
            case Sim.FX_HIT:
                fx.sparks(x, y, z, 5 + (int) (power * 6), 3, 0xFFC070, 0.012f, 0.3f);
                fx.glow(x, y, z, 0.1f + 0.1f * power, 0xFFC890, 0.09f, 1.3f);
                break;
            case Sim.FX_CRIT:
                fx.sparks(x, y, z, 14, 4.5f, 0xFFE070, 0.015f, 0.42f);
                fx.flare(x, y, z, 0.3f + 0.2f * power, 0xFFD050, 0.14f);
                fx.ring(x, y, z, 0.05f, 0.34f, 0xFFD050, 0.2f);
                break;
            case Sim.FX_ARMOR:
                fx.sparks(x, y, z, 7, 5, 0xB8D8FF, 0.009f, 0.22f);
                break;
            case Sim.FX_PART:
                fx.sparks(x, y, z, 16, 4, 0xFF9040, 0.016f, 0.6f);
                fx.smoke(x, y, z, 3, 0.4f, 0.22f * Math.max(1, power * 1.8f), 0x303238, 0.5f, 0.9f);
                fx.ring(x, y, z, 0.1f, 0.6f, 0xFFA050, 0.28f);
                break;
            case Sim.FX_KILL:
                fx.sparks(x, y, z, (int) (26 * power), 5.5f, 0xFFB050, 0.02f, 0.8f);
                fx.smoke(x, y, z, (int) (6 * power), 0.9f, 0.4f * power, 0x26282E, 0.6f, 1.3f);
                fx.glow(x, y, z, 0.8f * Math.min(1.8f, power), 0xFF9040, 0.18f, calm ? 0.5f : 1.0f);
                fx.ring(x, y, z, 0.2f, 1.6f * power, 0xFFB060, 0.35f);
                fx.light(x, y, z, 0xFF9040, 3 * power, 1);
                buzz(25, 120);
                break;
            case Sim.FX_BOOM:
                fx.glow(x, y, z, 1.25f * power, 0xFF8030, 0.2f, calm ? 0.5f : 1.0f);
                fx.sparks(x, y, z, (int) (34 * power), 8 * power, 0xFFC060, 0.024f, 0.8f);
                fx.smoke(x, y, z, (int) (9 * power) + 2, 1.4f * power, 0.65f * power, 0x2A2422, 0.65f, 1.5f);
                fx.add(Gfx.RING, x, y, z, 0, 0, 0, 0.3f, 0.3f, 1.9f * power, 0xFFA050, 0.55f, 0, 0, 0);
                fx.light(x, y, z, 0xFF8030, 6 * power, 0.8f);
                buzz(60, (int) M4.clamp(260 / Math.max(1, M4.len(x, y, z) * 0.4f), 40, 255));
                break;
            case Sim.FX_ESHOT:
                fx.flare(x, y, z, 0.24f, 0xFFB070, 0.1f);
                break;
            case Sim.FX_HURT:
                buzz(power > 0.7f ? 160 : 80, 255);
                break;
            case Sim.FX_CATCH:
                fx.ring(x, y, z, 0.32f, 0.08f, 0x70E0FF, 0.22f);
                fx.sparks(x, y, z, 6, 1.5f, 0x90E8FF, 0.01f, 0.35f);
                buzz(20, 110);
                break;
            case Sim.FX_THROW:
                fx.ring(x, y, z, 0.1f, 0.8f, 0x70E0FF, 0.3f);
                buzz(50, 220);
                break;
            case Sim.FX_RIFT:
                fx.light(x, y, z, 0xFF60A0, 2.5f, 0.35f);
                fx.sparks(x, y, z, 14, 2.2f, 0xFF90C0, 0.014f, 0.9f);
                break;
            case Sim.FX_RIFT_CLOSE:
                fx.ring(x, y, z, 1.8f, 0.1f, 0xFF60A0, 0.6f);
                fx.sparks(x, y, z, 50, 5, 0xFFA0D0, 0.02f, 1.1f);
                hud.banner("FAILLE REFERMÉE", Hud.GREEN);
                break;
            case Sim.FX_INTERCEPT:
                fx.ring(x, y, z, 0.05f, 0.5f, 0x90F0FF, 0.25f);
                fx.sparks(x, y, z, 12, 3, 0xB0F0FF, 0.012f, 0.4f);
                break;
            case Sim.FX_WALL:
                fx.sparks(x, y + 0.02f, z, 5, 2.2f, 0xFFD0A0, 0.009f, 0.3f);
                if (fx.rnd.nextFloat() < 0.5f) fx.smoke(x, y + 0.05f, z, 1, 0.1f, 0.14f, 0x707070, 0.3f, 0.6f);
                break;
            case Sim.FX_STEP:
                if (power > 0.4f) fx.smoke(x, y + 0.05f, z, 2, 0.5f * power, 0.35f * power, 0x6A6460, 0.3f, 0.8f);
                break;
            case Sim.FX_LAND:
                fx.smoke(x, y + 0.03f, z, power > 0.3f ? 4 : 1, power, 0.3f * power + 0.06f, 0x6A6460, 0.35f, 0.7f);
                break;
            case Sim.FX_LEAP:
                fx.smoke(x, y + 0.05f, z, 3, 0.6f, 0.25f, 0x6A6460, 0.4f, 0.7f);
                break;
            case Sim.FX_BEAM:
                fx.light(x, y, z, 0xB070FF, 4, 1);
                fx.flare(x, y, z, 0.8f, 0xC090FF, 0.2f);
                break;
            case Sim.FX_ARC:
                fx.light(x, y, z, 0x90B0FF, 1.2f, 2);
                break;
            case Sim.FX_WAVE:
                if (dir != null && dir.mission == null) hud.banner("VAGUE " + (int) (power + 1), Hud.CYAN);
                else if (dir != null && dir.mission.kind == Missions.ELIMINATE) hud.banner("VAGUE " + (int) (power + 1) + " / " + dir.mission.waves.size(), Hud.CYAN);
                break;
            case Sim.FX_BOSS:
                hud.banner("CONTACT LOURD", hud.bad());
                buzz(300, 160);
                break;
            case Sim.FX_BOSS_PHASE:
                hud.banner(power < 2 ? "IL CHANGE DE RYTHME" : "DERNIÈRE PHASE", Hud.ORANGE);
                fx.ring(x, y, z, 0.5f, 5, 0xFF6040, 0.8f);
                break;
            case Sim.FX_CLEAR:
                hud.banner(dir != null && dir.mode == Director.TRAINING ? "COMBINAISON VALIDÉE" : "MISSION ACCOMPLIE", Hud.GOLD);
                break;
            case Sim.FX_COMBO:
                hud.banner("ENCHAÎNEMENT " + (int) power, Hud.GOLD);
                break;
            case Sim.FX_OVERDRIVE:
                hud.banner("SURCHARGE", Hud.GOLD);
                buzz(120, 200);
                break;
            case Sim.FX_PERFECT:
                if (s != null) text("RECHARGE PARFAITE", s.aimPoint[0] * 0.5f, s.aimPoint[1] * 0.5f + 0.25f, s.aimPoint[2] * 0.5f, 0xFFD060, 0.85f);
                buzz(35, 200);
                break;
            case Sim.FX_SHIELD_BREAK:
                buzz(220, 255);
                hud.banner("BOUCLIER À PLAT", hud.bad());
                break;
            case Sim.FX_PICKUP:
                buzz(30, 120);
                break;
            default:
                break;
        }
    }

    private void buzz(int ms, int strength) {
        if (opt.vibration && !demo) host.vibrate(ms, strength);
    }

    @Override
    public void text(String t, float x, float y, float z, int rgb, float size) {
        if (!opt.damageText && size < 0.95f) return;
        hud.float_(t, x, y, z, rgb, size);
    }

    @Override
    public void say(String line, boolean urgent) {
        hud.subtitle(line);
        sound.say(line, urgent);
    }

    // --- Rendu ---

    private final float[] view = new float[16], proj = new float[16], vp = new float[16], headVp = new float[16], shift = new float[16], inv = new float[16], skyView = new float[16];
    private final float[] rows = new float[80 * 3], camView = new float[16];
    private static final float[] STRAIGHT = {1, 0, 0, 0, 1, 0, 0, 0, 1};
    private static final float[] IDENT = M4.identity();

    private void lighting(Gfx.Prog p) {
        // Quatre lumières brèves les plus fortes
        float[] l = new float[16], c = new float[16];
        Fx.Light[] all = fx.lights.clone();
        Arrays.sort(all, (a, b) -> Float.compare(b.k, a.k));
        for (int i = 0; i < 4; i++) {
            l[i * 4] = all[i].x;
            l[i * 4 + 1] = all[i].y;
            l[i * 4 + 2] = all[i].z;
            l[i * 4 + 3] = all[i].k;
            c[i * 4] = all[i].r;
            c[i * 4 + 1] = all[i].g;
            c[i * 4 + 2] = all[i].b;
        }
        p.v4s("uL", l, 4).v4s("uLc", c, 4).v3("uSun", look.sunDir).v3("uSunC", look.sunCol).v3("uTop", look.ambTop).v3("uLow", look.ambLow)
                .v3("uFog", look.fog).v4("uFogR", look.fogNear, look.fogFar, 1, 0).v3("uEye", eye).f("uT", time % 1000);
    }

    /** Matrices des os en lignes ; mirror : reflet par rapport au sol. */
    private void bones(Gfx.Prog p, float[][] world, int n, boolean mirror, float floor) {
        for (int b = 0; b < n; b++) {
            float[] m = world[b];
            for (int r = 0; r < 3; r++) {
                float sg = mirror && r == 1 ? -1 : 1;
                int o = (b * 3 + r) * 4;
                rows[o] = m[r] * sg;
                rows[o + 1] = m[4 + r] * sg;
                rows[o + 2] = m[8 + r] * sg;
                rows[o + 3] = m[12 + r] * sg + (mirror && r == 1 ? 2 * floor : 0);
            }
        }
        glUniform4fv(p.u("uB"), n * 3, rows, 0);
    }

    private boolean inView(float x, float z, float r) {
        float hx = head[0] * x + head[6] * z, hz = -(head[2] * x + head[8] * z);
        return Math.abs(Math.atan2(hx, hz)) < Math.toRadians(58) + r / Math.max(0.5f, Math.hypot(x, z));
    }

    private void drawEnemy(Gfx.Prog p, Sim.Enemy e, boolean mirror, float floor, boolean full) {
        Gfx.GpuMesh g = gpu(e.rig);
        bones(p, e.world, e.rig.bones, mirror, floor);
        if (full) {
            int c = hud.tint(e.type);
            float dis = e.state == Sim.DEAD ? M4.clamp(e.t / 1.3f, 0, 1) : 1 - M4.smooth(0.12f, 0.95f, e.appear);
            p.v4("uFx", dis, opt.flashReduced ? e.flash * 0.5f : e.flash, 1.5f, 8.5f / Math.max(1, e.size * 0.6f))
                    .v3("uTint", cr(c), cg(c), cb(c)).v4("uMisc", e.attacker ? e.aim : 0, 0, e.shieldBy > 0 ? 0.6f : 0, 1);
        }
        for (int b = 0; b < e.rig.bones; b++) if (e.boneScale[b] > 0.01f) g.draw(b);
    }

    private final float[][] dw = new float[Rig.MAX_BONES][16];

    private void drawDebris(Gfx.Prog p, Sim.Debris d, boolean mirror, float floor, boolean full) {
        Rig r = d.rig;
        for (int b = 0; b < r.bones; b++) if (r.under(b, d.bone)) {
            float[] m = dw[b];
            if (b == d.bone) {
                M4.setIdentity(m);
                M4.translate(m, d.x, d.y, d.z);
                M4.rotY(m, d.ay);
                M4.rotX(m, d.ax);
                M4.rotZ(m, d.az);
                float k = d.size * M4.clamp(d.life / 0.6f, 0, 1);
                M4.scale(m, k, k, k);
            } else {
                System.arraycopy(dw[r.parent[b]], 0, m, 0, 16);
                M4.translate(m, r.pivot[b][0], r.pivot[b][1], r.pivot[b][2]);
            }
        }
        bones(p, dw, r.bones, mirror, floor);
        if (full) p.v4("uFx", 0, 0, 0.4f + 0.5f * (float) Math.max(0, Math.sin(time * 23 + d.orbit * 9 + d.bone)), 8.5f).v3("uTint", cr(d.tint), cg(d.tint), cb(d.tint)).v4("uMisc", d.caught || d.thrown ? 1 : 0, 0, 0, 1);
        Gfx.GpuMesh g = gpu(r);
        for (int b = 0; b < r.bones; b++) {
            if (!r.under(b, d.bone)) continue;
            // Les sous-pièces détachables volent de leur côté
            boolean own = b == d.bone;
            for (int q = b; !own && q >= 0; q = r.parent[q]) {
                if (q == d.bone) own = true;
                else {
                    boolean part = false;
                    for (Rig.Part pt : r.parts) part |= pt.detach && pt.bone == q;
                    if (part) break;
                }
            }
            if (own) g.draw(b);
        }
    }

    private final float[][] one = {new float[16], new float[16], new float[16], new float[16], new float[16], new float[16]};

    private void drawGun(Gfx.Prog p, int w, float[] base, float spin, Sim s) {
        Rig g = guns[w];
        for (int b = 0; b < g.bones; b++) {
            System.arraycopy(base, 0, one[b], 0, 16);
            M4.translate(one[b], g.pivot[b][0], g.pivot[b][1], g.pivot[b][2]);
            if (s != null) {
                if (b == 1) M4.translate(one[b], 0, 0, 0.045f * s.recoil);
                if (b == 2) M4.rotZ(one[b], spin);
                if (b == 3 && s.reload > 0) {
                    float k = s.reloadProgress(), out = k < 0.45f ? M4.smooth(0.05f, 0.35f, k) : 1 - M4.smooth(0.55f, 0.85f, k);
                    M4.translate(one[b], 0, -0.16f * out, 0.02f * out);
                }
            } else if (b == 2) M4.rotZ(one[b], spin);
        }
        bones(p, one, g.bones, false, 0);
        int c = Weapons.ALL[w].color;
        float ch = s == null ? 0 : s.charge;
        p.v4("uFx", 0, 0, 1.1f, 22).v3("uTint", cr(c), cg(c), cb(c)).v4("uMisc", ch, 0, 0, 1);
        gpu(g).draw();
    }

    private float spin, spinV;
    private final float[] gm = new float[16];

    private void drawSuit(Gfx.Prog p, Sim s) {
        spinV += ((s.trigger && s.reload <= 0 ? 16 : 0.6f) * (s.weapon() == Weapons.COMET ? 0.2f : 1) - spinV) * 0.06f;
        spin += spinV * 0.008f;
        drawGun(p, s.weapon(), gunM, spin, s);
        if (gauntletUp > 0.02f) {
            float c = (float) Math.cos(bodyYaw[0]), sn = (float) Math.sin(bodyYaw[0]), side = opt.leftHand ? 0.2f : -0.2f;
            float[] m = gm;
            float x = side * c - 0.42f * sn, z = -side * sn - 0.42f * c;
            M4.setIdentity(m);
            M4.translate(m, x + s.leanX, -0.55f + 0.33f * gauntletUp + s.leanY, z + s.leanZ);
            M4.rotY(m, bodyYaw[0]);
            M4.rotX(m, 1.25f);
            for (int b = 0; b < gauntletRig.bones; b++) {
                System.arraycopy(m, 0, one[b], 0, 16);
                M4.translate(one[b], gauntletRig.pivot[b][0], gauntletRig.pivot[b][1], gauntletRig.pivot[b][2]);
                if (b > 0) M4.rotX(one[b], -0.18f + 0.07f * (float) Math.sin(time * 5 + b));
            }
            bones(p, one, gauntletRig.bones, false, 0);
            p.v4("uFx", 0, 0, 1.4f, 22).v3("uTint", 0.4f, 0.85f, 1).v4("uMisc", 0.3f, 0, 0, 1);
            gpu(gauntletRig).draw();
        }
    }

    private void drawShow(Gfx.Prog p) {
        int en = showEnemy, w = showWeapon;
        showT += 0.007f;
        if (en >= 0) {
            int key = en * 2 + (showFem ? 1 : 0);
            if (showSim == null) showSim = new Sim(new Sim.Config(), new NoOut());
            if (key != showKey) {
                showKey = key;
                Sim.Config c = new Sim.Config();
                c.floor = -0.95f;
                showSim = new Sim(c, new NoOut());
                showE = showSim.spawn(en, 0, 3);
                showE.rig = showFem && Sim.rigF(en) != null ? Sim.rigF(en) : Sim.rig(en);
                showE.partHp = new float[showE.rig.parts.size()];
                showE.partOff = new boolean[showE.rig.parts.size()];
                showE.state = Sim.REST;
                showE.appear = 1;
                float h = Math.max(showE.rig.height, showE.rig.radius * (showE.rig.human || en == Sim.COLOSSUS ? 1.6f : 2.5f));
                showE.size = 1.45f / h;
                showE.y = showE.rig.rest > 0 ? -0.95f : -0.2f;
            }
            showSim.time = time;
            showE.x = 0.98f;
            showE.z = -2.25f;
            showE.yaw = showT * 1.1f;
            showE.speedNow = 0;
            showSim.pose(showE);
            drawEnemy(p, showE, false, 0, true);
        } else if (w >= 0) {
            float[] m = gm;
            M4.setIdentity(m);
            M4.translate(m, 0.95f, -0.05f, -1.9f);
            M4.rotY(m, showT * 1.2f);
            M4.scale(m, 1.75f, 1.75f, 1.75f);
            M4.translate(m, 0, 0, 0.08f);
            drawGun(p, w, m, showT * 3, null);
        }
    }

    static class NoOut implements Sim.Out {
        public void fx(int id, float x, float y, float z, float power) {
        }

        public void text(String t, float x, float y, float z, int rgb, float size) {
        }

        public void say(String line, boolean urgent) {
        }
    }

    // L'intérieur du casque ne bouge pas par rapport aux yeux : il est calculé une fois par œil, puis recopié
    private Gfx.Prog pCopy;
    private final int[] helmetTex = new int[2];
    private final long[] helmetKey = new long[2];
    private int helmetSize;

    private void drawHelmet(int eyeIndex) {
        int[] v = new int[4], fb = new int[1];
        glGetIntegerv(GL_VIEWPORT, v, 0);
        long key = java.util.Arrays.hashCode(headVp) * 31L + (opt.ar ? 9 : arena) * 7 + (int) helmetHalf;
        if (helmetSize != v[2]) {
            helmetSize = v[2];
            helmetKey[0] = helmetKey[1] = key + 1;
            glGenTextures(2, helmetTex, 0);
        }
        if (helmetKey[eyeIndex] != key) {
            helmetKey[eyeIndex] = key;
            glGetIntegerv(GL_FRAMEBUFFER_BINDING, fb, 0);
            int[] rb = new int[2], f = new int[2];
            glActiveTexture(GL_TEXTURE0);
            glBindTexture(GL_TEXTURE_2D, helmetTex[eyeIndex]);
            glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA, v[2], v[3], 0, GL_RGBA, GL_UNSIGNED_BYTE, null);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
            glGenRenderbuffers(2, rb, 0);
            glBindRenderbuffer(GL_RENDERBUFFER, rb[0]);
            glRenderbufferStorageMultisample(GL_RENDERBUFFER, 4, GL_RGBA8, v[2], v[3]);
            glBindRenderbuffer(GL_RENDERBUFFER, rb[1]);
            glRenderbufferStorageMultisample(GL_RENDERBUFFER, 4, GL_DEPTH_COMPONENT24, v[2], v[3]);
            glGenFramebuffers(2, f, 0);
            glBindFramebuffer(GL_FRAMEBUFFER, f[1]);
            glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, helmetTex[eyeIndex], 0);
            glBindFramebuffer(GL_FRAMEBUFFER, f[0]);
            glFramebufferRenderbuffer(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_RENDERBUFFER, rb[0]);
            glFramebufferRenderbuffer(GL_FRAMEBUFFER, GL_DEPTH_ATTACHMENT, GL_RENDERBUFFER, rb[1]);
            glClearColor(0, 0, 0, 0);
            glDepthMask(true);
            glEnable(GL_DEPTH_TEST);
            glDepthFunc(GL_LEQUAL);
            glDisable(GL_BLEND);
            glClear(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT);
            renderHelmet();
            glBindFramebuffer(GL_READ_FRAMEBUFFER, f[0]);
            glBindFramebuffer(GL_DRAW_FRAMEBUFFER, f[1]);
            glBlitFramebuffer(0, 0, v[2], v[3], 0, 0, v[2], v[3], GL_COLOR_BUFFER_BIT, GL_NEAREST);
            glDeleteFramebuffers(2, f, 0);
            glDeleteRenderbuffers(2, rb, 0);
            glBindFramebuffer(GL_FRAMEBUFFER, fb[0]);
        }
        glDepthRangef(0, 0.02f);
        copyHelmet(eyeIndex, 0);
        glDepthRangef(0.02f, 1);
    }

    private void copyHelmet(int eyeIndex, float edges) {
        glDisable(GL_CULL_FACE);
        glActiveTexture(GL_TEXTURE0);
        glBindTexture(GL_TEXTURE_2D, helmetTex[eyeIndex]);
        pCopy.use().f("uE", edges);
        glBindVertexArray(0);
        glDrawArrays(GL_TRIANGLES, 0, 3);
    }

    /** Bords de la vitre, fondus sur l'image déjà dessinée. */
    private void helmetEdges(int eyeIndex) {
        glEnable(GL_BLEND);
        glBlendFunc(GL_ONE, GL_ONE_MINUS_SRC_ALPHA);
        glDisable(GL_DEPTH_TEST);
        copyHelmet(eyeIndex, 1);
        glEnable(GL_DEPTH_TEST);
        glDisable(GL_BLEND);
    }

    private void renderHelmet() {
        glDepthRangef(0, 0.02f);
        pRobot.use();
        lighting(pRobot);
        System.arraycopy(IDENT, 0, one[0], 0, 16);
        bones(pRobot, one, 1, false, 0);
        // L'intérieur du casque a sa propre lumière, à peine teintée par la scène
        pRobot.v3("uSun", 0.2f, 0.75f, 0.63f).v3("uSunC", 0.32f, 0.35f, 0.4f).v3("uTop", 0.10f + look.ambTop[0] * 0.2f, 0.11f + look.ambTop[1] * 0.2f, 0.13f + look.ambTop[2] * 0.2f)
                .v3("uLow", 0.05f + look.ambLow[0] * 0.15f, 0.05f + look.ambLow[1] * 0.15f, 0.06f + look.ambLow[2] * 0.15f).v3("uEye", 0, 0, 0)
                .v4s("uL", new float[16], 4).v4("uFogR", 50, 100, 0, 0)
                .v4("uFx", 0, 0, 1, 14).v3("uTint", 0, 0, 0).v4("uMisc", 0, 0, 0, 1).m4("uVP", headVp);
        glDisable(GL_CULL_FACE);
        helmetMesh.draw();
        glDepthRangef(0.02f, 1);
    }

    @Override
    public void drawEye(int eyeIndex, float[] eyeView, float[] projection) {
        Sim s = sim;
        float ws = worldScale();
        System.arraycopy(projection, 0, proj, 0, 16);
        proj[0] *= ws;
        proj[5] *= ws;
        Matrix.setIdentityM(shift, 0);
        Matrix.translateM(shift, 0, (eyeIndex == 0 ? 1 : -1) * 0.0315f, 0, 0);
        Matrix.multiplyMM(headVp, 0, projection, 0, shift, 0);
        if (demo && s != null || fixedHead) {
            float[] r = new float[16];
            for (int i = 0; i < 3; i++) for (int j = 0; j < 3; j++) r[j * 4 + i] = head[j * 3 + i];
            r[15] = 1;
            Matrix.multiplyMM(camView, 0, shift, 0, r, 0);
        } else {
            System.arraycopy(eyeView, 0, camView, 0, 16);
        }
        Matrix.translateM(view, 0, camView, 0, -eye[0], -eye[1], -eye[2]);
        Matrix.multiplyMM(vp, 0, proj, 0, view, 0);
        float floor = s != null ? s.cfg.floor : Opt.FLOOR[opt.height];
        boolean menu = anyPanel;

        glDisable(GL_BLEND);
        glDepthMask(true);
        glEnable(GL_DEPTH_TEST);
        glDepthFunc(GL_LEQUAL);
        if (opt.ar) {
            glBindVertexArray(0);
            glDisable(GL_CULL_FACE);
            camera.drawStabilized(eyeIndex, camView, proj);
            glEnable(GL_DEPTH_TEST);
            glDepthMask(true);
            if (opt.camLight < 0.99f || opt.night) veil(1 - opt.camLight);
        }
        if (!menu) drawHelmet(eyeIndex);
        glDepthRangef(0.02f, 1);
        glEnable(GL_CULL_FACE);
        glCullFace(GL_BACK);
        boolean refl = !opt.ar && look.reflect > 0 && opt.quality >= 2 && s != null;
        if (!opt.ar && arenaMesh != null) {
            if (refl) {
                glCullFace(GL_FRONT);
                pRobot.use();
                lighting(pRobot);
                pRobot.m4("uVP", vp);
                for (Sim.Enemy e : s.enemies) if (inView(e.x, e.z, 2)) drawEnemy(pRobot, e, true, floor, true);
                glCullFace(GL_BACK);
            }
            pArena.use();
            lighting(pArena);
            pArena.m4("uVP", vp).f("uY", floor).f("uRefl", refl ? look.reflect : 0);
            glEnable(GL_BLEND);
            glBlendFunc(GL_ONE, GL_ONE_MINUS_SRC_ALPHA);
            // Le sol cache le reflet de ce qui est sous lui : profondeur du sol seule
            glDepthFunc(refl ? GL_ALWAYS : GL_LEQUAL);
            if (refl) glDepthFunc(GL_LEQUAL);
            arenaMesh.draw(0);
            glDisable(GL_BLEND);
            arenaMesh.draw(1);
            // Ciel
            pSky.use();
            lighting(pSky);
            System.arraycopy(view, 0, skyView, 0, 16);
            skyView[12] = skyView[13] = skyView[14] = 0;
            float[] t = new float[16];
            Matrix.multiplyMM(t, 0, proj, 0, skyView, 0);
            Matrix.invertM(inv, 0, t, 0);
            pSky.m4("uVP", inv).f("uKind", arena);
            glDepthMask(false);
            glDisable(GL_CULL_FACE);
            glBindVertexArray(0);
            glDrawArrays(GL_TRIANGLES, 0, 3);
            glDepthMask(true);
            glEnable(GL_CULL_FACE);
        }
        if (s != null) {
            if (opt.quality >= 1) shadows(s, floor);
            pRobot.use();
            lighting(pRobot);
            pRobot.m4("uVP", vp);
            for (Sim.Enemy e : s.enemies) if (inView(e.x, e.z, 2)) drawEnemy(pRobot, e, false, floor, true);
            for (Sim.Debris d : s.debris) if (inView(d.x, d.z, 0.5f)) drawDebris(pRobot, d, false, floor, true);
            if (s.beacon != null && s.beacon.hp > 0) drawBeacon(pRobot, s.beacon);
            if (!menu) drawSuit(pRobot, s);
        }
        glDisable(GL_CULL_FACE);
        glEnable(GL_BLEND);
        glBlendFunc(GL_ONE, GL_ONE_MINUS_SRC_ALPHA);
        glDepthMask(false);
        pFx.use().m4("uVP", vp).f("uT", time % 100);
        fxBatch.draw();
        if (s != null && !menu) {
            glDepthRangef(0.02f, 0.02f);
            hud.bind();
            pHud.use().m4("uVP", vp).f("uA", 1);
            hud.world.draw();
            glDepthRangef(0.02f, 1);
        }
        glDepthMask(true);
        if (menu) {
            glBindVertexArray(0);
            glBindBuffer(GL_ARRAY_BUFFER, 0);
            glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, 0);
            if (s != null || !opt.ar) veil(0.45f);
            glEnable(GL_BLEND);
            glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA);
            glDisable(GL_CULL_FACE);
            for (UiPanel p : panels) p.draw(camView, projection);
            Matrix.multiplyMM(inv, 0, projection, 0, camView, 0);
            glDisable(GL_BLEND);
            glClear(GL_DEPTH_BUFFER_BIT);
            if (showEnemy >= 0 || showWeapon >= 0) {
                glEnable(GL_CULL_FACE);
                Arenas.Look was = look;
                look = arLook;
                pRobot.use();
                lighting(pRobot);
                pRobot.m4("uVP", inv).v3("uEye", 0, 0, 0);
                drawShow(pRobot);
                look = was;
                glDisable(GL_CULL_FACE);
            }
            glEnable(GL_BLEND);
            glBlendFunc(GL_ONE, GL_ONE_MINUS_SRC_ALPHA);
            glDisable(GL_DEPTH_TEST);
            pFx.use().m4("uVP", inv).f("uT", time % 100);
            uiBatch.draw();
            glEnable(GL_DEPTH_TEST);
            glDisable(GL_BLEND);
            drawHelmet(eyeIndex);
        }
        helmetEdges(eyeIndex);
        // Affichage fixé au casque
        glEnable(GL_BLEND);
        glBlendFunc(GL_ONE, GL_ONE_MINUS_SRC_ALPHA);
        glDisable(GL_DEPTH_TEST);
        glDisable(GL_CULL_FACE);
        hud.bind();
        pHud.use().m4("uVP", headVp).f("uA", 1);
        if (!menu || s == null) hud.head.draw();
        glDisable(GL_BLEND);
        glEnable(GL_DEPTH_TEST);
        if (s != null && !menu) screens(s);
        if (opt.night) nightTint();
        glDepthRangef(0, 1);
        glBindVertexArray(0);
        glBindBuffer(GL_ARRAY_BUFFER, 0);
        glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, 0);
        glDisable(GL_CULL_FACE);
    }

    private Gfx.Prog pVeil;

    private void fullscreen(float r, float g, float b, float a) {
        if (pVeil == null || !glIsProgram(pVeil.id)) {
            pVeil = new Gfx.Prog("void main(){gl_Position=vec4(gl_VertexID==1?3.:-1.,gl_VertexID==2?3.:-1.,0.,1.);}\n", "out vec4 o;uniform vec4 uC;void main(){o=uC;}\n");
        }
        glEnable(GL_BLEND);
        glDisable(GL_DEPTH_TEST);
        glDisable(GL_CULL_FACE);
        pVeil.use().v4("uC", r, g, b, a);
        glBindVertexArray(0);
        glDrawArrays(GL_TRIANGLES, 0, 3);
        glDisable(GL_BLEND);
        glEnable(GL_DEPTH_TEST);
    }

    private void veil(float k) {
        glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA);
        fullscreen(0, 0, 0, k);
    }

    /** Lumière rouge de nuit : l'image est multipliée par du rouge. */
    private void nightTint() {
        glBlendFunc(GL_DST_COLOR, GL_ZERO);
        fullscreen(0.75f, 0.16f, 0.1f, 1);
    }

    private void shadows(Sim s, float floor) {
        // L'alpha de l'image sert de compteur : chaque point n'est assombri qu'une fois
        float dark = opt.ar ? 0.42f : 0.5f;
        glColorMask(false, false, false, true);
        glClearColor(0, 0, 0, 1 - dark);
        glClear(GL_COLOR_BUFFER_BIT);
        glColorMask(true, true, true, true);
        glEnable(GL_BLEND);
        glBlendFuncSeparate(GL_ZERO, GL_DST_ALPHA, GL_ONE, GL_ZERO);
        glDepthMask(false);
        glDisable(GL_CULL_FACE);
        pShadow.use().m4("uVP", vp).v4("uS", look.sunDir[0], look.sunDir[1], look.sunDir[2], floor);
        for (Sim.Enemy e : s.enemies) if (e.appear > 0.4f && e.state != Sim.DEAD && inView(e.x, e.z, 3)) drawEnemy(pShadow, e, false, floor, false);
        for (Sim.Debris d : s.debris) if (inView(d.x, d.z, 1)) drawDebris(pShadow, d, false, floor, false);
        if (s.beacon != null && s.beacon.hp > 0) {
            beaconPose(s.beacon);
            bones(pShadow, one, 2, false, 0);
            gpu(beaconRig).draw();
        }
        glDepthMask(true);
        glDisable(GL_BLEND);
        glEnable(GL_CULL_FACE);
    }

    private void beaconPose(Sim.Beacon b) {
        for (int i = 0; i < 2; i++) {
            M4.setIdentity(one[i]);
            M4.translate(one[i], b.x, b.y + (i == 1 ? 1.1f + 0.03f * (float) Math.sin(time * 2) : 0), b.z);
            if (i == 1) M4.rotY(one[i], time * 1.6f);
        }
    }

    private void drawBeacon(Gfx.Prog p, Sim.Beacon b) {
        beaconPose(b);
        bones(p, one, 2, false, 0);
        p.v4("uFx", 0, b.flash * 0.6f, 1.2f, 6).v3("uTint", 0.3f, 0.9f, 1).v4("uMisc", 0, 0, 0, 1);
        gpu(beaconRig).draw();
    }

    private final float[] sc = new float[3], su = new float[3], sv = new float[3];

    /** Silhouettes des ennemis hors champ sur les écrans du casque. */
    private void screens(Sim s) {
        glDepthRangef(0, 0.02f);
        glEnable(GL_CULL_FACE);
        pScreen.use().m4("uVP", headVp).f("uT", time % 100);
        for (int k = 0; k < 2; k++) {
            int side = k == 0 ? -1 : 1;
            Hud.screenFrame(helmet, side, sc, su, sv);
            float asp = M4.len(sv[0], sv[1], sv[2]) / M4.len(su[0], su[1], su[2]);
            pScreen.v3("uC", sc).v3("uU", su).v3("uV", sv);
            for (Sim.Enemy e : s.enemies) {
                if (!e.alive() || e.onScreen || e.appear < 0.3f) continue;
                float az = Hud.relAz(s, e.x, e.z);
                if ((az < 0) != (side < 0)) continue;
                float l = Math.max(0.5f, (float) Math.hypot(e.x, e.z));
                float size = 3.9f / Math.max(2.5f, l) * 0.24f / 0.29f * (e.boss ? 0.62f : 1);
                int c = hud.tint(e.type);
                pScreen.v4("uQ", Hud.screenX(az, s.cfg.window, side), Hud.screenY((float) Math.toDegrees(Math.atan2(e.cy(), l))), size, asp)
                        .v3("uPos", e.x, e.cy(), e.z).v3("uSide", -e.z / l, 0, e.x / l).v3("uCol", cr(c), cg(c), cb(c))
                        .f("uHot", e.attacker ? e.aim : 0);
                bones(pScreen, e.world, e.rig.bones, false, 0);
                Gfx.GpuMesh g = gpu(e.rig);
                for (int b = 0; b < e.rig.bones; b++) if (e.boneScale[b] > 0.01f) g.draw(b);
            }
        }
        glDisable(GL_CULL_FACE);
        glDepthRangef(0.02f, 1);
    }
}
