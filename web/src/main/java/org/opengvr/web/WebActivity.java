package org.opengvr.web;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.SurfaceTexture;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.preference.PreferenceManager;
import android.view.InputDevice;
import android.view.KeyCharacterMap;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.Surface;
import android.view.View;
import android.view.WindowManager;

import org.json.JSONArray;
import org.json.JSONObject;
import org.mozilla.geckoview.AllowOrDeny;
import org.mozilla.geckoview.GeckoDisplay;
import org.mozilla.geckoview.GeckoResult;
import org.mozilla.geckoview.GeckoRuntime;
import org.mozilla.geckoview.GeckoRuntimeSettings;
import org.mozilla.geckoview.GeckoSession;
import org.mozilla.geckoview.GeckoSessionSettings;
import org.mozilla.geckoview.PanZoomController;
import org.opengvr.core.CinemaScene;
import org.opengvr.core.ControllerEvents;
import org.opengvr.core.ControllerState;
import org.opengvr.core.GearVrController;
import org.opengvr.core.HeadsetPad;
import org.opengvr.core.OverlayText;
import org.opengvr.core.VrPermissions;
import org.opengvr.core.VrSettings;
import org.opengvr.core.VrView;
import org.opengvr.core.ui.SettingsPanel;
import org.opengvr.core.ui.UiPanel;
import org.opengvr.core.ui.VrKeyboard;

import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;

/**
 * WebGVR : navigateur internet dans le casque Gear VR, avec le moteur de Firefox (GeckoView).
 * La page est rendue directement dans la texture de l'écran virtuel de la scène cinéma.
 *
 * Manette : viser + gâchette = toucher (maintenir et bouger = glisser), pavé = défiler,
 * Retour = page précédente (appui long = quitter), Home = recentrer, volume = volume.
 * Casque : tape = toucher là où l'on regarde, glisser haut/bas = défiler, Retour = précédent.
 */
public class WebActivity extends Activity implements CinemaScene.Callbacks, GearVrController.Listener,
        ControllerEvents.Handler, HeadsetPad.Listener, VrKeyboard.Listener, SettingsPanel.Listener,
        ListPanel.Listener {

    /** Taille de la page en pixels (la texture de l'écran virtuel) et densité (pixels par px CSS). */
    private static final int PAGE_W = 1920, PAGE_H = 1080;
    private static final float DENSITY = 1.5f;
    private static final String HOME = "https://www.google.fr";
    private static final String SEARCH = "https://www.google.fr/search?q=";

    private static GeckoRuntime runtime;
    private static final int REQ_CAMERA = 1, REQ_SITE = 2;
    /** Autorisations Android demandées par un site (micro, caméra), en attente de la réponse. */
    private GeckoSession.PermissionDelegate.Callback pendingAndroidPermission;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private VrView vrView;
    private CinemaScene scene;
    private GearVrController controller;
    private final ControllerEvents events = new ControllerEvents(this);
    private final HeadsetPad headsetPad = new HeadsetPad(this);
    private VrSettings settings;
    private SharedPreferences prefs;
    private AudioManager audio;

    private final WebToolbar toolbar = new WebToolbar();
    private final VrKeyboard keyboard = new VrKeyboard(this);
    private SettingsPanel settingsPanel;
    private final ListPanel bookmarksPanel = new ListPanel(this);
    private final ListPanel promptPanel = new ListPanel(this);

    private GeckoSession session;
    private GeckoDisplay display;
    private volatile Surface pageSurface;

    // État de la page
    private String currentUrl = "", currentTitle = "";
    private boolean canGoBack, canGoForward, loading, fullScreen, desktop;

    // Pointeur sur la page (mis à jour par le thread GL)
    private volatile boolean pointerOnPage;
    private volatile float pointerX, pointerY;
    private float lastHoverX = -1, lastHoverY = -1;
    private volatile boolean pressingPage;
    private long pressDownTime;
    private boolean triggerOnPanel;

    // Clavier : saisie de l'adresse ou du texte dans la page
    private boolean editingAddress;
    private final StringBuilder addressText = new StringBuilder();

    // Favoris
    private final List<String[]> bookmarks = new ArrayList<>();
    private boolean deleteMode;

    // Invite en cours (liste déroulante, confirmation)
    private interface PromptHandler {
        void onItem(int index);

        void onClose();
    }

    private PromptHandler promptHandler;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON | WindowManager.LayoutParams.FLAG_FULLSCREEN);
        VrPermissions.check(this);
        prefs = PreferenceManager.getDefaultSharedPreferences(this);
        audio = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        settings = VrSettings.load(this);
        desktop = prefs.getBoolean("web_desktop", true);
        loadBookmarks();

        controller = new GearVrController(this);
        controller.applySettings(settings);
        controller.setListener(this);

        scene = new CinemaScene(settings, controller, this);
        scene.setVideoSize(PAGE_W, PAGE_H);
        // Réalité augmentée possible en fond (Réglages → Fond)
        scene.setPassthrough(new org.opengvr.core.PassthroughLayer(this));
        if (checkSelfPermission(android.Manifest.permission.CAMERA) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{android.Manifest.permission.CAMERA}, REQ_CAMERA);
        }
        settingsPanel = new SettingsPanel(settings, this);
        settingsPanel.setLenses(org.opengvr.core.CameraLenses.available(this));
        settingsPanel.setQuitLabel("Quitter WebGVR");
        keyboard.setVisible(false);
        settingsPanel.setVisible(false);
        bookmarksPanel.setVisible(false);
        promptPanel.setVisible(false);
        scene.addPanel(toolbar);
        scene.addPanel(bookmarksPanel);
        scene.addPanel(settingsPanel);
        scene.addPanel(keyboard);
        scene.addPanel(promptPanel);
        layoutPanels();
        toolbar.setDesktop(desktop);

        vrView = new VrView(this, scene, settings);
        setContentView(vrView);
        vrView.setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN);

        createSession();
        String test = org.opengvr.core.DebugMode.on(this) ? getIntent().getStringExtra("test_text") : null;
        if (test != null) {
            // Essai de la saisie à distance (version de test) : champ de texte, tape dessus, texte
            session.loadUri("data:text/html;charset=utf-8,<body style='background:%23fff'><input id=i style='font-size:80px;width:90%25;margin-top:40px'>");
            testPointer = true;
            ui.postDelayed(() -> {
                pointerOnPage = true;
                pointerX = PAGE_W / 2f;
                pointerY = 120;
                tap();
            }, 5000);
            for (int k = 0; k < test.length(); k++) {
                String c = test.substring(k, k + 1);
                ui.postDelayed(() -> sendText(c), 6500 + k * 250L);
            }
            return;
        }
        if (org.opengvr.core.DebugMode.on(this) && getIntent().hasExtra("test_answer_ms")) {
            // Essai à distance d'une invite : réponse automatique (0 = premier choix) après un délai
            int choice = getIntent().getIntExtra("test_choice", 0);
            ui.postDelayed(() -> {
                android.util.Log.i("WebGVR", "Test : invite visible = " + promptPanel.isVisible());
                onListItem(promptPanel, choice);
                android.util.Log.i("WebGVR", "Test : après réponse, invite visible = " + promptPanel.isVisible());
            }, getIntent().getIntExtra("test_answer_ms", 8000));
        }
        String start = urlFromIntent(getIntent());
        session.loadUri(start != null ? start : prefs.getString("web_last_url", HOME));
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        String url = urlFromIntent(intent);
        if (url != null && session != null) {
            session.loadUri(url);
        }
    }

    private static String urlFromIntent(Intent i) {
        Uri u = i != null ? i.getData() : null;
        return u != null ? u.toString() : null;
    }

    @Override
    protected void onResume() {
        super.onResume();
        vrView.onResume();
        controller.connect();
        if (session != null) {
            session.setActive(true);
        }
    }

    @Override
    protected void onPause() {
        if (session != null) {
            session.setActive(false);
        }
        // La texture de l'écran est recréée au retour : Gecko ne doit plus y dessiner
        if (display != null && pageSurface != null) {
            display.surfaceDestroyed();
            pageSurface = null;
        }
        controller.disconnect();
        vrView.onPause();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        if (session != null) {
            if (display != null) {
                session.releaseDisplay(display);
                display = null;
            }
            session.close();
            session = null;
        }
        scene.release();
        super.onDestroy();
    }

    // --- Moteur web ---

    private static synchronized GeckoRuntime runtime(Context c) {
        if (runtime == null) {
            GeckoRuntimeSettings s = new GeckoRuntimeSettings.Builder()
                    .displayDensityOverride(DENSITY)
                    .screenSizeOverride(PAGE_W, PAGE_H)
                    .locales(new String[]{"fr-FR", "fr", "en-US"})
                    .consoleOutput(false)
                    .build();
            runtime = GeckoRuntime.create(c.getApplicationContext(), s);
        }
        return runtime;
    }

    private void createSession() {
        session = new GeckoSession(new GeckoSessionSettings.Builder()
                .userAgentMode(desktop ? GeckoSessionSettings.USER_AGENT_MODE_DESKTOP : GeckoSessionSettings.USER_AGENT_MODE_MOBILE)
                .viewportMode(desktop ? GeckoSessionSettings.VIEWPORT_MODE_DESKTOP : GeckoSessionSettings.VIEWPORT_MODE_MOBILE)
                .build());
        session.setNavigationDelegate(new GeckoSession.NavigationDelegate() {
            @Override
            public void onLocationChange(GeckoSession s, String url, List<GeckoSession.PermissionDelegate.ContentPermission> perms,
                                         Boolean hasUserGesture) {
                currentUrl = url != null ? url : "";
                if (url != null && url.startsWith("http")) {
                    prefs.edit().putString("web_last_url", url).apply();
                }
                refreshAddress();
            }

            @Override
            public void onCanGoBack(GeckoSession s, boolean b) {
                canGoBack = b;
                refreshNavigation();
            }

            @Override
            public void onCanGoForward(GeckoSession s, boolean b) {
                canGoForward = b;
                refreshNavigation();
            }

            @Override
            public GeckoResult<GeckoSession> onNewSession(GeckoSession s, String uri) {
                // Nouvelle fenêtre ou nouvel onglet : on reste dans le même
                session.loadUri(uri);
                return null;
            }
        });
        session.setProgressDelegate(new GeckoSession.ProgressDelegate() {
            @Override
            public void onPageStart(GeckoSession s, String url) {
                loading = true;
                refreshNavigation();
            }

            @Override
            public void onPageStop(GeckoSession s, boolean success) {
                loading = false;
                refreshNavigation();
            }
        });
        session.setContentDelegate(new GeckoSession.ContentDelegate() {
            @Override
            public void onTitleChange(GeckoSession s, String title) {
                currentTitle = title != null ? title : "";
                refreshAddress();
            }

            @Override
            public void onFullScreen(GeckoSession s, boolean full) {
                // Vidéo en plein écran : la barre est masquée (Retour pour sortir)
                fullScreen = full;
                toolbar.setVisible(!full);
                if (full) {
                    closePanels();
                    message("Plein écran", "Retour pour sortir", 2500);
                }
            }
        });
        session.setPermissionDelegate(new GeckoSession.PermissionDelegate() {
            @Override
            public GeckoResult<Integer> onContentPermissionRequest(GeckoSession s, ContentPermission perm) {
                // Lecture automatique des vidéos : toujours ; le reste : on demande à l'utilisateur
                if (perm.permission == PERMISSION_AUTOPLAY_AUDIBLE || perm.permission == PERMISSION_AUTOPLAY_INAUDIBLE) {
                    return GeckoResult.fromValue(ContentPermission.VALUE_ALLOW);
                }
                String what;
                switch (perm.permission) {
                    case PERMISSION_GEOLOCATION: what = "connaître votre position"; break;
                    case PERMISSION_DESKTOP_NOTIFICATION: what = "afficher des notifications"; break;
                    case PERMISSION_PERSISTENT_STORAGE: what = "stocker des données sur le téléphone"; break;
                    case PERMISSION_STORAGE_ACCESS: what = "accéder à ses cookies (stockage)"; break;
                    case PERMISSION_XR: what = "utiliser la réalité virtuelle"; break;
                    case PERMISSION_MEDIA_KEY_SYSTEM_ACCESS: what = "lire des vidéos protégées (DRM)"; break;
                    case PERMISSION_LOCAL_DEVICE_ACCESS:
                    case PERMISSION_LOCAL_NETWORK_ACCESS: what = "accéder au réseau local"; break;
                    default: what = "une autorisation (" + perm.permission + ")"; break;
                }
                GeckoResult<Integer> r = new GeckoResult<>();
                ui.post(() -> askAllow(host(perm.uri) + " veut " + what, ok ->
                        r.complete(ok ? ContentPermission.VALUE_ALLOW : ContentPermission.VALUE_DENY)));
                return r;
            }

            @Override
            public void onMediaPermissionRequest(GeckoSession s, String uri, MediaSource[] video, MediaSource[] audio,
                                                 MediaCallback callback) {
                String what = video != null && audio != null ? "utiliser la caméra et le micro"
                        : video != null ? "utiliser la caméra" : "utiliser le micro";
                ui.post(() -> askAllow(host(uri) + " veut " + what, ok -> {
                    if (ok) {
                        callback.grant(pick(video, MediaSource.SOURCE_CAMERA), pick(audio, MediaSource.SOURCE_MICROPHONE));
                    } else {
                        callback.reject();
                    }
                }));
            }

            @Override
            public void onAndroidPermissionsRequest(GeckoSession s, String[] permissions, Callback callback) {
                // Le site a été autorisé : Android doit encore accorder micro / caméra à WebGVR
                if (permissions == null || permissions.length == 0) {
                    callback.grant();
                    return;
                }
                // Déjà accordées (cas normal : accordées à l'installation) : surtout ne pas ouvrir la
                // fenêtre d'Android, inaccessible avec la manette dans le casque
                List<String> missing = new ArrayList<>();
                for (String p : permissions) {
                    if (checkSelfPermission(p) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                        missing.add(p);
                    }
                }
                if (missing.isEmpty()) {
                    callback.grant();
                    return;
                }
                pendingAndroidPermission = callback;
                message("Autorisation Android", "Retirez le casque et acceptez sur l'écran du téléphone", 6000);
                requestPermissions(missing.toArray(new String[0]), REQ_SITE);
            }
        });
        session.setPromptDelegate(new Prompts());
        session.getTextInput().setDelegate(new GeckoSession.TextInputDelegate() {
            @Override
            public void restartInput(GeckoSession s, int reason) {
                cachedIc = null;   // nouveau champ de texte
            }

            @Override
            public void showSoftInput(GeckoSession s) {
                // Champ de texte de la page touché : clavier virtuel
                editingAddress = false;
                refreshAddress();
                settingsPanel.setVisible(false);
                bookmarksPanel.setVisible(false);
                keyboard.setVisible(true);
            }

            @Override
            public void hideSoftInput(GeckoSession s) {
                cachedIc = null;
                if (!editingAddress) {
                    keyboard.setVisible(false);
                }
            }
        });
        // Saisie : la vue VR sert de « vue » à Gecko, pour ouvrir une vraie connexion de saisie
        session.getTextInput().setView(vrView);
        session.open(runtime(this));
        display = session.acquireDisplay();
    }

    private void setDesktop(boolean d) {
        desktop = d;
        prefs.edit().putBoolean("web_desktop", d).apply();
        session.getSettings().setUserAgentMode(d ? GeckoSessionSettings.USER_AGENT_MODE_DESKTOP
                : GeckoSessionSettings.USER_AGENT_MODE_MOBILE);
        session.getSettings().setViewportMode(d ? GeckoSessionSettings.VIEWPORT_MODE_DESKTOP
                : GeckoSessionSettings.VIEWPORT_MODE_MOBILE);
        toolbar.setDesktop(d);
        session.reload();
        message(d ? "🖥 Version ordinateur" : "📱 Version mobile", "Page rechargée", 2000);
    }

    /** Boîtes de dialogue des pages : listes déroulantes, alertes, confirmations. */
    private class Prompts implements GeckoSession.PromptDelegate {
        @Override
        public GeckoResult<PromptResponse> onChoicePrompt(GeckoSession s, ChoicePrompt prompt) {
            GeckoResult<PromptResponse> result = new GeckoResult<>();
            List<ChoicePrompt.Choice> flat = new ArrayList<>();
            flatten(prompt.choices, flat);
            List<String> labels = new ArrayList<>();
            int selected = -1;
            for (ChoicePrompt.Choice c : flat) {
                if (c.selected && selected < 0) {
                    selected = labels.size();
                }
                labels.add(c.disabled ? "(" + c.label + ")" : c.label);
            }
            final int sel = selected;
            ui.post(() -> showPrompt(prompt.title != null && !prompt.title.isEmpty() ? prompt.title : "Choisir",
                    labels, sel, new PromptHandler() {
                        @Override
                        public void onItem(int index) {
                            ChoicePrompt.Choice c = flat.get(index);
                            if (!c.disabled) {
                                result.complete(prompt.confirm(c));
                                hidePrompt();
                            }
                        }

                        @Override
                        public void onClose() {
                            result.complete(prompt.dismiss());
                        }
                    }));
            return result;
        }

        private void flatten(ChoicePrompt.Choice[] choices, List<ChoicePrompt.Choice> out) {
            for (ChoicePrompt.Choice c : choices) {
                if (c.items != null) {
                    flatten(c.items, out);   // groupe d'options
                } else if (!c.separator) {
                    out.add(c);
                }
            }
        }

        @Override
        public GeckoResult<PromptResponse> onAlertPrompt(GeckoSession s, AlertPrompt prompt) {
            ui.post(() -> message(prompt.title != null ? prompt.title : "Message de la page",
                    prompt.message != null ? prompt.message : "", 5000));
            return GeckoResult.fromValue(prompt.dismiss());
        }

        @Override
        public GeckoResult<PromptResponse> onButtonPrompt(GeckoSession s, ButtonPrompt prompt) {
            GeckoResult<PromptResponse> result = new GeckoResult<>();
            List<String> labels = new ArrayList<>();
            labels.add("OK");
            labels.add("Annuler");
            String title = prompt.message != null && !prompt.message.isEmpty() ? prompt.message : "Confirmer ?";
            ui.post(() -> showPrompt(title, labels, -1, new PromptHandler() {
                @Override
                public void onItem(int index) {
                    result.complete(prompt.confirm(index == 0 ? ButtonPrompt.Type.POSITIVE : ButtonPrompt.Type.NEGATIVE));
                    hidePrompt();
                }

                @Override
                public void onClose() {
                    result.complete(prompt.dismiss());
                }
            }));
            return result;
        }

        @Override
        public GeckoResult<PromptResponse> onBeforeUnloadPrompt(GeckoSession s, BeforeUnloadPrompt prompt) {
            return GeckoResult.fromValue(prompt.confirm(AllowOrDeny.ALLOW));
        }

        @Override
        public GeckoResult<PromptResponse> onPopupPrompt(GeckoSession s, PopupPrompt prompt) {
            return GeckoResult.fromValue(prompt.confirm(AllowOrDeny.ALLOW));
        }
    }

    private void showPrompt(String title, List<String> labels, int selected, PromptHandler h) {
        if (promptHandler != null) {
            promptHandler.onClose();
        }
        promptHandler = h;
        promptPanel.show(title, labels, selected);
    }

    private void hidePrompt() {
        promptHandler = null;
        promptPanel.setVisible(false);
    }

    // --- Affichage ---

    private void layoutPanels() {
        float h = scene.screenHeight();
        float d = settings.screenDistance;
        toolbar.setPlacement(Math.max(2.0f, settings.screenWidth * 0.8f), d - 0.02f,
                -h / 2 - 0.14f * Math.max(1f, d / 2.5f));
        keyboard.setPlacement(1.6f, 1.5f, -0.6f);
        settingsPanel.setPlacement(1.1f, 1.45f, -0.1f);
        bookmarksPanel.setPlacement(1.2f, 1.4f, 0f);
        promptPanel.setPlacement(1.2f, 1.35f, 0f);
    }

    private void refreshAddress() {
        ui.post(() -> {
            if (editingAddress) {
                toolbar.setAddress(addressText + "▏", true);
            } else {
                String t = !currentTitle.isEmpty() ? currentTitle : currentUrl;
                toolbar.setAddress(t.isEmpty() ? "Adresse ou recherche" : t, false);
            }
        });
    }

    private void refreshNavigation() {
        ui.post(() -> toolbar.setNavigation(canGoBack, canGoForward, loading));
    }

    private void message(String title, String text, long ms) {
        scene.showOverlay(OverlayText.render(title, text), ms);
    }

    @Override
    public void onVideoSurfaceReady(Surface surface, SurfaceTexture texture) {
        // Thread GL : la texture de l'écran virtuel est prête, Gecko y dessinera la page
        texture.setDefaultBufferSize(PAGE_W, PAGE_H);
        ui.post(() -> {
            if (display == null) {
                return;
            }
            if (pageSurface != null) {
                display.surfaceDestroyed();
            }
            pageSurface = surface;
            display.surfaceChanged(new GeckoDisplay.SurfaceInfo.Builder(surface).size(PAGE_W, PAGE_H).build());
        });
    }

    @Override
    public void onPointer(boolean onScreen, float u, float v) {
        headsetPad.poll();
        if (testPointer) {
            return;
        }
        pointerOnPage = onScreen;
        if (onScreen) {
            pointerX = u * PAGE_W;
            pointerY = v * PAGE_H;
        }
        if (pressingPage) {
            ui.post(() -> sendTouch(MotionEvent.ACTION_MOVE));
        } else if (onScreen && (Math.abs(pointerX - lastHoverX) > 2 || Math.abs(pointerY - lastHoverY) > 2)) {
            // Survol à la souris (menus, info-bulles)
            lastHoverX = pointerX;
            lastHoverY = pointerY;
            ui.post(this::sendHover);
        }
    }

    // --- Événements vers la page ---

    private PanZoomController pzc() {
        return session != null ? session.getPanZoomController() : null;
    }

    private void sendTouch(int action) {
        PanZoomController p = pzc();
        if (p == null) {
            return;
        }
        long now = SystemClock.uptimeMillis();
        if (action == MotionEvent.ACTION_DOWN) {
            pressDownTime = now;
        }
        MotionEvent e = MotionEvent.obtain(pressDownTime, now, action, pointerX, pointerY, 0);
        e.setSource(InputDevice.SOURCE_TOUCHSCREEN);
        p.onTouchEvent(e);
        e.recycle();
    }

    private void sendHover() {
        PanZoomController p = pzc();
        if (p == null || pressingPage) {
            return;
        }
        long now = SystemClock.uptimeMillis();
        MotionEvent e = MotionEvent.obtain(now, now, MotionEvent.ACTION_HOVER_MOVE, pointerX, pointerY, 0);
        e.setSource(InputDevice.SOURCE_MOUSE);
        p.onMouseEvent(e);
        e.recycle();
    }

    /** Molette à l'endroit visé (v > 0 = vers le haut de la page). */
    private void sendScroll(float h, float v) {
        PanZoomController p = pzc();
        if (p == null) {
            return;
        }
        long now = SystemClock.uptimeMillis();
        MotionEvent.PointerProperties[] pp = {new MotionEvent.PointerProperties()};
        pp[0].id = 0;
        pp[0].toolType = MotionEvent.TOOL_TYPE_MOUSE;
        MotionEvent.PointerCoords[] pc = {new MotionEvent.PointerCoords()};
        pc[0].x = pointerOnPage ? pointerX : PAGE_W / 2f;
        pc[0].y = pointerOnPage ? pointerY : PAGE_H / 2f;
        pc[0].setAxisValue(MotionEvent.AXIS_VSCROLL, v);
        pc[0].setAxisValue(MotionEvent.AXIS_HSCROLL, h);
        MotionEvent e = MotionEvent.obtain(now, now, MotionEvent.ACTION_SCROLL, 1, pp, pc, 0, 0, 1f, 1f, 0, 0,
                InputDevice.SOURCE_MOUSE, 0);
        p.onMotionEvent(e);
        e.recycle();
    }

    /** Une tape (appui + relâchement) là où l'on vise. */
    private void tap() {
        if (!pointerOnPage) {
            return;
        }
        sendTouch(MotionEvent.ACTION_DOWN);
        ui.postDelayed(() -> sendTouch(MotionEvent.ACTION_UP), 40);
    }

    /** Connexion de saisie avec le champ de texte actif de la page (comme un clavier Android). */
    private android.view.inputmethod.InputConnection inputConnection() {
        // Une seule connexion par champ : en recréer une à chaque touche réinitialise la saisie
        if (cachedIc == null) {
            cachedIc = session.getTextInput().onCreateInputConnection(new android.view.inputmethod.EditorInfo());
        }
        return cachedIc;
    }

    private android.view.inputmethod.InputConnection cachedIc;
    private volatile boolean testPointer;

    private void sendKey(int keyCode) {
        long now = SystemClock.uptimeMillis();
        KeyEvent down = new KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0, 0,
                KeyCharacterMap.VIRTUAL_KEYBOARD, 0, KeyEvent.FLAG_SOFT_KEYBOARD | KeyEvent.FLAG_KEEP_TOUCH_MODE);
        KeyEvent up = KeyEvent.changeAction(down, KeyEvent.ACTION_UP);
        android.view.inputmethod.InputConnection ic = inputConnection();
        if (ic != null) {
            ic.sendKeyEvent(down);
            ic.sendKeyEvent(up);
        } else {
            session.getTextInput().onKeyDown(keyCode, down);
            session.getTextInput().onKeyUp(keyCode, up);
        }
    }

    private void sendText(String text) {
        android.view.inputmethod.InputConnection ic = inputConnection();
        if (ic != null) {
            ic.commitText(text, 1);
            return;
        }
        // Pas de champ actif côté saisie : touches « caractères » (accents compris)
        KeyEvent e = new KeyEvent(SystemClock.uptimeMillis(), text, KeyCharacterMap.VIRTUAL_KEYBOARD, 0);
        session.getTextInput().onKeyMultiple(KeyEvent.KEYCODE_UNKNOWN, 0, e);
    }

    // --- Autorisations demandées par les sites ---

    private interface Answer {
        void onAnswer(boolean allow);
    }

    /** Question « Autoriser / Refuser » dans un panneau visé au pointeur. */
    private void askAllow(String question, Answer answer) {
        List<String> labels = new ArrayList<>();
        labels.add("✔ Autoriser");
        labels.add("✖ Refuser");
        boolean[] done = {false};
        showPrompt(question, labels, -1, new PromptHandler() {
            @Override
            public void onItem(int index) {
                done[0] = true;
                hidePrompt();
                answer.onAnswer(index == 0);
            }

            @Override
            public void onClose() {
                if (!done[0]) {
                    answer.onAnswer(false);
                }
            }
        });
    }

    private static String host(String uri) {
        try {
            String h = Uri.parse(uri).getHost();
            return h != null ? h : uri;
        } catch (Exception e) {
            return uri;
        }
    }

    /** Source préférée (caméra / micro du téléphone), sinon la première. */
    private static String pick(GeckoSession.PermissionDelegate.MediaSource[] sources, int preferred) {
        if (sources == null || sources.length == 0) {
            return null;
        }
        for (GeckoSession.PermissionDelegate.MediaSource m : sources) {
            if (m.source == preferred) {
                return m.id;
            }
        }
        return sources[0].id;
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_SITE && pendingAndroidPermission != null) {
            boolean all = grantResults.length > 0;
            for (int g : grantResults) {
                all &= g == android.content.pm.PackageManager.PERMISSION_GRANTED;
            }
            if (all) {
                pendingAndroidPermission.grant();
            } else {
                pendingAndroidPermission.reject();
            }
            pendingAndroidPermission = null;
        }
    }

    // --- Actions ---

    private void navigate(String input) {
        String t = input.trim();
        if (t.isEmpty()) {
            return;
        }
        String url;
        if (t.matches("^[a-zA-Z][a-zA-Z0-9+.-]*://.*") || t.startsWith("about:")) {
            url = t;
        } else if (!t.contains(" ") && t.contains(".")) {
            url = "https://" + t;
        } else {
            try {
                url = SEARCH + URLEncoder.encode(t, "UTF-8");
            } catch (Exception e) {
                url = SEARCH + t;
            }
        }
        session.loadUri(url);
    }

    private void startAddressEdit() {
        editingAddress = true;
        addressText.setLength(0);
        closePanels();
        keyboard.setVisible(true);
        refreshAddress();
    }

    private void stopAddressEdit() {
        editingAddress = false;
        refreshAddress();
    }

    private void closePanels() {
        settingsPanel.setVisible(false);
        bookmarksPanel.setVisible(false);
        keyboard.setVisible(false);
    }

    private void recenter() {
        vrView.getTracker().recenter();
        controller.recenter();
    }

    private void back(boolean longPress) {
        if (longPress) {
            finish();
            return;
        }
        if (promptPanel.isVisible()) {
            PromptHandler h = promptHandler;
            hidePrompt();
            if (h != null) {
                h.onClose();
            }
        } else if (keyboard.isVisible() || settingsPanel.isVisible() || bookmarksPanel.isVisible()) {
            closePanels();
            stopAddressEdit();
        } else if (fullScreen) {
            session.exitFullScreen();
        } else if (canGoBack) {
            session.goBack();
        } else {
            message("WebGVR", "Appui long sur Retour pour quitter", 2000);
        }
    }

    /** Gâchette ou tape sur un panneau. */
    private void pressPanel(UiPanel p, int b) {
        if (p == toolbar) {
            switch (b) {
                case WebToolbar.ID_BACK: if (canGoBack) session.goBack(); break;
                case WebToolbar.ID_FORWARD: if (canGoForward) session.goForward(); break;
                case WebToolbar.ID_RELOAD: if (loading) session.stop(); else session.reload(); break;
                case WebToolbar.ID_ADDRESS: startAddressEdit(); break;
                case WebToolbar.ID_BOOKMARKS: showBookmarks(); break;
                case WebToolbar.ID_KEYBOARD:
                    stopAddressEdit();
                    settingsPanel.setVisible(false);
                    bookmarksPanel.setVisible(false);
                    keyboard.setVisible(!keyboard.isVisible());
                    break;
                case WebToolbar.ID_MODE: setDesktop(!desktop); break;
                case WebToolbar.ID_SETTINGS:
                    boolean show = !settingsPanel.isVisible();
                    closePanels();
                    stopAddressEdit();
                    settingsPanel.setVisible(show);
                    break;
                case WebToolbar.ID_QUIT: finish(); break;
                default: break;
            }
        } else if (p == keyboard) {
            keyboard.press(b);
        } else if (p == settingsPanel) {
            settingsPanel.press(b);
        } else if (p == bookmarksPanel || p == promptPanel) {
            ((ListPanel) p).press(b);
        }
    }

    // --- Favoris ---

    private void loadBookmarks() {
        bookmarks.clear();
        try {
            JSONArray a = new JSONArray(prefs.getString("web_bookmarks", ""));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                bookmarks.add(new String[]{o.getString("t"), o.getString("u")});
            }
        } catch (Exception e) {
            bookmarks.add(new String[]{"Google", "https://www.google.fr"});
            bookmarks.add(new String[]{"YouTube", "https://www.youtube.com"});
            bookmarks.add(new String[]{"Wikipédia", "https://fr.wikipedia.org"});
        }
    }

    private void saveBookmarks() {
        try {
            JSONArray a = new JSONArray();
            for (String[] b : bookmarks) {
                a.put(new JSONObject().put("t", b[0]).put("u", b[1]));
            }
            prefs.edit().putString("web_bookmarks", a.toString()).apply();
        } catch (Exception ignored) {
        }
    }

    private void showBookmarks() {
        List<String> labels = new ArrayList<>();
        for (String[] b : bookmarks) {
            labels.add((deleteMode ? "🗑 " : "") + b[0]);
        }
        closePanels();
        stopAddressEdit();
        bookmarksPanel.show(deleteMode ? "Supprimer un favori" : "Favoris", labels, -1,
                "★ Ajouter la page", deleteMode ? "Terminé" : "🗑 Supprimer");
    }

    @Override
    public void onListItem(ListPanel panel, int index) {
        if (panel == promptPanel) {
            PromptHandler h = promptHandler;
            if (h != null) {
                h.onItem(index);
            }
            return;
        }
        if (deleteMode) {
            bookmarks.remove(index);
            saveBookmarks();
            showBookmarks();
        } else {
            bookmarksPanel.setVisible(false);
            session.loadUri(bookmarks.get(index)[1]);
        }
    }

    @Override
    public void onListAction(ListPanel panel, int action) {
        if (panel != bookmarksPanel) {
            return;
        }
        if (action == 0) {
            if (currentUrl.startsWith("http")) {
                bookmarks.add(new String[]{currentTitle.isEmpty() ? currentUrl : currentTitle, currentUrl});
                saveBookmarks();
                message("★ Favori ajouté", currentTitle.isEmpty() ? currentUrl : currentTitle, 2000);
            }
            deleteMode = false;
        } else {
            deleteMode = !deleteMode;
        }
        showBookmarks();
    }

    @Override
    public void onListClose(ListPanel panel) {
        if (panel == promptPanel) {
            PromptHandler h = promptHandler;
            hidePrompt();
            if (h != null) {
                h.onClose();
            }
        } else {
            deleteMode = false;
            panel.setVisible(false);
        }
    }

    // --- Clavier virtuel ---

    @Override
    public void onKeyboardText(String text) {
        ui.post(() -> {
            if (editingAddress) {
                addressText.append(text);
                refreshAddress();
            } else {
                sendText(text);
            }
        });
    }

    @Override
    public void onKeyboardVirtualKey(int vk) {
        ui.post(() -> {
            if (editingAddress) {
                if (vk == VrKeyboard.VK_BACK && addressText.length() > 0) {
                    addressText.setLength(addressText.length() - 1);
                } else if (vk == VrKeyboard.VK_RETURN) {
                    String t = addressText.toString();
                    stopAddressEdit();
                    keyboard.setVisible(false);
                    navigate(t);
                    return;
                } else if (vk == VrKeyboard.VK_ESCAPE) {
                    stopAddressEdit();
                    keyboard.setVisible(false);
                    return;
                }
                refreshAddress();
                return;
            }
            int code;
            switch (vk) {
                case VrKeyboard.VK_BACK: code = KeyEvent.KEYCODE_DEL; break;
                case VrKeyboard.VK_TAB: code = KeyEvent.KEYCODE_TAB; break;
                case VrKeyboard.VK_RETURN: code = KeyEvent.KEYCODE_ENTER; break;
                case VrKeyboard.VK_ESCAPE: code = KeyEvent.KEYCODE_ESCAPE; break;
                case VrKeyboard.VK_LEFT: code = KeyEvent.KEYCODE_DPAD_LEFT; break;
                case VrKeyboard.VK_RIGHT: code = KeyEvent.KEYCODE_DPAD_RIGHT; break;
                case VrKeyboard.VK_UP: code = KeyEvent.KEYCODE_DPAD_UP; break;
                case VrKeyboard.VK_DOWN: code = KeyEvent.KEYCODE_DPAD_DOWN; break;
                case VrKeyboard.VK_DELETE: code = KeyEvent.KEYCODE_FORWARD_DEL; break;
                default: return;
            }
            sendKey(code);
        });
    }

    @Override
    public void onKeyboardClose() {
        ui.post(() -> {
            keyboard.setVisible(false);
            stopAddressEdit();
        });
    }

    // --- Réglages (taille, distance, fond...) ---

    @Override
    public void onSettingsChanged(VrSettings s) {
        s.save(this);
        settings = s;
        controller.applySettings(s);
        scene.setSettings(s);
        layoutPanels();
    }

    @Override
    public void onSettingsRecenter() {
        ui.post(this::recenter);
    }

    @Override
    public void onSettingsQuit() {
        ui.post(this::finish);
    }

    @Override
    public void onSettingsClose() {
        settingsPanel.setVisible(false);
    }

    // --- Manette Gear VR ---

    @Override
    public void onControllerState(ControllerState state) {
        events.feed(state);
    }

    @Override
    public void onControllerStatus(GearVrController.Status status, String text) {
        if (status == GearVrController.Status.CONNECTED) {
            ui.post(() -> message("🎮 Manette connectée", "Gâchette = toucher · pavé = défiler", 2500));
        }
    }

    @Override
    public void onButtonDown(int button) {
        ui.post(() -> {
            switch (button) {
                case GearVrController.BTN_TRIGGER:
                case GearVrController.BTN_TOUCHPAD:
                    if (scene.getPointerPanel() != null) {
                        triggerOnPanel = true;
                    } else if (pointerOnPage) {
                        triggerOnPanel = false;
                        sendTouch(MotionEvent.ACTION_DOWN);
                        pressingPage = true;
                    }
                    break;
                case GearVrController.BTN_VOL_UP:
                    audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, 0);
                    break;
                case GearVrController.BTN_VOL_DOWN:
                    audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, 0);
                    break;
                default:
                    break;
            }
        });
    }

    @Override
    public void onButtonUp(int button, boolean longPress) {
        ui.post(() -> {
            switch (button) {
                case GearVrController.BTN_TRIGGER:
                case GearVrController.BTN_TOUCHPAD:
                    if (pressingPage) {
                        pressingPage = false;
                        sendTouch(MotionEvent.ACTION_UP);
                    } else if (triggerOnPanel) {
                        triggerOnPanel = false;
                        UiPanel p = scene.getPointerPanel();
                        if (p != null) {
                            pressPanel(p, scene.getPointerButton());
                        }
                    }
                    break;
                case GearVrController.BTN_BACK:
                    if (!longPress) {
                        back(false);
                    }
                    break;
                case GearVrController.BTN_HOME:
                    recenter();
                    break;
                default:
                    break;
            }
        });
    }

    @Override
    public void onLongPress(int button) {
        if (button == GearVrController.BTN_BACK) {
            ui.post(this::finish);
        }
    }

    @Override
    public void onTouchMove(float dx, float dy) {
        // Pavé de la manette : molette (sens naturel), un glissement sur tout le pavé ~ 10 crans
        ui.post(() -> sendScroll(-dx * 10, dy * 10));
    }

    // --- Casque ---

    @Override
    public void onHeadsetTap() {
        ui.post(() -> {
            UiPanel p = scene.getPointerPanel();
            if (p != null) {
                pressPanel(p, scene.getPointerButton());
            } else {
                tap();
            }
        });
    }

    @Override
    public void onHeadsetLongTouch() {
        ui.post(this::recenter);
    }

    @Override
    public void onHeadsetScroll(float dx, float dy) {
        ui.post(() -> sendScroll(-dx * 10, dy * 10));
    }

    @Override
    public void onHeadsetBack(boolean longPress) {
        ui.post(() -> back(longPress));
    }

    @Override
    public void onHeadsetHome(boolean longPress) {
        ui.post(this::recenter);
    }

    @Override
    public boolean dispatchGenericMotionEvent(MotionEvent ev) {
        return headsetPad.onMotionEvent(ev) || super.dispatchGenericMotionEvent(ev);
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        if (!headsetPad.onMotionEvent(ev) && ev.getActionMasked() == MotionEvent.ACTION_UP) {
            onHeadsetTap();   // hors du casque : toucher l'écran = comme une tape
        }
        return true;
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        if (headsetPad.onKeyEvent(e)) {
            return true;
        }
        int code = e.getKeyCode();
        if (code == KeyEvent.KEYCODE_VOLUME_UP || code == KeyEvent.KEYCODE_VOLUME_DOWN) {
            return super.dispatchKeyEvent(e);
        }
        if (e.getAction() == KeyEvent.ACTION_UP && code == KeyEvent.KEYCODE_BACK) {
            back(e.getEventTime() - e.getDownTime() > 700);
        }
        return true;
    }
}
