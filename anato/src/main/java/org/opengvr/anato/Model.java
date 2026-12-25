package org.opengvr.anato;

import java.util.HashSet;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Ce qui est montré : strate choisie, systèmes, structures masquées ou isolées, coupe, sélection.
 * Calcule pour chaque structure une visibilité cible, atteinte en fondu.
 */
final class Model {
    static final String[] STAGES = {"Peau", "Sous la peau", "Muscles superficiels", "Muscles moyens", "Muscles profonds", "Vaisseaux et nerfs", "Organes", "Squelette"};
    static final int LAST = STAGES.length - 1;
    static final String COAT = "anato_pelage";
    /** Pelage des animaux : transparent par-dessus les muscles, illustration opaque, ou masqué (la réglette commence alors sous la peau). */
    static final int CLEAR = 0, SHOWN = 1, HIDDEN = 2;
    static final String[] COATS = {"transparent", "illustration", "masqué"};
    static volatile int coat = CLEAR;

    /** Vrai si l'animal est dessiné avec son pelage. */
    boolean coated() {
        return stage == 0 && body.animal() && coat == SHOWN;
    }

    /** Première couche proposée pour ce corps. */
    static int first(int who) {
        return who >= Body.CAT && coat == HIDDEN ? 1 : 0;
    }


    final Body body;
    volatile int stage;
    final boolean[] system = new boolean[Body.SYSTEMS];
    final Set<Integer> hidden = new HashSet<>();
    Set<Integer> isolated;
    /** Un système entier est isolé : le squelette reste en transparence pour se repérer. */
    private boolean wholeSystem;
    volatile int selected = -1;
    /** Coupe : axe (0 aucun, 1 gauche-droite, 2 haut-bas, 3 avant-arrière), position 0..1, côté gardé. */
    volatile int cutAxis;
    volatile float cutPos = 0.5f;
    volatile boolean cutFlip;

    final float[] vis, target, ghost, ghostTarget;
    private volatile boolean dirty = true;
    private static final Pattern CAGE = Pattern.compile("[Rr]ib$|[Cc]ostal|sternum|Xiphoid|Clavicle|Scapula|Frontal bone|Parietal|Occipital bone|Temporal bone|Hip bone|Sphenoid|Ethmoid|Maxilla|Mandible|Zygom|Nasal bone"),
            GREAT = Pattern.compile("[Aa]trium|[Vv]entricle$|leaflet|papillary|^(Ascending|Descending|Abdominal|Thoracic) (part of )?aorta|[Aa]orta|[Vv]ena cava|[Pp]ulmonary trunk|(Left|Right) pulmonary|coronary"),
            // Cartilages du nez et du larynx : absents d'un squelette, où il ne reste que l'os
            SOFT = Pattern.compile("nasal septal cartilage|Nasal septal cartilage|alar cartilage|(Thyroid|Cricoid|Arytenoid|Corniculate) cartilage|Quadrangular membrane|cricothyroid lig|thyrohyoid lig|Cricopharyngeal lig"),
            COVER = Pattern.compile("omentum|Pleura|epiploic|Mesocolon|kidney_capsule"), BREAST = Pattern.compile("^HRA:(fat|areol|nipple|mammary|main_|suspensory_ligaments)"),
            CENTRAL = Pattern.compile("[Nn]erve|branch|plexus|[Tt]runk|[Rr]oot|division|cord of|ganglion|Ganglia|[Cc]horda");
    private final boolean[] cage, great, cover, breast, central, soft;

    Model(Body b) {
        body = b;
        int n = b.parts.length;
        vis = new float[n];
        target = new float[n];
        ghost = new float[n];
        ghostTarget = new float[n];
        cage = new boolean[n];
        great = new boolean[n];
        cover = new boolean[n];
        breast = new boolean[n];
        central = new boolean[n];
        soft = new boolean[n];
        java.util.Arrays.fill(system, true);
        for (Body.Part p : b.parts) {
            int i = p.index;
            if (p.flags >= 0) {
                cage[i] = (p.flags & Body.CAGE) != 0;
                great[i] = (p.flags & Body.GREAT) != 0;
                cover[i] = (p.flags & Body.COVER) != 0;
                central[i] = (p.flags & Body.CENTRAL) != 0;
                continue;
            }
            cage[i] = CAGE.matcher(p.key).find();
            great[i] = GREAT.matcher(p.key).find();
            soft[i] = SOFT.matcher(p.key).find();
            cover[i] = COVER.matcher(p.key).find();
            breast[i] = BREAST.matcher(p.key).find();
            central[i] = !CENTRAL.matcher(p.key).find();
        }
    }

    void touch() {
        dirty = true;
    }

    private boolean organ(int s) {
        return s == Body.DIGEST || s == Body.BREATH || s == Body.URINE || s == Body.REPRO || s == Body.ENDO || s == Body.LYMPH;
    }

    private boolean skin(Body.Part p) {
        return body.animal() ? p.sys == Body.SKIN : p.tex > 0 || p.key.equals("HRA:skin");
    }

    /** 0 caché, 1 montré, 2 translucide. */
    private int state(Body.Part p) {
        int i = p.index;
        if (isolated != null) return isolated.contains(i) ? 1 : p.sys == Body.BONE && (wholeSystem || isolated.size() < 60) ? 2 : 0;
        if (hidden.contains(i) || !system[p.sys]) return i == selected && !hidden.contains(i) ? 1 : 0;
        if (i == selected) return 1;
        boolean cut = cutAxis != 0;
        if (p.flags > 0) {
            if (p.sys == Body.SKIN && (p.flags & Body.KEEP) != 0) return 1;                      // griffes
            if ((p.flags & Body.OUTSIDE) != 0 && stage < 5) return 1;                           // yeux, truffe
        }
        // Moustaches et cils manquent aux chats nus
        if (p.kind == Look.HAIR && body.race != null && body.race.fur < 0.05f) return 0;
        switch (stage) {
            case 0:
                if (!body.animal() || coat == SHOWN) return skin(p) || cut ? 1 : 0;
                // Peau transparente : la silhouette par-dessus les muscles
            case 1:
                if (ear(p)) return 1;
                if (skin(p)) return stage == 0 && p.kind == Look.FUR ? 2 : stage == 0 && p.kind == Look.HIDE ? 1 : 0;
                return p.sys == Body.SKIN || p.sys == Body.MUSCLE || p.sys == Body.BONE || p.sys == Body.JOINT || p.sys == Body.VESSEL || cut ? 1 : 0;
            case 2:
            case 3:
            case 4:
                if (p.sys == Body.SKIN) return 0;
                if (p.sys == Body.MUSCLE) return p.layer >= stage ? 1 : 0;
                return organ(p.sys) && !cut && stage < 4 ? 0 : 1;
            case 5:
                return p.sys == Body.SKIN || p.sys == Body.MUSCLE ? 0 : 1;
            case 6:
                if (p.sys == Body.SKIN || p.sys == Body.MUSCLE || p.sys == Body.JOINT) return 0;
                if (p.sys == Body.BONE) return cage[i] ? 2 : 1;
                if (p.sys == Body.VESSEL) return great[i] ? 1 : 0;
                if (p.sys == Body.NERVE) return central[i] ? 1 : 0;
                return cover[i] ? 0 : 1;
            default:
                return (p.sys == Body.BONE || p.sys == Body.JOINT) && !soft[i] ? 1 : 0;
        }
    }

    /** Avance les fondus ; vrai si quelque chose a changé. */
    boolean update(float dt) {
        if (stage < first(body.who)) {
            stage = first(body.who);
            dirty = true;
        }
        if (dirty) {
            dirty = false;
            synchronized (this) {
                for (Body.Part p : body.parts) {
                    int s = state(p);
                    target[p.index] = s == 1 ? 1 : 0;
                    ghostTarget[p.index] = s == 2 ? 1 : 0;
                }
            }
        }
        boolean moved = false;
        float k = dt * 2.6f;
        for (int i = 0; i < vis.length; i++) {
            float a = vis[i], b = target[i];
            if (a != b) {
                vis[i] = a < b ? Math.min(b, a + k) : Math.max(b, a - k);
                moved = true;
            }
            a = ghost[i];
            b = ghostTarget[i];
            if (a != b) {
                ghost[i] = a < b ? Math.min(b, a + k) : Math.max(b, a - k);
                moved = true;
            }
        }
        return moved;
    }

    synchronized void isolate(Set<Integer> s) {
        isolated = s;
        wholeSystem = false;
        dirty = true;
    }

    /** Organes d'un autre système qui produisent aussi des hormones : pancréas, ovaires, testicules. */
    private static final Pattern GLAND = Pattern.compile("^Pancreas$|_of_pancreas$|_ovary$|^Testis$|^CH(AT|IEN):(3267|3803)$");

    /** Pavillon de l'oreille : gardé « Sous la peau », il fait partie de la silhouette de la race. */
    private static boolean ear(Body.Part p) {
        return p.key.equals("CHAT:540") || p.key.equals("CHIEN:peau Région auriculaire");
    }

    /** Peau et poils, par opposition aux griffes. */
    static boolean furry(Body.Part p) {
        return p.sys == Body.SKIN && (p.flags & Body.KEEP) == 0;
    }

    synchronized void isolateSystem(int k) {
        Set<Integer> only = new HashSet<>();
        for (Body.Part p : body.parts) if (body.animal() && coat != SHOWN && furry(p)) continue;
        else if (p.sys == k || k == Body.ENDO && GLAND.matcher(p.key).find()) only.add(p.index);
        isolated = only;
        wholeSystem = true;
        dirty = true;
    }

    synchronized void hide(int i) {
        hidden.add(i);
        if (selected == i) selected = -1;
        dirty = true;
    }

    synchronized void showAll() {
        hidden.clear();
        isolated = null;
        java.util.Arrays.fill(system, true);
        dirty = true;
    }

    void select(int i) {
        selected = i;
        dirty = true;
    }

    /** Étape la plus haute où la structure se voit (pour l'amener à l'écran depuis la recherche). */
    int stageFor(Body.Part p) {
        if (skin(p)) return 0;
        if (p.sys == Body.SKIN) return 1;
        if (p.sys == Body.MUSCLE) return Math.max(1, p.layer);
        if (p.sys == Body.BONE || p.sys == Body.JOINT) return soft[p.index] ? 5 : LAST;
        if (organ(p.sys) || great[p.index] || p.sys == Body.NERVE && central[p.index]) return cover[p.index] ? 5 : 6;
        return 5;
    }

    /** Plan de coupe (normale, distance), ou null. Garde le côté dot(n, p) <= d. */
    float[] plane() {
        int a = cutAxis;
        if (a == 0) return null;
        float s = cutFlip ? -1 : 1;
        float[] lo = {-0.5f, 0, -0.2f}, hi = {0.5f, 1.75f, 0.2f};
        if (a == 1) {
            lo[0] = -0.3f;
            hi[0] = 0.3f;
        }
        if (body.animal()) {
            // La queue, déportée sur le côté, ne compte pas
            lo = new float[]{-0.2f * body.race.size, 0, body.lo[2]};
            hi = new float[]{0.2f * body.race.size, body.hi[1], body.hi[2]};
        }
        float[] n = {0, 0, 0, 0};
        n[a - 1] = s;
        n[3] = s * (lo[a - 1] + (hi[a - 1] - lo[a - 1]) * cutPos);
        return n;
    }

    /** Structure touchée par un rayon (repère du corps), ou -1. */
    int pick(float[] o, float[] d) {
        float best = 1e9f;
        int hit = -1;
        float[] pl = plane(), a = new float[3], b = new float[3], c = new float[3];
        for (Body.Part p : body.parts) {
            if (target[p.index] < 0.5f) continue;
            float t0 = 0, t1 = best;
            for (int k = 0; k < 3 && t0 <= t1; k++) {
                float inv = 1 / (Math.abs(d[k]) < 1e-9f ? 1e-9f : d[k]), u = (p.lo[k] - 0.002f - o[k]) * inv, v = (p.hi[k] + 0.002f - o[k]) * inv;
                t0 = Math.max(t0, Math.min(u, v));
                t1 = Math.min(t1, Math.max(u, v));
            }
            if (t0 > t1) continue;
            for (int t = 0; t < p.tn; t++) {
                int i = p.i0 + t * 3;
                body.vertex(p, body.indices.get(i), a);
                body.vertex(p, body.indices.get(i + 1), b);
                body.vertex(p, body.indices.get(i + 2), c);
                float e1x = b[0] - a[0], e1y = b[1] - a[1], e1z = b[2] - a[2], e2x = c[0] - a[0], e2y = c[1] - a[1], e2z = c[2] - a[2];
                float px = d[1] * e2z - d[2] * e2y, py = d[2] * e2x - d[0] * e2z, pz = d[0] * e2y - d[1] * e2x, det = e1x * px + e1y * py + e1z * pz;
                if (Math.abs(det) < 1e-14f) continue;
                float f = 1 / det, sx = o[0] - a[0], sy = o[1] - a[1], sz = o[2] - a[2], u = f * (sx * px + sy * py + sz * pz);
                if (u < 0 || u > 1) continue;
                float qx = sy * e1z - sz * e1y, qy = sz * e1x - sx * e1z, qz = sx * e1y - sy * e1x, v = f * (d[0] * qx + d[1] * qy + d[2] * qz);
                if (v < 0 || u + v > 1) continue;
                float w = f * (e2x * qx + e2y * qy + e2z * qz);
                if (w <= 0.0005f || w >= best) continue;
                if (pl != null && pl[0] * (o[0] + d[0] * w) + pl[1] * (o[1] + d[1] * w) + pl[2] * (o[2] + d[2] * w) > pl[3]) continue;
                best = w;
                hit = p.index;
            }
        }
        return hit;
    }
}
