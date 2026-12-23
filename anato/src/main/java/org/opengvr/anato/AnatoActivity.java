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

/** AnatoGVR sur l'écran du téléphone : le corps couche par couche, une fiche par structure. */
public class AnatoActivity extends Activity implements BodyView.Listener {
    private SharedPreferences prefs;
    private FrameLayout root, sheet;
    private BodyView view;
    private StageBar stages;
    private LinearLayout top, tools, cutBox, sysBox, searchBox;
    private Slant bMan, bWoman, bCut, bSys, bAll;
    private TextView loading;
    private Texts texts;
    private Model model;
    private boolean female, night;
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
        dp = getResources().getDisplayMetrics().density;
        prefs = PreferenceManager.getDefaultSharedPreferences(this);
        female = prefs.getBoolean("anato_femme", false);
        night = prefs.getBoolean("anato_nuit", false);
        Slant.night = night;
        if (BuildConfig.DEBUG && getIntent().hasExtra("femme")) female = getIntent().getBooleanExtra("femme", false);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        getWindow().setStatusBarColor(0);
        getWindow().setNavigationBarColor(0);
        root = new FrameLayout(this);
        root.setBackgroundColor(0xFF0E1116);
        view = new BodyView(this);
        view.listener = this;
        view.night = night;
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
        if (top != null) for (View v : new View[]{top, stages, tools, cutBox, sysBox, searchBox, sheet, loading}) root.removeView(v);
        top = row();
        bMan = add(top, "Homme", () -> sex(false));
        bWoman = add(top, "Femme", () -> sex(true));
        add(top, "🔭 Chercher", this::openSearch);
        add(top, "⚙", this::openSettings);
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
        bSys = add(tools, "Systèmes", () -> toggle(sysBox));
        bCut = add(tools, "Coupe", () -> {
            toggle(cutBox);
            if (cutBox.getVisibility() == View.VISIBLE && model != null && model.cutAxis == 0) setCut(1);
        });
        add(tools, "⌂ Entier", () -> {
            view.home();
        });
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
        buildSearch();
        sheet = new FrameLayout(this);
        sheet.setVisibility(View.GONE);
        root.addView(sheet);
        loading = text("Chargement…", 17, 0xFFDDE8F0, false);
        loading.setGravity(Gravity.CENTER);
        loading.setVisibility(model == null ? View.VISIBLE : View.GONE);
        root.addView(loading, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        fillSystems();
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
        t.setTextColor(Slant.tint(color));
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
        g.setColor(Slant.tint(0xF0101820));
        g.setCornerRadius(px(16));
        g.setStroke(px(1), Slant.tint(0xFF2F4658));
        return g;
    }

    private void toggle(View v) {
        boolean open = v.getVisibility() != View.VISIBLE;
        cutBox.setVisibility(View.GONE);
        sysBox.setVisibility(View.GONE);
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
        bMan.setOn(!female);
        bWoman.setOn(female);
        bCut.setOn(model != null && model.cutAxis != 0);
        bSys.setOn(sysBox.getVisibility() == View.VISIBLE);
        bAll.setVisibility(model != null && (model.isolated != null || !model.hidden.isEmpty() || sysOff()) ? View.VISIBLE : View.GONE);
        if (model != null) stages.set(model.stage);
    }

    private boolean sysOff() {
        for (boolean b : model.system) if (!b) return true;
        return false;
    }

    // --- Chargement ---

    private void sex(boolean f) {
        if (f == female && model != null) return;
        female = f;
        prefs.edit().putBoolean("anato_femme", f).apply();
        closeSheet();
        refresh();
        load();
    }

    private void load() {
        int id = ++busy;
        boolean f = female;
        loading.setText("Chargement…");
        loading.setVisibility(View.VISIBLE);
        int stage = model == null ? prefs.getInt("anato_couche", 0) : model.stage;
        new Thread(() -> {
            try {
                if (texts == null) texts = new Texts(this);
                Model m = new Model(Body.load(this, f));
                m.stage = stage;
                runOnUiThread(() -> {
                    if (id != busy || isFinishing()) return;
                    model = m;
                    view.setModel(m);
                    loading.setVisibility(View.GONE);
                    fillSystems();
                    refresh();
                    remote();
                });
            } catch (Throwable e) {
                android.util.Log.e("AnatoGVR", "Chargement", e);
                runOnUiThread(() -> loading.setText("Le modèle ne s'est pas chargé : " + e.getMessage()));
            }
        }, "corps").start();
    }

    private boolean remoteDone;

    /** Essais à distance (version de test). */
    private void remote() {
        Intent i = getIntent();
        if (!BuildConfig.DEBUG || remoteDone) return;
        remoteDone = true;
        if (i.hasExtra("couche")) {
            model.stage = i.getIntExtra("couche", 0);
            model.touch();
            stages.set(model.stage);
        }
        if (i.hasExtra("coupe")) {
            cutBox.setVisibility(View.VISIBLE);
            setCut(i.getIntExtra("coupe", 1));
        }
        if (i.hasExtra("cherche")) {
            List<Body.Part> l = texts.search(model.body, i.getStringExtra("cherche"));
            if (!l.isEmpty()) go(l.get(0));
        }
        if (i.hasExtra("lacet")) view.look(i.getIntExtra("lacet", 0) / 57.3f, 0.05f, 2.9f);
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
        sysBox.addView(text("Appui long : ce système seul", 13, 0xFFA9BBC9, false));
        ScrollView sc = new ScrollView(this);
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        sc.addView(l);
        for (int i = 0; i < Body.SYSTEMS; i++) {
            int k = i;
            Slant s = new Slant(this, Body.SYS[i], null);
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
                Set<Integer> only = new HashSet<>();
                for (Body.Part p : model.body.parts) if (p.sys == k) only.add(p.index);
                model.isolate(only);
                refresh();
                return true;
            });
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, px(44));
            p.topMargin = px(5);
            l.addView(s, p);
        }
        int max = getResources().getDisplayMetrics().heightPixels - insTop - insBottom - px(170);
        sysBox.addView(sc, new LinearLayout.LayoutParams(-1, Math.min(max, px(49 * Body.SYSTEMS + 6))));
        LinearLayout r = row();
        add(r, "✔ Fermer", () -> toggle(sysBox));
        sysBox.addView(r);
    }

    // --- Fiche ---

    @Override
    public void onPick(int i) {
        if (model == null) return;
        if (sysBox.getVisibility() == View.VISIBLE) {
            toggle(sysBox);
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
        stages.set(model.stage);
        open(p);
        view.focus(p);
        refresh();
    }

    private void open(Body.Part p) {
        model.select(p.index);
        shown = p.index;
        Texts.Entry e = texts.of(p);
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
        tt.addView(text(texts.title(p), 20, 0xFFFFFFFF, true));
        String sub = (e.latin == null ? "" : e.latin + " · ") + Body.SYS[p.sys];
        TextView st = text(sub, 14, Body.SYS_COLOR[p.sys], false);
        tt.addView(st);
        head.addView(tt, new LinearLayout.LayoutParams(0, -2, 1));
        Slant x = new Slant(this, "✖", this::closeSheet);
        x.setContentDescription("Fermer la fiche");
        head.addView(x, new LinearLayout.LayoutParams(px(58), px(46)));
        l.addView(head);
        ScrollView sc = new ScrollView(this);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        TextView t = text(e.text.isEmpty() ? "Pas encore de description pour cette structure." : e.text, 16, 0xFFE2EAF2, false);
        t.setLineSpacing(0, 1.18f);
        t.setTextIsSelectable(true);
        body.addView(t);
        String src = e.translated ? "Texte traduit automatiquement de la Wikipédia en anglais (CC BY-SA)." : e.page != null && !e.near && !e.text.isEmpty() ? "Texte : Wikipédia (CC BY-SA)." : "";
        if (e.near && e.page != null) src += (src.isEmpty() ? "" : " ") + "Page la plus proche : " + e.page + ".";
        if (!src.isEmpty()) {
            TextView s = text(src, 13, 0xFF9DB2C2, false);
            s.setPadding(0, px(8), 0, px(8));
            body.addView(s);
        }
        sc.addView(body);
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-1, 0, 1);
        sp.topMargin = px(6);
        l.addView(sc, sp);
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout b = row();
        if (e.page != null) add(b, "📖 Wikipédia", () -> wiki(e));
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
        hs.addView(b);
        l.addView(hs, new LinearLayout.LayoutParams(-1, px(54)));
        sheet.addView(l, -1, -1);
        sheet.setVisibility(View.VISIBLE);
        place();
        refresh();
    }

    private void wiki(Texts.Entry e) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(Texts.url(e))));
        } catch (Exception x) {
            android.widget.Toast.makeText(this, "Aucun navigateur pour ouvrir la page.", android.widget.Toast.LENGTH_LONG).show();
        }
    }

    private void closeSheet() {
        shown = -1;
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
        field.setTextColor(Slant.tint(0xFFFFFFFF));
        field.setHintTextColor(Slant.tint(0xFF7E93A3));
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
                l.addView(text(Body.SYS[p.sys], 13, Body.SYS_COLOR[p.sys], false));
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
        l.addView(text("AnatoGVR " + BuildConfig.VERSION_NAME, 19, 0xFFFFFFFF, true));
        AlertDialog d = new AlertDialog.Builder(this).create();
        LinearLayout b = new LinearLayout(this);
        b.setOrientation(LinearLayout.VERTICAL);
        b.setPadding(0, px(10), 0, 0);
        addWide(b, "🎮 Voir dans le casque Gear VR", () -> {
            d.dismiss();
            startActivity(new Intent(this, AnatoVrActivity.class));
        });
        addWide(b, night ? "☀ Couleurs normales" : "☀ Lumière rouge de nuit", () -> {
            night = !night;
            Slant.night = night;
            prefs.edit().putBoolean("anato_nuit", night).apply();
            view.night = night;
            d.dismiss();
            int s = shown;
            build();
            if (s >= 0 && model != null) open(model.body.parts[s]);
        });
        addWide(b, "📖 Sources et licences", () -> {
            d.dismiss();
            credits();
        });
        addWide(b, "✔ Fermer", d::dismiss);
        l.addView(b);
        TextView n = text("Modèles à but pédagogique. Pour une question de santé, voyez un médecin.", 13, 0xFFA9BBC9, false);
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
            + "Nerfs crâniens : University of Dundee, CAHID (CC BY 4.0). Cerveau : Brainder et University of Washington.\n\n"
            + "Noms : Terminologia Anatomica 2, traduction française de Z-Anatomy. Descriptions : Wikipédia (CC BY-SA 4.0), en partie traduites automatiquement de l'anglais.\n\n"
            + "Modifications : maillages simplifiés, assemblés et recalés. Les fichiers obtenus sont sous licence CC BY-SA 4.0. L'oreille interne manque : le modèle d'origine n'est pas libre.";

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
        boolean cut = cutBox.getVisibility() == View.VISIBLE;
        build();
        if (cut) {
            cutBox.setVisibility(View.VISIBLE);
            setCut(model == null ? 0 : model.cutAxis);
        }
        if (s >= 0 && model != null) open(model.body.parts[s]);
        root.requestApplyInsets();
    }

    @Override
    protected void onResume() {
        super.onResume();
        view.onResume();
    }

    @Override
    protected void onPause() {
        if (model != null) prefs.edit().putInt("anato_couche", model.stage).apply();
        view.onPause();
        super.onPause();
    }

    @Override
    public boolean onKeyUp(int code, KeyEvent e) {
        if (code == KeyEvent.KEYCODE_BACK) {
            if (searchBox.getVisibility() == View.VISIBLE) closeSearch();
            else if (sysBox.getVisibility() == View.VISIBLE) toggle(sysBox);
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
