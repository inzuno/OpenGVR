package org.opengvr.anato;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.net.Uri;
import android.os.Bundle;
import android.preference.PreferenceManager;
import android.text.Editable;
import android.text.TextWatcher;
import android.text.method.LinkMovementMethod;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.inputmethod.InputMethodManager;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** AnatoGVR et AnatoM sur l'écran du téléphone : le corps couche par couche, une fiche par structure. */
public class AnatoActivity extends Activity implements BodyView.Listener {
    private SharedPreferences prefs;
    private FrameLayout root, sheet;
    private BodyView view;
    private StageBar stages;
    private LinearLayout top, tools, cutBox, sysBox, raceBox, searchBox;
    private Slant bMan, bWoman, bCat, bDog, bRace, bCut, bSys, bAll;
    private TextView loading;
    private Texts texts;
    private Model model;
    /** Corps montré : Body.MAN, WOMAN, CAT ou DOG ; race du chat et du chien. */
    private int who;
    private String race, dog;
    private int busy;
    private float dp;
    private int insTop, insBottom, insLeft, insRight, insKeyboard;
    private int shown = -1;

    private int px(float d) {
        return Math.round(d * dp);
    }

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        // Essais à distance : s'afficher par-dessus l'écran verrouillé, sans le déverrouiller
        if (org.opengvr.core.DebugMode.on(this) && getIntent().getBooleanExtra("essai", false) && android.os.Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true);
            setTurnScreenOn(true);
            getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }
        dp = getResources().getDisplayMetrics().density;
        prefs = PreferenceManager.getDefaultSharedPreferences(this);
        who = prefs.getInt("anato_corps", prefs.getBoolean("anato_femme", false) ? Body.WOMAN : Body.MAN);
        race = prefs.getString("anato_race", "Européen");
        dog = prefs.getString("anato_chien", DOG_FIRST);
        Model.coat = org.opengvr.core.DebugMode.on(this) && getIntent().getBooleanExtra("pelage", false) ? Model.SHOWN : prefs.getInt(Model.COAT, Model.CLEAR);
        if (org.opengvr.core.DebugMode.on(this) && getIntent().hasExtra("femme")) who = getIntent().getBooleanExtra("femme", false) ? Body.WOMAN : Body.MAN;
        if (org.opengvr.core.DebugMode.on(this) && getIntent().hasExtra("race")) {
            who = Body.CAT;
            race = getIntent().getStringExtra("race");
        }
        if (org.opengvr.core.DebugMode.on(this) && getIntent().hasExtra("chien")) {
            who = Body.DOG;
            dog = getIntent().getStringExtra("chien");
        }
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        getWindow().setStatusBarColor(0);
        getWindow().setNavigationBarColor(0);
        root = new FrameLayout(this);
        root.setBackgroundColor(0xFF0E1116);
        view = new BodyView(this);
        view.listener = this;
        root.addView(view, -1, -1);
        build();
        setContentView(root);
        root.setOnApplyWindowInsetsListener((v, in) -> {
            margins(in);
            return in;
        });
        // Avant Android 11, l'annonce des marges n'arrive pas toujours : relues à chaque mise en page
        root.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            WindowInsets in = android.os.Build.VERSION.SDK_INT >= 23 ? root.getRootWindowInsets() : null;
            if (in != null) root.post(() -> margins(in));
        });
        load();
    }

    private void margins(WindowInsets in) {
        // Barre de navigation seule ; le clavier ne compte que pour la recherche
        int t = in.getSystemWindowInsetTop(), k = in.getSystemWindowInsetBottom(), b = Math.min(k, in.getStableInsetBottom());
        int l = in.getSystemWindowInsetLeft(), r = in.getSystemWindowInsetRight();
        if (t == insTop && b == insBottom && k == insKeyboard && l == insLeft && r == insRight) return;
        boolean bars = b != insBottom || r != insRight;
        insTop = t;
        insBottom = b;
        insKeyboard = k;
        insLeft = l;
        insRight = r;
        place();
        if (searchBox.getVisibility() == View.VISIBLE) placeSearch();
        if (bars && shown >= 0 && model != null) open(model.body.parts[shown]);
    }

    private void build() {
        if (top != null) for (View v : new View[]{top, stages, tools, cutBox, sysBox, raceBox, searchBox, sheet, loading}) root.removeView(v);
        top = row();
        bMan = add(top, "Homme", () -> show(Body.MAN, null));
        bWoman = add(top, "Femme", () -> show(Body.WOMAN, null));
        bCat = add(top, "Chat", () -> show(Body.CAT, race));
        bDog = add(top, "Chien", () -> show(Body.DOG, dog));
        add(top, "⚙", this::openSettings).setContentDescription("Réglages");
        for (int i = 0; i < 4; i++) ((Slant) top.getChildAt(i)).textDp = 13.5f;      // cinq boutons sur un écran étroit
        root.addView(top, new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL));
        stages = new StageBar(this, s -> {
            if (model == null) return;
            model.stage = s;
            model.touch();
        });
        root.addView(stages, new FrameLayout.LayoutParams(-2, px(380), Gravity.CENTER_VERTICAL | Gravity.LEFT));
        tools = new LinearLayout(this);
        tools.setOrientation(LinearLayout.VERTICAL);
        tools.setGravity(Gravity.RIGHT);
        bRace = add(tools, "Races", () -> toggle(raceBox));
        bSys = add(tools, "Systèmes", () -> toggle(sysBox));
        bCut = add(tools, "Coupe", () -> {
            toggle(cutBox);
            if (cutBox.getVisibility() == View.VISIBLE && model != null && model.cutAxis == 0) setCut(1);
        });
        add(tools, "⌂ Entier", () -> {
            view.home();
        });
        add(tools, "🔭 Chercher", this::openSearch);
        bAll = add(tools, "👁 Tout montrer", () -> {
            if (model == null) return;
            model.showAll();
            fillSystems();
            refresh();
        });
        root.addView(tools, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER_VERTICAL | Gravity.RIGHT));
        buildCut();
        sysBox = panel();
        root.addView(sysBox, new FrameLayout.LayoutParams(px(270), -2, Gravity.CENTER));
        raceBox = panel();
        root.addView(raceBox, new FrameLayout.LayoutParams(px(270), -2, Gravity.CENTER));
        buildSearch();
        sheet = new FrameLayout(this);
        sheet.setVisibility(View.GONE);
        root.addView(sheet);
        loading = text("Chargement…", 17, 0xFFDDE8F0, false);
        loading.setGravity(Gravity.CENTER);
        loading.setVisibility(model == null ? View.VISIBLE : View.GONE);
        root.addView(loading, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        fillSystems();
        fillRaces();
        place();
        refresh();
    }

    private LinearLayout row() {
        LinearLayout l = new LinearLayout(this);
        l.setGravity(Gravity.CENTER);
        return l;
    }

    private Slant add(LinearLayout l, String t, Runnable r) {
        Slant s = new Slant(this, t, r);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, px(46));
        p.setMargins(px(2), px(3), px(2), px(3));
        l.addView(s, p);
        return s;
    }

    private TextView text(String s, float sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.BOLD));
        return t;
    }

    private LinearLayout panel() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setBackground(back());
        l.setPadding(px(14), px(12), px(14), px(12));
        l.setVisibility(View.GONE);
        l.setClickable(true);
        return l;
    }

    private android.graphics.drawable.GradientDrawable back() {
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setColor(0xF0101820);
        g.setCornerRadius(px(16));
        g.setStroke(px(1), 0xFF2F4658);
        return g;
    }

    private void toggle(View v) {
        boolean open = v.getVisibility() != View.VISIBLE;
        cutBox.setVisibility(View.GONE);
        sysBox.setVisibility(View.GONE);
        raceBox.setVisibility(View.GONE);
        v.setVisibility(open ? View.VISIBLE : View.GONE);
        if (open) v.bringToFront();   // au-dessus de la fiche
        refresh();
    }

    private boolean wide() {
        return getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
    }

    /** Place les commandes selon l'orientation et la fiche ouverte. */
    private void place() {
        if (top == null) return;
        boolean w = wide(), open = sheet.getVisibility() == View.VISIBLE;
        int H = getResources().getDisplayMetrics().heightPixels, W = getResources().getDisplayMetrics().widthPixels;
        FrameLayout.LayoutParams p = (FrameLayout.LayoutParams) top.getLayoutParams();
        p.topMargin = insTop + px(4);
        p.gravity = Gravity.TOP | (w ? Gravity.LEFT : Gravity.CENTER_HORIZONTAL);
        p.leftMargin = w ? insLeft + px(8) : 0;
        top.setLayoutParams(p);
        int free = w ? H : open ? Math.round(H * 0.56f) : H;
        int stH = Math.min(px(380), free - insTop - px(64) - (w ? px(8) : insBottom / 2 + px(8)));
        p = (FrameLayout.LayoutParams) stages.getLayoutParams();
        p.height = stH;
        p.gravity = Gravity.TOP | Gravity.LEFT;
        p.leftMargin = insLeft + px(4);
        p.topMargin = insTop + px(56) + Math.max(0, (free - insTop - px(56) - stH - px(20)) / 2);
        stages.setLayoutParams(p);
        p = (FrameLayout.LayoutParams) tools.getLayoutParams();
        p.gravity = Gravity.TOP | Gravity.RIGHT;
        p.rightMargin = insRight + px(4) + (w && open ? Math.round(W * 0.42f) : 0);
        p.topMargin = w && !open ? insTop + px(4) : insTop + px(60);
        tools.setLayoutParams(p);
        p = (FrameLayout.LayoutParams) cutBox.getLayoutParams();
        p.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        p.bottomMargin = insBottom + px(8) + (!w && open ? Math.round(H * 0.44f) : 0);
        p.width = Math.min(W - px(20), px(420));
        cutBox.setLayoutParams(p);
        p = (FrameLayout.LayoutParams) sheet.getLayoutParams();
        if (w) {
            p.width = Math.round(W * 0.42f);
            p.height = -1;
            p.gravity = Gravity.RIGHT;
        } else {
            p.width = -1;
            p.height = Math.round(H * 0.44f);
            p.gravity = Gravity.BOTTOM;
        }
        sheet.setLayoutParams(p);
        view.coverBottom = open && !w ? 0.44f : 0;
        view.coverRight = open && w ? 0.42f : 0;
    }

    private void refresh() {
        bMan.setOn(who == Body.MAN);
        bWoman.setOn(who == Body.WOMAN);
        bCat.setOn(who == Body.CAT);
        bDog.setOn(who == Body.DOG);
        bRace.setVisibility(who >= Body.CAT ? View.VISIBLE : View.GONE);
        bRace.setOn(raceBox.getVisibility() == View.VISIBLE);
        bCut.setOn(model != null && model.cutAxis != 0);
        bSys.setOn(sysBox.getVisibility() == View.VISIBLE);
        bAll.setVisibility(model != null && (model.isolated != null || !model.hidden.isEmpty() || sysOff()) ? View.VISIBLE : View.GONE);
        if (model != null) stages.set(model.stage, Model.first(who));
    }

    private boolean sysOff() {
        for (boolean b : model.system) if (!b) return true;
        return false;
    }

    // --- Chargement ---

    static final String DOG_FIRST = "Labrador";

    private String breed() {
        return who == Body.DOG ? dog : race;
    }

    private void show(int w, String r) {
        if (w == who && (r == null || r.equals(breed())) && model != null) return;
        who = w;
        if (w == Body.CAT) race = r;
        else if (w == Body.DOG) dog = r;
        prefs.edit().putInt("anato_corps", w).putString("anato_race", race).putString("anato_chien", dog).apply();
        raceBox.setVisibility(View.GONE);
        closeSheet();
        refresh();
        load();
    }

    private void load() {
        int id = ++busy;
        int f = who;
        String r = breed();
        loading.setText("Chargement…");
        loading.setVisibility(View.VISIBLE);
        boolean frame = model == null || (model.body.animal() || f >= Body.CAT) && model.body.who != f;
        int stage = frame && afterLoad == null ? (f >= Body.CAT ? Model.first(f) : 1) : model == null ? 0 : model.stage;      // au lancement et en changeant d'espèce : sous la peau
        new Thread(() -> {
            try {
                if (texts == null) texts = new Texts(this);
                Model m = new Model(Body.load(this, f, texts.race(f, r)));
                m.stage = stage;
                runOnUiThread(() -> {
                    if (id != busy || isFinishing()) return;
                    model = m;
                    view.setModel(m);
                    if (frame) view.home();
                    loading.setVisibility(View.GONE);
                    fillSystems();
                    fillRaces();
                    refresh();
                    remote();
                    if (afterLoad != null) afterLoad.run();
                    afterLoad = null;
                });
            } catch (Throwable e) {
                android.util.Log.e("AnatoGVR", "Chargement", e);
                runOnUiThread(() -> loading.setText("Le modèle ne s'est pas chargé : " + e.getMessage()));
            }
        }, "corps").start();
    }

    private boolean remoteDone;

    private static final String[] SHOTS = {"corps34", "profil", "face", "dos", "teteface", "tete34", "teteprofil"};

    /** Version de test : chaque race sous sept angles, enregistrée en images pour la comparer à des photos. */
    private void sheetOf(List<Race> all, int r, int v, java.io.File dir) {
        String only = getIntent().getStringExtra("planche");
        while (r < all.size() && !only.equals("tout") && !("," + only + ",").contains("," + r + ",")) r++;
        if (r >= all.size()) {
            android.util.Log.i("AnatoGVR", "planche finie");
            return;
        }
        final int race = r, shot = v;
        Race q = all.get(race);
        if (model.body.race != q) {
            view.post(() -> {
                afterLoad = () -> sheetOf(all, race, shot, dir);
                model.stage = 0;
                show(who, q.name);
            });
            return;
        }
        model.stage = 0;
        model.touch();
        float[] lo = model.body.lo, hi = model.body.hi;
        float u = q.unit() * q.size, len = Math.max(hi[2] - lo[2], (hi[1] - lo[1]) * 1.1f);
        float[] yaw = {42, 90, 4, 142, 0, 42, 90};
        if (v < 4) {
            view.aim(0, (lo[1] + hi[1]) / 2, v == 2 ? 0 : (lo[2] + hi[2]) / 2);
            view.look(yaw[v] / 57.3f, 0.06f, len * (v == 2 ? 2.1f : 2.6f));
        } else {
            if (who == Body.DOG) view.aim(0, (0.70f - (1 - q.legs) * 0.30f - (1 - q.neck) * 0.16f) * u, (0.335f + 0.03f * q.muzzle) * u);
            else view.aim(0, (0.291f - (1 - q.legs) * 0.12f) * u, 0.196f * u);
            view.look(yaw[v] / 57.3f, 0.05f, (who == Body.DOG ? 1.05f : 0.95f) * Math.max(1, q.head));
        }
        after(view.frames + (v == 0 ? 45 : 14), () -> {
            android.graphics.Bitmap b = android.graphics.Bitmap.createBitmap(view.getWidth(), view.getHeight(), android.graphics.Bitmap.Config.ARGB_8888);
            if (android.os.Build.VERSION.SDK_INT < 24) return;
            android.view.PixelCopy.request(view, b, ok -> {
                dir.mkdirs();
                try (java.io.OutputStream o = new java.io.FileOutputStream(new java.io.File(dir, String.format(java.util.Locale.ROOT, "%d_%02d_%s.jpg", who, race, SHOTS[shot])))) {
                    int w = b.getWidth(), h = Math.min(b.getHeight(), Math.round(w * 1.1f));
                    android.graphics.Bitmap.createBitmap(b, 0, (b.getHeight() - h) / 2, w, h).compress(android.graphics.Bitmap.CompressFormat.JPEG, 92, o);
                } catch (Exception e) {
                    android.util.Log.e("AnatoGVR", "planche", e);
                }
                int next = shot + 1;
                String some = getIntent().getStringExtra("vues");
                while (some != null && next < SHOTS.length && !("," + some + ",").contains("," + SHOTS[next] + ",")) next++;
                if (next < SHOTS.length) sheetOf(all, race, next, dir);
                else sheetOf(all, race + 1, 0, dir);
            }, new android.os.Handler(getMainLooper()));
        });
    }

    private void after(int frame, Runnable r) {
        if (view.frames >= frame) r.run();
        else view.postDelayed(() -> after(frame, r), 40);
    }

    /** Essais à distance (mode debug). */
    private void remote() {
        Intent i = getIntent();
        if (!org.opengvr.core.DebugMode.on(this) || remoteDone) return;
        remoteDone = true;
        // Rendu sans commandes, pour les planches de comparaison
        if (i.getBooleanExtra("nu", false)) for (View v : new View[]{top, tools, stages}) v.setVisibility(View.GONE);
        if (i.hasExtra("planche")) {
            sheetOf(texts.races(who), 0, 0, new java.io.File(getExternalFilesDir(null), "planche"));
            return;
        }
        if (i.hasExtra("couche")) {
            model.stage = i.getIntExtra("couche", 0);
            model.touch();
            stages.set(model.stage, Model.first(who));
        }
        if (i.hasExtra("coupe")) {
            cutBox.setVisibility(View.VISIBLE);
            setCut(i.getIntExtra("coupe", 1));
        }
        if (i.hasExtra("cherche")) {
            List<Body.Part> l = texts.search(model.body, i.getStringExtra("cherche"));
            if (!l.isEmpty()) go(l.get(0));
        }
        if (i.hasExtra("seul")) model.isolateSystem(i.getIntExtra("systeme", 0));
        if (i.hasExtra("systeme")) openSystem(i.getIntExtra("systeme", 0));
        if (i.hasExtra("fiche")) openRace(model.body.race);
        if (i.hasExtra("tete") && who < Body.CAT) {
            view.aim(0, model.body.hi[1] - 0.14f, 0.02f);
            view.look(i.getIntExtra("lacet", 25) / 57.3f, 0.02f, 0.62f);
        } else if (i.hasExtra("tete")) {
            if (who == Body.DOG) {
                Race q = model.body.race;
                view.aim(0, model.body.race == null ? 0 : (0.68f - (1 - q.legs) * 0.30f - (1 - q.neck) * 0.16f) * Race.DOG_UNIT, (0.345f + 0.04f * q.muzzle) * Race.DOG_UNIT);
            } else view.aim(0, 0.285f * Race.CAT_UNIT * model.body.race.size, 0.215f * Race.CAT_UNIT * model.body.race.size);
            view.look(i.getIntExtra("lacet", 30) / 57.3f, i.getIntExtra("tangage", 5) / 57.3f, 0.75f);
        } else if (i.hasExtra("lacet") && who >= Body.CAT) view.look(i.getIntExtra("lacet", 0) / 57.3f, i.getIntExtra("tangage", 5) / 57.3f, i.getFloatExtra("distance", 2.7f));
        else if (i.hasExtra("lacet")) view.look(i.getIntExtra("lacet", 0) / 57.3f, 0.05f, 2.9f);
    }

    // --- Coupe ---

    private Slant[] cutB;

    private void buildCut() {
        cutBox = panel();
        LinearLayout r = row();
        String[] t = {"Profil", "Hauteur", "Face"};
        cutB = new Slant[3];
        for (int k = 0; k < 3; k++) {
            int a = k + 1;
            cutB[k] = add(r, t[k], () -> setCut(a));
            cutB[k].textDp = 13;
        }
        add(r, "⇄", () -> {
            if (model != null) model.cutFlip = !model.cutFlip;
        });
        add(r, "✖", () -> {
            setCut(0);
            cutBox.setVisibility(View.GONE);
            refresh();
        });
        cutBox.addView(r);
        SeekBar s = new SeekBar(this);
        s.setMax(1000);
        s.setProgress(500);
        s.setContentDescription("Position de la coupe");
        s.setPadding(px(16), px(10), px(16), px(10));
        s.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar b, int v, boolean user) {
                if (model != null) model.cutPos = v / 1000f;
            }

            @Override
            public void onStartTrackingTouch(SeekBar b) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar b) {
            }
        });
        cutBox.addView(s, -1, px(44));
        root.addView(cutBox, new FrameLayout.LayoutParams(px(380), -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL));
    }

    private void setCut(int a) {
        if (model == null) return;
        model.cutAxis = a;
        model.touch();
        for (int k = 0; k < 3; k++) cutB[k].setOn(a == k + 1);
        refresh();
    }

    // --- Systèmes ---

    private void fillSystems() {
        if (sysBox == null) return;
        sysBox.removeAllViews();
        sysBox.addView(text("Systèmes affichés", 17, 0xFFFFFFFF, true));
        sysBox.addView(text("Appui long : ce système seul. Livre : l'explication", 13, 0xFFA9BBC9, false));
        ScrollView sc = new ScrollView(this);
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        sc.addView(l);
        for (int i = 0; i < Body.SYSTEMS; i++) {
            int k = i;
            Slant s = new Slant(this, Body.sysName(who, i), null);
            s.color = Body.SYS_COLOR[i];
            s.textDp = 14;
            s.setOn(model == null || model.system[i]);
            s.setOnClickListener(v -> {
                if (model == null) return;
                model.system[k] = !model.system[k];
                model.isolated = null;
                model.touch();
                s.setOn(model.system[k]);
                refresh();
            });
            s.setOnLongClickListener(v -> {
                if (model == null) return true;
                model.isolateSystem(k);
                refresh();
                return true;
            });
            LinearLayout line = new LinearLayout(this);
            line.addView(s, new LinearLayout.LayoutParams(0, px(44), 1));
            Slant info = new Slant(this, "📖", () -> openSystem(k));
            info.setContentDescription("Explication : " + Body.sysName(who, i));
            line.addView(info, new LinearLayout.LayoutParams(px(58), px(44)));
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, px(44));
            p.topMargin = px(5);
            l.addView(line, p);
        }
        int max = getResources().getDisplayMetrics().heightPixels - insTop - insBottom - px(170);
        sysBox.addView(sc, new LinearLayout.LayoutParams(-1, Math.min(max, px(49 * Body.SYSTEMS + 6))));
        LinearLayout r = row();
        add(r, "✔ Fermer", () -> toggle(sysBox));
        sysBox.addView(r);
    }

    // --- Races ---

    private void fillRaces() {
        raceBox.removeAllViews();
        if (texts == null) return;
        raceBox.addView(text(who == Body.DOG ? "Races de chien" : "Races de chat", 17, 0xFFFFFFFF, true));
        ScrollView sc = new ScrollView(this);
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        sc.addView(l);
        for (Race r : texts.races(who)) {
            Slant s = new Slant(this, r.name, () -> {
                if (model == null) return;
                raceBox.setVisibility(View.GONE);
                if (model.body.race == r) {
                    openRace(r);
                    return;
                }
                // La race se voit d'abord à sa robe
                if (Model.coat == Model.SHOWN) model.stage = 0;      // sinon on garde la couche, pour comparer les races
                afterLoad = () -> openRace(r);
                show(who, r.name);
            });
            s.textDp = 14;
            s.setOn(who >= Body.CAT && r.name.equals(breed()));
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, px(44));
            p.topMargin = px(5);
            l.addView(s, p);
        }
        int max = getResources().getDisplayMetrics().heightPixels - insTop - insBottom - px(170);
        raceBox.addView(sc, new LinearLayout.LayoutParams(-1, Math.min(max, px(49 * texts.races(who).size() + 6))));
        LinearLayout r = row();
        add(r, "✔ Fermer", () -> toggle(raceBox));
        raceBox.addView(r);
    }

    private Runnable afterLoad;

    /** Photo à placer en tête de la prochaine fiche. */
    private View banner;

    private android.graphics.Bitmap photo(Race r) {
        try (java.io.InputStream in = getAssets().open("photos/" + r.photo)) {
            return android.graphics.BitmapFactory.decodeStream(in);
        } catch (java.io.IOException e) {
            return null;
        }
    }

    /** Vraie photo de la race, avec son auteur et sa licence ; toucher pour l'agrandir. */
    private View photoCard(Race r) {
        android.graphics.Bitmap b = r.photo == null ? null : photo(r);
        if (b == null) return null;
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setPadding(0, 0, px(6), px(10));
        android.widget.ImageView v = new android.widget.ImageView(this);
        v.setImageBitmap(b);
        v.setAdjustViewBounds(true);
        v.setMaxHeight(px(210));
        v.setScaleType(android.widget.ImageView.ScaleType.FIT_START);
        v.setContentDescription("Photo : " + r.name + ". Toucher pour agrandir.");
        v.setOnClickListener(x -> bigPhoto(r, b));
        l.addView(v, new LinearLayout.LayoutParams(-2, -2));
        TextView t = text("Photo : " + r.author + " · " + r.license + " · Wikimedia Commons", 12, 0xFF9DB2C2, false);
        t.setPadding(0, px(4), 0, 0);
        l.addView(t);
        return l;
    }

    private void bigPhoto(Race r, android.graphics.Bitmap b) {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setBackground(back());
        l.setPadding(px(10), px(10), px(10), px(10));
        android.widget.ImageView v = new android.widget.ImageView(this);
        v.setImageBitmap(b);
        v.setAdjustViewBounds(true);
        l.addView(v, new LinearLayout.LayoutParams(-1, 0, 1));
        TextView t = text(r.name + "\nPhoto : " + r.author + "\nLicence : " + r.license + (r.licenseUrl.isEmpty() ? "" : " (" + r.licenseUrl + ")") + "\nImage réduite et recompressée.", 13, 0xFFC9D6E0, false);
        t.setPadding(px(6), px(8), px(6), px(6));
        l.addView(t);
        AlertDialog d = new AlertDialog.Builder(this).setView(l).create();
        LinearLayout buttons = row();
        add(buttons, "📖 Original", () -> {
            try {
                startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(r.source)));
            } catch (Exception x) {
                android.widget.Toast.makeText(this, "Aucun navigateur pour ouvrir la page.", android.widget.Toast.LENGTH_LONG).show();
            }
        });
        add(buttons, "✔ Fermer", d::dismiss);
        l.addView(buttons);
        d.show();
        if (d.getWindow() != null) d.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0));
    }

    private void openRace(Race r) {
        banner = photoCard(r);
        page(() -> openRace(r), r.name, (r.dog ? "Race de chien · " : "Race de chat · ") + r.weight, 0xFFFFC98A, r.text(), "Fiche rédigée pour " + BuildConfig.APP + ". Le modèle est déformé et recoloré pour évoquer la race : c'est une illustration, pas un relevé.", r.page, -1);
    }

    private void openSystem(int k) {
        if (model == null) return;
        sysBox.setVisibility(View.GONE);
        Texts.Page g = texts.system(model.body, k);
        page(() -> openSystem(k), g.title, who == Body.DOG ? "Chez le chien" : who == Body.CAT ? "Chez le chat" : "Chez l'humain", Body.SYS_COLOR[k], g.text, "Fiche rédigée pour " + BuildConfig.APP + ", à but pédagogique.", g.page, k);
    }

    /** Fiche générale : race ou système. */
    private void page(Runnable again, String title, String sub, int color, String body, String source, String wiki, int system) {
        if (model != null) model.select(-1);
        shown = -1;
        reopen = again;
        LinearLayout b = row();
        if (system >= 0) add(b, model.isolated != null ? "👁 Tout" : "🎯 Voir seul", () -> {
            if (model.isolated != null) model.isolate(null);
            else model.isolateSystem(system);
            again.run();
        });
        if (wiki != null) add(b, "📖 Wikipédia", () -> wiki(wiki));
        add(b, "✔ Fermer", this::closeSheet);
        fill(title, sub, color, body, source, b);
    }

    private Runnable reopen;

    // --- Fiche ---

    @Override
    public void onPick(int i) {
        if (model == null) return;
        if (sysBox.getVisibility() == View.VISIBLE || raceBox.getVisibility() == View.VISIBLE) {
            toggle(sysBox.getVisibility() == View.VISIBLE ? sysBox : raceBox);
            return;
        }
        if (i < 0) {
            closeSheet();
            return;
        }
        open(model.body.parts[i]);
    }

    private void go(Body.Part p) {
        if (model.isolated != null) model.isolate(null);
        model.hidden.remove(p.index);
        model.stage = model.stageFor(p);
        stages.set(model.stage, Model.first(who));
        open(p);
        view.focus(p);
        refresh();
    }

    private void open(Body.Part p) {
        model.select(p.index);
        shown = p.index;
        reopen = null;
        Texts.Entry e = texts.of(p);
        LinearLayout b = row();
        if (e.page != null) add(b, "📖 Wikipédia", () -> wiki(e.page));
        boolean iso = model.isolated != null;
        add(b, iso ? "👁 Tout" : "🎯 Isoler", () -> {
            if (model.isolated != null) model.isolate(null);
            else {
                Set<Integer> only = new HashSet<>();
                only.add(p.index);
                model.isolate(only);
                view.focus(p);
            }
            open(p);
        });
        add(b, "Masquer", () -> {
            model.hide(p.index);
            closeSheet();
        });
        add(b, "🔭 Centrer", () -> view.focus(p));
        add(b, "Ce système", () -> openSystem(p.sys));
        fill(texts.title(p), (e.latin == null ? "" : e.latin + " · ") + Body.sysName(who, p.sys), Body.SYS_COLOR[p.sys],
                e.text.isEmpty() ? "Pas encore de description pour cette structure." : e.text, Texts.source(e), b);
    }

    private void fill(String title, String sub, int color, String body, String source, LinearLayout buttons) {
        sheet.removeAllViews();
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setBackground(back());
        l.setClickable(true);
        boolean w = wide();
        l.setPadding(px(18), w ? insTop + px(12) : px(12), px(12) + (w ? insRight : 0), w ? px(8) : insBottom + px(4));
        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout tt = new LinearLayout(this);
        tt.setOrientation(LinearLayout.VERTICAL);
        tt.addView(text(title, 20, 0xFFFFFFFF, true));
        tt.addView(text(sub, 14, color, false));
        head.addView(tt, new LinearLayout.LayoutParams(0, -2, 1));
        Slant x = new Slant(this, "✖", this::closeSheet);
        x.setContentDescription("Fermer la fiche");
        head.addView(x, new LinearLayout.LayoutParams(px(58), px(46)));
        l.addView(head);
        ScrollView sc = new ScrollView(this);
        LinearLayout in = new LinearLayout(this);
        in.setOrientation(LinearLayout.VERTICAL);
        if (banner != null) in.addView(banner);
        banner = null;
        TextView t = text(body, 16, 0xFFE2EAF2, false);
        t.setLineSpacing(0, 1.18f);
        t.setTextIsSelectable(true);
        in.addView(t);
        if (!source.isEmpty()) {
            TextView s = text(source, 13, 0xFF9DB2C2, false);
            s.setPadding(0, px(8), 0, px(8));
            in.addView(s);
        }
        sc.addView(in);
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-1, 0, 1);
        sp.topMargin = px(6);
        l.addView(sc, sp);
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        hs.addView(buttons);
        l.addView(hs, new LinearLayout.LayoutParams(-1, px(54)));
        sheet.addView(l, -1, -1);
        sheet.setVisibility(View.VISIBLE);
        place();
        refresh();
    }

    private void wiki(String page) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(Texts.url(page))));
        } catch (Exception x) {
            android.widget.Toast.makeText(this, "Aucun navigateur pour ouvrir la page.", android.widget.Toast.LENGTH_LONG).show();
        }
    }

    private void closeSheet() {
        shown = -1;
        reopen = null;
        if (model != null) model.select(-1);
        sheet.setVisibility(View.GONE);
        place();
        refresh();
    }

    // --- Recherche ---

    private EditText field;
    private final List<Body.Part> found = new ArrayList<>();
    private BaseAdapter adapter;
    private TextView hint;

    private void buildSearch() {
        searchBox = panel();
        searchBox.setPadding(px(16), px(12), px(16), px(8));
        LinearLayout r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        field = new EditText(this);
        field.setHint("Foie, fémur, biceps…");
        field.setSingleLine();
        field.setTextSize(18);
        field.setTextColor(0xFFFFFFFF);
        field.setHintTextColor(0xFF7E93A3);
        field.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH | android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        r.addView(field, new LinearLayout.LayoutParams(0, px(52), 1));
        r.addView(new Slant(this, "✖", this::closeSearch), new LinearLayout.LayoutParams(px(58), px(46)));
        searchBox.addView(r);
        hint = text("", 14, 0xFFA9BBC9, false);
        searchBox.addView(hint);
        ListView lv = new ListView(this);
        lv.setDivider(new android.graphics.drawable.ColorDrawable(0x30FFFFFF));
        lv.setDividerHeight(1);
        adapter = new BaseAdapter() {
            @Override
            public int getCount() {
                return found.size();
            }

            @Override
            public Object getItem(int i) {
                return found.get(i);
            }

            @Override
            public long getItemId(int i) {
                return i;
            }

            @Override
            public View getView(int i, View old, ViewGroup g) {
                Body.Part p = found.get(i);
                LinearLayout l = new LinearLayout(AnatoActivity.this);
                l.setOrientation(LinearLayout.VERTICAL);
                l.setPadding(px(6), px(9), px(6), px(9));
                l.addView(text(texts.title(p), 16, 0xFFFFFFFF, false));
                l.addView(text(Body.sysName(who, p.sys), 13, Body.SYS_COLOR[p.sys], false));
                return l;
            }
        };
        lv.setAdapter(adapter);
        lv.setOnItemClickListener((a, v, i, id) -> {
            Body.Part p = found.get(i);
            closeSearch();
            go(p);
        });
        searchBox.addView(lv, new LinearLayout.LayoutParams(-1, 0, 1));
        field.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override
            public void onTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                find();
            }
        });
        root.addView(searchBox, new FrameLayout.LayoutParams(-1, -1));
    }

    private void find() {
        found.clear();
        if (model != null) found.addAll(texts.search(model.body, field.getText().toString()));
        int n = found.size();
        hint.setText(field.length() == 0 ? (model == null ? "" : model.body.parts.length + " structures, en français ou en latin") : n == 0 ? "Aucune structure de ce nom" : n + (n == 1 ? " résultat" : " résultats"));
        adapter.notifyDataSetChanged();
    }

    private void placeSearch() {
        FrameLayout.LayoutParams p = (FrameLayout.LayoutParams) searchBox.getLayoutParams();
        p.topMargin = insTop + px(4);
        p.leftMargin = insLeft + px(6);
        p.rightMargin = insRight + px(6);
        p.bottomMargin = Math.max(insBottom, insKeyboard) + px(4);
        searchBox.setLayoutParams(p);
    }

    private void openSearch() {
        placeSearch();
        searchBox.setVisibility(View.VISIBLE);
        searchBox.bringToFront();
        find();
        field.requestFocus();
        field.post(() -> ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).showSoftInput(field, 0));
    }

    private void closeSearch() {
        ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(field.getWindowToken(), 0);
        searchBox.setVisibility(View.GONE);
        field.setText("");
    }

    // --- Réglages, crédits ---

    private void openSettings() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setPadding(px(18), px(14), px(18), px(14));
        l.setBackground(back());
        l.addView(text(BuildConfig.APP + " " + org.opengvr.core.DebugMode.version(this, BuildConfig.VERSION_NAME), 19, 0xFFFFFFFF, true));
        AlertDialog d = new AlertDialog.Builder(this).create();
        LinearLayout b = new LinearLayout(this);
        b.setOrientation(LinearLayout.VERTICAL);
        b.setPadding(0, px(10), 0, 0);
        if (BuildConfig.HEADSET) addWide(b, "🎮 Voir dans le casque Gear VR", () -> {
            d.dismiss();
            startActivity(new Intent(this, AnatoVrActivity.class));
        });
        addWide(b, "👁 Pelage des animaux : " + Model.COATS[Model.coat], () -> {
            Model.coat = (Model.coat + 1) % 3;
            prefs.edit().putInt(Model.COAT, Model.coat).apply();
            if (model != null) {
                if (model.body.animal()) model.stage = Model.first(who);
                model.touch();
            }
            d.dismiss();
            refresh();
            openSettings();
        });
        boolean tv = BuildConfig.HEADSET && org.opengvr.core.tv.TvLink.isEnabled(this);
        if (BuildConfig.HEADSET) addWide(b, tv ? "🖥 Diffuser sur la télé : oui" : "🖥 Diffuser sur la télé : non", () -> {
            org.opengvr.core.tv.TvLink.setEnabled(this, !tv);
            d.dismiss();
            if (tv) openSettings();
            else tvHelp();
        });
        boolean debug = org.opengvr.core.DebugMode.setting(this);
        addWide(b, debug ? "⚡ Mode debug : oui" : "⚡ Mode debug : non", () -> {
            org.opengvr.core.DebugMode.set(this, !debug);
            d.dismiss();
            openSettings();
        });
        if (org.opengvr.core.DebugReport.available(this)) addWide(b, "⚡ Envoyer les journaux au développeur", () -> {
            d.dismiss();
            org.opengvr.core.DebugReport.ask(this, (ok, m) -> android.widget.Toast.makeText(this, m, android.widget.Toast.LENGTH_LONG).show());
        });
        addWide(b, "📖 Sources et licences", () -> {
            d.dismiss();
            credits();
        });
        addWide(b, "✔ Fermer", d::dismiss);
        l.addView(b);
        TextView n = text("Modèles à but pédagogique. Pour une question de santé, voyez un médecin ou un vétérinaire.", 13, 0xFFA9BBC9, false);
        n.setPadding(0, px(10), 0, 0);
        l.addView(n);
        d.setView(l, 0, 0, 0, 0);
        d.show();
        if (d.getWindow() != null) d.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0));
    }

    private void addWide(LinearLayout l, String t, Runnable r) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, px(50));
        p.topMargin = px(6);
        l.addView(new Slant(this, t, r), p);
    }

    static final String CREDITS = "Homme : BodyParts3D, © The Database Center for Life Science (CC BY 4.0), repris et nommé par Z-Anatomy (CC BY-SA 4.0). Reins et prostate : Human Reference Atlas.\n\n"
            + "Femme : peau, seins, organes, bassin et repères du squelette du Human Reference Atlas (HuBMAP, d'après le Visible Human Project ; CC BY 4.0). Muscles, squelette, vaisseaux et nerfs : modèle Z-Anatomy déformé pour suivre ce corps. Leur position est donc une bonne approximation, pas un relevé.\n\n"
            + "Peau, visages et cheveux : MakeHuman (CC0), ajustés au squelette et aux muscles, grain de la peau enrichi par un modèle de génération d'images (Qwen-Image-Edit, Apache 2.0). Ces personnes n'existent pas.\n\n"
            + "Chat : « Anatomie du chat » par Z-Anatomy, pour le service d'anatomie de VetAgro Sup, le Musée d'histoire de l'enseignement vétérinaire de Lyon et le service d'anatomie de la Faculté de médecine vétérinaire de l'Université de Montréal, avec le soutien de la Région Auvergne-Rhône-Alpes (CC BY-SA 4.0). Modèles : Gauthier Kervyn, Colline Brassard, Christophe Céleste. Références : « Felis catus 1952.10.20.1 », Phenome10K (CC BY-NC 4.0) ; « Cat vertebral column », Mammal Morphology Lab (CC BY).\n\n"
            + "Ajouts au chat : vaisseaux, nerfs, moelle, ganglions et glandes hormonales sont des tracés schématiques posés sur les repères du modèle. Les races sont des déformations illustratives. Pages des systèmes et des races rédigées pour " + BuildConfig.APP + ".\n\n"
            + "Chien : squelette, muscles, peau et yeux du modèle de dm_control, © 2020 The dm_control Authors, Google DeepMind (Apache 2.0). Organes, cerveau, ligaments et glandes : ceux du chat, déformés pour suivre ce squelette ; leur place est bonne, leur forme est approchée. Vaisseaux, nerfs et ganglions : tracés schématiques. Les races sont des déformations illustratives.\n\n"
            + "Nerfs crâniens : University of Dundee, CAHID (CC BY 4.0). Cerveau : Brainder et University of Washington.\n\n"
            + "Noms : Terminologia Anatomica 2, traduction française de Z-Anatomy. Descriptions : Wikipédia (CC BY-SA 4.0), en partie traduites automatiquement de l'anglais.\n\n"
            + "Modifications : maillages simplifiés, assemblés et recalés. Les fichiers obtenus sont sous licence CC BY-SA 4.0. L'oreille interne humaine manque : le modèle d'origine n'est pas libre.";

    /** Mode d'emploi de la diffusion, avec un avertissement sur les téléphones anciens. */
    private void tvHelp() {
        String t = "Ouvrez « OpenGVR TV » sur la télé, puis passez en mode casque : l'image s'affiche toute seule. Le téléphone et la télé doivent être sur le même réseau.";
        if (org.opengvr.core.tv.TvLink.mayStutter()) t += "\n\nCe téléphone est un peu ancien : l'image dans le casque peut saccader et l'appareil chauffer davantage. Si cela vous gêne, désactivez la diffusion.";
        TextView v = text(t, 16, 0xFFE2EAF2, false);
        v.setPadding(px(20), px(18), px(20), px(6));
        v.setLineSpacing(0, 1.15f);
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setBackground(back());
        l.addView(v);
        AlertDialog d = new AlertDialog.Builder(this).create();
        LinearLayout r = row();
        r.setPadding(0, 0, 0, px(12));
        add(r, "✔ Compris", d::dismiss);
        l.addView(r);
        d.setView(l);
        d.show();
        if (d.getWindow() != null) d.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0));
    }

    private void credits() {
        ScrollView sc = new ScrollView(this);
        TextView t = text(CREDITS, 15, 0xFFE2EAF2, false);
        t.setPadding(px(20), px(18), px(20), px(18));
        t.setLineSpacing(0, 1.15f);
        t.setMovementMethod(LinkMovementMethod.getInstance());
        sc.addView(t);
        sc.setBackground(back());
        AlertDialog d = new AlertDialog.Builder(this).setView(sc).create();
        d.show();
        if (d.getWindow() != null) d.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0));
    }

    // --- Vie de l'activité ---

    @Override
    public void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);
        dp = getResources().getDisplayMetrics().density;
        int s = shown;
        Runnable page = reopen;
        boolean cut = cutBox.getVisibility() == View.VISIBLE;
        build();
        if (cut) {
            cutBox.setVisibility(View.VISIBLE);
            setCut(model == null ? 0 : model.cutAxis);
        }
        if (s >= 0 && model != null) open(model.body.parts[s]);
        else if (page != null) page.run();
        view.post(() -> {
            if (model != null && model.body.animal() && shown < 0) view.home();
        });
        root.requestApplyInsets();
    }

    @Override
    protected void onResume() {
        super.onResume();
        view.onResume();
    }

    @Override
    protected void onPause() {
        view.onPause();
        super.onPause();
    }

    @Override
    public boolean onKeyUp(int code, KeyEvent e) {
        if (code == KeyEvent.KEYCODE_BACK) {
            if (searchBox.getVisibility() == View.VISIBLE) closeSearch();
            else if (sysBox.getVisibility() == View.VISIBLE) toggle(sysBox);
            else if (raceBox.getVisibility() == View.VISIBLE) toggle(raceBox);
            else if (sheet.getVisibility() == View.VISIBLE) closeSheet();
            else if (model != null && model.isolated != null) {
                model.isolate(null);
                refresh();
            } else finish();
            return true;
        }
        return super.onKeyUp(code, e);
    }
}
