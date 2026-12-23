package org.opengvr.exo;

import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;

import org.opengvr.core.ui.Icons;
import org.opengvr.core.ui.UiPanel;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Tous les menus, sur un seul panneau. La partie droite reste libre quand un modèle 3D est montré. */
final class Pages extends UiPanel {
    static final int HOME = 0, CAMPAIGN = 1, ARMORY = 2, BESTIARY = 3, SETTINGS = 4, PAUSE = 5, DOWN = 6, RESULT = 7, SURVIVAL = 8, SUIT = 9, HELP = 10;
    // Identifiants des boutons
    static final int B_BACK = 1, B_CAMPAIGN = 2, B_SURVIVAL = 3, B_DAILY = 4, B_TRAIN = 5, B_ARMORY = 6, B_BESTIARY = 7, B_SETTINGS = 8, B_QUIT = 9, B_PLAY = 10,
            B_RESUME = 11, B_RESTART = 12, B_MENU = 13, B_REBOOT = 14, B_NEXT = 15, B_BUY = 16, B_CARRY = 17, B_SUITPAGE = 18, B_PREV_E = 19, B_NEXT_E = 20, B_SEX = 21, B_HELP = 22,
            B_ARENA = 23, B_AR = 24, B_MISSION = 100, B_WEAPON = 200, B_UP = 220, B_SUIT = 240, B_TAB = 300, B_LESS = 400, B_MORE = 500;

    private static final int CYAN = Color.rgb(99, 216, 255), TEXT = Color.rgb(238, 244, 250), DIM = Color.rgb(176, 196, 212), GOLD = Color.rgb(255, 208, 96),
            GREEN = Color.rgb(112, 240, 160), RED = Color.rgb(255, 92, 76), LINE = Color.argb(150, 70, 130, 165);

    final Profile profile;
    int page = HOME, mission, weapon, enemy, tab, survivalArena;
    boolean fem;
    int from = HOME;               // page d'où l'on a ouvert les réglages
    Profile.Result result;
    Sim lastSim;
    Director lastDir;
    boolean canReboot;

    private final Typeface bold = Typeface.create("sans-serif-condensed", Typeface.BOLD), normal = Typeface.create("sans-serif", Typeface.NORMAL);

    Pages(Profile p) {
        super(1600, 1120);
        profile = p;
    }

    private boolean half() {
        return page == ARMORY || page == BESTIARY;
    }

    void show(int p) {
        page = p;
        rebuild();
    }

    private List<Button> l;

    private void add(int id, int x, int y, int w, int h, String label) {
        l.add(new Button(id, new Rect(x, y, x + w, y + h), label));
    }

    private void add(int id, int x, int y, int w, int h, String label, boolean active) {
        Button b = new Button(id, new Rect(x, y, x + w, y + h), label);
        b.active = active;
        l.add(b);
    }

    void rebuild() {
        l = new ArrayList<>();
        switch (page) {
            case HOME: {
                int x = 90, w = 690, h = 118, y = 262, s = 138;
                add(B_CAMPAIGN, x, y, w, h, "▶ Campagne");
                add(B_SURVIVAL, x, y + s, w, h, "⏱ Survie");
                add(B_DAILY, x, y + 2 * s, w, h, "🌟 Défi du jour");
                add(B_TRAIN, x, y + 3 * s, w, h, "🎯 Entraînement");
                add(B_ARMORY, 820, y, w, h, "🔫 Armurerie");
                add(B_BESTIARY, 820, y + s, w, h, "👁 Bestiaire");
                add(B_SETTINGS, 820, y + 2 * s, w, h, "⚙ Réglages");
                add(B_HELP, 820, y + 3 * s, w, h, "📖 Commandes");
                add(B_AR, x, y + 4 * s + 20, w, 96, Settings.value(profile, "ar") == 1 ? "📷 Vitre : caméra" : "🌄 Vitre : décor virtuel");
                add(B_QUIT, 820, y + 4 * s + 20, w, 96, "✖ Quitter");
                break;
            }
            case CAMPAIGN:
                for (int i = 0; i < 16; i++) {
                    Button b = new Button(B_MISSION + i, new Rect(60 + i % 4 * 232, 232 + i / 4 * 196, 60 + i % 4 * 232 + 222, 232 + i / 4 * 196 + 108), "");
                    b.active = i == mission;
                    l.add(b);
                }
                add(B_BACK, 60, 1010, 300, 84, "◀ Retour");
                if (profile.unlocked(mission)) add(B_PLAY, 1030, 1000, 510, 100, "▶ Lancer");
                break;
            case SURVIVAL:
                add(B_ARENA, 300, 640, 1000, 100, "🌄 " + Missions.ARENAS[survivalArena]);
                add(B_PLAY, 500, 780, 600, 120, "▶ Lancer");
                add(B_BACK, 60, 1010, 300, 84, "◀ Retour");
                break;
            case ARMORY: {
                for (int i = 0; i < 6; i++) add(B_WEAPON + i, 50 + i % 3 * 312, 200 + i / 3 * 96, 304, 86, Weapons.ALL[i].name, i == weapon);
                if (!profile.owned(weapon)) add(B_BUY, 50, 900, 620, 90, "Acheter : " + num(Weapons.ALL[weapon].price));
                else {
                    add(B_CARRY, 50, 900, 620, 90, profile.carried(weapon) ? "✔ Emportée (ranger)" : "Emporter");
                    for (int a = 0; a < 3; a++) {
                        int lv = profile.up(weapon, a);
                        if (lv < Weapons.MAX_LEVEL) add(B_UP + a, 690, 666 + a * 72, 280, 64, "+ " + num(Weapons.upgradePrice(weapon, lv)));
                    }
                }
                add(B_BACK, 50, 1010, 300, 84, "◀ Retour");
                add(B_SUITPAGE, 370, 1010, 600, 84, "🛡 Combinaison");
                break;
            }
            case SUIT:
                for (int i = 0; i < 6; i++) {
                    int lv = profile.suit(i);
                    if (lv < Weapons.MAX_LEVEL) add(B_SUIT + i, 1190, 216 + i * 126, 350, 84, "+ " + num(Weapons.suitPrice(lv)));
                }
                add(B_BACK, 60, 1010, 300, 84, "◀ Retour");
                break;
            case BESTIARY:
                add(B_PREV_E, 50, 1010, 220, 84, "‹");
                add(B_NEXT_E, 290, 1010, 220, 84, "›");
                if (Sim.rigF(enemy) != null) add(B_SEX, 530, 1010, 440, 84, fem ? "Modèle féminin" : "Modèle masculin");
                add(B_BACK, 50, 910, 460, 84, "◀ Retour");
                break;
            case SETTINGS: {
                for (int i = 0; i < Settings.TABS.length; i++) add(B_TAB + i, 50 + i * 252, 150, 246, 78, Settings.TABS[i], i == tab);
                Settings.Row[] r = Settings.ROWS[tab];
                for (int i = 0; i < r.length; i++) {
                    add(B_LESS + i, 880, 262 + i * 104, 116, 78, "‹");
                    add(B_MORE + i, 1430, 262 + i * 104, 116, 78, "›");
                }
                add(B_BACK, 60, 1010, 300, 84, "◀ Retour");
                break;
            }
            case HELP:
                add(B_BACK, 60, 1010, 300, 84, "◀ Retour");
                break;
            case PAUSE:
                add(B_RESUME, 450, 420, 700, 116, "▶ Reprendre");
                add(B_RESTART, 450, 556, 700, 116, "↺ Recommencer");
                add(B_SETTINGS, 450, 692, 700, 116, "⚙ Réglages");
                add(B_MENU, 450, 828, 700, 116, "⌂ Menu principal");
                break;
            case DOWN: {
                int y = 520;
                if (canReboot) {
                    add(B_REBOOT, 400, y, 800, 124, "⚡ Redémarrer la combinaison");
                    y += 146;
                }
                add(B_RESTART, 400, y, 800, 116, "↺ Recommencer");
                add(B_MENU, 400, y + 138, 800, 116, "⌂ Menu principal");
                break;
            }
            default: {
                boolean next = lastDir != null && lastDir.mode == Director.CAMPAIGN && result.win && mission + 1 < Missions.CAMPAIGN.length;
                if (next) add(B_NEXT, 1000, 980, 540, 104, "▶ Mission suivante");
                add(B_RESTART, next ? 530 : 1000, 980, next ? 450 : 540, 104, "↺ Rejouer");
                add(B_MENU, 60, 980, 450, 104, "⌂ Menu");
            }
        }
        setButtons(l);
    }

    // --- Dessin ---

    static String num(long n) {
        return String.format(Locale.FRANCE, "%,d", n);
    }

    private void text(String s, float x, float y, float size, int color, boolean b, float align) {
        paint.setTypeface(b ? bold : normal);
        paint.setTextSize(size);
        paint.setColor(color);
        paint.setStyle(Paint.Style.FILL);
        float w = align == 0 ? 0 : Icons.measureText(s, paint);
        Icons.drawText(canvas, s, x - w * align, y, paint);
    }

    /** Texte sur plusieurs lignes ; rend l'ordonnée après la dernière. */
    private float wrap(String s, float x, float y, float width, float size, int color) {
        paint.setTypeface(normal);
        paint.setTextSize(size);
        paint.setColor(color);
        StringBuilder cur = new StringBuilder();
        for (String w : s.split(" ")) {
            if (cur.length() > 0 && Icons.measureText(cur + " " + w, paint) > width) {
                Icons.drawText(canvas, cur.toString(), x, y, paint);
                y += size * 1.28f;
                cur.setLength(0);
            }
            if (cur.length() > 0) cur.append(' ');
            cur.append(w);
        }
        Icons.drawText(canvas, cur.toString(), x, y, paint);
        return y + size * 1.28f;
    }

    private void slant(float x0, float y0, float x1, float y1, int color) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(color);
        float k = Math.min((y1 - y0) * 0.42f, (x1 - x0) * 0.3f);
        Path q = new Path();
        q.moveTo(x0, y1);
        q.lineTo(x0 + k, y0);
        q.lineTo(x1, y0);
        q.lineTo(x1 - k, y1);
        q.close();
        canvas.drawPath(q, paint);
    }

    @Override
    protected void drawBackground() {
        float w = half() ? 1010 : pxW;
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.argb(228, 9, 16, 24));
        Path q = new Path();
        q.moveTo(46, 0);
        q.lineTo(w, 0);
        q.lineTo(w, pxH - 46);
        q.lineTo(w - 46, pxH);
        q.lineTo(0, pxH);
        q.lineTo(0, 46);
        q.close();
        canvas.drawPath(q, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(3);
        paint.setColor(LINE);
        canvas.drawPath(q, paint);
        paint.setStyle(Paint.Style.FILL);
    }

    private void title(String s, float y) {
        text(s, 60, y, 74, CYAN, true, 0);
        paint.setColor(LINE);
        canvas.drawRect(60, y + 24, (half() ? 1010 : pxW) - 60, y + 27, paint);
    }

    private void purse(float right, float y) {
        text(num(profile.fragments()) + " fragments", right, y, 40, GOLD, true, 1);
    }

    @Override
    protected void drawExtra() {
        paint.setTypeface(normal);
        switch (page) {
            case HOME:
                text("ExoGVR", 90, 130, 112, TEXT, true, 0);
                text("Le Chœur s'invite chez vous. Enfilez la combinaison.", 92, 200, 40, DIM, false, 0);
                purse(1510, 90);
                text(profile.totalStars() + " / 48 défis", 1510, 146, 40, DIM, false, 1);
                text("Version " + BuildConfig.VERSION_NAME + " · " + Sim.DIFF[Settings.value(profile, "difficulty")], 800, 1090, 32, DIM, false, 0.5f);
                break;
            case CAMPAIGN:
                campaign();
                break;
            case SURVIVAL:
                title("Survie", 110);
                wrap("Des vagues sans fin, un chef toutes les dix. Pas de redémarrage : quand la coque lâche, c'est fini.", 160, 240, 1300, 46, TEXT);
                text("Record : " + num(profile.get("survie", 0)) + " points", 800, 440, 60, GOLD, true, 0.5f);
                text("Meilleure vague : " + profile.get("vague", 0), 800, 520, 46, DIM, false, 0.5f);
                text(Settings.value(profile, "ar") == 1 ? "Décor utilisé si la vitre montre un lieu virtuel" : "Toucher pour changer de lieu", 800, 615, 34, DIM, false, 0.5f);
                break;
            case ARMORY:
                armory();
                break;
            case SUIT:
                title("Combinaison", 110);
                purse(1540, 100);
                for (int i = 0; i < 6; i++) {
                    float y = 250 + i * 126;
                    text(Weapons.SUIT[i], 70, y, 50, TEXT, true, 0);
                    wrap(Weapons.SUIT_DESC[i], 70, y + 40, 850, 31, DIM);
                    pips(960, y - 8, profile.suit(i));
                    if (profile.suit(i) >= Weapons.MAX_LEVEL) text("Au maximum", 1365, y + 12, 40, GREEN, true, 0.5f);
                }
                break;
            case BESTIARY:
                bestiary();
                break;
            case SETTINGS: {
                title("Réglages", 100);
                Settings.Row[] r = Settings.ROWS[tab];
                for (int i = 0; i < r.length; i++) {
                    float y = 262 + i * 104;
                    int v = Settings.value(profile, r[i]);
                    text(r[i].label, 60, y + 24, 38, TEXT, true, 0);
                    paint.setTypeface(normal);
                    float s = 25;
                    paint.setTextSize(s);
                    // Aide sur deux lignes au plus
                    wrap(r[i].hint, 60, y + 53, 805, s, DIM);
                    if (r[i].names == null) {
                        float k = (float) (v - r[i].min) / (r[i].max - r[i].min);
                        slant(1010, y + 50, 1416, y + 70, Color.rgb(36, 50, 62));
                        if (k > 0.03f) slant(1010, y + 50, 1010 + 406 * k, y + 70, CYAN);
                        text(r[i].text(v), 1213, y + 38, 38, TEXT, true, 0.5f);
                    } else {
                        String t = r[i].text(v);
                        paint.setTypeface(bold);
                        paint.setTextSize(40);
                        float w = paint.measureText(t), sz = w > 400 ? 40 * 400 / w : 40;
                        text(t, 1213, y + 54, sz, TEXT, true, 0.5f);
                    }
                }
                break;
            }
            case HELP:
                help();
                break;
            case PAUSE:
                text("Pause", 800, 190, 110, CYAN, true, 0.5f);
                if (lastDir != null) text(lastDir.objective, 800, 280, 48, TEXT, false, 0.5f);
                if (lastSim != null) text(num(lastSim.score) + " points · " + lastSim.kills + " détruits", 800, 350, 44, DIM, false, 0.5f);
                break;
            case DOWN:
                text("Combinaison hors service", 800, 200, 96, RED, true, 0.5f);
                if (lastSim != null) text(num(lastSim.score) + " points · " + lastSim.kills + " détruits", 800, 300, 50, TEXT, false, 0.5f);
                if (canReboot) wrap("Le redémarrage remet tout en marche là où vous en êtes. Le score reste, la note finale baisse d'un cran.", 260, 390, 1100, 42, DIM);
                break;
            default:
                result();
        }
    }

    private void pips(float x, float y, int n) {
        for (int i = 0; i < Weapons.MAX_LEVEL; i++) slant(x + i * 60, y - 14, x + i * 60 + 56, y + 14, i < n ? CYAN : Color.rgb(42, 58, 70));
    }

    private void campaign() {
        title("Campagne", 100);
        for (int i = 0; i < 16; i++) {
            float x = 60 + i % 4 * 232, y = 232 + i / 4 * 196;
            if (i % 4 == 0) text(Missions.CHAPTERS[i / 4], x, y - 22, 36, GOLD, true, 0);
            boolean open = profile.unlocked(i);
            Missions.Mission m = Missions.CAMPAIGN[i];
            text((i + 1) + "", x + 111, y + 48, 44, open ? TEXT : DIM, true, 0.5f);
            paint.setTypeface(bold);
            paint.setTextSize(31);
            float w = paint.measureText(m.title);
            text(m.title, x + 105, y + 88, w > 170 ? 31 * 170 / w : 31, open ? m.kind == Missions.BOSS ? RED : CYAN : DIM, true, 0.5f);
            int st = profile.stars(i);
            for (int k = 0; k < 3; k++) slant(x + 32 + k * 52, y + 116, x + 80 + k * 52, y + 130, (st >> k & 1) != 0 ? GOLD : profile.done(i) ? Color.rgb(66, 84, 98) : Color.rgb(34, 46, 56));
        }
        Missions.Mission m = Missions.CAMPAIGN[mission];
        float x = 1030;
        text(m.title, x, 226, 66, TEXT, true, 0);
        text(Missions.KIND[m.kind], x, 278, 40, m.kind == Missions.BOSS ? RED : CYAN, true, 0);
        text(Missions.ARENAS[m.arena], x, 324, 36, DIM, false, 0);
        float y = wrap(m.brief, x, 388, 510, 37, TEXT) + 26;
        text("Défis", x, y, 42, GOLD, true, 0);
        y += 54;
        for (int k = 0; k < 3; k++) {
            boolean ok = (profile.stars(mission) >> k & 1) != 0;
            text(ok ? "✔" : "🌟", x, y, 36, ok ? GREEN : DIM, true, 0);
            y = wrap(m.challenges[k], x + 58, y, 450, 35, ok ? GREEN : TEXT) + 10;
        }
        text("Récompense : " + num(m.reward), x, 905, 36, GOLD, false, 0);
        int best = profile.get("score" + mission, 0);
        if (best > 0) text("Record : " + num(best), x, 955, 36, DIM, false, 0);
        if (!profile.unlocked(mission)) text("Terminez la mission précédente", x, 1064, 36, RED, true, 0);
    }

    private void stat(String n, float y, float k, String v) {
        text(n, 60, y, 36, DIM, false, 0);
        slant(270, y - 26, 780, y, Color.rgb(36, 50, 62));
        slant(270, y - 26, 270 + 510 * M4.clamp(k, 0.06f, 1), y, CYAN);
        text(v, 960, y, 36, TEXT, true, 1);
    }

    private void armory() {
        text("Armurerie", 60, 110, 74, CYAN, true, 0);
        purse(960, 100);
        Weapons.Def d = Weapons.ALL[weapon];
        text(d.role, 60, 440, 42, 0xFF000000 | d.color, true, 0);
        wrap(d.desc, 60, 490, 900, 34, TEXT);
        float dps = d.dmg * d.pellets * d.rate;
        int a0 = profile.up(weapon, 0), a1 = profile.up(weapon, 1), a2 = profile.up(weapon, 2);
        stat("Dégâts", 600, d.dmg * d.pellets * (1 + 0.18f * a0) / 180, num(Math.round(d.dmg * d.pellets * (1 + 0.18f * a0))));
        stat("Cadence", 644, d.rate / 15, String.format(Locale.FRANCE, "%.1f /s", d.rate * (1 + 0.06f * a1)));
        for (int a = 0; a < 3; a++) {
            float y = 666 + a * 72 + 44;
            text(Weapons.AXES[a], 60, y, 38, TEXT, true, 0);
            pips(330, y - 12, profile.up(weapon, a));
            if (profile.owned(weapon) && profile.up(weapon, a) >= Weapons.MAX_LEVEL) text("Au maximum", 830, y, 36, GREEN, true, 0.5f);
        }
        int n = profile.loadout().length;
        text(n + " / 3", 820, 958, 40, DIM, true, 0.5f);
    }

    static final String[] LORE = {
            "Le premier à passer les failles. Seul, il n'inquiète pas ; à quatre, il encercle.|Visez la tête ou l'arme.",
            "Un mur qui avance derrière son bouclier et riposte en éventail.|Arrachez le bouclier au Tonnerre, renvoyez ses tirs, ou visez ce qui dépasse.",
            "Il reste loin et charge un rayon. Le trait suit votre tête puis se fige.|Penchez-vous quand le trait devient blanc, ou cassez le long canon.",
            "Quatre pattes et aucune patience : il tourne, se tasse, puis bondit.|Tirez pendant le saut : les dégâts comptent double pour le style.",
            "Drone nerveux qui tire par petites rafales. Sans rotor, il tombe.|Au Gantelet, il se laisse attraper quand il est abîmé.",
            "Une mine qui roule vers vous en accélérant.|Faites-la sauter au milieu des autres, ou attrapez-la et lancez-la.",
            "Il ne se bat presque pas : il protège les autres d'un lien vert.|Toujours en premier.",
            "Artillerie. Ses obus montent haut et retombent sur vous.|Interceptez-les en vol ou renvoyez-les.",
            "Trois mètres soixante de blindage, lance-missiles aux épaules, réservoirs dans le dos.|Arrachez les lance-missiles, puis visez les réservoirs quand il se tourne, et le cœur.",
            "Elle flotte, couve ses nacelles et lâche des Frelons.|Nacelles d'abord. L'œil ensuite.",
            "Un duelliste. Il traverse les failles pour ressortir dans votre dos.|Gardez un œil sur les écrans latéraux.",
            "Huit voix autour d'un noyau. Tant qu'elles chantent, le noyau ne craint presque rien.|Faites taire les voix une à une."};

    private void bestiary() {
        int kills = profile.get("tues" + enemy, 0);
        text(Sim.NAMES[enemy], 60, 120, 84, 0xFF000000 | Sim.TINT[enemy], true, 0);
        text((enemy + 1) + " / " + Sim.TYPES, 960, 110, 42, DIM, true, 1);
        String[] t = LORE[enemy].split("\\|");
        float y = wrap(t[0], 60, 220, 890, 44, TEXT) + 20;
        text("Conseil", 60, y + 10, 42, GOLD, true, 0);
        y = wrap(t[1], 60, y + 66, 890, 42, TEXT) + 30;
        text("Blindage : " + num(Math.round(Sim.HP[enemy])), 60, y, 40, DIM, false, 0);
        text("Valeur : " + num(Sim.SCORE[enemy]) + " points", 60, y + 54, 40, DIM, false, 0);
        text("Détruits : " + num(kills), 60, y + 108, 40, CYAN, true, 0);
        y += 180;
        StringBuilder parts = new StringBuilder("Pièces : ");
        java.util.LinkedHashSet<String> seen = new java.util.LinkedHashSet<>();
        for (Rig.Part p : Sim.rig(enemy).parts) seen.add(p.name + (p.crit ? " (point faible)" : p.armor ? " (blindé)" : ""));
        boolean first = true;
        for (String s : seen) {
            if (!first) parts.append(", ");
            parts.append(s);
            first = false;
        }
        wrap(parts.toString(), 60, y, 890, 34, DIM);
    }

    private void help() {
        title("Commandes", 100);
        String[][] c = {{"Gâchette", "Tirer. Pendant la recharge : appuyer dans la zone dorée du viseur, c'est la recharge parfaite."},
                {"Clic du pavé tenu", "Gantelet : attrape tirs et débris. Relâcher pour les renvoyer."},
                {"Glisser à gauche, à droite", "Changer d'arme."},
                {"Glisser vers le haut", "Surcharge : le temps ralentit (jauge dorée pleine)."},
                {"Glisser vers le bas", "Salve de micro-missiles (jauge orange pleine)."},
                {"Pencher la tête", "Esquiver : la combinaison se décale du même côté."},
                {"Retour", "Pause. Accueil : recentrer la vue."},
                {"Sans manette", "On vise du regard. Toucher le pavé du casque : tirer. Mêmes glissements. « Tir automatique » aide beaucoup."}};
        float y = 200;
        for (String[] r : c) {
            text(r[0], 60, y, 38, CYAN, true, 0);
            y = Math.max(y + 92, wrap(r[1], 560, y, 980, 38, TEXT) + 38);
        }
    }

    private void result() {
        Profile.Result r = result;
        Sim s = lastSim;
        if (r == null || s == null) return;
        String name = lastDir.mode == Director.CAMPAIGN ? Missions.CAMPAIGN[mission].title : lastDir.mode == Director.SURVIVAL ? "Survie" : lastDir.mode == Director.DAILY ? "Défi du jour" : "Entraînement";
        title(name, 110);
        text(r.grade, 1400, 330, 260, r.grade.equals("S") ? GOLD : CYAN, true, 0.5f);
        text(num(r.score), 60, 270, 120, TEXT, true, 0);
        text(r.record ? "Nouveau record" : "points", 60, 330, 44, r.record ? GOLD : DIM, r.record, 0);
        int acc = s.shotsFired == 0 ? 0 : Math.round(100f * s.shotsHit / s.shotsFired);
        String[][] st = {{"Détruits", "" + s.kills}, {"Précision", Math.min(100, acc) + " %"}, {"Points faibles", "" + s.crits}, {"Meilleur enchaînement", "" + s.bestCombo},
                {"Pièces arrachées", "" + s.partsOff}, {"Renvois", "" + s.returned}, {"Recharges parfaites", "" + s.perfects},
                {lastDir.mode == Director.CAMPAIGN ? "Redémarrages" : "Vagues", "" + (lastDir.mode == Director.CAMPAIGN ? s.reboots : lastDir.wave + 1)}};
        for (int i = 0; i < st.length; i++) {
            float x = i % 2 == 0 ? 60 : 640, y = 420 + i / 2 * 62;
            text(st[i][0], x, y, 40, DIM, false, 0);
            text(st[i][1], x + 520, y, 42, TEXT, true, 1);
        }
        if (lastDir.mode == Director.CAMPAIGN) for (int k = 0; k < 3; k++) {
            boolean ok = r.met[k];
            text(ok ? "✔" : "✖", 60, 720 + k * 62, 44, ok ? GREEN : RED, true, 0);
            text(Missions.CAMPAIGN[mission].challenges[k], 130, 720 + k * 62, 42, ok ? GREEN : TEXT, false, 0);
        }
        else if (lastDir.mode == Director.DAILY) text(Profile.daily().text(), 60, 720, 42, DIM, false, 0);
        if (r.reward > 0) text("+ " + num(r.reward) + " fragments", 1540, 920, 48, GOLD, true, 1);
    }
}
