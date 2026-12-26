package org.opengvr.star;

import org.opengvr.core.SteadyTracker;
import org.opengvr.core.Turn;
import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.hardware.GeomagneticField;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.location.Location;
import android.location.LocationManager;
import android.net.Uri;
import android.opengl.GLES20;
import android.opengl.GLSurfaceView;
import android.opengl.Matrix;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.preference.PreferenceManager;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.opengvr.core.GearVrController;
import org.opengvr.core.HeadTracker;
import org.opengvr.core.PassthroughLayer;
import org.opengvr.core.VrSettings;

import java.util.ArrayList;
import java.util.List;

import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.opengles.GL10;

/**
 * StarAR : StarGVR sans casque. On lève le téléphone vers le ciel : l'écran montre les étoiles,
 * les constellations et les planètes là où elles sont, sur l'image de la caméra ou seules.
 * Toucher un astre ouvre sa fiche ; boutons : vue, recherche vocale, visite guidée, voyage, réglages.
 */
public class StarArActivity extends Activity implements StarScene.Listener, SensorEventListener {
    private final Handler ui = new Handler(Looper.getMainLooper());
    private StarScene scene;
    private GLSurfaceView glView;
    /** Suivi d'après le gyroscope brut ; ou celui d'Android si le téléphone n'a pas les capteurs (l'un des deux est nul). */
    private SteadyTracker steady;
    private HeadTracker tracker;
    private PassthroughLayer passthrough;
    private SensorManager sensors;
    private SharedPreferences prefs;
    private final float[] rotMatrix = new float[9];
    private TextView label, hint;
    private Button viewButton;
    /** Champ de vision vertical de l'écran (degrés), modifiable en pinçant. */
    private volatile float fovY = 55;
    /** Zoom au pincement (1 = normal) : agrandit à la fois l'image de la caméra et le ciel simulé. */
    private volatile float zoom = 1f;
    /** Alignement du ciel simulé sur l'image réelle : hauteur et inclinaison (degrés). */
    private volatile float alignPitch, alignRoll;
    private volatile float aspect = 2f;
    private final float[] head = new float[9], view = new float[16], proj = new float[16], invVp = new float[16];
    /** Visite : cap au moment de l'arrivée, pour mettre l'astre devant le téléphone. */
    private volatile float visitYaw;
    private List<SkyGuide.TourItem> tour = new ArrayList<>();
    private int tourIndex = -1;
    private SpeechRecognizer recognizer;
    private GearUi gearUi;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON | WindowManager.LayoutParams.FLAG_FULLSCREEN);
        prefs = PreferenceManager.getDefaultSharedPreferences(this);
        VrSettings settings = VrSettings.load(this);
        // Pas de manette ici : l'objet existe mais n'est jamais connecté
        scene = new StarScene(new GearVrController(this), this);
        passthrough = new PassthroughLayer(this);
        scene.phone = true;
        scene.setPassthrough(passthrough, settings);
        scene.setContext(this);
        scene.addCardinals(new String[]{"N", "NE", "E", "SE", "S", "SW", "W", "NW"});
        sensors = (SensorManager) getSystemService(SENSOR_SERVICE);
        if (SteadyTracker.supported(this)) {
            steady = new SteadyTracker(this, new SteadyTracker.Listener() {
                @Override
                public void onNorth(double az, float strength) {
                    scene.north(az, strength);
                }

                @Override
                public void onSecond(double rate, double agitation) {
                    // Main presque immobile pendant une seconde : ce qui tourne encore est la dérive
                    if (agitation < 0.6 && !manual) {
                        scene.heading.still(SystemClock.uptimeMillis(), rate);
                    }
                }
            });
            scene.heading.driftNoise = 0.001;
        } else {
            tracker = new HeadTracker(this);
        }
        scene.heading.setScale(prefs.getFloat("star_scale", 0));
        List<String> perms = new ArrayList<>();
        for (String p : new String[]{Manifest.permission.CAMERA, Manifest.permission.ACCESS_COARSE_LOCATION}) {
            if (checkSelfPermission(p) != PackageManager.PERMISSION_GRANTED) {
                perms.add(p);
            }
        }
        if (!perms.isEmpty()) {
            requestPermissions(perms.toArray(new String[0]), 7);
        }
        loadLocation();
        applyOptions();
        gearUi = new GearUi(this, new Gear(prefs));
        buildUi();
        scene.visitPointing = false;
        scene.post(scene::startObserve);
        if (org.opengvr.core.DebugMode.on(this)) {
            debugExtras();
        }
        if (org.opengvr.core.DebugMode.on(this) && getIntent().hasExtra("visit")) {
            int d = getIntent().getIntExtra("visit", 0);
            ui.postDelayed(() -> travel(d), 1500);
        }
    }

    /** Essais : gear (liste JSON, seulement si rien n'est enregistré), montage, focale, fiche et aperçu d'un astre. */
    private void debugExtras() {
        Intent i = getIntent();
        if (i.hasExtra("gear") && !prefs.contains("starar_gear")) {
            prefs.edit().putString("starar_gear", i.getStringExtra("gear")).apply();
            gearUi.gear.reload();
        }
        if (i.hasExtra("montage")) gearUi.gear.chosen = i.getIntExtra("montage", -1);
        if (i.hasExtra("focale")) gearUi.gear.focal = i.getFloatExtra("focale", 50);
        if (i.hasExtra("zoom")) zoom = i.getFloatExtra("zoom", 1);
        if (i.hasExtra("etalonne")) ui.postDelayed(this::startSpin, 3000);
        if (i.hasExtra("materiel")) ui.postDelayed(gearUi::showGear, 2500);
        for (int kind : new int[]{SkyGuide.K_BODY, SkyGuide.K_DSO}) {
            String k = kind == SkyGuide.K_BODY ? "astre" : "objet";
            if (!i.hasExtra(k)) continue;
            int n = i.getIntExtra(k, 0);
            ui.postDelayed(() -> {
                showObjectInfo(kind, n, null, true);
                if (i.hasExtra("cadrage")) {
                    float size = kind == SkyGuide.K_DSO ? DeepSky.SIZE[n][0] / 60 : (float) Math.toDegrees(PreviewView.angular(scene.ephemeris(), n));
                    gearUi.showPreview(sheetTitle.getText().toString(), kind == SkyGuide.K_DSO ? DeepSky.ALL[n].dir() : scene.ephemeris().dir[n].clone(), size);
                } else if (i.hasExtra("ferme")) hideSheet();
            }, 3000);
        }
    }

    // --- Interface ---

    /** Mode nuit : tout en rouge sur noir, écran très sombre (les pupilles restent dilatées). */
    private boolean night;

    /** Couleur selon le mode : de jour, ou rouge sombre de nuit (même opacité). */
    int col(int day) {
        if (!night) {
            return day;
        }
        int a = Color.alpha(day);
        float lum = (Color.red(day) * 0.3f + Color.green(day) * 0.59f + Color.blue(day) * 0.11f) / 255f;
        return Color.argb(a, Math.round(40 + 150 * lum), 0, 0);
    }

    /**
     * Mode nuit : texte sans émojis (ils s'affichent toujours en couleur, quel que soit le thème) ;
     * « ✕ », flèches et ponctuation sont gardés.
     */
    String nt(String t) {
        if (t == null) {
            return null;
        }
        String r = t.replaceAll("[\\x{1F000}-\\x{1FAFF}\\x{2600}-\\x{2714}\\x{2716}-\\x{27BF}\\x{2B50}-\\x{2B55}\\x{25B6}\\x{25C0}\\x{FE0F}\\x{200D}]", "");
        // Espaces en trop seulement : les sauts de ligne (paragraphes des fiches) sont gardés
        return r.replaceAll("^[ \\t·]+", "").replaceAll("[ \\t]{2,}", " ");
    }

    /** Pose une icône plate à gauche du texte (ou l'enlève si kind < 0). */
    private void setIcon(TextView v, int kind) {
        if (kind < 0) {
            return;
        }
        // Icône insérée dans le texte : elle reste collée au mot, même dans un bouton centré
        LineIcon ic = new LineIcon(kind, col(Color.WHITE), dp(19));
        android.text.SpannableString sp = new android.text.SpannableString("\u00A0 " + v.getText());
        int align = android.os.Build.VERSION.SDK_INT >= 29 ? android.text.style.DynamicDrawableSpan.ALIGN_CENTER
                : android.text.style.DynamicDrawableSpan.ALIGN_BOTTOM;
        sp.setSpan(new android.text.style.ImageSpan(ic, align), 0, 1, android.text.Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
        v.setText(sp);
    }

    /** Boîte de dialogue affichée aux couleurs du mode (boutons compris). */
    void styleDialog(AlertDialog d) {
        if (!night) {
            return;
        }
        for (int w : new int[]{AlertDialog.BUTTON_POSITIVE, AlertDialog.BUTTON_NEGATIVE, AlertDialog.BUTTON_NEUTRAL}) {
            Button b = d.getButton(w);
            if (b != null) {
                b.setTextColor(col(Color.WHITE));
            }
        }
    }

    /** Retire les émojis et symboles de tête d'un libellé (« 🚀 Voyage » → « Voyage »), garde « ✕ » seul. */
    private static String stripEmoji(String t) {
        String r = t.replaceAll("^[^\\p{L}\\p{N}]+", "").trim();
        return r.isEmpty() ? t : r;
    }

    /** Boîte de dialogue au thème du mode (rouge sur noir la nuit). */
    AlertDialog.Builder dialog() {
        return night ? new AlertDialog.Builder(this, R.style.NightDialog) : new AlertDialog.Builder(this);
    }

    /** Applique le mode nuit : rendu rouge, couleurs de l'interface, luminosité de l'écran au minimum. */
    private void applyNight() {
        scene.nightMode = night;
        WindowManager.LayoutParams lp = getWindow().getAttributes();
        lp.screenBrightness = night ? Math.max(0.01f, pref("star_night_bright", 15) / 100f)
                : WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE;
        getWindow().setAttributes(lp);
        if (root == null) {
            return;
        }
        cross.setTextColor(col(Color.argb(170, 255, 255, 255)));
        label.setTextColor(col(Color.rgb(200, 220, 255)));
        hint.setTextColor(col(Color.rgb(200, 220, 255)));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(night ? Color.argb(235, 0, 0, 0) : Color.argb(225, 10, 16, 36));
        bg.setStroke(dp(1), col(Color.argb(200, 120, 175, 255)));
        bg.setCornerRadius(dp(14));
        sheet.setBackground(bg);
        sheetTitle.setTextColor(col(Color.rgb(150, 195, 255)));
        sheetText.setTextColor(col(Color.rgb(225, 230, 240)));
        sheetClose.setBackground(slant());
        sheetClose.setTextColor(col(Color.WHITE));
        if (settingsPanel != null) {
            // Recréé aux nouvelles couleurs à la prochaine ouverture
            boolean was = settingsVisible();
            root.removeView(settingsPanel);
            settingsPanel = null;
            if (was) {
                ui.post(this::showOptions);
            }
        }
        layoutForOrientation();
    }

    private SlantDrawable slant() {
        return new SlantDrawable(night ? Color.argb(170, 20, 0, 0) : Color.argb(160, 14, 24, 52),
                col(Color.rgb(120, 175, 255)), dp(1.6f));
    }

    int dp(float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()));
    }

    /** Bouton en parallélogramme « /____/ » (voir SlantDrawable). */
    Button button(String text, View.OnClickListener l) {
        Button b = new Button(this);
        // Icône plate dessinée (à la place de l'émoji du libellé), dans la couleur du texte
        b.setText(nt(text));
        setIcon(b, LineIcon.forLabel(text));
        b.setAllCaps(false);
        b.setTextColor(col(Color.WHITE));
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        b.setBackground(slant());
        int h = dp(40);
        int pad = Math.round(SlantDrawable.slant(h)) + dp(6);
        b.setPadding(pad, 0, pad, 0);
        b.setMinHeight(h);
        b.setMinimumHeight(h);
        b.setStateListAnimator(null);
        b.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, h);
        lp.setMargins(dp(3), dp(4), dp(3), dp(4));
        b.setLayoutParams(lp);
        return b;
    }

    private TextView text(float sp) {
        TextView t = new TextView(this);
        t.setTextColor(Color.rgb(200, 220, 255));
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setShadowLayer(6, 0, 0, Color.BLACK);
        t.setGravity(Gravity.CENTER);
        return t;
    }

    private FrameLayout root;
    private TextView cross;
    private Button sheetClose;
    private View toolbar;
    /** Fiche (moitié droite en paysage, moitié basse en portrait). */
    private LinearLayout sheet;
    private TextView sheetTitle, sheetText;
    private LinearLayout sheetButtons;
    /** Décalage de l'image (repère écran -1..1) : l'astre visité se place dans la moitié libre. */
    private volatile float shiftX, shiftY, shiftTargetX, shiftTargetY;

    boolean portrait() {
        return getResources().getConfiguration().orientation == android.content.res.Configuration.ORIENTATION_PORTRAIT;
    }

    private void buildUi() {
        root = new FrameLayout(this);
        glView = new GLSurfaceView(this);
        glView.setEGLContextClientVersion(2);
        glView.setRenderer(renderer);
        root.addView(glView);
        gearUi.attachFrame(root);

        cross = text(30);
        cross.setText("＋");
        cross.setTextColor(Color.argb(170, 255, 255, 255));
        root.addView(cross, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER));

        label = text(20);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
        lp.bottomMargin = dp(34);
        root.addView(label, lp);
        hint = text(15);
        FrameLayout.LayoutParams hp = new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
        hp.bottomMargin = dp(8);
        root.addView(hint, hp);

        follow = new FollowButton(this);
        follow.setVisibility(View.GONE);
        follow.setOnClickListener(v -> stopManual());
        root.addView(follow, new FrameLayout.LayoutParams(dp(48), dp(48), Gravity.TOP | Gravity.START));

        // Fiche descriptive
        sheet = new LinearLayout(this);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setPadding(dp(18), dp(14), dp(18), dp(12));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.argb(225, 10, 16, 36));
        bg.setStroke(dp(1), Color.argb(200, 120, 175, 255));
        bg.setCornerRadius(dp(14));
        sheet.setBackground(bg);
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        sheetTitle = new TextView(this);
        sheetTitle.setTextColor(Color.rgb(150, 195, 255));
        sheetTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        sheetTitle.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        head.addView(sheetTitle, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        sheetClose = button("✕", v -> hideSheet());
        head.addView(sheetClose);
        sheet.addView(head);
        android.widget.ScrollView sv = new android.widget.ScrollView(this);
        LinearLayout inner = new LinearLayout(this);
        inner.setOrientation(LinearLayout.VERTICAL);
        sheetText = new TextView(this);
        sheetText.setTextColor(Color.rgb(225, 230, 240));
        sheetText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        sheetText.setLineSpacing(0, 1.15f);
        inner.addView(sheetText);
        sheetButtons = new LinearLayout(this);
        sheetButtons.setOrientation(LinearLayout.VERTICAL);
        sheetButtons.setPadding(0, dp(10), 0, 0);
        inner.addView(sheetButtons);
        sv.addView(inner);
        sheet.addView(sv, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));
        sheet.setVisibility(View.GONE);
        root.addView(sheet);

        setContentView(root);
        applyNight();
        fullScreen();
        layoutForOrientation();
    }

    /** Plein écran : barres du système masquées (elles reviennent d'un glissement depuis le bord). */
    void fullScreen() {
        root.setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN);
    }

    /** Barre d'outils : colonne à gauche en paysage, rangée en haut en portrait ; fiche sur une moitié. */
    private void layoutForOrientation() {
        boolean port = portrait();
        if (toolbar != null) {
            root.removeView(toolbar);
        }
        // Boutons toujours en haut : une rangée en paysage, deux rangées en portrait (tout reste visible)
        viewButton = button("", v -> cycleView());
        // Portrait : libellés courts pour que tout tienne sans être coupé
        // Pendant un voyage, viser ou chercher dans le ciel n'a pas de sens : retour au ciel à la place
        boolean trip = travelling();
        Button[] all = trip
                ? new Button[]{button(port ? "🔭 Retour ciel" : "🔭 Retour au ciel", v -> backToSky()),
                        button("🚀 Voyage", v -> showDestinations()), button("📖 Fiche", v -> showVisitInfo()),
                        button("⚙ Réglages", v -> showOptions())}
                : new Button[]{viewButton, button(port ? "🎤 Voix" : "🎤 Rechercher", v -> startVoiceSearch()),
                        button(port ? "🌟 Visite" : "🌟 Visite guidée", v -> showTour()), button("🚀 Voyage", v -> showDestinations()),
                        button("⚙ Réglages", v -> showOptions())};
        cross.setVisibility(trip ? View.GONE : View.VISIBLE);
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.VERTICAL);
        bar.setPadding(dp(4), dp(4), dp(4), 0);
        int[][] rows = trip ? port ? new int[][]{{0, 1}, {2, 3}} : new int[][]{{0, 1, 2, 3}}
                : port ? new int[][]{{0, 1, 2}, {3, 4}} : new int[][]{{0, 1, 2, 3, 4}};
        for (int[] row : rows) {
            LinearLayout r = new LinearLayout(this);
            r.setOrientation(LinearLayout.HORIZONTAL);
            r.setGravity(Gravity.CENTER_HORIZONTAL);
            for (int i : row) {
                Button bt = all[i];
                LinearLayout.LayoutParams p = (LinearLayout.LayoutParams) bt.getLayoutParams();
                if (port) {
                    // Portrait : les boutons d'une rangée se partagent la largeur
                    p.width = 0;
                    p.weight = 1;
                }
                bt.setSingleLine(true);
                bt.setEllipsize(android.text.TextUtils.TruncateAt.END);
                r.addView(bt);
            }
            bar.addView(r, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT));
        }
        View tb = bar;
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP);
        root.addView(tb, lp);
        toolbar = tb;
        // Fiche : moitié droite (paysage) ou moitié basse (portrait)
        android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
        FrameLayout.LayoutParams sp = port
                ? new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, dm.heightPixels / 2, Gravity.BOTTOM)
                : new FrameLayout.LayoutParams(dm.widthPixels / 2, FrameLayout.LayoutParams.MATCH_PARENT, Gravity.END);
        // Sous la barre de boutons en paysage
        sp.setMargins(dp(6), port ? dp(6) : dp(58), dp(6), dp(6));
        sheet.setLayoutParams(sp);
        // Bouton de suivi : sous la barre, à gauche (jamais sous la fiche)
        FrameLayout.LayoutParams fp = (FrameLayout.LayoutParams) follow.getLayoutParams();
        fp.setMargins(dp(10), dp(port ? 108 : 60), 0, 0);
        follow.setLayoutParams(fp);
        follow.colors(col(Color.WHITE), night ? Color.argb(190, 20, 0, 0) : Color.argb(180, 14, 24, 52));
        updateViewButton();
        updateShift();
    }

    private boolean travelling() {
        int s = scene.getState();
        return s == StarScene.TRAVEL || s == StarScene.VISIT;
    }

    private void backToSky() {
        hideSheet();
        scene.post(scene::startObserve);
    }

    /** Voyage, fiche ouverte : l'astre glisse au centre de la moitié libre ; fiche fermée : il revient au centre. */
    private void updateShift() {
        boolean open = sheet != null && sheet.getVisibility() == View.VISIBLE
                && (scene.getState() == StarScene.VISIT || scene.getState() == StarScene.TRAVEL);
        boolean port = portrait();
        shiftTargetX = open && !port ? -0.5f : 0;
        shiftTargetY = open && port ? 0.5f : 0;
    }

    @Override
    public void onConfigurationChanged(android.content.res.Configuration c) {
        super.onConfigurationChanged(c);
        int rot = getWindowManager().getDefaultDisplay().getRotation();
        setTrackerRotation(rot);
        passthrough.setDisplayRotation(rot);
        layoutForOrientation();
        gearUi.rotated();
    }

    private void hideSheet() {
        sheet.setVisibility(View.GONE);
        updateShift();
    }

    private void updateViewButton() {
        viewButton.setText(portrait() ? new String[]{"Ciel", "AR+", "AR"}[scene.viewMode]
                : new String[]{"Ciel seul", "AR + lignes", "AR seule"}[scene.viewMode]);
        setIcon(viewButton, LineIcon.EYE);
    }

    private final Runnable refresh = new Runnable() {
        @Override
        public void run() {
            String t = scene.aimLabel;
            String target = scene.targetName;
            if (target != null && scene.getState() == StarScene.OBSERVE) {
                t = scene.targetCentered ? "🎯 " + target : "› " + target + " · " + Math.round(scene.targetOff) + "°";
            }
            if (spin > 0) {
                t = spin == 1 ? "Croix sur un point réel, fixe et lointain"
                        : spinText != null && scene.spinProgress() < 20 ? spinText : Turn.progressText(scene.spinProgress(), "point");
            }
            label.setText(t == null || travelling() ? "" : nt(t));
            updateGuideArea();
            if (manual && !canExplore()) {
                stopManual();   // réalité augmentée ou voyage : retour au suivi
            }
            follow.setVisibility(manual ? View.VISIBLE : View.GONE);
            gearUi.updateFrame(scene.getState() == StarScene.OBSERVE, proj[0], proj[5]);
            ui.postDelayed(this, 80);
        }
    };

    /** Partie du ciel que l'on voit réellement : sans la fiche ouverte (et, pour la flèche, sans les boutons ni les textes). */
    private void updateGuideArea() {
        float w = Math.max(1, root.getWidth()), h = Math.max(1, root.getHeight());
        float right = w, bottom = h;
        if (sheet.getVisibility() == View.VISIBLE && sheet.getWidth() > 0) {
            if (portrait()) bottom = sheet.getTop();
            else right = sheet.getLeft();
        }
        scene.guideArea = new float[]{-1, 2 * right / w - 1, 1 - 2 * bottom / h, 1};
        float top = toolbar.getBottom(), low = Math.min(bottom, label.getTop());
        scene.arrowArea = new float[]{-1, 2 * right / w - 1, 1 - 2 * low / h, 1 - 2 * top / h};
    }

    // Accès pour GearUi
    LinearLayout settingsBox() {
        return settingsRows;
    }

    FrameLayout root() {
        return root;
    }

    boolean isNight() {
        return night;
    }

    float[] zenith() {
        return scene.zenithSky();
    }

    Ephemeris ephemeris() {
        return scene.ephemeris();
    }

    private void showHint(String text) {
        hint.setText(nt(text));
        ui.removeCallbacks(clearHint);
        ui.postDelayed(clearHint, 5000);
    }

    private final Runnable clearHint = () -> hint.setText("");

    // --- Exploration au doigt (vue « ciel seul ») : le ciel ne suit plus le téléphone ---

    /** Vrai quand la vue est tenue au doigt ; direction regardée (radians), inclinaison résorbée en douceur. */
    private volatile boolean manual;
    private volatile float manYaw, manPitch, manRoll;
    private FollowButton follow;

    private boolean canExplore() {
        return scene.getState() == StarScene.OBSERVE && scene.viewMode == StarScene.VIEW_VR;
    }

    private void startManual() {
        // On part de la vue actuelle : pas de saut à l'écran
        float[] h = head.clone();
        float fx = -h[2], fy = -h[5], fz = -h[8];
        manPitch = (float) Math.asin(Math.max(-1, Math.min(1, fy)));
        manYaw = (float) Math.atan2(fx, -fz);
        manRoll = 0;
        float[] m = new float[9];
        manualHead(m);
        // Inclinaison du téléphone : angle entre les deux axes x
        manRoll = (float) Math.atan2(m[1] * h[0] + m[4] * h[3] + m[7] * h[6], m[0] * h[0] + m[3] * h[3] + m[6] * h[6]);
        scene.held = true;
        scene.compassOn = false;   // la boussole ne doit pas corriger une vue tenue au doigt
        manual = true;
        showHint("Exploration au doigt · bouton rond : suivi du téléphone");
    }

    private void stopManual() {
        manual = false;
        scene.held = false;
        scene.compassOn = true;
    }

    private void drag(float dx, float dy) {
        float k = 2 / (Math.max(0.05f, proj[5]) * Math.max(1, glView.getHeight()));
        manYaw -= dx * k / Math.max(0.2f, (float) Math.cos(manPitch));
        manPitch = Math.max(-1.55f, Math.min(1.55f, manPitch + dy * k));
    }

    /** Rotation tête → monde (en lignes) : lacet, hauteur, inclinaison. */
    private void manualHead(float[] m) {
        float cy = (float) Math.cos(manYaw), sy = (float) Math.sin(manYaw), cp = (float) Math.cos(manPitch), sp = (float) Math.sin(manPitch);
        float cr = (float) Math.cos(manRoll), sr = (float) Math.sin(manRoll);
        float[] x = {cy, 0, sy}, y = {-sy * sp, cp, cy * sp}, z = {-sy * cp, -sp, cy * cp};
        for (int i = 0; i < 3; i++) {
            m[i * 3] = x[i] * cr + y[i] * sr;
            m[i * 3 + 1] = -x[i] * sr + y[i] * cr;
            m[i * 3 + 2] = z[i];
        }
    }

    // --- Rendu : une seule vue, plein écran, orientée par les capteurs du téléphone ---

    private final GLSurfaceView.Renderer renderer = new GLSurfaceView.Renderer() {
        @Override
        public void onSurfaceCreated(GL10 gl, EGLConfig config) {
            scene.onGlInit();
            // Les réglages de l'appli priment sur ceux du casque (lus par la caméra à l'initialisation)
            currentLens = -2;
            updateLens();
            passthrough.setFovScale(prefs.getFloat("starar_fov", 1f));
        }

        @Override
        public void onSurfaceChanged(GL10 gl, int w, int h) {
            GLES20.glViewport(0, 0, w, h);
            aspect = (float) w / Math.max(1, h);
            scene.starScale = Math.max(1, Math.min(w, h) / 600f);
        }

        @Override
        public void onDrawFrame(GL10 gl) {
            boolean hand = manual && canExplore();
            if (hand) {
                manRoll *= 0.88f;
                manualHead(head);
            } else {
                headRotation(head, 0.02f);
            }
            if (scene.getState() == StarScene.TRAVEL || scene.getState() == StarScene.VISIT) {
                // Voyage : l'astre est posé devant la direction du téléphone à l'arrivée
                rotateYaw(head, -visitYaw);
            }
            if (!hand && (alignPitch != 0 || alignRoll != 0)) {
                applyAlignment(head, alignPitch, alignRoll);
            }
            scene.onFrame(head);
            // Vue = transposée de la rotation tête → monde
            for (int i = 0; i < 3; i++) {
                for (int j = 0; j < 3; j++) {
                    view[j * 4 + i] = head[j * 3 + i];
                }
            }
            view[3] = view[7] = view[11] = view[12] = view[13] = view[14] = 0;
            view[15] = 1;
            // Champ de vision réglé sur le plus petit côté de l'écran (portrait comme paysage)
            float fy = aspect >= 1 ? fovY
                    : (float) Math.toDegrees(2 * Math.atan(Math.tan(Math.toRadians(fovY) / 2) / aspect));
            if (scene.getState() == StarScene.OBSERVE && scene.viewMode != StarScene.VIEW_VR && passthrough.isAvailable()) {
                // Réalité augmentée : même champ que la caméra, l'image remplit l'écran
                double hf = passthrough.horizontalFov();
                fy = aspect < 1 ? (float) Math.toDegrees(hf)
                        : (float) Math.toDegrees(2 * Math.atan(Math.tan(hf / 2) / aspect));
            }
            // Zoom : même grossissement pour la caméra (dessinée avec cette projection) et le ciel.
            // En AR, l'objectif ouvert donne déjà son facteur ; le reste est un agrandissement numérique.
            boolean arView = scene.getState() == StarScene.OBSERVE && scene.viewMode != StarScene.VIEW_VR
                    && passthrough.isAvailable();
            float mag = arView ? zoom / passthrough.activeZoomRatio() : zoom;
            fy = (float) Math.toDegrees(2 * Math.atan(Math.tan(Math.toRadians(fy) / 2) / mag));
            Matrix.perspectiveM(proj, 0, fy, aspect, 0.1f, 100f);
            // Décalage progressif (l'astre visité glisse vers la moitié libre de l'écran)
            shiftX += (shiftTargetX - shiftX) * 0.15f;
            shiftY += (shiftTargetY - shiftY) * 0.15f;
            if (Math.abs(shiftX) > 1e-3f || Math.abs(shiftY) > 1e-3f) {
                float[] t = new float[16], p2 = new float[16];
                Matrix.setIdentityM(t, 0);
                Matrix.translateM(t, 0, shiftX, shiftY, 0);
                Matrix.multiplyMM(p2, 0, t, 0, proj, 0);
                System.arraycopy(p2, 0, proj, 0, 16);
            }
            Matrix.multiplyMM(invVp, 0, proj, 0, view, 0);
            Matrix.invertM(invVp, 0, invVp, 0);
            scene.drawEye(0, view, proj);
        }
    };

    /**
     * Décale le ciel simulé par rapport à l'image de la caméra (qui reste fixée à l'écran) :
     * rotation dans le repère du téléphone, hauteur (axe x) puis inclinaison (axe z).
     */
    private static void applyAlignment(float[] h, float pitchDeg, float rollDeg) {
        float[] r = new float[16];
        Matrix.setRotateM(r, 0, pitchDeg, 1, 0, 0);
        Matrix.rotateM(r, 0, rollDeg, 0, 0, 1);
        float[] out = new float[9];
        for (int i = 0; i < 3; i++) {
            for (int j = 0; j < 3; j++) {
                float v = 0;
                for (int k = 0; k < 3; k++) {
                    // h' = h · Rᵀ (matrices en lignes ; r en colonnes : R[j][k] = r[k*4+j])
                    v += h[i * 3 + k] * r[k * 4 + j];
                }
                out[i * 3 + j] = v;
            }
        }
        System.arraycopy(out, 0, h, 0, 9);
    }

    private static void rotateYaw(float[] m, float deg) {
        double a = Math.toRadians(deg);
        float c = (float) Math.cos(a), s = (float) Math.sin(a);
        // Rotation du monde autour de la verticale : lignes x et z de la matrice tête → monde
        for (int col = 0; col < 3; col++) {
            float x = m[col], z = m[6 + col];
            m[col] = c * x + s * z;
            m[6 + col] = -s * x + c * z;
        }
    }

    /** Direction (repère monde) sous un point de l'écran. */
    private float[] rayAt(float sx, float sy) {
        float nx = 2 * sx / glView.getWidth() - 1, ny = 1 - 2 * sy / glView.getHeight();
        float[] near = {nx, ny, -1, 1}, far = {nx, ny, 1, 1}, a = new float[4], b = new float[4];
        Matrix.multiplyMV(a, 0, invVp, 0, near, 0);
        Matrix.multiplyMV(b, 0, invVp, 0, far, 0);
        float dx = b[0] / b[3] - a[0] / a[3], dy = b[1] / b[3] - a[1] / a[3], dz = b[2] / b[3] - a[2] / a[3];
        float l = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        return new float[]{dx / l, dy / l, dz / l};
    }

    // --- Toucher : toucher un astre = sa fiche ; pincer = zoom ; glisser en voyage = tourner l'astre ---

    private ScaleGestureDetector scaler;
    private float lastX, lastY, downX, downY;
    private long downTime;
    private boolean oneFinger, dragging;

    @Override
    public boolean onTouchEvent(MotionEvent ev) {
        if (scaler == null) {
            scaler = new ScaleGestureDetector(this, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                @Override
                public boolean onScale(ScaleGestureDetector d) {
                    zoom = Math.max(minZoom(), Math.min(10f, zoom * d.getScaleFactor()));
                    updateLens();
                    showHint("Zoom ×" + SkyGuide.fmt(zoom, 1) + (lensChoice() < 0
                            ? " · " + org.opengvr.core.CameraLenses.NAMES[Math.max(0, currentLens)].toLowerCase(java.util.Locale.FRANCE) : ""));
                    return true;
                }
            });
        }
        scaler.onTouchEvent(ev);
        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                oneFinger = true;
                dragging = false;
                lastX = downX = ev.getX();
                lastY = downY = ev.getY();
                downTime = SystemClock.uptimeMillis();
                break;
            case MotionEvent.ACTION_MOVE:
                if (scene.getState() == StarScene.VISIT && ev.getPointerCount() == 1) {
                    float k = fovY / zoom / glView.getHeight();
                    float dx = (ev.getX() - lastX) * k, dy = (ev.getY() - lastY) * k;
                    scene.post(() -> scene.rotateScene(dx * 1.5f, dy * 1.5f));
                }
                if (oneFinger && ev.getPointerCount() == 1 && canExplore()) {
                    if (!dragging && Math.hypot(ev.getX() - downX, ev.getY() - downY) > dp(10)) {
                        dragging = true;
                        if (!manual) {
                            startManual();
                        }
                    } else if (dragging) {
                        drag(ev.getX() - lastX, ev.getY() - lastY);
                    }
                }
                lastX = ev.getX();
                lastY = ev.getY();
                break;
            case MotionEvent.ACTION_POINTER_DOWN:
                oneFinger = false;   // pincement : le doigt restant ne déplace pas le ciel
                break;
            case MotionEvent.ACTION_UP:
                boolean tap = oneFinger && !dragging && Math.hypot(ev.getX() - downX, ev.getY() - downY) < 30
                        && SystemClock.uptimeMillis() - downTime < 400 && !scaler.isInProgress();
                if (tap) {
                    onTap(ev.getX(), ev.getY());
                }
                break;
            default:
                break;
        }
        return true;
    }

    private void onTap(float x, float y) {
        int s = scene.getState();
        if (s == StarScene.VISIT) {
            showVisitInfo();
            return;
        }
        if (s != StarScene.OBSERVE) {
            return;
        }
        // Le point touché devient la visée le temps d'une image, puis on lit ce qui s'y trouve
        scene.aimOverride = rayAt(x, y);
        ui.postDelayed(() -> {
            showObserveInfo();
            scene.aimOverride = null;
        }, 120);
    }

    // --- Lieu et boussole ---

    private void setTrackerRotation(int rot) {
        if (steady != null) {
            steady.setDisplayRotation(rot);
        } else {
            tracker.setDisplayRotation(rot);
        }
    }

    private void headRotation(float[] out, float prediction) {
        if (steady != null) {
            steady.getHeadRotation(out, prediction);
        } else {
            tracker.getHeadRotation(out, prediction);
        }
    }

    private void loadLocation() {
        double lat = Double.longBitsToDouble(prefs.getLong("star_lat", Double.doubleToLongBits(48.85)));
        double lon = Double.longBitsToDouble(prefs.getLong("star_lon", Double.doubleToLongBits(2.35)));
        if (checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
            try {
                LocationManager lm = (LocationManager) getSystemService(LOCATION_SERVICE);
                Location best = null;
                for (String p : lm.getProviders(true)) {
                    Location l = lm.getLastKnownLocation(p);
                    if (l != null && (best == null || l.getTime() > best.getTime())) {
                        best = l;
                    }
                }
                if (best != null) {
                    lat = best.getLatitude();
                    lon = best.getLongitude();
                    prefs.edit().putLong("star_lat", Double.doubleToLongBits(lat))
                            .putLong("star_lon", Double.doubleToLongBits(lon)).apply();
                }
            } catch (SecurityException ignored) {
            }
        }
        scene.latitude = lat;
        scene.longitude = lon;
        GeomagneticField field = new GeomagneticField((float) lat, (float) lon, 0, System.currentTimeMillis());
        scene.declination = field.getDeclination();
        scene.fieldStrength = field.getFieldStrength() / 1000;
    }

    @Override
    public void onSensorChanged(SensorEvent e) {
        SensorManager.getRotationMatrixFromVector(rotMatrix, e.values);
        // Direction de la caméra arrière (-z du téléphone) : azimut depuis le nord magnétique
        float east = -rotMatrix[2], north = -rotMatrix[5];
        if (east * east + north * north > 0.04f) {
            scene.compassAzimuth = (float) Math.toDegrees(Math.atan2(east, north));
            scene.compassTimeMs = SystemClock.uptimeMillis();
        }
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {
    }

    @Override
    protected void onResume() {
        super.onResume();
        int rot = getWindowManager().getDefaultDisplay().getRotation();
        setTrackerRotation(rot);
        passthrough.setDisplayRotation(rot);
        if (steady != null) {
            steady.start();
        } else {
            tracker.start();
        }
        scene.resumeHeading();
        Sensor rv = steady != null ? null : sensors.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR);
        if (rv != null) {
            sensors.registerListener(this, rv, SensorManager.SENSOR_DELAY_GAME);
        }
        loadLocation();
        glView.onResume();
        ui.post(refresh);
    }

    @Override
    protected void onPause() {
        sensors.unregisterListener(this);
        if (steady != null) {
            steady.stop();
        } else {
            tracker.stop();
        }
        stopSpin();
        ui.removeCallbacks(refresh);
        glView.onPause();
        scene.releaseCamera();   // dessin arrêté : plus rien ne rouvrira la caméra
        super.onPause();
    }

    @Override
    public void onBackPressed() {
        if (gearUi.closePreview()) {
            return;
        }
        if (settingsVisible()) {
            hideSettings();
            return;
        }
        if (spin > 0) {
            stopSpin();
            showHint("Étalonnage annulé");
            return;
        }
        if (sheet.getVisibility() == View.VISIBLE) {
            hideSheet();
            return;
        }
        int s = scene.getState();
        if (s == StarScene.VISIT || s == StarScene.TRAVEL || s == StarScene.VISIT_MENU) {
            scene.post(scene::startObserve);
        } else {
            super.onBackPressed();
        }
    }

    // --- Réglages ---

    private int pref(String key, int def) {
        return prefs.getInt(key, def);
    }

    private void applyOptions() {
        scene.viewMode = Math.max(0, Math.min(2, pref("star_view", 1)));
        scene.constellationMode = pref("star_constellations", 1);
        scene.starLimit = StarScene.LIMITS[StarScene.limitIndex(pref("star_limit", 60))] / 10f;
        scene.constellationLight = pref("star_const_light", 60) / 100f;
        scene.showGround = pref("star_ground", 1) == 1;
        scene.showEcliptic = pref("star_ecliptic", 1) == 1;
        scene.showerMode = pref("star_showers", 1);
        boolean n = pref("star_night", 0) == 1;
        if (n != night) {
            night = n;
            applyNight();
        }
        scene.compassOn = !manual;
        scene.manualYaw = prefs.getFloat("star_north_f", pref("star_north", 0));
        alignPitch = prefs.getFloat("starar_pitch", 0);
        alignRoll = prefs.getFloat("starar_roll", 0);
        passthrough.setFovScale(prefs.getFloat("starar_fov", 1f));
        updateLens();
        scene.blackHoleEnhanced = pref("star_black_hole", 1) == 1;
    }

    private void cycleView() {
        prefs.edit().putInt("star_view", (pref("star_view", 1) + 1) % 3).apply();
        applyOptions();
        updateViewButton();
    }

    /** Objectif choisi : -1 = automatique (suit le zoom), sinon CameraLenses.MAIN / WIDE / TELE. */
    private int lensChoice() {
        return pref("starar_lens_choice", -1);
    }

    private interface Choice {
        void chosen(int which);
    }

    // --- Panneau des réglages (aux couleurs du mode, lignes en parallélogramme) ---

    private FrameLayout settingsPanel;
    private LinearLayout settingsRows;
    private TextView settingsTitleView, settingsVersion;

    private void ensureSettingsPanel() {
        if (settingsPanel != null) {
            return;
        }
        settingsPanel = new FrameLayout(this);
        settingsPanel.setClickable(true);   // les touchers ne traversent pas vers le ciel
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(16), dp(14), dp(16), dp(12));
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        // Titre et, dessous en petit, la version ; croix à droite
        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        settingsTitleView = new TextView(this);
        settingsTitleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        settingsTitleView.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        settingsTitleView.setSingleLine(true);
        titles.addView(settingsTitleView);
        settingsVersion = new TextView(this);
        settingsVersion.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        titles.addView(settingsVersion);
        head.addView(titles, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        head.addView(button("✕", v -> hideSettings()));
        box.addView(head);
        android.widget.ScrollView sv = new android.widget.ScrollView(this);
        settingsRows = new LinearLayout(this);
        settingsRows.setOrientation(LinearLayout.VERTICAL);
        settingsRows.setPadding(0, dp(6), 0, dp(6));
        sv.addView(settingsRows);
        box.addView(sv, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));
        settingsPanel.addView(box, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT);
        lp.setMargins(dp(10), dp(10), dp(10), dp(10));
        root.addView(settingsPanel, lp);
        settingsPanel.setVisibility(View.GONE);
    }

    /** Ouvre une page du panneau : titre et fond aux couleurs du mode, lignes vidées. */
    void openSettingsPage(String title) {
        ensureSettingsPanel();
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(night ? Color.argb(240, 0, 0, 0) : Color.argb(235, 8, 13, 30));
        bg.setStroke(dp(1), col(Color.argb(200, 120, 175, 255)));
        bg.setCornerRadius(dp(16));
        settingsPanel.setBackground(bg);
        settingsTitleView.setText(nt(title));
        settingsTitleView.setTextColor(col(Color.rgb(150, 195, 255)));
        // Version signée : le numéro suffit ; version de test : commit et date pour savoir ce qui tourne
        settingsVersion.setText(org.opengvr.core.DebugMode.on(this) ? "StarAR " + BuildConfig.VERSION_NAME + " debug · "
                + BuildConfig.BUILD_ID + " · " + BuildConfig.BUILD_DATE : "StarAR " + BuildConfig.VERSION_NAME);
        settingsVersion.setTextColor(col(Color.argb(150, 255, 255, 255)));
        settingsRows.removeAllViews();
        settingsPanel.setVisibility(View.VISIBLE);
        settingsPanel.bringToFront();
    }

    private void hideSettings() {
        if (settingsPanel != null) {
            settingsPanel.setVisibility(View.GONE);
        }
    }

    private boolean settingsVisible() {
        return settingsPanel != null && settingsPanel.getVisibility() == View.VISIBLE;
    }

    void section(String name) {
        TextView h = new TextView(this);
        h.setText(name);
        h.setAllCaps(true);
        h.setLetterSpacing(0.1f);
        h.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        h.setTextColor(col(Color.rgb(140, 190, 255)));
        h.setPadding(dp(12), dp(14), 0, dp(4));
        settingsRows.addView(h);
    }

    /** Ligne de réglage en parallélogramme : nom à gauche, valeur actuelle à droite. */
    void row(String name, String value, Runnable onClick) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setBackground(slant());
        int h = dp(48);
        int pad = Math.round(SlantDrawable.slant(h)) + dp(8);
        r.setPadding(pad, dp(7), pad, dp(7));
        r.setMinimumHeight(h);
        r.setClickable(true);
        r.setOnClickListener(v -> onClick.run());
        TextView n = new TextView(this);
        n.setText(nt(name));
        setIcon(n, LineIcon.forLabel(name));
        n.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        n.setTextColor(col(Color.WHITE));
        r.addView(n, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        if (value != null) {
            TextView v = new TextView(this);
            v.setText(nt(value));
            v.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            v.setTextColor(col(Color.rgb(150, 195, 255)));
            v.setGravity(Gravity.END);
            v.setPadding(dp(8), 0, 0, 0);
            r.addView(v);
        }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(3), 0, dp(3));
        settingsRows.addView(r, lp);
    }

    /** Page de choix d'un réglage (le choix actuel est marqué), puis retour aux réglages. */
    private void choose(String title, String[] options, int current, Choice c) {
        openSettingsPage(title);
        for (int i = 0; i < options.length; i++) {
            int k = i;
            row((i == current ? "●  " : "○  ") + options[i], null, () -> {
                c.chosen(k);
                applyOptions();
                showOptions();
            });
        }
        section("");
        row("◀ Retour aux réglages", null, this::showOptions);
    }

    void showOptions() {
        List<org.opengvr.core.CameraLenses.Lens> lenses = org.opengvr.core.CameraLenses.available(this);
        int lc = lensChoice();
        org.opengvr.core.CameraLenses.Lens lens = lc >= 0 ? org.opengvr.core.CameraLenses.find(lenses, lc) : null;
        String[] consNames = {"Non", "Toutes", "Seulement la visée"};
        openSettingsPage("Réglages");

        section("Caméra");
        row("Objectif", lc < 0 ? "automatique" : lens != null ? lens.name() : "principal", () -> {
            String[] opts = new String[lenses.size() + 1];
            opts[0] = "Automatique (selon le zoom)";
            int cur = 0;
            for (int i = 0; i < lenses.size(); i++) {
                opts[i + 1] = lenses.get(i).name();
                if (lenses.get(i).kind == lc) {
                    cur = i + 1;
                }
            }
            choose("Objectif de la caméra", opts, cur, k -> {
                prefs.edit().putInt("starar_lens_choice", k == 0 ? -1 : lenses.get(k - 1).kind).apply();
                currentLens = -2;
                zoom = Math.max(zoom, minZoom());
            });
        });
        row("Aligner les étoiles sur l'image réelle", "›", () -> {
            hideSettings();
            showAlignment();
        });

        section("Observation");
        Gear.Setup setup = gearUi.gear.current();
        row("🔭 Mon matériel (photo, télescope)", setup == null ? "›" : setup.name(), gearUi::showGear);

        section("Affichage");
        int li = StarScene.limitIndex(pref("star_limit", 60));
        row("Étoiles visibles (magnitude)", li == 0 ? "automatique : " + (scene.currentLimit() < 0 ? "aucune"
                        : SkyGuide.fmt(scene.currentLimit(), 1)) : StarScene.LIMIT_NAMES[li], () ->
                choose("Étoiles visibles, jusqu'à la magnitude…", StarScene.LIMIT_NAMES, li,
                        k -> prefs.edit().putInt("star_limit", StarScene.LIMITS[k]).apply()));
        row("Constellations", consNames[scene.constellationMode].toLowerCase(java.util.Locale.FRANCE), () ->
                choose("Lignes des constellations", consNames, scene.constellationMode,
                        k -> prefs.edit().putInt("star_constellations", k).apply()));
        row("Luminosité des lignes", Math.round(scene.constellationLight * 100) + " %", () -> {
            String[] opts = {"20 %", "40 %", "60 %", "80 %", "100 %"};
            int cur = Math.max(0, Math.min(4, Math.round(scene.constellationLight * 5) - 1));
            choose("Luminosité des lignes", opts, cur,
                    k -> prefs.edit().putInt("star_const_light", (k + 1) * 20).apply());
        });
        row("Sol (vue « ciel seul »)", scene.showGround ? "oui" : "non", () ->
                choose("Sol dans la vue « ciel seul »", new String[]{"Oui", "Non"}, scene.showGround ? 0 : 1,
                        k -> prefs.edit().putInt("star_ground", k == 0 ? 1 : 0).apply()));
        row("Écliptique", scene.showEcliptic ? "oui" : "non", () ->
                choose("Écliptique (chemin du Soleil et des planètes)", new String[]{"Afficher", "Masquer"},
                        scene.showEcliptic ? 0 : 1, k -> prefs.edit().putInt("star_ecliptic", k == 0 ? 1 : 0).apply()));
        row("Étoiles filantes (radiants)", new String[]{"masquées", "actives", "toutes"}[scene.showerMode], () ->
                choose("Radiants des pluies d'étoiles filantes",
                        new String[]{"Masquer", "Seulement les pluies actives", "Toutes les pluies de l'année"},
                        scene.showerMode, k -> prefs.edit().putInt("star_showers", k).apply()));
        row("Trou noir", scene.blackHoleEnhanced ? "amélioré" : "simple", () ->
                choose("Trou noir", new String[]{"Simple", "Amélioré (lumière courbée)"}, scene.blackHoleEnhanced ? 1 : 0,
                        k -> prefs.edit().putInt("star_black_hole", k).apply()));

        section("Nuit");
        row("Mode nuit (rouge)", night ? "oui" : "non", () ->
                choose("Mode nuit : garde les yeux habitués au noir",
                        new String[]{"Non", "Oui : tout en rouge, écran assombri"}, night ? 1 : 0,
                        k -> prefs.edit().putInt("star_night", k).apply()));
        row("Luminosité en mode nuit", pref("star_night_bright", 15) + " %", () -> {
            hideSettings();
            showNightBrightness();
        });

        section("Calibrer le nord");
        row("Je vise l'étoile Polaire (centre de l'écran)", null, () -> calibrate(false));
        row("Je vise le nord (approximatif)", null, () -> calibrate(true));
        row("Étalonner sur un tour (facultatif)", Turn.value(scene.heading.scale()), this::startSpin);

        section("Dépannage");
        boolean debug = org.opengvr.core.DebugMode.setting(this);
        row("Mode debug", debug ? "oui" : "non", () -> {
            org.opengvr.core.DebugMode.set(this, !debug);
            showOptions();
        });
        if (org.opengvr.core.DebugReport.available(this)) {
            row("Envoyer les journaux au développeur", "›", () -> {
                hideSettings();
                org.opengvr.core.DebugReport.ask(this, (ok, m) -> showHint(m));
            });
        }
    }

    // --- Étalonnage sur un tour : le même point réel avant et après donne l'erreur du gyroscope ---

    /** 0 = non, 1 = premier repère, 2 = on tourne. */
    private int spin;
    private String spinText;
    private View spinBar;

    private void startSpin() {
        hideSettings();
        hideSheet();
        if (manual) {
            stopManual();
        }
        if (travelling()) {
            backToSky();
        }
        if (scene.viewMode == StarScene.VIEW_VR) {
            prefs.edit().putInt("star_view", StarScene.VIEW_AR_OVERLAY).apply();   // il faut voir le vrai paysage
            applyOptions();
            updateViewButton();
        }
        stopSpin();
        spin = 1;
        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_HORIZONTAL);
        long[] down = {0};
        Button ok = button("✔ Valider", v -> spinStep(down[0]));
        ok.setOnTouchListener((v, e) -> {
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
                down[0] = e.getEventTime();
            }
            return false;
        });
        bar.addView(button("✖ Annuler", v -> stopSpin()));
        bar.addView(ok);
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
        p.bottomMargin = dp(96);
        root.addView(bar, p);
        spinBar = bar;
    }

    private void stopSpin() {
        spin = 0;
        spinText = null;
        if (spinBar != null) {
            root.removeView(spinBar);
            spinBar = null;
        }
    }

    private void spinStep(long pressed) {
        scene.post(() -> {
            if (spin == 1) {
                scene.beginSpin(pressed);
                spinText = "Point enregistré. Faites un tour complet sur vous-même";
                spin = 2;
            } else if (spin == 2 && scene.spinProgress() < Turn.ENOUGH) {
                ui.post(() -> showHint("Finissez d'abord le tour"));
            } else if (spin == 2) {
                int k = scene.validateSpin(pressed);
                String r = Turn.text(k, scene.heading.scale(), "point");
                android.util.Log.i("StarAR", "Tour : " + r + " · parcouru " + scene.spinProgress() + " · échelle " + scene.heading.scale() * 100 + " %");
                if (k == Turn.DONE) {
                    prefs.edit().putFloat("star_scale", (float) scene.heading.scale()).apply();
                }
                spinText = r;
                ui.post(() -> {
                    showHint(r);
                    if (k == Turn.DONE || k == Turn.WRONG_PLACE) {
                        stopSpin();
                    }
                });
            }
        });
    }

    private void calibrate(boolean north) {
        hideSettings();
        if (manual) {
            // Vue tenue au doigt : elle ne dit rien de la direction réelle du téléphone
            stopManual();
            showHint("Suivi du téléphone rétabli : visez puis recommencez");
            return;
        }
        scene.post(() -> {
            float yaw = north ? scene.calibrateOnNorth() : scene.calibrateOnPole();
            ui.post(() -> {
                prefs.edit().putFloat("star_north_f", yaw).apply();
                showHint("Nord calibré (réglage fin : " + Math.round(yaw) + "°)");
            });
        });
    }

    // --- Objectif automatique ---

    /** Objectif demandé à la caméra (-2 = rien encore). */
    private volatile int currentLens = -2;

    /**
     * Choisit l'objectif selon le zoom (mode automatique) : grand-angle en dessous de ×1, principal,
     * puis téléobjectif dès que le zoom atteint son facteur ; le reste du grossissement est numérique.
     * Petite marge pour ne pas basculer sans cesse d'un objectif à l'autre près d'un seuil.
     */
    private void updateLens() {
        int choice = lensChoice();
        int want;
        List<org.opengvr.core.CameraLenses.Lens> lenses = org.opengvr.core.CameraLenses.available(this);
        if (choice >= 0) {
            want = choice;
        } else {
            want = org.opengvr.core.CameraLenses.MAIN;
            float best = 0;
            for (org.opengvr.core.CameraLenses.Lens l : lenses) {
                float margin = l.kind == currentLens ? 0.92f : 1.05f;
                if (zoom >= l.ratio * margin && l.ratio > best) {
                    best = l.ratio;
                    want = l.kind;
                }
            }
            if (best == 0) {
                float min = 99;
                for (org.opengvr.core.CameraLenses.Lens l : lenses) {
                    if (l.ratio < min) {
                        min = l.ratio;
                        want = l.kind;
                    }
                }
            }
        }
        if (want != currentLens) {
            currentLens = want;
            passthrough.setLens(want);
        }
    }

    /** Zoom minimal : celui du plus grand-angle (0,6 sur S24+) en automatique, 1 sinon. */
    private float minZoom() {
        if (lensChoice() >= 0) {
            return 1f;
        }
        float min = 1f;
        for (org.opengvr.core.CameraLenses.Lens l : org.opengvr.core.CameraLenses.available(this)) {
            min = Math.min(min, l.ratio);
        }
        return min;
    }

    /**
     * Alignement fin du ciel simulé sur l'image de la caméra, avec des curseurs : direction (nord),
     * hauteur, inclinaison et champ de la caméra. Les changements s'appliquent en direct.
     */
    private void showAlignment() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(8), dp(20), 0);
        TextView help = new TextView(this);
        help.setText("Visez une étoile brillante ou la Lune, puis déplacez les curseurs jusqu'à ce que le ciel simulé tombe sur l'image réelle.");
        help.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        help.setTextColor(col(Color.rgb(205, 212, 228)));
        box.addView(help);
        addSlider(box, "Direction (nord)", "°", -30, 30, prefs.getFloat("star_north_f", pref("star_north", 0)), 0.1f,
                v -> { prefs.edit().putFloat("star_north_f", v).apply(); scene.manualYaw = v; });
        addSlider(box, "Hauteur", "°", -10, 10, prefs.getFloat("starar_pitch", 0), 0.1f,
                v -> { prefs.edit().putFloat("starar_pitch", v).apply(); alignPitch = v; });
        addSlider(box, "Inclinaison", "°", -10, 10, prefs.getFloat("starar_roll", 0), 0.1f,
                v -> { prefs.edit().putFloat("starar_roll", v).apply(); alignRoll = v; });
        addSlider(box, "Champ de la caméra", " %", 80, 120, prefs.getFloat("starar_fov", 1f) * 100, 0.5f,
                v -> { prefs.edit().putFloat("starar_fov", v / 100f).apply(); passthrough.setFovScale(v / 100f); });
        AlertDialog dlg = dialog().setTitle("Aligner les étoiles").setView(box)
                .setPositiveButton("OK", null)
                .setNeutralButton("Remettre à zéro", (d, w) -> {
                    prefs.edit().putFloat("star_north_f", 0).putFloat("starar_pitch", 0).putFloat("starar_roll", 0)
                            .putFloat("starar_fov", 1f).apply();
                    applyOptions();
                }).create();
        // Fenêtre transparente en bas : on voit le ciel pendant le réglage
        dlg.show();
        styleDialog(dlg);
        if (dlg.getWindow() != null) {
            dlg.getWindow().setGravity(Gravity.BOTTOM);
            dlg.getWindow().setDimAmount(0f);
        }
    }

    /** Curseur de la luminosité de l'écran en mode nuit, appliqué en direct. */
    private void showNightBrightness() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(8), dp(20), 0);
        addSlider(box, "Luminosité de l'écran", " %", 1, 100, pref("star_night_bright", 15), 1, v -> {
            prefs.edit().putInt("star_night_bright", Math.round(v)).apply();
            if (night) {
                WindowManager.LayoutParams lp = getWindow().getAttributes();
                lp.screenBrightness = Math.max(0.01f, v / 100f);
                getWindow().setAttributes(lp);
            }
        });
        AlertDialog dlg = dialog().setTitle("Luminosité en mode nuit").setView(box)
                .setPositiveButton("OK", (d, w) -> ui.post(this::showOptions)).create();
        dlg.show();
        styleDialog(dlg);
        if (dlg.getWindow() != null) {
            dlg.getWindow().setGravity(Gravity.BOTTOM);
            dlg.getWindow().setDimAmount(0f);
        }
    }

    interface FloatSetter {
        void set(float v);
    }

    void addSlider(LinearLayout box, String name, String unit, float min, float max, float value, float step,
                           FloatSetter setter) {
        TextView t = new TextView(this);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        t.setPadding(0, dp(10), 0, 0);
        android.widget.SeekBar sb = new android.widget.SeekBar(this);
        if (night) {
            t.setTextColor(col(Color.WHITE));
            android.content.res.ColorStateList red = android.content.res.ColorStateList.valueOf(col(Color.WHITE));
            sb.setProgressTintList(red);
            sb.setThumbTintList(red);
            sb.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(Color.rgb(50, 0, 0)));
        }
        int steps = Math.round((max - min) / step);
        sb.setMax(steps);
        sb.setProgress(Math.round((Math.max(min, Math.min(max, value)) - min) / step));
        int dec = step >= 1 ? 0 : 1;
        t.setText(name + " : " + SkyGuide.fmt(value, dec) + unit);
        sb.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(android.widget.SeekBar s, int p, boolean fromUser) {
                float v = min + p * step;
                t.setText(name + " : " + SkyGuide.fmt(v, dec) + unit);
                if (fromUser) {
                    setter.set(v);
                }
            }

            @Override
            public void onStartTrackingTouch(android.widget.SeekBar s) {
            }

            @Override
            public void onStopTrackingTouch(android.widget.SeekBar s) {
            }
        });
        box.addView(t);
        box.addView(sb);
    }

    // --- Fiches ---

    private void showObserveInfo() {
        if (scene.aimedBody >= 0) {
            showObjectInfo(SkyGuide.K_BODY, scene.aimedBody, null, false);
        } else if (scene.aimedDso >= 0) {
            showObjectInfo(SkyGuide.K_DSO, scene.aimedDso, null, false);
        } else if (scene.aimedShower >= 0) {
            showObjectInfo(SkyGuide.K_SHOWER, scene.aimedShower, null, false);
        } else if (scene.aimedStar != null) {
            showObjectInfo(SkyGuide.K_STAR, 0, scene.aimedStar, false);
        } else if (scene.aimedConstellation >= 0) {
            showObjectInfo(SkyGuide.K_CONST, scene.aimedConstellation, null, false);
        }
    }

    private void showObjectInfo(int kind, int index, SkyInfo.Star star, boolean guide) {
        SkyGuide.Sheet sh = SkyGuide.sheet(scene, kind, index, star);
        if (guide) {
            scene.setTarget(sh.title, kind == SkyGuide.K_BODY ? index : -1, kind == SkyGuide.K_BODY ? null : sh.dir);
        }
        List<String> b = new ArrayList<>();
        List<Runnable> a = new ArrayList<>();
        if (!guide) {
            b.add("🎯 Me guider vers " + sh.title);
            a.add(() -> scene.setTarget(sh.title, kind == SkyGuide.K_BODY ? index : -1,
                    kind == SkyGuide.K_BODY ? null : sh.dir));
        }
        if (tourIndex >= 0 && tourIndex + 1 < tour.size()) {
            b.add("▶ Suivant de la visite (" + (tourIndex + 2) + "/" + tour.size() + ")");
            a.add(() -> startTourItem(tourIndex + 1));
        }
        float[] dir = kind == SkyGuide.K_BODY ? scene.ephemeris().dir[index].clone() : sh.dir;
        if (dir != null) {
            float size = kind == SkyGuide.K_BODY ? (float) Math.toDegrees(PreviewView.angular(scene.ephemeris(), index))
                    : kind == SkyGuide.K_DSO ? DeepSky.SIZE[index][0] / 60 : 0;
            b.add("🔭 Voir avec mon matériel");
            a.add(() -> gearUi.showPreview(sh.title, dir, size));
        }
        b.add("📖 Page Wikipédia");
        a.add(() -> startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(sh.wiki))));
        if (sh.travel >= 0) {
            b.add("🚀 Voyager vers " + Destinations.ALL[sh.travel].name);
            a.add(() -> travel(sh.travel));
        }
        if (guide || scene.targetName != null) {
            b.add("✕ Arrêter le guidage");
            a.add(() -> {
                scene.clearTarget();
                tourIndex = -1;
            });
        }
        showSheet(sh.title, String.join("\n\n", sh.lines), b, a);
    }

    private void showSheet(String title, String message, List<String> buttons, List<Runnable> actions) {
        sheetTitle.setText(nt(title));
        sheetText.setText(nt(message));
        sheetButtons.removeAllViews();
        for (int i = 0; i < buttons.size(); i++) {
            Runnable r = actions.get(i);
            Button bt = button(buttons.get(i), v -> {
                hideSheet();
                r.run();
            });
            LinearLayout.LayoutParams p = (LinearLayout.LayoutParams) bt.getLayoutParams();
            p.width = LinearLayout.LayoutParams.MATCH_PARENT;
            bt.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            sheetButtons.addView(bt);
        }
        sheet.setVisibility(View.VISIBLE);
        updateShift();
    }

    // --- Visite guidée ---

    private void showTour() {
        if (scene.getState() != StarScene.OBSERVE) {
            scene.post(scene::startObserve);
        }
        tour = SkyGuide.tour(scene);
        String[] labels = new String[tour.size()];
        for (int i = 0; i < labels.length; i++) {
            labels[i] = tour.get(i).label;
        }
        for (int i = 0; i < labels.length; i++) {
            labels[i] = nt(labels[i]);
        }
        AlertDialog.Builder b = dialog().setTitle(nt("🌟 Visite guidée : à voir maintenant"))
                .setNegativeButton("Fermer", null);
        if (labels.length == 0) {
            b.setMessage(SkyGuide.tourSubtitle(scene, tour));
        } else {
            b.setItems(labels, (d, w) -> startTourItem(w));
        }
        styleDialog(b.show());
    }

    private void startTourItem(int i) {
        if (i < 0 || i >= tour.size()) {
            return;
        }
        tourIndex = i;
        SkyGuide.TourItem t = tour.get(i);
        showObjectInfo(t.kind, t.index, null, true);
        showHint("Suivez le repère jusqu'à " + t.name);
    }

    // --- Recherche vocale ---

    private void startVoiceSearch() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 8);
            return;
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            showHint("Reconnaissance vocale indisponible sur ce téléphone");
            return;
        }
        if (recognizer == null) {
            recognizer = SpeechRecognizer.createSpeechRecognizer(this);
            recognizer.setRecognitionListener(new RecognitionListener() {
                @Override
                public void onResults(Bundle results) {
                    voiceResult(results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION));
                }

                @Override
                public void onError(int error) {
                    showHint("Je n'ai pas compris : touchez 🎤 pour réessayer");
                }

                @Override
                public void onReadyForSpeech(Bundle params) {
                    hint.setText(nt("🎤 Dites le nom d'un astre…"));
                }

                @Override
                public void onBeginningOfSpeech() {
                }

                @Override
                public void onRmsChanged(float rmsdB) {
                }

                @Override
                public void onBufferReceived(byte[] buffer) {
                }

                @Override
                public void onEndOfSpeech() {
                    hint.setText(nt("🎤 Recherche…"));
                }

                @Override
                public void onPartialResults(Bundle partialResults) {
                }

                @Override
                public void onEvent(int eventType, Bundle params) {
                }
            });
        }
        if (scene.getState() != StarScene.OBSERVE) {
            scene.post(scene::startObserve);
        }
        Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "fr-FR");
        i.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5);
        recognizer.startListening(i);
    }

    private void voiceResult(List<String> results) {
        SkyGuide.Hit h = SkyGuide.search(scene, results);
        if (h == null) {
            showHint(results == null || results.isEmpty() ? "Je n'ai pas compris"
                    : "« " + results.get(0) + " » : astre introuvable");
            return;
        }
        tourIndex = -1;
        showObjectInfo(h.kind, h.index, h.star, true);
        showHint("« " + results.get(0) + " » : suivez le repère");
    }

    // --- Voyage ---

    /**
     * Destinations en liste hiérarchisée : chaque planète, puis ses lunes décalées vers la droite,
     * plus petites et resserrées sous elle ; les étoiles et la galaxie dans une seconde partie.
     */
    private void showDestinations() {
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(0, dp(4), 0, dp(8));
        AlertDialog[] dlg = new AlertDialog[1];
        for (int i = 0; i < Destinations.ALL.length; i++) {
            if (i == 0 || i == Destinations.SOLAR_COUNT) {
                TextView h = new TextView(this);
                h.setText(i == 0 ? "Système solaire" : "Étoiles et galaxie");
                h.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
                h.setTextColor(col(Color.rgb(140, 190, 255)));
                h.setAllCaps(true);
                h.setLetterSpacing(0.08f);
                h.setPadding(dp(24), dp(i == 0 ? 6 : 18), dp(24), dp(4));
                list.addView(h);
            }
            Destinations.Dest d = Destinations.ALL[i];
            boolean moon = "lune".equals(d.texture) || Bodies.moonByTexture(d.texture) != null;
            TextView t = new TextView(this);
            t.setText(moon ? "↳  " + d.name : d.name);
            t.setText(nt(t.getText().toString()));
            t.setTextSize(TypedValue.COMPLEX_UNIT_SP, moon ? 15 : 18);
            t.setTextColor(col(moon ? Color.rgb(195, 205, 225) : Color.WHITE));
            // Lunes : en retrait, et collées à leur planète (marges réduites)
            t.setPadding(dp(moon ? 52 : 24), dp(moon ? 5 : 12), dp(24), dp(moon ? 5 : 8));
            android.util.TypedValue tv = new android.util.TypedValue();
            getTheme().resolveAttribute(android.R.attr.selectableItemBackground, tv, true);
            t.setBackgroundResource(tv.resourceId);
            int dest = i;
            t.setOnClickListener(v -> {
                dlg[0].dismiss();
                travel(dest);
            });
            list.addView(t);
        }
        android.widget.ScrollView sv = new android.widget.ScrollView(this);
        sv.addView(list);
        dlg[0] = dialog().setTitle(nt("🚀 Voyage : choisissez une destination"))
                .setView(sv).setNegativeButton("Fermer", null).create();
        dlg[0].show();
        styleDialog(dlg[0]);
    }

    private void travel(int dest) {
        // L'astre apparaîtra dans la direction où pointe le téléphone
        float[] h = new float[9];
        headRotation(h, 0);
        // Lacet qui amène -z sur la direction du téléphone ; la vue tournera de l'opposé
        visitYaw = (float) Math.toDegrees(Math.atan2(h[2], h[8]));
        scene.post(() -> scene.travelTo(dest));
        showHint("Glissez le doigt pour tourner l'astre");
    }

    private void showVisitInfo() {
        Destinations.Dest d = Destinations.ALL[scene.destination];
        List<String> lines = new ArrayList<>();
        lines.add(d.distance.substring(0, 1).toUpperCase() + d.distance.substring(1) + ".");
        java.util.Collections.addAll(lines, d.facts);
        List<String> b = new ArrayList<>();
        List<Runnable> a = new ArrayList<>();
        b.add("🚀 Autre destination");
        a.add(this::showDestinations);
        b.add("🔭 Retour au ciel");
        a.add(() -> scene.post(scene::startObserve));
        showSheet(d.name, String.join("\n\n", lines), b, a);
    }

    @Override
    public void onStateChanged(int state) {
        // Les boutons changent entre le ciel et le voyage
        ui.post(this::layoutForOrientation);
    }

    @Override
    public void onArrival(Destinations.Dest d) {
        ui.post(() -> {
            if (travelling()) {   // retour au ciel demandé juste à l'arrivée : pas de fiche
                showVisitInfo();
            }
        });
    }
}
