package org.opengvr.exo;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Règles du jeu, sans aucune dépendance à Android : ennemis articulés, tirs, combinaison, score.
 * Repère : joueur à l'origine (yeux), y vers le haut, -z devant, mètres et secondes.
 */
class Sim {
    // Ennemis
    static final int SCOUT = 0, BASTION = 1, LANCER = 2, HOUND = 3, WASP = 4, URCHIN = 5, WEAVER = 6, MORTAR = 7,
            COLOSSUS = 8, MATRIARCH = 9, ARCHON = 10, CHOIR = 11, TYPES = 12;
    static final String[] NAMES = {"Éclaireur", "Bastion", "Lancier", "Traqueur", "Frelon", "Oursin", "Tisseur", "Mortier",
            "Colosse", "Matriarche", "Archonte", "Le Chœur"};
    static final float[] HP = {92, 250, 105, 82, 58, 34, 120, 150, 4600, 6200, 6400, 9500};
    static final int[] SCORE = {100, 300, 220, 160, 120, 80, 260, 240, 5000, 5000, 5000, 9000};
    static final int[] TINT = {0xFFA020, 0xFF3018, 0xA050FF, 0xFF2E88, 0x30E0FF, 0xFF6010, 0x40FF90, 0xFFD030, 0xFF3018, 0x30E0FF, 0xFF2E88, 0xFFE0B0};

    // États
    static final int EMERGE = 0, MOVE = 1, AIM = 2, FIRE = 3, REST = 4, STAGGER = 5, LEAP = 6, HELD = 7, DEAD = 8;

    // Effets signalés à l'affichage et au son
    static final int FX_SHOT = 0, FX_HIT = 1, FX_CRIT = 2, FX_ARMOR = 3, FX_PART = 4, FX_KILL = 5, FX_BOOM = 6, FX_ESHOT = 7,
            FX_HURT = 8, FX_SHIELD_BREAK = 9, FX_SHIELD_FULL = 10, FX_RELOAD = 11, FX_RELOADED = 12, FX_PERFECT = 13, FX_EMPTY = 14,
            FX_CATCH = 15, FX_THROW = 16, FX_OVERDRIVE = 17, FX_OVERDRIVE_END = 18, FX_SALVO = 19, FX_RIFT = 20, FX_RIFT_CLOSE = 21,
            FX_CHARGE = 22, FX_BEAM = 23, FX_LEAP = 24, FX_STEP = 25, FX_PICKUP = 26, FX_COMBO = 27, FX_INTERCEPT = 28, FX_BOSS = 29,
            FX_WAVE = 30, FX_CLEAR = 31, FX_DEAD = 32, FX_GRAZE = 33, FX_WALL = 34, FX_SWAP = 35, FX_ARC = 36, FX_TARGETED = 37,
            FX_BOSS_PHASE = 38, FX_NEED_RELOAD = 39, FX_STAR = 40, FX_LAND = 41;

    interface Out {
        void fx(int id, float x, float y, float z, float power);

        /** Texte flottant dans la scène. */
        void text(String t, float x, float y, float z, int rgb, float size);

        /** Annonce de l'opératrice (clé de Script). */
        void say(String line, boolean urgent);
    }

    class Enemy {
        int type, state, seed;
        Rig rig;
        float x, y, z, yaw, hp, maxHp, t, stateLen, walk, speedNow;
        float vx, vy, vz;
        float tx, ty, tz;             // point visé (déplacement)
        float flash, aim, appear, lean, recoil, shieldBy, hurtX, hurtZ, wobble;
        int shots, phase, attack;
        float cool, special;
        boolean onScreen, attacker, boss, stunned;
        float[] partHp;
        boolean[] partOff;
        final float[][] rot = new float[Rig.MAX_BONES][3], off = new float[Rig.MAX_BONES][3];
        final float[] boneScale = new float[Rig.MAX_BONES];
        final float[][] world = new float[Rig.MAX_BONES][16];
        float size = 1, dissolve;
        int combo;                    // coups reçus d'affilée (chancellement)
        float beamX, beamY, beamZ;
        float dist;
        boolean marked;

        boolean off(String part) {
            for (int i = 0; i < rig.parts.size(); i++) if (partOff[i] && rig.parts.get(i).name.equals(part)) return true;
            return false;
        }

        boolean alive() {
            return state != DEAD;
        }

        float cy() {
            return y + (rig.rest > 0 ? rig.height * size * 0.55f : 0);
        }
    }

    static class Shot {
        static final int BOLT = 0, SMALL = 1, SHELL = 2, MISSILE = 3, ORB = 4;
        int kind;
        float x, y, z, vx, vy, vz, r, dmg, life, age;
        boolean caught, thrown, warned, grazed;
        float orbit;
        Enemy target;
        int color;
    }

    static class Round {          // projectile du joueur
        float x, y, z, vx, vy, vz, dmg, splash, life;
        boolean missile;
        Enemy target;
        float px, py, pz;
    }

    static class Debris {
        Rig rig;
        int bone;
        float x, y, z, vx, vy, vz, ax, ay, az, wx, wy, wz, life, size;
        boolean caught, thrown;
        float orbit;
        Enemy target;
        int tint, type;
        float r = 0.15f;
    }

    static class Rift {
        float x, y, z, age, life, size, close;
        int color;
        // Mission « fermer » : ancres à détruire
        int anchors;
        float[] ax = new float[3], ay = new float[3], az = new float[3], ahp = new float[3];
        boolean permanent;
    }

    static class Pickup {
        int kind;                  // 0 coque, 1 surcharge, 2 salve, 3 fragments
        float x, y, z, age;
    }

    static class Trace {          // tir instantané à dessiner
        float x0, y0, z0, x1, y1, z1, age, life, width;
        int color, kind;           // 0 balle, 1 rail, 2 arc, 3 rayon ennemi
    }

    static class Beacon {
        float x, y, z, hp, max, flash;
    }

    // --- Réglages d'une partie ---

    static class Config {
        int difficulty = 1;            // 0 découverte .. 3 légende
        float floor = -1.6f;
        float arc = 180;               // demi-angle d'apparition (degrés) : 180 = tout autour
        float assist = 1;              // aide à la visée 0..2
        float window = 33;             // demi-largeur de la vitre (pour savoir ce qui est hors champ)
        boolean adaptive = true;
        int[] loadout = {0, 1, 2};
        int[][] up = new int[Weapons.COUNT][3];
        int[] suit = new int[6];
        long seed = 1;
        float speedMod = 1, dmgMod = 1, countMod = 1, hpMod = 1;
        boolean critOnly, noShield, ar;
    }

    static final String[] DIFF = {"Découverte", "Normal", "Vétéran", "Légende"};
    private static final float[] D_DMG = {0.6f, 1.3f, 1.8f, 2.4f}, D_TELE = {1.5f, 1.05f, 0.82f, 0.62f}, D_SPEED = {0.72f, 1, 1.18f, 1.36f},
            D_HP = {0.75f, 1, 1.18f, 1.35f}, D_SCORE = {0.7f, 1, 1.4f, 2f};
    private static final int[] D_TOKENS = {1, 3, 4, 6};

    final Config cfg;
    final Out out;
    final Random rnd;
    final List<Enemy> enemies = new ArrayList<>();
    final List<Shot> shots = new ArrayList<>();
    final List<Round> rounds = new ArrayList<>();
    final List<Debris> debris = new ArrayList<>();
    final List<Rift> rifts = new ArrayList<>();
    final List<Pickup> pickups = new ArrayList<>();
    final List<Trace> traces = new ArrayList<>();
    Beacon beacon;
    private static Rig[] rigs;
    /** Variantes féminines des humanoïdes (éclaireur, bastion, lancier, archonte), null pour les autres. */
    private static Rig[] rigsF;

    // Joueur
    float shield, shieldMax, hull, hullMax, shieldWait;
    float leanX, leanY;                 // déplacement latéral de la combinaison (m)
    final float[] head = {1, 0, 0, 0, 1, 0, 0, 0, 1};    // rotation tête -> monde (3x3 lignes)
    final float[] handPos = new float[3], aimDir = {0, 0, -1};
    final float[] aimPoint = new float[3];
    boolean trigger, gauntlet, gazeAim;
    private boolean triggerWas, gauntletWas;
    Enemy aimed;
    boolean aimedCrit;
    float hitMark, killMark, critMark;
    float hurtFlash;
    final float[][] hurtDirs = new float[4][3];         // x, z (monde), intensité
    private int hurtNext;

    int slot;
    final int[] ammo = new int[Weapons.COUNT];
    float cool, reload, reloadLen, swap, charge, heat, recoil, bonusMag, muzzle;
    boolean reloadTried, overheated;
    float gauntletE = 1, overdriveE = 0, salvoE = 0, overdrive, salvoLeft, salvoT;
    float timeScale = 1, hitStop;

    // Score
    long score;
    int combo, bestCombo, kills, crits, shotsFired, shotsHit, partsOff, returned, perfects, reboots, intercepts, hitsTaken, maxMulti;
    float comboT, time, damageTaken, lastKillT;
    /** Ennemis détruits par type (pour le bestiaire). */
    final int[] killsBy = new int[TYPES];
    int multi;
    float adapt = 1;
    boolean over;

    Sim(Config c, Out o) {
        cfg = c;
        out = o;
        rnd = new Random(c.seed);
        if (rigs == null) {
            rigsF = new Rig[TYPES];
            rigsF[SCOUT] = Android.build(0, true);
            rigsF[BASTION] = Android.build(1, true);
            rigsF[LANCER] = Android.build(2, true);
            rigsF[ARCHON] = Android.build(3, true);
            rigs = new Rig[]{Android.build(0, false), Android.build(1, false), Android.build(2, false), Models.hound(), Models.wasp(),
                    Models.urchin(), Models.weaver(), Models.mortar(), Models.colossus(), Models.matriarch(), Android.build(3, false), Models.choir()};
        }
        shieldMax = c.noShield ? 1 : 50 * (1 + 0.2f * c.suit[0]);
        shield = shieldMax;
        hullMax = 100 * (1 + 0.2f * c.suit[1]);
        hull = hullMax;
        for (int i = 0; i < Weapons.COUNT; i++) ammo[i] = mag(i);
    }

    static Rig rig(int type) {
        return rigs[type];
    }

    /** Modèle féminin de ce type, ou null. */
    static Rig rigF(int type) {
        return rigsF[type];
    }

    static synchronized void ensureRigs() {
        if (rigs == null) new Sim(new Config(), new Out() {
            public void fx(int id, float x, float y, float z, float power) {
            }

            public void text(String t, float x, float y, float z, int rgb, float size) {
            }

            public void say(String line, boolean urgent) {
            }
        });
    }

    // --- Arme en main ---

    int weapon() {
        return cfg.loadout[slot];
    }

    int mag(int w) {
        return Math.round(Weapons.ALL[w].mag * (1 + 0.22f * cfg.up[w][1]));
    }

    float reloadTime(int w) {
        return Weapons.ALL[w].reload * (1 - 0.13f * cfg.up[w][2]);
    }

    void nextWeapon(int dir) {
        if (reload > 0) reload = 0;
        int n = cfg.loadout.length;
        slot = ((slot + dir) % n + n) % n;
        swap = 0.28f;
        charge = 0;
        out.fx(FX_SWAP, handPos[0], handPos[1], handPos[2], weapon());
        if (ammo[weapon()] <= 0) startReload();
    }

    void startReload() {
        int w = weapon();
        if (reload > 0 || ammo[w] >= mag(w)) return;
        reloadLen = reloadTime(w);
        reload = reloadLen;
        reloadTried = false;
        charge = 0;
        out.fx(FX_RELOAD, handPos[0], handPos[1], handPos[2], reloadLen);
    }

    /** Fenêtre de la recharge parfaite (fractions du temps de recharge). */
    static final float PERFECT_A = 0.46f, PERFECT_B = 0.62f;

    float reloadProgress() {
        return reload > 0 ? 1 - reload / reloadLen : 0;
    }

    private void weaponUpdate(float dt) {
        int w = weapon();
        Weapons.Def d = Weapons.ALL[w];
        cool -= dt;
        swap = Math.max(0, swap - dt);
        recoil = Math.max(0, recoil - dt * 6);
        muzzle = Math.max(0, muzzle - dt * 14);
        boolean press = trigger && !triggerWas;
        if (reload > 0) {
            float p = reloadProgress();
            if (press && !reloadTried && p > 0.15f) {
                reloadTried = true;
                if (p >= PERFECT_A && p <= PERFECT_B) {
                    reload = 0;
                    ammo[w] = mag(w);
                    bonusMag = 1.25f;
                    perfects++;
                    out.fx(FX_PERFECT, handPos[0], handPos[1], handPos[2], 1);
                    overdriveE = Math.min(1, overdriveE + 0.04f);
                    cool = 0.12f;
                    return;
                }
                reload += 0.35f;
                reloadLen += 0.35f;
            }
            reload -= dt;
            if (reload <= 0) {
                reload = 0;
                ammo[w] = mag(w);
                bonusMag = 1;
                heat = 0;
                overheated = false;
                out.fx(FX_RELOADED, handPos[0], handPos[1], handPos[2], 1);
            }
            return;
        }
        if (swap > 0) return;
        float rate = d.rate * (1 + 0.06f * cfg.up[w][1]);
        if (w == Weapons.NEEDLE) {
            if (trigger) {
                if (charge == 0) out.fx(FX_CHARGE, handPos[0], handPos[1], handPos[2], 0);
                charge = Math.min(1, charge + dt / (0.85f - 0.1f * cfg.up[w][2]));
            } else if (charge > 0) {
                if (cool <= 0 && charge > 0.12f) {
                    fire(w, d, 1 + 2.1f * charge * charge);
                    cool = 1 / rate;
                }
                charge = 0;
            }
        } else if (trigger && cool <= 0) {
            fire(w, d, 1);
            cool = 1 / rate;
        }
        if (ammo[w] <= 0 && reload <= 0) startReload();
    }

    private final float[] dirTmp = new float[3];

    private void fire(int w, Weapons.Def d, float power) {
        ammo[w]--;
        recoil = 1;
        muzzle = 1;
        float dmg = d.dmg * power * (1 + 0.18f * cfg.up[w][0]) * (bonusMag > 1 ? bonusMag : 1);
        out.fx(FX_SHOT, muzzlePos[0], muzzlePos[1], muzzlePos[2], w + Math.min(0.99f, (power - 1) / 2.2f));
        shotsFired++;
        if (d.speed > 0) {
            Round r = new Round();
            r.x = muzzlePos[0];
            r.y = muzzlePos[1];
            r.z = muzzlePos[2];
            float tx = aimPoint[0] - r.x, ty = aimPoint[1] - r.y, tz = aimPoint[2] - r.z, l = M4.len(tx, ty, tz);
            r.vx = tx / l * d.speed;
            r.vy = ty / l * d.speed;
            r.vz = tz / l * d.speed;
            r.dmg = dmg;
            r.splash = d.splash;
            r.life = 3;
            rounds.add(r);
            return;
        }
        if (w == Weapons.ARC) {
            arc(dmg);
            return;
        }
        boolean any = false;
        float spread = d.spread * (1 - 0.2f * cfg.up[w][2]) + (w == Weapons.BURST ? Math.min(1.2f, recoil) * 0.5f : 0);
        for (int i = 0; i < d.pellets; i++) {
            float[] v = dirTmp;
            v[0] = aimPoint[0] - muzzlePos[0];
            v[1] = aimPoint[1] - muzzlePos[1];
            v[2] = aimPoint[2] - muzzlePos[2];
            M4.norm(v);
            if (spread > 0) {
                float s = (float) Math.tan(Math.toRadians(spread));
                v[0] += rnd.nextGaussian() * s * 0.5f;
                v[1] += rnd.nextGaussian() * s * 0.5f;
                v[2] += rnd.nextGaussian() * s * 0.5f;
                M4.norm(v);
            }
            any |= hitscan(v, dmg, w == Weapons.NEEDLE, w, i);
        }
        if (any) shotsHit++;
    }

    final float[] muzzlePos = new float[3];

    // --- Visée ---

    static class RayHit {
        Enemy e;
        int part = -1, bone;
        float t;
        Shot shot;
        Rift rift;
        int anchor;
    }

    private final float[] p = new float[3];

    private boolean solid(Enemy e) {
        return e.alive() && !(e.state == EMERGE && e.appear < 0.45f);
    }

    RayHit cast(float ox, float oy, float oz, float[] d, Enemy skip, float fat) {
        RayHit best = null;
        for (Enemy e : enemies) {
            if (e == skip || !solid(e)) continue;
            float cx = e.x - ox, cy = e.cy() - oy, cz = e.z - oz, b = cx * d[0] + cy * d[1] + cz * d[2];
            float R = Math.max(e.rig.radius, e.rig.height * 0.65f) * e.size * 1.25f;
            if (b < -R || cx * cx + cy * cy + cz * cz - b * b > R * R) continue;
            for (Rig.Hit h : e.rig.hits) {
                if (e.partOff[h.part] || e.boneScale[h.bone] < 0.01f) continue;
                M4.point(e.world[h.bone], h.x, h.y, h.z, p);
                float r = h.r * e.size + fat, px = p[0] - ox, py = p[1] - oy, pz = p[2] - oz;
                float t = px * d[0] + py * d[1] + pz * d[2], q = px * px + py * py + pz * pz - t * t;
                if (t < 0 || q > r * r) continue;
                float hitT = t - (float) Math.sqrt(r * r - q);
                if (best == null || hitT < best.t) {
                    if (best == null) best = new RayHit();
                    best.e = e;
                    best.part = h.part;
                    best.bone = h.bone;
                    best.t = Math.max(0.05f, hitT);
                    best.shot = null;
                    best.rift = null;
                }
            }
        }
        for (Shot s : shots) {
            if (s.caught || s.thrown) continue;
            float px = s.x - ox, py = s.y - oy, pz = s.z - oz, t = px * d[0] + py * d[1] + pz * d[2];
            float r = s.r + 0.1f + fat;
            if (t > 0.6f && px * px + py * py + pz * pz - t * t < r * r && (best == null || t < best.t)) {
                if (best == null) best = new RayHit();
                best.e = null;
                best.rift = null;
                best.shot = s;
                best.t = t;
            }
        }
        for (Rift f : rifts) {
            for (int i = 0; i < f.anchors; i++) {
                if (f.ahp[i] <= 0) continue;
                float px = f.ax[i] - ox, py = f.ay[i] - oy, pz = f.az[i] - oz, t = px * d[0] + py * d[1] + pz * d[2];
                float r = 0.24f + fat;
                if (t > 0 && px * px + py * py + pz * pz - t * t < r * r && (best == null || t < best.t)) {
                    if (best == null) best = new RayHit();
                    best.e = null;
                    best.shot = null;
                    best.rift = f;
                    best.anchor = i;
                    best.t = t;
                }
            }
        }
        return best;
    }

    /** Distance au sol le long d'un rayon (ou 60 m). */
    private float floorT(float oy, float dy) {
        return dy < -0.01f ? Math.min(60, (cfg.floor - oy) / dy) : 60;
    }

    /** Point visé : rayon de la manette (ou du regard), attiré vers la cible la plus proche selon l'aide à la visée. */
    private void updateAim() {
        float[] d = aimDir;
        RayHit h = cast(handPos[0], handPos[1], handPos[2], d, null, 0);
        float assist = cfg.assist * (gazeAim ? 1.25f : 1);
        if (h == null && assist > 0) {
            float best = (float) Math.toRadians(2.1f * assist);
            float bx = 0, by = 0, bz = 0;
            for (Enemy e : enemies) {
                if (!solid(e)) continue;
                for (Rig.Hit k : e.rig.hits) {
                    if (e.partOff[k.part]) continue;
                    M4.point(e.world[k.bone], k.x, k.y, k.z, p);
                    float px = p[0] - handPos[0], py = p[1] - handPos[1], pz = p[2] - handPos[2], l = M4.len(px, py, pz);
                    float c = (px * d[0] + py * d[1] + pz * d[2]) / l;
                    if (c < 0.9f) continue;
                    float a = (float) Math.acos(Math.min(1, c)) - k.r * e.size / l;
                    if (e.rig.parts.get(k.part).armor) a += 0.02f;
                    if (a < best) {
                        best = a;
                        bx = px / l;
                        by = py / l;
                        bz = pz / l;
                    }
                }
            }
            if (bx != 0 || bz != 0 || by != 0) {
                dirTmp[0] = bx;
                dirTmp[1] = by;
                dirTmp[2] = bz;
                h = cast(handPos[0], handPos[1], handPos[2], dirTmp, null, 0.01f);
                if (h != null) d = dirTmp;
            }
        }
        float t = h != null ? h.t : floorT(handPos[1], d[1]);
        aimPoint[0] = handPos[0] + d[0] * t;
        aimPoint[1] = handPos[1] + d[1] * t;
        aimPoint[2] = handPos[2] + d[2] * t;
        aimed = h != null ? h.e : null;
        aimedCrit = h != null && h.e != null && h.e.rig.parts.get(h.part).crit;
    }

    private void trace(float x0, float y0, float z0, float x1, float y1, float z1, int color, int kind, float life, float width) {
        if (traces.size() > 70) traces.remove(0);
        Trace t = new Trace();
        t.x0 = x0;
        t.y0 = y0;
        t.z0 = z0;
        t.x1 = x1;
        t.y1 = y1;
        t.z1 = z1;
        t.color = color;
        t.kind = kind;
        t.life = life;
        t.width = width;
        traces.add(t);
    }

    private boolean hitscan(float[] v, float dmg, boolean pierce, int w, int pellet) {
        float ox = muzzlePos[0], oy = muzzlePos[1], oz = muzzlePos[2];
        Enemy skip = null;
        boolean any = false;
        float endT = 60;
        int through = 0;
        for (int k = 0; k < (pierce ? 6 : 1); k++) {
            RayHit h = cast(ox, oy, oz, v, skip, w == Weapons.DUO ? 0.015f : 0);
            if (h == null) break;
            endT = h.t;
            float x = ox + v[0] * h.t, y = oy + v[1] * h.t, z = oz + v[2] * h.t;
            if (h.shot != null) {
                intercept(h.shot);
                any = true;
                if (!pierce) break;
                ox = x + v[0] * 0.3f;
                oy = y + v[1] * 0.3f;
                oz = z + v[2] * 0.3f;
                continue;
            }
            if (h.rift != null) {
                hitAnchor(h.rift, h.anchor, dmg);
                any = true;
                if (!pierce) break;
            } else {
                float dist = M4.len(h.e.x, h.e.y, h.e.z);
                float fall = w == Weapons.THUNDER ? M4.clamp(1.45f - dist * 0.11f, 0.35f, 1.3f) : 1;
                damage(h.e, h.part, dmg * fall, x, y, z, v, w == Weapons.THUNDER ? 0.35f : w == Weapons.NEEDLE ? 0.9f : 0.12f, w);
                any = true;
                through++;
                skip = h.e;
            }
            if (!pierce) break;
            ox = x + v[0] * 0.05f;
            oy = y + v[1] * 0.05f;
            oz = z + v[2] * 0.05f;
            endT = 60;
        }
        if (through >= 2) {
            style("ENFILADE x" + through, 150 * through, aimPoint[0], aimPoint[1] + 0.3f, aimPoint[2]);
        }
        if (!any) {
            endT = floorT(oy, v[1]);
            if (endT < 60) out.fx(FX_WALL, ox + v[0] * endT, cfg.floor, oz + v[2] * endT, 0.4f);
        }
        if (pellet < 6) {
            trace(muzzlePos[0], muzzlePos[1], muzzlePos[2], ox + v[0] * endT, oy + v[1] * endT, oz + v[2] * endT, Weapons.ALL[w].color,
                    pierce ? 1 : 0, pierce ? 0.45f : 0.09f, pierce ? 0.05f : 0.018f);
        }
        return any;
    }

    private void arc(float dmg) {
        float x = muzzlePos[0], y = muzzlePos[1], z = muzzlePos[2];
        Enemy cur = aimed;
        if (cur == null) {
            float best = 0.93f;
            for (Enemy e : enemies) {
                if (!solid(e)) continue;
                float px = e.x - x, py = e.cy() - y, pz = e.z - z, l = M4.len(px, py, pz);
                float c = (px * aimDir[0] + py * aimDir[1] + pz * aimDir[2]) / l;
                if (l < 13 && c > best) {
                    best = c;
                    cur = e;
                }
            }
        }
        if (cur == null || M4.len(cur.x - x, cur.y - y, cur.z - z) > 14) {
            trace(x, y, z, x + aimDir[0] * 4, y + aimDir[1] * 4, z + aimDir[2] * 4, 0x90B0FF, 2, 0.07f, 0.02f);
            return;
        }
        shotsHit++;
        List<Enemy> done = new ArrayList<>();
        float k = 1;
        for (int i = 0; i < 4 && cur != null; i++) {
            float ex = cur.x, ey = cur.cy(), ez = cur.z;
            trace(x, y, z, ex, ey, ez, 0x90B0FF, 2, 0.08f, 0.03f * k);
            damage(cur, bodyPart(cur), dmg * k, ex, ey, ez, aimDir, 0.05f, Weapons.ARC);
            done.add(cur);
            x = ex;
            y = ey;
            z = ez;
            k *= 0.75f;
            Enemy nx = null;
            float bd = 4.2f;
            for (Enemy e : enemies) {
                if (!solid(e) || done.contains(e)) continue;
                float l = M4.len(e.x - x, e.cy() - y, e.z - z);
                if (l < bd) {
                    bd = l;
                    nx = e;
                }
            }
            cur = nx;
        }
        out.fx(FX_ARC, x, y, z, 1);
    }

    private int bodyPart(Enemy e) {
        for (int i = 0; i < e.rig.parts.size(); i++) if (!e.rig.parts.get(i).detach && !e.rig.parts.get(i).crit) return i;
        return 0;
    }

    void intercept(Shot s) {
        shots.remove(s);
        intercepts++;
        out.fx(FX_INTERCEPT, s.x, s.y, s.z, s.kind == Shot.SHELL ? 1 : 0.4f);
        style("INTERCEPTION", 60, s.x, s.y, s.z);
        if (s.kind == Shot.SHELL) explode(s.x, s.y, s.z, 1.7f, 60, false);
    }

    private void hitAnchor(Rift f, int i, float dmg) {
        f.ahp[i] -= dmg;
        out.fx(FX_HIT, f.ax[i], f.ay[i], f.az[i], 0.5f);
        hitMark = 1;
        if (f.ahp[i] <= 0) {
            out.fx(FX_BOOM, f.ax[i], f.ay[i], f.az[i], 0.6f);
            style("ANCRE DÉTRUITE", 250, f.ax[i], f.ay[i], f.az[i]);
            boolean left = false;
            for (int k = 0; k < f.anchors; k++) left |= f.ahp[k] > 0;
            if (!left) {
                f.close = 0.01f;
                f.permanent = false;
                out.fx(FX_RIFT_CLOSE, f.x, f.y, f.z, 1);
                explode(f.x, f.y, f.z, 3f, 120, false);
            }
        }
    }

    // --- Dégâts et destruction ---

    void damage(Enemy e, int part, float dmg, float x, float y, float z, float[] dir, float push, int w) {
        if (!e.alive()) return;
        Rig.Part pt = e.rig.parts.get(part);
        float mult = pt.mult;
        if (pt.crit && w == Weapons.DUO) mult *= 1.3f;
        if (pt.armor && w == Weapons.THUNDER) mult = Math.max(mult, 0.45f);
        if (cfg.critOnly && !pt.crit) mult *= 0.15f;
        if (e.shieldBy > 0) {
            mult *= 0.12f;
        }
        // Chefs : blindés tant que leurs pièces vitales tiennent
        if (e.type == CHOIR && pt.crit && pt.name.equals("noyau") && e.phase == 0) mult *= 0.05f;
        float d = dmg * mult;
        e.flash = pt.armor || e.shieldBy > 0 ? 0.35f : 1;
        hitMark = 1;
        if (pt.armor || e.shieldBy > 0) {
            out.fx(FX_ARMOR, x, y, z, Math.min(1, dmg / 60));
        } else if (pt.crit) {
            critMark = 1;
            crits++;
            out.fx(FX_CRIT, x, y, z, Math.min(1, dmg / 60));
        } else {
            out.fx(FX_HIT, x, y, z, Math.min(1, dmg / 60));
        }
        e.hp -= d;
        e.partHp[part] -= dmg * (pt.armor ? (w == Weapons.THUNDER ? 0.9f : 0.5f) : Math.min(1.6f, Math.max(0.8f, mult)));
        salvoE = Math.min(1, salvoE + d * 0.0011f * (1 + 0.15f * cfg.suit[4]));
        if (!e.boss) {
            e.x += dir[0] * push * 0.35f / e.size;
            e.z += dir[2] * push * 0.35f / e.size;
            e.hurtX += dir[0] * push;
            e.hurtZ += dir[2] * push;
        }
        e.combo++;
        e.wobble = Math.min(1, e.wobble + d / e.maxHp * 2.2f);
        if (e.partHp[part] <= 0 && pt.detach && !e.partOff[part]) detach(e, part, dir, w);
        if (e.hp <= 0) {
            kill(e, dir, pt.crit ? "CRITIQUE" : null, w);
            return;
        }
        boolean heavy = push > 0.8f || (w == Weapons.THUNDER && e.combo % 6 == 0);
        if (!e.boss && e.state != EMERGE && e.state != STAGGER && e.state != HELD && (e.wobble > 0.85f || heavy && e.type != BASTION)) {
            setState(e, STAGGER, 0.75f);
            e.wobble = 0;
        }
        if (e.type == LANCER && pt.crit && (e.state == AIM)) {
            setState(e, STAGGER, 1.1f);
            style("AVEUGLÉ", 120, x, y + 0.2f, z);
        }
    }

    private void detach(Enemy e, int part, float[] dir, int w) {
        Rig.Part pt = e.rig.parts.get(part);
        e.partOff[part] = true;
        partsOff++;
        Debris d = new Debris();
        d.rig = e.rig;
        d.bone = pt.bone;
        d.type = e.type;
        d.tint = TINT[e.type];
        float[] m = e.world[pt.bone];
        d.x = m[12];
        d.y = m[13];
        d.z = m[14];
        d.size = e.size;
        d.r = 0.13f * e.size;
        d.vx = dir[0] * 2.2f + (rnd.nextFloat() - 0.5f) * 2;
        d.vy = 2 + rnd.nextFloat() * 1.8f;
        d.vz = dir[2] * 2.2f + (rnd.nextFloat() - 0.5f) * 2;
        d.ay = e.yaw;
        d.wx = (rnd.nextFloat() - 0.5f) * 14;
        d.wy = (rnd.nextFloat() - 0.5f) * 14;
        d.wz = (rnd.nextFloat() - 0.5f) * 14;
        d.life = 9;
        addDebris(d);
        out.fx(FX_PART, d.x, d.y, d.z, e.boss ? 1 : 0.5f);
        score(pt.armor ? 120 : 50);
        if (e.boss) {
            style(pt.name.toUpperCase(java.util.Locale.FRANCE) + " DÉTRUIT", 500, d.x, d.y + 0.3f, d.z);
            e.hp -= e.maxHp * 0.045f;
            salvoE = Math.min(1, salvoE + 0.12f);
            if (e.hp <= 0) e.hp = 1;
        } else if (pt.name.equals("tête")) {
            style("DÉCAPITÉ", 90, d.x, d.y + 0.25f, d.z);
            e.hp -= e.maxHp * 0.45f;
            if (e.hp > 0) setState(e, STAGGER, 1.1f);
        } else if (pt.name.equals("bouclier")) {
            style("BOUCLIER ARRACHÉ", 150, d.x, d.y + 0.25f, d.z);
            setState(e, STAGGER, 1.2f);
        } else if (pt.name.startsWith("jambe") || pt.name.startsWith("patte") || pt.name.equals("rotor") || pt.name.equals("pied")) {
            e.hp -= e.maxHp * 0.12f;
            setState(e, STAGGER, 0.9f);
        } else if (pt.name.equals("bras armé") || pt.name.equals("canon") || pt.name.equals("canons")) {
            style("DÉSARMÉ", 110, d.x, d.y + 0.25f, d.z);
            setState(e, STAGGER, 0.7f);
        }
    }

    private void addDebris(Debris d) {
        if (debris.size() > 46) debris.remove(0);
        debris.add(d);
    }

    void kill(Enemy e, float[] dir, String how, int w) {
        if (!e.alive()) return;
        e.hp = 0;
        float[] c = {e.x, e.cy(), e.z};
        // Tout ce qui tient encore se disperse
        int burst = 0;
        for (int i = 0; i < e.rig.parts.size() && burst < (e.boss ? 14 : 7); i++) {
            Rig.Part pt = e.rig.parts.get(i);
            if (e.partOff[i] || !pt.detach && i > 2) continue;
            burst++;
            Debris d = new Debris();
            d.rig = e.rig;
            d.bone = pt.bone;
            d.type = e.type;
            d.tint = TINT[e.type];
            float[] m = e.world[pt.bone];
            d.x = m[12];
            d.y = m[13];
            d.z = m[14];
            d.size = e.size;
            d.r = 0.13f * e.size;
            float ox = d.x - c[0], oy = d.y - c[1], oz = d.z - c[2];
            d.vx = ox * 6 + dir[0] * 3 + (rnd.nextFloat() - 0.5f) * 2.5f;
            d.vy = oy * 4 + 2.4f + rnd.nextFloat() * 2;
            d.vz = oz * 6 + dir[2] * 3 + (rnd.nextFloat() - 0.5f) * 2.5f;
            d.ay = e.yaw;
            d.wx = (rnd.nextFloat() - 0.5f) * 16;
            d.wy = (rnd.nextFloat() - 0.5f) * 16;
            d.wz = (rnd.nextFloat() - 0.5f) * 16;
            d.life = 5 + rnd.nextFloat() * 5;
            // Une pièce parente (torse, corps) emporte seulement ce qui n'est pas déjà tombé
            addDebris(d);
        }
        e.state = DEAD;
        e.t = 0;
        killMark = 1;
        kills++;
        killsBy[e.type]++;
        combo++;
        bestCombo = Math.max(bestCombo, combo);
        comboT = 4.5f;
        multi = time - lastKillT < 0.75f ? multi + 1 : 1;
        maxMulti = Math.max(maxMulti, multi);
        lastKillT = time;
        overdriveE = Math.min(1, overdriveE + (e.boss ? 1 : 0.055f + 0.01f * multi) * (1 + 0.2f * cfg.suit[3]));
        out.fx(FX_KILL, c[0], c[1], c[2], e.boss ? 3 : e.type == BASTION || e.type == MORTAR ? 1.3f : 1);
        int base = SCORE[e.type];
        score(base);
        String label = null;
        int bonus = 0;
        if (multi >= 2) {
            label = new String[]{"DOUBLÉ", "TRIPLÉ", "QUADRUPLÉ", "CARNAGE"}[Math.min(3, multi - 2)];
            bonus = 100 * multi;
        } else if (how != null) {
            label = how;
            bonus = 60;
        }
        if (e.state == LEAP || e.type == HOUND && e.y > cfg.floor + 0.35f) {
            label = "EN PLEIN VOL";
            bonus += 120;
        }
        if (e.attacker && e.aim > 0.75f) {
            label = "IN EXTREMIS";
            bonus += 90;
        }
        if (bonus > 0) style(label, bonus, c[0], c[1] + 0.45f, c[2]);
        else out.text("+" + Math.round(base * mult()), c[0], c[1] + 0.4f, c[2], 0xFFFFFF, 0.8f);
        if (combo % 10 == 0) out.fx(FX_COMBO, c[0], c[1], c[2], combo);
        if (e.type == URCHIN) explode(e.x, e.y, e.z, 2f, 85, true);
        if (e.type == MORTAR) explode(e.x, e.cy(), e.z, 1.9f, 70, true);
        if (e.type == WEAVER) for (Enemy o : enemies) o.shieldBy = 0;
        if (e.boss) hitStop = 0.35f;
        else if (hitStop <= 0) hitStop = multi >= 3 ? 0.07f : 0.03f;
        // Récompenses : rares, surtout quand on en a besoin
        float need = 1 - hull / hullMax;
        if (!e.boss && rnd.nextFloat() < 0.05f + 0.13f * need + (e.type == BASTION ? 0.25f : 0)) {
            Pickup q = new Pickup();
            q.kind = need > 0.25f && rnd.nextFloat() < 0.75f ? 0 : 1 + rnd.nextInt(2);
            q.x = c[0];
            q.y = Math.max(cfg.floor + 0.6f, c[1]);
            q.z = c[2];
            pickups.add(q);
        }
    }

    float mult() {
        return Math.min(8, 1 + combo * 0.1f) * D_SCORE[cfg.difficulty];
    }

    void score(float base) {
        score += Math.round(base * mult());
    }

    void style(String label, int bonus, float x, float y, float z) {
        score(bonus);
        comboT = Math.max(comboT, 3f);
        out.text(label + " +" + Math.round(bonus * mult()), x, y, z, 0xFFD060, 1f);
        overdriveE = Math.min(1, overdriveE + 0.012f);
    }

    /** Explosion : blesse les ennemis autour ; le joueur aussi si hurtsPlayer. */
    void explode(float x, float y, float z, float radius, float dmg, boolean chain) {
        out.fx(FX_BOOM, x, y, z, radius / 2.2f);
        float[] d = new float[3];
        int n = 0;
        for (Enemy e : new ArrayList<>(enemies)) {
            if (!solid(e)) continue;
            d[0] = e.x - x;
            d[1] = e.cy() - y;
            d[2] = e.z - z;
            float l = M4.len(d[0], d[1], d[2]) - (e.boss ? e.rig.radius * e.size * 0.7f : 0);
            if (l > radius) continue;
            M4.norm(d);
            float k = 1 - 0.55f * Math.max(0, l) / radius;
            boolean was = e.alive();
            damage(e, bodyPart(e), dmg * k, e.x, e.cy(), e.z, d, 1.2f * k, Weapons.COMET);
            if (was && !e.alive()) n++;
        }
        if (n >= 2) style("RÉACTION EN CHAÎNE", 120 * n, x, y + 0.5f, z);
    }

    // --- Le joueur est touché ---

    void hurt(float dmg, float fromX, float fromZ) {
        if (over) return;
        dmg *= D_DMG[cfg.difficulty] * cfg.dmgMod * (cfg.adaptive ? adapt : 1);
        damageTaken += dmg;
        hitsTaken++;
        shieldWait = 4.2f - 0.5f * cfg.suit[0];
        float a = Math.min(shield, dmg);
        boolean had = shield > 0;
        shield -= a;
        dmg -= a;
        if (had && shield <= 0) {
            shield = 0;
            out.fx(FX_SHIELD_BREAK, 0, 0, 0, 1);
        }
        hull -= dmg;
        hurtFlash = Math.min(1, 0.35f + (a + dmg) / 45);
        float[] h = hurtDirs[hurtNext++ % 4];
        float l = (float) Math.hypot(fromX, fromZ);
        h[0] = l > 0 ? fromX / l : 0;
        h[1] = l > 0 ? fromZ / l : -1;
        h[2] = 1;
        if (combo > 0 && dmg > 0) combo = combo / 2;
        out.fx(FX_HURT, fromX, 0, fromZ, dmg > 0 ? 1 : 0.5f);
        adapt = Math.max(0.6f, adapt - 0.035f);
        if (hull <= 0) {
            hull = 0;
            over = true;
            out.fx(FX_DEAD, 0, 0, 0, 1);
        }
    }

    /** Redémarrage d'urgence : on reprend là où l'on était (la note maximale baisse, le score reste). */
    void reboot() {
        over = false;
        reboots++;
        combo = 0;
        hull = hullMax;
        shield = shieldMax;
        overdriveE = Math.max(overdriveE, 0.5f);
        shots.clear();
        float[] d = new float[3];
        for (Enemy e : enemies) {
            d[0] = e.x;
            d[2] = e.z;
            M4.norm(d);
            if (!e.boss && solid(e)) {
                e.x += d[0] * 1.5f;
                e.z += d[2] * 1.5f;
                setState(e, STAGGER, 2f);
            }
        }
        if (beacon != null) beacon.hp = Math.max(beacon.hp, beacon.max * 0.6f);
        out.fx(FX_SHIELD_FULL, 0, 0, 0, 1);
    }

    // --- Capacités ---

    boolean activateOverdrive() {
        if (overdrive > 0 || overdriveE < 0.999f) return false;
        overdriveE = 0;
        overdrive = 6 + 1.1f * cfg.suit[3];
        out.fx(FX_OVERDRIVE, 0, 0, 0, 1);
        return true;
    }

    boolean launchSalvo() {
        if (salvoLeft > 0 || salvoE < 0.999f) return false;
        salvoE = 0;
        salvoLeft = 8 + 2 * cfg.suit[4];
        salvoT = 0;
        return true;
    }

    private void abilities(float dt, float real) {
        if (overdrive > 0) {
            overdrive -= real;
            if (overdrive <= 0) {
                overdrive = 0;
                out.fx(FX_OVERDRIVE_END, 0, 0, 0, 1);
            }
        }
        float want = overdrive > 0 ? 0.28f : 1;
        timeScale += (want - timeScale) * Math.min(1, real * 9);
        if (salvoLeft > 0) {
            salvoT -= real;
            if (salvoT <= 0) {
                salvoT = 0.085f;
                salvoLeft--;
                Round r = new Round();
                boolean left = ((int) salvoLeft & 1) == 0;
                // Épaules : dans le repère de la tête
                float ox = left ? -0.32f : 0.32f, oy = -0.05f, oz = -0.1f;
                r.x = head[0] * ox + head[1] * oy + head[2] * oz + leanX;
                r.y = head[3] * ox + head[4] * oy + head[5] * oz + leanY;
                r.z = head[6] * ox + head[7] * oy + head[8] * oz;
                float up = 0.45f + rnd.nextFloat() * 0.4f, side = (left ? -1 : 1) * (0.25f + rnd.nextFloat() * 0.4f);
                float fx = -head[2] + head[0] * side, fy = -head[5] + up, fz = -head[8] + head[6] * side, l = M4.len(fx, fy, fz);
                r.vx = fx / l * 9;
                r.vy = fy / l * 9;
                r.vz = fz / l * 9;
                r.missile = true;
                r.dmg = 48;
                r.splash = 1.3f;
                r.life = 4;
                r.target = salvoTarget((int) salvoLeft);
                rounds.add(r);
                out.fx(FX_SALVO, r.x, r.y, r.z, 1);
            }
        }
        // Gantelet : attrape projectiles et débris dans un cône, puis les renvoie
        boolean on = gauntlet && gauntletE > 0;
        if (on) {
            gauntletE = Math.max(0, gauntletE - real / (2.6f + 0.7f * cfg.suit[2]));
            float cone = (float) Math.cos(Math.toRadians(24 + 4 * cfg.suit[2]));
            int held = held();
            for (Shot s : shots) {
                if (s.caught || s.thrown || held >= 8) continue;
                float px = s.x - leanX, py = s.y - leanY, pz = s.z, l = M4.len(px, py, pz);
                if (l < 6.5f && (px * aimDir[0] + py * aimDir[1] + pz * aimDir[2]) / l > cone) {
                    s.caught = true;
                    s.orbit = held++ * 0.8f;
                    out.fx(FX_CATCH, s.x, s.y, s.z, 1);
                }
            }
            for (Debris s : debris) {
                if (s.caught || s.thrown || held >= 4) continue;
                float px = s.x, py = s.y, pz = s.z, l = M4.len(px, py, pz);
                if (l < 7 && s.life < 8.6f && (px * aimDir[0] + py * aimDir[1] + pz * aimDir[2]) / l > 0.965f) {
                    s.caught = true;
                    s.orbit = held++ * 0.8f;
                    out.fx(FX_CATCH, s.x, s.y, s.z, 0.6f);
                }
            }
            // Un petit ennemi sonné peut être saisi à son tour
            for (Enemy e : enemies) {
                if (held >= 3 || e.boss || e.state == HELD || !(e.type == URCHIN || e.type == WASP && (e.state == STAGGER || e.hp < e.maxHp * 0.5f))) continue;
                float px = e.x, py = e.cy(), pz = e.z, l = M4.len(px, py, pz);
                if (l < 7 && (px * aimDir[0] + py * aimDir[1] + pz * aimDir[2]) / l > 0.95f) {
                    setState(e, HELD, 9);
                    e.attacker = false;
                    held++;
                    out.fx(FX_CATCH, e.x, e.y, e.z, 1);
                }
            }
        } else {
            gauntletE = Math.min(1, gauntletE + real / (5.5f - 0.6f * cfg.suit[2]));
        }
        if (!on && gauntletWas) throwHeld();
        gauntletWas = on;
    }

    int held() {
        int n = 0;
        for (Shot s : shots) if (s.caught) n++;
        for (Debris s : debris) if (s.caught) n++;
        for (Enemy e : enemies) if (e.state == HELD) n++;
        return n;
    }

    private Enemy salvoTarget(int i) {
        List<Enemy> l = new ArrayList<>();
        for (Enemy e : enemies) if (solid(e)) l.add(e);
        if (l.isEmpty()) return null;
        l.sort((a, b) -> Float.compare(b.onScreen ? 100 - b.dist : -b.dist, a.onScreen ? 100 - a.dist : -a.dist));
        return l.get(i % l.size());
    }

    /** Ennemi le plus proche de la direction visée (pour les renvois). */
    private Enemy nearestToAim(float minCos) {
        if (aimed != null) return aimed;
        Enemy b = null;
        float best = minCos;
        for (Enemy e : enemies) {
            if (!solid(e) || e.state == HELD) continue;
            float px = e.x - handPos[0], py = e.cy() - handPos[1], pz = e.z - handPos[2], l = M4.len(px, py, pz);
            float c = (px * aimDir[0] + py * aimDir[1] + pz * aimDir[2]) / l;
            if (c > best) {
                best = c;
                b = e;
            }
        }
        return b;
    }

    private void throwHeld() {
        Enemy t = nearestToAim(0.8f);
        int n = 0;
        for (Shot s : shots) {
            if (!s.caught) continue;
            s.caught = false;
            s.thrown = true;
            s.target = t;
            s.life = 3;
            float dx = aimPoint[0] - s.x, dy = aimPoint[1] - s.y, dz = aimPoint[2] - s.z, l = M4.len(dx, dy, dz);
            s.vx = dx / l * 19;
            s.vy = dy / l * 19;
            s.vz = dz / l * 19;
            n++;
        }
        for (Debris s : debris) {
            if (!s.caught) continue;
            s.caught = false;
            s.thrown = true;
            s.target = t;
            s.life = 3;
            float dx = aimPoint[0] - s.x, dy = aimPoint[1] - s.y, dz = aimPoint[2] - s.z, l = M4.len(dx, dy, dz);
            s.vx = dx / l * 17;
            s.vy = dy / l * 17;
            s.vz = dz / l * 17;
            n++;
        }
        for (Enemy e : enemies) {
            if (e.state != HELD) continue;
            float dx = aimPoint[0] - e.x, dy = aimPoint[1] - e.y, dz = aimPoint[2] - e.z, l = M4.len(dx, dy, dz);
            e.vx = dx / l * 15;
            e.vy = dy / l * 15;
            e.vz = dz / l * 15;
            setState(e, LEAP, 2);
            e.attack = 9;     // lancé par le joueur
            n++;
        }
        if (n > 0) out.fx(FX_THROW, handPos[0], handPos[1], handPos[2], Math.min(1, n / 4f));
    }

    // --- Apparition ---

    float[] sector = new float[]{0};

    /** Fait apparaître un ennemi : azimut en degrés (0 devant, positif à droite), distance en mètres. */
    Enemy spawn(int type, float az, float dist) {
        az = M4.clamp(az, -cfg.arc, cfg.arc);
        Enemy e = new Enemy();
        e.type = type;
        e.rig = rigsF[type] != null && rnd.nextBoolean() ? rigsF[type] : rigs[type];
        e.boss = type >= COLOSSUS;
        e.size = type == COLOSSUS ? 2.5f : type == ARCHON ? 1.45f : type == MATRIARCH ? 1.35f : type == CHOIR ? 1.25f : type == WASP ? 1.15f : 1;
        float hp = HP[type] * D_HP[cfg.difficulty] * cfg.hpMod;
        e.hp = e.maxHp = hp;
        e.partHp = new float[e.rig.parts.size()];
        e.partOff = new boolean[e.rig.parts.size()];
        for (int i = 0; i < e.partHp.length; i++) e.partHp[i] = e.rig.parts.get(i).hp * hp;
        java.util.Arrays.fill(e.boneScale, 1);
        double a = Math.toRadians(az);
        e.x = (float) Math.sin(a) * dist;
        e.z = (float) -Math.cos(a) * dist;
        boolean fly = e.rig.rest == 0;
        e.y = fly ? 0.3f + rnd.nextFloat() * 1.1f : cfg.floor;
        if (type == MATRIARCH) e.y = 2.2f;
        if (type == CHOIR) e.y = 1.1f;
        e.yaw = (float) Math.atan2(-e.x, -e.z);
        e.seed = rnd.nextInt(1000);
        e.walk = rnd.nextFloat() * 6;
        e.tx = e.x;
        e.ty = e.y;
        e.tz = e.z;
        e.state = EMERGE;
        e.stateLen = e.boss ? 3.2f : 1.15f;
        e.cool = 0.3f + rnd.nextFloat() * 1.2f;
        pose(e);
        enemies.add(e);
        if (!e.boss || type == COLOSSUS || type == ARCHON) {
            Rift f = new Rift();
            f.x = e.x;
            f.y = e.y + (fly ? 0 : e.rig.height * e.size * 0.55f);
            f.z = e.z;
            f.size = Math.max(0.6f, e.rig.height * e.size * 0.62f);
            f.life = e.boss ? 4.4f : 2.1f;
            f.color = TINT[type];
            rifts.add(f);
        }
        out.fx(e.boss ? FX_BOSS : FX_RIFT, e.x, e.y + 0.8f, e.z, e.boss ? 1 : 0.6f);
        return e;
    }

    Rift addAnchoredRift(float az, float dist, float hp) {
        Rift f = new Rift();
        double a = Math.toRadians(M4.clamp(az, -cfg.arc, cfg.arc));
        f.x = (float) Math.sin(a) * dist;
        f.z = (float) -Math.cos(a) * dist;
        f.y = cfg.floor + 1.5f;
        f.size = 1.35f;
        f.life = 9999;
        f.permanent = true;
        f.color = 0xFF2E88;
        f.anchors = 3;
        for (int i = 0; i < 3; i++) f.ahp[i] = hp * D_HP[cfg.difficulty];
        rifts.add(f);
        out.fx(FX_RIFT, f.x, f.y, f.z, 1);
        return f;
    }

    void placeBeacon(float hp) {
        beacon = new Beacon();
        beacon.x = 0;
        beacon.z = -2.6f;
        beacon.y = cfg.floor;
        beacon.hp = beacon.max = hp;
    }

    void setState(Enemy e, int s, float len) {
        e.state = s;
        e.t = 0;
        e.stateLen = len;
        if (s != AIM && s != FIRE) {
            e.attacker = false;
            e.aim = 0;
        }
    }

    // --- Boucle ---

    void update(float real) {
        real = Math.min(real, 0.05f);
        if (hitStop > 0) {
            hitStop -= real;
            real *= 0.12f;
        }
        float dt = real * timeScale;
        time += dt;
        hitMark = Math.max(0, hitMark - real * 5);
        critMark = Math.max(0, critMark - real * 4);
        killMark = Math.max(0, killMark - real * 2.6f);
        hurtFlash = Math.max(0, hurtFlash - real * 1.7f);
        for (float[] h : hurtDirs) h[2] = Math.max(0, h[2] - real * 0.7f);
        if (combo > 0) {
            comboT -= dt;
            if (comboT <= 0) combo = 0;
        }
        adapt = Math.min(1, adapt + real * 0.004f);
        if (!over) {
            // Esquive : pencher la tête (roulis) déplace la combinaison
            float roll = (float) Math.asin(M4.clamp(head[3], -1, 1));        // > 0 : tête penchée à gauche
            float amt = M4.clamp((Math.abs(roll) - 0.09f) / 0.34f, 0, 1) * Math.signum(roll);
            float reach = 0.62f + 0.13f * cfg.suit[5];
            float wantX = -amt * reach * head[0], wantZ = -amt * reach * head[6];
            leanX += (wantX - leanX) * Math.min(1, real * 11);
            leanZ += (wantZ - leanZ) * Math.min(1, real * 11);
            leanY += (-Math.abs(amt) * 0.12f - leanY) * Math.min(1, real * 11);
            updateAim();
            abilities(dt, real);
            weaponUpdate(overdrive > 0 ? real * 0.85f : dt);
            triggerWas = trigger;
            shieldWait -= dt;
            if (shieldWait <= 0 && shield < shieldMax && !cfg.noShield) {
                float was = shield;
                shield = Math.min(shieldMax, shield + dt * (15 + 4 * cfg.suit[0]));
                if (shield >= shieldMax && was < shieldMax) out.fx(FX_SHIELD_FULL, 0, 0, 0, 0.5f);
            }
        }
        tokens();
        for (Enemy e : new ArrayList<>(enemies)) {
            think(e, dt);
            pose(e);
        }
        enemies.removeIf(e -> e.state == DEAD && e.t > (e.boss ? 1.4f : 0.02f));
        updateShots(dt);
        updateRounds(dt);
        updateDebris(dt);
        for (Rift f : rifts) {
            f.age += dt;
            if (f.close > 0) f.close += dt;
            for (int i = 0; i < f.anchors; i++) {
                double a = f.age * 0.7 + i * Math.PI * 2 / 3;
                float l = (float) Math.hypot(f.x, f.z), sx = -f.z / l, sz = f.x / l;
                f.ax[i] = f.x + sx * (float) Math.cos(a) * 1.75f - f.x / l * 0.35f;
                f.az[i] = f.z + sz * (float) Math.cos(a) * 1.75f - f.z / l * 0.35f;
                f.ay[i] = f.y + (float) Math.sin(a) * 1.25f;
            }
        }
        rifts.removeIf(f -> f.close > 1.2f || !f.permanent && f.age > f.life);
        for (Trace t : traces) t.age += real;
        traces.removeIf(t -> t.age > t.life);
        for (Pickup q : new ArrayList<>(pickups)) {
            q.age += dt;
            float l = M4.len(q.x, q.y, q.z), c = (q.x * aimDir[0] + q.y * aimDir[1] + q.z * aimDir[2]) / l;
            float g = (q.x * -head[2] + q.y * -head[5] + q.z * -head[8]) / l;
            // Attiré dès qu'on le vise ou qu'on le regarde
            if (q.age > 0.5f && (c > 0.985f || g > 0.988f || q.age > 9)) q.kind |= 16;
            if ((q.kind & 16) != 0) {
                float k = dt * 7 / l;
                q.x -= q.x * k;
                q.y -= (q.y + 0.3f) * k;
                q.z -= q.z * k;
                if (l < 0.7f) {
                    pickups.remove(q);
                    if (q.age > 9.9f) continue;
                    int kind = q.kind & 15;
                    if (kind == 0) hull = Math.min(hullMax, hull + hullMax * 0.3f);
                    if (kind == 1) overdriveE = Math.min(1, overdriveE + 0.35f);
                    if (kind == 2) salvoE = Math.min(1, salvoE + 0.4f);
                    out.fx(FX_PICKUP, 0, -0.3f, -0.6f, kind);
                }
            }
        }
        if (beacon != null) beacon.flash = Math.max(0, beacon.flash - dt * 3);
    }

    float leanZ;

    // --- Intelligence ---

    private void tokens() {
        for (Enemy e : enemies) {
            e.dist = M4.len(e.x, e.y, e.z);
            // Dans la vitre ? (angle par rapport au regard)
            float fx = -head[2], fz = -head[8], l = (float) Math.hypot(e.x, e.z), hl = (float) Math.hypot(fx, fz);
            float c = l < 0.1f || hl < 0.1f ? 1 : (e.x * fx + e.z * fz) / l / hl;
            e.onScreen = c > Math.cos(Math.toRadians(cfg.window));
        }
    }

    private boolean mayAttack(Enemy e) {
        int n = 0, off = 0;
        for (Enemy o : enemies) {
            if (o.attacker) {
                n++;
                if (!o.onScreen) off++;
            }
        }
        int max = D_TOKENS[cfg.difficulty] + (enemies.size() > 7 ? 1 : 0);
        if (e.boss) return true;
        if (!e.onScreen && off >= Math.max(1, max - 1)) return false;   // jamais tous dans le dos
        return n < max;
    }

    private float tele(Enemy e) {
        // Hors champ : préavis plus long, pour avoir le temps de se tourner
        return D_TELE[cfg.difficulty] * (e.onScreen ? 1 : 1.45f) * (cfg.adaptive ? 2 - adapt : 1);
    }

    private void pickSpot(Enemy e, float dMin, float dMax) {
        for (int k = 0; k < 8; k++) {
            float az = (float) Math.atan2(e.x, -e.z) + (rnd.nextFloat() - 0.5f) * 1.5f;
            float lim = (float) Math.toRadians(cfg.arc);
            if (cfg.arc < 180) az = M4.clamp(az, -lim, lim);
            float d = dMin + rnd.nextFloat() * (dMax - dMin);
            e.tx = (float) Math.sin(az) * d;
            e.tz = (float) -Math.cos(az) * d;
            boolean ok = true;
            for (Enemy o : enemies) if (o != e && o.alive() && Math.hypot(o.tx - e.tx, o.tz - e.tz) < 1.3f) ok = false;
            if (ok) return;
        }
    }

    private boolean moveTo(Enemy e, float speed, float dt) {
        float dx = e.tx - e.x, dz = e.tz - e.z, l = (float) Math.hypot(dx, dz);
        speed *= D_SPEED[cfg.difficulty] * cfg.speedMod;
        if (l < 0.15f) {
            e.speedNow += (0 - e.speedNow) * Math.min(1, dt * 8);
            return true;
        }
        e.speedNow += (speed - e.speedNow) * Math.min(1, dt * 5);
        float st = Math.min(l, e.speedNow * dt);
        // Contourne les voisins et ne marche jamais sur le joueur
        float ax = 0, az = 0;
        for (Enemy o : enemies) {
            if (o == e || !o.alive()) continue;
            float ox = e.x - o.x, oz = e.z - o.z, q = (float) Math.hypot(ox, oz), m = (e.rig.radius * e.size + o.rig.radius * o.size) * 0.55f;
            if (q < m && q > 0.01f && Math.abs(o.y - e.y) < 1.2f) {
                ax += ox / q * (m - q);
                az += oz / q * (m - q);
            }
        }
        e.x += dx / l * st + ax * dt * 3;
        e.z += dz / l * st + az * dt * 3;
        float r = (float) Math.hypot(e.x, e.z), minR = e.boss ? 3.4f : 1.5f;
        if (r < minR && e.type != HOUND && e.type != URCHIN) {
            e.x *= minR / Math.max(0.01f, r);
            e.z *= minR / Math.max(0.01f, r);
        }
        float before = e.walk;
        e.walk += st * (e.type == HOUND ? 4.6f : 3.9f / Math.max(1, e.size * 0.8f));
        if ((int) (before / Math.PI) != (int) (e.walk / Math.PI) && (e.boss || e.dist < 6)) {
            out.fx(FX_STEP, e.x, e.y, e.z, e.boss ? 1 : e.type == BASTION ? 0.5f : 0.18f);
        }
        return false;
    }

    private void face(Enemy e, float dt, float rate) {
        float want = (float) Math.atan2(-e.x, -e.z);
        e.yaw += M4.clamp(M4.wrap(want - e.yaw), -rate * dt, rate * dt);
    }

    private void think(Enemy e, float dt) {
        e.t += dt;
        e.flash = Math.max(0, e.flash - dt * 7);
        e.recoil = Math.max(0, e.recoil - dt * 5);
        e.wobble = Math.max(0, e.wobble - dt * 0.35f);
        e.hurtX *= Math.max(0, 1 - dt * 6);
        e.hurtZ *= Math.max(0, 1 - dt * 6);
        e.cool -= dt;
        e.shieldBy = Math.max(0, e.shieldBy - dt);
        if (e.state == DEAD) return;
        if (e.state == EMERGE) {
            e.appear = Math.min(1, e.t / e.stateLen);
            if (e.t >= e.stateLen) {
                e.appear = 1;
                setState(e, MOVE, 5);
                e.phase = 0;
                if (e.type != HOUND && e.type != URCHIN) pickSpot(e, 3.5f, 7);
            }
            return;
        }
        e.appear = 1;
        if (e.state == STAGGER) {
            if (e.rig.rest == 0 && !e.boss) e.y = Math.max(cfg.floor + 0.5f, e.y - dt * 0.5f);
            if (e.t > e.stateLen) setState(e, MOVE, 4);
            return;
        }
        if (e.state == HELD) {
            float a = time * 3 + e.seed;
            float hx = aimDir[0] * 1.3f + handPos[0] + (float) Math.cos(a) * 0.3f, hy = aimDir[1] * 1.3f + handPos[1] + 0.2f, hz = aimDir[2] * 1.3f + handPos[2] + (float) Math.sin(a) * 0.3f;
            float k = Math.min(1, dt * 7);
            e.x += (hx - e.x) * k;
            e.y += (hy - e.y) * k;
            e.z += (hz - e.z) * k;
            if (!gauntletWas && e.t > 0.2f && e.state == HELD) setState(e, STAGGER, 1);
            return;
        }
        if (e.state == LEAP && e.attack == 9) {
            e.x += e.vx * dt;
            e.y += e.vy * dt;
            e.z += e.vz * dt;
            for (Enemy o : new ArrayList<>(enemies)) {
                if (o == e || !solid(o)) continue;
                if (M4.len(o.x - e.x, o.cy() - e.y, o.z - e.z) < 0.55f + o.rig.radius * o.size * 0.5f) {
                    float[] v = {e.vx / 15, e.vy / 15, e.vz / 15};
                    returned++;
                    kill(e, v, "LANCÉ", Weapons.COUNT);
                    explode(e.x, e.y, e.z, 2, 120, false);
                    return;
                }
            }
            if (e.y < cfg.floor + 0.1f || e.t > 1.6f) {
                float[] v = {0, 1, 0};
                kill(e, v, "FRACASSÉ", Weapons.COUNT);
            }
            return;
        }
        switch (e.type) {
            case SCOUT:
                shooter(e, dt, 1.25f, 3.2f, 7.5f, Shot.BOLT, 1, 9.5f, 13);
                break;
            case BASTION:
                shooter(e, dt, 0.72f, 3.2f, 6, Shot.SMALL, 7, 8.2f, 6);
                break;
            case LANCER:
                lancer(e, dt);
                break;
            case HOUND:
                hound(e, dt);
                break;
            case WASP:
                wasp(e, dt);
                break;
            case URCHIN:
                urchin(e, dt);
                break;
            case WEAVER:
                weaver(e, dt);
                break;
            case MORTAR:
                mortar(e, dt);
                break;
            case COLOSSUS:
                colossus(e, dt);
                break;
            case MATRIARCH:
                matriarch(e, dt);
                break;
            case ARCHON:
                archon(e, dt);
                break;
            default:
                choir(e, dt);
                break;
        }
    }

    final float[] mz = new float[3];

    void muzzle(Enemy e, boolean second) {
        int b = second && e.rig.gunBone2 >= 0 ? e.rig.gunBone2 : e.rig.gunBone;
        float[] o = second && e.rig.gunBone2 >= 0 ? e.rig.muzzle2 : e.rig.muzzle;
        M4.point(e.world[b], o[0], o[1], o[2], mz);
    }

    /** Tir vers le joueur (tête et buste), avec une petite dispersion. */
    Shot shoot(Enemy e, int kind, float speed, float dmg, float spread) {
        float tx = leanX, ty = -0.12f, tz = leanZ;
        if (beacon != null && beacon.hp > 0 && (e.seed & 1) == 0) {
            tx = beacon.x;
            ty = beacon.y + 0.9f;
            tz = beacon.z;
        }
        Shot s = new Shot();
        s.kind = kind;
        s.x = mz[0];
        s.y = mz[1];
        s.z = mz[2];
        float dx = tx - s.x, dy = ty - s.y, dz = tz - s.z, l = M4.len(dx, dy, dz);
        dx = dx / l + (rnd.nextFloat() - 0.5f) * spread;
        dy = dy / l + (rnd.nextFloat() - 0.5f) * spread;
        dz = dz / l + (rnd.nextFloat() - 0.5f) * spread;
        speed *= (0.75f + 0.25f * D_SPEED[cfg.difficulty]);
        s.vx = dx * speed;
        s.vy = dy * speed;
        s.vz = dz * speed;
        s.r = kind == Shot.SMALL ? 0.05f : kind == Shot.ORB ? 0.17f : kind == Shot.SHELL ? 0.14f : 0.075f;
        s.dmg = dmg;
        s.life = 6;
        s.color = TINT[e.type];
        if (kind == Shot.SHELL) {
            // Tir en cloche : temps de vol fixe, gravité 5
            float T = 2.1f;
            s.vx = (tx - s.x) / T;
            s.vz = (tz - s.z) / T;
            s.vy = (ty - s.y) / T + 2.5f * T;
        }
        shots.add(s);
        e.recoil = 1;
        out.fx(FX_ESHOT, s.x, s.y, s.z, kind);
        return s;
    }

    private boolean disarmed(Enemy e) {
        for (int i = 0; i < e.partOff.length; i++) {
            if (!e.partOff[i]) continue;
            String n = e.rig.parts.get(i).name;
            if (n.equals("bras armé") || n.equals("canon") || n.equals("canons")) return true;
        }
        return false;
    }

    private int legsLost(Enemy e) {
        int n = 0;
        for (int i = 0; i < e.partOff.length; i++) {
            if (e.partOff[i] && (e.rig.parts.get(i).name.startsWith("jambe") || e.rig.parts.get(i).name.startsWith("patte"))) n++;
        }
        return n;
    }

    private void shooter(Enemy e, float dt, float speed, float dMin, float dMax, int kind, int burst, float shotSpeed, float dmg) {
        face(e, dt, 3);
        int legs = legsLost(e);
        if (disarmed(e)) {
            // Désarmé : il charge et frappe à mains nues
            float l = (float) Math.hypot(e.x, e.z);
            e.tx = e.x / l * 1.35f;
            e.tz = e.z / l * 1.35f;
            if (l < 1.75f) {
                if (e.state != AIM) setState(e, AIM, 0.75f * tele(e));
                e.attacker = true;
                e.aim = e.t / e.stateLen;
                if (e.t > e.stateLen) {
                    e.recoil = 1;
                    hurt(14, e.x, e.z);
                    setState(e, REST, 1.1f);
                }
            } else {
                if (e.state != MOVE) setState(e, MOVE, 9);
                moveTo(e, legs > 0 ? 0.35f : speed * 1.9f, dt);
            }
            return;
        }
        switch (e.state) {
            case MOVE:
                boolean there = moveTo(e, legs > 0 ? 0.3f : speed, dt);
                if ((there || e.t > 2.5f) && e.cool <= 0 && mayAttack(e)) {
                    setState(e, AIM, (kind == Shot.SMALL ? 1.05f : 0.95f) * tele(e));
                    e.attacker = true;
                    e.shots = burst;
                    out.fx(FX_TARGETED, e.x, e.cy(), e.z, e.onScreen ? 0.4f : 1);
                } else if (there && e.t > 2.8f + (e.seed % 10) * 0.2f) {
                    setState(e, MOVE, 4);
                    pickSpot(e, dMin, dMax);
                }
                break;
            case AIM:
                e.speedNow *= 1 - Math.min(1, dt * 8);
                e.aim = Math.min(1, e.t / e.stateLen);
                if (e.t >= e.stateLen) {
                    e.state = FIRE;
                    e.t = 0;
                    e.special = 0;
                }
                break;
            case FIRE:
                e.special -= dt;
                if (e.special <= 0 && e.shots > 0) {
                    muzzle(e, false);
                    boolean blind = e.off("tête");
                    shoot(e, kind, shotSpeed, dmg, blind ? 0.5f : burst > 1 ? 0.07f : 0.02f);
                    e.shots--;
                    e.special = burst > 3 ? 0.13f : 0.2f;
                }
                if (e.shots <= 0) {
                    e.cool = (1.2f + rnd.nextFloat() * 1.3f) * (0.6f + 0.4f * D_TELE[cfg.difficulty]);
                    setState(e, REST, 0.5f);
                }
                break;
            default:
                if (e.t > e.stateLen) {
                    setState(e, MOVE, 4);
                    pickSpot(e, dMin, dMax);
                }
                break;
        }
    }

    private void lancer(Enemy e, float dt) {
        face(e, dt, 2.4f);
        if (disarmed(e)) {
            shooter(e, dt, 1.2f, 3, 6, 0, 1, 9, 10);
            return;
        }
        switch (e.state) {
            case MOVE:
                boolean there = moveTo(e, legsLost(e) > 0 ? 0.25f : 1.05f, dt);
                if (there && e.cool <= 0 && mayAttack(e)) {
                    setState(e, AIM, 1.9f * tele(e));
                    e.attacker = true;
                    out.fx(FX_TARGETED, e.x, e.cy(), e.z, 1);
                    out.fx(FX_CHARGE, e.x, e.cy(), e.z, 1);
                } else if (there && e.t > 4) {
                    setState(e, MOVE, 4);
                    pickSpot(e, 7, 10.5f);
                }
                break;
            case AIM:
                e.aim = Math.min(1, e.t / e.stateLen);
                // Le trait rouge suit le joueur, puis se fige juste avant le tir : c'est le moment d'esquiver
                if (e.aim < 0.8f) {
                    e.beamX = leanX;
                    e.beamY = leanY - 0.05f;
                    e.beamZ = leanZ;
                }
                if (e.t >= e.stateLen) {
                    muzzle(e, false);
                    float dx = e.beamX - mz[0], dy = e.beamY - mz[1], dz = e.beamZ - mz[2], l = M4.len(dx, dy, dz);
                    dx /= l;
                    dy /= l;
                    dz /= l;
                    // Distance entre le rayon et la tête
                    float hx = leanX - mz[0], hy = leanY - 0.05f - mz[1], hz = leanZ - mz[2], t = hx * dx + hy * dy + hz * dz;
                    float q = (float) Math.sqrt(Math.max(0, hx * hx + hy * hy + hz * hz - t * t));
                    trace(mz[0], mz[1], mz[2], mz[0] + dx * (l + 6), mz[1] + dy * (l + 6), mz[2] + dz * (l + 6), VIOLET, 3, 0.4f, 0.05f);
                    out.fx(FX_BEAM, mz[0], mz[1], mz[2], 1);
                    e.recoil = 1;
                    if (q < 0.3f) hurt(34, e.x, e.z);
                    else {
                        style("ESQUIVE", 150, dx * -1.5f, 0, dz * -1.5f);
                        out.fx(FX_GRAZE, e.x, 0, e.z, 1);
                    }
                    e.cool = 3.6f + rnd.nextFloat() * 2;
                    setState(e, REST, 1);
                }
                break;
            default:
                if (e.t > e.stateLen) {
                    setState(e, MOVE, 4);
                    pickSpot(e, 7, 10.5f);
                }
        }
    }

    private static final int VIOLET = 0xA050FF;

    private void hound(Enemy e, float dt) {
        int lost = legsLost(e);
        float l = (float) Math.hypot(e.x, e.z);
        if (e.state == LEAP) {
            e.x += e.vx * dt;
            e.y += e.vy * dt;
            e.z += e.vz * dt;
            e.vy -= 9 * dt;
            float d = M4.len(e.x - leanX, e.y + 0.35f - leanY, e.z - leanZ);
            if (d < 0.72f && e.attack == 1) {
                e.attack = 2;
                hurt(20, e.x, e.z);
                e.vx *= -0.55f;
                e.vz *= -0.55f;
                e.vy = 2.4f;
            }
            if (e.y <= cfg.floor && e.vy < 0) {
                e.y = cfg.floor;
                if (e.attack == 1) {
                    style("ESQUIVE", 120, e.x * 0.6f, 0.1f, e.z * 0.6f);
                }
                e.attack = 0;
                out.fx(FX_LAND, e.x, e.y, e.z, 0.4f);
                e.cool = 1.6f + rnd.nextFloat() * 1.6f;
                setState(e, REST, 0.5f);
            }
            return;
        }
        if (e.state == REST) {
            if (e.t > e.stateLen) {
                setState(e, MOVE, 4);
                pickSpot(e, 3.6f, 6);
            }
            return;
        }
        if (e.state == AIM) {
            face(e, dt, 6);
            e.aim = Math.min(1, e.t / e.stateLen);
            if (e.t >= e.stateLen) {
                float T = 0.62f;
                e.vx = (leanX - e.x) / T;
                e.vz = (leanZ - e.z) / T;
                e.vy = (leanY - 0.5f - e.y) / T + 4.5f * T;
                setState(e, LEAP, 2);
                e.attacker = true;
                e.attack = 1;
                out.fx(FX_LEAP, e.x, e.y, e.z, 1);
            }
            return;
        }
        // Rôde en cercle puis bondit
        float want = (float) Math.atan2(e.tx - e.x, e.tz - e.z);
        if (e.speedNow > 0.5f) e.yaw += M4.clamp(M4.wrap(want - e.yaw), -7 * dt, 7 * dt);
        else face(e, dt, 5);
        boolean there = moveTo(e, lost >= 2 ? 0.5f : lost == 1 ? 1.6f : 3.3f, dt);
        if (e.cool <= 0 && l < 6.4f && l > 2 && lost < 2 && mayAttack(e)) {
            setState(e, AIM, 0.72f * tele(e));
            e.attacker = true;
            out.fx(FX_TARGETED, e.x, e.cy(), e.z, e.onScreen ? 0.6f : 1);
        } else if (there) {
            pickSpot(e, 3.4f, 6);
        }
    }

    private void wasp(Enemy e, float dt) {
        face(e, dt, 4);
        int rotors = 0;
        for (int i = 0; i < e.partOff.length; i++) if (e.partOff[i] && e.rig.parts.get(i).name.equals("rotor")) rotors++;
        if (rotors >= 2) {
            // Trop abîmé pour voler : il s'écrase
            e.vy -= 6 * dt;
            e.y += e.vy * dt;
            e.yaw += 9 * dt;
            if (e.y < cfg.floor + 0.15f) {
                kill(e, new float[]{0, 1, 0}, "ABATTU", 0);
            }
            return;
        }
        float bob = (float) Math.sin(time * 2.3f + e.seed) * 0.25f;
        float k = Math.min(1, dt * 1.7f) * D_SPEED[cfg.difficulty];
        float px = e.x;
        float pz = e.z;
        e.x += (e.tx - e.x) * k;
        e.z += (e.tz - e.z) * k;
        e.y += (e.ty + bob - e.y) * k;
        // Inclinaison dans le sens du déplacement
        float side = (float) (Math.cos(e.yaw) * (e.x - px) - Math.sin(e.yaw) * (e.z - pz)) / Math.max(dt, 0.001f);
        e.lean += (M4.clamp(-side * 0.12f, -0.6f, 0.6f) - e.lean) * Math.min(1, dt * 6);
        if (rotors == 1) e.yaw += Math.sin(time * 9) * dt * 3;
        if (e.state == MOVE) {
            if (e.cool <= 0 && e.t > 1.2f && !disarmed(e) && mayAttack(e)) {
                setState(e, AIM, 0.75f * tele(e));
                e.attacker = true;
                e.shots = 3;
                out.fx(FX_TARGETED, e.x, e.y, e.z, e.onScreen ? 0.4f : 1);
            } else if (e.t > 2.4f) {
                setState(e, MOVE, 3);
                pickSpot(e, 3.2f, 6.8f);
                e.ty = -0.1f + rnd.nextFloat() * 1.7f;
                if (disarmed(e)) {
                    e.tx = 0;
                    e.tz = 0;
                }
            }
            if (disarmed(e) && e.dist < 1.1f) {
                hurt(16, e.x, e.z);
                kill(e, new float[]{0, 1, 0}, null, 0);
            }
        } else if (e.state == AIM) {
            e.aim = Math.min(1, e.t / e.stateLen);
            if (e.t > e.stateLen) {
                e.state = FIRE;
                e.t = 0;
                e.special = 0;
            }
        } else if (e.state == FIRE) {
            e.special -= dt;
            if (e.special <= 0 && e.shots > 0) {
                muzzle(e, false);
                shoot(e, Shot.SMALL, 9, 7, 0.05f);
                e.shots--;
                e.special = 0.16f;
            }
            if (e.shots <= 0) {
                e.cool = 1.8f + rnd.nextFloat() * 1.8f;
                setState(e, MOVE, 3);
                pickSpot(e, 3.2f, 6.8f);
                e.ty = -0.1f + rnd.nextFloat() * 1.7f;
            }
        } else if (e.t > e.stateLen) setState(e, MOVE, 3);
    }

    private void urchin(Enemy e, float dt) {
        e.tx = 0;
        e.tz = 0;
        float l = (float) Math.hypot(e.x, e.z);
        moveTo(e, 1.55f + Math.min(1.6f, e.t * 0.28f), dt);
        face(e, dt, 10);
        e.attacker = l < 3.2f;
        e.aim = M4.clamp((3.2f - l) / 2.2f, 0, 1);
        if (l < 0.95f) {
            hurt(26, e.x, e.z);
            e.attacker = false;
            kill(e, new float[]{0, 1, 0}, null, 0);
            combo = Math.max(0, combo - 1);
        }
    }

    private void weaver(Enemy e, float dt) {
        face(e, dt, 1.5f);
        float k = Math.min(1, dt * 0.8f);
        e.x += (e.tx - e.x) * k;
        e.z += (e.tz - e.z) * k;
        e.y += (0.9f + (float) Math.sin(time * 1.4f + e.seed) * 0.2f - e.y) * k;
        if (e.t > 4) {
            setState(e, MOVE, 4);
            pickSpot(e, 5.5f, 8);
        }
        int n = 0;
        for (Enemy o : enemies) {
            if (o == e || o.type == WEAVER || o.boss && o.type != ARCHON || !o.alive() || n >= 3) continue;
            if (M4.len(o.x - e.x, o.cy() - e.y, o.z - e.z) < 6.5f) {
                o.shieldBy = 0.25f;
                n++;
            }
        }
        e.shots = n;
        if (n == 0 && e.cool <= 0 && mayAttack(e)) {
            muzzle(e, false);
            shoot(e, Shot.ORB, 4.2f, 14, 0.02f);
            e.cool = 4;
        }
    }

    private void mortar(Enemy e, float dt) {
        face(e, dt, 1.6f);
        switch (e.state) {
            case MOVE:
                boolean there = moveTo(e, 0.55f, dt);
                if ((there || e.t > 3) && e.cool <= 0 && mayAttack(e)) {
                    setState(e, AIM, 1.2f * tele(e));
                    e.attacker = true;
                    e.shots = cfg.difficulty >= 2 ? 2 : 1;
                    out.fx(FX_TARGETED, e.x, e.cy(), e.z, 0.6f);
                } else if (there && e.t > 5) {
                    setState(e, MOVE, 5);
                    pickSpot(e, 6, 9);
                }
                break;
            case AIM:
                e.aim = Math.min(1, e.t / e.stateLen);
                if (e.t > e.stateLen) {
                    muzzle(e, false);
                    shoot(e, Shot.SHELL, 1, 27, 0);
                    e.shots--;
                    if (e.shots > 0) {
                        e.t = e.stateLen * 0.6f;
                    } else {
                        e.cool = 3.6f + rnd.nextFloat() * 1.6f;
                        setState(e, REST, 1);
                    }
                }
                break;
            default:
                if (e.t > e.stateLen) {
                    setState(e, MOVE, 5);
                    pickSpot(e, 6, 9);
                }
        }
    }

    private void bossPhase(Enemy e, int phases) {
        int ph = Math.min(phases - 1, (int) ((1 - e.hp / e.maxHp) * phases));
        if (ph > e.phase) {
            e.phase = ph;
            out.fx(FX_BOSS_PHASE, e.x, e.cy(), e.z, ph);
            setState(e, STAGGER, 1.6f);
            shots.clear();
        }
    }

    private int minions() {
        int n = 0;
        for (Enemy o : enemies) if (!o.boss && o.alive()) n++;
        return n;
    }

    private void colossus(Enemy e, float dt) {
        bossPhase(e, 3);
        if (e.state == STAGGER) return;
        face(e, dt, 0.9f);
        switch (e.state) {
            case MOVE:
                if (moveTo(e, 0.9f + 0.2f * e.phase, dt) || e.t > 3.5f) {
                    e.attack = rnd.nextInt(3);
                    if (e.attack == 2 && e.off("lance-missiles gauche") && e.off("lance-missiles droit")) e.attack = 0;
                    if (e.attack == 0 && e.off("canon")) e.attack = 1;
                    setState(e, AIM, (e.attack == 1 ? 1.5f : 1.25f) * tele(e));
                    e.attacker = true;
                    e.shots = e.attack == 0 ? 10 + 4 * e.phase : e.attack == 1 ? 1 : 4 + 2 * e.phase;
                    out.fx(FX_TARGETED, e.x, e.cy(), e.z, 1);
                    out.fx(FX_CHARGE, e.x, e.cy(), e.z, 1);
                }
                break;
            case AIM:
                e.aim = Math.min(1, e.t / e.stateLen);
                if (e.t > e.stateLen) {
                    e.state = FIRE;
                    e.t = 0;
                    e.special = 0;
                }
                break;
            case FIRE:
                e.special -= dt;
                if (e.special <= 0 && e.shots > 0) {
                    if (e.attack == 1) {
                        // Frappe au sol : onde de cinq orbes en éventail (se faufiler entre deux)
                        muzzle(e, false);
                        mz[1] = cfg.floor + 0.9f;
                        float base = (float) Math.atan2(-e.x, -e.z);
                        for (int i = -2; i <= 2; i++) {
                            Shot s = shoot(e, Shot.ORB, 5.5f, 20, 0);
                            float a = base + i * 0.17f;
                            s.vx = (float) Math.sin(a) * 5.5f;
                            s.vz = (float) Math.cos(a) * 5.5f;
                            s.vy = (-0.25f - s.y) / (M4.len(s.x, 0, s.z) / 5.5f);
                        }
                        out.fx(FX_LAND, e.x, cfg.floor, e.z, 1);
                        e.special = 0.5f;
                    } else {
                        muzzle(e, e.attack == 2);
                        Shot s = shoot(e, e.attack == 2 ? Shot.MISSILE : Shot.SMALL, e.attack == 2 ? 5.2f : 9, e.attack == 2 ? 15 : 7, e.attack == 2 ? 0.5f : 0.09f);
                        if (e.attack == 2) s.vy += 2.2f;
                        e.special = e.attack == 2 ? 0.24f : 0.12f;
                    }
                    e.shots--;
                }
                if (e.shots <= 0 && e.special <= 0) {
                    setState(e, REST, 1.5f - 0.35f * e.phase);
                    if (e.phase > 0 && minions() < 2 + e.phase) spawnNear(e, e.phase == 1 ? URCHIN : HOUND, 2);
                }
                break;
            default:
                if (e.t > e.stateLen) {
                    setState(e, MOVE, 4);
                    pickSpot(e, 4.8f, 7.5f);
                }
        }
    }

    private void spawnNear(Enemy boss, int type, int n) {
        float az = (float) Math.toDegrees(Math.atan2(boss.x, -boss.z));
        for (int i = 0; i < n; i++) spawn(type, az + (i % 2 == 0 ? -1 : 1) * (28 + rnd.nextInt(30)), 5 + rnd.nextFloat() * 2);
    }

    private void matriarch(Enemy e, float dt) {
        bossPhase(e, 3);
        if (e.state == STAGGER) return;
        // Survol en grands arcs
        e.special += dt * (0.24f + 0.07f * e.phase);
        float lim = (float) Math.toRadians(Math.min(cfg.arc, 180)), az = (float) Math.sin(e.special) * Math.min(lim, 1.9f), d = 6.5f + (float) Math.sin(e.special * 2.3f) * 1.2f;
        float nx = (float) Math.sin(az) * d, nz = (float) -Math.cos(az) * d, k = Math.min(1, dt * 1.1f);
        float px = e.x, pz = e.z;
        e.x += (nx - e.x) * k;
        e.z += (nz - e.z) * k;
        e.y += (1.7f + (float) Math.sin(time * 0.9f) * 0.5f - e.y) * k;
        face(e, dt, 1.2f);
        float side = (float) (Math.cos(e.yaw) * (e.x - px) - Math.sin(e.yaw) * (e.z - pz)) / Math.max(dt, 0.001f);
        e.lean += (M4.clamp(-side * 0.16f, -0.5f, 0.5f) - e.lean) * Math.min(1, dt * 3);
        if (e.state == MOVE) {
            if (e.t > 1.6f) {
                e.attack = rnd.nextInt(3);
                setState(e, AIM, 1.2f * tele(e));
                e.attacker = true;
                out.fx(FX_CHARGE, e.x, e.y, e.z, 1);
            }
        } else if (e.state == AIM) {
            e.aim = Math.min(1, e.t / e.stateLen);
            if (e.t > e.stateLen) {
                e.state = FIRE;
                e.t = 0;
                e.shots = e.attack == 0 ? 9 + 3 * e.phase : e.attack == 1 ? 3 + e.phase : 2 + e.phase;
                e.cool = 0;
            }
        } else if (e.state == FIRE) {
            if (e.cool <= 0 && e.shots > 0) {
                e.shots--;
                muzzle(e, false);
                if (e.attack == 0) {
                    Shot s = shoot(e, Shot.BOLT, 7.5f, 9, 0.03f);
                    float a = (e.shots % 2 == 0 ? 1 : -1) * 0.05f * (e.shots % 5);
                    float c = (float) Math.cos(a), sn = (float) Math.sin(a), vx = s.vx * c + s.vz * sn;
                    s.vz = -s.vx * sn + s.vz * c;
                    s.vx = vx;
                    e.cool = 0.14f;
                } else if (e.attack == 1) {
                    shoot(e, Shot.SHELL, 1, 24, 0);
                    e.cool = 0.5f;
                } else {
                    // Largue des frelons des nacelles encore entières
                    boolean pods = false;
                    for (int i = 0; i < e.partOff.length; i++) pods |= !e.partOff[i] && e.rig.parts.get(i).name.equals("nacelle");
                    if (pods && minions() < 4 + e.phase) {
                        Enemy w = spawn(WASP, (float) Math.toDegrees(Math.atan2(e.x, -e.z)) + (e.shots % 2 == 0 ? 12 : -12), 6);
                        w.y = e.y - 0.4f;
                    } else {
                        shoot(e, Shot.MISSILE, 5, 12, 0.4f);
                    }
                    e.cool = 0.45f;
                }
            }
            if (e.shots <= 0) {
                setState(e, REST, 1.7f - 0.4f * e.phase);
            }
        } else if (e.t > e.stateLen) setState(e, MOVE, 3);
    }

    private void archon(Enemy e, float dt) {
        bossPhase(e, 3);
        if (e.state == STAGGER) return;
        face(e, dt, 4);
        switch (e.state) {
            case MOVE:
                if (moveTo(e, 2.3f, dt) || e.t > 1.6f) {
                    e.attack = rnd.nextInt(e.phase == 0 ? 2 : 3);
                    setState(e, AIM, (e.attack == 1 ? 1.35f : 0.8f) * tele(e));
                    e.attacker = true;
                    e.shots = e.attack == 0 ? 5 + 2 * e.phase : 1;
                    out.fx(FX_TARGETED, e.x, e.cy(), e.z, 1);
                }
                break;
            case AIM:
                e.aim = Math.min(1, e.t / e.stateLen);
                if (e.attack == 1 && e.aim < 0.8f) {
                    e.beamX = leanX;
                    e.beamY = leanY - 0.05f;
                    e.beamZ = leanZ;
                }
                if (e.t > e.stateLen) {
                    e.state = FIRE;
                    e.t = 0;
                    e.special = 0;
                }
                break;
            case FIRE:
                e.special -= dt;
                if (e.special <= 0 && e.shots > 0) {
                    e.shots--;
                    muzzle(e, false);
                    if (e.attack == 0) {
                        shoot(e, Shot.BOLT, 10.5f, 10, 0.04f);
                        e.special = 0.17f;
                    } else if (e.attack == 1) {
                        float dx = e.beamX - mz[0], dy = e.beamY - mz[1], dz = e.beamZ - mz[2], l = M4.len(dx, dy, dz);
                        dx /= l;
                        dy /= l;
                        dz /= l;
                        float hx = leanX - mz[0], hy = leanY - 0.05f - mz[1], hz = leanZ - mz[2], t = hx * dx + hy * dy + hz * dz;
                        float q = (float) Math.sqrt(Math.max(0, hx * hx + hy * hy + hz * hz - t * t));
                        trace(mz[0], mz[1], mz[2], mz[0] + dx * (l + 6), mz[1] + dy * (l + 6), mz[2] + dz * (l + 6), 0xFF2E88, 3, 0.4f, 0.06f);
                        out.fx(FX_BEAM, mz[0], mz[1], mz[2], 1);
                        if (q < 0.3f) hurt(30, e.x, e.z);
                        else style("ESQUIVE", 150, dx * -1.5f, 0, dz * -1.5f);
                        e.special = 0.3f;
                    } else {
                        // Dédoublement : il disparaît et ressort ailleurs, avec des renforts
                        out.fx(FX_RIFT, e.x, e.cy(), e.z, 1);
                        float az = rnd.nextFloat() * 2 - 1;
                        float lim = Math.min(cfg.arc, 150);
                        double a = Math.toRadians(az * lim);
                        e.x = (float) Math.sin(a) * 5.5f;
                        e.z = (float) -Math.cos(a) * 5.5f;
                        e.yaw = (float) Math.atan2(-e.x, -e.z);
                        out.fx(FX_RIFT, e.x, e.cy(), e.z, 1);
                        if (minions() < 3) spawnNear(e, e.phase == 2 ? SCOUT : WASP, 2);
                        e.special = 0.2f;
                    }
                }
                if (e.shots <= 0 && e.special <= 0) setState(e, REST, 0.9f - 0.2f * e.phase);
                break;
            default:
                if (e.t > e.stateLen) {
                    setState(e, MOVE, 2);
                    pickSpot(e, 3.8f, 6.5f);
                }
        }
    }

    private void choir(Enemy e, float dt) {
        int voices = 0;
        for (int i = 0; i < e.partOff.length; i++) if (!e.partOff[i] && e.rig.parts.get(i).name.equals("voix")) voices++;
        int ph = voices > 4 ? 0 : voices > 0 ? 1 : 2;
        if (ph > e.phase) {
            e.phase = ph;
            out.fx(FX_BOSS_PHASE, e.x, e.y, e.z, ph);
            shots.clear();
            setState(e, REST, 1.6f);
        }
        float k = Math.min(1, dt * 0.6f);
        e.x += ((float) Math.sin(time * 0.17f) * 3 - e.x) * k;
        e.z += (-6.2f + (float) Math.cos(time * 0.23f) * 0.8f - e.z) * k;
        e.y += (1.1f + (float) Math.sin(time * 0.6f) * 0.35f - e.y) * k;
        face(e, dt, 1);
        if (e.state == MOVE) {
            if (e.t > 1.4f) {
                e.attack = rnd.nextInt(4);
                setState(e, AIM, 1.15f * tele(e));
                e.attacker = true;
                out.fx(FX_CHARGE, e.x, e.y, e.z, 1);
            }
        } else if (e.state == AIM) {
            e.aim = Math.min(1, e.t / e.stateLen);
            if (e.t > e.stateLen) {
                e.state = FIRE;
                e.t = 0;
                e.cool = 0;
                e.shots = e.attack == 0 ? 14 + 5 * e.phase : e.attack == 1 ? 3 + e.phase : e.attack == 2 ? 2 : 6;
            }
        } else if (e.state == FIRE) {
            if (e.cool <= 0 && e.shots > 0) {
                e.shots--;
                muzzle(e, false);
                if (e.attack == 0) {
                    // Spirale d'orbes lents : lire la figure et se pencher au bon moment
                    Shot s = shoot(e, Shot.BOLT, 6.2f, 10, 0);
                    double a = e.shots * 0.9;
                    float w = 0.09f;
                    s.vx += (float) Math.cos(a) * w * 6.2f;
                    s.vy += (float) Math.sin(a) * w * 6.2f;
                    e.cool = 0.13f;
                } else if (e.attack == 1) {
                    for (int i = -2; i <= 2; i++) {
                        Shot s = shoot(e, Shot.ORB, 5, 17, 0);
                        float c = (float) Math.cos(i * 0.16), sn = (float) Math.sin(i * 0.16), vx = s.vx * c + s.vz * sn;
                        s.vz = -s.vx * sn + s.vz * c;
                        s.vx = vx;
                    }
                    e.cool = 0.75f;
                } else if (e.attack == 2) {
                    if (minions() < 4) spawnNear(e, new int[]{SCOUT, WASP, HOUND, LANCER}[rnd.nextInt(3 + (e.phase > 0 ? 1 : 0))], 2);
                    e.cool = 0.8f;
                } else {
                    Shot s = shoot(e, Shot.MISSILE, 4.8f, 13, 0.6f);
                    s.vy += 1.5f;
                    e.cool = 0.2f;
                }
            }
            if (e.shots <= 0) setState(e, REST, 1.5f - 0.35f * e.phase);
        } else if (e.t > e.stateLen) setState(e, MOVE, 2);
    }

    // --- Projectiles ---

    private void updateShots(float dt) {
        for (Shot s : new ArrayList<>(shots)) {
            if (!shots.contains(s)) continue;
            s.age += dt;
            if (s.caught) {
                float a = time * 5 + s.orbit * 2.2f;
                float cx = handPos[0] + aimDir[0] * 0.95f, cy = handPos[1] + aimDir[1] * 0.95f + 0.12f, cz = handPos[2] + aimDir[2] * 0.95f;
                float k = Math.min(1, dt * 10 / Math.max(0.3f, timeScale));
                s.x += (cx + (float) Math.cos(a) * 0.2f - s.x) * k;
                s.y += (cy + (float) Math.sin(a) * 0.2f - s.y) * k;
                s.z += (cz + (float) Math.cos(a + 1) * 0.12f - s.z) * k;
                continue;
            }
            s.life -= dt;
            if (s.life <= 0) {
                shots.remove(s);
                continue;
            }
            if (s.thrown) {
                if (s.target != null && s.target.alive()) steer(s, s.target.x, s.target.cy(), s.target.z, 19, dt * 12);
                s.x += s.vx * dt;
                s.y += s.vy * dt;
                s.z += s.vz * dt;
                for (Enemy e : enemies) {
                    if (!solid(e) || M4.len(e.x - s.x, e.cy() - s.y, e.z - s.z) > e.rig.radius * e.size * 0.62f + 0.12f) continue;
                    float[] v = {s.vx / 19, s.vy / 19, s.vz / 19};
                    shots.remove(s);
                    returned++;
                    boolean was = e.alive();
                    float d = 62 * (1 + 0.25f * cfg.suit[2]) * (s.kind == Shot.SMALL ? 0.6f : 1);
                    e.shieldBy = 0;
                    damage(e, bodyPart(e), d, s.x, s.y, s.z, v, 0.9f, Weapons.COUNT);
                    if (was && !e.alive()) style("RENVOYÉ", 140, s.x, s.y + 0.4f, s.z);
                    else out.text("RENVOI", s.x, s.y + 0.3f, s.z, 0x80E0FF, 0.7f);
                    if (s.kind == Shot.SHELL || s.kind == Shot.ORB) explode(s.x, s.y, s.z, 1.7f, 50, false);
                    break;
                }
                continue;
            }
            if (s.kind == Shot.SHELL) s.vy -= 5 * dt;
            if (s.kind == Shot.MISSILE && s.age > 0.35f && s.age < 2.3f) {
                steer(s, leanX, -0.1f, leanZ, 6.2f, dt * 1.7f);
            }
            s.x += s.vx * dt;
            s.y += s.vy * dt;
            s.z += s.vz * dt;
            if (beacon != null && beacon.hp > 0 && Math.hypot(s.x - beacon.x, s.z - beacon.z) < 0.4f && s.y < beacon.y + 1.7f) {
                beacon.hp -= s.dmg * D_DMG[cfg.difficulty] * 0.8f;
                beacon.flash = 1;
                shots.remove(s);
                out.fx(FX_WALL, s.x, s.y, s.z, 1);
                if (beacon.hp <= 0) {
                    beacon.hp = 0;
                    explode(beacon.x, beacon.y + 0.8f, beacon.z, 2, 0, false);
                    over = true;
                    out.fx(FX_DEAD, beacon.x, 0, beacon.z, 2);
                }
                continue;
            }
            // Joueur : capsule tête-buste, déplacée par l'esquive
            float dx = s.x - leanX, dz = s.z - leanZ, y0 = leanY + 0.08f, y1 = leanY - 0.55f;
            float cy = M4.clamp(s.y, y1, y0), d = M4.len(dx, s.y - cy, dz);
            if (d < 0.2f + s.r) {
                shots.remove(s);
                hurt(s.dmg, s.x - s.vx, s.z - s.vz);
                continue;
            }
            boolean away = dx * s.vx + dz * s.vz > 0;
            if (away && !s.grazed && d < 0.75f) {
                s.grazed = true;
                out.fx(FX_GRAZE, s.x, s.y, s.z, 0.6f);
                if (Math.abs(leanX) + Math.abs(leanZ) > 0.25f) style("ESQUIVE", 40, s.x - s.vx * 0.12f, s.y + 0.1f, s.z - s.vz * 0.12f);
            }
            if (s.y < cfg.floor) {
                shots.remove(s);
                out.fx(s.kind == Shot.SHELL ? FX_BOOM : FX_WALL, s.x, cfg.floor, s.z, 0.7f);
                if (s.kind == Shot.SHELL && Math.hypot(s.x - leanX, s.z - leanZ) < 1.2f) hurt(s.dmg * 0.6f, s.x, s.z);
            }
        }
    }

    private void steer(Shot s, float tx, float ty, float tz, float speed, float k) {
        float dx = tx - s.x, dy = ty - s.y, dz = tz - s.z, l = Math.max(0.01f, M4.len(dx, dy, dz));
        k = Math.min(1, k);
        s.vx += (dx / l * speed - s.vx) * k;
        s.vy += (dy / l * speed - s.vy) * k;
        s.vz += (dz / l * speed - s.vz) * k;
    }

    private void updateRounds(float dt) {
        for (Round r : new ArrayList<>(rounds)) {
            r.life -= dt;
            r.px = r.x;
            r.py = r.y;
            r.pz = r.z;
            if (r.missile) {
                if (r.target == null || !r.target.alive()) r.target = salvoTarget(0);
                float sp = 9 + (4 - r.life) * 14;
                if (r.target != null && r.life < 3.75f) {
                    float dx = r.target.x - r.x, dy = r.target.cy() - r.y, dz = r.target.z - r.z, l = Math.max(0.01f, M4.len(dx, dy, dz));
                    float k = Math.min(1, dt * (6 + (4 - r.life) * 8));
                    r.vx += (dx / l * sp - r.vx) * k;
                    r.vy += (dy / l * sp - r.vy) * k;
                    r.vz += (dz / l * sp - r.vz) * k;
                }
            } else {
                r.vy -= 3.2f * dt;
            }
            float[] v = {r.vx * dt, r.vy * dt, r.vz * dt};
            float step = M4.len(v[0], v[1], v[2]);
            boolean boom = r.life <= 0;
            if (step > 0) {
                v[0] /= step;
                v[1] /= step;
                v[2] /= step;
                RayHit h = cast(r.x, r.y, r.z, v, null, 0.09f);
                if (h != null && h.t <= step + 0.05f) {
                    r.x += v[0] * h.t;
                    r.y += v[1] * h.t;
                    r.z += v[2] * h.t;
                    if (h.rift != null) hitAnchor(h.rift, h.anchor, r.dmg);
                    else if (h.shot != null) intercept(h.shot);
                    else damage(h.e, h.part, r.dmg * 0.6f, r.x, r.y, r.z, v, 0.6f, Weapons.COMET);
                    shotsHit += r.missile ? 0 : 1;
                    boom = true;
                }
            }
            if (!boom) {
                r.x += r.vx * dt;
                r.y += r.vy * dt;
                r.z += r.vz * dt;
                boom = r.y < cfg.floor;
            }
            if (boom) {
                rounds.remove(r);
                explode(r.x, Math.max(cfg.floor + 0.1f, r.y), r.z, r.splash, r.dmg * 0.75f, false);
            }
        }
    }

    private void updateDebris(float dt) {
        for (Debris d : new ArrayList<>(debris)) {
            d.life -= dt;
            if (d.caught) {
                d.life = 5;
                float a = time * 4 + d.orbit * 2.2f;
                float cx = handPos[0] + aimDir[0] * 1.15f, cy = handPos[1] + aimDir[1] * 1.15f + 0.15f, cz = handPos[2] + aimDir[2] * 1.15f;
                float k = Math.min(1, dt * 8 / Math.max(0.3f, timeScale));
                d.x += (cx + (float) Math.cos(a) * 0.3f - d.x) * k;
                d.y += (cy + (float) Math.sin(a) * 0.3f - d.y) * k;
                d.z += (cz - d.z) * k;
                d.ax += dt * 3;
                d.ay += dt * 2;
                continue;
            }
            if (d.thrown) {
                if (d.target != null && d.target.alive()) {
                    float dx = d.target.x - d.x, dy = d.target.cy() - d.y, dz = d.target.z - d.z, l = Math.max(0.01f, M4.len(dx, dy, dz)), k = Math.min(1, dt * 9);
                    d.vx += (dx / l * 17 - d.vx) * k;
                    d.vy += (dy / l * 17 - d.vy) * k;
                    d.vz += (dz / l * 17 - d.vz) * k;
                }
                boolean hit = false;
                for (Enemy e : enemies) {
                    if (!solid(e) || M4.len(e.x - d.x, e.cy() - d.y, e.z - d.z) > e.rig.radius * e.size * 0.62f + 0.2f) continue;
                    float[] v = {d.vx / 17, d.vy / 17, d.vz / 17};
                    returned++;
                    boolean was = e.alive();
                    e.shieldBy = 0;
                    damage(e, bodyPart(e), 75 * (1 + 0.25f * cfg.suit[2]) * Math.max(1, d.size * 0.8f), d.x, d.y, d.z, v, 1, Weapons.COUNT);
                    if (was && !e.alive()) style("FERRAILLE", 160, d.x, d.y + 0.4f, d.z);
                    hit = true;
                    break;
                }
                if (hit) {
                    d.thrown = false;
                    d.vx *= -0.2f;
                    d.vz *= -0.2f;
                    d.vy = 2;
                    d.life = 2;
                }
            } else {
                d.vy -= 9.8f * dt;
            }
            d.x += d.vx * dt;
            d.y += d.vy * dt;
            d.z += d.vz * dt;
            d.ax += d.wx * dt;
            d.ay += d.wy * dt;
            d.az += d.wz * dt;
            if (d.y < cfg.floor + d.r) {
                d.y = cfg.floor + d.r;
                if (d.vy < -1.6f) out.fx(FX_LAND, d.x, d.y, d.z, 0.15f);
                d.vy = d.vy < -1 ? -d.vy * 0.34f : 0;
                d.vx *= 0.62f;
                d.vz *= 0.62f;
                d.wx *= 0.5f;
                d.wy *= 0.5f;
                d.wz *= 0.5f;
            }
        }
        debris.removeIf(d -> d.life <= 0);
    }

    // --- Animation : pose des os (sert aussi aux zones touchables) ---

    void pose(Enemy e) {
        Rig g = e.rig;
        for (int i = 0; i < g.bones; i++) {
            e.rot[i][0] = e.rot[i][1] = e.rot[i][2] = 0;
            e.off[i][0] = e.off[i][1] = e.off[i][2] = 0;
        }
        float w = e.walk, mv = M4.clamp(e.speedNow / 1.2f, 0, 1), breathe = (float) Math.sin(time * 2 + e.seed);
        float stag = e.state == STAGGER ? (float) Math.sin(M4.clamp(e.t / 0.35f, 0, 1) * Math.PI) : 0;
        float drop = 0;
        switch (e.type) {
            case SCOUT:
            case BASTION:
            case LANCER:
            case COLOSSUS:
            case ARCHON: {
                // Os : 0 bassin, 1 torse, 2 tête, 3-4 bras g., 5-6 bras d., 7-9 jambe g., 10-12 jambe d.
                float st = 0.55f * mv;
                for (int k = 0; k < 2; k++) {
                    int b = 7 + k * 3;
                    float ph = w + (k == 0 ? 0 : (float) Math.PI), s = (float) Math.sin(ph), lift = Math.max(0, (float) Math.cos(ph));
                    if (g.human) {
                        float bend = 0.2f + (e.state == AIM || e.state == FIRE ? 0.12f : 0);
                        float front = (k == 0 ? -0.18f : 0.16f) * (1 - mv);       // garde : un pied devant
                        e.rot[b][0] = -bend + front - s * 0.5f * mv - lift * 0.3f * mv;
                        e.rot[b + 1][0] = bend * 2 + lift * 0.85f * mv;
                        e.rot[b + 2][0] = -bend - front + s * 0.32f * mv - lift * 0.35f * mv;
                        e.rot[b][2] = (k == 0 ? -1 : 1) * 0.045f;
                        e.rot[b][1] = (k == 0 ? -1 : 1) * 0.16f * (1 - mv);
                        continue;
                    }
                    e.rot[b][0] = -0.52f - s * st - lift * 0.35f * mv;
                    e.rot[b + 1][0] = 1.02f + lift * 0.75f * mv;
                    e.rot[b + 2][0] = -0.5f + s * st - lift * 0.3f * mv;
                    e.rot[b][2] = (k == 0 ? -1 : 1) * 0.07f;
                }
                drop = (g.human ? 0.035f : 0.09f) + Math.abs((float) Math.sin(w)) * 0.035f * mv;
                if (g.human) e.rot[0][2] = (float) Math.sin(w) * 0.05f * mv;
                e.rot[1][0] = 0.1f + 0.03f * breathe + 0.08f * mv - 0.3f * stag;
                e.rot[1][1] = (float) Math.sin(w) * 0.13f * mv;
                e.rot[2][0] = -0.05f - 0.35f * stag;
                e.rot[2][1] = (float) Math.sin(time * 0.7f + e.seed) * 0.12f;
                // Bras gauche : balancier ; bras armé : se lève pour viser
                float raise = e.state == AIM || e.state == FIRE ? M4.smooth(0, 0.35f, e.state == FIRE ? 1 : e.aim) : 0;
                e.rot[3][0] = -0.25f + (float) Math.sin(w) * 0.5f * mv;
                e.rot[3][2] = -0.14f;
                e.rot[4][0] = -0.75f;
                e.rot[5][0] = M4.lerp(-0.2f - (float) Math.sin(w) * 0.4f * mv, -0.95f, raise);
                e.rot[5][2] = M4.lerp(0.14f, -0.02f, raise);
                e.rot[6][0] = M4.lerp(-0.8f, -0.57f, raise) - e.recoil * 0.22f * raise;
                if (disarmed(e)) {
                    float sw = e.state == AIM ? e.aim : 0;
                    e.rot[3][0] = -0.6f - 1.9f * sw + e.recoil * 1.6f;
                    e.rot[4][0] = -0.5f;
                }
                if (e.type == BASTION || e.type == COLOSSUS) {
                    // Bouclier devant soi
                    float open = e.type == BASTION && (e.state == AIM || e.state == FIRE) ? raise : 0;
                    e.rot[3][0] = -0.75f;
                    e.rot[3][1] = -0.35f - open * 0.65f;
                    e.rot[3][2] = 0.25f - open * 0.3f;
                    e.rot[4][0] = -0.85f;
                    e.rot[13][0] = 0.05f;
                }
                if (e.type == COLOSSUS) {
                    e.rot[14][0] = e.rot[15][0] = e.attack == 2 && (e.state == AIM || e.state == FIRE) ? -0.45f : 0;
                    if (e.attack == 1 && e.state == AIM) {
                        e.rot[5][0] = -2.4f * e.aim;
                        e.rot[1][0] -= 0.25f * e.aim;
                    }
                }
                if (e.type == ARCHON) e.rot[13][2] = time * 0.6f;
                int lost = legsLost(e);
                if (lost > 0) {
                    drop += 0.42f;
                    e.rot[0][2] = e.off("jambe gauche") ? -0.3f : 0.3f;
                    e.rot[1][0] += 0.3f;
                }
                break;
            }
            case HOUND: {
                // 0 corps, 1 cou, 2 tête, 3 mâchoire, 4 queue, 5-12 pattes
                float run = M4.clamp(e.speedNow / 2.5f, 0, 1), crouch = e.state == AIM ? e.aim : 0;
                for (int k = 0; k < 4; k++) {
                    int b = 5 + k * 2;
                    boolean front = k < 2;
                    float ph = w * 1.4f + (k == 1 ? 0.5f : k == 2 ? 3.4f : k == 3 ? 2.9f : 0), s = (float) Math.sin(ph), l = Math.max(0, (float) Math.cos(ph));
                    e.rot[b][0] = (front ? 0.22f : -0.24f) + s * 0.75f * run - crouch * (front ? 0.5f : -0.5f);
                    e.rot[b + 1][0] = (front ? -0.35f : 0.42f) - (front ? 1 : -1) * l * 0.7f * run + crouch * (front ? 1f : -0.95f);
                    if (e.state == LEAP) {
                        e.rot[b][0] = front ? -1.15f : 0.95f;
                        e.rot[b + 1][0] = front ? 0.3f : -0.4f;
                    }
                }
                drop = 0.02f + crouch * 0.12f - Math.abs((float) Math.sin(w * 1.4f)) * 0.05f * run;
                e.rot[0][0] = e.state == LEAP ? (e.vy > 0 ? -0.35f : 0.3f) : -crouch * 0.12f + (float) Math.sin(w * 1.4f) * 0.08f * run;
                e.rot[1][0] = -0.1f - 0.25f * crouch - 0.5f * stag;
                e.rot[2][0] = 0.15f + 0.1f * breathe * 0.4f;
                e.rot[3][0] = e.state == LEAP ? 0.75f : e.state == AIM ? 0.4f * e.aim : 0.06f + 0.05f * breathe;
                e.rot[4][0] = 0.1f + (float) Math.sin(time * 5 + e.seed) * 0.15f;
                e.rot[4][1] = (float) Math.sin(time * 3.4f + e.seed) * 0.4f;
                break;
            }
            case WASP:
                e.rot[0][0] = 0.12f + 0.05f * breathe - 0.25f * e.recoil * 0.4f + stag * 0.7f;
                e.rot[0][2] = e.lean;
                e.rot[1][0] = -0.12f;
                e.rot[1][1] = (float) Math.sin(time * 1.7f + e.seed) * 0.35f * (e.state == AIM ? 0 : 1);
                for (int k = 0; k < 4; k++) e.rot[2 + k][1] = time * 38 * (k % 2 == 0 ? 1 : -1);
                e.rot[6][0] = 0.1f - e.recoil * 0.15f;
                e.rot[7][0] = 0.25f * breathe;
                break;
            case URCHIN:
                e.rot[1][0] = e.walk * 0.9f;
                e.rot[1][1] = e.seed;
                e.off[0][1] = Math.abs((float) Math.sin(e.walk * 0.7f)) * 0.08f;
                break;
            case WEAVER:
                e.rot[0][0] = 0.08f * breathe;
                e.rot[1][1] = time * 1.3f;
                for (int k = 0; k < 6; k++) {
                    double a = Math.PI * k / 3;
                    float s = (float) Math.sin(time * 2.1f + k * 1.1f) * 0.28f - 0.12f;
                    e.rot[2 + k * 2][0] = (float) -Math.sin(a) * s;
                    e.rot[2 + k * 2][2] = (float) Math.cos(a) * s;
                    e.rot[3 + k * 2][0] = (float) -Math.sin(a) * s * 1.4f;
                    e.rot[3 + k * 2][2] = (float) Math.cos(a) * s * 1.4f;
                }
                break;
            case MORTAR: {
                float raise = e.state == AIM ? e.aim : e.state == REST ? 1 - Math.min(1, e.t) : 0;
                e.rot[1][0] = M4.lerp(0.95f, 0.5f, raise);
                e.off[1][1] = -e.recoil * 0.08f;
                for (int k = 0; k < 3; k++) {
                    float ph = w * 1.5f + k * 2.1f;
                    e.off[2 + k * 2][1] = Math.max(0, (float) Math.sin(ph)) * 0.06f * mv;
                    e.rot[2 + k * 2][1] = (float) Math.cos(ph) * 0.2f * mv;
                }
                drop = -0.02f + 0.02f * breathe - stag * 0.05f;
                e.rot[0][0] = stag * -0.2f;
                break;
            }
            case MATRIARCH: {
                float f = (float) Math.sin(time * 1.6f) * 0.22f;
                e.rot[0][0] = 0.12f + 0.05f * breathe + stag * 0.35f;
                e.rot[0][2] = e.lean;
                e.rot[1][2] = -f;
                e.rot[2][2] = -f * 1.3f + 0.1f;
                e.rot[3][2] = f;
                e.rot[4][2] = f * 1.3f - 0.1f;
                e.rot[5][0] = 0.2f;
                e.rot[12][0] = (float) Math.sin(time * 1.6f - 1) * 0.25f;
                e.rot[12][1] = (float) Math.sin(time * 1.1f) * 0.3f;
                for (int k = 0; k < 6; k++) e.off[6 + k][1] = (float) Math.sin(time * 3 + k) * 0.012f;
                break;
            }
            case CHOIR: {
                float sp = 1 + e.phase * 0.5f + (e.state == AIM ? e.aim * 1.4f : 0);
                e.special += 0.016f * sp * timeScale;
                float a = e.special;
                e.rot[1][1] = a * 0.4f;
                e.rot[2][0] = 1.2f + 0.2f * (float) Math.sin(a * 0.5f);
                e.rot[2][1] = a;
                e.rot[3][0] = -0.6f + 0.3f * (float) Math.sin(a * 0.37f);
                e.rot[3][1] = -a * 0.7f;
                e.rot[4][0] = 0.35f;
                e.rot[4][2] = 0.3f * (float) Math.sin(a * 0.3f);
                e.rot[4][1] = a * 0.5f;
                break;
            }
            default:
                break;
        }
        // Matrices
        for (int i = 0; i < g.bones; i++) {
            float[] m = e.world[i];
            int par = g.parent[i];
            if (par < 0) {
                M4.setIdentity(m);
                float up = g.rest > 0 ? (g.rest - drop) * e.size : 0;
                M4.translate(m, e.x + e.hurtX * 0.08f, e.y + up, e.z + e.hurtZ * 0.08f);
                M4.rotY(m, e.yaw);
                M4.scale(m, e.size, e.size, e.size);
                // Bascule sous les coups (dans le repère du corps)
                float c = (float) Math.cos(e.yaw), s = (float) Math.sin(e.yaw);
                M4.rotX(m, (e.hurtX * s + e.hurtZ * c) * 0.35f);
                M4.rotZ(m, -(e.hurtX * c - e.hurtZ * s) * 0.35f);
            } else {
                System.arraycopy(e.world[par], 0, m, 0, 16);
                float[] pv = g.pivot[i];
                M4.translate(m, pv[0], pv[1], pv[2]);
            }
            M4.translate(m, e.off[i][0], e.off[i][1], e.off[i][2]);
            M4.rotY(m, e.rot[i][1]);
            M4.rotX(m, e.rot[i][0]);
            M4.rotZ(m, e.rot[i][2]);
        }
        for (int k = 0; k < g.parts.size(); k++) {
            if (!e.partOff[k]) continue;
            int root = g.parts.get(k).bone;
            for (int i = 0; i < g.bones; i++) if (g.under(i, root)) e.boneScale[i] = 0;
        }
    }

    // --- Robot joueur (essais d'équilibrage et démonstration) ---

    private float botT, botReact, botDelay;
    private Enemy botTarget;

    /** Vise et tire comme un joueur de niveau skill (0..1) ; à appeler avant update. Fait aussi tourner la tête. */
    void bot(float dt, float skill) {
        botT += dt;
        if (botTarget == null || !botTarget.alive() || botReact <= 0) {
            Enemy best = null;
            float bs = -1e9f;
            for (Enemy e : enemies) {
                if (!solid(e) || e.state == HELD) continue;
                float s = -e.dist + (e.attacker ? 6 * skill : 0) + (e.type == WEAVER ? 4 : 0) + (e.onScreen ? 4 : 0) - (e.shieldBy > 0 ? 5 : 0) + (e == botTarget ? 1.5f : 0);
                if (s > bs) {
                    bs = s;
                    best = e;
                }
            }
            if (best != botTarget) botDelay = (best != null && !best.onScreen ? 0.55f : 0.3f) * (1.5f - skill);
            botTarget = best;
            botReact = 0.8f - 0.4f * skill;
        }
        botReact -= dt;
        botDelay -= dt;
        float tx = 0, ty = -0.2f, tz = -5;
        boolean onAnchor = false;
        if (botTarget != null) {
            Enemy e = botTarget;
            int want = -1;
            for (int i = 0; i < e.rig.hits.size(); i++) {
                Rig.Hit h = e.rig.hits.get(i);
                if (e.partOff[h.part]) continue;
                Rig.Part pt = e.rig.parts.get(h.part);
                if (pt.armor || e.type == CHOIR && pt.name.equals("noyau") && e.phase == 0) continue;
                if (want < 0 || pt.crit && ((e.seed + (int) botT) % 10) < skill * 10) want = i;
            }
            if (want >= 0) {
                Rig.Hit h = e.rig.hits.get(want);
                M4.point(e.world[h.bone], h.x, h.y, h.z, p);
                tx = p[0];
                ty = p[1];
                tz = p[2];
            }
        } else {
            for (Rift f : rifts) for (int i = 0; i < f.anchors; i++) if (f.ahp[i] > 0) {
                tx = f.ax[i];
                ty = f.ay[i];
                tz = f.az[i];
                onAnchor = true;
            }
        }
        float err = (1 - skill) * 0.11f + 0.016f;
        float dx = tx - handPos[0], dy = ty - handPos[1], dz = tz - handPos[2], l = M4.len(dx, dy, dz);
        dx = dx / l + (float) Math.sin(botT * 5.1) * err;
        dy = dy / l + (float) Math.cos(botT * 4.3) * err;
        dz = dz / l + (float) Math.sin(botT * 3.7 + 1) * err;
        float turn = Math.min(1, dt * (botDelay > 0 ? 0.3f : 2 + 4 * skill));
        aimDir[0] += (dx - aimDir[0]) * turn;
        aimDir[1] += (dy - aimDir[1]) * turn;
        aimDir[2] += (dz - aimDir[2]) * turn;
        M4.norm(aimDir);
        float dot = aimDir[0] * dx + aimDir[1] * dy + aimDir[2] * dz;
        boolean shoot = (botTarget != null || onAnchor) && dot > 0.985f && botDelay < 0;
        int w = weapon();
        if (w == Weapons.NEEDLE) shoot = shoot && charge < 0.95f;
        if (reload > 0) shoot = skill > 0.6f && reloadProgress() > 0.5f && reloadProgress() < 0.56f;
        trigger = shoot;
        // Esquive des projectiles proches
        float roll = 0;
        for (Shot s : shots) {
            if (s.caught || s.thrown) continue;
            float d = M4.len(s.x, s.y, s.z), v = M4.len(s.vx, s.vy, s.vz);
            if (d / v < 0.55f && (s.hashCode() % 100) < skill * 70) roll = (s.hashCode() & 1) == 0 ? 0.45f : -0.45f;
        }
        for (Enemy e : enemies) if (e.state == AIM && e.type == LANCER && e.aim > 0.8f && (e.seed % 10) < skill * 9) roll = 0.45f;
        int near = 0;
        for (Shot s : shots) if (!s.caught && !s.thrown && M4.len(s.x, s.y, s.z) < 5) near++;
        gauntlet = skill > 0.45f && (near >= 3 || gauntlet && near > 0) && gauntletE > 0.15f;
        if (overdriveE >= 1 && enemies.size() >= 4) activateOverdrive();
        if (salvoE >= 1 && enemies.size() >= 3) launchSalvo();
        // Tête : suit la visée, avec le roulis d'esquive
        float yaw = (float) Math.atan2(-aimDir[0], -aimDir[2]), pitch = (float) Math.asin(aimDir[1]) * 0.7f;
        float[] m = M4.identity();
        M4.rotY(m, yaw);
        M4.rotX(m, pitch);
        botRoll += (roll - botRoll) * Math.min(1, dt * 10);
        M4.rotZ(m, botRoll);
        for (int r = 0; r < 3; r++) for (int c = 0; c < 3; c++) head[r * 3 + c] = m[c * 4 + r];
    }

    private float botRoll;
}
