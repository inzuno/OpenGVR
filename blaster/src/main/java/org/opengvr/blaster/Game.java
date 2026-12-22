package org.opengvr.blaster;

import android.opengl.GLES20;
import android.opengl.Matrix;
import android.os.SystemClock;

import org.opengvr.core.ControllerState;
import org.opengvr.core.GearVrController;
import org.opengvr.core.VrScene;
import org.opengvr.core.gl.Shapes;
import org.opengvr.core.ui.UiPanel;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Random;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Le jeu et sa scène VR (thread GL) : voyage de planète en planète, vagues de drones puis un boss
 * alien. Le joueur est au centre, les ennemis l'entourent sur 360° ; la manette (ou le regard)
 * vise, la gâchette tire. Les menaces hors du champ de vision sont signalées par une lueur rouge
 * sur le bord, un bip placé dans l'espace et la voix de l'assistant.
 */
public class Game implements VrScene {
    public static final int MENU = 0, INTRO = 1, PLAY = 2, BOSS_INTRO = 3, BOSS = 4, CLEAR = 5, OVER = 6, VICTORY = 7,
            PAUSE = 8;

    public interface Listener {
        /** Changement d'étape (thread GL : à reposter sur le thread principal). */
        void onGameState(int state);
    }

    private static final int DRONE = 0, BOSS_KIND = 1, SATELLITE = 2;
    private static final int BONUS_RAPID = 0, BONUS_LIFE = 1, BONUS_BOMB = 2;
    private static final float IPD = 0.063f;
    private static final float[] CYAN = {0.35f, 0.85f, 1f, 0.9f};
    private static final float[] AIM = {0.4f, 0.8f, 1f, 0.35f};
    private static final float[] DOT = {1f, 1f, 1f, 0.9f};

    private static class Enemy {
        int kind;
        float x, y, z;
        float hp, maxHp, radius;
        float t, fireTimer, orbit, orbitSpeed, targetDist, bob;
        float alpha = 1f;
        boolean shielded;
        int gen;
        float abilityTimer;
        Enemy parent;
    }

    private static class Orb {
        float x, y, z, vx, vy, vz;
        float life = 12f;
    }

    private static class Particle {
        float x, y, z, vx, vy, vz, life, max, r, g, b, size;
    }

    private static class Capsule {
        int type;
        float x, y, z, t;
    }

    private final Audio audio;
    private final GearVrController controller;
    private final Listener listener;
    private final Random rnd = new Random();
    private final Gfx gfx = new Gfx();
    private final Shapes shapes = new Shapes();

    // Panneaux : fixés à la tête (HUD) ou dans l'espace (menus)
    private final List<UiPanel> headPanels = new CopyOnWriteArrayList<>();
    private final List<UiPanel> worldPanels = new CopyOnWriteArrayList<>();
    private final CopyOnWriteArrayList<UiPanel> pendingInit = new CopyOnWriteArrayList<>();
    private volatile UiPanel pointerPanel;
    private volatile int pointerButton = UiPanel.NONE;

    // État de la partie
    private volatile int state = MENU;
    private int resumeState;
    private float stateTime;
    public volatile int level;
    public volatile int score, lives = 3;
    private int toSpawn;
    private float spawnTimer, invuln, rapidTime, fireCooldown, beamTime, flash, pingTimer, voiceTimer;
    private final List<Enemy> enemies = new ArrayList<>();
    private final List<Orb> orbs = new ArrayList<>();
    private final List<Particle> particles = new ArrayList<>();
    private final List<Capsule> capsules = new ArrayList<>();
    private Enemy boss;
    private float bossHpTotal;
    private final ConcurrentLinkedQueue<Runnable> inbox = new ConcurrentLinkedQueue<>();
    private volatile boolean triggerHeld;
    private long lastNs;

    // Visée (monde)
    private final float[] aimO = new float[3], aimD = new float[3], beamEnd = new float[3];
    private boolean usingController;
    private final float[] head = new float[9];
    private final float[] edge = new float[12];
    private final float[] flashColor = new float[3];
    private final float[] rotView = new float[16], eyeView = new float[16];
    private float planetSpin;

    public Game(Audio audio, GearVrController controller, Listener listener) {
        this.audio = audio;
        this.controller = controller;
        this.listener = listener;
    }

    public void addPanel(UiPanel p, boolean headLocked) {
        (headLocked ? headPanels : worldPanels).add(p);
        pendingInit.add(p);
    }

    public UiPanel getPointerPanel() {
        return pointerPanel;
    }

    public int getPointerButton() {
        return pointerButton;
    }

    public int getState() {
        return state;
    }

    /** Exécute une action sur le thread du jeu (actions du joueur, depuis n'importe quel thread). */
    public void post(Runnable r) {
        inbox.add(r);
    }

    public void setTrigger(boolean held) {
        triggerHeld = held;
    }

    // --- Étapes ---

    private void setState(int s) {
        state = s;
        stateTime = 0;
        listener.onGameState(s);
    }

    /** Démarre (ou recommence) une planète. */
    public void startLevel(int lvl, boolean newGame) {
        level = Math.max(0, Math.min(lvl, Planets.ALL.length - 1));
        if (newGame) {
            score = 0;
        }
        lives = 3;
        enemies.clear();
        orbs.clear();
        capsules.clear();
        particles.clear();
        boss = null;
        rapidTime = 0;
        Planets.Planet p = Planets.ALL[level];
        toSpawn = p.drones;
        spawnTimer = 3f;
        setState(INTRO);
        audio.say("Planète " + p.name + ". " + p.drones + " drones en approche.", 0, 0, true);
    }

    public void pause() {
        if (state == PLAY || state == BOSS || state == INTRO || state == BOSS_INTRO) {
            resumeState = state;
            setState(PAUSE);
        }
    }

    public void resume() {
        if (state == PAUSE) {
            state = resumeState;
            listener.onGameState(state);
        }
    }

    public void toMenu() {
        enemies.clear();
        orbs.clear();
        capsules.clear();
        boss = null;
        setState(MENU);
    }

    public boolean playing() {
        return state == PLAY || state == BOSS || state == INTRO || state == BOSS_INTRO;
    }

    /** Bandeau et vie du boss, calculés à chaque image sur le thread du jeu (lecture sans risque). */
    public volatile String hud = "";
    public volatile float bossBar = -1;

    private String hudLine() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < lives; i++) {
            sb.append('♥');
        }
        sb.append("   ").append(score).append(" pts   ").append(Planets.ALL[level].name);
        if (state == PLAY || state == INTRO) {
            sb.append("   drones : ").append(toSpawn + countDrones());
        }
        if (rapidTime > 0) {
            sb.append("   ⚡ tir rapide");
        }
        return sb.toString();
    }

    /** Vie du boss (0..1), ou -1 s'il n'y a pas de boss. */
    private float bossLife() {
        if (boss == null && state != BOSS) {
            return -1;
        }
        float hp = 0;
        for (Enemy e : enemies) {
            if (e.kind == BOSS_KIND) {
                hp += Math.max(0, e.hp);
            }
        }
        return bossHpTotal > 0 ? hp / bossHpTotal : 0;
    }

    private int countDrones() {
        int n = 0;
        for (Enemy e : enemies) {
            if (e.kind == DRONE) {
                n++;
            }
        }
        return n;
    }

    // --- VrScene ---

    @Override
    public void onGlInit() {
        gfx.init();
        shapes.init();
        for (UiPanel p : headPanels) {
            pendingInit.addIfAbsent(p);
        }
        for (UiPanel p : worldPanels) {
            pendingInit.addIfAbsent(p);
        }
        lastNs = 0;
    }

    @Override
    public void onFrame(float[] headRotation) {
        System.arraycopy(headRotation, 0, head, 0, 9);
        long now = System.nanoTime();
        float dt = lastNs == 0 ? 0 : Math.min(0.05f, (now - lastNs) / 1e9f);
        lastNs = now;
        Runnable r;
        while ((r = inbox.poll()) != null) {
            r.run();
        }
        for (UiPanel p : pendingInit) {
            p.glInit();
            pendingInit.remove(p);
        }
        for (UiPanel p : headPanels) {
            p.glUpdate();
        }
        for (UiPanel p : worldPanels) {
            p.glUpdate();
        }

        // Visée : manette si connectée, sinon le regard
        ControllerState cs = controller.getState();
        usingController = cs != null && cs.connected;
        if (usingController) {
            aimO[0] = 0.2f;
            aimO[1] = -0.45f;
            aimO[2] = -0.15f;
            cs.pointingDirection(aimD);
        } else {
            aimO[0] = aimO[1] = aimO[2] = 0;
            aimD[0] = -head[2];
            aimD[1] = -head[5];
            aimD[2] = -head[8];
        }
        updatePanels();

        if (state != PAUSE && state != MENU && state != OVER && state != VICTORY) {
            update(dt);
        } else {
            updateParticles(dt);
        }
        planetSpin += dt * 2f;
        if (!playing()) {
            flash = Math.max(0, flash - dt * 2.5f);
        }
        computeThreats(dt);
        hud = hudLine();
        bossBar = state == BOSS ? bossLife() : -1;
    }

    private void updatePanels() {
        UiPanel hitP = null;
        int hitB = UiPanel.NONE;
        float[] h = new float[3];
        for (int i = worldPanels.size() - 1; i >= 0; i--) {
            UiPanel p = worldPanels.get(i);
            Integer b = p.hit(aimO, aimD, h);
            if (b != null && hitP == null) {
                hitP = p;
                hitB = b;
            }
        }
        pointerPanel = hitP;
        pointerButton = hitB;
    }

    // --- Mise à jour du jeu ---

    private void update(float dt) {
        stateTime += dt;
        invuln = Math.max(0, invuln - dt);
        rapidTime = Math.max(0, rapidTime - dt);
        fireCooldown -= dt;
        beamTime -= dt;
        flash = Math.max(0, flash - dt * 2.5f);
        Planets.Planet planet = Planets.ALL[level];

        switch (state) {
            case INTRO:
                if (stateTime > 4f) {
                    setState(PLAY);
                }
                break;
            case PLAY:
                spawnTimer -= dt;
                int maxAlive = Math.min(6, (level == 0 ? 2 : 3) + level / 3 + (int) (stateTime / 60));
                if (toSpawn > 0 && spawnTimer <= 0 && countDrones() < maxAlive) {
                    enemies.add(spawnDrone());
                    toSpawn--;
                    spawnTimer = Math.max(0.8f, 2.8f - level * 0.2f) * (0.6f + rnd.nextFloat() * 0.8f);
                }
                if (toSpawn == 0 && countDrones() == 0) {
                    orbs.clear();
                    setState(BOSS_INTRO);
                    audio.play(Audio.ALERT);
                    audio.say("Attention ! Le boss " + planet.boss + " arrive. Il " + planet.ability + ".", 0, 0, true);
                }
                break;
            case BOSS_INTRO:
                if (stateTime > 4.5f) {
                    spawnBoss();
                    setState(BOSS);
                }
                break;
            case BOSS:
                boolean alive = false;
                for (Enemy e : enemies) {
                    if (e.kind == BOSS_KIND) {
                        alive = true;
                    }
                }
                if (!alive) {
                    boss = null;
                    orbs.clear();
                    score += 1000 * (level + 1);
                    if (level == Planets.ALL.length - 1) {
                        setState(VICTORY);
                        audio.say("Bravo ! Le système solaire est libéré !", 0, 0, true);
                    } else {
                        setState(CLEAR);
                        audio.say(planet.name + " est libérée ! Cap sur " + Planets.ALL[level + 1].name + ".", 0, 0, true);
                    }
                }
                break;
            case CLEAR:
                break;
            default:
                break;
        }

        // Tir du joueur (gâchette maintenue = tir continu)
        if (triggerHeld && fireCooldown <= 0 && (state == PLAY || state == BOSS || state == BOSS_INTRO)) {
            fire();
            fireCooldown = rapidTime > 0 ? 0.09f : 0.22f;
        }

        updateEnemies(dt, planet);
        updateOrbs(dt);
        updateCapsules(dt);
        updateParticles(dt);
    }

    private Enemy spawnDrone() {
        Enemy e = new Enemy();
        e.kind = DRONE;
        double az = rnd.nextDouble() * 2 * Math.PI;
        double el = Math.toRadians(-12 + rnd.nextDouble() * 40);
        float d = 16f;
        e.x = (float) (Math.cos(el) * Math.sin(az) * d);
        e.y = (float) (Math.sin(el) * d);
        e.z = (float) (-Math.cos(el) * Math.cos(az) * d);
        e.hp = e.maxHp = 1 + (level >= 3 ? 1 : 0) + (level >= 6 ? 1 : 0);
        e.radius = 0.45f;
        e.targetDist = 4.5f + rnd.nextFloat() * 3.5f;
        e.orbitSpeed = (rnd.nextBoolean() ? 1 : -1) * (0.12f + rnd.nextFloat() * 0.18f) * (1 + level * 0.08f);
        e.fireTimer = 4f + rnd.nextFloat() * 2.5f - Math.min(2f, level * 0.3f);
        e.bob = rnd.nextFloat() * 6;
        return e;
    }

    private void spawnBoss() {
        Planets.Planet p = Planets.ALL[level];
        Enemy b = makeBoss(p.bossHp, 1.3f, 0);
        // Devant le joueur, au loin
        float[] fwd = {-head[2], 0, -head[8]};
        float l = (float) Math.sqrt(fwd[0] * fwd[0] + fwd[2] * fwd[2]);
        if (l < 0.1f) {
            fwd[0] = 0;
            fwd[2] = -1;
            l = 1;
        }
        b.x = fwd[0] / l * 20;
        b.y = 3;
        b.z = fwd[2] / l * 20;
        enemies.add(b);
        boss = b;
        bossHpTotal = p.bossHp * (p.power == Planets.SPLIT ? 3 : 1);
        if (p.power == Planets.SATELLITES) {
            for (int i = 0; i < 6; i++) {
                Enemy s = new Enemy();
                s.kind = SATELLITE;
                s.hp = s.maxHp = 3;
                s.radius = 0.4f;
                s.orbit = (float) (i * Math.PI / 3);
                s.parent = b;
                enemies.add(s);
            }
        }
    }

    private Enemy makeBoss(float hp, float radius, int gen) {
        Enemy b = new Enemy();
        b.kind = BOSS_KIND;
        b.hp = b.maxHp = hp;
        b.radius = radius;
        b.gen = gen;
        b.targetDist = 9f;
        b.orbitSpeed = (rnd.nextBoolean() ? 1 : -1) * 0.18f;
        b.fireTimer = 2f;
        b.abilityTimer = 4f;
        return b;
    }

    private void updateEnemies(float dt, Planets.Planet planet) {
        List<Enemy> spawned = new ArrayList<>();
        for (Iterator<Enemy> it = enemies.iterator(); it.hasNext(); ) {
            Enemy e = it.next();
            e.t += dt;
            if (e.hp <= 0) {
                it.remove();
                continue;
            }
            if (e.kind == SATELLITE) {
                // Satellites en orbite autour du boss (ils bloquent les tirs)
                if (e.parent == null || e.parent.hp <= 0) {
                    explode(e.x, e.y, e.z, 0.8f, 0.9f, 1f, 14);
                    it.remove();
                    continue;
                }
                e.orbit += dt * 1.1f;
                e.x = e.parent.x + (float) Math.cos(e.orbit) * 2.6f;
                e.z = e.parent.z + (float) Math.sin(e.orbit) * 2.6f;
                e.y = e.parent.y + (float) Math.sin(e.orbit * 2) * 0.6f;
                continue;
            }
            float d = len(e.x, e.y, e.z);
            // Approche jusqu'à la distance voulue, puis tourne autour du joueur
            if (d > e.targetDist) {
                float speed = (e.kind == BOSS_KIND ? 2.2f : 2.6f) * (1 + level * 0.06f);
                float k = Math.max(0, d - speed * dt) / d;
                e.x *= k;
                e.y *= k;
                e.z *= k;
            }
            float a = e.orbitSpeed * dt;
            float c = (float) Math.cos(a), s = (float) Math.sin(a);
            float nx = e.x * c - e.z * s, nz = e.x * s + e.z * c;
            e.x = nx;
            e.z = nz;
            e.y += (float) Math.sin(e.t * 1.3f + e.bob) * dt * 0.3f;
            e.y = Math.max(-1.5f, Math.min(6f, e.y));

            if (state != PLAY && state != BOSS) {
                continue;
            }
            e.fireTimer -= dt;
            if (e.kind == DRONE) {
                if (e.fireTimer <= 0 && d < e.targetDist + 3) {
                    shoot(e, 0, 0);
                    e.fireTimer = Math.max(1.6f, 5f - level * 0.4f) * (0.7f + rnd.nextFloat() * 0.6f);
                }
            } else {
                bossAbility(e, dt, planet, spawned);
            }
        }
        enemies.addAll(spawned);
    }

    private void bossAbility(Enemy b, float dt, Planets.Planet p, List<Enemy> spawned) {
        b.abilityTimer -= dt;
        b.alpha = 1f;
        b.shielded = false;
        switch (p.power) {
            case Planets.TELEPORT:
                if (b.abilityTimer <= 0) {
                    explode(b.x, b.y, b.z, 0.7f, 0.7f, 1f, 20);
                    double az = rnd.nextDouble() * 2 * Math.PI;
                    b.x = (float) Math.sin(az) * 9;
                    b.z = (float) -Math.cos(az) * 9;
                    b.y = rnd.nextFloat() * 4;
                    b.abilityTimer = 3.5f;
                }
                if (b.fireTimer <= 0) {
                    shoot(b, 0, 0);
                    b.fireTimer = 1.1f;
                }
                break;
            case Planets.SPREAD:
                if (b.fireTimer <= 0) {
                    for (int i = -2; i <= 2; i++) {
                        shoot(b, i * 0.22f, 0);
                    }
                    b.fireTimer = 2.6f;
                }
                break;
            case Planets.SUMMON:
                if (b.abilityTimer <= 0 && countDrones() < 4) {
                    spawned.add(spawnDrone());
                    spawned.add(spawnDrone());
                    b.abilityTimer = 9f;
                    audio.say("Renforts !", 0, 2000, false);
                }
                if (b.fireTimer <= 0) {
                    shoot(b, 0, 0);
                    b.fireTimer = 1.8f;
                }
                break;
            case Planets.SHIELD:
                b.shielded = (b.t % 6f) < 3f;
                if (b.fireTimer <= 0 && !b.shielded) {
                    for (int i = 0; i < 3; i++) {
                        shoot(b, (rnd.nextFloat() - 0.5f) * 0.3f, (rnd.nextFloat() - 0.5f) * 0.2f);
                    }
                    b.fireTimer = 1.4f;
                }
                break;
            case Planets.NOVA:
                if (b.fireTimer <= 0) {
                    // Anneau de tirs : ceux qui visent le joueur arrivent, les autres le frôlent
                    for (int i = 0; i < 8; i++) {
                        double ang = i * Math.PI / 4;
                        shoot(b, (float) Math.cos(ang) * 0.35f, (float) Math.sin(ang) * 0.25f);
                    }
                    shoot(b, 0, 0);
                    b.fireTimer = 3.2f;
                }
                break;
            case Planets.SATELLITES:
                if (b.fireTimer <= 0) {
                    shoot(b, 0, 0);
                    shoot(b, 0.15f, 0);
                    b.fireTimer = 1.6f;
                }
                break;
            case Planets.CLOAK:
                float cyc = b.t % 7f;
                b.alpha = cyc < 3.5f ? 1f : 0.12f;
                if (cyc >= 3.5f && cyc - dt < 3.5f) {
                    audio.say("Il disparaît !", 0, 2000, false);
                }
                if (b.fireTimer <= 0) {
                    shoot(b, 0, 0);
                    b.fireTimer = 1.3f;
                }
                break;
            case Planets.SPLIT:
                if (b.fireTimer <= 0) {
                    shoot(b, 0, 0);
                    b.fireTimer = 1.5f - b.gen * 0.2f;
                }
                break;
            default:
                break;
        }
    }

    /** Tir ennemi vers le joueur (écart latéral / vertical en radians). */
    private void shoot(Enemy e, float spreadX, float spreadY) {
        Orb o = new Orb();
        o.x = e.x;
        o.y = e.y;
        o.z = e.z;
        float d = len(e.x, e.y, e.z);
        float dx = -e.x / d, dy = -e.y / d, dz = -e.z / d;
        // Écart : perpendiculaires (horizontale et verticale) à la direction
        float px = -dz, pz = dx;
        float pl = (float) Math.sqrt(px * px + pz * pz);
        if (pl > 0.01f) {
            px /= pl;
            pz /= pl;
        }
        dx += px * spreadX;
        dz += pz * spreadX;
        dy += spreadY;
        float l = len(dx, dy, dz);
        float speed = 1.7f + level * 0.18f;
        o.vx = dx / l * speed;
        o.vy = dy / l * speed;
        o.vz = dz / l * speed;
        orbs.add(o);
        float[] hs = headSpace(e.x, e.y, e.z);
        audio.play(Audio.SHOT, pan(hs), hs[2] > 0, 0.5f);
    }

    private void updateOrbs(float dt) {
        for (Iterator<Orb> it = orbs.iterator(); it.hasNext(); ) {
            Orb o = it.next();
            o.x += o.vx * dt;
            o.y += o.vy * dt;
            o.z += o.vz * dt;
            o.life -= dt;
            float d = len(o.x, o.y, o.z);
            if (d < 0.45f) {
                it.remove();
                playerHit();
            } else if (o.life <= 0 || d > 40) {
                it.remove();
            }
        }
    }

    private void playerHit() {
        if (invuln > 0) {
            return;
        }
        lives--;
        invuln = 1.3f;
        flash = 1f;
        audio.play(Audio.HIT);
        if (lives <= 0) {
            setState(OVER);
            audio.say("Vaisseau détruit.", 0, 0, true);
        }
    }

    private void updateCapsules(float dt) {
        for (Iterator<Capsule> it = capsules.iterator(); it.hasNext(); ) {
            Capsule c = it.next();
            c.t += dt;
            c.y += dt * 0.05f;
            if (c.t > 10) {
                it.remove();
            }
        }
    }

    private void updateParticles(float dt) {
        for (Iterator<Particle> it = particles.iterator(); it.hasNext(); ) {
            Particle p = it.next();
            p.life -= dt;
            if (p.life <= 0) {
                it.remove();
                continue;
            }
            p.x += p.vx * dt;
            p.y += p.vy * dt;
            p.z += p.vz * dt;
            p.vx *= 0.97f;
            p.vy *= 0.97f;
            p.vz *= 0.97f;
        }
    }

    private void explode(float x, float y, float z, float r, float g, float b, int n) {
        for (int i = 0; i < n && particles.size() < 400; i++) {
            Particle p = new Particle();
            p.x = x;
            p.y = y;
            p.z = z;
            float vx = rnd.nextFloat() * 2 - 1, vy = rnd.nextFloat() * 2 - 1, vz = rnd.nextFloat() * 2 - 1;
            float l = Math.max(0.1f, len(vx, vy, vz));
            float sp = 1.5f + rnd.nextFloat() * 3.5f;
            p.vx = vx / l * sp;
            p.vy = vy / l * sp;
            p.vz = vz / l * sp;
            p.life = p.max = 0.5f + rnd.nextFloat() * 0.7f;
            p.r = r;
            p.g = g;
            p.b = b;
            p.size = 0.08f + rnd.nextFloat() * 0.12f;
            particles.add(p);
        }
    }

    // --- Tir du joueur ---

    private void fire() {
        audio.play(Audio.LASER, 0.3f, false, 0.6f);
        float best = 45f;
        Object target = null;
        for (Enemy e : enemies) {
            if (e.hp <= 0) {
                continue;
            }
            float t = raySphere(e.x, e.y, e.z, e.radius + 0.1f);
            if (t > 0 && t < best) {
                best = t;
                target = e;
            }
        }
        for (Orb o : orbs) {
            float t = raySphere(o.x, o.y, o.z, 0.32f);
            if (t > 0 && t < best) {
                best = t;
                target = o;
            }
        }
        for (Capsule c : capsules) {
            float t = raySphere(c.x, c.y, c.z, 0.45f);
            if (t > 0 && t < best) {
                best = t;
                target = c;
            }
        }
        beamEnd[0] = aimO[0] + aimD[0] * best;
        beamEnd[1] = aimO[1] + aimD[1] * best;
        beamEnd[2] = aimO[2] + aimD[2] * best;
        beamTime = 0.07f;
        if (target instanceof Enemy) {
            damage((Enemy) target);
        } else if (target instanceof Orb) {
            Orb o = (Orb) target;
            orbs.remove(o);
            score += 5;
            explode(o.x, o.y, o.z, 1f, 0.6f, 0.2f, 8);
        } else if (target instanceof Capsule) {
            collect((Capsule) target);
        }
    }

    private void damage(Enemy e) {
        if (e.kind == BOSS_KIND && e.shielded) {
            explode(beamEnd[0], beamEnd[1], beamEnd[2], 0.4f, 0.8f, 1f, 4);   // ricochet sur le bouclier
            return;
        }
        e.hp -= 1;
        explode(beamEnd[0], beamEnd[1], beamEnd[2], 1f, 0.9f, 0.5f, 4);
        if (e.hp > 0) {
            return;
        }
        float[] hs = headSpace(e.x, e.y, e.z);
        audio.play(Audio.BOOM, pan(hs), hs[2] > 0, e.kind == BOSS_KIND ? 1f : 0.8f);
        if (e.kind == DRONE) {
            score += 100;
            explode(e.x, e.y, e.z, 1f, 0.45f, 0.2f, 40);
            if (rnd.nextFloat() < 0.12f) {
                Capsule c = new Capsule();
                c.type = rnd.nextInt(3);
                c.x = e.x;
                c.y = e.y;
                c.z = e.z;
                capsules.add(c);
            }
        } else if (e.kind == SATELLITE) {
            score += 150;
            explode(e.x, e.y, e.z, 0.6f, 0.9f, 1f, 25);
        } else {
            explode(e.x, e.y, e.z, 1f, 0.3f, 0.9f, 120);
            // Hydre : se divise en deux, deux fois
            if (Planets.ALL[level].power == Planets.SPLIT && e.gen < 2) {
                for (int i = 0; i < 2; i++) {
                    Enemy c = makeBoss(Planets.ALL[level].bossHp / (2f * (e.gen + 1)), e.radius * 0.7f, e.gen + 1);
                    float off = i == 0 ? 1.5f : -1.5f;
                    c.x = e.x + off;
                    c.y = e.y;
                    c.z = e.z;
                    c.orbitSpeed = e.orbitSpeed * (i == 0 ? 1.4f : -1.4f);
                    enemies.add(c);
                }
                audio.say("Il se divise !", 0, 1500, false);
            }
        }
    }

    private void collect(Capsule c) {
        capsules.remove(c);
        audio.play(Audio.POWER);
        switch (c.type) {
            case BONUS_RAPID:
                rapidTime = 12f;
                audio.say("Tir rapide !", 0, 0, false);
                break;
            case BONUS_LIFE:
                lives = Math.min(5, lives + 1);
                audio.say("Bouclier réparé !", 0, 0, false);
                break;
            default:
                // Bombe : détruit les tirs et touche tous les ennemis
                for (Orb o : orbs) {
                    explode(o.x, o.y, o.z, 1f, 0.6f, 0.2f, 4);
                }
                orbs.clear();
                for (Enemy e : new ArrayList<>(enemies)) {
                    if (!(e.kind == BOSS_KIND && e.shielded)) {
                        damage(e);
                        if (e.kind == DRONE) {
                            damage(e);
                        }
                    }
                }
                flash = 0.6f;
                audio.say("Bombe !", 0, 0, false);
                break;
        }
    }

    /** Distance le long du rayon de visée jusqu'à la sphère, ou -1. */
    private float raySphere(float cx, float cy, float cz, float r) {
        float ox = cx - aimO[0], oy = cy - aimO[1], oz = cz - aimO[2];
        float t = ox * aimD[0] + oy * aimD[1] + oz * aimD[2];
        if (t < 0) {
            return -1;
        }
        float px = ox - aimD[0] * t, py = oy - aimD[1] * t, pz = oz - aimD[2] * t;
        return px * px + py * py + pz * pz <= r * r ? t : -1;
    }

    // --- Repérage des menaces (bord rouge, bip, voix) ---

    /** Coordonnées dans le repère de la tête : x à droite, y en haut, z vers l'arrière. */
    private float[] headSpace(float x, float y, float z) {
        return new float[]{
                head[0] * x + head[3] * y + head[6] * z,
                head[1] * x + head[4] * y + head[7] * z,
                head[2] * x + head[5] * y + head[8] * z};
    }

    private static float pan(float[] hs) {
        float l = (float) Math.sqrt(hs[0] * hs[0] + hs[2] * hs[2]);
        return l > 0.01f ? hs[0] / l : 0;
    }

    /** Hors du champ de vision (plus de ~35° du centre). */
    private static boolean offScreen(float[] hs) {
        float d = len(hs[0], hs[1], hs[2]);
        return -hs[2] / d < 0.82f;
    }

    private void computeThreats(float dt) {
        java.util.Arrays.fill(edge, 0);
        flashColor[0] = playing() ? flash * 0.6f : 0;
        flashColor[1] = 0;
        flashColor[2] = 0;
        if (!playing()) {
            return;
        }
        // Menaces : tirs (prioritaires quand ils sont proches), puis ennemis
        List<float[]> threats = new ArrayList<>();
        for (Orb o : orbs) {
            float[] hs = headSpace(o.x, o.y, o.z);
            if (offScreen(hs)) {
                float d = len(o.x, o.y, o.z);
                threats.add(new float[]{hs[0], hs[1], hs[2], Math.min(1f, 3f / d) + 0.4f});
            }
        }
        for (Enemy e : enemies) {
            float[] hs = headSpace(e.x, e.y, e.z);
            if (offScreen(hs)) {
                threats.add(new float[]{hs[0], hs[1], hs[2], e.kind == BOSS_KIND ? 0.9f : 0.45f});
            }
        }
        threats.sort((a, b) -> Float.compare(b[3], a[3]));
        for (int i = 0; i < Math.min(4, threats.size()); i++) {
            float[] t = threats.get(i);
            float l = (float) Math.sqrt(t[0] * t[0] + t[1] * t[1]);
            float dx = l > 0.05f ? t[0] / l : (t[0] >= 0 ? 1 : -1), dy = l > 0.05f ? t[1] / l : 0;
            edge[i * 3] = dx;
            edge[i * 3 + 1] = dy;
            // Pulsation : plus rapide quand la menace est forte
            float pulse = 0.65f + 0.35f * (float) Math.sin(SystemClock.uptimeMillis() / 1000.0 * (4 + t[3] * 6));
            edge[i * 3 + 2] = Math.min(1f, t[3]) * pulse;
        }

        // Bip et voix vers la menace principale hors champ
        pingTimer -= dt;
        voiceTimer -= dt;
        if (!threats.isEmpty()) {
            float[] t = threats.get(0);
            float p = pan(t);
            boolean behind = t[2] > 0;
            if (pingTimer <= 0) {
                audio.play(Audio.PING, p, behind, 0.7f);
                pingTimer = 1.1f - Math.min(0.6f, t[3] * 0.4f);
            }
            if (voiceTimer <= 0) {
                audio.say(direction(t), p, 3000, false);
                voiceTimer = 4.5f;
            }
        }
    }

    private static String direction(float[] hs) {
        float x = hs[0], y = hs[1], z = hs[2];
        if (Math.abs(y) > Math.max(Math.abs(x), Math.abs(z)) * 1.2f) {
            return y > 0 ? "Au-dessus !" : "En dessous !";
        }
        if (z > Math.abs(x)) {
            return "Derrière !";
        }
        return x < 0 ? "À gauche !" : "À droite !";
    }

    private static float len(float x, float y, float z) {
        return (float) Math.sqrt(x * x + y * y + z * z);
    }

    // --- Rendu ---

    @Override
    public void drawEye(int eye, float[] view, float[] projection) {
        GLES20.glClearColor(0.005f, 0.006f, 0.02f, 1f);
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT | GLES20.GL_DEPTH_BUFFER_BIT);
        // Ciel : étoiles et planète à l'infini (rotation de la tête seulement)
        System.arraycopy(view, 0, rotView, 0, 16);
        rotView[12] = rotView[13] = rotView[14] = 0;
        GLES20.glDisable(GLES20.GL_DEPTH_TEST);
        gfx.drawStars(rotView, projection);
        drawSky(projection);
        GLES20.glEnable(GLES20.GL_DEPTH_TEST);
        GLES20.glClear(GLES20.GL_DEPTH_BUFFER_BIT);

        Planets.Planet pl = Planets.ALL[level];
        float now = SystemClock.uptimeMillis() / 1000f;
        gfx.clearBatch();
        for (Enemy e : enemies) {
            if (e.kind == DRONE) {
                drawDrone(view, projection, e, now);
            } else if (e.kind == SATELLITE) {
                gfx.drawMesh(view, projection, gfx.smallSphere, e.x, e.y, e.z, 0.35f, 0.35f, 0.35f, now * 90, 20,
                        new float[]{0.6f, 0.7f, 0.8f}, null, new float[]{0.1f, 0.4f, 0.6f}, 1f, 0);
                gfx.glow(e.x, e.y, e.z, 0.3f, 0.8f, 1f, 0.6f, 0.4f);
            } else {
                drawBoss(view, projection, e, pl, now);
            }
        }
        for (Orb o : orbs) {
            gfx.glow(o.x, o.y, o.z, 1f, 0.35f, 0.1f, 1f, 0.32f);
            gfx.glow(o.x, o.y, o.z, 1f, 0.9f, 0.6f, 1f, 0.12f);
        }
        for (Capsule c : capsules) {
            float[] col = c.type == BONUS_RAPID ? new float[]{1f, 0.9f, 0.2f}
                    : c.type == BONUS_LIFE ? new float[]{0.3f, 1f, 0.4f} : new float[]{1f, 0.3f, 1f};
            float pulse = 0.7f + 0.3f * (float) Math.sin(c.t * 6);
            gfx.drawMesh(view, projection, gfx.smallSphere, c.x, c.y, c.z, 0.22f, 0.22f, 0.22f, c.t * 120, 0,
                    col, null, new float[]{col[0] * 0.6f, col[1] * 0.6f, col[2] * 0.6f}, 1f, 0);
            gfx.glow(c.x, c.y, c.z, col[0], col[1], col[2], pulse, 0.55f);
        }
        for (Particle p : particles) {
            float a = p.life / p.max;
            gfx.glow(p.x, p.y, p.z, p.r, p.g, p.b, a, p.size);
        }
        if (beamTime > 0) {
            gfx.glow(beamEnd[0], beamEnd[1], beamEnd[2], 0.4f, 0.9f, 1f, 1f, 0.25f);
        }
        gfx.drawBatch(view, projection);

        // Rayon de tir et visée
        if (beamTime > 0) {
            shapes.drawLine(view, projection, aimO, beamEnd, CYAN);
        }
        float[] end = {aimO[0] + aimD[0] * 12, aimO[1] + aimD[1] * 12, aimO[2] + aimD[2] * 12};
        if (usingController) {
            shapes.drawLine(view, projection, aimO, end, AIM);
        }
        shapes.drawPoint(view, projection, end, 10f, DOT);

        // Panneaux : menus dans l'espace, bandeau fixé à la tête
        for (UiPanel p : worldPanels) {
            p.draw(view, projection);
        }
        Matrix.setIdentityM(eyeView, 0);
        Matrix.translateM(eyeView, 0, (eye == 0 ? 1 : -1) * IPD / 2, 0, 0);
        for (UiPanel p : headPanels) {
            p.draw(eyeView, projection);
        }
        gfx.drawEdge(edge, flashColor);
    }

    /** Planète du niveau (et ses anneaux), soleil lointain. */
    private void drawSky(float[] proj) {
        Planets.Planet p = Planets.ALL[level];
        float px = 18, py = 14, pz = -60, r = 16;
        gfx.drawMesh(rotView, proj, gfx.planet, px, py, pz, r, r, r, planetSpin, 12, p.color, p.color2,
                new float[]{0, 0, 0}, 1f, p.bands);
        if (p.rings) {
            gfx.drawMesh(rotView, proj, gfx.thinRing, px, py, pz, r * 1.9f, r * 1.9f, r * 1.9f, 20, 18,
                    new float[]{0.85f, 0.75f, 0.55f}, null, new float[]{0.15f, 0.12f, 0.08f}, 0.7f, 0);
            gfx.drawMesh(rotView, proj, gfx.thinRing, px, py, pz, r * 1.6f, r * 1.6f, r * 1.6f, 20, 18,
                    new float[]{0.7f, 0.6f, 0.45f}, null, new float[]{0.1f, 0.08f, 0.05f}, 0.6f, 0);
        }
        // Soleil
        gfx.clearBatch();
        gfx.glow(-50, 30, 60, 1f, 0.85f, 0.5f, 1f, 9f);
        gfx.glow(-50, 30, 60, 1f, 1f, 0.9f, 1f, 3f);
        gfx.drawBatch(rotView, proj);
    }

    private void drawDrone(float[] view, float[] proj, Enemy e, float now) {
        float spin = now * 140 + e.bob * 50;
        float hurt = e.hp < e.maxHp ? 0.25f : 0f;
        gfx.drawMesh(view, proj, gfx.sphere, e.x, e.y, e.z, 0.32f, 0.26f, 0.32f, spin, 0,
                new float[]{0.55f + hurt, 0.58f, 0.65f}, null, new float[]{0.02f, 0.02f, 0.04f}, 1f, 0);
        gfx.drawMesh(view, proj, gfx.ring, e.x, e.y, e.z, 0.5f, 0.5f, 0.5f, -spin, 8,
                new float[]{0.9f, 0.2f, 0.15f}, null, new float[]{0.7f, 0.1f, 0.05f}, 1f, 0);
        // Œil rouge tourné vers le joueur
        float d = len(e.x, e.y, e.z);
        float ex = e.x - e.x / d * 0.3f, ey = e.y - e.y / d * 0.3f, ez = e.z - e.z / d * 0.3f;
        gfx.glow(ex, ey, ez, 1f, 0.15f, 0.05f, 1f, 0.14f);
    }

    private void drawBoss(float[] view, float[] proj, Enemy b, Planets.Planet p, float now) {
        float s = b.radius;
        float a = b.alpha;
        float[] body = {p.color[0] * 0.5f + 0.25f, p.color[1] * 0.4f + 0.1f, p.color[2] * 0.5f + 0.3f};
        float[] emit = {0.25f, 0.05f, 0.3f};
        float spin = now * 30;
        gfx.drawMesh(view, proj, gfx.sphere, b.x, b.y, b.z, s, s * 0.85f, s, spin, 0, body, p.color2, emit, a, 10f);
        // Cornes et anneau
        for (int i = 0; i < 6; i++) {
            double ang = i * Math.PI / 3 + now * 0.5;
            float hx = b.x + (float) Math.cos(ang) * s * 0.95f, hz = b.z + (float) Math.sin(ang) * s * 0.95f;
            gfx.drawMesh(view, proj, gfx.smallSphere, hx, b.y + s * 0.35f, hz, s * 0.22f, s * 0.22f, s * 0.22f, 0, 0,
                    new float[]{0.3f, 0.9f, 0.4f}, null, new float[]{0.1f, 0.5f, 0.15f}, a, 0);
        }
        gfx.drawMesh(view, proj, gfx.ring, b.x, b.y, b.z, s * 1.45f, s * 1.45f, s * 1.45f, -spin * 2, 14,
                new float[]{0.8f, 0.2f, 0.9f}, null, new float[]{0.5f, 0.1f, 0.6f}, a, 0);
        // Yeux
        float d = len(b.x, b.y, b.z);
        float fx = -b.x / d, fz = -b.z / d;
        float sx = -fz, sz = fx;
        for (int i = -1; i <= 1; i += 2) {
            gfx.glow(b.x + fx * s * 0.9f + sx * s * 0.35f * i, b.y + s * 0.15f, b.z + fz * s * 0.9f + sz * s * 0.35f * i,
                    0.3f, 1f, 0.3f, a, s * 0.22f);
        }
        if (b.shielded) {
            gfx.drawMesh(view, proj, gfx.sphere, b.x, b.y, b.z, s * 1.7f, s * 1.7f, s * 1.7f, spin, 0,
                    new float[]{0.2f, 0.5f, 1f}, null, new float[]{0.1f, 0.3f, 0.6f}, 0.35f, 0);
        }
    }
}
