package org.opengvr.launcher;

import android.app.Activity;
import android.content.ActivityNotFoundException;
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

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON | WindowManager.LayoutParams.FLAG_FULLSCREEN);
        VrPermissions.check(this);
        VrSettings settings = VrSettings.load(this);
        library = new Library(this);
        controller = new GearVrController(this);
        controller.setListener(this);
        scene = new LauncherScene(settings, controller, this);
        vrView = new VrView(this, scene, settings);
        setContentView(vrView);
        vrView.setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN);
    }

    @Override
    protected void onResume() {
        super.onResume();
        vrView.onResume();
        controller.connect();
        buildHome();
    }

    @Override
    protected void onPause() {
        controller.disconnect();
        vrView.onPause();
        super.onPause();
    }

    // --- Pages ---

    private void buildHome() {
        new Thread(() -> {
            MenuPanel.Page home = new MenuPanel.Page("OpenGVR");
            home.emptyMessage = "Rien à afficher.";
            String moonlight = library.moonlightPackage();
            if (moonlight == null) {
                home.tiles.add(new MenuPanel.Tile("MoonlightGVR absent", "github.com/inzuno/moonlightGVR",
                        null, COLOR_WARN, null));
            } else {
                List<Library.Computer> pcs = library.computers();
                for (Library.Computer pc : pcs) {
                    home.tiles.add(new MenuPanel.Tile(pc.name, "Jeux PC · MoonlightGVR", null, COLOR_PC,
                            () -> openComputer(pc)));
                }
                if (pcs.isEmpty()) {
                    home.tiles.add(new MenuPanel.Tile("Ajouter un PC", "Dans MoonlightGVR, hors du casque",
                            null, COLOR_WARN, () -> launch(getPackageManager().getLaunchIntentForPackage(moonlight))));
                }
            }
            for (Library.VrApp app : library.cardboardApps()) {
                home.tiles.add(new MenuPanel.Tile(app.label, "Application Cardboard", app.icon, COLOR_APP, () -> {
                    Intent i = new Intent(Intent.ACTION_MAIN).addCategory("com.google.intent.category.CARDBOARD");
                    i.setComponent(app.component);
                    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    launch(i);
                }));
            }
            home.tiles.add(new MenuPanel.Tile("Réglage optique", "Mire, distorsion, écran", null, COLOR_TOOL,
                    () -> launch(new Intent(this, VrTestActivity.class))));
            home.tiles.add(new MenuPanel.Tile("Diagnostic", "Manette et casque (hors casque)", null, COLOR_TOOL,
                    () -> launch(new Intent(this, DiagnosticActivity.class))));
            ui.post(() -> {
                stack.clear();
                stack.push(home);
                redraw();
            });
        }, "Bibliotheque").start();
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
        String footer = controllerStatus + " · Gâchette ou tape : choisir · Retour : revenir · Home : recentrer";
        panel.draw(page, stack.size() > 1, hover, footer);
        Bitmap copy = panel.getBitmap().copy(Bitmap.Config.ARGB_8888, false);
        scene.updateMenu(copy);
    }

    private void select() {
        MenuPanel.Page page = stack.peek();
        if (page == null || !pointerOnMenu) {
            return;
        }
        int h = panel.hitTest(page, stack.size() > 1, pointerU, pointerV);
        if (h == MenuPanel.HIT_BACK) {
            back();
        } else if (h == MenuPanel.HIT_PREV) {
            panel.scroll(page, -1);
            redraw();
        } else if (h == MenuPanel.HIT_NEXT) {
            panel.scroll(page, +1);
            redraw();
        } else if (h >= 0 && page.tiles.get(h).action != null) {
            page.tiles.get(h).action.run();
        }
    }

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
                    back();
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
    public void onSwipe(int direction) {
        ui.post(() -> {
            MenuPanel.Page page = stack.peek();
            if (page == null) {
                return;
            }
            if (direction == ControllerEvents.SWIPE_LEFT) {
                panel.scroll(page, +1);
            } else if (direction == ControllerEvents.SWIPE_RIGHT) {
                panel.scroll(page, -1);
            }
            redraw();
        });
    }

    // --- Pavé du casque ---

    @Override
    public void onHeadsetTap() {
        ui.post(this::select);
    }

    @Override
    public void onHeadsetLongTouch() {
        ui.post(this::recenter);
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
        if (event.getAction() != KeyEvent.ACTION_UP) {
            return event.getKeyCode() != KeyEvent.KEYCODE_VOLUME_UP && event.getKeyCode() != KeyEvent.KEYCODE_VOLUME_DOWN
                    || super.dispatchKeyEvent(event);
        }
        switch (event.getKeyCode()) {
            case KeyEvent.KEYCODE_BACK:
            case KeyEvent.KEYCODE_ESCAPE:
            case KeyEvent.KEYCODE_BUTTON_B:
                if (stack.size() > 1) {
                    back();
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
