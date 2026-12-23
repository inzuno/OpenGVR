package org.opengvr.exo;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** Déroulement d'une partie : vagues d'une mission, survie sans fin, entraînement. */
class Director {
    static final int CAMPAIGN = 0, SURVIVAL = 1, TRAINING = 2, DAILY = 3;
    final Sim sim;
    final Missions.Mission mission;
    final int mode;
    int wave = -1;                    // vague en cours (0..)
    float t, waveT, pause = 2.6f, endT = -1;
    boolean done;
    private final List<Missions.Group> pending = new ArrayList<>();
    private float nextGroup;
    private final Random rnd;
    Sim.Enemy boss;
    int lesson;
    float lessonT, lessonHold;
    String objective = "", lessonText = "";
    private int lastCount;

    Director(Sim s, int mode, Missions.Mission m, long seed) {
        sim = s;
        this.mode = mode;
        mission = m;
        rnd = new Random(seed);
        if (m != null) {
            if (m.kind == Missions.PROTECT) s.placeBeacon(m.param);
            s.out.say(m.start, false);
        } else if (mode == TRAINING) {
            s.out.say("Bienvenue, pilote. Vérification de la combinaison.", false);
        } else {
            s.out.say("Survie. Tenez le plus longtemps possible.", false);
        }
    }

    float remaining() {
        return mission != null && mission.seconds > 0 ? Math.max(0, mission.seconds - t) : -1;
    }

    private int anchorsLeft() {
        int n = 0;
        for (Sim.Rift f : sim.rifts) for (int i = 0; i < f.anchors; i++) if (f.ahp[i] > 0) n++;
        return n;
    }

    void update(float real) {
        float dt = real * sim.timeScale;
        if (sim.over || done) return;
        if (endT >= 0) {
            endT -= real;
            if (endT < 0) done = true;
            return;
        }
        t += dt;
        if (mode == TRAINING) {
            training(real);
            return;
        }
        waveT += dt;
        // Groupes en attente
        if (!pending.isEmpty()) {
            nextGroup -= dt;
            int cap = sim.cfg.difficulty >= 2 ? 11 : 9;
            if (nextGroup <= 0 && sim.enemies.size() < cap) {
                Missions.Group g = pending.remove(0);
                int n = Math.max(1, Math.round(g.count * sim.cfg.countMod));
                for (int i = 0; i < n; i++) {
                    float k = n == 1 ? 0 : (float) i / (n - 1) - 0.5f;
                    sim.spawn(g.type, wrap(g.az + k * g.spread + (rnd.nextFloat() - 0.5f) * 12), g.dist + rnd.nextFloat() * 0.8f);
                }
                nextGroup = pending.isEmpty() ? 0 : pending.get(0).delay;
            }
        }
        int kind = mission == null ? Missions.HOLD : mission.kind;
        boolean clear = pending.isEmpty() && sim.enemies.isEmpty();
        if (mission == null) {
            objective = "Vague " + Math.max(1, wave + 1);
            if (clear || pending.isEmpty() && waveT > 26) {
                pause -= real;
                if (pause <= 0) {
                    wave++;
                    generate(wave);
                    pause = 2.2f;
                }
            }
            return;
        }
        if (kind == Missions.BOSS) {
            if (boss == null) {
                pause -= real;
                if (pause <= 0) {
                    boss = sim.spawn(mission.boss, 0, mission.boss == Sim.CHOIR ? 6.4f : 7.5f);
                    wave = 0;
                }
                objective = "Contact imminent";
            } else {
                objective = Sim.NAMES[boss.type];
                if (!boss.alive()) finish();
            }
            return;
        }
        if (kind == Missions.CLOSE) {
            if (wave < 0) {
                pause -= real;
                if (pause <= 0) {
                    int n = mission.arena == 2 ? 4 : 3;
                    float arc = Math.min(sim.cfg.arc, n == 4 ? 180 : 75);
                    for (int i = 0; i < n; i++) sim.addAnchoredRift(n == 4 ? wrap(20 + i * arc * 2 / n) : -arc + arc * i, 6.6f, mission.param * 0.55f);
                    startWave(0);
                }
                return;
            }
            int left = anchorsLeft();
            objective = "Ancres restantes : " + left;
            if (left == 0 && clear) finish();
            else if (left > 0 && (clear || pending.isEmpty() && sim.enemies.size() < 2 || waveT > 24 && sim.enemies.size() < 7)) startWave((wave + 1) % mission.waves.size());
            else if (left != lastCount && left % 3 == 0 && left > 0) sim.out.say("Faille refermée.", false);
            lastCount = left;
            return;
        }
        if (kind == Missions.HOLD || kind == Missions.PROTECT) {
            objective = kind == Missions.PROTECT ? "Protéger la balise" : "Tenir la position";
            if (t >= mission.seconds) {
                for (Sim.Enemy e : new ArrayList<>(sim.enemies)) if (e.alive()) sim.kill(e, new float[]{0, 1, 0}, null, 0);
                sim.shots.clear();
                finish();
                return;
            }
            if (clear || pending.isEmpty() && (waveT > 17 || sim.enemies.size() < 2)) {
                pause -= real;
                if (pause <= 0) {
                    startWave((wave + 1) % mission.waves.size());
                    pause = 1.2f;
                }
            }
            return;
        }
        // Élimination
        objective = "Vague " + Math.max(1, wave + 1) + " / " + mission.waves.size();
        if (clear) {
            if (wave + 1 >= mission.waves.size()) {
                finish();
                return;
            }
            pause -= real;
            if (pause <= 0) {
                startWave(wave + 1);
                pause = 2.4f;
            }
        }
    }

    private static float wrap(float a) {
        while (a > 180) a -= 360;
        while (a < -180) a += 360;
        return a;
    }

    private void startWave(int i) {
        wave = i;
        waveT = 0;
        pending.clear();
        pending.addAll(mission.waves.get(i));
        nextGroup = 0;
        sim.out.fx(Sim.FX_WAVE, 0, 0, 0, i);
    }

    private void finish() {
        endT = 3.2f;
        for (Sim.Enemy e : new ArrayList<>(sim.enemies)) if (e.alive() && !e.boss) sim.kill(e, new float[]{0, 1, 0}, null, 0);
        sim.shots.clear();
        sim.out.fx(Sim.FX_CLEAR, 0, 0, 0, 1);
        sim.out.say(mission.end, true);
    }

    /** Survie : budget croissant réparti entre des types de plus en plus variés ; un chef toutes les dix vagues. */
    private void generate(int n) {
        waveT = 0;
        pending.clear();
        nextGroup = 0;
        sim.out.fx(Sim.FX_WAVE, 0, 0, 0, n);
        if (n > 0 && n % 5 == 0) sim.hull = Math.min(sim.hullMax, sim.hull + sim.hullMax * 0.25f);
        if ((n + 1) % 10 == 0) {
            int[] b = {Sim.COLOSSUS, Sim.ARCHON, Sim.MATRIARCH, Sim.CHOIR};
            pending.add(new Missions.Group(0, b[(n / 10) % 4], 1, 0, 0, 7.5f));
            sim.out.say("Signature massive en approche.", true);
            return;
        }
        float budget = 2.4f + n * 0.85f;
        float[] cost = {1, 2.4f, 1.9f, 1.3f, 1.1f, 0.6f, 1.7f, 2};
        int[] unlock = {0, 4, 5, 1, 1, 2, 6, 7};
        float spread = Math.min(330, 70 + n * 28);
        int groups = 0;
        while (budget > 0.5f && groups < 7) {
            int ty = rnd.nextInt(8);
            if (unlock[ty] > n || cost[ty] > budget + 0.6f) {
                budget -= 0.02f;
                continue;
            }
            int c = 1 + rnd.nextInt(Math.max(1, Math.min(ty == Sim.URCHIN ? 5 : 3, (int) (budget / cost[ty]))));
            pending.add(new Missions.Group(groups == 0 ? 0 : 1.8f + rnd.nextFloat() * 2.4f, ty, c, (rnd.nextFloat() - 0.5f) * spread,
                    20 + rnd.nextFloat() * 60, ty == Sim.LANCER ? 9 : ty == Sim.MORTAR ? 8 : 5.6f + rnd.nextFloat() * 1.4f));
            budget -= cost[ty] * c;
            groups++;
        }
        if (pending.isEmpty()) pending.add(new Missions.Group(0, 0, 2, 0, 40, 6));
    }

    // --- Entraînement : une chose à la fois, sans pouvoir échouer ---

    static final String[] LESSONS = {
            "Regardez autour de vous. Les écrans de gauche et de droite montrent tout ce qui est hors de la vitre.",
            "Détruisez les cibles : gâchette pour tirer.",
            "Visez les points lumineux et la tête : les pièces se détachent.",
            "Une cible est apparue hors champ. Suivez l'écran latéral.",
            "Penchez la tête sur le côté pour esquiver les tirs.",
            "Clic du pavé maintenu : le Gantelet attrape les projectiles. Relâchez pour les renvoyer.",
            "Pendant la recharge, appuyez sur la gâchette quand le curseur passe dans la zone claire.",
            "Glissez vers la gauche ou la droite pour changer d'arme.",
            "Glissez vers le haut : Surcharge. Le temps ralentit.",
            "Glissez vers le bas : Salve de micro-missiles."};
    private int mark;

    private void next(String done) {
        lesson++;
        lessonT = 0;
        lessonHold = 0;
        sim.out.fx(Sim.FX_STAR, 0, 0, 0, 1);
        if (done != null) sim.out.text(done, 0, 0.2f, -4, 0x80FFB0, 1.2f);
    }

    private void training(float real) {
        lessonT += real;
        sim.hull = sim.hullMax;
        objective = "Entraînement " + Math.min(lesson + 1, LESSONS.length) + " / " + LESSONS.length;
        lessonText = lesson < LESSONS.length ? LESSONS[lesson] : "";
        if (lessonT <= real && lesson < LESSONS.length) sim.out.say(LESSONS[lesson], true);
        int alive = sim.enemies.size();
        switch (lesson) {
            case 0:
                float yaw = Math.abs((float) Math.atan2(sim.head[2], sim.head[8]));
                lessonHold = Math.max(lessonHold, yaw);
                if (lessonHold > 1f && lessonT > 5 || lessonT > 14) next("Parfait");
                break;
            case 1:
                if (lessonT > 1.5f && mark != 1) {
                    mark = 1;
                    for (int i = -1; i <= 1; i++) dummy(i * 24, 5.5f, Sim.SCOUT);
                } else if (mark == 1 && alive == 0) next("Bien");
                break;
            case 2:
                if (lessonT > 1 && mark != 2) {
                    mark = 2;
                    lessonHold = sim.partsOff;
                    dummy(-15, 5, Sim.SCOUT);
                    dummy(15, 5, Sim.BASTION);
                } else if (mark == 2 && alive == 0) next(sim.partsOff > lessonHold ? "Démonté" : "Bien");
                break;
            case 3:
                if (lessonT > 1.5f && mark != 3) {
                    mark = 3;
                    float side = Math.min(sim.cfg.arc, 110);
                    dummy(side, 5, Sim.WASP);
                    dummy(-side, 5, Sim.WASP);
                } else if (mark == 3 && alive == 0) next("Trouvés");
                break;
            case 4:
            case 5:
                if (mark != 4 + lesson * 10) {
                    mark = 4 + lesson * 10;
                    lessonHold = lesson == 4 ? 0 : sim.returned;
                    sim.enemies.clear();
                    sim.spawn(lesson == 4 ? Sim.SCOUT : Sim.BASTION, 0, 6);
                }
                for (Sim.Enemy e : sim.enemies) e.hp = e.maxHp;
                if (lesson == 4) {
                    if (Math.hypot(sim.leanX, sim.leanZ) > 0.35) lessonHold += real;
                    if (lessonHold > 1.2f && lessonT > 5) {
                        sim.enemies.clear();
                        next("Bien esquivé");
                    }
                } else if (sim.returned > lessonHold) {
                    sim.enemies.clear();
                    sim.shots.clear();
                    next("Renvoyé");
                }
                if (lessonT > 45) {
                    sim.enemies.clear();
                    next(null);
                }
                break;
            case 6:
                if (mark != 6) {
                    mark = 6;
                    lessonHold = sim.perfects;
                    dummy(0, 5, Sim.SCOUT);
                }
                for (Sim.Enemy e : sim.enemies) e.hp = e.maxHp;
                if (sim.perfects > lessonHold || lessonT > 40) {
                    sim.enemies.clear();
                    next(sim.perfects > lessonHold ? "Recharge parfaite" : null);
                }
                break;
            case 7:
                if (mark != 7) {
                    mark = 7;
                    lessonHold = sim.slot;
                    for (int i = -1; i <= 1; i++) dummy(i * 26, 5, Sim.SCOUT);
                }
                if (sim.slot != (int) lessonHold && alive == 0 || lessonT > 45) {
                    sim.enemies.clear();
                    next("Bien");
                }
                break;
            case 8:
                if (mark != 8) {
                    mark = 8;
                    sim.overdriveE = 1;
                    for (int i = -2; i <= 2; i++) sim.spawn(Sim.URCHIN, i * 28, 8);
                }
                if (sim.overdrive > 0) lessonHold = 1;
                if (lessonHold > 0 && alive == 0 || lessonT > 45) {
                    sim.enemies.clear();
                    next("Bien");
                }
                break;
            case 9:
                if (mark != 9) {
                    mark = 9;
                    sim.salvoE = 1;
                    lessonHold = 0;
                    for (int i = -2; i <= 2; i++) dummy(i * 24, 6, i % 2 == 0 ? Sim.SCOUT : Sim.WASP);
                }
                if (alive == 0 || lessonT > 45) {
                    sim.enemies.clear();
                    next("Excellent");
                }
                break;
            default:
                sim.out.say("Combinaison validée. Bonne chasse, pilote.", true);
                sim.out.fx(Sim.FX_CLEAR, 0, 0, 0, 1);
                endT = 3;
        }
    }

    /** Cible d'exercice : elle bouge mais ne tire pas. */
    private void dummy(float az, float dist, int type) {
        Sim.Enemy e = sim.spawn(type, az, dist);
        e.cool = 9999;
        e.hp = e.maxHp = e.maxHp * 0.7f;
    }
}
