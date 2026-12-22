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
import java.util.Arrays;
import java.util.Iterator;
import java.util.List;
import java.util.Random;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Le jeu et sa scène VR (thread GL) : voyage de planète en planète. Chaque planète a ses ennemis,
 * son danger (éruptions, brouillard, station à protéger, météorites, orages, débris de glace,
 * camouflage, vents) et son boss. Le joueur est au centre, les ennemis l'entourent sur 360° ; la
 * manette (ou le regard) vise, la gâchette tire. Armes à ramasser dans des caisses (une seule à la
 * fois), bonus (cadence, réparation, onde de choc), coque avec barre de vie.
 */
public class Game implements VrScene {
    public static final int MENU = 0, INTRO = 1, PLAY = 2, BOSS_INTRO = 3, BOSS = 4, CLEAR = 5, OVER = 6, VICTORY = 7,
            PAUSE = 8, VISIT_MENU = 9, TRAVEL = 10, VISIT = 11;

    // --- Options (réglages) ---
    public static final String[] DIFFICULTIES = {"Facile", "Normal", "Difficile"};
    private static final float[] D_FIRE = {1.5f, 1f, 0.72f}, D_SPEED = {0.8f, 1f, 1.2f}, D_DAMAGE = {0.6f, 1f, 1.4f},
            D_COUNT = {0.7f, 1f, 1.3f};
    private static final int[] D_ALIVE = {-1, 0, 1};
    public volatile int difficulty = 1;
    /** Constellations : 0 non, 1 toutes, 2 seulement celle visée ; luminosité des lignes (0..1). */
    public volatile int constellationMode;
    public volatile float constellationLight = 0.6f, edgeLight = 1f;
    /** Nom de la constellation visée (mode 2), ou null. */
    public volatile String constellationName;
    private int visibleConstellation = -1;

    // --- Mode visite ---
    public volatile int destination;
    private float travelTime, travelTotal;
    private int destTex, destTexIndex = -1, cloudTex;
    /** Visite : rotation de la scène (astre et ciel autour de lui), « prise » à la gâchette. */
    private final float[] grab = new float[16], grabT = new float[16], skyView = new float[16], tmpRot = new float[16];
    private final float[] grabPrev = new float[3];
    private boolean grabbing;
    private volatile float grabAmount;
    {
        android.opengl.Matrix.setIdentityM(grab, 0);
    }
    private final float[] streaks = new float[160 * 4];
    private final java.nio.FloatBuffer streakBuf = org.opengvr.core.gl.GlUtil.floats(new float[160 * 6]);

    static String vDestination(Destinations.Dest d) {
        return "Destination : " + d.name + ".";
    }

    static String vArrival(Destinations.Dest d) {
        return "Arrivée : " + d.name + ".";
    }

    /** Ouvre la liste des destinations de la visite. */
    public void startVisit() {
        enemies.clear();
        orbs.clear();
        pickups.clear();
        rockets.clear();
        setState(VISIT_MENU);
    }

    /** Voyage vers une destination (index dans Destinations.ALL). */
    public void travelTo(int index) {
        destination = Math.max(0, Math.min(index, Destinations.ALL.length - 1));
        Destinations.Dest d = Destinations.ALL[destination];
        travelTotal = travelTime = d.travel * 0.5f;
        android.opengl.Matrix.setIdentityM(grab, 0);
        for (int i = 0; i < 160; i++) {
            resetStreak(i, true);
        }
        audio.say(vDestination(d), 0, 0, true);
        setState(TRAVEL);
    }

    private void resetStreak(int i, boolean anywhere) {
        double a = rnd.nextDouble() * 2 * Math.PI;
        float r = 1.5f + rnd.nextFloat() * 9f;
        streaks[i * 4] = (float) Math.cos(a) * r;
        streaks[i * 4 + 1] = (float) Math.sin(a) * r;
        streaks[i * 4 + 2] = anywhere ? -rnd.nextFloat() * 90 : -90;
        streaks[i * 4 + 3] = 0.6f + rnd.nextFloat() * 0.8f;
    }

    private void updateVisit(float dt) {
        if (state != TRAVEL) {
            return;
        }
        travelTime -= dt;
        float p = 1 - travelTime / travelTotal;
        // Vitesse : accélère, file, puis freine à l'approche
        float speed = p < 0.2f ? p / 0.2f : p > 0.75f ? Math.max(0.05f, (1 - p) / 0.25f) : 1f;
        for (int i = 0; i < 160; i++) {
            streaks[i * 4 + 2] += streaks[i * 4 + 3] * speed * 110 * dt;
            if (streaks[i * 4 + 2] > 4) {
                resetStreak(i, false);
            }
        }
        if (travelTime <= 0) {
            setState(VISIT);
            audio.say(vArrival(Destinations.ALL[destination]), 0, 0, true);
        }
    }

    public interface Listener {
        /** Changement d'étape (thread GL : à reposter sur le thread principal). */
        void onGameState(int state);
    }

    // --- Armes ---
    public static final int W_PISTOL = 0, W_SMG = 1, W_SHOTGUN = 2, W_DUAL = 3, W_BAZOOKA = 4;
    public static final String[] WEAPONS = {"Pistolet laser", "Mitraillette", "Pompe", "Double pistolet", "Bazooka"};
    private static final float[] COOLDOWN = {0.22f, 0.075f, 0.8f, 0.12f, 1.1f};
    private static final int[] AMMO = {-1, 220, 30, 180, 14};
    private static final float[][] WEAPON_COLOR = {{0.35f, 0.85f, 1f}, {1f, 0.85f, 0.3f}, {1f, 0.5f, 0.2f},
            {0.5f, 1f, 0.6f}, {1f, 0.3f, 0.3f}};

    // --- Ennemis ---
    private static final int DRONE = 0, BOSS_KIND = 1, SATELLITE = 2, KAMIKAZE = 3, TANK = 4, SWARM = 5,
            METEOR = 6, ICE = 7;
    private static final int BONUS_RAPID = 0, BONUS_REPAIR = 1, BONUS_BOMB = 2;

    // --- Phrases de l'assistant (voix robot préparée à l'avance) ---
    static final String V_BEHIND = "Contact arrière.", V_LEFT = "Contact à gauche.", V_RIGHT = "Contact à droite.",
            V_UP = "Contact au-dessus.", V_DOWN = "Contact en dessous.", V_HULL = "Coque critique.",
            V_REPAIR = "Réparation effectuée.", V_RAPID = "Cadence augmentée.", V_BOMB = "Onde de choc.",
            V_EMPTY = "Munitions épuisées. Retour au pistolet.", V_FLARE = "Éruption solaire imminente. Détournez le regard.",
            V_METEOR = "Pluie de météorites.", V_STATION = "Station attaquée.", V_STATION_LOST = "Station détruite.",
            V_DESTROYED = "Vaisseau détruit.", V_VICTORY = "Système solaire sécurisé. Mission accomplie.",
            V_REINF = "Renforts ennemis.", V_CLOAK = "Cible camouflée.", V_SPLIT = "Division détectée.",
            V_WIND = "Vents violents. Trajectoires déviées.", V_FOG = "Brouillard acide. Visibilité réduite.",
            V_KAMI = "Kamikaze en approche.", V_BLIND = "Capteurs saturés.",
            V_STRIKE = "Frappe déployée.", V_STRIKE_READY = "Frappe disponible.", V_SHIELD_LOW = "Bouclier épuisé.";

    static String vSector(Planets.Planet p) {
        return "Secteur " + p.name + ". Engagement.";
    }

    static String vClear(Planets.Planet p) {
        return "Secteur " + p.name + " sécurisé.";
    }

    static String vBoss(Planets.Planet p) {
        return "Alerte. Vaisseau lourd en approche. Classe " + p.boss + ".";
    }

    static String vWeapon(int w) {
        return "Arme acquise : " + WEAPONS[w].toLowerCase() + ".";
    }

    /** Phrases de guidage (directions), réglées avec le volume « guidage ». */
    public static List<String> guidePhrases() {
        return Arrays.asList(V_BEHIND, V_LEFT, V_RIGHT, V_UP, V_DOWN);
    }

    /** Toutes les phrases, pour préparer la voix robot au démarrage. */
    public static List<String> allPhrases() {
        List<String> l = new ArrayList<>(Arrays.asList(V_BEHIND, V_LEFT, V_RIGHT, V_UP, V_DOWN, V_HULL, V_REPAIR,
                V_RAPID, V_BOMB, V_EMPTY, V_FLARE, V_METEOR, V_STATION, V_STATION_LOST, V_DESTROYED, V_VICTORY,
                V_REINF, V_CLOAK, V_SPLIT, V_WIND, V_FOG, V_KAMI, V_BLIND, V_STRIKE, V_STRIKE_READY, V_SHIELD_LOW));
        for (Planets.Planet p : Planets.ALL) {
            l.add(vSector(p));
            l.add(vClear(p));
            l.add(vBoss(p));
        }
        for (int w = 1; w < WEAPONS.length; w++) {
            l.add(vWeapon(w));
        }
        for (Destinations.Dest d : Destinations.ALL) {
            l.add(vDestination(d));
            l.add(vArrival(d));
        }
        return l;
    }

    private static final float IPD = 0.063f;
    private static final float[] AIM = {0.4f, 0.8f, 1f, 0.35f};
    private static final float[] DOT = {1f, 1f, 1f, 0.9f};

    private static class Enemy {
        int kind;
        float x, y, z, vx, vy, vz;
        float hp, maxHp, radius;
        float t, fireTimer, orbitSpeed, targetDist, bob;
        float alpha = 1f, reveal;
        boolean shielded;
        int gen;
        float abilityTimer, orbit;
        Enemy parent;
    }

    private static class Orb {
        float x, y, z, vx, vy, vz;
        float life = 12f;
        boolean atStation;
    }

    private static class Rocket {
        float x, y, z, vx, vy, vz, life = 4f;
        Enemy target;   // missile à tête chercheuse (frappe), sinon roquette du bazooka
        float radius = 2.8f, dmg = 5f;
    }

    private static class Beam {
        float ox, oy, oz, ex, ey, ez, t;
        float[] color;
    }

    private static class Particle {
        float x, y, z, vx, vy, vz, life, max, r, g, b, size;
    }

    /** Bonus (sphère) ou caisse d'arme (cube) : on tire dessus pour le prendre. */
    private static class Pickup {
        boolean crate;
        int type;
        float x, y, z, t;
    }

    private final Audio audio;
    private final GearVrController controller;
    private final Listener listener;
    private final Random rnd = new Random();
    private final Gfx gfx = new Gfx();
    private final BlackHole blackHole = new BlackHole();
    /** Trou noir : true = lancer de rayons (lumière courbée), false = version simple. */
    public volatile boolean blackHoleEnhanced = true;
    private final Shapes shapes = new Shapes();

    // Panneaux : fixés à la tête (bandeau) ou dans l'espace (menus)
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
    public volatile int score;
    /** Coque du vaisseau (0..100). */
    private float hull = 100;
    private boolean hullWarned;
    private int weapon = W_PISTOL, ammo = -1;
    private boolean dualRight;
    private int toSpawn;
    private float spawnTimer, invuln, rapidTime, fireCooldown, flash, pingTimer, voiceTimer;
    private float crateTimer, repairTimer, hazardTimer, blind, lightning;
    private final float[] blindColor = new float[3];
    private boolean flareWarned;
    private float windAngle;
    private final float[] wind = new float[3];
    private final List<Enemy> enemies = new ArrayList<>();
    private final List<Orb> orbs = new ArrayList<>();
    private final List<Rocket> rockets = new ArrayList<>();
    private final List<Beam> beams = new ArrayList<>();
    private final List<Particle> particles = new ArrayList<>();
    private final List<Pickup> pickups = new ArrayList<>();
    private float bossHpTotal;
    // Station spatiale à protéger (Terre)
    private boolean station;
    private float stationHp, stationX, stationY, stationZ;
    private boolean stationWarned;
    private final ConcurrentLinkedQueue<Runnable> inbox = new ConcurrentLinkedQueue<>();
    private volatile boolean triggerHeld;

    // Pad de la manette : bouclier (clic bas), tir chargé (clic haut), radar (pouce posé), frappe (glisser)
    private volatile boolean shieldHeld, chargeHeld, radarOn;
    private float shieldEnergy = 1f, shieldCooldown, charge, special;
    private boolean shieldUp, specialAnnounced, shieldWarned;
    /** Points du radar : x (droite), z (devant = négatif), hauteur, type ; lus par le panneau radar. */
    public volatile float[] radar = new float[0];

    public void setShield(boolean held) {
        shieldHeld = held;
    }

    public void setCharge(boolean held) {
        chargeHeld = held;
    }

    public void setRadar(boolean on) {
        radarOn = on;
    }

    public boolean radarOn() {
        return radarOn;
    }

    /** Glissement vers le haut : frappe de missiles si la jauge est pleine. */
    public void special() {
        post(() -> {
            if ((state == PLAY || state == BOSS) && special >= 1f) {
                launchStrike();
            }
        });
    }
    private long lastNs;

    // Visée (monde)
    private final float[] aimO = new float[3], aimD = new float[3];
    private boolean usingController;
    /** Visée manette ou regard (les commandes du casque restent utilisables). */
    private final org.opengvr.core.AimSource aimSource = new org.opengvr.core.AimSource();
    private final float[] head = new float[9];
    private final float[] edge = new float[12];
    private final float[] flashColor = new float[3];
    private final float[] rotView = new float[16], eyeView = new float[16];
    private float planetSpin;
    // Carte de la planète du niveau (chargée sur le thread GL quand le niveau change)
    private static final String[] PLANET_TEX = {"mercure", "venus", "terre", "mars", "jupiter", "saturne",
            "uranus", "neptune"};
    private android.content.Context context;
    private int planetTex, ringTex, texLevel = -1;
    /** Ciel vu du centre galactique (chargé seulement pour cette destination). */
    private int gcSky;

    /** Contexte pour lire les textures des planètes (avant l'initialisation GL). */
    public void setContext(android.content.Context c) {
        context = c.getApplicationContext();
    }

    private void ensurePlanetTexture() {
        if (context == null || texLevel == level) {
            return;
        }
        Gfx.deleteTexture(planetTex);
        planetTex = Gfx.loadTexture(context, "planetes/" + PLANET_TEX[level] + ".jpg");
        if (ringTex == 0 && Planets.ALL[level].rings) {
            ringTex = Gfx.loadTexture(context, "planetes/saturne_anneaux.png");
        }
        texLevel = level;
    }
    private static final float[] SUN = {-0.55f, 0.33f, 0.77f};

    // Bandeau (lu par le thread principal)
    public volatile String hud = "", hudWeapon = "";
    public volatile float hudHull = 1, bossBar = -1, stationBar = -1, hudShield = 1, hudSpecial = 0, hudCharge = 0;

    // Réalité augmentée en fond des menus
    private org.opengvr.core.PassthroughLayer passthrough;
    private org.opengvr.core.VrSettings arSettings;

    /** Caméra du téléphone affichée derrière les menus (à fournir avant l'initialisation GL). */
    public void setPassthrough(org.opengvr.core.PassthroughLayer p, org.opengvr.core.VrSettings settings) {
        passthrough = p;
        arSettings = settings;
    }

    /** Menus à l'écran : la pièce réelle en fond, pour bouger sans enlever le casque. */
    private boolean arBackground() {
        return passthrough != null && passthrough.isAvailable()
                && (state == MENU || state == PAUSE || state == OVER || state == CLEAR || state == VICTORY
                || state == VISIT_MENU);
    }

    /** Coupe la caméra (mise en pause de l'appli). */
    public void releaseCamera() {
        if (passthrough != null) {
            passthrough.setEnabled(false);
        }
    }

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
        if (held && !triggerHeld) {
            grabAmount = 0;
        }
        triggerHeld = held;
    }

    /** Angle total (degrés) dont la scène a tourné pendant le dernier appui sur la gâchette. */
    public float grabAmount() {
        return grabAmount;
    }

    /** Visite : gâchette tenue, la scène suit la manette (on fait tourner l'astre et le ciel). */
    private void updateGrab() {
        if (state != VISIT || !triggerHeld || !usingController) {
            grabbing = false;
            return;
        }
        if (grabbing) {
            float dot = grabPrev[0] * aimD[0] + grabPrev[1] * aimD[1] + grabPrev[2] * aimD[2];
            float ax = grabPrev[1] * aimD[2] - grabPrev[2] * aimD[1];
            float ay = grabPrev[2] * aimD[0] - grabPrev[0] * aimD[2];
            float az = grabPrev[0] * aimD[1] - grabPrev[1] * aimD[0];
            float len = (float) Math.sqrt(ax * ax + ay * ay + az * az);
            float deg = (float) Math.toDegrees(Math.atan2(len, dot));
            if (len > 1e-6f && deg > 0.01f) {
                // Le point visé reste « accroché » : on tourne autour du centre de l'astre, deux fois plus vite
                android.opengl.Matrix.setRotateM(tmpRot, 0, deg * 2.2f, ax / len, ay / len, az / len);
                android.opengl.Matrix.multiplyMM(grabT, 0, tmpRot, 0, grab, 0);
                System.arraycopy(grabT, 0, grab, 0, 16);
                grabAmount += deg;
            }
        }
        System.arraycopy(aimD, 0, grabPrev, 0, 3);
        grabbing = true;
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
        hull = 100;
        hullWarned = false;
        weapon = W_PISTOL;
        ammo = -1;
        enemies.clear();
        orbs.clear();
        rockets.clear();
        pickups.clear();
        particles.clear();
        beams.clear();
        rapidTime = blind = lightning = 0;
        shieldEnergy = 1f;
        charge = 0;
        special = 0;
        specialAnnounced = false;
        Planets.Planet p = Planets.ALL[level];
        toSpawn = Math.max(4, Math.round(p.drones * D_COUNT[difficulty]));
        spawnTimer = 3.5f;
        crateTimer = 14f;
        repairTimer = 30f;
        hazardTimer = level == 0 ? 20f : level == 3 ? 12f : 8f;
        flareWarned = false;
        stationWarned = false;
        station = level == 2;
        if (station) {
            // Station devant le joueur, un peu en contrebas
            stationHp = 100;
            stationX = 0;
            stationY = -1.4f;
            stationZ = -6.5f;
        }
        if (level == 5) {
            // Saturne : champ de débris de glace autour du joueur
            for (int i = 0; i < 18; i++) {
                Enemy c = new Enemy();
                c.kind = ICE;
                double az = rnd.nextDouble() * 2 * Math.PI;
                float d = 3.5f + rnd.nextFloat() * 5f;
                c.x = (float) Math.sin(az) * d;
                c.z = (float) -Math.cos(az) * d;
                c.y = -1.5f + rnd.nextFloat() * 4f;
                c.hp = c.maxHp = 3;
                c.radius = 0.45f + rnd.nextFloat() * 0.35f;
                c.orbitSpeed = 0.03f + rnd.nextFloat() * 0.04f;
                c.bob = rnd.nextFloat() * 360;
                enemies.add(c);
            }
        }
        setState(INTRO);
        audio.say(vSector(p), 0, 0, true);
    }

    public void pause() {
        if (playing()) {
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
        pickups.clear();
        rockets.clear();
        setState(MENU);
    }

    public boolean playing() {
        return state == PLAY || state == BOSS || state == INTRO || state == BOSS_INTRO;
    }

    private static boolean hostile(Enemy e) {
        return e.kind == DRONE || e.kind == KAMIKAZE || e.kind == TANK || e.kind == SWARM;
    }

    private int countHostiles() {
        int n = 0;
        for (Enemy e : enemies) {
            if (hostile(e)) {
                n++;
            }
        }
        return n;
    }

    private float bossLife() {
        float hp = 0;
        for (Enemy e : enemies) {
            if (e.kind == BOSS_KIND) {
                hp += Math.max(0, e.hp);
            }
        }
        return bossHpTotal > 0 ? Math.min(1f, hp / bossHpTotal) : 0;
    }

    private void updateHud() {
        StringBuilder sb = new StringBuilder();
        sb.append(score).append(" pts   ").append(Planets.ALL[level].name);
        if (state == PLAY || state == INTRO) {
            sb.append("   ennemis : ").append(toSpawn + countHostiles());
        }
        if (rapidTime > 0) {
            sb.append("   ⚡ cadence");
        }
        hud = sb.toString();
        hudWeapon = WEAPONS[weapon] + (ammo >= 0 ? "  " + ammo : "  ∞");
        hudHull = hull / 100f;
        hudShield = shieldEnergy;
        hudSpecial = special;
        hudCharge = charge;
        bossBar = state == BOSS ? bossLife() : -1;
        stationBar = station && playing() ? stationHp / 100f : -1;
    }

    // --- VrScene ---

    @Override
    public void onGlInit() {
        gfx.init();
        blackHole.init();
        shapes.init();
        if (passthrough != null) {
            passthrough.init(arSettings);
        }
        planetTex = ringTex = gcSky = cloudTex = 0;   // nouveau contexte GL : textures à recharger
        texLevel = -1;
        destTex = 0;
        destTexIndex = -1;
        if (context != null) {
            gfx.loadSky(context);
        }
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
        usingController = aimSource.useController(cs);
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
        updateGrab();

        if (state == TRAVEL || state == VISIT || state == VISIT_MENU) {
            updateVisit(dt);
            updateParticles(dt);
        } else if (state != PAUSE && state != MENU && state != OVER && state != VICTORY) {
            update(dt);
        } else {
            updateParticles(dt);
            flash = Math.max(0, flash - dt * 2.5f);
            blind = Math.max(0, blind - dt);
            lightning = Math.max(0, lightning - dt);
        }
        planetSpin += dt * 2f;
        if (passthrough != null) {
            boolean want = state == MENU || state == PAUSE || state == OVER || state == CLEAR || state == VICTORY
                    || state == VISIT_MENU;
            if (want != passthrough.isEnabled()) {
                passthrough.setEnabled(want);
            }
            passthrough.update();
        }
        computeThreats(dt);
        if (constellationMode == 2) {
            float hx = -head[2], hy = -head[5], hz = -head[8];
            if (state == VISIT) {
                // Ciel tourné par la gâchette : direction ramenée dans le repère des étoiles (transposée)
                float gx = grab[0] * hx + grab[1] * hy + grab[2] * hz;
                float gy = grab[4] * hx + grab[5] * hy + grab[6] * hz;
                float gz = grab[8] * hx + grab[9] * hy + grab[10] * hz;
                hx = gx; hy = gy; hz = gz;
            }
            visibleConstellation = gfx.constellationAt(hx, hy, hz);
            constellationName = visibleConstellation >= 0 ? gfx.constNames[visibleConstellation] : null;
        } else {
            visibleConstellation = -1;
            constellationName = null;
        }
        updateRadar();
        updateHud();
    }

    private void updatePanels() {
        UiPanel hitP = null;
        int hitB = UiPanel.NONE;
        float[] h = new float[3];
        for (int i = worldPanels.size() - 1; i >= 0; i--) {
            UiPanel p = worldPanels.get(i);
            // Panneau tourné : le rayon est ramené dans son repère
            float[] o = aimO, d = aimD;
            if (p.yawDeg != 0) {
                o = rotY(aimO, -p.yawDeg);
                d = rotY(aimD, -p.yawDeg);
            }
            Integer b = p.hit(o, d, h);
            if (b != null && hitP == null) {
                hitP = p;
                hitB = b;
            }
        }
        pointerPanel = hitP;
        pointerButton = hitB;
    }

    private static float[] rotY(float[] v, float deg) {
        double a = Math.toRadians(deg);
        float c = (float) Math.cos(a), s = (float) Math.sin(a);
        return new float[]{c * v[0] + s * v[2], v[1], -s * v[0] + c * v[2]};
    }

    private final float[] panelView = new float[16];

    /** Panneaux : menus dans l'espace (éventuellement tournés), bandeau et étiquettes fixés à la tête. */
    private void drawPanels(int eye, float[] view, float[] proj) {
        for (UiPanel p : worldPanels) {
            if (p.yawDeg != 0) {
                Matrix.setRotateM(panelView, 0, p.yawDeg, 0, 1, 0);
                Matrix.multiplyMM(panelView, 0, view, 0, panelView, 0);
                p.draw(panelView, proj);
            } else {
                p.draw(view, proj);
            }
        }
        Matrix.setIdentityM(eyeView, 0);
        Matrix.translateM(eyeView, 0, (eye == 0 ? 1 : -1) * IPD / 2, 0, 0);
        for (UiPanel p : headPanels) {
            p.draw(eyeView, proj);
        }
    }

    // --- Mise à jour ---

    private void update(float dt) {
        stateTime += dt;
        invuln = Math.max(0, invuln - dt);
        rapidTime = Math.max(0, rapidTime - dt);
        fireCooldown -= dt;
        flash = Math.max(0, flash - dt * 2.5f);
        blind = Math.max(0, blind - dt);
        lightning = Math.max(0, lightning - dt);
        Planets.Planet planet = Planets.ALL[level];
        boolean fighting = state == PLAY || state == BOSS;

        switch (state) {
            case INTRO:
                if (stateTime > 4.5f) {
                    setState(PLAY);
                    hazardAnnounce();
                }
                break;
            case PLAY:
                spawnTimer -= dt;
                int maxAlive = Math.max(1, Math.min(8, (level == 0 ? 2 : 3) + level / 3 + (int) (stateTime / 60)
                        + D_ALIVE[difficulty]));
                if (toSpawn > 0 && spawnTimer <= 0 && countHostiles() < maxAlive) {
                    spawnWaveUnit();
                    toSpawn--;
                    spawnTimer = Math.max(0.8f, 2.8f - level * 0.2f) * (0.6f + rnd.nextFloat() * 0.8f);
                }
                if (toSpawn == 0 && countHostiles() == 0) {
                    orbs.clear();
                    setState(BOSS_INTRO);
                    audio.play(Audio.ALERT);
                    audio.say(vBoss(planet), 0, 0, true);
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
                    orbs.clear();
                    score += 1000 * (level + 1) + (int) hull * 10;
                    if (level == Planets.ALL.length - 1) {
                        setState(VICTORY);
                        audio.say(V_VICTORY, 0, 0, true);
                    } else {
                        setState(CLEAR);
                        audio.say(vClear(planet), 0, 0, true);
                    }
                }
                break;
            default:
                break;
        }

        updatePad(dt, fighting || state == BOSS_INTRO);

        // Tir du joueur (gâchette maintenue = tir continu)
        if (triggerHeld && fireCooldown <= 0 && (fighting || state == BOSS_INTRO)) {
            fire();
            fireCooldown = COOLDOWN[weapon] * (rapidTime > 0 ? 0.45f : 1f);
        }

        if (fighting) {
            updateHazards(dt);
            // Caisses d'armes et réparation de temps en temps
            crateTimer -= dt;
            if (crateTimer <= 0) {
                spawnPickup(true, randomOtherWeapon(), null);
                crateTimer = 20f + rnd.nextFloat() * 10f;
            }
            repairTimer -= dt;
            if (repairTimer <= 0 && hull < 65) {
                spawnPickup(false, BONUS_REPAIR, null);
                repairTimer = 28f;
            }
        }
        updateEnemies(dt, planet);
        updateOrbs(dt);
        updateRockets(dt);
        updatePickups(dt);
        updateParticles(dt);
        for (Iterator<Beam> it = beams.iterator(); it.hasNext(); ) {
            Beam b = it.next();
            b.t -= dt;
            if (b.t <= 0) {
                it.remove();
            }
        }
    }

    // --- Dangers des planètes ---

    private void hazardAnnounce() {
        switch (level) {
            case 1: audio.say(V_FOG, 0, 0, false); break;
            case 2: audio.say(V_STATION, 0, 0, false); break;
            case 6: audio.say(V_CLOAK, 0, 0, false); break;
            case 7: audio.say(V_WIND, 0, 0, false); break;
            default: break;
        }
    }

    private void updateHazards(float dt) {
        hazardTimer -= dt;
        switch (level) {
            case 0:
                // Mercure : éruption solaire, aveuglante si l'on regarde vers le Soleil
                if (hazardTimer <= 3.5f && !flareWarned) {
                    flareWarned = true;
                    audio.play(Audio.ALERT);
                    audio.say(V_FLARE, 0, 0, true);
                }
                if (hazardTimer <= 0) {
                    float dot = -(head[2] * SUN[0] + head[5] * SUN[1] + head[8] * SUN[2]);
                    if (dot > 0.55f) {
                        blind = 2.8f;
                        audio.say(V_BLIND, 0, 0, true);
                    } else {
                        lightning = 0.35f;
                    }
                    audio.play(Audio.BOOM, 0, false, 0.5f);
                    flareWarned = false;
                    hazardTimer = 22f + rnd.nextFloat() * 8f;
                }
                break;
            case 3:
                // Mars : pluie de météorites venant d'une direction
                if (hazardTimer <= 0) {
                    double az = rnd.nextDouble() * 2 * Math.PI;
                    int n = 4 + rnd.nextInt(3);
                    for (int i = 0; i < n; i++) {
                        enemies.add(meteor(az + (rnd.nextFloat() - 0.5f) * 0.5f, i * 0.9f));
                    }
                    float[] hs = headSpace((float) Math.sin(az), 0, (float) -Math.cos(az));
                    audio.say(V_METEOR, pan(hs), 0, true);
                    hazardTimer = 13f + rnd.nextFloat() * 6f;
                }
                break;
            case 4:
                // Jupiter : éclairs d'orage
                if (hazardTimer <= 0) {
                    lightning = 0.25f;
                    audio.play(Audio.BOOM, (rnd.nextFloat() - 0.5f) * 1.6f, false, 0.45f);
                    hazardTimer = 5f + rnd.nextFloat() * 8f;
                }
                break;
            case 7:
                // Neptune : vent qui tourne lentement et pousse les tirs
                windAngle += dt * 0.12f;
                wind[0] = (float) Math.cos(windAngle) * 1.3f;
                wind[2] = (float) Math.sin(windAngle) * 1.3f;
                if (particles.size() < 300) {
                    for (int i = 0; i < 2; i++) {
                        Particle p = new Particle();
                        p.x = (rnd.nextFloat() - 0.5f) * 20 - wind[0] * 6;
                        p.y = (rnd.nextFloat() - 0.4f) * 8;
                        p.z = (rnd.nextFloat() - 0.5f) * 20 - wind[2] * 6;
                        p.vx = wind[0] * 9;
                        p.vz = wind[2] * 9;
                        p.life = p.max = 1.6f;
                        p.r = 0.5f;
                        p.g = 0.7f;
                        p.b = 1f;
                        p.size = 0.05f;
                        particles.add(p);
                    }
                }
                break;
            default:
                break;
        }
    }

    // --- Apparition des ennemis ---

    /** Un ennemi de la vague, selon la planète (un essaim compte pour un). */
    private void spawnWaveUnit() {
        float r = rnd.nextFloat();
        switch (level) {
            case 1:
            case 3:
                if (r < 0.35f) {
                    enemies.add(kamikaze());
                    return;
                }
                break;
            case 2:
                if (r < 0.2f) {
                    enemies.add(tank());
                    return;
                }
                break;
            case 4:
                if (r < 0.5f) {
                    enemies.add(tank());
                    return;
                }
                break;
            case 5:
                if (r < 0.4f) {
                    spawnSwarm();
                    return;
                }
                break;
            case 6:
                if (r < 0.3f) {
                    enemies.add(kamikaze());
                    return;
                }
                break;
            case 7:
                if (r < 0.4f) {
                    spawnSwarm();
                    return;
                } else if (r < 0.7f) {
                    enemies.add(kamikaze());
                    return;
                }
                break;
            default:
                break;
        }
        enemies.add(drone());
    }

    /** Position de départ n'importe où autour du joueur : devant, derrière, au-dessus, en dessous. */
    private void place(Enemy e, float dist) {
        double az = rnd.nextDouble() * 2 * Math.PI;
        // Élévation répartie sur la sphère (pas seulement autour de l'horizon), sauf pile au zénith/nadir
        double el = Math.asin(Math.max(-0.92, Math.min(0.94, rnd.nextDouble() * 2 - 1)));
        e.x = (float) (Math.cos(el) * Math.sin(az) * dist);
        e.y = (float) (Math.sin(el) * dist);
        e.z = (float) (-Math.cos(el) * Math.cos(az) * dist);
        e.bob = rnd.nextFloat() * 6;
    }

    private Enemy drone() {
        Enemy e = new Enemy();
        e.kind = DRONE;
        place(e, 16);
        e.hp = e.maxHp = 1 + (level >= 3 ? 1 : 0) + (level >= 6 ? 1 : 0);
        e.radius = 0.45f;
        e.targetDist = 4.5f + rnd.nextFloat() * 3.5f;
        e.orbitSpeed = (rnd.nextBoolean() ? 1 : -1) * (0.12f + rnd.nextFloat() * 0.18f) * (1 + level * 0.08f);
        e.fireTimer = 4f + rnd.nextFloat() * 2.5f - Math.min(2f, level * 0.3f);
        return e;
    }

    private Enemy kamikaze() {
        Enemy e = new Enemy();
        e.kind = KAMIKAZE;
        place(e, 18);
        e.hp = e.maxHp = 1;
        e.radius = 0.42f;
        audio.say(V_KAMI, pan(headSpace(e.x, e.y, e.z)), 6000, false);
        return e;
    }

    private Enemy tank() {
        Enemy e = new Enemy();
        e.kind = TANK;
        place(e, 18);
        e.hp = e.maxHp = 4 + level / 2;
        e.radius = 0.8f;
        e.targetDist = 7f + rnd.nextFloat() * 2f;
        e.orbitSpeed = (rnd.nextBoolean() ? 1 : -1) * 0.07f;
        e.fireTimer = 3f;
        return e;
    }

    private void spawnSwarm() {
        Enemy lead = new Enemy();
        place(lead, 15);
        for (int i = 0; i < 5; i++) {
            Enemy e = new Enemy();
            e.kind = SWARM;
            e.x = lead.x + (rnd.nextFloat() - 0.5f) * 1.5f;
            e.y = lead.y + (rnd.nextFloat() - 0.5f) * 1.5f;
            e.z = lead.z + (rnd.nextFloat() - 0.5f) * 1.5f;
            e.hp = e.maxHp = 0.5f;
            e.radius = 0.28f;
            e.orbitSpeed = (i % 2 == 0 ? 1 : -1) * (0.5f + rnd.nextFloat() * 0.4f);
            e.bob = rnd.nextFloat() * 6;
            enemies.add(e);
        }
    }

    private Enemy meteor(double az, float delay) {
        Enemy e = new Enemy();
        e.kind = METEOR;
        float d = 26 + delay * 4;
        float el = (float) Math.asin(rnd.nextFloat() * 1.6f - 0.8f);
        e.x = (float) (Math.sin(az) * Math.cos(el) * d);
        e.y = (float) Math.sin(el) * d;
        e.z = (float) (-Math.cos(az) * Math.cos(el) * d);
        // Vise près du joueur
        float tx = (rnd.nextFloat() - 0.5f) * 2.2f, ty = (rnd.nextFloat() - 0.5f) * 1.6f, tz = (rnd.nextFloat() - 0.5f) * 2.2f;
        float dx = tx - e.x, dy = ty - e.y, dz = tz - e.z, l = len(dx, dy, dz);
        float speed = 6.5f + rnd.nextFloat() * 2f;
        e.vx = dx / l * speed;
        e.vy = dy / l * speed;
        e.vz = dz / l * speed;
        e.hp = e.maxHp = 3;
        e.radius = 0.7f + rnd.nextFloat() * 0.3f;
        e.bob = rnd.nextFloat() * 360;
        return e;
    }

    private void spawnBoss() {
        Planets.Planet p = Planets.ALL[level];
        Enemy b = makeBoss(p.bossHp, 1.3f, 0);
        float[] fwd = {-head[2], 0, -head[8]};
        float l = (float) Math.sqrt(fwd[0] * fwd[0] + fwd[2] * fwd[2]);
        if (l < 0.1f) {
            fwd[0] = 0;
            fwd[2] = -1;
            l = 1;
        }
        float el = (rnd.nextFloat() - 0.4f) * 1.1f;
        b.x = fwd[0] / l * 20 * (float) Math.cos(el);
        b.y = 20 * (float) Math.sin(el);
        b.z = fwd[2] / l * 20 * (float) Math.cos(el);
        enemies.add(b);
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

    // --- Ennemis ---

    private void updateEnemies(float dt, Planets.Planet planet) {
        List<Enemy> spawned = new ArrayList<>();
        boolean fighting = state == PLAY || state == BOSS;
        for (Iterator<Enemy> it = enemies.iterator(); it.hasNext(); ) {
            Enemy e = it.next();
            e.t += dt;
            e.reveal = Math.max(0, e.reveal - dt);
            if (e.hp <= 0) {
                it.remove();
                continue;
            }
            float d = len(e.x, e.y, e.z);
            switch (e.kind) {
                case SATELLITE:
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
                case ICE:
                    rotateAround(e, e.orbitSpeed * dt);
                    continue;
                case METEOR:
                    e.x += e.vx * dt;
                    e.y += e.vy * dt;
                    e.z += e.vz * dt;
                    if (len(e.x, e.y, e.z) < e.radius + 0.4f) {
                        explode(e.x, e.y, e.z, 1f, 0.5f, 0.2f, 40);
                        it.remove();
                        playerHit(35);
                        continue;
                    }
                    if (e.t > 8f) {
                        it.remove();   // passée sans toucher
                        continue;
                    }
                    if (e.t % 0.05f < dt) {
                        trail(e.x, e.y, e.z, 1f, 0.45f, 0.1f);
                    }
                    continue;
                case KAMIKAZE: {
                    // Fonce sur le joueur en zigzaguant
                    float speed = (3.2f + level * 0.2f) * (fighting ? 1 : 0.3f);
                    float k = Math.max(0, d - speed * dt) / d;
                    e.x *= k;
                    e.y *= k;
                    e.z *= k;
                    rotateAround(e, (float) Math.sin(e.t * 2.5f + e.bob) * dt * 0.6f);
                    if (d < 0.8f) {
                        explode(e.x, e.y, e.z, 1f, 0.4f, 0.1f, 40);
                        audio.play(Audio.BOOM);
                        it.remove();
                        playerHit(30);
                        continue;
                    }
                    if (e.t % 0.08f < dt) {
                        trail(e.x, e.y, e.z, 1f, 0.3f, 0.05f);
                    }
                    break;
                }
                case SWARM: {
                    // Spirale vers le joueur, puis percute
                    float speed = 2.2f + level * 0.15f;
                    float k = Math.max(0, d - speed * dt) / d;
                    e.x *= k;
                    e.y *= k;
                    e.z *= k;
                    rotateAround(e, e.orbitSpeed * dt);
                    e.y += (float) Math.sin(e.t * 4 + e.bob) * dt * 0.8f;
                    if (level == 7) {
                        e.x += wind[0] * dt * 0.5f;
                        e.z += wind[2] * dt * 0.5f;
                    }
                    if (d < 0.6f) {
                        explode(e.x, e.y, e.z, 1f, 0.8f, 0.2f, 15);
                        it.remove();
                        playerHit(12);
                        continue;
                    }
                    break;
                }
                default: {
                    // Drones, blindés et boss : approche, puis tournent autour du joueur
                    if (d > e.targetDist) {
                        float speed = (e.kind == BOSS_KIND ? 2.2f : e.kind == TANK ? 1.4f : 2.6f) * (1 + level * 0.06f);
                        float k = Math.max(0, d - speed * dt) / d;
                        e.x *= k;
                        e.y *= k;
                        e.z *= k;
                    }
                    rotateAround(e, e.orbitSpeed * dt);
                    e.y += (float) Math.sin(e.t * 1.3f + e.bob) * dt * 0.3f;
                    e.y = Math.max(-0.92f * e.targetDist, Math.min(0.94f * e.targetDist, e.y));
                    break;
                }
            }
            // Uranus : ennemis camouflés, visibles un instant quand ils tirent ou sont touchés
            if (level == 6 && e.kind != BOSS_KIND) {
                e.alpha = e.reveal > 0 ? 1f : 0.13f + 0.07f * (float) Math.sin(e.t * 9);
            }
            if (!fighting) {
                continue;
            }
            e.fireTimer -= dt;
            if (e.kind == DRONE) {
                if (e.fireTimer <= 0 && d < e.targetDist + 3) {
                    shoot(e, 0, 0, station && rnd.nextBoolean());
                    e.fireTimer = Math.max(1.6f, 5f - level * 0.4f) * (0.7f + rnd.nextFloat() * 0.6f) * D_FIRE[difficulty];
                }
            } else if (e.kind == TANK) {
                if (e.fireTimer <= 0 && d < e.targetDist + 3) {
                    boolean st = station && rnd.nextBoolean();
                    shoot(e, -0.12f, 0, st);
                    shoot(e, 0, 0, st);
                    shoot(e, 0.12f, 0, st);
                    e.fireTimer = 4.5f;
                }
            } else if (e.kind == BOSS_KIND) {
                bossAbility(e, dt, planet, spawned);
            }
        }
        enemies.addAll(spawned);
    }

    private static void rotateAround(Enemy e, float a) {
        float c = (float) Math.cos(a), s = (float) Math.sin(a);
        float nx = e.x * c - e.z * s, nz = e.x * s + e.z * c;
        e.x = nx;
        e.z = nz;
    }

    private void bossAbility(Enemy b, float dt, Planets.Planet p, List<Enemy> spawned) {
        b.abilityTimer -= dt;
        b.alpha = 1f;
        b.shielded = false;
        switch (p.power) {
            case Planets.TELEPORT:
                if (b.abilityTimer <= 0) {
                    explode(b.x, b.y, b.z, 0.7f, 0.7f, 1f, 20);
                    place(b, 9);
                    b.abilityTimer = 3.5f;
                }
                if (b.fireTimer <= 0) {
                    shoot(b, 0, 0, false);
                    b.fireTimer = 1.1f;
                }
                break;
            case Planets.SPREAD:
                if (b.fireTimer <= 0) {
                    for (int i = -2; i <= 2; i++) {
                        shoot(b, i * 0.22f, 0, false);
                    }
                    b.fireTimer = 2.6f;
                }
                break;
            case Planets.SUMMON:
                if (b.abilityTimer <= 0 && countHostiles() < 4) {
                    spawned.add(drone());
                    spawned.add(drone());
                    b.abilityTimer = 9f;
                    audio.say(V_REINF, 0, 2000, false);
                }
                if (b.fireTimer <= 0) {
                    shoot(b, 0, 0, station && rnd.nextBoolean());
                    b.fireTimer = 1.8f;
                }
                break;
            case Planets.SHIELD:
                b.shielded = (b.t % 6f) < 3f;
                if (b.fireTimer <= 0 && !b.shielded) {
                    for (int i = 0; i < 3; i++) {
                        shoot(b, (rnd.nextFloat() - 0.5f) * 0.3f, (rnd.nextFloat() - 0.5f) * 0.2f, false);
                    }
                    b.fireTimer = 1.4f;
                }
                break;
            case Planets.NOVA:
                if (b.fireTimer <= 0) {
                    for (int i = 0; i < 8; i++) {
                        double ang = i * Math.PI / 4;
                        shoot(b, (float) Math.cos(ang) * 0.35f, (float) Math.sin(ang) * 0.25f, false);
                    }
                    shoot(b, 0, 0, false);
                    b.fireTimer = 3.2f;
                }
                break;
            case Planets.SATELLITES:
                if (b.fireTimer <= 0) {
                    shoot(b, 0, 0, false);
                    shoot(b, 0.15f, 0, false);
                    b.fireTimer = 1.6f;
                }
                break;
            case Planets.CLOAK:
                float cyc = b.t % 7f;
                b.alpha = cyc < 3.5f || b.reveal > 0 ? 1f : 0.1f;
                if (cyc >= 3.5f && cyc - dt < 3.5f) {
                    audio.say(V_CLOAK, 0, 2000, false);
                }
                if (b.fireTimer <= 0) {
                    shoot(b, 0, 0, false);
                    b.fireTimer = 1.3f;
                }
                break;
            case Planets.SPLIT:
                if (b.fireTimer <= 0) {
                    shoot(b, 0, 0, false);
                    b.fireTimer = 1.5f - b.gen * 0.2f;
                }
                break;
            default:
                break;
        }
    }

    /** Tir ennemi vers le joueur, ou vers la station (écart latéral / vertical en radians). */
    private void shoot(Enemy e, float spreadX, float spreadY, boolean atStation) {
        Orb o = new Orb();
        o.x = e.x;
        o.y = e.y;
        o.z = e.z;
        o.atStation = atStation;
        float tx = atStation ? stationX : 0, ty = atStation ? stationY : 0, tz = atStation ? stationZ : 0;
        float dx = tx - e.x, dy = ty - e.y, dz = tz - e.z;
        float d = len(dx, dy, dz);
        dx /= d;
        dy /= d;
        dz /= d;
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
        float speed = (1.7f + level * 0.18f) * D_SPEED[difficulty];
        o.vx = dx / l * speed;
        o.vy = dy / l * speed;
        o.vz = dz / l * speed;
        orbs.add(o);
        e.reveal = 1f;
        float[] hs = headSpace(e.x, e.y, e.z);
        audio.play(Audio.SHOT, pan(hs), hs[2] > 0, 0.5f);
    }

    private void updateOrbs(float dt) {
        for (Iterator<Orb> it = orbs.iterator(); it.hasNext(); ) {
            Orb o = it.next();
            if (level == 7) {
                // Neptune : le vent dévie les tirs
                o.vx += wind[0] * dt * 0.35f;
                o.vz += wind[2] * dt * 0.35f;
            }
            o.x += o.vx * dt;
            o.y += o.vy * dt;
            o.z += o.vz * dt;
            o.life -= dt;
            if (station && len(o.x - stationX, o.y - stationY, o.z - stationZ) < 1.7f) {
                it.remove();
                explode(o.x, o.y, o.z, 1f, 0.6f, 0.2f, 10);
                stationHit(7);
                continue;
            }
            float d = len(o.x, o.y, o.z);
            if (shieldUp && d < 1.1f && inFront(o.x, o.y, o.z)) {
                it.remove();
                explode(o.x, o.y, o.z, 0.4f, 0.8f, 1f, 10);
                shieldEnergy = Math.max(0, shieldEnergy - 0.06f);
                audio.play(Audio.HIT, 0, false, 0.3f);
                score += 5;
                continue;
            }
            if (d < 0.45f) {
                it.remove();
                playerHit(18);
            } else if (o.life <= 0 || d > 40) {
                it.remove();
            }
        }
    }

    private void stationHit(float dmg) {
        stationHp -= dmg;
        if (!stationWarned && stationHp < 50) {
            stationWarned = true;
            audio.say(V_STATION, 0, 0, true);
        }
        if (stationHp <= 0 && state != OVER) {
            explode(stationX, stationY, stationZ, 1f, 0.6f, 0.3f, 150);
            audio.play(Audio.BOOM);
            setState(OVER);
            audio.say(V_STATION_LOST, 0, 0, true);
        }
    }

    private void playerHit(float dmg) {
        if (invuln > 0 || state == OVER) {
            return;
        }
        if (shieldUp) {
            // Choc encaissé en partie par le bouclier
            shieldEnergy = Math.max(0, shieldEnergy - 0.25f);
            dmg *= 0.3f;
        }
        hull -= dmg * D_DAMAGE[difficulty];
        invuln = 0.8f;
        flash = 1f;
        audio.play(Audio.HIT);
        if (hull <= 0) {
            hull = 0;
            setState(OVER);
            audio.say(V_DESTROYED, 0, 0, true);
        } else if (hull < 30 && !hullWarned) {
            hullWarned = true;
            audio.say(V_HULL, 0, 0, true);
        }
    }

    // --- Tir du joueur ---

    private void fire() {
        float[] c = WEAPON_COLOR[weapon];
        switch (weapon) {
            case W_SMG:
                hitscan(aimO, jitter(aimD, 0.018f), 0.55f, 45, c);
                audio.play(Audio.LASER, 0.3f, false, 0.35f);
                break;
            case W_SHOTGUN:
                for (int i = 0; i < 8; i++) {
                    hitscan(aimO, jitter(aimD, 0.085f), 1f, 15, c);
                }
                audio.play(Audio.BOOM, 0.3f, false, 0.45f);
                break;
            case W_DUAL: {
                // Une main puis l'autre, les deux tirs convergent vers la cible
                dualRight = !dualRight;
                float side = dualRight ? 0.16f : -0.16f;
                float[] o = {aimO[0] + head[0] * side, aimO[1] + head[3] * side, aimO[2] + head[6] * side};
                float[] target = {aimO[0] + aimD[0] * 20, aimO[1] + aimD[1] * 20, aimO[2] + aimD[2] * 20};
                float[] d = {target[0] - o[0], target[1] - o[1], target[2] - o[2]};
                float l = len(d[0], d[1], d[2]);
                d[0] /= l;
                d[1] /= l;
                d[2] /= l;
                hitscan(o, d, 1f, 45, c);
                audio.play(Audio.LASER, dualRight ? 0.6f : -0.6f, false, 0.5f);
                break;
            }
            case W_BAZOOKA: {
                Rocket r = new Rocket();
                r.x = aimO[0];
                r.y = aimO[1];
                r.z = aimO[2];
                r.vx = aimD[0] * 16;
                r.vy = aimD[1] * 16;
                r.vz = aimD[2] * 16;
                rockets.add(r);
                audio.play(Audio.SHOT, 0.3f, false, 1f);
                break;
            }
            default:
                hitscan(aimO, aimD, 1f, 45, c);
                audio.play(Audio.LASER, 0.3f, false, 0.6f);
                break;
        }
        if (ammo > 0 && --ammo == 0) {
            weapon = W_PISTOL;
            ammo = -1;
            audio.say(V_EMPTY, 0, 0, false);
        }
    }

    private float[] jitter(float[] d, float amount) {
        float[] r = {d[0] + (rnd.nextFloat() - 0.5f) * 2 * amount, d[1] + (rnd.nextFloat() - 0.5f) * 2 * amount,
                d[2] + (rnd.nextFloat() - 0.5f) * 2 * amount};
        float l = len(r[0], r[1], r[2]);
        r[0] /= l;
        r[1] /= l;
        r[2] /= l;
        return r;
    }

    /** Tir instantané : touche le premier objet sur le rayon. */
    private void hitscan(float[] o, float[] d, float dmg, float range, float[] color) {
        float best = range;
        Object target = null;
        for (Enemy e : enemies) {
            if (e.hp <= 0) {
                continue;
            }
            float t = raySphere(o, d, e.x, e.y, e.z, e.radius + 0.1f);
            if (t > 0 && t < best) {
                best = t;
                target = e;
            }
        }
        for (Orb ob : orbs) {
            float t = raySphere(o, d, ob.x, ob.y, ob.z, 0.32f);
            if (t > 0 && t < best) {
                best = t;
                target = ob;
            }
        }
        for (Pickup p : pickups) {
            float t = raySphere(o, d, p.x, p.y, p.z, 0.5f);
            if (t > 0 && t < best) {
                best = t;
                target = p;
            }
        }
        Beam b = new Beam();
        b.ox = o[0];
        b.oy = o[1];
        b.oz = o[2];
        b.ex = o[0] + d[0] * best;
        b.ey = o[1] + d[1] * best;
        b.ez = o[2] + d[2] * best;
        b.t = 0.07f;
        b.color = color;
        beams.add(b);
        if (target instanceof Enemy) {
            damage((Enemy) target, dmg, b.ex, b.ey, b.ez);
        } else if (target instanceof Orb) {
            Orb ob = (Orb) target;
            orbs.remove(ob);
            score += 5;
            explode(ob.x, ob.y, ob.z, 1f, 0.6f, 0.2f, 8);
        } else if (target instanceof Pickup) {
            collect((Pickup) target);
        }
    }

    private void updateRockets(float dt) {
        for (Iterator<Rocket> it = rockets.iterator(); it.hasNext(); ) {
            Rocket r = it.next();
            if (r.target != null && r.target.hp > 0) {
                // Tête chercheuse : vire vers la cible
                float dx = r.target.x - r.x, dy = r.target.y - r.y, dz = r.target.z - r.z;
                float l = len(dx, dy, dz), sp = len(r.vx, r.vy, r.vz);
                float k = Math.min(1f, dt * 4f);
                r.vx += (dx / l * sp - r.vx) * k;
                r.vy += (dy / l * sp - r.vy) * k;
                r.vz += (dz / l * sp - r.vz) * k;
            }
            r.x += r.vx * dt;
            r.y += r.vy * dt;
            r.z += r.vz * dt;
            r.life -= dt;
            if (r.target != null) {
                trail(r.x, r.y, r.z, 0.5f, 0.9f, 1f);
            } else {
                trail(r.x, r.y, r.z, 1f, 0.6f, 0.2f);
            }
            boolean boom = r.life <= 0;
            for (Enemy e : enemies) {
                if (len(e.x - r.x, e.y - r.y, e.z - r.z) < e.radius + 0.3f) {
                    boom = true;
                }
            }
            for (Pickup p : pickups) {
                if (len(p.x - r.x, p.y - r.y, p.z - r.z) < 0.6f) {
                    boom = true;
                }
            }
            if (boom) {
                it.remove();
                blast(r.x, r.y, r.z, r.radius, r.dmg);
            }
        }
    }

    /** Explosion de zone (bazooka, onde de choc). */
    private void blast(float x, float y, float z, float radius, float dmg) {
        explode(x, y, z, 1f, 0.55f, 0.15f, 70);
        float[] hs = headSpace(x, y, z);
        audio.play(Audio.BOOM, pan(hs), hs[2] > 0, 1f);
        for (Enemy e : new ArrayList<>(enemies)) {
            float d = len(e.x - x, e.y - y, e.z - z);
            if (d < radius + e.radius) {
                damage(e, dmg * (1 - 0.5f * d / (radius + e.radius)), e.x, e.y, e.z);
            }
        }
        for (Iterator<Orb> it = orbs.iterator(); it.hasNext(); ) {
            Orb o = it.next();
            if (len(o.x - x, o.y - y, o.z - z) < radius) {
                it.remove();
            }
        }
        for (Pickup p : new ArrayList<>(pickups)) {
            if (len(p.x - x, p.y - y, p.z - z) < radius) {
                collect(p);
            }
        }
    }

    private void damage(Enemy e, float dmg, float hx, float hy, float hz) {
        if (e.hp <= 0) {
            return;
        }
        if (e.kind == BOSS_KIND && e.shielded) {
            explode(hx, hy, hz, 0.4f, 0.8f, 1f, 4);   // ricochet sur le bouclier
            return;
        }
        e.hp -= dmg;
        e.reveal = 1.2f;
        explode(hx, hy, hz, 1f, 0.9f, 0.5f, 4);
        if (e.hp > 0) {
            return;
        }
        float[] hs = headSpace(e.x, e.y, e.z);
        audio.play(Audio.BOOM, pan(hs), hs[2] > 0, e.kind == BOSS_KIND ? 1f : 0.8f);
        if (e.kind != ICE && e.kind != METEOR) {
            addSpecial(e.kind == TANK ? 0.15f : e.kind == SWARM ? 0.03f : e.kind == BOSS_KIND ? 0.3f : 0.08f);
        }
        switch (e.kind) {
            case DRONE:
            case KAMIKAZE:
                score += 100;
                explode(e.x, e.y, e.z, 1f, 0.45f, 0.2f, 40);
                maybeDrop(e);
                break;
            case TANK:
                score += 250;
                explode(e.x, e.y, e.z, 1f, 0.5f, 0.2f, 70);
                maybeDrop(e);
                break;
            case SWARM:
                score += 40;
                explode(e.x, e.y, e.z, 1f, 0.8f, 0.2f, 15);
                break;
            case METEOR:
                score += 80;
                explode(e.x, e.y, e.z, 0.8f, 0.5f, 0.3f, 45);
                break;
            case ICE:
                score += 20;
                explode(e.x, e.y, e.z, 0.7f, 0.9f, 1f, 30);
                break;
            case SATELLITE:
                score += 150;
                explode(e.x, e.y, e.z, 0.6f, 0.9f, 1f, 25);
                break;
            default:
                explode(e.x, e.y, e.z, 1f, 0.3f, 0.9f, 120);
                // Hydre : se divise en deux, deux fois
                if (Planets.ALL[level].power == Planets.SPLIT && e.gen < 2) {
                    for (int i = 0; i < 2; i++) {
                        Enemy c = makeBoss(Planets.ALL[level].bossHp / (2f * (e.gen + 1)), e.radius * 0.7f, e.gen + 1);
                        c.x = e.x + (i == 0 ? 1.5f : -1.5f);
                        c.y = e.y;
                        c.z = e.z;
                        c.orbitSpeed = e.orbitSpeed * (i == 0 ? 1.4f : -1.4f);
                        enemies.add(c);
                    }
                    audio.say(V_SPLIT, 0, 1500, false);
                }
                break;
        }
    }

    private void maybeDrop(Enemy e) {
        float r = rnd.nextFloat();
        if (r < 0.08f) {
            spawnPickup(true, randomOtherWeapon(), e);
        } else if (r < 0.2f) {
            spawnPickup(false, rnd.nextInt(3), e);
        }
    }

    private int randomOtherWeapon() {
        int w;
        do {
            w = 1 + rnd.nextInt(WEAPONS.length - 1);
        } while (w == weapon);
        return w;
    }

    private void spawnPickup(boolean crate, int type, Enemy at) {
        Pickup p = new Pickup();
        p.crate = crate;
        p.type = type;
        if (at != null) {
            p.x = at.x;
            p.y = at.y;
            p.z = at.z;
        } else {
            // Pas trop loin du regard, pour qu'on la remarque
            double az = Math.atan2(-head[2], -head[8]) + (rnd.nextFloat() - 0.5f) * 1.6f;
            float d = 5f + rnd.nextFloat() * 2f;
            p.x = (float) Math.sin(az) * d;
            p.y = rnd.nextFloat() * 1.5f;
            p.z = (float) Math.cos(az) * d;
        }
        pickups.add(p);
    }

    private void updatePickups(float dt) {
        for (Iterator<Pickup> it = pickups.iterator(); it.hasNext(); ) {
            Pickup p = it.next();
            p.t += dt;
            p.y += (float) Math.sin(p.t * 2) * dt * 0.1f;
            if (p.t > 16) {
                it.remove();
            }
        }
    }

    private void collect(Pickup p) {
        if (!pickups.remove(p)) {
            return;
        }
        audio.play(Audio.POWER);
        if (p.crate) {
            weapon = p.type;
            ammo = AMMO[p.type];
            audio.say(vWeapon(p.type), 0, 0, true);
            return;
        }
        switch (p.type) {
            case BONUS_RAPID:
                rapidTime = 12f;
                audio.say(V_RAPID, 0, 0, false);
                break;
            case BONUS_REPAIR:
                hull = Math.min(100, hull + 35);
                if (hull >= 30) {
                    hullWarned = false;
                }
                if (station) {
                    stationHp = Math.min(100, stationHp + 20);
                }
                audio.say(V_REPAIR, 0, 0, false);
                break;
            default:
                // Onde de choc autour du joueur : détruit les tirs, touche tout ce qui est proche
                blast(0, 0, 0, 9f, 3f);
                flash = 0.5f;
                audio.say(V_BOMB, 0, 0, false);
                break;
        }
    }

    // --- Pad : bouclier, tir chargé, frappe, radar ---

    private void updatePad(float dt, boolean active) {
        // Bouclier : se vide quand il est levé, se recharge ensuite
        boolean want = shieldHeld && active && shieldEnergy > 0.05f && shieldCooldown <= 0;
        if (want) {
            shieldEnergy = Math.max(0, shieldEnergy - dt * 0.3f);
            if (shieldEnergy <= 0.05f) {
                shieldCooldown = 1.5f;
                if (!shieldWarned) {
                    shieldWarned = true;
                    audio.say(V_SHIELD_LOW, 0, 0, false);
                }
            }
        } else {
            shieldCooldown = Math.max(0, shieldCooldown - dt);
            if (!shieldHeld) {
                shieldEnergy = Math.min(1f, shieldEnergy + dt * 0.18f);
                if (shieldEnergy > 0.5f) {
                    shieldWarned = false;
                }
            }
        }
        shieldUp = want;

        // Tir chargé : la charge monte tant que le clic est tenu, le tir part au relâchement
        if (chargeHeld && active) {
            float before = charge;
            charge = Math.min(1f, charge + dt / 1.3f);
            if (before < 1f && charge >= 1f) {
                audio.play(Audio.PING, 0, false, 1f);
            }
        } else if (charge > 0) {
            if (charge > 0.2f && active) {
                chargedShot(charge);
            }
            charge = 0;
        }
    }

    private boolean inFront(float x, float y, float z) {
        float l = len(x, y, z);
        float dot = -(head[2] * x + head[5] * y + head[8] * z) / l;
        return dot > 0.5f;   // à moins de 60° du regard
    }

    /** Rayon chargé : traverse tout ce qu'il rencontre, dégâts selon la charge. */
    private void chargedShot(float c) {
        float dmg = 2f + 6f * c;
        float[] col = {0.6f, 0.4f, 1f};
        List<Enemy> hit = new ArrayList<>();
        for (Enemy e : enemies) {
            if (e.hp > 0 && raySphere(aimO, aimD, e.x, e.y, e.z, e.radius + 0.25f) > 0) {
                hit.add(e);
            }
        }
        for (Enemy e : hit) {
            damage(e, dmg, e.x, e.y, e.z);
        }
        for (Iterator<Orb> it = orbs.iterator(); it.hasNext(); ) {
            Orb o = it.next();
            if (raySphere(aimO, aimD, o.x, o.y, o.z, 0.5f) > 0) {
                it.remove();
                explode(o.x, o.y, o.z, 0.6f, 0.4f, 1f, 6);
            }
        }
        for (Pickup p : new ArrayList<>(pickups)) {
            if (raySphere(aimO, aimD, p.x, p.y, p.z, 0.5f) > 0) {
                collect(p);
            }
        }
        // Rayon épais : plusieurs traits et des lueurs tout du long
        for (int i = 0; i < 4; i++) {
            Beam b = new Beam();
            float j = (i - 1.5f) * 0.02f * c;
            b.ox = aimO[0] + j;
            b.oy = aimO[1] + j;
            b.oz = aimO[2];
            b.ex = aimO[0] + aimD[0] * 45;
            b.ey = aimO[1] + aimD[1] * 45;
            b.ez = aimO[2] + aimD[2] * 45;
            b.t = 0.25f;
            b.color = col;
            beams.add(b);
        }
        for (int i = 1; i < 30; i++) {
            float t = i * 1.5f;
            trail(aimO[0] + aimD[0] * t, aimO[1] + aimD[1] * t, aimO[2] + aimD[2] * t, 0.6f, 0.4f, 1f);
        }
        audio.play(Audio.BOOM, 0.2f, false, 0.6f + 0.4f * c);
        audio.play(Audio.LASER, 0.2f, false, 1f);
    }

    private void addSpecial(float v) {
        special = Math.min(1f, special + v);
        if (special >= 1f && !specialAnnounced) {
            specialAnnounced = true;
            audio.say(V_STRIKE_READY, 0, 0, false);
        }
    }

    /** Frappe : missiles à tête chercheuse vers les ennemis les plus proches. */
    private void launchStrike() {
        special = 0;
        specialAnnounced = false;
        List<Enemy> targets = new ArrayList<>();
        for (Enemy e : enemies) {
            if (e.hp > 0 && (hostile(e) || e.kind == BOSS_KIND || e.kind == METEOR || e.kind == SATELLITE)) {
                targets.add(e);
            }
        }
        targets.sort((a, b) -> Float.compare(len(a.x, a.y, a.z), len(b.x, b.y, b.z)));
        for (int i = 0; i < 8; i++) {
            Rocket r = new Rocket();
            r.x = aimO[0];
            r.y = aimO[1] + 0.2f;
            r.z = aimO[2];
            double a = i * Math.PI / 4;
            // Départ en gerbe, puis virage vers la cible
            r.vx = aimD[0] * 6 + (float) Math.cos(a) * 4;
            r.vy = aimD[1] * 6 + 3 + (float) Math.sin(a) * 2;
            r.vz = aimD[2] * 6 + (float) Math.sin(a) * 4;
            r.life = 5f;
            r.radius = 1.6f;
            r.dmg = 3f;
            r.target = targets.isEmpty() ? null : targets.get(i % targets.size());
            rockets.add(r);
        }
        audio.play(Audio.POWER);
        audio.say(V_STRIKE, 0, 0, true);
    }

    private void updateRadar() {
        if (!radarOn || !playing()) {
            radar = new float[0];
            return;
        }
        // Repère « boussole » : devant le regard = haut du radar (lacet seulement)
        float fx = -head[2], fz = -head[8];
        float fl = (float) Math.sqrt(fx * fx + fz * fz);
        if (fl < 0.01f) {
            fx = 0;
            fz = -1;
            fl = 1;
        }
        fx /= fl;
        fz /= fl;
        float rx = -fz, rz = fx;   // droite
        List<float[]> pts = new ArrayList<>();
        for (Enemy e : enemies) {
            if (e.hp <= 0 || e.kind == ICE) {
                continue;
            }
            int type = e.kind == BOSS_KIND ? 2 : e.kind == SATELLITE ? 3 : e.kind == METEOR ? 4 : 1;
            pts.add(new float[]{e.x * rx + e.z * rz, e.x * fx + e.z * fz, e.y, type});
        }
        for (Orb o : orbs) {
            pts.add(new float[]{o.x * rx + o.z * rz, o.x * fx + o.z * fz, o.y, 5});
        }
        for (Pickup p : pickups) {
            pts.add(new float[]{p.x * rx + p.z * rz, p.x * fx + p.z * fz, p.y, 6});
        }
        if (station) {
            pts.add(new float[]{stationX * rx + stationZ * rz, stationX * fx + stationZ * fz, stationY, 7});
        }
        float[] out = new float[pts.size() * 4];
        for (int i = 0; i < pts.size(); i++) {
            System.arraycopy(pts.get(i), 0, out, i * 4, 4);
        }
        radar = out;
    }

    private void drawShieldAndCharge(float[] view, float[] proj) {
        if (shieldUp) {
            // Bouclier : disque d'énergie à 0,9 m devant le regard
            float fx = -head[2], fy = -head[5], fz = -head[8];
            float yaw = (float) Math.toDegrees(Math.atan2(fx, fz)) + 180;
            float pitch = (float) Math.toDegrees(Math.asin(Math.max(-1, Math.min(1, fy))));
            float a = 0.18f + 0.1f * shieldEnergy;
            gfx.drawMesh(view, proj, gfx.sphere, fx * 0.9f, fy * 0.9f, fz * 0.9f, 0.75f, 0.6f, 0.06f, yaw, pitch,
                    new float[]{0.2f, 0.5f, 1f}, null, new float[]{0.1f, 0.35f, 0.8f}, a, 0);
            gfx.drawMesh(view, proj, gfx.ring, fx * 0.9f, fy * 0.9f, fz * 0.9f, 0.75f, 0.75f, 0.75f, yaw, pitch + 90,
                    new float[]{0.4f, 0.8f, 1f}, null, new float[]{0.3f, 0.6f, 1f}, 0.5f, 0);
        }
        if (charge > 0) {
            // Charge : boule d'énergie qui grossit au bout du canon
            float s = 0.05f + 0.25f * charge;
            float px = aimO[0] + aimD[0] * 0.6f, py = aimO[1] + aimD[1] * 0.6f, pz = aimO[2] + aimD[2] * 0.6f;
            float pulse = charge >= 1f ? 0.8f + 0.2f * (float) Math.sin(SystemClock.uptimeMillis() / 50.0) : 1f;
            gfx.glow(px, py, pz, 0.6f, 0.4f, 1f, pulse, s);
            gfx.glow(px, py, pz, 1f, 1f, 1f, pulse, s * 0.4f);
        }
    }

    private float raySphere(float[] o, float[] d, float cx, float cy, float cz, float r) {
        float ox = cx - o[0], oy = cy - o[1], oz = cz - o[2];
        float t = ox * d[0] + oy * d[1] + oz * d[2];
        if (t < 0) {
            return -1;
        }
        float px = ox - d[0] * t, py = oy - d[1] * t, pz = oz - d[2] * t;
        return px * px + py * py + pz * pz <= r * r ? t : -1;
    }

    // --- Particules ---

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
        for (int i = 0; i < n && particles.size() < 450; i++) {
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

    /** Traînée (météorite, kamikaze, roquette). */
    private void trail(float x, float y, float z, float r, float g, float b) {
        if (particles.size() > 420) {
            return;
        }
        Particle p = new Particle();
        p.x = x;
        p.y = y;
        p.z = z;
        p.vx = (rnd.nextFloat() - 0.5f) * 0.4f;
        p.vy = (rnd.nextFloat() - 0.5f) * 0.4f;
        p.vz = (rnd.nextFloat() - 0.5f) * 0.4f;
        p.life = p.max = 0.45f;
        p.r = r;
        p.g = g;
        p.b = b;
        p.size = 0.14f;
        particles.add(p);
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

    private static boolean offScreen(float[] hs) {
        float d = len(hs[0], hs[1], hs[2]);
        return -hs[2] / d < 0.82f;
    }

    private void computeThreats(float dt) {
        Arrays.fill(edge, 0);
        boolean on = playing();
        flashColor[0] = on ? flash * 0.6f : 0;
        flashColor[1] = flashColor[2] = 0;
        // Éblouissement (éruption) et éclairs : voile plein écran
        float bl = Math.min(1f, blind / 1.2f);
        float li = lightning > 0 ? lightning * 2.4f : 0;
        blindColor[0] = bl + li * 0.6f;
        blindColor[1] = bl * 0.95f + li * 0.7f;
        blindColor[2] = bl * 0.8f + li;
        if (!on) {
            return;
        }
        List<float[]> threats = new ArrayList<>();
        for (Orb o : orbs) {
            if (o.atStation) {
                continue;
            }
            float[] hs = headSpace(o.x, o.y, o.z);
            if (offScreen(hs)) {
                float d = len(o.x, o.y, o.z);
                threats.add(new float[]{hs[0], hs[1], hs[2], Math.min(1f, 3f / d) + 0.4f});
            }
        }
        for (Enemy e : enemies) {
            if (e.kind == ICE || e.kind == SATELLITE) {
                continue;
            }
            float[] hs = headSpace(e.x, e.y, e.z);
            if (offScreen(hs)) {
                float d = len(e.x, e.y, e.z);
                float w = e.kind == BOSS_KIND ? 0.9f : e.kind == KAMIKAZE || e.kind == METEOR || e.kind == SWARM
                        ? 0.5f + Math.min(0.5f, 4f / d) : 0.45f;
                threats.add(new float[]{hs[0], hs[1], hs[2], w});
            }
        }
        threats.sort((a, b) -> Float.compare(b[3], a[3]));
        for (int i = 0; i < Math.min(4, threats.size()); i++) {
            float[] t = threats.get(i);
            float l = (float) Math.sqrt(t[0] * t[0] + t[1] * t[1]);
            float dx = l > 0.05f ? t[0] / l : (t[0] >= 0 ? 1 : -1), dy = l > 0.05f ? t[1] / l : 0;
            edge[i * 3] = dx;
            edge[i * 3 + 1] = dy;
            float pulse = 0.65f + 0.35f * (float) Math.sin(SystemClock.uptimeMillis() / 1000.0 * (4 + t[3] * 6));
            edge[i * 3 + 2] = Math.min(1f, t[3]) * pulse * edgeLight;
        }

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
                voiceTimer = 5f;
            }
        }
    }

    private static String direction(float[] hs) {
        float x = hs[0], y = hs[1], z = hs[2];
        if (Math.abs(y) > Math.max(Math.abs(x), Math.abs(z)) * 1.2f) {
            return y > 0 ? V_UP : V_DOWN;
        }
        if (z > Math.abs(x)) {
            return V_BEHIND;
        }
        return x < 0 ? V_LEFT : V_RIGHT;
    }

    private static float len(float x, float y, float z) {
        return (float) Math.sqrt(x * x + y * y + z * z);
    }

    // --- Rendu ---

    /** Opacité selon la distance (Vénus : brouillard acide). */
    private float fog(float x, float y, float z) {
        if (level != 1) {
            return 1f;
        }
        float d = len(x, y, z);
        return Math.max(0.06f, Math.min(1f, (10.5f - d) / 5f));
    }

    @Override
    public void drawEye(int eye, float[] view, float[] projection) {
        if (state == TRAVEL || state == VISIT) {
            drawVisit(eye, view, projection);
            return;
        }
        if (arBackground() && passthrough.isEnabled()) {
            // Menu : la pièce réelle (caméra) dans une fenêtre, l'espace tout autour
            GLES20.glClearColor(0.005f, 0.006f, 0.02f, 1f);
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT | GLES20.GL_DEPTH_BUFFER_BIT);
            System.arraycopy(view, 0, rotView, 0, 16);
            rotView[12] = rotView[13] = rotView[14] = 0;
            drawCelestial(projection);
            drawSky(projection);
            GLES20.glEnable(GLES20.GL_DEPTH_TEST);
            GLES20.glClear(GLES20.GL_DEPTH_BUFFER_BIT);
            passthrough.draw(eye, projection);
            gfx.clearBatch();
            for (Particle p : particles) {
                gfx.glow(p.x, p.y, p.z, p.r, p.g, p.b, p.life / p.max, p.size);
            }
            gfx.drawBatch(view, projection);
            float[] end = {aimO[0] + aimD[0] * 12, aimO[1] + aimD[1] * 12, aimO[2] + aimD[2] * 12};
            if (usingController) {
                shapes.drawLine(view, projection, aimO, end, AIM);
            }
            shapes.drawPoint(view, projection, end, 10f, DOT);
            drawPanels(eye, view, projection);
            return;
        }
        boolean venus = level == 1;
        if (venus) {
            GLES20.glClearColor(0.16f, 0.12f, 0.04f, 1f);
        } else {
            GLES20.glClearColor(0.005f, 0.006f, 0.02f, 1f);
        }
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT | GLES20.GL_DEPTH_BUFFER_BIT);
        System.arraycopy(view, 0, rotView, 0, 16);
        rotView[12] = rotView[13] = rotView[14] = 0;
        if (!venus) {
            drawCelestial(projection);
        }
        drawSky(projection);
        GLES20.glEnable(GLES20.GL_DEPTH_TEST);
        GLES20.glClear(GLES20.GL_DEPTH_BUFFER_BIT);

        Planets.Planet pl = Planets.ALL[level];
        float now = SystemClock.uptimeMillis() / 1000f;
        gfx.clearBatch();
        if (station) {
            drawStation(view, projection, now);
        }
        for (Enemy e : enemies) {
            float a = Math.min(e.alpha, fog(e.x, e.y, e.z));
            switch (e.kind) {
                case DRONE:
                    drawDrone(view, projection, e, now, a);
                    break;
                case KAMIKAZE:
                    gfx.drawMesh(view, projection, gfx.sphere, e.x, e.y, e.z, 0.3f, 0.3f, 0.3f, now * 200, 30,
                            new float[]{0.9f, 0.3f, 0.1f}, null, new float[]{0.6f, 0.15f, 0.02f}, a, 0);
                    for (int i = 0; i < 4; i++) {
                        double ang = i * Math.PI / 2 + now * 3;
                        gfx.drawMesh(view, projection, gfx.smallSphere, e.x + (float) Math.cos(ang) * 0.32f, e.y,
                                e.z + (float) Math.sin(ang) * 0.32f, 0.1f, 0.1f, 0.1f, 0, 0,
                                new float[]{1f, 0.8f, 0.2f}, null, new float[]{0.6f, 0.4f, 0.05f}, a, 0);
                    }
                    gfx.glow(e.x, e.y, e.z, 1f, 0.3f, 0.05f, a, 0.4f);
                    break;
                case TANK: {
                    float yaw = (float) Math.toDegrees(Math.atan2(-e.x, -e.z));
                    gfx.drawMesh(view, projection, gfx.cube, e.x, e.y, e.z, 0.55f, 0.38f, 0.55f, yaw, 0,
                            new float[]{0.42f, 0.45f, 0.5f}, null, new float[]{0.02f, 0.02f, 0.03f}, a, 0);
                    gfx.drawMesh(view, projection, gfx.ring, e.x, e.y, e.z, 0.8f, 0.8f, 0.8f, now * 60, 0,
                            new float[]{1f, 0.55f, 0.1f}, null, new float[]{0.6f, 0.3f, 0.02f}, a, 0);
                    float d = len(e.x, e.y, e.z);
                    gfx.glow(e.x - e.x / d * 0.6f, e.y + 0.1f, e.z - e.z / d * 0.6f, 1f, 0.5f, 0.05f, a, 0.18f);
                    break;
                }
                case SWARM:
                    gfx.drawMesh(view, projection, gfx.smallSphere, e.x, e.y, e.z, 0.16f, 0.12f, 0.16f, now * 300, 0,
                            new float[]{0.9f, 0.85f, 0.3f}, null, new float[]{0.5f, 0.45f, 0.05f}, a, 0);
                    gfx.glow(e.x, e.y, e.z, 1f, 0.9f, 0.3f, a, 0.22f);
                    break;
                case METEOR:
                    gfx.drawMesh(view, projection, gfx.smallSphere, e.x, e.y, e.z, e.radius, e.radius * 0.8f,
                            e.radius * 0.9f, e.bob + now * 60, e.bob, new float[]{0.45f, 0.32f, 0.22f}, null,
                            new float[]{0.25f, 0.06f, 0f}, 1f, 0);
                    gfx.glow(e.x, e.y, e.z, 1f, 0.4f, 0.1f, 0.6f, e.radius * 1.2f);
                    break;
                case ICE:
                    gfx.drawMesh(view, projection, gfx.smallSphere, e.x, e.y, e.z, e.radius, e.radius * 0.7f,
                            e.radius * 0.85f, e.bob + now * 8, e.bob, new float[]{0.75f, 0.85f, 0.95f}, null,
                            new float[]{0.08f, 0.12f, 0.18f}, 1f, 0);
                    break;
                case SATELLITE:
                    gfx.drawMesh(view, projection, gfx.smallSphere, e.x, e.y, e.z, 0.35f, 0.35f, 0.35f, now * 90, 20,
                            new float[]{0.6f, 0.7f, 0.8f}, null, new float[]{0.1f, 0.4f, 0.6f}, 1f, 0);
                    gfx.glow(e.x, e.y, e.z, 0.3f, 0.8f, 1f, 0.6f, 0.4f);
                    break;
                default:
                    drawBoss(view, projection, e, pl, now, a);
                    break;
            }
        }
        for (Orb o : orbs) {
            float a = fog(o.x, o.y, o.z);
            gfx.glow(o.x, o.y, o.z, 1f, 0.35f, 0.1f, a, 0.32f);
            gfx.glow(o.x, o.y, o.z, 1f, 0.9f, 0.6f, a, 0.12f);
        }
        drawShieldAndCharge(view, projection);
        for (Rocket r : rockets) {
            gfx.drawMesh(view, projection, gfx.smallSphere, r.x, r.y, r.z, 0.09f, 0.09f, 0.09f, 0, 0,
                    new float[]{0.8f, 0.8f, 0.8f}, null, new float[]{0.6f, 0.2f, 0.1f}, 1f, 0);
            gfx.glow(r.x, r.y, r.z, 1f, 0.6f, 0.2f, 1f, 0.3f);
        }
        for (Pickup p : pickups) {
            drawPickup(view, projection, p);
        }
        for (Particle p : particles) {
            gfx.glow(p.x, p.y, p.z, p.r, p.g, p.b, p.life / p.max, p.size);
        }
        for (Beam b : beams) {
            gfx.glow(b.ex, b.ey, b.ez, b.color[0], b.color[1], b.color[2], 1f, 0.22f);
        }
        gfx.drawBatch(view, projection);

        for (Beam b : beams) {
            shapes.drawLine(view, projection, new float[]{b.ox, b.oy, b.oz}, new float[]{b.ex, b.ey, b.ez},
                    new float[]{b.color[0], b.color[1], b.color[2], 0.9f});
        }
        float[] end = {aimO[0] + aimD[0] * 12, aimO[1] + aimD[1] * 12, aimO[2] + aimD[2] * 12};
        if (usingController) {
            shapes.drawLine(view, projection, aimO, end, AIM);
        }
        shapes.drawPoint(view, projection, end, 10f, DOT);

        drawPanels(eye, view, projection);
        gfx.drawEdge(edge, flashColor, blindColor);
    }

    private void ensureDestTexture() {
        if (context == null || destTexIndex == destination) {
            return;
        }
        Gfx.deleteTexture(destTex);
        Destinations.Dest d = Destinations.ALL[destination];
        destTex = d.texture != null ? Gfx.loadTexture(context, "planetes/" + d.texture + ".jpg") : 0;
        Gfx.deleteTexture(cloudTex);
        cloudTex = "terre".equals(d.texture) ? Gfx.loadTexture(context, "planetes/terre_nuages.jpg") : 0;
        Gfx.deleteTexture(gcSky);
        gcSky = d.kind == Destinations.BLACK_HOLE ? Gfx.loadTexture(context, "ciel/centre_galactique.jpg") : 0;
        if ((d.rings || d.kind == Destinations.BLACK_HOLE) && ringTex == 0) {
            ringTex = Gfx.loadTexture(context, "planetes/saturne_anneaux.png");
        }
        destTexIndex = destination;
    }

    /** Visite : ciel, destination devant soi (qui grossit à l'arrivée), traînées pendant le voyage. */
    private void drawVisit(int eye, float[] view, float[] proj) {
        GLES20.glClearColor(0.003f, 0.004f, 0.012f, 1f);
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT | GLES20.GL_DEPTH_BUFFER_BIT);
        System.arraycopy(view, 0, rotView, 0, 16);
        rotView[12] = rotView[13] = rotView[14] = 0;
        ensureDestTexture();
        Destinations.Dest d = Destinations.ALL[destination];
        android.opengl.Matrix.multiplyMM(skyView, 0, rotView, 0, grab, 0);
        if (d.kind == Destinations.BLACK_HOLE && gcSky != 0
                && (state != TRAVEL || travelTime / travelTotal < 0.3f)) {
            // Au centre de la galaxie, le ciel n'a plus rien à voir avec le nôtre
            GLES20.glDisable(GLES20.GL_DEPTH_TEST);
            gfx.drawSkyTexture(skyView, proj, gcSky, 0.75f);
        } else {
            drawCelestial(skyView, proj);
        }
        float now = SystemClock.uptimeMillis() / 1000f;
        float grow = 1f;
        if (state == TRAVEL) {
            float p = 1 - travelTime / travelTotal;
            grow = p < 0.7f ? 0.01f : 0.01f + 0.99f * (float) Math.pow((p - 0.7f) / 0.3f, 2);
            // Traînées d'étoiles (hyperespace)
            streakBuf.position(0);
            float speed = p < 0.2f ? p / 0.2f : p > 0.75f ? Math.max(0.05f, (1 - p) / 0.25f) : 1f;
            for (int i = 0; i < 160; i++) {
                float x = streaks[i * 4], y = streaks[i * 4 + 1], z = streaks[i * 4 + 2];
                float len = 0.5f + streaks[i * 4 + 3] * speed * 9f;
                streakBuf.put(x).put(y).put(z).put(x).put(y).put(z - len);
            }
            gfx.drawLines(rotView, proj, streakBuf, 0, 320, 0.6f, 0.75f, 1f, 0.35f + 0.5f * speed);
        }
        GLES20.glEnable(GLES20.GL_DEPTH_TEST);
        GLES20.glClear(GLES20.GL_DEPTH_BUFFER_BIT);
        float r = d.radius * grow, z = -14f;
        float spin = now * 6;
        gfx.clearBatch();
        gfx.setPreRotation(grab);
        if (d.kind == Destinations.PLANET) {
            gfx.useTexture(destTex, 1);
            gfx.drawMesh(rotView, proj, gfx.planet, 0, 0, z, r, r, r, spin, 12, d.color, null,
                    new float[]{0, 0, 0}, 1f, 0);
            if (cloudTex != 0) {
                // Terre : couche de nuages (un peu plus rapide que le sol) et halo bleu de l'atmosphère
                gfx.useTexture(cloudTex, 5);
                gfx.drawMesh(rotView, proj, gfx.planet, 0, 0, z, r * 1.012f, r * 1.012f, r * 1.012f, spin * 1.15f, 12,
                        WHITE3, null, new float[]{0, 0, 0}, 0.95f, 0);
            }
            if (d.rings && ringTex != 0) {
                gfx.useTexture(ringTex, 2);
                gfx.drawMesh(rotView, proj, gfx.annulus, 0, 0, z, r, r, r, 20, 20,
                        WHITE3, null, new float[]{0.05f, 0.04f, 0.03f}, 1f, 0);
            }
        } else if (d.kind == Destinations.STAR) {
            gfx.useTexture(destTex, 4);
            gfx.drawMesh(rotView, proj, gfx.planet, 0, 0, z, r, r, r, spin * 0.5f, 0,
                    new float[]{d.color[0] * 1.25f, d.color[1] * 1.25f, d.color[2] * 1.25f}, null,
                    new float[]{d.color[0] * 0.15f, d.color[1] * 0.15f, d.color[2] * 0.15f}, 1f, 0);
            gfx.glow(0, 0, z, d.color[0], d.color[1], d.color[2], 0.7f, r * 1.5f);
            gfx.glow(0, 0, z, d.color[0], d.color[1], d.color[2], 0.35f, r * 2.8f);
        } else if (blackHoleEnhanced) {
            // Trou noir calculé (une fois par image, pour les deux yeux) : ombre ≈ 2,6 rayons de Schwarzschild
            if (eye == 0) {
                blackHole.render(r * 0.2f, -z, 8, now, gcSky != 0 ? gcSky : gfx.milkyWay, grab);
            }
            blackHole.draw(rotView, proj, 0, 0, z);
        } else {
            // Trou noir : sphère noire (elle cache l'arrière du disque), anneau de lumière et disque
            // d'accrétion strié et transparent, assez proche de l'horizon pour passer devant la sphère
            gfx.drawMesh(rotView, proj, gfx.planet, 0, 0, z, r, r, r, 0, 0, new float[]{0, 0, 0}, null,
                    new float[]{0, 0, 0}, 1f, 0);
            // Disque d'abord en profondeur seule : sa moitié avant masque l'anneau de lumière et le bas
            // de la sphère ; puis l'anneau, puis le disque en couleur (même profondeur : LEQUAL)
            float dr = r * 1.05f, tilt = 12;
            GLES20.glColorMask(false, false, false, false);
            gfx.drawMesh(rotView, proj, gfx.annulus, 0, 0, z, dr, dr, dr, 0, tilt, WHITE3, null, WHITE3, 1f, 0);
            GLES20.glColorMask(true, true, true, true);
            gfx.drawMesh(rotView, proj, gfx.thinRing, 0, 0, z, r * 1.08f, r * 1.08f, r * 1.08f, 0, 90,
                    new float[]{1f, 0.8f, 0.5f}, null, new float[]{0.9f, 0.6f, 0.3f}, 0.6f, 0);
            if (ringTex != 0) {
                GLES20.glDepthFunc(GLES20.GL_LEQUAL);
                gfx.useTexture(ringTex, 2);
                gfx.drawMesh(rotView, proj, gfx.annulus, 0, 0, z, dr, dr, dr, 0, tilt,
                        new float[]{1.6f, 0.75f, 0.25f}, null, new float[]{0.35f, 0.12f, 0.02f}, 1f, 0);
                GLES20.glDepthFunc(GLES20.GL_LESS);
            }
            gfx.glow(0, 0, z, 1f, 0.6f, 0.3f, 0.35f, r * 3.2f);
        }
        gfx.setPreRotation(null);
        if (cloudTex != 0 && d.kind == Destinations.PLANET) {
            // Halo bleu de l'atmosphère : anneau dégradé face au joueur, caché par la planète au centre
            float hs = r * 0.97f / 1.24f;
            gfx.useTexture(cloudTex, 6);   // (texture inutilisée par ce mode)
            gfx.drawMesh(rotView, proj, gfx.annulus, 0, 0, z, hs, hs, hs, 0, 90,
                    new float[]{0.45f, 0.7f, 1f}, null, new float[]{0, 0, 0}, 0.8f, 0);
        }
        gfx.drawBatch(rotView, proj);

        float[] end = {aimO[0] + aimD[0] * 12, aimO[1] + aimD[1] * 12, aimO[2] + aimD[2] * 12};
        if (usingController) {
            shapes.drawLine(view, proj, aimO, end, AIM);
        }
        shapes.drawPoint(view, proj, end, 10f, DOT);
        drawPanels(eye, view, proj);
    }

    private static final float[] WHITE3 = {1, 1, 1};

    /** Fond céleste : Voie lactée, vraies étoiles, lignes des constellations selon l'option. */
    private void drawCelestial(float[] proj) {
        drawCelestial(rotView, proj);
    }

    private void drawCelestial(float[] rotView, float[] proj) {
        GLES20.glDisable(GLES20.GL_DEPTH_TEST);
        gfx.drawMilkyWay(rotView, proj, 1.5f);
        gfx.drawStars(rotView, proj);
        if (constellationMode == 1) {
            gfx.drawConstellations(rotView, proj, constellationLight, -1);
        } else if (constellationMode == 2 && visibleConstellation >= 0) {
            gfx.drawConstellations(rotView, proj, constellationLight, visibleConstellation);
        }
    }

    /** Planète du niveau (et ses anneaux), soleil (énorme sur Mercure). */
    private void drawSky(float[] proj) {
        Planets.Planet p = Planets.ALL[level];
        ensurePlanetTexture();
        float px = 18, py = 14, pz = -60, r = 16;
        float fade = level == 1 ? 0.35f : 1f;
        // Profondeur active pour la planète : sinon ses faces arrière passent devant (facettes)
        GLES20.glEnable(GLES20.GL_DEPTH_TEST);
        GLES20.glClear(GLES20.GL_DEPTH_BUFFER_BIT);
        gfx.useTexture(planetTex, 1);
        gfx.drawMesh(rotView, proj, gfx.planet, px, py, pz, r, r, r, planetSpin, 12,
                planetTex != 0 ? WHITE3 : p.color, p.color2,
                new float[]{0, 0, 0}, fade, p.bands);
        if (p.rings) {
            if (ringTex != 0) {
                gfx.useTexture(ringTex, 2);
                gfx.drawMesh(rotView, proj, gfx.annulus, px, py, pz, r, r, r, 20, 18,
                        new float[]{1, 1, 1}, null, new float[]{0.05f, 0.04f, 0.03f}, 1f, 0);
            } else {
                gfx.drawMesh(rotView, proj, gfx.thinRing, px, py, pz, r * 1.9f, r * 1.9f, r * 1.9f, 20, 18,
                        new float[]{0.85f, 0.75f, 0.55f}, null, new float[]{0.15f, 0.12f, 0.08f}, 0.7f, 0);
            }
        }
        GLES20.glDisable(GLES20.GL_DEPTH_TEST);
        gfx.clearBatch();
        float sunSize = level == 0 ? 22f : 9f / (1 + level * 0.25f);
        float sx = SUN[0] * 85, sy = SUN[1] * 85, sz = SUN[2] * 85;
        float flare = level == 0 && flareWarned ? 1.5f + (float) Math.sin(SystemClock.uptimeMillis() / 80.0) * 0.5f : 1f;
        gfx.glow(sx, sy, sz, 1f, 0.8f, 0.45f, 1f, sunSize * flare);
        gfx.glow(sx, sy, sz, 1f, 1f, 0.9f, 1f, sunSize * 0.35f);
        gfx.drawBatch(rotView, proj);
    }

    private void drawStation(float[] view, float[] proj, float now) {
        float x = stationX, y = stationY, z = stationZ;
        float dmg = 1 - stationHp / 100f;
        float[] metal = {0.7f - dmg * 0.3f, 0.72f - dmg * 0.4f, 0.78f - dmg * 0.45f};
        gfx.drawMesh(view, proj, gfx.cube, x, y, z, 0.5f, 0.35f, 0.5f, now * 8, 0, metal, null,
                new float[]{0.02f, 0.03f, 0.05f}, 1f, 0);
        gfx.drawMesh(view, proj, gfx.ring, x, y, z, 1.4f, 1.4f, 1.4f, now * 8, 0, metal, null,
                new float[]{0.03f, 0.05f, 0.1f}, 1f, 0);
        // Panneaux solaires
        for (int i = -1; i <= 1; i += 2) {
            double a = Math.toRadians(now * 8);
            float ox = (float) Math.cos(a) * 1.9f * i, oz = (float) -Math.sin(a) * 1.9f * i;
            gfx.drawMesh(view, proj, gfx.cube, x + ox, y, z + oz, 0.55f, 0.03f, 0.35f, now * 8, 0,
                    new float[]{0.15f, 0.25f, 0.6f}, null, new float[]{0.05f, 0.1f, 0.3f}, 1f, 0);
        }
        float blink = (now % 1f) < 0.5f ? 1f : 0.2f;
        gfx.glow(x, y + 0.5f, z, 0.3f, 1f, 0.4f, blink, 0.12f);
    }

    private void drawPickup(float[] view, float[] proj, Pickup p) {
        float pulse = 0.7f + 0.3f * (float) Math.sin(p.t * 6);
        if (p.crate) {
            float[] c = WEAPON_COLOR[p.type];
            gfx.drawMesh(view, proj, gfx.cube, p.x, p.y, p.z, 0.32f, 0.32f, 0.32f, p.t * 70, 20,
                    new float[]{0.35f, 0.3f, 0.22f}, null, new float[]{0.03f, 0.02f, 0.01f}, 1f, 0);
            gfx.drawMesh(view, proj, gfx.thinRing, p.x, p.y, p.z, 0.5f, 0.5f, 0.5f, p.t * 70, 90,
                    c, null, new float[]{c[0] * 0.7f, c[1] * 0.7f, c[2] * 0.7f}, 1f, 0);
            gfx.glow(p.x, p.y, p.z, c[0], c[1], c[2], pulse, 0.7f);
        } else {
            float[] col = p.type == BONUS_RAPID ? new float[]{1f, 0.9f, 0.2f}
                    : p.type == BONUS_REPAIR ? new float[]{0.3f, 1f, 0.4f} : new float[]{1f, 0.3f, 1f};
            gfx.drawMesh(view, proj, gfx.smallSphere, p.x, p.y, p.z, 0.22f, 0.22f, 0.22f, p.t * 120, 0,
                    col, null, new float[]{col[0] * 0.6f, col[1] * 0.6f, col[2] * 0.6f}, 1f, 0);
            gfx.glow(p.x, p.y, p.z, col[0], col[1], col[2], pulse, 0.55f);
        }
    }

    private void drawDrone(float[] view, float[] proj, Enemy e, float now, float a) {
        float spin = now * 140 + e.bob * 50;
        float hurt = e.hp < e.maxHp ? 0.25f : 0f;
        gfx.drawMesh(view, proj, gfx.sphere, e.x, e.y, e.z, 0.32f, 0.26f, 0.32f, spin, 0,
                new float[]{0.55f + hurt, 0.58f, 0.65f}, null, new float[]{0.02f, 0.02f, 0.04f}, a, 0);
        gfx.drawMesh(view, proj, gfx.ring, e.x, e.y, e.z, 0.5f, 0.5f, 0.5f, -spin, 8,
                new float[]{0.9f, 0.2f, 0.15f}, null, new float[]{0.7f, 0.1f, 0.05f}, a, 0);
        float d = len(e.x, e.y, e.z);
        gfx.glow(e.x - e.x / d * 0.3f, e.y - e.y / d * 0.3f, e.z - e.z / d * 0.3f, 1f, 0.15f, 0.05f, a, 0.14f);
    }

    private void drawBoss(float[] view, float[] proj, Enemy b, Planets.Planet p, float now, float alpha) {
        float s = b.radius;
        float a = Math.min(alpha, b.alpha);
        float[] body = {p.color[0] * 0.5f + 0.25f, p.color[1] * 0.4f + 0.1f, p.color[2] * 0.5f + 0.3f};
        float[] emit = {0.25f, 0.05f, 0.3f};
        float spin = now * 30;
        gfx.drawMesh(view, proj, gfx.sphere, b.x, b.y, b.z, s, s * 0.85f, s, spin, 0, body, p.color2, emit, a, 10f);
        for (int i = 0; i < 6; i++) {
            double ang = i * Math.PI / 3 + now * 0.5;
            float hx = b.x + (float) Math.cos(ang) * s * 0.95f, hz = b.z + (float) Math.sin(ang) * s * 0.95f;
            gfx.drawMesh(view, proj, gfx.smallSphere, hx, b.y + s * 0.35f, hz, s * 0.22f, s * 0.22f, s * 0.22f, 0, 0,
                    new float[]{0.3f, 0.9f, 0.4f}, null, new float[]{0.1f, 0.5f, 0.15f}, a, 0);
        }
        gfx.drawMesh(view, proj, gfx.ring, b.x, b.y, b.z, s * 1.45f, s * 1.45f, s * 1.45f, -spin * 2, 14,
                new float[]{0.8f, 0.2f, 0.9f}, null, new float[]{0.5f, 0.1f, 0.6f}, a, 0);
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
