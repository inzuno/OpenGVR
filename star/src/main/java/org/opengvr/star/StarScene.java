package org.opengvr.star;

import org.opengvr.core.Heading;
import org.opengvr.core.Turn;
import android.content.Context;
import android.opengl.GLES20;
import android.opengl.Matrix;
import android.os.SystemClock;

import org.opengvr.core.AimSource;
import org.opengvr.core.ControllerState;
import org.opengvr.core.GearVrController;
import org.opengvr.core.PassthroughLayer;
import org.opengvr.core.VrScene;
import org.opengvr.core.VrSettings;
import org.opengvr.core.gl.Shapes;
import org.opengvr.core.ui.UiPanel;

import java.util.List;
import java.util.Random;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Scène de StarGVR : accueil (réalité augmentée en fond), observation du ciel en temps réel
 * (VR totale, ou caméra avec ou sans superposition) et voyage vers les astres (repris de
 * BlasterGVR : planètes, étoiles, trou noir calculé).
 */
public class StarScene implements VrScene {
    public static final int HOME = 0, OBSERVE = 1, VISIT_MENU = 2, TRAVEL = 3, VISIT = 4;
    /** Observation : VR totale, caméra + superposition, caméra seule. */
    public static final int VIEW_VR = 0, VIEW_AR_OVERLAY = 1, VIEW_AR = 2;
    public static final String[] VIEW_NAMES = {"VR totale", "AR + superposition", "AR seule"};

    public interface Listener {
        void onStateChanged(int state);

        void onArrival(Destinations.Dest d);
    }

    private final GearVrController controller;
    private final Listener listener;
    private Context context;
    private final Random rnd = new Random();
    private final Gfx gfx = new Gfx();
    private final BlackHole blackHole = new BlackHole();
    private final Shapes shapes = new Shapes();
    private final AimSource aimSource = new AimSource();
    private SkyInfo sky;
    private final Ephemeris eph = new Ephemeris();

    // Réglages (lus par l'activité)
    public volatile boolean blackHoleEnhanced = true;
    /** Lignes des constellations : 0 non, 1 toutes, 2 seulement la visée. */
    public volatile int constellationMode = 1;
    /** Étoiles visibles : magnitude limite choisie, ou 0 = automatique (hauteur du Soleil et clarté de la Lune). */
    public volatile float starLimit = 6;
    /** Grosseur des étoiles (écran de téléphone : plus de pixels, donc points plus gros). */
    public volatile float starScale = 1;
    /** Choix proposés dans les réglages : valeur enregistrée (magnitude × 10, 0 = automatique) et nom. */
    public static final int[] LIMITS = {0, 20, 30, 40, 50, 60, 65, 70, 80};
    public static final String[] LIMIT_NAMES = {"Automatique (heure et Lune)", "2 · grande ville", "3 · ville", "4 · banlieue",
            "5 · village", "6 · campagne", "6,5 · ciel très noir", "7 · montagne", "8 · aux jumelles"};

    /** Rang du choix enregistré. */
    public static int limitIndex(int pref) {
        for (int i = 0; i < LIMITS.length; i++) {
            if (LIMITS[i] == pref) {
                return i;
            }
        }
        return 5;
    }

    /** Magnitude limite en ce moment. */
    public float currentLimit() {
        return starLimit > 0 ? starLimit : autoLimit;
    }

    private volatile float autoLimit = 6;
    private static final DeepSky.Obj[] NO_DEEP_SKY = {};

    /**
     * Magnitude visible à l'œil nu selon la hauteur du Soleil (du plein jour à la nuit noire, 18° sous
     * l'horizon), diminuée par la Lune quand elle est haute et bien éclairée. Valeurs usuelles arrondies.
     */
    private void updateAutoLimit() {
        double sun = Math.toDegrees(Math.asin(Math.max(-1, Math.min(1, sunAlt))));
        double[][] t = {{-18, 6.2}, {-15, 5.5}, {-12, 4.5}, {-9, 3.0}, {-6, 1.2}, {-3, -1}, {0, -3}};
        double m = sun <= -18 ? 6.2 : -3;
        for (int i = 0; i + 1 < t.length; i++) {
            if (sun > t[i][0] && sun <= t[i + 1][0]) {
                m = t[i][1] + (t[i + 1][1] - t[i][1]) * (sun - t[i][0]) / (t[i + 1][0] - t[i][0]);
            }
        }
        float[] s = eph.dir[Ephemeris.SUN], l = eph.dir[Ephemeris.MOON];
        double lit = (1 - (s[0] * l[0] + s[1] * l[1] + s[2] * l[2])) / 2, up = mul(skyToLocal, l)[1];
        autoLimit = (float) (m - 1.8 * lit * lit * Math.max(0, Math.min(1, up * 2.5)));
    }
    /** Constellation visée signalée pendant un voyage (coupé dans StarAR : loin de la Terre, viser n'a pas de sens). */
    public volatile boolean visitPointing = true;
    public volatile float constellationLight = 0.6f;
    public volatile int viewMode = VIEW_VR;
    public volatile boolean showGround = true;
    /** Ligne de l'écliptique (chemin apparent du Soleil, de la Lune et des planètes). */
    public volatile boolean showEcliptic = true;
    /** Radiants des pluies d'étoiles filantes : 0 masqués, 1 pluies actives seulement, 2 toutes. */
    public volatile int showerMode = 1;
    public volatile int aimedShower = -1;
    private final java.nio.FloatBuffer showerBuf = org.opengvr.core.gl.GlUtil.floats(new float[Showers.ALL.length * 8 * 6]);
    /** Lieu de l'observateur (degrés). */
    public volatile double latitude = 48.85, longitude = 2.35;
    /** Déclinaison magnétique (degrés, est positif). */
    public volatile float declination;
    /** Sur l'écran du téléphone (StarAR) : image de la caméra centrée, sans l'écart entre les yeux du casque. */
    public boolean phone;
    /** Cap réel du regard mesuré par la boussole (degrés, NaN si inconnu) et heure de la mesure. */
    public volatile float compassAzimuth = Float.NaN;
    public volatile long compassTimeMs;
    /** Réglage fin du cap (degrés), ajouté à la boussole. */
    public volatile float manualYaw;
    /** Boussole utilisée (sinon le cap reste figé : réglage manuel seul). */
    public volatile boolean compassOn = true;

    // Visée (lue par l'activité)
    public volatile int aimedBody = -1;
    public volatile SkyInfo.Star aimedStar;
    public volatile int aimedConstellation = -1;
    public volatile int aimedDso = -1;

    // Astre recherché (voix, visite guidée) : guidage par chevron puis cercle
    private volatile float[] targetSky;
    private volatile int targetBody = -1;
    public volatile String targetName;
    /** Écart angulaire entre le regard et l'astre recherché (degrés) ; vrai si l'astre est dans le cercle. */
    public volatile float targetOff;
    public volatile boolean targetCentered;
    /** Téléphone : partie de l'écran non couverte (gauche, droite, bas, haut, de -1 à 1) ; null dans le casque. */
    public volatile float[] guideArea;
    /** Téléphone : même chose sans les boutons ni les textes, pour y placer la flèche. */
    public volatile float[] arrowArea;
    private static final float[] VR_AREA = {-0.62f, 0.62f, -0.62f, 0.62f};
    /** Téléphone (StarAR) : direction visée imposée (doigt sur l'écran), ou null pour le centre du regard. */
    public volatile float[] aimOverride;
    private final GuidePanel ringPanel = new GuidePanel(true), arrowPanel = new GuidePanel(false);
    private final float[] guideM = new float[16], guideV = new float[16];
    public volatile String aimLabel = "";
    /** Hauteur / azimut (degrés) du point visé. */
    public volatile float aimAlt, aimAz;

    private final List<UiPanel> headPanels = new CopyOnWriteArrayList<>();
    private final List<UiPanel> worldPanels = new CopyOnWriteArrayList<>();
    private final CopyOnWriteArrayList<UiPanel> pendingInit = new CopyOnWriteArrayList<>();
    private volatile UiPanel pointerPanel;
    private volatile int pointerButton = UiPanel.NONE;
    private final ConcurrentLinkedQueue<Runnable> inbox = new ConcurrentLinkedQueue<>();
    /** Points cardinaux (panneaux tournés autour du joueur). */
    private final UiPanel[] cardinals = new UiPanel[8];
    private static final float[] CARDINAL_AZ = {0, 45, 90, 135, 180, 225, 270, 315};

    private volatile int state = HOME;
    private long lastNs;
    private boolean usingController;
    private volatile boolean triggerHeld;
    private final float[] aimO = new float[3], aimD = new float[3];
    private final float[] head = new float[9];
    private final float[] rotView = new float[16], eyeView = new float[16], panelView = new float[16];
    private static final float IPD = 0.063f;
    private static final float[] AIM = {0.4f, 0.8f, 1f, 0.35f};
    private static final float[] DOT = {1f, 1f, 1f, 0.9f};
    private static final float[] WHITE3 = {1, 1, 1};

    // Voyage (repris de BlasterGVR)
    public volatile int destination;
    private float travelTime, travelTotal;
    private final float[] streaks = new float[160 * 4];
    private final java.nio.FloatBuffer streakBuf = org.opengvr.core.gl.GlUtil.floats(new float[160 * 6]);
    private int destTex, destTexIndex = -1, cloudTex, ringTex, gcSky;
    private int visibleConstellation = -1;
    private final float[] grab = new float[16], grabT = new float[16], skyView = new float[16], tmpRot = new float[16];
    private final float[] grabPrev = new float[3];
    private boolean grabbing;
    private volatile float grabAmount;

    // Observation
    private final float[] skyToLocal = new float[16], compass = new float[16], skyToWorld = new float[16];
    private final float[][] bodyWorld = new float[Ephemeris.COUNT][3];
    private final int[] bodyTex = new int[Ephemeris.COUNT];
    private long lastEphMs;
    /** Rotation du ciel par rapport au suivi de tête, réglage fin non compris. */
    private float headingOffset;
    /** Cap : gyroscope, boussole et calibrations réunis. */
    public final Heading heading = new Heading();
    /** Cap du suivi de tête à la dernière image (NaN : inconnu), et degrés parcourus, tours compris. */
    private volatile double lastSeen = Double.NaN, turned;
    /** Vue tenue au doigt (StarAR) : la direction affichée n'est pas celle du téléphone. */
    public volatile boolean held;
    private final long[] pastTime = new long[60];
    private final double[] pastSeen = new double[60], pastTurned = new double[60];
    private int pastCount;
    private final Turn turn = new Turn();
    private float sunAlt;
    private static final java.nio.FloatBuffer horizon = makeHorizon();
    private static final java.nio.FloatBuffer ecliptic = makeEcliptic();

    /** Écliptique dans le repère ciel (J2000) : cercle incliné de 23,44° sur l'équateur. */
    private static java.nio.FloatBuffer makeEcliptic() {
        double eps = Math.toRadians(23.4393);
        float[] v = new float[180 * 6];
        for (int i = 0; i < 180; i++) {
            for (int k = 0; k < 2; k++) {
                double l = 2 * Math.PI * (i + k) / 180;
                double x = Math.cos(l), ye = Math.sin(l) * Math.cos(eps), ze = Math.sin(l) * Math.sin(eps);
                // Équatorial (X, Y, Z = pôle) → repère ciel du jeu (X, Z, -Y), sur une sphère de 88 m
                v[i * 6 + k * 3] = (float) (x * 88);
                v[i * 6 + k * 3 + 1] = (float) (ze * 88);
                v[i * 6 + k * 3 + 2] = (float) (-ye * 88);
            }
        }
        return org.opengvr.core.gl.GlUtil.floats(v);
    }

    /** Voyage : direction du Soleil dans le ciel de la destination (à droite, un peu en hauteur). */
    private static final float[] SUN_SKY = norm3(0.78f, 0.22f, 0.12f);
    /** Voyage, depuis une lune : direction de sa planète (à gauche, en hauteur). */
    private static final float[] PARENT_SKY = norm3(-0.62f, 0.38f, -0.35f);

    private static float[] norm3(float x, float y, float z) {
        float l = (float) Math.sqrt(x * x + y * y + z * z);
        return new float[]{x / l, y / l, z / l};
    }

    /** Distance au Soleil (UA) de chaque astre du système solaire, par nom de texture. */
    private static double sunDistanceAu(String tex) {
        switch (tex == null ? "" : tex) {
            case "mercure": return 0.387;
            case "venus": return 0.723;
            case "terre": case "lune": return 1.0;
            case "mars": return 1.524;
            case "jupiter": case "io": case "europe": case "ganymede": case "callisto": return 5.20;
            case "saturne": case "titan": case "encelade": return 9.58;
            case "uranus": return 19.2;
            case "neptune": case "triton": return 30.1;
            case "pluton": case "charon": return 39.5;
            default: return -1;
        }
    }

    /** Planète mère d'une lune : {texture, rayon (km), distance (km), anneaux (1/0)}, ou null. */
    private static Object[] parentOf(String tex) {
        switch (tex == null ? "" : tex) {
            case "lune": return new Object[]{"terre", 6371.0, 384400.0, 0};
            case "io": return new Object[]{"jupiter", 69911.0, 421700.0, 0};
            case "europe": return new Object[]{"jupiter", 69911.0, 671000.0, 0};
            case "ganymede": return new Object[]{"jupiter", 69911.0, 1070400.0, 0};
            case "callisto": return new Object[]{"jupiter", 69911.0, 1882700.0, 0};
            case "titan": return new Object[]{"saturne", 58232.0, 1221900.0, 1};
            case "encelade": return new Object[]{"saturne", 58232.0, 238000.0, 1};
            case "triton": return new Object[]{"neptune", 24622.0, 354800.0, 0};
            case "charon": return new Object[]{"pluton", 1188.0, 19600.0, 0};
            default: return null;
        }
    }

    private int parentTex, obsRingTex;
    private String parentTexName;
    private final java.util.Map<String, Integer> moonTex = new java.util.HashMap<>();

    private int moonTexture(String tex) {
        Integer t = moonTex.get(tex);
        if (t == null) {
            t = context != null ? Gfx.loadTexture(context, "planetes/mini/" + tex + ".jpg") : 0;
            moonTex.put(tex, t);
        }
        return t;
    }

    /**
     * Voyage vers une planète : ses grandes lunes autour d'elle, à leur place réelle sur leur orbite
     * (distances resserrées pour qu'elles restent dans la scène, ordre et sens respectés).
     */
    private void drawVisitMoons(Destinations.Dest d, float r, float z, float[] proj) {
        int p = planetIndex(d.texture);
        if (p < 0 || state != VISIT) {
            return;
        }
        long nowMs = System.currentTimeMillis();
        gfx.setPreRotation(null);
        for (Bodies.Moon m : Bodies.MOONS) {
            if (m.planet != p) {
                continue;
            }
            float[] w = mul(grab, m.direction(nowMs));
            float off = r * (1.25f + 0.28f * (float) Math.sqrt(m.distanceInRadii()));
            float mr = Math.max(0.12f, r * 0.07f);
            gfx.ambient = 0.04f;
            gfx.useTexture(moonTexture(m.texture), 1);
            gfx.drawMesh(rotView, proj, gfx.planet, w[0] * off, w[1] * off, z + w[2] * off, mr, mr, mr, 0, 0, WHITE3, null,
                    new float[]{0, 0, 0}, 1f, 0);
            gfx.ambient = 0.22f;
        }
    }
    /** Voyage : direction réelle du Soleil et (depuis une lune) de sa planète, dans le repère ciel. */
    private final float[] visitSunSky = SUN_SKY.clone();
    private float[] visitParentSky = PARENT_SKY.clone();
    private final float[] bodyRot = new float[16], worldRot = new float[16];

    /** Index (Ephemeris) de la planète d'une texture, -1 sinon. */
    private static int planetIndex(String tex) {
        for (int i = 0; i < Ephemeris.COUNT; i++) {
            if (Ephemeris.TEXTURES[i].equals(tex)) {
                return i;
            }
        }
        return -1;
    }

    /** Direction du Soleil vue d'un astre du système solaire (repère ciel), d'après les positions du moment. */
    private float[] sunFrom(String tex) {
        Bodies.Moon m = Bodies.moonByTexture(tex);
        int p = m != null ? m.planet : planetIndex(tex);
        if ("terre".equals(tex) || "lune".equals(tex) || p < 0) {
            p = -1;
        }
        double sx = eph.dir[Ephemeris.SUN][0] * eph.distance[Ephemeris.SUN];
        double sy = eph.dir[Ephemeris.SUN][1] * eph.distance[Ephemeris.SUN];
        double sz = eph.dir[Ephemeris.SUN][2] * eph.distance[Ephemeris.SUN];
        if (p > 0) {
            sx -= eph.dir[p][0] * eph.distance[p];
            sy -= eph.dir[p][1] * eph.distance[p];
            sz -= eph.dir[p][2] * eph.distance[p];
        }
        float l = (float) Math.sqrt(sx * sx + sy * sy + sz * sz);
        return new float[]{(float) (sx / l), (float) (sy / l), (float) (sz / l)};
    }

    /** Orientation réelle d'un astre dans le monde : rotation de la scène × orientation dans le ciel. */
    private float[] worldOrientation(float[] skyToW, String tex) {
        if (!Bodies.orientation(tex, System.currentTimeMillis(), bodyRot)) {
            return null;
        }
        Matrix.multiplyMM(worldRot, 0, skyToW, 0, bodyRot, 0);
        return worldRot;
    }

    /** Rotation (4x4) qui amène la direction a sur la direction b (vecteurs unitaires). */
    private static void rotationBetween(float[] a, float[] b, float[] m16) {
        float cx = a[1] * b[2] - a[2] * b[1], cy = a[2] * b[0] - a[0] * b[2], cz = a[0] * b[1] - a[1] * b[0];
        float s = (float) Math.sqrt(cx * cx + cy * cy + cz * cz), c = a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
        if (s < 1e-6f) {
            Matrix.setIdentityM(m16, 0);
            return;
        }
        Matrix.setRotateM(m16, 0, (float) Math.toDegrees(Math.atan2(s, c)), cx / s, cy / s, cz / s);
    }

    /**
     * Ciel de la destination, à l'échelle : le Soleil (taille apparente réelle vue de l'astre) et,
     * depuis une lune, sa planète, éclairée par ce même Soleil.
     */
    private void drawVisitSky(Destinations.Dest d, float[] sunW, float[] proj, float grow) {
        double au = sunDistanceAu(d.texture);
        if (au < 0 || grow < 0.5f) {
            return;
        }
        float dist = 85;
        double sunAng = Math.asin(696000.0 / (au * 1.496e8));
        float sr = (float) Math.max(0.12, dist * Math.tan(sunAng));
        float sx = sunW[0] * dist, sy = sunW[1] * dist, sz = sunW[2] * dist;
        gfx.setPreRotation(null);
        if (bodyTex[Ephemeris.SUN] != 0) {
            gfx.useTexture(bodyTex[Ephemeris.SUN], 4);
            gfx.drawMesh(rotView, proj, gfx.planet, sx, sy, sz, sr, sr, sr, 0, 0, new float[]{1.4f, 1.3f, 1.1f}, null,
                    new float[]{0.3f, 0.25f, 0.1f}, 1f, 0);
        }
        gfx.glow(sx, sy, sz, 1f, 0.85f, 0.55f, 1f, Math.max(sr * 3.5f, 1.6f));
        Object[] parent = parentOf(d.texture);
        if (parent != null && context != null) {
            String tex = (String) parent[0];
            if (!tex.equals(parentTexName)) {
                Gfx.deleteTexture(parentTex);
                parentTex = Gfx.loadTexture(context, "planetes/mini/" + tex + ".jpg");
                parentTexName = tex;
            }
            double ang = Math.asin(Math.min(0.95, (Double) parent[1] / (Double) parent[2]));
            float pd = 80, pr = (float) (pd * Math.tan(ang));
            float[] pw = mul(grab, visitParentSky);
            GLES20.glEnable(GLES20.GL_DEPTH_TEST);
            float[] po = worldOrientation(grab, tex);
            gfx.setPreRotation(po != null ? po : grab);
            gfx.useTexture(parentTex, 1);
            gfx.drawMesh(rotView, proj, gfx.planet, pw[0] * pd, pw[1] * pd, pw[2] * pd, pr, pr, pr, 0, 0, WHITE3, null,
                    new float[]{0, 0, 0}, 1f, 0);
            if ((Integer) parent[3] == 1 && ringTex != 0) {
                gfx.useTexture(ringTex, 2);
                gfx.drawMesh(rotView, proj, gfx.annulus, pw[0] * pd, pw[1] * pd, pw[2] * pd, pr, pr, pr, 0, 0,
                        WHITE3, null, new float[]{0.05f, 0.04f, 0.03f}, 1f, 0);
            }
            gfx.setPreRotation(null);
        }
        GLES20.glDisable(GLES20.GL_DEPTH_TEST);
        gfx.drawBatch(rotView, proj);
        gfx.clearBatch();
        GLES20.glEnable(GLES20.GL_DEPTH_TEST);
    }

    private static java.nio.FloatBuffer makeHorizon() {
        float[] v = new float[128 * 6];
        for (int i = 0; i < 128; i++) {
            double a0 = 2 * Math.PI * i / 128, a1 = 2 * Math.PI * (i + 1) / 128;
            v[i * 6] = (float) Math.cos(a0) * 60;
            v[i * 6 + 2] = (float) Math.sin(a0) * 60;
            v[i * 6 + 3] = (float) Math.cos(a1) * 60;
            v[i * 6 + 5] = (float) Math.sin(a1) * 60;
        }
        return org.opengvr.core.gl.GlUtil.floats(v);
    }

    // Réalité augmentée
    private PassthroughLayer passthrough;
    private VrSettings arSettings;

    public StarScene(GearVrController controller, Listener listener) {
        this.controller = controller;
        this.listener = listener;
        Matrix.setIdentityM(grab, 0);
        Matrix.setIdentityM(compass, 0);
        ringPanel.setPlacement(0.5f, 6f, 0);
        arrowPanel.setPlacement(0.22f, 2f, 0);
        pendingInit.add(ringPanel);
        pendingInit.add(arrowPanel);
    }

    /** Guide vers un astre : planète (index Ephemeris, suit son mouvement) ou direction fixe du ciel. */
    public void setTarget(String name, int body, float[] skyDir) {
        targetName = name;
        targetBody = body;
        targetSky = skyDir;
    }

    /** Téléphone : tourne l'astre visité (glissement du doigt), en degrés autour des axes vertical et horizontal. */
    public void rotateScene(float yawDeg, float pitchDeg) {
        if (state != VISIT) {
            return;
        }
        Matrix.setRotateM(tmpRot, 0, yawDeg, 0, 1, 0);
        Matrix.rotateM(tmpRot, 0, pitchDeg, 1, 0, 0);
        Matrix.multiplyMM(grabT, 0, tmpRot, 0, grab, 0);
        System.arraycopy(grabT, 0, grab, 0, 16);
    }

    /** Direction du zénith dans le repère ciel. */
    public float[] zenithSky() {
        return mulT(skyToWorld, 0, 1, 0);
    }

    public void clearTarget() {
        targetName = null;
        targetSky = null;
        targetBody = -1;
    }

    /** Hauteur et azimut (degrés) d'une direction du ciel, pour le lieu et l'heure actuels. */
    public float[] localOf(float[] sky) {
        float[] l = mul(skyToLocal, sky);
        return new float[]{(float) Math.toDegrees(Math.asin(Math.max(-1, Math.min(1, l[1])))),
                (float) ((Math.toDegrees(Math.atan2(l[0], -l[2])) + 360) % 360)};
    }

    /** Calcule positions et repère local tout de suite (avant l'observation, pour la visite guidée). */
    public void refreshSky() {
        long nowMs = System.currentTimeMillis();
        eph.compute(nowMs);
        Ephemeris.skyToLocal(latitude, Ephemeris.localSiderealDeg(nowMs, longitude), skyToLocal, nowMs);
        eph.topocentricMoon(mulT(skyToLocal, 0, 1, 0));
        lastEphMs = nowMs;
    }

    public int constellationAt(float[] sky) {
        return gfx.constellationAt(sky[0], sky[1], sky[2]);
    }

    public void setContext(Context c) {
        context = c.getApplicationContext();
        sky = new SkyInfo(context);
    }

    public void setPassthrough(PassthroughLayer p, VrSettings settings) {
        passthrough = p;
        arSettings = settings;
    }

    public void releaseCamera() {
        if (passthrough != null) {
            passthrough.setEnabled(false);
        }
    }

    public SkyInfo skyInfo() {
        return sky;
    }

    public Ephemeris ephemeris() {
        return eph;
    }

    public String constellationName(int i) {
        return i >= 0 && i < gfx.constNames.length ? gfx.constNames[i] : "";
    }

    public void addPanel(UiPanel p, boolean headLocked) {
        (headLocked ? headPanels : worldPanels).add(p);
        pendingInit.add(p);
    }

    /** Crée les étiquettes des points cardinaux (à appeler avant l'initialisation GL). */
    public void addCardinals(String[] names) {
        for (int i = 0; i < 8; i++) {
            boolean major = i % 2 == 0;
            CardinalPanel l = new CardinalPanel(names[i], major);
            // À 12 m, posés juste au-dessus de l'horizon (environ 5° de haut pour N, E, S, W)
            l.setPlacement(major ? 1.6f : 1.1f, 12f, major ? 0.75f : 0.55f);
            l.setVisible(false);
            cardinals[i] = l;
            addPanel(l, false);
        }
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

    public void post(Runnable r) {
        inbox.add(r);
    }

    private void setState(int s) {
        state = s;
        listener.onStateChanged(s);
    }

    public void toHome() {
        setState(HOME);
    }

    public void startObserve() {
        lastEphMs = 0;
        setState(OBSERVE);
    }

    public void startVisit() {
        setState(VISIT_MENU);
    }

    /** Destination de voyage correspondant à un astre de l'observation (même nom), ou -1. */
    public static int destinationOf(String name) {
        for (int i = 0; i < Destinations.ALL.length; i++) {
            if (Destinations.ALL[i].name.equals(name)) {
                return i;
            }
        }
        return -1;
    }

    // --- Rendu ---

    @Override
    public void onGlInit() {
        gfx.init();
        blackHole.init();
        shapes.init();
        if (passthrough != null) {
            passthrough.init(arSettings);
        }
        ringTex = gcSky = cloudTex = destTex = 0;
        parentTex = 0;
        parentTexName = null;
        moonTex.clear();
        obsRingTex = context != null ? Gfx.loadTexture(context, "planetes/saturne_anneaux.png") : 0;
        destTexIndex = -1;
        for (int i = 0; i < Ephemeris.COUNT; i++) {
            bodyTex[i] = context != null
                    ? Gfx.loadTexture(context, "planetes/mini/" + Ephemeris.TEXTURES[i] + ".jpg") : 0;
        }
        if (context != null) {
            gfx.loadSky(context);
        }
        for (UiPanel p : headPanels) {
            pendingInit.addIfAbsent(p);
        }
        for (UiPanel p : worldPanels) {
            pendingInit.addIfAbsent(p);
        }
        pendingInit.addIfAbsent(ringPanel);
        pendingInit.addIfAbsent(arrowPanel);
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
        ringPanel.glUpdate();
        arrowPanel.glUpdate();
        ControllerState cs = controller.getState();
        usingController = aimSource.useController(cs);
        if (usingController) {
            aimO[0] = 0.2f;
            aimO[1] = -0.45f;
            aimO[2] = -0.15f;
            cs.pointingDirection(aimD);
        } else {
            aimO[0] = aimO[1] = aimO[2] = 0;
            float[] ov = aimOverride;
            if (ov != null) {
                System.arraycopy(ov, 0, aimD, 0, 3);
            } else {
                aimD[0] = -head[2];
                aimD[1] = -head[5];
                aimD[2] = -head[8];
            }
        }
        updatePanels();
        updateGrab();
        if (state == TRAVEL || state == VISIT || state == VISIT_MENU) {
            updateVisit(dt);
        }
        if (state == OBSERVE) {
            updateObserve(dt);
        } else {
            aimedBody = -1;
            aimedStar = null;
            aimedConstellation = -1;
            if (state == VISIT && constellationMode == 2 && visitPointing) {
                float[] g = mulT(grab, -head[2], -head[5], -head[8]);
                visibleConstellation = gfx.constellationAt(g[0], g[1], g[2]);
            } else {
                visibleConstellation = -1;
            }
            aimLabel = state == VISIT && visibleConstellation >= 0 ? gfx.constNames[visibleConstellation] : "";
            for (UiPanel c : cardinals) {
                if (c != null) {
                    c.setVisible(false);
                }
            }
        }
        if (passthrough != null) {
            boolean want = state == HOME || state == VISIT_MENU
                    || (state == OBSERVE && viewMode != VIEW_VR);
            if (want != passthrough.isEnabled()) {
                passthrough.setEnabled(want);
            }
            passthrough.update();
        }
    }

    /** Transposée de la partie 3x3 (repère monde → repère de la matrice) appliquée à un vecteur. */
    private static float[] mulT(float[] m, float x, float y, float z) {
        return new float[]{m[0] * x + m[1] * y + m[2] * z, m[4] * x + m[5] * y + m[6] * z,
                m[8] * x + m[9] * y + m[10] * z};
    }

    private static float[] mul(float[] m, float[] v) {
        return new float[]{m[0] * v[0] + m[4] * v[1] + m[8] * v[2], m[1] * v[0] + m[5] * v[1] + m[9] * v[2],
                m[2] * v[0] + m[6] * v[1] + m[10] * v[2]};
    }

    // --- Cap ---

    /** Le suivi de tête est reparti de zéro (reprise de l'appli) : cap à retrouver avec la boussole. */
    public void resumeHeading() {
        post(() -> {
            heading.restart();
            lastSeen = Double.NaN;
        });
    }

    private void updateHeading(float dt) {
        long now = SystemClock.uptimeMillis();
        float fx = -head[2], fy = -head[5], fz = -head[8];
        double seen = Math.toDegrees(Math.atan2(fx, -fz)), before = lastSeen;
        if (held) {
            lastSeen = Double.NaN;
        } else {
            double speed = 1000;
            if (before == before) {
                double d = wrap((float) (seen - before));
                turned += d;
                heading.turn(d);
                speed = Math.abs(d) / Math.max(0.005f, dt);
            }
            lastSeen = seen;
            int k = pastCount++ % pastTime.length;
            pastTime[k] = now;
            pastSeen[k] = seen;
            pastTurned[k] = turned;
            // Boussole et image ne datent pas du même instant : inutilisable si l'on tourne vite
            if (compassOn && !Float.isNaN(compassAzimuth) && now - compassTimeMs < 500 && Math.abs(fy) < 0.8f && speed < 25) {
                double az = compassAzimuth + declination;
                heading.compass(now, wrap((float) (az - seen)), az, Heading.COMPASS);
            }
        }
        headingOffset = (float) heading.angle(now);
    }

    /** Intensité normale du champ magnétique ici (µT), ou 0 si inconnue. */
    public volatile float fieldStrength;

    /** Nord magnétique vu par le suivi brut (StarAR, voir SteadyTracker) ; remplace la boussole filtrée du téléphone. */
    public void north(double az, float strength) {
        double seen = lastSeen;
        if (!compassOn || held || seen != seen) {
            return;
        }
        long now = SystemClock.uptimeMillis();
        double offset = wrap((float) (declination - az));
        double off = fieldStrength > 0 ? Math.abs(strength / fieldStrength - 1) : 0;
        heading.compass(now, offset, seen + (heading.known() ? heading.angle(now) : offset),
                Heading.MAGNET * (off > 0.35 ? 6 : off > 0.15 ? 2 : 1));
    }

    // Étalonnage sur un tour (voir Turn) : on met le même point réel au centre avant et après. Thread GL.

    /** Image affichée juste avant l'appui : toucher l'écran ou le casque fait bouger la visée. */
    private int past(long pressed) {
        int best = 0;
        for (int i = 1; i < Math.min(pastCount, pastTime.length); i++) {
            if (Math.abs(pastTime[i] - pressed + 80) < Math.abs(pastTime[best] - pressed + 80)) {
                best = i;
            }
        }
        return best;
    }

    private double spinSeen, spinAngle;

    public void beginSpin(long pressed) {
        int i = past(pressed);
        long now = SystemClock.uptimeMillis();
        spinSeen = pastSeen[i];
        spinAngle = heading.angle(now);
        turn.begin(-pastSeen[i], pastTurned[i], now, heading.drift() / 60);
    }

    public double spinProgress() {
        return turn.progress(turned);
    }

    /** @return un résultat de Turn */
    public int validateSpin(long pressed) {
        int i = past(pressed), k;
        long now = SystemClock.uptimeMillis();
        k = turn.add(-pastSeen[i], pastTurned[i], now, heading.driftDoubt());
        if (k == Turn.DONE) {
            heading.setScale(turn.scale);
            if (turn.measuredDrift == turn.measuredDrift) {
                heading.setDrift(turn.measuredDrift);
            }
        }
        if ((k == Turn.DONE || k == Turn.OTHER_WAY) && heading.landmarks() > 0) {
            // Ciel calibré avant le tour : le même point réel doit retrouver le même cap
            spinAngle = wrap((float) (spinAngle + spinSeen - pastSeen[i]));
            spinSeen = pastSeen[i];
            heading.afterTurn(now, spinAngle, Double.NaN);
        }
        return k;
    }

    // --- Observation ---

    private void updateObserve(float dt) {
        long nowMs = System.currentTimeMillis();
        if (nowMs - lastEphMs > 1000) {
            lastEphMs = nowMs;
            eph.compute(nowMs);
            Ephemeris.skyToLocal(latitude, Ephemeris.localSiderealDeg(nowMs, longitude), skyToLocal, nowMs);
            eph.topocentricMoon(mulT(skyToLocal, 0, 1, 0));
        }
        updateHeading(dt);
        // Ciel → monde : repère local, puis rotation du cap autour de la verticale
        Matrix.setRotateM(compass, 0, headingOffset + manualYaw, 0, 1, 0);
        Matrix.multiplyMM(skyToWorld, 0, compass, 0, skyToLocal, 0);
        for (int i = 0; i < Ephemeris.COUNT; i++) {
            float[] w = mul(skyToWorld, eph.dir[i]);
            System.arraycopy(w, 0, bodyWorld[i], 0, 3);
        }
        sunAlt = mul(skyToLocal, eph.dir[Ephemeris.SUN])[1];
        updateAutoLimit();

        // Visée : astre du système solaire, puis étoile nommée, puis constellation
        float[] sd = mulT(skyToWorld, aimD[0], aimD[1], aimD[2]);
        int body = -1;
        float best = (float) Math.cos(Math.toRadians(3));
        for (int i = 0; i < Ephemeris.COUNT; i++) {
            float d = eph.dir[i][0] * sd[0] + eph.dir[i][1] * sd[1] + eph.dir[i][2] * sd[2];
            if (d > best) {
                best = d;
                body = i;
            }
        }
        aimedBody = body;
        int dso = -1;
        if (body < 0 && (currentLimit() >= 4 || targetName != null)) {
            float bd = (float) Math.cos(Math.toRadians(2.5));
            for (int i = 0; i < DeepSky.ALL.length; i++) {
                float[] v = DeepSky.ALL[i].dir();
                float d = v[0] * sd[0] + v[1] * sd[1] + v[2] * sd[2];
                if (d > bd) {
                    bd = d;
                    dso = i;
                }
            }
        }
        aimedDso = dso;
        int shower = -1;
        if (body < 0 && dso < 0 && showerMode != 0) {
            long nowMsS = System.currentTimeMillis();
            float bs = (float) Math.cos(Math.toRadians(3));
            for (int i = 0; i < Showers.ALL.length; i++) {
                if (showerMode == 1 && !Showers.ALL[i].active(nowMsS)) {
                    continue;
                }
                float[] v = Showers.ALL[i].dir();
                float dd = v[0] * sd[0] + v[1] * sd[1] + v[2] * sd[2];
                if (dd > bs) {
                    bs = dd;
                    shower = i;
                }
            }
        }
        aimedShower = shower;
        aimedStar = body < 0 && dso < 0 && sky != null ? sky.starAt(sd[0], sd[1], sd[2], 1.5f) : null;
        if (aimedStar != null && aimedStar.mag > currentLimit() && targetName == null) {
            aimedStar = null;   // trop faible pour être montrée en ce moment
        }
        aimedConstellation = gfx.constellationAt(sd[0], sd[1], sd[2]);
        visibleConstellation = aimedConstellation;
        // Hauteur et azimut réels du point visé
        float[] loc = mul(skyToLocal, sd);
        aimAlt = (float) Math.toDegrees(Math.asin(Math.max(-1, Math.min(1, loc[1]))));
        aimAz = (float) ((Math.toDegrees(Math.atan2(loc[0], -loc[2])) + 360) % 360);
        String label = "";
        int moonAim = -1;
        float mbest = (float) Math.cos(Math.toRadians(0.8));
        for (int k = 0; k < moonWorld.length; k++) {
            float dd = moonWorld[k][0] * aimD[0] + moonWorld[k][1] * aimD[1] + moonWorld[k][2] * aimD[2];
            if (dd > mbest) {
                mbest = dd;
                moonAim = k;
            }
        }
        if (moonAim >= 0) {
            Bodies.Moon m = Bodies.MOONS[moonAim];
            label = m.name + " (lune de " + Ephemeris.NAMES[m.planet] + ")";
        } else if (body >= 0) {
            label = Ephemeris.NAMES[body];
        } else if (dso >= 0) {
            label = DeepSky.ALL[dso].name;
        } else if (shower >= 0) {
            label = "☄ " + Showers.ALL[shower].name;
        } else if (aimedStar != null) {
            label = aimedStar.name;
        }
        if (aimedConstellation >= 0 && viewMode != VIEW_AR || aimedConstellation >= 0 && label.isEmpty()) {
            String c = gfx.constNames[aimedConstellation];
            label = label.isEmpty() ? c : label + " · " + c;
        }
        aimLabel = label;

        // Points cardinaux : tournés autour du joueur, au-dessus de l'horizon
        float yaw0 = headingOffset + manualYaw;
        for (int i = 0; i < 8; i++) {
            if (cardinals[i] != null) {
                cardinals[i].yawDeg = -(CARDINAL_AZ[i] - yaw0);
                cardinals[i].setVisible(viewMode != VIEW_AR);
            }
        }
    }

    private static float wrap(float a) {
        a %= 360f;
        if (a > 180) {
            a -= 360;
        } else if (a < -180) {
            a += 360;
        }
        return a;
    }

    /**
     * Calibration : le joueur vise le pôle céleste réel (l'étoile Polaire au nord, à moins d'un
     * degré du pôle) ; on tourne le ciel pour que le pôle calculé tombe sur la visée.
     * @return le nouveau réglage fin du nord (degrés)
     */
    public float calibrateOnPole() {
        return calibrateOn(mul(skyToWorld, new float[]{0, latitude >= 0 ? 1 : -1, 0}), true);
    }

    /** Calibration approximative : le joueur vise le nord (repère au sol, boussole d'un autre appareil...). */
    public float calibrateOnNorth() {
        // Dans le casque, même un nord approximatif vaut mieux que la boussole
        return calibrateOn(mul(compass, new float[]{0, 0, -1}), heading.isInHeadset());
    }

    private float calibrateOn(float[] target, boolean sure) {
        float aimAz = (float) Math.toDegrees(Math.atan2(aimD[0], -aimD[2]));
        float targetAz = (float) Math.toDegrees(Math.atan2(target[0], -target[2]));
        manualYaw = wrap(manualYaw - wrap(aimAz - targetAz));
        if (sure) {
            // Le cap est juste à cet instant : la boussole ne doit plus l'entraîner aussitôt ailleurs
            long now = SystemClock.uptimeMillis();
            heading.landmark(now, heading.angle(now));
        }
        lastEphMs = 0;
        return manualYaw;
    }

    /** Cap actuel du regard (degrés depuis le nord, sens horaire), pour l'affichage. */
    public float headingDeg() {
        return aimAz;
    }

    private void drawObserve(int eye, float[] view, float[] proj) {
        boolean ar = viewMode != VIEW_VR;
        // 0 nuit, 1 plein jour ; magnitude choisie à la main : ciel noir à toute heure, comme au planétarium
        float day = starLimit > 0 ? 0 : Math.max(0, Math.min(1, (sunAlt + 0.1f) / 0.25f));
        float limit = currentLimit();
        gfx.starLimit = limit;
        gfx.starScale = starScale;
        if (ar) {
            GLES20.glClearColor(0, 0, 0, 1);
        } else {
            GLES20.glClearColor(0.003f + 0.25f * day, 0.004f + 0.42f * day, 0.012f + 0.72f * day, 1f);
        }
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT | GLES20.GL_DEPTH_BUFFER_BIT);
        System.arraycopy(view, 0, rotView, 0, 16);
        rotView[12] = rotView[13] = rotView[14] = 0;
        Matrix.multiplyMM(skyView, 0, rotView, 0, skyToWorld, 0);
        GLES20.glDisable(GLES20.GL_DEPTH_TEST);
        if (ar && passthrough != null && passthrough.isEnabled()) {
            passthrough.draw(phone ? -1 : eye, proj);
            GLES20.glDisable(GLES20.GL_DEPTH_TEST);
        }
        boolean overlay = viewMode != VIEW_AR;
        if (!ar) {
            // La Voie lactée apparaît vers la magnitude 4,5 et s'éclaircit avec la noirceur du ciel
            gfx.drawMilkyWay(skyView, proj, 1.5f * Math.max(0, Math.min(1.4f, (limit - 3.6f) / 2.4f)));
            gfx.drawStars(skyView, proj);
        } else if (overlay) {
            // Superposition : étoiles atténuées sur l'image de la caméra
            gfx.pointBrightness = 0.55f;
            gfx.drawStars(skyView, proj);
            gfx.pointBrightness = 1f;
        }
        if (overlay) {
            if (constellationMode == 1) {
                gfx.drawConstellations(skyView, proj, constellationLight * 0.7f, -1);
            }
            if (constellationMode != 0 && visibleConstellation >= 0) {
                gfx.drawConstellations(skyView, proj, Math.min(1f, constellationLight * 1.6f), visibleConstellation);
            }
        } else if (visibleConstellation >= 0) {
            // AR seule : on montre tout de même la constellation visée, discrètement
            gfx.drawConstellations(skyView, proj, constellationLight * 0.8f, visibleConstellation);
        }
        if (overlay && showerMode != 0) {
            drawShowers(proj);
        }
        if (overlay && showEcliptic) {
            gfx.drawLines(skyView, proj, ecliptic, 0, 360, 1f, 0.78f, 0.35f, ar ? 0.55f : 0.4f);
        }
        if (overlay) {
            // Objets du ciel profond : petites taches laiteuses
            gfx.clearBatch();
            for (DeepSky.Obj o : limit >= 4 ? DeepSky.ALL : NO_DEEP_SKY) {   // noyés dans un ciel clair
                float[] w = mul(skyToWorld, o.dir());
                gfx.glow(w[0] * 50, w[1] * 50, w[2] * 50, 0.75f, 0.8f, 1f, 0.35f, 0.9f);
            }
            gfx.drawBatch(rotView, proj);
            drawBodies(rotView, proj, ar);
        }
        if (!ar && showGround) {
            // Sol : demi-sphère basse qui cache ce qui est sous l'horizon
            gfx.useTexture(bodyTex[0] != 0 ? bodyTex[0] : 1, 7);
            gfx.drawMesh(rotView, proj, gfx.planet, 0, 0, 0, 70, 70, 70, 0, 0,
                    new float[]{0.035f + 0.1f * day, 0.05f + 0.12f * day, 0.035f + 0.06f * day}, null,
                    new float[]{0, 0, 0}, 1f, 0);
        }
        if (overlay) {
            // Horizon : ligne fine
            gfx.drawLines(rotView, proj, horizon, 0, 256, 0.45f, 0.7f, 0.85f, 0.5f);
        }
        float[] end = {aimO[0] + aimD[0] * 12, aimO[1] + aimD[1] * 12, aimO[2] + aimD[2] * 12};
        if (usingController) {
            shapes.drawLine(view, proj, aimO, end, AIM);
        }
        shapes.drawPoint(view, proj, end, 10f, DOT);
        drawPanels(eye, view, proj);
        drawGuide(eye, proj);
    }

    /** Radiant de chaque pluie : petite étoile de rayons (dorée si la pluie est active, grise sinon). */
    private void drawShowers(float[] proj) {
        long nowMs = System.currentTimeMillis();
        for (int pass = 0; pass < 2; pass++) {
            showerBuf.position(0);
            int n = 0;
            for (Showers.Shower sh : Showers.ALL) {
                boolean act = sh.active(nowMs);
                if ((pass == 0) != act || (showerMode == 1 && !act)) {
                    continue;
                }
                float[] d = sh.dir();
                // Deux directions perpendiculaires au radiant
                float[] t1 = Math.abs(d[1]) < 0.9f ? new float[]{-d[2], 0, d[0]} : new float[]{0, d[2], -d[1]};
                float l1 = (float) Math.sqrt(t1[0] * t1[0] + t1[1] * t1[1] + t1[2] * t1[2]);
                t1[0] /= l1; t1[1] /= l1; t1[2] /= l1;
                float[] t2 = {d[1] * t1[2] - d[2] * t1[1], d[2] * t1[0] - d[0] * t1[2], d[0] * t1[1] - d[1] * t1[0]};
                for (int k = 0; k < 8; k++) {
                    double a = Math.PI * 2 * k / 8;
                    float c = (float) Math.cos(a), sn = (float) Math.sin(a);
                    for (float rr : new float[]{0.012f, 0.045f}) {
                        float x = d[0] + rr * (c * t1[0] + sn * t2[0]), y = d[1] + rr * (c * t1[1] + sn * t2[1]),
                                z = d[2] + rr * (c * t1[2] + sn * t2[2]);
                        showerBuf.put(x * 86).put(y * 86).put(z * 86);
                    }
                    n += 2;
                }
            }
            if (n > 0) {
                if (pass == 0) {
                    gfx.drawLines(skyView, proj, showerBuf, 0, n, 1f, 0.82f, 0.3f, 0.9f);
                } else {
                    gfx.drawLines(skyView, proj, showerBuf, 0, n, 0.6f, 0.65f, 0.75f, 0.35f);
                }
            }
        }
    }

    /** Chevron au bord de la vue vers l'astre recherché, ou cercle autour quand on le regarde. */
    private void drawGuide(int eye, float[] proj) {
        float[] ts = targetSky;
        if (targetName == null || (ts == null && targetBody < 0)) {
            return;
        }
        float[] t = targetBody >= 0 ? bodyWorld[targetBody] : mul(skyToWorld, ts);
        // Direction dans le repère de la tête (transposée de la rotation tête → monde)
        float hx = head[0] * t[0] + head[3] * t[1] + head[6] * t[2];
        float hy = head[1] * t[0] + head[4] * t[1] + head[7] * t[2];
        float hz = head[2] * t[0] + head[5] * t[1] + head[8] * t[2];
        float off = (float) Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, -hz))));
        targetOff = off;
        // Place de l'astre à l'écran (-1..1) : le cercle l'entoure dès qu'il est dans la partie visible,
        // la flèche ne sert que lorsqu'il en est sorti
        float[] a = guideArea;
        boolean phone = a != null;
        float[] box = phone ? a : VR_AREA;
        float px = proj[0], py = proj[5], qx = proj[8], qy = proj[9];
        float nx = hz < -1e-3f ? px * hx / -hz - qx : 9, ny = hz < -1e-3f ? py * hy / -hz - qy : 9;
        targetCentered = nx > box[0] && nx < box[1] && ny > box[2] && ny < box[3];
        Matrix.setIdentityM(eyeView, 0);
        // Téléphone : une seule vue, sans écart entre les yeux
        if (!phone) Matrix.translateM(eyeView, 0, (eye == 0 ? 1 : -1) * IPD / 2, 0, 0);
        UiPanel p;
        float ex, ey, ez, roll = 0, size = 1.25f;
        if (targetCentered) {
            ex = hx;
            ey = hy;
            ez = hz;
            p = ringPanel;
            // Téléphone : même taille à l'écran quel que soit le zoom
            if (phone) size = 0.092f / (0.0326f * Math.max(px, py));
        } else {
            p = arrowPanel;
            if (phone) {
                // Flèche au bord de la partie visible, sur le trajet le plus court vers l'astre
                float[] free = arrowArea;
                if (free != null) box = free;
                float mx = (box[0] + box[1]) / 2, my = (box[2] + box[3]) / 2, wx = (box[1] - box[0]) / 2, wy = (box[3] - box[2]) / 2;
                float l = (float) Math.sqrt(hx * hx + hy * hy);
                float ax = l > 1e-4f ? hx / l : 1, ay = l > 1e-4f ? hy / l : 0;
                if (hz < -0.2f) {
                    // Devant nous : direction réelle à l'écran, depuis le milieu de la partie visible
                    ax = (nx - mx) / px;
                    ay = (ny - my) / py;
                    l = (float) Math.sqrt(ax * ax + ay * ay);
                    ax /= l;
                    ay /= l;
                }
                float sx = ax * px, sy = ay * py, k = 0.80f / Math.max(Math.abs(sx) / wx, Math.abs(sy) / wy);
                ex = (mx + sx * k + qx) / px;
                ey = (my + sy * k + qy) / py;
                ez = -1;
                float n = (float) Math.sqrt(ex * ex + ey * ey + 1);
                ex /= n;
                ey /= n;
                ez /= n;
                roll = (float) Math.toDegrees(Math.atan2(ay, ax));
                size = 0.105f / (0.0417f * Math.max(px, py));
            } else {
                float l = (float) Math.sqrt(hx * hx + hy * hy);
                float ax = l > 1e-4f ? hx / l : 1, ay = l > 1e-4f ? hy / l : 0;
                float s16 = (float) Math.sin(Math.toRadians(16)), c16 = (float) Math.cos(Math.toRadians(16));
                ex = s16 * ax;
                ey = s16 * ay;
                ez = -c16;
                roll = (float) Math.toDegrees(Math.atan2(ay, ax));
                size = 1;
            }
        }
        float yaw = (float) Math.toDegrees(Math.atan2(-ex, -ez));
        float pitch = (float) Math.toDegrees(Math.asin(Math.max(-1, Math.min(1, ey))));
        Matrix.setRotateM(guideM, 0, yaw, 0, 1, 0);
        Matrix.rotateM(guideM, 0, pitch, 1, 0, 0);
        Matrix.rotateM(guideM, 0, roll, 0, 0, 1);
        Matrix.scaleM(guideM, 0, size, size, 1);
        Matrix.multiplyMM(guideV, 0, eyeView, 0, guideM, 0);
        p.draw(guideV, proj);
    }

    private final float[] moonRot = new float[16];

    /** Orientation de la Lune vue de la Terre (repère monde), d = direction de la Lune. */
    private float[] moonOrientation(float[] d) {
        float[] pole = mul(skyToWorld, new float[]{0, 1, 0});
        float pd = pole[0] * d[0] + pole[1] * d[1] + pole[2] * d[2];
        float nx = pole[0] - pd * d[0], ny = pole[1] - pd * d[1], nz = pole[2] - pd * d[2];
        float l = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
        if (l < 1e-4f) {
            Matrix.setIdentityM(moonRot, 0);
            return moonRot;
        }
        nx /= l;
        ny /= l;
        nz /= l;
        // Colonnes : x local (longitude 0) → vers nous (-d), y → nord, z → n × d
        float zx = ny * d[2] - nz * d[1], zy = nz * d[0] - nx * d[2], zz = nx * d[1] - ny * d[0];
        float[] m = moonRot;
        m[0] = -d[0]; m[1] = -d[1]; m[2] = -d[2]; m[3] = 0;
        m[4] = nx; m[5] = ny; m[6] = nz; m[7] = 0;
        m[8] = zx; m[9] = zy; m[10] = zz; m[11] = 0;
        m[12] = m[13] = m[14] = 0;
        m[15] = 1;
        return m;
    }

    /** Soleil, Lune et planètes à leur place réelle (taille apparente exagérée pour les voir). */
    private void drawBodies(float[] view, float[] proj, boolean ar) {
        float[] sun = bodyWorld[Ephemeris.SUN];
        gfx.setLight(sun[0], sun[1], sun[2]);
        GLES20.glEnable(GLES20.GL_DEPTH_TEST);
        GLES20.glClear(GLES20.GL_DEPTH_BUFFER_BIT);
        gfx.clearBatch();
        float dist = 50;
        for (int i = Ephemeris.COUNT - 1; i >= 0; i--) {
            float[] w = bodyWorld[i];
            float x = w[0] * dist, y = w[1] * dist, z = w[2] * dist;
            float r = i <= Ephemeris.MOON ? 0.75f : 0.32f;
            if (i == Ephemeris.SUN) {
                if (!ar) {
                    gfx.useTexture(bodyTex[i], 4);
                    gfx.drawMesh(view, proj, gfx.planet, x, y, z, r, r, r, 0, 0, new float[]{1.3f, 1.2f, 1f}, null,
                            new float[]{0.2f, 0.15f, 0.05f}, 1f, 0);
                }
                gfx.glow(x, y, z, 1f, 0.85f, 0.5f, 0.9f, r * 4f);
            } else {
                // Phase réelle : la face éclairée est tournée vers le Soleil, le côté nuit reste presque noir
                // (un soupçon de lumière cendrée pour la Lune)
                gfx.ambient = i == Ephemeris.MOON ? 0.05f : 0.03f;
                // Orientation réelle (pôle et rotation de l'UAI) : la Lune montre sa face visible, avec sa
                // libration ; les planètes ont leur axe réel (anneaux de Saturne à leur vraie inclinaison)
                float[] o = worldOrientation(skyToWorld, Ephemeris.TEXTURES[i]);
                gfx.setPreRotation(o != null ? o : (i == Ephemeris.MOON ? moonOrientation(w) : null));
                if (i == Ephemeris.MOON) {
                    gfx.terminator = 0.07f;
                }
                gfx.useTexture(bodyTex[i], 1);
                gfx.drawMesh(view, proj, gfx.planet, x, y, z, r, r, r, 0, 0, WHITE3, null,
                        new float[]{0, 0, 0}, 1f, 0);
                if (i == Ephemeris.SATURN && obsRingTex != 0) {
                    gfx.ambient = 0.22f;
                    gfx.useTexture(obsRingTex, 2);
                    gfx.drawMesh(view, proj, gfx.annulus, x, y, z, r, r, r, 0, 0, WHITE3, null,
                            new float[]{0.05f, 0.04f, 0.03f}, 1f, 0);
                }
                gfx.setPreRotation(null);
                gfx.terminator = 0;
                gfx.ambient = 0.22f;
                if (i != Ephemeris.MOON) {
                    float m = eph.magnitude[i];
                    float a = Math.max(0.15f, Math.min(1f, (3.5f - m) / 5f));
                    gfx.glow(x, y, z, 1f, 0.95f, 0.85f, a * 0.5f, r * 2.2f);
                }
            }
        }
        drawObservedMoons(view, proj, dist);
        GLES20.glDisable(GLES20.GL_DEPTH_TEST);
        gfx.drawBatch(view, proj);
    }

    /** Lunes des planètes, dans le monde (direction depuis le joueur), recalculées avec les éphémérides. */
    private final float[][] moonWorld = new float[Bodies.MOONS.length][3];

    /**
     * Grandes lunes autour de Jupiter, Saturne, Neptune et Pluton, à leur place réelle sur l'orbite.
     * Les planètes sont dessinées bien plus grosses qu'en vrai : l'écart des lunes est agrandi dans la
     * même idée (resserré pour les lointaines), pour qu'on les voie comme aux jumelles, dans le bon ordre.
     */
    private void drawObservedMoons(float[] view, float[] proj, float dist) {
        long nowMs = System.currentTimeMillis();
        float r = 0.32f;
        for (int k = 0; k < Bodies.MOONS.length; k++) {
            Bodies.Moon m = Bodies.MOONS[k];
            float[] pw = bodyWorld[m.planet];
            float[] md = mul(skyToWorld, m.direction(nowMs));
            float off = r * (1.4f + 0.45f * (float) Math.sqrt(m.distanceInRadii()));
            float x = pw[0] * dist + md[0] * off, y = pw[1] * dist + md[1] * off, z = pw[2] * dist + md[2] * off;
            float l = (float) Math.sqrt(x * x + y * y + z * z);
            moonWorld[k][0] = x / l;
            moonWorld[k][1] = y / l;
            moonWorld[k][2] = z / l;
            float mr = 0.05f;
            gfx.ambient = 0.05f;
            gfx.useTexture(moonTexture(m.texture), 1);
            gfx.drawMesh(view, proj, gfx.planet, x, y, z, mr, mr, mr, 0, 0, WHITE3, null, new float[]{0, 0, 0}, 1f, 0);
            gfx.ambient = 0.22f;
            gfx.glow(x, y, z, 1f, 0.95f, 0.85f, 0.35f, 0.18f);
        }
    }

    @Override
    public void drawEye(int eye, float[] view, float[] projection) {
        // Mode nuit : seule la composante rouge est écrite (comme un filtre rouge devant l'écran),
        // pour ne pas éblouir l'œil habitué au noir
        boolean night = nightMode;
        if (night) {
            // Vert et bleu remis à zéro (sinon il resterait l'image d'avant le passage en mode nuit)
            GLES20.glColorMask(true, true, true, true);
            GLES20.glClearColor(0, 0, 0, 1);
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT);
            GLES20.glColorMask(true, false, false, true);
        }
        drawEyeContent(eye, view, projection);
        if (night) {
            colorMaskAll();
        }
    }

    /** Mode nuit (rouge) : voir drawEye. */
    public volatile boolean nightMode;

    private void colorMaskAll() {
        if (nightMode) {
            GLES20.glColorMask(true, false, false, true);
        } else {
            GLES20.glColorMask(true, true, true, true);
        }
    }

    private void drawEyeContent(int eye, float[] view, float[] projection) {
        if (state == TRAVEL || state == VISIT) {
            drawVisit(eye, view, projection);
            return;
        }
        if (state == OBSERVE) {
            drawObserve(eye, view, projection);
            return;
        }
        // Accueil, choix de destination : la pièce réelle dans une fenêtre, le ciel tout autour
        GLES20.glClearColor(0.005f, 0.006f, 0.02f, 1f);
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT | GLES20.GL_DEPTH_BUFFER_BIT);
        System.arraycopy(view, 0, rotView, 0, 16);
        rotView[12] = rotView[13] = rotView[14] = 0;
        drawCelestial(rotView, projection);
        if (passthrough != null && passthrough.isEnabled()) {
            GLES20.glEnable(GLES20.GL_DEPTH_TEST);
            GLES20.glClear(GLES20.GL_DEPTH_BUFFER_BIT);
            passthrough.draw(phone ? -1 : eye, projection);
            GLES20.glDisable(GLES20.GL_DEPTH_TEST);
        }
        float[] end = {aimO[0] + aimD[0] * 12, aimO[1] + aimD[1] * 12, aimO[2] + aimD[2] * 12};
        if (usingController) {
            shapes.drawLine(view, projection, aimO, end, AIM);
        }
        shapes.drawPoint(view, projection, end, 10f, DOT);
        drawPanels(eye, view, projection);
    }

    // --- Voyage (repris de BlasterGVR) ---

    public void travelTo(int index) {
        destination = Math.max(0, Math.min(index, Destinations.ALL.length - 1));
        Destinations.Dest d = Destinations.ALL[destination];
        travelTotal = travelTime = d.travel * 0.5f;
        android.opengl.Matrix.setIdentityM(grab, 0);
        if (sunDistanceAu(d.texture) > 0) {
            // Positions réelles du moment : Soleil et planète mère là où ils sont vraiment dans le ciel ;
            // la scène est tournée d'emblée pour que le Soleil éclaire l'astre de côté (on peut la tourner ensuite)
            long nowMs = System.currentTimeMillis();
            eph.compute(nowMs);
            float[] sun = sunFrom(d.texture);
            System.arraycopy(sun, 0, visitSunSky, 0, 3);
            Bodies.Moon m = Bodies.moonByTexture(d.texture);
            if (m != null) {
                float[] md = m.direction(nowMs);
                visitParentSky = new float[]{-md[0], -md[1], -md[2]};
            } else if ("lune".equals(d.texture)) {
                float[] em = eph.dir[Ephemeris.MOON];
                visitParentSky = new float[]{-em[0], -em[1], -em[2]};
            }
            rotationBetween(sun, SUN_SKY, grab);
        } else {
            System.arraycopy(SUN_SKY, 0, visitSunSky, 0, 3);
        }
        for (int i = 0; i < 160; i++) {
            resetStreak(i, true);
        }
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
            listener.onArrival(Destinations.ALL[destination]);
        }
    }

    public void setTrigger(boolean held) {
        if (held && !triggerHeld) {
            grabAmount = 0;
        }
        triggerHeld = held;
    }

    public float grabAmount() {
        return grabAmount;
    }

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
        if ((d.rings || d.kind == Destinations.BLACK_HOLE || "titan".equals(d.texture) || "encelade".equals(d.texture))
                && ringTex == 0) {
            ringTex = Gfx.loadTexture(context, "planetes/saturne_anneaux.png");
        }
        destTexIndex = destination;
    }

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
        // Lumière : vient du Soleil, qui tourne avec le ciel quand on fait tourner la scène
        float[] sunW = mul(grab, visitSunSky);
        gfx.setLight(sunW[0], sunW[1], sunW[2]);
        gfx.clearBatch();
        drawVisitSky(d, sunW, proj, grow);
        GLES20.glClear(GLES20.GL_DEPTH_BUFFER_BIT);
        // Orientation réelle (pôle et rotation du moment) si connue, sinon rotation décorative
        float[] real = d.kind == Destinations.PLANET ? worldOrientation(grab, d.texture) : null;
        gfx.setPreRotation(real != null ? real : grab);
        float rotY = real != null ? 0 : spin, rotX = real != null ? 0 : 12;
        if (d.kind == Destinations.PLANET) {
            gfx.ambient = 0.06f;
            gfx.useTexture(destTex, 1);
            gfx.drawMesh(rotView, proj, gfx.planet, 0, 0, z, r, r, r, rotY, rotX, d.color, null,
                    new float[]{0, 0, 0}, 1f, 0);
            if (cloudTex != 0) {
                // Terre : couche de nuages qui dérive lentement et halo bleu de l'atmosphère
                gfx.useTexture(cloudTex, 5);
                gfx.drawMesh(rotView, proj, gfx.planet, 0, 0, z, r * 1.012f, r * 1.012f, r * 1.012f,
                        rotY + now * 0.4f, rotX, WHITE3, null, new float[]{0, 0, 0}, 0.95f, 0);
            }
            if (d.rings && ringTex != 0) {
                // Anneaux dans le plan de l'équateur (inclinaison réelle)
                gfx.useTexture(ringTex, 2);
                gfx.drawMesh(rotView, proj, gfx.annulus, 0, 0, z, r, r, r, real != null ? 0 : 20, real != null ? 0 : 20,
                        WHITE3, null, new float[]{0.05f, 0.04f, 0.03f}, 1f, 0);
            }
            gfx.ambient = 0.22f;
            drawVisitMoons(d, r, z, proj);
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

    private void drawCelestial(float[] rotView, float[] proj) {
        GLES20.glDisable(GLES20.GL_DEPTH_TEST);
        gfx.drawMilkyWay(rotView, proj, 1.5f);
        gfx.starLimit = Math.max(6, starLimit);   // dans l'espace, toujours un ciel noir
        gfx.starScale = starScale;
        gfx.drawStars(rotView, proj);
        if (constellationMode == 1) {
            gfx.drawConstellations(rotView, proj, constellationLight, -1);
        } else if (constellationMode == 2 && visibleConstellation >= 0) {
            gfx.drawConstellations(rotView, proj, constellationLight, visibleConstellation);
        }
    }
}
