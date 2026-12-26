package org.opengvr.launcher;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;

import org.opengvr.core.ControllerEvents;
import org.opengvr.core.ControllerState;
import org.opengvr.core.DiagnosticActivity;
import org.opengvr.core.GearVrController;
import org.opengvr.core.HeadsetPad;
import org.opengvr.core.VrPermissions;
import org.opengvr.core.VrSettings;
import org.opengvr.core.VrTestActivity;
import org.opengvr.core.VrView;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/**
 * OpenGVR : lanceur VR pour Samsung Gear VR. Affiche les jeux des PC appairés dans
 * MoonlightGVR et les applications Cardboard, à choisir avec la manette Gear VR,
 * le pavé du casque ou le regard.
 */
public class LauncherActivity extends Activity implements LauncherScene.Callbacks,
        GearVrController.Listener, ControllerEvents.Handler, HeadsetPad.Listener {
    private static final String TAG = "OpenGVR";

    private static final int COLOR_PC = Color.rgb(36, 90, 170);
    private static final int COLOR_GAME = Color.rgb(40, 48, 72);
    private static final int COLOR_APP = Color.rgb(60, 110, 80);
    private static final int COLOR_TOOL = Color.rgb(80, 70, 110);
    private static final int COLOR_WARN = Color.rgb(140, 80, 40);
    private static final int COLOR_MEDIA = Color.rgb(130, 60, 90);

    private final Handler ui = new Handler(Looper.getMainLooper());
    private VrView vrView;
    private LauncherScene scene;
    private GearVrController controller;
    private final ControllerEvents events = new ControllerEvents(this);
    private final HeadsetPad headsetPad = new HeadsetPad(this);
    private Library library;
    private final MenuPanel panel = new MenuPanel();

    private final ArrayDeque<MenuPanel.Page> stack = new ArrayDeque<>();
    private volatile int hover = MenuPanel.HIT_NONE;
    private volatile boolean pointerOnMenu;
    private volatile float pointerU, pointerV;
    private volatile String controllerStatus = "manette non connectée";
    /** Réalité augmentée : 0 = non, 1 = caméra + menu, 2 = caméra seule. */
    private int arMode;
    private static final String[] AR_LABELS = {"Désactivée", "Caméra + menu", "Caméra seule"};

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON | WindowManager.LayoutParams.FLAG_FULLSCREEN);
        VrPermissions.check(this);
        requestMediaPermission();
        VrSettings settings = VrSettings.load(this);
        library = new Library(this);
        controller = new GearVrController(this);
        controller.applySettings(settings);
        controller.setListener(this);
        scene = new LauncherScene(this, settings, controller, this);
        panel.verticalScroll = scrollVertical();
        arMode = android.preference.PreferenceManager.getDefaultSharedPreferences(this).getInt("ar_mode", 0);
        // Ancien réglage caché, remplacé par « Rotation de la caméra (RA) » dans le réglage optique
        android.preference.PreferenceManager.getDefaultSharedPreferences(this).edit()
                .remove("ar_turns").remove("ar_turns_v2").apply();
        vrView = new VrView(this, scene, settings);
        setContentView(vrView);
        vrView.setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN);
    }

    private void requestMediaPermission() {
        if (android.os.Build.VERSION.SDK_INT < 23) {
            return;
        }
        String[] perms = android.os.Build.VERSION.SDK_INT >= 33
                ? new String[]{"android.permission.READ_MEDIA_IMAGES", "android.permission.READ_MEDIA_VIDEO"}
                : new String[]{android.Manifest.permission.READ_EXTERNAL_STORAGE};
        if (checkSelfPermission(perms[0]) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(perms, 4343);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        VrSettings current = VrSettings.load(this);
        org.opengvr.core.LandscapeLock.acquire(this, current.reverseLandscape);
        scene.setArFormat43(current.arFormat43);
        scene.setCameraTurns(current.cameraTurns);
        arLens = prefs().getInt("ar_lens", org.opengvr.core.CameraLenses.MAIN);
        scene.setCameraLens(arLens);
        vrView.onResume();
        controller.connect();
        applyArMode();
        buildHome();
        ui.removeCallbacks(statusTick);
        ui.postDelayed(statusTick, 30000);
    }

    @Override
    protected void onPause() {
        ui.removeCallbacks(statusTick);
        controller.disconnect();
        // Libère la caméra pour les autres applications
        scene.setPassthrough(false, true);
        vrView.onPause();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        // On quitte OpenGVR : l'orientation d'origine du téléphone est rétablie
        org.opengvr.core.LandscapeLock.release(this);
        scene.release();
        super.onDestroy();
    }

    private void applyArMode() {
        if (arMode > 0 && checkSelfPermission(android.Manifest.permission.CAMERA)
                != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{android.Manifest.permission.CAMERA}, 4444);
            arMode = 0;
        }
        scene.setPassthrough(arMode > 0, arMode != 2);
    }

    /** Retour : en « caméra seule », fait réapparaître le menu ; sinon page précédente. */
    private void backOrShowMenu() {
        if (arMode == 2) {
            arMode = 1;
            android.preference.PreferenceManager.getDefaultSharedPreferences(this).edit().putInt("ar_mode", arMode).apply();
            applyArMode();
            buildHome();
        } else {
            back();
        }
    }

    /** Passe au mode de réalité augmentée suivant. */
    /**
     * Bouton AR Mode : off → caméra + menu → caméra seule, et pour chaque mode chacun des
     * objectifs du téléphone (0,6× grand-angle, 1×, 3× téléobjectif...).
     */
    private void cycleArMode() {
        java.util.List<org.opengvr.core.CameraLenses.Lens> lenses = org.opengvr.core.CameraLenses.available(this);
        int li = lensIndex(lenses);
        if (arMode == 0) {
            arMode = 1;
            li = 0;
        } else if (li + 1 < lenses.size()) {
            li++;
        } else {
            arMode = (arMode + 1) % 3;
            li = 0;
        }
        arLens = lenses.get(li).kind;
        android.preference.PreferenceManager.getDefaultSharedPreferences(this).edit()
                .putInt("ar_mode", arMode).putInt("ar_lens", arLens).apply();
        scene.setCameraLens(arLens);
        applyArMode();
        redraw();   // reste sur la page en cours
    }

    private int arLens = org.opengvr.core.CameraLenses.MAIN;

    private int lensIndex(java.util.List<org.opengvr.core.CameraLenses.Lens> lenses) {
        for (int i = 0; i < lenses.size(); i++) {
            if (lenses.get(i).kind == arLens) {
                return i;
            }
        }
        return 0;
    }

    // --- Pages ---

    /** Toutes les tuiles disponibles, par clé stable (ordre par défaut). */
    private final java.util.LinkedHashMap<String, MenuPanel.Tile> allTiles = new java.util.LinkedHashMap<>();
    private HomeLayout layout;
    private static final int COLOR_FOLDER = Color.rgb(150, 120, 40);
    private static final String KEY_CONFIG = "config";

    /** Reconstruit l'accueil et y revient (au lieu de garder la page ouverte). */
    private void buildHomeAndGoHome() {
        resetStack = true;
        buildHome();
    }

    private volatile boolean resetStack;

    private void buildHome() {
        new Thread(() -> {
            java.util.LinkedHashMap<String, MenuPanel.Tile> tiles = new java.util.LinkedHashMap<>();
            String moonlight = library.moonlightPackage();
            if (moonlight == null) {
                tiles.put("moonlight", new MenuPanel.Tile("MoonlightGVR absent", "github.com/inzuno/moonlightGVR",
                        null, COLOR_WARN, null));
            } else {
                List<Library.Computer> pcs = library.computers();
                for (Library.Computer pc : pcs) {
                    tiles.put("pc:" + pc.uuid, new MenuPanel.Tile(pc.name, "Jeux PC · MoonlightGVR", null, COLOR_PC,
                            () -> openComputer(pc)));
                }
                if (pcs.isEmpty()) {
                    tiles.put("addpc", new MenuPanel.Tile("Ajouter un PC", "Dans MoonlightGVR, hors du casque",
                            null, COLOR_WARN, () -> launch(getPackageManager().getLaunchIntentForPackage(moonlight))));
                }
            }
            tiles.put("media", new MenuPanel.Tile("Vidéos et photos", "360°, 180°, 3D, films", null, COLOR_MEDIA,
                    this::openMediaFolders));
            // PhotoGVR, s'il est installé
            for (String pkg : org.opengvr.core.VrSettings.variants(this, "org.opengvr.photo")) {
                Intent li = getPackageManager().getLaunchIntentForPackage(pkg);
                if (li != null) {
                    tiles.put("photo", new MenuPanel.Tile("PhotoGVR", "Photos, vidéos, panorama",
                            library.appIcon(li.getComponent()), COLOR_MEDIA, () -> launch(li)));
                    break;
                }
            }
            // BlasterGVR (jeu), s'il est installé
            for (String pkg : org.opengvr.core.VrSettings.variants(this, "org.opengvr.blaster")) {
                Intent li = getPackageManager().getLaunchIntentForPackage(pkg);
                if (li != null) {
                    tiles.put("blaster", new MenuPanel.Tile("BlasterGVR", "Jeu : drones aliens, de Mercure à Neptune",
                            library.appIcon(li.getComponent()), COLOR_MEDIA, () -> launch(li)));
                    break;
                }
            }
            // ExoGVR (tir en réalité augmentée), s'il est installé
            for (String pkg : org.opengvr.core.VrSettings.variants(this, "org.opengvr.exo")) {
                Intent li = getPackageManager().getLaunchIntentForPackage(pkg);
                if (li != null) {
                    tiles.put("exo", new MenuPanel.Tile("ExoGVR", "Jeu : combinaison blindée, robots dans votre salon",
                            library.appIcon(li.getComponent()), COLOR_MEDIA, () -> launch(li)));
                    break;
                }
            }
            // AnatoGVR (corps humain) : son écran pour le casque, s'il est installé
            for (String pkg : org.opengvr.core.VrSettings.variants(this, "org.opengvr.anato")) {
                if (getPackageManager().getLaunchIntentForPackage(pkg) != null) {
                    Intent li = new Intent().setClassName(pkg, "org.opengvr.anato.AnatoVrActivity");
                    tiles.put("anato", new MenuPanel.Tile("AnatoGVR", "Le corps humain, le chat et le chien, couche par couche",
                            library.appIcon(getPackageManager().getLaunchIntentForPackage(pkg).getComponent()), COLOR_MEDIA, () -> launch(li)));
                    break;
                }
            }
            // StarGVR (astronomie), s'il est installé
            for (String pkg : org.opengvr.core.VrSettings.variants(this, "org.opengvr.star")) {
                Intent li = getPackageManager().getLaunchIntentForPackage(pkg);
                if (li != null) {
                    tiles.put("star", new MenuPanel.Tile("StarGVR", "Le ciel en temps réel, et le voyage vers les astres",
                            library.appIcon(li.getComponent()), COLOR_MEDIA, () -> launch(li)));
                    break;
                }
            }
            // BinoGVR (paysage annoté), s'il est installé
            for (String pkg : org.opengvr.core.VrSettings.variants(this, "org.opengvr.bino")) {
                Intent li = getPackageManager().getLaunchIntentForPackage(pkg);
                if (li != null) {
                    tiles.put("bino", new MenuPanel.Tile("BinoGVR", "Le nom des sommets, villages et lacs, avec jumelles",
                            library.appIcon(li.getComponent()), COLOR_MEDIA, () -> launch(li)));
                    break;
                }
            }
            // WebGVR (navigateur), s'il est installé
            for (String pkg : org.opengvr.core.VrSettings.variants(this, "org.opengvr.web")) {
                Intent li = getPackageManager().getLaunchIntentForPackage(pkg);
                if (li != null) {
                    tiles.put("web", new MenuPanel.Tile("WebGVR", "Navigateur internet",
                            library.appIcon(li.getComponent()), COLOR_MEDIA, () -> launch(li)));
                    break;
                }
            }
            // Applications ajoutées par l'utilisateur
            for (String flat : pinnedApps()) {
                ComponentName cn = ComponentName.unflattenFromString(flat);
                if (cn == null) {
                    continue;
                }
                String label;
                try {
                    label = String.valueOf(getPackageManager().getActivityInfo(cn, 0).loadLabel(getPackageManager()));
                } catch (Exception e) {
                    continue;   // désinstallée
                }
                tiles.put("app:" + flat, new MenuPanel.Tile(label, "Application", library.appIcon(cn), COLOR_APP, () -> {
                    Intent i = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
                    i.setComponent(cn);
                    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    launch(i);
                }));
            }
            for (Library.VrApp app : library.cardboardApps()) {
                tiles.put("cardboard:" + app.component.flattenToString(), new MenuPanel.Tile(app.label,
                        "Application Cardboard", app.icon, COLOR_APP, () -> {
                    Intent i = new Intent(Intent.ACTION_MAIN).addCategory("com.google.intent.category.CARDBOARD");
                    i.setComponent(app.component);
                    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    launch(i);
                }));
            }
            tiles.put(KEY_CONFIG, new MenuPanel.Tile("Configuration", "Applis, réglage optique, mode test, diagnostic",
                    null, COLOR_TOOL, this::openConfiguration));
            ui.post(() -> {
                allTiles.clear();
                allTiles.putAll(tiles);
                layout = HomeLayout.load(prefs());
                layout.sync(new ArrayList<>(allTiles.keySet()));
                // La tuile Configuration ne peut pas être masquée
                if (layout.hidden.remove(KEY_CONFIG)) {
                    layout.order.add(KEY_CONFIG);
                }
                layout.save(prefs());
                // Garde l'historique (dossier ouvert, galerie...) : seule l'accueil est mise à jour
                if (stack.isEmpty() || resetStack) {
                    resetStack = false;
                    stack.clear();
                    stack.push(homePage());
                    // Vérification à distance (mode debug) : --es page configuration | journaux, --ez envoyer true
                    String test = org.opengvr.core.DebugMode.on(this) ? getIntent().getStringExtra("page") : null;
                    if ("configuration".equals(test)) {
                        openConfiguration();
                    } else if ("journaux".equals(test)) {
                        openReport(null);
                        if (getIntent().getBooleanExtra("envoyer", false)) {
                            stack.peek().tiles.get(0).action.run();
                        }
                    }
                } else {
                    stack.removeLast();
                    stack.addLast(homePage());
                }
                redraw();
            });
        }, "Bibliotheque").start();
    }

    /** Page d'accueil selon l'organisation (ordre, dossiers). */
    private MenuPanel.Page homePage() {
        MenuPanel.Page home = new MenuPanel.Page("OpenGVR");
        home.emptyMessage = "Rien à afficher.";
        for (String key : layout.order) {
            MenuPanel.Tile t = tileFor(key);
            if (t != null) {
                home.tiles.add(t);
            }
        }
        return home;
    }

    private MenuPanel.Tile tileFor(String key) {
        if (key.startsWith(HomeLayout.FOLDER_PREFIX)) {
            HomeLayout.Folder f = layout.folders.get(key);
            if (f == null) {
                return null;
            }
            return new MenuPanel.Tile("📁 " + f.name, f.children.size() + " élément(s)", null, COLOR_FOLDER,
                    () -> openFolder(key));
        }
        return allTiles.get(key);
    }

    private String titleOf(String key) {
        MenuPanel.Tile t = tileFor(key);
        return t != null ? t.title : key;
    }

    private void openFolder(String folderKey) {
        HomeLayout.Folder f = layout.folders.get(folderKey);
        MenuPanel.Page page = new MenuPanel.Page(f.name);
        page.emptyMessage = "Dossier vide : Configuration > Ajout et réorganisation pour y ranger des tuiles.";
        for (String k : f.children) {
            MenuPanel.Tile t = allTiles.get(k);
            if (t != null) {
                page.tiles.add(t);
            }
        }
        stack.push(page);
        redraw();
    }

    /** Enregistre l'organisation et met à jour l'accueil (en bas de la pile). */
    private void layoutChanged() {
        layout.save(prefs());
        if (!stack.isEmpty()) {
            MenuPanel.Page bottom = stack.peekLast();
            stack.removeLast();
            stack.addLast(homePage());
            if (stack.size() == 1) {
                bottom = null;
            }
        }
    }

    // --- Ajout et réorganisation ---

    private void openOrganizer() {
        MenuPanel.Page page = new MenuPanel.Page("Ajout et réorganisation");
        page.tiles.add(new MenuPanel.Tile("➕ Ajouter une appli", "Choisir parmi les applis installées", null,
                COLOR_TOOL, this::openAppPicker));
        page.tiles.add(new MenuPanel.Tile("📁 Nouveau dossier", "Créer un dossier sur l'accueil", null, COLOR_FOLDER,
                () -> {
                    layout.newFolder();
                    layoutChanged();
                    reopen(this::openOrganizer);
                }));
        page.tiles.add(new MenuPanel.Tile("👁 Tuiles masquées", layout.hidden.size() + " tuile(s)", null, COLOR_TOOL,
                this::openHidden));
        for (String key : new ArrayList<>(layout.order)) {
            MenuPanel.Tile t = tileFor(key);
            if (t == null) {
                continue;
            }
            page.tiles.add(new MenuPanel.Tile(t.title, "Choisir pour déplacer, ranger, masquer", t.icon, t.color,
                    () -> openTileActions(key)));
        }
        stack.push(page);
        redraw();
    }

    /** Remplace la page courante par une version à jour. */
    private void reopen(Runnable opener) {
        if (stack.size() > 1) {
            stack.pop();
        }
        opener.run();
    }

    private void openTileActions(String key) {
        List<String> list = layout.listOf(key);
        String in = layout.folderOf(key);
        MenuPanel.Page page = new MenuPanel.Page(titleOf(key) + "  (" + (list.indexOf(key) + 1) + "/" + list.size() + ")");
        Runnable refresh = () -> {
            layoutChanged();
            reopen(() -> openTileActions(key));
        };
        page.tiles.add(new MenuPanel.Tile("◀ Avancer", "Une place plus tôt", null, COLOR_TOOL, () -> {
            layout.move(key, -1);
            refresh.run();
        }));
        page.tiles.add(new MenuPanel.Tile("Reculer ▶", "Une place plus loin", null, COLOR_TOOL, () -> {
            layout.move(key, +1);
            refresh.run();
        }));
        boolean isFolder = key.startsWith(HomeLayout.FOLDER_PREFIX);
        if (isFolder) {
            page.tiles.add(new MenuPanel.Tile("Organiser le contenu", "Déplacer ou sortir les tuiles du dossier",
                    null, COLOR_FOLDER, () -> openFolderOrganizer(key)));
            page.tiles.add(new MenuPanel.Tile("Changer le nom", "Nom suivant : Jeux, Vidéos, Applis…", null, COLOR_FOLDER,
                    () -> {
                        layout.cycleFolderName(key);
                        refresh.run();
                    }));
            page.tiles.add(new MenuPanel.Tile("Supprimer le dossier", "Son contenu revient sur l'accueil", null,
                    COLOR_WARN, () -> {
                        layout.deleteFolder(key);
                        layoutChanged();
                        back();
                        reopen(this::openOrganizer);
                    }));
        } else if (in != null) {
            page.tiles.add(new MenuPanel.Tile("Sortir du dossier", "Remettre sur l'accueil", null, COLOR_FOLDER, () -> {
                layout.takeOutOfFolder(key);
                refresh.run();
            }));
        } else {
            page.tiles.add(new MenuPanel.Tile("Ranger dans un dossier", "Choisir ou créer un dossier", null, COLOR_FOLDER,
                    () -> openFolderPicker(key)));
        }
        if (!isFolder && !KEY_CONFIG.equals(key)) {
            page.tiles.add(new MenuPanel.Tile("Masquer", "Retirer de l'accueil (récupérable)", null, COLOR_WARN, () -> {
                layout.hide(key);
                if (key.startsWith("app:")) {
                    // Appli ajoutée à la main : on la retire aussi de la liste des applis ajoutées
                    ComponentName cn = ComponentName.unflattenFromString(key.substring(4));
                    if (cn != null) {
                        setPinned(cn, false);
                    }
                    layout.hidden.remove(key);
                }
                layoutChanged();
                back();
            }));
        }
        stack.push(page);
        redraw();
    }

    private void openFolderPicker(String key) {
        MenuPanel.Page page = new MenuPanel.Page("Ranger « " + titleOf(key) + " » dans…");
        page.tiles.add(new MenuPanel.Tile("📁 Nouveau dossier", "Créer et y ranger", null, COLOR_FOLDER, () -> {
            String f = layout.newFolder();
            layout.putInFolder(key, f);
            layoutChanged();
            back();
            reopen(() -> openTileActions(key));
        }));
        for (java.util.Map.Entry<String, HomeLayout.Folder> e : layout.folders.entrySet()) {
            page.tiles.add(new MenuPanel.Tile("📁 " + e.getValue().name, e.getValue().children.size() + " élément(s)",
                    null, COLOR_FOLDER, () -> {
                        layout.putInFolder(key, e.getKey());
                        layoutChanged();
                        back();
                        reopen(() -> openTileActions(key));
                    }));
        }
        stack.push(page);
        redraw();
    }

    private void openFolderOrganizer(String folderKey) {
        HomeLayout.Folder f = layout.folders.get(folderKey);
        MenuPanel.Page page = new MenuPanel.Page("Organiser « " + f.name + " »");
        page.emptyMessage = "Dossier vide.";
        for (String k : new ArrayList<>(f.children)) {
            MenuPanel.Tile t = allTiles.get(k);
            if (t != null) {
                page.tiles.add(new MenuPanel.Tile(t.title, "Choisir pour déplacer ou sortir", t.icon, t.color,
                        () -> openTileActions(k)));
            }
        }
        stack.push(page);
        redraw();
    }

    private void openHidden() {
        MenuPanel.Page page = new MenuPanel.Page("Tuiles masquées");
        page.emptyMessage = "Aucune tuile masquée.";
        for (String k : new ArrayList<>(layout.hidden)) {
            MenuPanel.Tile t = allTiles.get(k);
            if (t == null) {
                continue;
            }
            page.tiles.add(new MenuPanel.Tile(t.title, "Choisir pour remettre sur l'accueil", t.icon, t.color, () -> {
                layout.unhide(k);
                layoutChanged();
                reopen(this::openHidden);
            }));
        }
        stack.push(page);
        redraw();
    }

    private void openComputer(Library.Computer pc) {
        MenuPanel.Page page = new MenuPanel.Page(pc.name);
        page.emptyMessage = "Chargement…";
        stack.push(page);
        redraw();
        new Thread(() -> {
            List<Library.Game> games = library.games(pc.uuid);
            ui.post(() -> {
                for (Library.Game g : games) {
                    page.tiles.add(new MenuPanel.Tile(g.name, g.hdr ? "HDR" : null, g.boxArt, COLOR_GAME,
                            () -> launch(library.streamIntent(g))));
                }
                page.emptyMessage = "Aucun jeu : ouvrez ce PC une fois dans MoonlightGVR (hors du casque).";
                redraw();
            });
        }, "Jeux").start();
    }

    private android.content.SharedPreferences prefs() {
        return android.preference.PreferenceManager.getDefaultSharedPreferences(this);
    }

    /** Page « Configuration » : applis ajoutées, réglage optique, mode test, diagnostic. */
    private void openConfiguration() {
        MenuPanel.Page page = new MenuPanel.Page("Configuration");
        boolean transparent = prefs().getBoolean("menu_transparent", false);
        page.tiles.add(new MenuPanel.Tile("Fond du menu", transparent ? "Transparent (voir la réalité augmentée)" : "Opaque",
                null, COLOR_TOOL, () -> {
                    prefs().edit().putBoolean("menu_transparent", !prefs().getBoolean("menu_transparent", false)).apply();
                    stack.pop();
                    openConfiguration();   // met à jour le libellé
                }));
        boolean vertical = scrollVertical();
        page.tiles.add(new MenuPanel.Tile("Défilement des pages", vertical
                ? "Vertical : glisser vers le haut / le bas" : "Horizontal : glisser vers la gauche / la droite",
                null, COLOR_TOOL, () -> {
                    prefs().edit().putBoolean("scroll_vertical", !scrollVertical()).apply();
                    panel.verticalScroll = !vertical;
                    stack.pop();
                    openConfiguration();
                }));
        boolean outside = prefs().getBoolean("ctrl_outside", false);
        page.tiles.add(new MenuPanel.Tile("Manette hors d'OpenGVR", outside
                ? "Gardée pour piloter les applis 2D dans le casque" : "Déconnectée en quittant OpenGVR",
                null, COLOR_TOOL, () -> {
                    prefs().edit().putBoolean("ctrl_outside", !prefs().getBoolean("ctrl_outside", false)).apply();
                    stack.pop();
                    openConfiguration();
                }));
        page.tiles.add(new MenuPanel.Tile("Ajout et réorganisation", "Ajouter, déplacer, ranger, masquer des tuiles",
                null, COLOR_TOOL, this::openOrganizer));
        page.tiles.add(new MenuPanel.Tile("Réglage optique", "Mire, écran, manette (dérive, calibration)", null, COLOR_TOOL,
                () -> launch(new Intent(this, VrTestActivity.class))));
        boolean tv = org.opengvr.core.tv.TvLink.isEnabled(this);
        page.tiles.add(new MenuPanel.Tile("Diffuser sur la télé", !tv ? "Désactivé (ouvrir « OpenGVR TV » sur la télé)"
                : org.opengvr.core.tv.TvLink.mayStutter() ? "Activé · téléphone ancien : saccades possibles" : "Activé pour toutes les applis", null,
                tv ? COLOR_APP : COLOR_TOOL, () -> {
            org.opengvr.core.tv.TvLink.setEnabled(this, !tv);
            vrView.refreshTv();
            stack.pop();
            openConfiguration();
        }));
        page.tiles.add(new MenuPanel.Tile("Manette", "Correction de dérive, calibration", null, COLOR_TOOL,
                this::openControllerSettings));
        page.tiles.add(new MenuPanel.Tile("Mode test", "Boutons, pavé, dérive de la manette", null, COLOR_TOOL,
                () -> launch(new Intent(this, DebugActivity.class))));
        boolean debug = org.opengvr.core.DebugMode.setting(this);
        page.tiles.add(new MenuPanel.Tile("Mode debug", debug ? "Activé, toutes applis" : "Désactivé", null,
                debug ? COLOR_APP : COLOR_TOOL, () -> {
            org.opengvr.core.DebugMode.set(this, !debug);
            stack.pop();
            openConfiguration();
        }));
        if (org.opengvr.core.DebugReport.available(this)) {
            page.tiles.add(new MenuPanel.Tile("Envoyer les journaux", "Au développeur", null, COLOR_TOOL,
                    () -> openReport(null)));
        }
        page.tiles.add(new MenuPanel.Tile("Diagnostic", "Manette, pavé et boutons du casque, en direct", null, COLOR_TOOL,
                () -> launch(new Intent(this, org.opengvr.core.DiagnosticVrActivity.class))));
        page.tiles.add(new MenuPanel.Tile("Diagnostic hors casque", "Version écran du téléphone", null, COLOR_TOOL,
                () -> launch(new Intent(this, DiagnosticActivity.class))));
        stack.push(page);
        redraw();
    }

    /** Envoi des journaux : ce qui part, puis le résultat ({titre, détail} ; null : pas encore demandé). */
    private void openReport(String[] result) {
        MenuPanel.Page page = new MenuPanel.Page("Journaux");
        if (result == null) {
            int n = org.opengvr.core.DebugReport.companions(this).size();
            page.tiles.add(new MenuPanel.Tile("Envoyer", n == 0 ? "au développeur" : "OpenGVR et " + n + (n > 1 ? " applis" : " appli"),
                    null, COLOR_APP, () -> {
                stack.pop();
                openReport(new String[]{"Envoi en cours…", "Quelques secondes"});
                MenuPanel.Page waiting = stack.peek();
                org.opengvr.core.DebugReport.send(this, "", (ok, message) -> {
                    if (stack.peek() == waiting) {
                        stack.pop();
                        openReport(ok ? new String[]{"Envoyés, merci", message.substring(message.indexOf("Code"))}
                                : new String[]{"Échec de l'envoi", message.startsWith("Envoi impossible") ? "Pas de réseau ?" : message});
                    }
                });
            }));
            page.tiles.add(new MenuPanel.Tile("Modèle, versions", "envoyés", null, COLOR_TOOL, () -> { }));
            page.tiles.add(new MenuPanel.Tile("Journal, plantages", "envoyés, codes masqués", null, COLOR_TOOL, () -> { }));
            page.tiles.add(new MenuPanel.Tile("Position, photos", "jamais envoyées", null, COLOR_TOOL, () -> { }));
        } else {
            page.tiles.add(new MenuPanel.Tile(result[0], result[1], null, COLOR_APP, () -> { }));
        }
        page.tiles.add(new MenuPanel.Tile(result == null ? "Annuler" : "Retour", "Configuration", null, COLOR_TOOL, () -> {
            stack.pop();
            redraw();
        }));
        stack.push(page);
        redraw();
    }

    /** Page « Manette » : corrections de dérive, chacune désactivable. */
    private void openControllerSettings() {
        VrSettings s = VrSettings.loadLocal(this);
        MenuPanel.Page page = new MenuPanel.Page("Manette");
        page.tiles.add(new MenuPanel.Tile("Correction au repos", s.controllerAutoBias
                ? "Activée (touchez pour désactiver)" : "Désactivée (touchez pour activer)", null,
                s.controllerAutoBias ? COLOR_APP : COLOR_WARN, () -> changeController(x -> x.controllerAutoBias = !x.controllerAutoBias)));
        page.tiles.add(new MenuPanel.Tile("Calibration retournée", s.controllerCalibrationSeconds <= 0 ? "Désactivée"
                : "Après " + s.controllerCalibrationSeconds + " s face vers le bas", null,
                s.controllerCalibrationSeconds > 0 ? COLOR_APP : COLOR_WARN, () -> changeController(x -> {
                    int[] steps = {0, 3, 5, 8, 12};
                    int i = 0;
                    for (int k = 0; k < steps.length; k++) {
                        if (steps[k] == x.controllerCalibrationSeconds) i = k;
                    }
                    x.controllerCalibrationSeconds = steps[(i + 1) % steps.length];
                })));
        String drift = s.controllerDrift == 0 ? "Désactivée" : String.format(java.util.Locale.FRANCE,
                "%+.1f °/s (+ = vers la gauche)", s.controllerDrift);
        page.tiles.add(new MenuPanel.Tile("Dérive manuelle", drift + " · touchez pour remettre à 0", null,
                s.controllerDrift == 0 ? COLOR_WARN : COLOR_APP, () -> changeController(x -> x.controllerDrift = 0)));
        page.tiles.add(new MenuPanel.Tile("Dérive − 0,2 °/s", "Le pointeur part à gauche ?", null, COLOR_TOOL,
                () -> changeController(x -> x.controllerDrift = Math.round((x.controllerDrift - 0.2f) * 10) / 10f)));
        page.tiles.add(new MenuPanel.Tile("Dérive + 0,2 °/s", "Le pointeur part à droite ?", null, COLOR_TOOL,
                () -> changeController(x -> x.controllerDrift = Math.round((x.controllerDrift + 0.2f) * 10) / 10f)));
        page.tiles.add(new MenuPanel.Tile("Tout désactiver", "Aucune correction de dérive", null, COLOR_WARN,
                () -> changeController(x -> {
                    x.controllerAutoBias = false;
                    x.controllerCalibrationSeconds = 0;
                    x.controllerDrift = 0;
                })));
        stack.push(page);
        redraw();
    }

    private interface SettingsChange {
        void apply(VrSettings s);
    }

    /** Modifie un réglage de la manette, l'enregistre (vaut pour toutes les applis) et l'applique. */
    private void changeController(SettingsChange c) {
        VrSettings s = VrSettings.loadLocal(this);
        c.apply(s);
        s.save(this);
        controller.applySettings(s);
        stack.pop();
        openControllerSettings();
    }

    // --- Applications ajoutées ---

    private java.util.List<String> pinnedApps() {
        String raw = android.preference.PreferenceManager.getDefaultSharedPreferences(this).getString("pinned_apps", "");
        java.util.List<String> l = new java.util.ArrayList<>();
        for (String s : raw.split("\n")) {
            if (!s.isEmpty()) {
                l.add(s);
            }
        }
        return l;
    }

    private void setPinned(ComponentName cn, boolean pinned) {
        java.util.List<String> l = pinnedApps();
        l.remove(cn.flattenToString());
        if (pinned) {
            l.add(cn.flattenToString());
        }
        android.preference.PreferenceManager.getDefaultSharedPreferences(this).edit()
                .putString("pinned_apps", android.text.TextUtils.join("\n", l)).apply();
    }

    /** Liste de toutes les applis : choisir = ajouter à l'accueil (ou retirer si déjà ajoutée). */
    private void openAppPicker() {
        MenuPanel.Page page = new MenuPanel.Page("Ajouter une appli");
        page.emptyMessage = "Chargement…";
        stack.push(page);
        redraw();
        new Thread(() -> {
            List<Library.VrApp> apps = library.installedApps();
            java.util.List<String> pinned = pinnedApps();
            ui.post(() -> {
                for (Library.VrApp a : apps) {
                    boolean on = pinned.contains(a.component.flattenToString());
                    page.tiles.add(new MenuPanel.Tile(a.label, on ? "✓ Ajoutée · choisir pour retirer" : "Choisir pour ajouter",
                            null, on ? COLOR_APP : COLOR_GAME, () -> {
                        setPinned(a.component, !on);
                        buildHomeAndGoHome();   // retour à l'accueil mis à jour
                    }));
                }
                page.emptyMessage = "Aucune application trouvée";
                redraw();
                // Icônes en tâche de fond
                new Thread(() -> {
                    for (int i = 0; i < apps.size() && stack.contains(page); i++) {
                        Bitmap b = library.appIcon(apps.get(i).component);
                        if (b != null && i < page.tiles.size()) {
                            page.tiles.get(i).icon = b;
                            if (i % 8 == 7 && stack.peek() == page) {
                                ui.post(this::redraw);
                            }
                        }
                    }
                    ui.post(this::redraw);
                }, "Icones").start();
            });
        }, "Applis").start();
    }

    // --- Vidéos et photos ---

    private void openMediaFolders() {
        MenuPanel.Page page = new MenuPanel.Page("Vidéos et photos");
        page.emptyMessage = "Chargement…";
        stack.push(page);
        redraw();
        new Thread(() -> {
            List<Library.Media> all = library.media();
            // Regroupement par dossier, dans l'ordre du fichier le plus récent
            java.util.LinkedHashMap<String, List<Library.Media>> folders = new java.util.LinkedHashMap<>();
            for (Library.Media m : all) {
                List<Library.Media> l = folders.get(m.folder);
                if (l == null) {
                    l = new java.util.ArrayList<>();
                    folders.put(m.folder, l);
                }
                l.add(m);
            }
            ui.post(() -> {
                page.tiles.add(new MenuPanel.Tile("Tout", all.size() + " fichiers", null, COLOR_MEDIA,
                        () -> openMediaList("Toutes les vidéos et photos", all)));
                for (java.util.Map.Entry<String, List<Library.Media>> e : folders.entrySet()) {
                    List<Library.Media> l = e.getValue();
                    page.tiles.add(new MenuPanel.Tile(e.getKey(), l.size() + " fichiers", null, COLOR_MEDIA,
                            () -> openMediaList(e.getKey(), l)));
                }
                page.emptyMessage = "Aucune photo ni vidéo (autorisation d'accès aux fichiers refusée ?)";
                redraw();
                loadThumbnails(page, folders.values(), true);
            });
        }, "Medias").start();
    }

    private void openMediaList(String title, List<Library.Media> items) {
        MenuPanel.Page page = new MenuPanel.Page(title);
        page.emptyMessage = "Dossier vide";
        for (Library.Media m : items) {
            String sub = m.video ? "Vidéo " + duration(m.durationMs) : "Photo";
            // Le dossier compte aussi (« Gear 360 », « VR180 »...)
            String fmt = org.opengvr.core.StereoLayout.guess(m.folder + " " + m.name, m.width, m.height).label;
            page.tiles.add(new MenuPanel.Tile(m.name, sub + " · " + fmt, null, COLOR_GAME, () -> {
                Intent i = new Intent(this, PlayerActivity.class);
                i.putExtra(PlayerActivity.EXTRA_URI, m.uri.toString());
                i.putExtra(PlayerActivity.EXTRA_NAME, m.folder + " " + m.name);
                i.putExtra(PlayerActivity.EXTRA_VIDEO, m.video);
                launch(i);
            }));
        }
        stack.push(page);
        redraw();
        List<List<Library.Media>> single = new java.util.ArrayList<>();
        for (Library.Media m : items) {
            single.add(java.util.Collections.singletonList(m));
        }
        loadThumbnails(page, single, false);
        // Format exact lu dans les métadonnées (vidéos et photos 360° marquées), en tâche de fond
        new Thread(() -> {
            boolean changed = false;
            for (int i = 0; i < items.size() && i < page.tiles.size() && stack.contains(page); i++) {
                Library.Media m = items.get(i);
                org.opengvr.core.SphericalMeta.Result meta = org.opengvr.core.SphericalMeta.read(this, m.uri, m.video);
                if (meta.spherical) {
                    String fmt = org.opengvr.core.StereoLayout.guess(m.folder + " " + m.name, m.width, m.height, meta).label;
                    String sub = (m.video ? "Vidéo " + duration(m.durationMs) : "Photo") + " · " + fmt;
                    if (!sub.equals(page.tiles.get(i).subtitle)) {
                        page.tiles.get(i).subtitle = sub;
                        changed = true;
                    }
                }
                if (changed && (i % 8 == 7 || i == items.size() - 1)) {
                    changed = false;
                    ui.post(this::redraw);
                }
            }
            if (changed) {
                ui.post(this::redraw);
            }
        }, "FormatMedias").start();
    }

    /**
     * Charge les miniatures en tâche de fond : pour chaque tuile, celle du premier élément
     * de son groupe. Les tuiles de la page affichée sont servies en premier.
     */
    private void loadThumbnails(MenuPanel.Page page, java.util.Collection<List<Library.Media>> groups, boolean skipFirst) {
        List<List<Library.Media>> g = new java.util.ArrayList<>(groups);
        int offset = skipFirst ? 1 : 0;
        new Thread(() -> {
            int loaded = 0;
            boolean[] done = new boolean[g.size()];
            while (loaded < g.size() && stack.contains(page)) {
                // Priorité aux tuiles visibles
                int idx = -1;
                int first = Math.max(0, page.scroll - offset);
                for (int i = first; i < g.size() && i < first + 8; i++) {
                    if (!done[i]) { idx = i; break; }
                }
                if (idx < 0) {
                    for (int i = 0; i < g.size(); i++) {
                        if (!done[i]) { idx = i; break; }
                    }
                }
                done[idx] = true;
                loaded++;
                Bitmap b = library.thumbnail(g.get(idx).get(0));
                int tile = idx + offset;
                if (b != null && tile < page.tiles.size()) {
                    page.tiles.get(tile).icon = b;
                    if (stack.peek() == page) {
                        ui.post(this::redraw);
                    }
                }
            }
        }, "Miniatures").start();
    }

    private static String duration(long ms) {
        long s = ms / 1000;
        return s >= 3600 ? String.format(java.util.Locale.FRANCE, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60)
                : String.format(java.util.Locale.FRANCE, "%d:%02d", s / 60, s % 60);
    }

    private void launch(Intent i) {
        if (i == null) {
            return;
        }
        try {
            startActivity(i);
        } catch (ActivityNotFoundException | SecurityException e) {
            Log.w(TAG, "Lancement impossible", e);
        }
    }

    /** Sens de défilement des pages (Configuration) : vertical, sinon horizontal (par défaut). */
    private boolean scrollVertical() {
        return prefs().getBoolean("scroll_vertical", false);
    }

    /** Redessine le menu à chaque image pendant l'animation de défilement des tuiles. */
    private final Runnable scrollAnim = new Runnable() {
        @Override
        public void run() {
            redraw();
            if (panel.animating()) {
                ui.postDelayed(this, 16);
            } else {
                redraw();
            }
        }
    };

    private void animateScroll() {
        ui.removeCallbacks(scrollAnim);
        ui.post(scrollAnim);
    }

    private void back() {
        if (stack.size() > 1) {
            stack.pop();
            hover = MenuPanel.HIT_NONE;
            redraw();
        }
    }

    private void redraw() {
        MenuPanel.Page page = stack.peek();
        if (page == null) {
            return;
        }
        panel.transparentBackground = prefs().getBoolean("menu_transparent", false);
        java.util.List<org.opengvr.core.CameraLenses.Lens> lenses = org.opengvr.core.CameraLenses.available(this);
        String lensLabel = arMode > 0 && lenses.size() > 1
                ? " " + org.opengvr.core.CameraLenses.find(lenses, arLens).label() : "";
        panel.centerLabel = "AR Mode : " + new String[]{"off", "on", "seule"}[arMode] + lensLabel;
        panel.brightness = brightnessPercent();
        readPhoneStatus();
        readSoundAndBluetooth();
        panel.centerActive = arMode > 0;
        String footer = controllerStatus + " · Gâchette ou tape : choisir · Retour : revenir (long : quitter) · Home : recentrer (long : caméra)";
        panel.draw(page, stack.size() > 1, hover, footer);
        Bitmap copy = panel.getBitmap().copy(Bitmap.Config.ARGB_8888, false);
        scene.updateMenu(copy);
        if (org.opengvr.core.DebugMode.on(this) && getIntent().getBooleanExtra("dump_menu", false)) {
            // Vérification à distance de la mise en page (mode debug uniquement) :
            // adb shell am start -n …/.LauncherActivity --ez dump_menu true
            try (java.io.FileOutputStream out = new java.io.FileOutputStream(
                    new java.io.File(getExternalFilesDir(null), "menu.png"))) {
                copy.compress(Bitmap.CompressFormat.PNG, 100, out);
            } catch (Exception ignored) {
            }
        }
    }

    private void select() {
        MenuPanel.Page page = stack.peek();
        if (page == null || !pointerOnMenu) {
            return;
        }
        int h = panel.hitTest(page, stack.size() > 1, pointerU, pointerV);
        if (h == MenuPanel.HIT_BACK) {
            back();
        } else if (h == MenuPanel.HIT_QUIT) {
            finishAndRemoveTask();
        } else if (h == MenuPanel.HIT_BRIGHT_MINUS || h == MenuPanel.HIT_BRIGHT_PLUS) {
            changeBrightness(h == MenuPanel.HIT_BRIGHT_PLUS ? 10 : -10);
        } else if (h == MenuPanel.HIT_CENTER) {
            cycleArMode();
        } else if (h == MenuPanel.HIT_PREV) {
            panel.scroll(page, -1);
            animateScroll();
            redraw();
        } else if (h == MenuPanel.HIT_NEXT) {
            panel.scroll(page, +1);
            animateScroll();
            redraw();
        } else if (h >= 0 && page.tiles.get(h).action != null) {
            page.tiles.get(h).action.run();
        }
    }

    // --- Luminosité et état du téléphone (en-tête) ---

    private int brightnessPercent() {
        float w = getWindow().getAttributes().screenBrightness;
        if (w >= 0) {
            return Math.round(w * 100);
        }
        try {
            int v = android.provider.Settings.System.getInt(getContentResolver(),
                    android.provider.Settings.System.SCREEN_BRIGHTNESS);
            return Math.round(v * 100f / 255);
        } catch (Exception e) {
            return 50;
        }
    }

    /** Luminosité de l'écran par pas de 10 % (réglage du téléphone, ou de la fenêtre à défaut). */
    private void changeBrightness(int deltaPercent) {
        int p = Math.max(5, Math.min(100, (brightnessPercent() + deltaPercent) / 10 * 10));
        if (deltaPercent < 0 && p > 5 && brightnessPercent() <= 10) {
            p = 5;
        }
        boolean system = android.os.Build.VERSION.SDK_INT < 23 || android.provider.Settings.System.canWrite(this);
        if (system) {
            try {
                android.provider.Settings.System.putInt(getContentResolver(),
                        android.provider.Settings.System.SCREEN_BRIGHTNESS_MODE,
                        android.provider.Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL);
                android.provider.Settings.System.putInt(getContentResolver(),
                        android.provider.Settings.System.SCREEN_BRIGHTNESS, Math.round(p * 255 / 100f));
            } catch (Exception e) {
                system = false;
            }
        }
        android.view.WindowManager.LayoutParams lp = getWindow().getAttributes();
        // Réglage du téléphone : la fenêtre suit le système ; sinon réglage propre à OpenGVR
        lp.screenBrightness = system ? android.view.WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE : p / 100f;
        getWindow().setAttributes(lp);
        panel.brightness = p;
        redraw();
    }

    private void readPhoneStatus() {
        try {
            Intent b = registerReceiver(null, new android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            if (b != null) {
                int level = b.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1);
                int scale = b.getIntExtra(android.os.BatteryManager.EXTRA_SCALE, 100);
                panel.battery = level >= 0 ? Math.round(level * 100f / scale) : -1;
                int st = b.getIntExtra(android.os.BatteryManager.EXTRA_STATUS, 0);
                panel.charging = st == android.os.BatteryManager.BATTERY_STATUS_CHARGING
                        || st == android.os.BatteryManager.BATTERY_STATUS_FULL;
            }
        } catch (Exception ignored) {
        }
        try {
            android.net.wifi.WifiManager wm = (android.net.wifi.WifiManager) getApplicationContext()
                    .getSystemService(WIFI_SERVICE);
            @SuppressWarnings("deprecation")
            android.net.wifi.WifiInfo wi = wm != null && wm.isWifiEnabled() ? wm.getConnectionInfo() : null;
            @SuppressWarnings("deprecation")
            int lvl = wi != null && wi.getNetworkId() != -1 ? android.net.wifi.WifiManager.calculateSignalLevel(wi.getRssi(), 5) : -1;
            if (lvl < 0 && android.os.Build.VERSION.SDK_INT >= 29) {
                // Android 12+ : le signal Wi-Fi se lit sur le réseau actif (sans localisation)
                android.net.ConnectivityManager cm = (android.net.ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
                android.net.NetworkCapabilities nc = cm.getNetworkCapabilities(cm.getActiveNetwork());
                if (nc != null && nc.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI)) {
                    int rssi = nc.getSignalStrength();
                    lvl = rssi == android.net.NetworkCapabilities.SIGNAL_STRENGTH_UNSPECIFIED ? 2
                            : android.net.wifi.WifiManager.calculateSignalLevel(rssi, 5);
                }
            }
            panel.wifiLevel = lvl;
        } catch (Exception e) {
            panel.wifiLevel = -1;
        }
        try {
            android.telephony.TelephonyManager tm = (android.telephony.TelephonyManager) getSystemService(TELEPHONY_SERVICE);
            android.telephony.SignalStrength ss = tm != null && android.os.Build.VERSION.SDK_INT >= 28 ? tm.getSignalStrength() : null;
            panel.cellLevel = ss != null && tm.getSimState() == android.telephony.TelephonyManager.SIM_STATE_READY ? ss.getLevel() : -1;
        } catch (Exception e) {
            panel.cellLevel = -1;
        }
    }

    private void readSoundAndBluetooth() {
        try {
            android.media.AudioManager am = (android.media.AudioManager) getSystemService(AUDIO_SERVICE);
            int max = am.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC);
            panel.volume = Math.round(am.getStreamVolume(android.media.AudioManager.STREAM_MUSIC) * 100f / Math.max(1, max));
            int rm = am.getRingerMode();
            panel.ringerMode = rm == android.media.AudioManager.RINGER_MODE_SILENT ? 0
                    : rm == android.media.AudioManager.RINGER_MODE_VIBRATE ? 1 : 2;
        } catch (Exception e) {
            panel.volume = -1;
        }
        try {
            android.bluetooth.BluetoothManager bm = (android.bluetooth.BluetoothManager) getSystemService(BLUETOOTH_SERVICE);
            android.bluetooth.BluetoothAdapter ba = bm != null ? bm.getAdapter() : null;
            if (ba == null) {
                panel.bluetooth = -1;
            } else if (!ba.isEnabled()) {
                panel.bluetooth = 0;
            } else {
                boolean connected = controller.getState() != null && controller.getState().connected;
                try {
                    connected |= ba.getProfileConnectionState(android.bluetooth.BluetoothProfile.A2DP)
                            == android.bluetooth.BluetoothProfile.STATE_CONNECTED
                            || ba.getProfileConnectionState(android.bluetooth.BluetoothProfile.HEADSET)
                            == android.bluetooth.BluetoothProfile.STATE_CONNECTED;
                } catch (SecurityException ignored) {
                }
                panel.bluetooth = connected ? 2 : 1;
            }
        } catch (Exception e) {
            panel.bluetooth = -1;
        }
    }

    /** Rafraîchit batterie et signaux toutes les 30 s. */
    private final Runnable statusTick = new Runnable() {
        @Override
        public void run() {
            redraw();
            ui.postDelayed(this, 10000);
        }
    };

    private void recenter() {
        vrView.getTracker().recenter();
        controller.recenter();
    }

    // --- Pointeur (thread GL) ---

    @Override
    public void onPointer(boolean onMenu, float u, float v) {
        headsetPad.poll();
        pointerOnMenu = onMenu;
        pointerU = u;
        pointerV = v;
        ui.post(() -> {
            MenuPanel.Page page = stack.peek();
            if (page == null) {
                return;
            }
            int h = pointerOnMenu ? panel.hitTest(page, stack.size() > 1, pointerU, pointerV) : MenuPanel.HIT_NONE;
            if (h != hover) {
                hover = h;
                redraw();
            }
        });
    }

    // --- Manette Gear VR ---

    @Override
    public void onControllerState(ControllerState state) {
        events.feed(state);
    }

    @Override
    public void onControllerStatus(GearVrController.Status status, String message) {
        controllerStatus = status == GearVrController.Status.CONNECTED ? "manette connectée"
                : status == GearVrController.Status.DISCONNECTED ? "manette non connectée" : "connexion de la manette…";
        ui.post(() -> {
            if (status == GearVrController.Status.CONNECTED) {
                controller.recenter();
            }
            redraw();
        });
    }

    @Override
    public void onButtonUp(int button, boolean longPress) {
        ui.post(() -> {
            switch (button) {
                case GearVrController.BTN_TRIGGER:
                case GearVrController.BTN_TOUCHPAD:
                    select();
                    break;
                case GearVrController.BTN_BACK:
                    if (!longPress) {   // l'appui long quitte OpenGVR (voir onLongPress)
                        backOrShowMenu();
                    }
                    break;
                case GearVrController.BTN_HOME:
                    if (!longPress) {   // l'appui long change le mode de réalité augmentée
                        recenter();
                    }
                    break;
                default:
                    break;
            }
        });
    }

    @Override
    public void onLongPress(int button) {
        if (button == GearVrController.BTN_HOME) {
            ui.post(this::cycleArMode);
        } else if (button == GearVrController.BTN_BACK) {
            ui.post(this::finish);
        }
    }

    @Override
    public void onSwipe(int direction) {
        ui.post(() -> {
            MenuPanel.Page page = stack.peek();
            if (page == null) {
                return;
            }
            // Pavé de la manette : seul le sens choisi dans Configuration change de page
            int dir = 0;
            if (scrollVertical()) {
                dir = direction == ControllerEvents.SWIPE_UP ? +1 : direction == ControllerEvents.SWIPE_DOWN ? -1 : 0;
            } else {
                dir = direction == ControllerEvents.SWIPE_LEFT ? +1 : direction == ControllerEvents.SWIPE_RIGHT ? -1 : 0;
            }
            if (dir != 0) {
                panel.scroll(page, dir);
                animateScroll();
            }
        });
    }

    // --- Pavé du casque ---

    @Override
    public void onHeadsetTap() {
        ui.post(() -> {
            if (arMode == 2) {
                backOrShowMenu();
            } else {
                select();
            }
        });
    }

    @Override
    public void onHeadsetLongTouch() {
        ui.post(this::recenter);
    }

    @Override
    public void onHeadsetSwipe(int direction) {
        ui.post(() -> {
            MenuPanel.Page page = stack.peek();
            if (page == null) {
                return;
            }
            int dir;
            if (scrollVertical()) {
                dir = direction == HeadsetPad.SWIPE_UP ? +1 : direction == HeadsetPad.SWIPE_DOWN ? -1 : 0;
            } else {
                dir = direction == HeadsetPad.SWIPE_FORWARD ? +1 : direction == HeadsetPad.SWIPE_BACKWARD ? -1 : 0;
            }
            if (dir != 0) {
                panel.scroll(page, dir);
                animateScroll();
            }
        });
    }

    @Override
    public void onHeadsetBack(boolean longPress) {
        ui.post(() -> {
            if (longPress) {
                finish();
            } else if (arMode == 2 || stack.size() > 1) {
                backOrShowMenu();
            } else {
                finish();
            }
        });
    }

    @Override
    public void onHeadsetHome(boolean longPress) {
        ui.post(longPress ? this::cycleArMode : this::recenter);
    }

    @Override
    public boolean dispatchGenericMotionEvent(MotionEvent ev) {
        return headsetPad.onMotionEvent(ev) || super.dispatchGenericMotionEvent(ev);
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        if (headsetPad.onMotionEvent(ev)) {
            return true;
        }
        // Hors du casque (tests) : toucher l'écran = choisir ce qui est visé
        if (ev.getActionMasked() == MotionEvent.ACTION_UP) {
            select();
        }
        return true;
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (headsetPad.onKeyEvent(event)) {
            return true;
        }
        if (event.getAction() != KeyEvent.ACTION_UP) {
            return event.getKeyCode() != KeyEvent.KEYCODE_VOLUME_UP && event.getKeyCode() != KeyEvent.KEYCODE_VOLUME_DOWN
                    || super.dispatchKeyEvent(event);
        }
        switch (event.getKeyCode()) {
            case KeyEvent.KEYCODE_BACK:
            case KeyEvent.KEYCODE_ESCAPE:
            case KeyEvent.KEYCODE_BUTTON_B:
                if (event.getEventTime() - event.getDownTime() > 700) {
                    finish();   // appui long : quitter
                } else if (arMode == 2 || stack.size() > 1) {
                    backOrShowMenu();
                } else {
                    finish();
                }
                return true;
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_BUTTON_A:
                select();
                return true;
            case KeyEvent.KEYCODE_VOLUME_UP:
            case KeyEvent.KEYCODE_VOLUME_DOWN:
                return super.dispatchKeyEvent(event);
            default:
                return true;
        }
    }
}
