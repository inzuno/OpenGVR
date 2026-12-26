package org.opengvr.bino;

import org.opengvr.core.Heading;
import org.opengvr.core.Turn;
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
import org.opengvr.core.ui.Icons;
import org.opengvr.core.ui.UiPanel;

import java.util.ArrayList;
import java.util.List;

/**
 * Le paysage annoté, commun à BinoGVR (casque) et BinoclAR (téléphone) : image de la caméra ou relief en 3D,
 * lignes de crête, noms des lieux, visée, guidage et recalage.
 */
public class BinoScene implements VrScene {
    public static final int VIEW_AR = 0, VIEW_RELIEF = 1;
    public static final String[] VIEW_NAMES = {"Réalité augmentée", "Relief 3D"};
    private static final float IPD = 0.063f;
    private static final float[] AIM = {0.4f, 0.7f, 1f, 0.7f}, DOT = {1f, 1f, 1f, 0.9f};

    private final GearVrController controller;   // null sur le téléphone seul
    private final AimSource aimSource = new AimSource();
    private final Shapes shapes = new Shapes();
    private final ReliefGl relief = new ReliefGl();
    final Labels labels = new Labels();
    private PassthroughLayer passthrough;
    private VrSettings settings;
    private final List<Runnable> queue = new ArrayList<>();

    // Réglages (n'importe quel thread)
    public volatile int viewMode = VIEW_AR;
    public volatile boolean showCrests = true;
    public volatile int rows = 4;
    public volatile int kinds = -1;
    /** Seuls les lieux entre ces deux distances (m) sont nommés. */
    public volatile double minDist, maxDist = 1e9;
    public volatile float lineWidth = 3;
    /** Grossissement (jumelles). */
    public volatile float zoom = 1;
    /** Casque : degrés par pixel de texture au grossissement 1. Téléphone : donné à chaque image. */
    public volatile float degPx = 0.045f;

    // Cap et recalage (degrés)
    public volatile float declination, compassAzimuth = Float.NaN;
    public volatile long compassTimeMs;
    public volatile boolean compassOn = true;
    /** Cap : gyroscope, boussole et amers visés réunis. */
    final Heading heading = new Heading();
    /** Retouche du cap à la main (oubliée au recalage suivant) ; correction de hauteur trouvée par le recalage. */
    public volatile float manualYaw, alignPitch;
    /** Dernière direction du suivi de tête, pour ne pas écouter la boussole pendant un mouvement rapide. */
    private volatile double lastSeen = Double.NaN;

    /** Rotation du décor à cet instant ; nulle quand la vue est tenue au doigt. */
    private float yaw() {
        return held ? 0 : (float) heading.angle(SystemClock.uptimeMillis()) + manualYaw;
    }

    private volatile Panorama panorama, uploaded;
    private Panorama.Traces uploadedTraces;
    private Place uploadedTarget;
    private volatile boolean layoutDirty = true;
    private float layoutDegPx;

    private final float[] head = new float[9], overlay = new float[9], frozen = new float[9];
    private final float[] view = new float[16], magProj = new float[16], lastProj = new float[16], eyeView = new float[16], panelView = new float[16];
    /** Recalage en cours : décor figé à l'écran, amer visé. */
    private volatile Place freezeOn;
    private long lastFrame;

    // Visée
    private final float[] aimO = new float[3], aimD = {0, 0, -1};
    private boolean usingController;
    public volatile Place aimed;
    public volatile double aimAz, aimEl;
    /** Cible du guidage, écart restant (degrés, + à droite) et cible au centre. */
    public volatile Place target;
    public volatile float targetTurn, targetRise;
    public volatile boolean targetCentered;

    private final List<UiPanel> worldPanels = new ArrayList<>(), headPanels = new ArrayList<>();
    private volatile UiPanel pointerPanel;
    private volatile int pointerButton = UiPanel.NONE;

    public BinoScene(GearVrController controller) {
        this.controller = controller;
    }

    public void setPassthrough(PassthroughLayer p, VrSettings s) {
        passthrough = p;
        settings = s;
        p.setZoom(1);
        p.enablePhoto();
    }

    public void addPanel(UiPanel p, boolean headLocked) {
        (headLocked ? headPanels : worldPanels).add(p);
    }

    public UiPanel getPointerPanel() {
        return pointerPanel;
    }

    public int getPointerButton() {
        return pointerButton;
    }

    public void post(Runnable r) {
        synchronized (queue) {
            queue.add(r);
        }
    }

    public Panorama panorama() {
        return panorama;
    }

    public void setPanorama(Panorama p) {
        Place t = target;
        if (t != null) {
            // Même lieu, revu depuis la nouvelle position
            for (Place q : p.places) {
                // Rivière ou sentier : l'étiquette se déplace le long du tracé quand on bouge, le nom reste
                if (q.kind == t.kind && (q.lat == t.lat && q.lon == t.lon || t.isLine() && q.name.equals(t.name))) {
                    target = q;
                    break;
                }
            }
        }
        panorama = p;
        layoutDirty = true;
    }

    public void refreshLabels() {
        layoutDirty = true;
    }

    /** Appli en pause : la caméra ne doit pas être rouverte par une dernière image. */
    private volatile boolean paused;

    public void pause() {
        paused = true;
    }

    public void releaseCamera() {
        if (passthrough != null) {
            passthrough.setEnabled(false);
        }
    }

    /** Reprise de l'appli. @param restarted le suivi est reparti de zéro : cap à retrouver avec la boussole corrigée */
    public void resumeHeading(boolean restarted) {
        paused = false;
        post(() -> {
            if (restarted) {
                heading.restart();
            }
            lastSeen = Double.NaN;
            freezeOn = null;
        });
    }

    /** Essais dans l'émulateur : direction de la tête imposée au décor. */
    volatile float[] testHead;

    // Vue tenue au doigt : le décor est tourné comme la carte (cap nul), le calage est repris ensuite
    private volatile boolean held;

    public void holdHeading() {
        held = true;
    }

    public void releaseHeading() {
        held = false;
    }

    // --- Recalage ---

    public boolean isFrozen() {
        return freezeOn != null;
    }

    /** Fige le décor virtuel à l'écran ; il reste à amener l'amer réel dessous. Thread GL. */
    public void freeze(Place p) {
        System.arraycopy(overlay, 0, frozen, 0, 9);
        freezeOn = p;
        layoutDirty = true;   // l'amer doit avoir son étiquette même s'il n'en avait pas
    }

    public void cancelFreeze() {
        freezeOn = null;
    }

    // Appuyer sur l'écran ou le pavé fait bouger l'image : on garde les dernières poses pour prendre celle d'avant
    private final long[] poseTime = new long[60];
    private final float[][] poses = new float[60][9];
    private int poseCount;

    private float[] poseAt(long time) {
        float[] r = head;
        long best = Long.MAX_VALUE;
        for (int i = 0; i < Math.min(poseCount, poses.length); i++) {
            long d = Math.abs(poseTime[i] - time);
            if (d < best) {
                best = d;
                r = poses[i];
            }
        }
        return r;
    }

    /**
     * L'amer réel est sous le repère : calcule la correction. Thread GL.
     * @param pressed instant de l'appui (uptimeMillis) : la pose retenue est celle juste avant
     * @return {changement de cap, changement de hauteur, incertitude du cap avant} en degrés, ou null si l'écart de hauteur est anormal
     */
    public float[] validate(long pressed) {
        Place p = freezeOn;
        if (p == null) {
            return null;
        }
        float[] t = Geo.dir(p.az, p.el);
        float[] r = Align.solve(poseAt(pressed - 80), Align.mul(frozen, t), t, 10);
        if (r == null) {
            return null;
        }
        long now = SystemClock.uptimeMillis();
        lastPlace = p;
        lastAngle = r[0];
        float[] change = {(float) Geo.wrap(r[0] - yaw()), r[1] - alignPitch, (float) heading.sigma()};
        heading.landmark(now, r[0]);
        manualYaw = 0;
        alignPitch = r[1];
        freezeOn = null;
        layoutDirty = true;
        return change;
    }

    // --- Étalonnage sur un tour (voir Turn). Thread GL. ---

    final Turn turn = new Turn();
    /** Degrés parcourus par le suivi de tête, tours compris. */
    private volatile double turned;
    private Place lastPlace;
    private double lastAngle;

    /** Juste après validate : le tour part de cet amer. */
    void beginTurn() {
        turn.begin(lastAngle, turned, SystemClock.uptimeMillis(), heading.drift() / 60);
    }

    double turnProgress() {
        return turn.progress(turned);
    }

    Place turnPlace() {
        return lastPlace;
    }

    /** Le même amer est de nouveau sous le repère. @return un résultat de Turn, ou -1 si la hauteur ne va pas */
    int validateTurn(long pressed) {
        Place p = freezeOn;
        float[] t = p == null ? null : Geo.dir(p.az, p.el);
        float[] r = t == null ? null : Align.solve(poseAt(pressed - 80), Align.mul(frozen, t), t, 10);
        if (r == null) {
            return -1;
        }
        long now = SystemClock.uptimeMillis();
        int k = turn.add(r[0], turned, now, heading.driftDoubt());
        if (k == Turn.DONE) {
            heading.setScale(turn.scale);
        }
        if (k == Turn.DONE || k == Turn.OTHER_WAY) {
            heading.afterTurn(now, r[0], k == Turn.DONE ? turn.measuredDrift : Double.NaN);
            manualYaw = 0;
            alignPitch = r[1];
        }
        freezeOn = null;
        layoutDirty = true;
        return k;
    }

    // --- Photo ---

    public interface PhotoCallback {
        /** Photo et ce qu'on y voyait (jpeg null en cas d'échec). Thread quelconque. */
        void onPhoto(byte[] jpeg, PhotoData data);
    }

    private float[] photoView;

    /** Prend une photo en notant exactement où regardait la caméra. @return faux si ce n'est pas possible maintenant */
    public boolean takePhoto(PhotoCallback cb) {
        if (viewMode != VIEW_AR || passthrough == null || freezeOn != null) {
            return false;
        }
        return passthrough.takePhoto(new org.opengvr.core.PassthroughCamera.PhotoListener() {
            @Override
            public void onExposure(long ns) {
                post(() -> {
                    float[] h = new float[9], m = new float[9];
                    if (testHead != null || !passthrough.rotationAt(ns, h)) {
                        System.arraycopy(head, 0, h, 0, 9);
                    }
                    Align.overlay(h, alignPitch, yaw(), m);
                    photoView = m;
                });
            }

            @Override
            public void onPhoto(byte[] jpeg, float fov) {
                post(() -> {
                    float[] m = photoView != null ? photoView : overlay.clone();
                    photoView = null;
                    cb.onPhoto(jpeg, jpeg == null ? null : PhotoData.of(panorama, m,
                            (float) Math.tan(fov * passthrough.fovScale() / 2), heading.landmarks() > 0));
                });
            }
        });
    }

    // --- Images ---

    @Override
    public void onGlInit() {
        shapes.init();
        relief.init();
        labels.init();
        uploaded = null;
        uploadedTraces = null;
        uploadedTarget = null;
        if (passthrough != null) {
            passthrough.init(settings);
        }
        for (UiPanel p : worldPanels) {
            p.glInit();
        }
        for (UiPanel p : headPanels) {
            p.glInit();
        }
    }

    @Override
    public void onFrame(float[] headRotation) {
        long now = SystemClock.uptimeMillis();
        float dt = lastFrame == 0 ? 0.016f : Math.min(0.1f, (now - lastFrame) / 1000f);
        lastFrame = now;
        List<Runnable> l;
        synchronized (queue) {
            l = new ArrayList<>(queue);
            queue.clear();
        }
        System.arraycopy(headRotation, 0, head, 0, 9);
        System.arraycopy(headRotation, 0, rawHead, 0, 9);
        boolean ar = viewMode == VIEW_AR;
        if (passthrough != null) {
            if (passthrough.isEnabled() != ar && !(ar && paused)) {
                passthrough.setEnabled(ar);
            }
            // Casque : le rond des jumelles est plus large que l'image, le capteur zoome un peu moins pour le remplir
            passthrough.setZoom(controller == null ? zoom : Math.max(1, zoom / 1.8f));
            passthrough.update();
            passthrough.recordHead(headRotation);
            if (controller == null && ar) {
                // Téléphone : les noms sont dessinés pour l'instant de la prise de vue, collés à l'image
                passthrough.captureRotation(head);
            }
        }
        if (testHead != null) {
            System.arraycopy(testHead, 0, head, 0, 9);
        }
        System.arraycopy(head, 0, poses[poseCount % poses.length], 0, 9);
        poseTime[poseCount++ % poses.length] = now;
        heading(dt);
        if (freezeOn != null) {
            System.arraycopy(frozen, 0, overlay, 0, 9);
        } else {
            Align.overlay(head, alignPitch, yaw(), overlay);
        }
        for (Runnable r : l) {
            r.run();
        }
        for (int i = 0; i < 3; i++) {
            for (int j = 0; j < 3; j++) {
                view[j * 4 + i] = overlay[i * 3 + j];
            }
        }
        view[15] = 1;
        aim();
        Panorama p = panorama;
        if (p != null && p != uploaded) {
            relief.upload(p);
            uploaded = p;
        }
        Panorama.Traces tr = p == null ? null : p.traces;
        Place goal = target != null && target.isLine() ? target : null;
        if (tr != null && (tr != uploadedTraces || goal != uploadedTarget)) {
            if (tr != uploadedTraces) {
                relief.uploadTrace(0, tr.rivers);
                relief.uploadTrace(1, tr.trails);
            }
            relief.uploadTrace(2, goal == null ? null : tr.of(goal));
            uploadedTraces = tr;
            uploadedTarget = goal;
        }
        float dp = degPx / (controller == null ? 1 : zoom);
        if (p != null && (layoutDirty || dp / layoutDegPx > 1.1f || layoutDegPx / dp > 1.1f)) {
            layoutDirty = false;
            layoutDegPx = dp;
            labels.layout(p.places, dp, rows, kinds, minDist, maxDist, freezeOn != null ? freezeOn : target);
        }
        labels.frame();
        for (UiPanel q : worldPanels) {
            q.glUpdate();
        }
        for (UiPanel q : headPanels) {
            q.glUpdate();
        }
    }

    /** Cap : la boussole retient la dérive du gyroscope (voir Heading). */
    private void heading(float dt) {
        float fx = -head[2], fy = -head[5], fz = -head[8];
        double seen = Math.toDegrees(Math.atan2(fx, -fz));
        double speed = lastSeen == lastSeen ? Math.abs(Geo.wrap(seen - lastSeen)) / Math.max(0.005f, dt) : 1000;
        if (lastSeen == lastSeen) {
            double d = Geo.wrap(seen - lastSeen);
            turned += d;
            heading.turn(d);
        }
        lastSeen = seen;
        // Boussole et image ne datent pas du même instant : inutilisable si l'on tourne vite
        if (!compassOn || held || Float.isNaN(compassAzimuth) || SystemClock.uptimeMillis() - compassTimeMs > 500
                || Math.abs(fy) > 0.8f || speed > 25) {
            return;
        }
        double az = compassAzimuth + declination;
        heading.compass(SystemClock.uptimeMillis(), Geo.wrap(az - seen), az, Heading.COMPASS);
    }

    /** Intensité normale du champ magnétique ici (µT), ou 0 si inconnue. */
    volatile float fieldStrength;

    /** Nord magnétique vu par le suivi brut (BinoclAR) ; remplace la boussole filtrée du téléphone. */
    void north(double az, float strength) {
        if (!compassOn || held || lastSeen != lastSeen) {
            return;
        }
        double offset = Geo.wrap(declination - az);
        // Champ trop fort ou trop faible : métal ou aimant tout près, mesure presque ignorée
        double off = fieldStrength > 0 ? Math.abs(strength / fieldStrength - 1) : 0;
        heading.compass(SystemClock.uptimeMillis(), offset, lastSeen + (heading.known() ? heading.angle(SystemClock.uptimeMillis()) : offset),
                Heading.MAGNET * (off > 0.35 ? 6 : off > 0.15 ? 2 : 1));
    }

    private void aim() {
        ControllerState cs = controller == null ? null : controller.getState();
        usingController = aimSource.useController(cs);
        if (usingController) {
            aimO[0] = 0.2f;
            aimO[1] = -0.45f;
            aimO[2] = -0.15f;
            cs.pointingDirection(aimD);
        } else {
            aimO[0] = aimO[1] = aimO[2] = 0;
            aimD[0] = -rawHead[2];
            aimD[1] = -rawHead[5];
            aimD[2] = -rawHead[8];
        }
        updatePanels();
        // Le centre de l'image désigne le lieu (la manette ne sert qu'aux menus)
        double[] a = localAngles(0, 0);
        aimAz = a[0];
        aimEl = a[1];
        aimed = pick(a[0], a[1], 0);
        Place t = target;
        if (t != null) {
            targetTurn = (float) Geo.wrap(t.az - a[0]);
            targetRise = (float) (t.el - a[1]);
            targetCentered = Math.hypot(targetTurn, targetRise) < 2.5 / Math.max(1, zoom * 0.6);
        }
    }

    /** Azimut et hauteur d'un point de l'image (-1..1 dans chaque sens). */
    public double[] localAngles(float nx, float ny) {
        float px = lastProj[0] == 0 ? 1 : lastProj[0], py = lastProj[5] == 0 ? 1 : lastProj[5];
        float[] v = Align.mulT(overlay, new float[]{nx / px, ny / py, -1});
        return new double[]{(Math.toDegrees(Math.atan2(v[0], -v[2])) + 360) % 360,
                Math.toDegrees(Math.atan2(v[1], Math.hypot(v[0], v[2])))};
    }

    /** Lieu désigné : étiquette touchée (si pad > 0), sinon le lieu étiqueté le plus proche, sinon tout lieu visible. */
    public Place pick(double az, double el, float pad) {
        Panorama p = panorama;
        if (p == null) {
            return null;
        }
        List<Labels.Item> items = labels.items;
        if (pad > 0) {
            for (Labels.Item i : items) {
                double y = el - i.place.el - i.bottom;
                if (Math.abs(Geo.wrap(az - i.az())) < i.w / 2 && y > -i.h * 0.15 && y < i.h * 1.15) {
                    return i.place;
                }
            }
        }
        double unit = layoutDegPx * labels.textPx, best = Math.max(0.15, unit * 2.2);
        Place r = null;
        for (Labels.Item i : items) {
            double d = Math.hypot(Geo.wrap(az - i.place.az) * Math.cos(Math.toRadians(el)), el - i.place.el);
            if (d < best) {
                best = d;
                r = i.place;
            }
        }
        if (r == null) {
            // Rien d'étiqueté : tout lieu visible sous la croix, du plus au moins important
            for (Place q : p.places) {
                if (q.visible && (kinds >> q.kind & 1) != 0 && q.dist <= maxDist && q.dist >= minDist && Math.abs(el - q.el) < best * 0.6
                        && Math.abs(Geo.wrap(az - q.az)) < best * 0.6) {
                    return q;
                }
            }
        }
        return r;
    }

    /**
     * Amer à recaler : le lieu visé, sinon le lieu étiqueté le plus proche du centre, même un peu loin. Jamais une
     * rivière ni un sentier : leur étiquette n'est pas à un endroit reconnaissable.
     */
    public Place landmark() {
        Place a = aimed;
        return a != null && !a.isLine() ? a : nearestLabel();
    }

    private Place nearestLabel() {
        Place r = null;
        double best = 25 / Math.max(1, zoom);
        for (Labels.Item i : labels.items) {
            double d = Math.hypot(Geo.wrap(aimAz - i.place.az), aimEl - i.place.el);
            if (d < best && !i.place.isLine()) {
                best = d;
                r = i.place;
            }
        }
        return r;
    }

    @Override
    public void drawEye(int eye, float[] eyeMatrix, float[] projection) {
        boolean ar = viewMode == VIEW_AR && passthrough != null;
        GLES20.glClearColor(ar ? 0.03f : Panorama.HAZE[0] * 0.92f, ar ? 0.04f : Panorama.HAZE[1] * 0.96f, ar ? 0.07f : 0.93f, 1);
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT | GLES20.GL_DEPTH_BUFFER_BIT);
        GLES20.glDisable(GLES20.GL_DEPTH_TEST);
        System.arraycopy(projection, 0, magProj, 0, 16);
        if (controller != null) {
            magProj[0] *= zoom;
            magProj[5] *= zoom;
        }
        System.arraycopy(magProj, 0, lastProj, 0, 16);
        if (ar) {
            if (controller == null) {
                passthrough.draw(-1, magProj);
            } else {
                // Paysage lointain : pas de décalage entre les yeux, sinon l'image se dédouble aux jumelles
                System.arraycopy(eyeMatrix, 0, eyeView, 0, 16);
                eyeView[12] = eyeView[13] = eyeView[14] = 0;
                passthrough.drawStabilized(-1, eyeView, magProj);
            }
            GLES20.glDisable(GLES20.GL_DEPTH_TEST);
        }
        double half = Math.toDegrees(Math.atan(1 / magProj[0])), halfV = Math.toDegrees(Math.atan(1 / magProj[5]));
        double reach = Math.min(180, Math.hypot(half, halfV) + 2);
        if (Math.abs(aimEl) > 50) {
            reach = 180;   // regard très haut ou très bas : tout le tour peut être à l'écran
        }
        if (uploaded != null) {
            if (!ar) {
                relief.drawMesh(view, magProj, aimAz, reach);
            }
            relief.beginLines(view, magProj);
            if (freezeOn == null) {
                if ((kinds >> Place.RIVER & 1) != 0) {
                    relief.drawTrace(0, Place.COLORS[Place.RIVER], 0.85f, lineWidth, minDist, maxDist);
                }
                if ((kinds >> Place.TRAIL & 1) != 0) {
                    relief.drawTrace(1, Place.COLORS[Place.TRAIL], 0.9f, lineWidth, minDist, maxDist);
                }
                if (uploadedTarget != null) {
                    relief.drawTrace(2, 0xFFFFE060, 1, lineWidth * 1.5f, 0, 1e9);
                }
            }
            if (showCrests || freezeOn != null) {
                relief.drawLines(lineWidth, freezeOn != null);
            }
            relief.endLines();
            drawPlaces(reach);
        }
        if (controller != null) {
            if (zoom > 1.05f) {
                relief.drawMask(0.62f);
            }
            float[] end = {aimO[0] + aimD[0] * 12, aimO[1] + aimD[1] * 12, aimO[2] + aimD[2] * 12};
            boolean menu = false;
            for (UiPanel p : worldPanels) {
                menu |= p.isVisible();
            }
            if (menu) {
                if (usingController) {
                    shapes.drawLine(eyeMatrix, projection, aimO, end, AIM);
                }
            }
            if (menu || zoom <= 1.05f) {
                shapes.drawPoint(eyeMatrix, projection, end, 8f, DOT);
            }
        }
        drawPanels(eye, eyeMatrix, projection);
    }

    private void drawPlaces(double reach) {
        Place focus = freezeOn, near = aimed, goal = target;
        float unit = layoutDegPx * labels.textPx;
        List<Labels.Item> items = labels.items;
        // Traits (passe 0) puis points (passe 1)
        for (int pass = 0; pass < 2; pass++) {
            if (pass == 0) {
                relief.beginLines(view, magProj);
            }
            for (Labels.Item i : items) {
                Place p = i.place;
                if (Math.abs(Geo.wrap(p.az - aimAz)) > reach + i.w || focus != null && p != focus) {
                    continue;
                }
                int c = Place.COLORS[p.kind];
                float[] rgba = {(c >> 16 & 255) / 255f, (c >> 8 & 255) / 255f, (c & 255) / 255f, p.visible ? 0.95f : 0.5f};
                float[] a = Geo.dir(p.az, p.el), b = Geo.dir(p.az, p.el + i.bottom);
                for (int k = 0; k < 3; k++) {
                    a[k] *= Panorama.SPHERE;
                    b[k] *= Panorama.SPHERE;
                }
                if (pass == 0) {
                    relief.segment(a, b, rgba, lineWidth * 0.8f);
                } else if (focus == null) {
                    shapes.drawPoint(view, magProj, a, lineWidth * (p == near ? 5 : 3.5f), rgba);
                }
            }
            if (pass == 0) {
                relief.endLines();
            }
        }
        labels.begin(view, magProj);
        for (int k = items.size() - 1; k >= 0; k--) {
            Labels.Item i = items.get(k);
            if (Math.abs(Geo.wrap(i.place.az - aimAz)) > reach + i.w || focus != null && i.place != focus) {
                continue;
            }
            labels.draw(i, i.place == near || i.place == focus);
        }
        if (focus != null) {
            labels.sight(0xFFFFE060, focus.az, focus.el, unit * 5);
        } else if (goal != null) {
            labels.icon(Icons.TARGET, 0xFFFFE060, goal.az, goal.el, unit * 2.2f, goal.visible ? 1 : 0.6f);
        }
        labels.end();
    }

    // --- Panneaux (casque) ---

    private final float[] rawHead = new float[9];

    /** Place les panneaux devant le regard ; le cap du paysage ne change pas. Thread GL. */
    public void facePanels() {
        float yaw = (float) Math.toDegrees(Math.atan2(rawHead[2], rawHead[8]));
        for (UiPanel p : worldPanels) {
            p.yawDeg = yaw;
        }
    }

    private void updatePanels() {
        UiPanel hitP = null;
        int hitB = UiPanel.NONE;
        float[] h = new float[3];
        for (int i = worldPanels.size() - 1; i >= 0; i--) {
            UiPanel p = worldPanels.get(i);
            Integer b = p.hit(rotY(aimO, -p.yawDeg), rotY(aimD, -p.yawDeg), h);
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

    private void drawPanels(int eye, float[] eyeMatrix, float[] projection) {
        for (UiPanel p : worldPanels) {
            Matrix.setRotateM(panelView, 0, p.yawDeg, 0, 1, 0);
            Matrix.multiplyMM(panelView, 0, eyeMatrix, 0, panelView.clone(), 0);
            p.draw(panelView, projection);
        }
        Matrix.setIdentityM(eyeView, 0);
        Matrix.translateM(eyeView, 0, (eye == 0 ? 1 : -1) * IPD / 2, 0, 0);
        for (UiPanel p : headPanels) {
            p.draw(eyeView, projection);
        }
        GLES20.glDisable(GLES20.GL_DEPTH_TEST);
    }
}
