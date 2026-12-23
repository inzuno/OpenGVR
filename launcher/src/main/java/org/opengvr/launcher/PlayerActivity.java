package org.opengvr.launcher;

import org.opengvr.core.ui.Icons;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.SurfaceTexture;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.Surface;
import android.view.View;
import android.view.WindowManager;

import org.opengvr.core.CinemaScene;
import org.opengvr.core.ControllerEvents;
import org.opengvr.core.ControllerState;
import org.opengvr.core.GearVrController;
import org.opengvr.core.HeadsetPad;
import org.opengvr.core.StereoLayout;
import org.opengvr.core.VrSettings;
import org.opengvr.core.VrView;

import java.io.InputStream;
import java.util.Locale;

/**
 * Lecteur VR de vidéos et photos : écran de cinéma (2D ou 3D) ou sphère 180° / 360°.
 *
 * Manette : gâchette ou clic du pavé = lecture/pause, glisser ←/→ = reculer/avancer de 10 s,
 * glisser ↑/↓ = changer de format, Retour = quitter, Home = recentrer, volume = volume.
 * Casque : tape = lecture/pause, appui long = recentrer.
 */
public class PlayerActivity extends Activity implements CinemaScene.Callbacks, GearVrController.Listener,
        ControllerEvents.Handler, HeadsetPad.Listener {
    public static final String EXTRA_URI = "uri";
    public static final String EXTRA_NAME = "name";
    private org.opengvr.core.SphericalMeta.Result meta;
    public static final String EXTRA_VIDEO = "video";
    private static final String TAG = "OpenGVR";

    private final Handler ui = new Handler(Looper.getMainLooper());
    private VrView vrView;
    private CinemaScene scene;
    private GearVrController controller;
    private final ControllerEvents events = new ControllerEvents(this);
    private final HeadsetPad headsetPad = new HeadsetPad(this);
    private AudioManager audio;

    private Uri uri;
    private String name;
    private boolean isVideo;
    private Bitmap photo;
    private MediaPlayer player;
    private boolean layoutChosenByUser;
    private int mediaW, mediaH;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON | WindowManager.LayoutParams.FLAG_FULLSCREEN);
        setVolumeControlStream(AudioManager.STREAM_MUSIC);
        audio = (AudioManager) getSystemService(AUDIO_SERVICE);
        if (getIntent().getData() != null) {
            // Ouvert depuis une autre application (« Ouvrir avec »)
            uri = getIntent().getData();
            String type = getIntent().getType() != null ? getIntent().getType() : getContentResolver().getType(uri);
            isVideo = type == null || !type.startsWith("image/");
            name = displayName(uri);
        } else {
            uri = Uri.parse(getIntent().getStringExtra(EXTRA_URI));
            name = getIntent().getStringExtra(EXTRA_NAME);
            isVideo = getIntent().getBooleanExtra(EXTRA_VIDEO, true);
        }

        // Métadonnées sphériques du fichier (360°, 180°, stéréo) : plus fiables que le nom ou la taille
        meta = org.opengvr.core.SphericalMeta.read(this, uri, isVideo);

        VrSettings settings = VrSettings.load(this);
        controller = new GearVrController(this);
        controller.applySettings(settings);
        controller.setListener(this);
        scene = new CinemaScene(settings, controller, this);
        scene.setShowPointer(false);

        if (!isVideo) {
            photo = decodePhoto(uri);
            if (photo != null) {
                mediaW = photo.getWidth();
                mediaH = photo.getHeight();
                scene.setVideoSize(mediaW, mediaH);
            }
        }
        scene.setLayout(StereoLayout.guess(name, mediaW, mediaH, meta));

        vrView = new VrView(this, scene, settings);
        setContentView(vrView);
        vrView.setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN);
    }

    private String displayName(Uri u) {
        try (android.database.Cursor c = getContentResolver().query(u,
                new String[]{android.provider.OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst() && c.getString(0) != null) {
                return c.getString(0);
            }
        } catch (Exception ignored) {
        }
        return u.getLastPathSegment();
    }

    /** Photo réduite à 4096 px de large au plus (limite des textures du téléphone). */
    private Bitmap decodePhoto(Uri u) {
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            try (InputStream in = getContentResolver().openInputStream(u)) {
                BitmapFactory.decodeStream(in, null, o);
            }
            int sample = 1;
            while (o.outWidth / sample > 4096 || o.outHeight / sample > 4096) {
                sample *= 2;
            }
            o.inJustDecodeBounds = false;
            o.inSampleSize = sample;
            try (InputStream in = getContentResolver().openInputStream(u)) {
                return BitmapFactory.decodeStream(in, null, o);
            }
        } catch (Exception e) {
            Log.w(TAG, "Photo illisible : " + u, e);
            return null;
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        vrView.onResume();
        controller.connect();
        if (player != null) {
            player.start();
        }
    }

    @Override
    protected void onPause() {
        if (player != null && player.isPlaying()) {
            player.pause();
        }
        controller.disconnect();
        vrView.onPause();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        if (player != null) {
            player.release();
            player = null;
        }
        scene.release();
        super.onDestroy();
    }

    // --- Surface ---

    @Override
    public void onVideoSurfaceReady(Surface surface, SurfaceTexture texture) {
        ui.post(() -> {
            if (isVideo) {
                startVideo(surface);
            } else if (photo != null) {
                Canvas c = surface.lockCanvas(null);
                c.drawBitmap(photo, null, new Rect(0, 0, c.getWidth(), c.getHeight()), null);
                surface.unlockCanvasAndPost(c);
                showInfo();
            }
        });
    }

    private void startVideo(Surface surface) {
        if (player != null) {
            player.setSurface(surface);
            return;
        }
        try {
            player = new MediaPlayer();
            player.setDataSource(this, uri);
            player.setSurface(surface);
            player.setOnVideoSizeChangedListener((mp, w, h) -> {
                mediaW = w;
                mediaH = h;
                scene.setVideoSize(w, h);
                if (!layoutChosenByUser) {
                    scene.setLayout(StereoLayout.guess(name, w, h, meta));
                }
            });
            player.setOnPreparedListener(mp -> {
                mp.start();
                showInfo();
            });
            player.setOnCompletionListener(mp -> showInfo());
            player.setOnErrorListener((mp, what, extra) -> {
                Log.w(TAG, "Erreur de lecture " + what + "/" + extra);
                showMessage("Lecture impossible (" + what + "/" + extra + ")");
                return true;
            });
            player.prepareAsync();
        } catch (Exception e) {
            Log.w(TAG, "Vidéo illisible : " + uri, e);
            showMessage("Vidéo illisible");
        }
    }

    @Override
    public void onPointer(boolean onScreen, float u, float v) {
        headsetPad.poll();
    }

    // --- Panneau d'informations ---

    private void showInfo() {
        String line2;
        if (player != null) {
            int pos = safe(player::getCurrentPosition), dur = safe(player::getDuration);
            line2 = (player.isPlaying() ? "▶ " : "❚❚ ") + time(pos) + " / " + time(dur);
        } else {
            line2 = mediaW + " × " + mediaH;
        }
        drawOverlay(name, line2 + "   ·   " + scene.getLayout().label, 3500);
    }

    private void showMessage(String msg) {
        drawOverlay(name, msg, 5000);
    }

    private interface IntGetter {
        int get();
    }

    private static int safe(IntGetter g) {
        try {
            return g.get();
        } catch (Exception e) {
            return 0;
        }
    }

    private static String time(int ms) {
        int s = Math.max(0, ms / 1000);
        return s >= 3600 ? String.format(Locale.FRANCE, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60)
                : String.format(Locale.FRANCE, "%d:%02d", s / 60, s % 60);
    }

    private void drawOverlay(String l1, String l2, long ms) {
        Bitmap b = Bitmap.createBitmap(1024, 256, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(Color.argb(220, 20, 24, 38));
        c.drawRoundRect(new RectF(0, 0, 1024, 256), 40, 40, p);
        p.setColor(Color.WHITE);
        p.setTextSize(56);
        p.setFakeBoldText(true);
        Icons.drawText(c, ellipsize(l1, p, 960), 32, 100, p);
        p.setFakeBoldText(false);
        p.setTextSize(48);
        p.setColor(Color.rgb(170, 200, 255));
        Icons.drawText(c, ellipsize(l2, p, 960), 32, 190, p);
        scene.showOverlay(b, ms);
    }

    private static String ellipsize(String s, Paint p, float w) {
        if (s == null) {
            return "";
        }
        if (Icons.measureText(s, p) <= w) {
            return s;
        }
        while (s.length() > 1 && Icons.measureText(s + "…", p) > w) {
            s = s.substring(0, s.length() - 1);
        }
        return s + "…";
    }

    // --- Commandes ---

    private void togglePlay() {
        if (player == null) {
            showInfo();
            return;
        }
        if (player.isPlaying()) {
            player.pause();
        } else {
            player.start();
        }
        showInfo();
    }

    private void seek(int deltaMs) {
        if (player == null) {
            return;
        }
        int pos = safe(player::getCurrentPosition) + deltaMs;
        player.seekTo(Math.max(0, Math.min(pos, safe(player::getDuration))));
        ui.postDelayed(this::showInfo, 200);
    }

    private void changeLayout(boolean next) {
        layoutChosenByUser = true;
        scene.setLayout(next ? scene.getLayout().next() : scene.getLayout().previous());
        showInfo();
    }

    private void recenter() {
        vrView.getTracker().recenter();
        controller.recenter();
        showInfo();
    }

    @Override
    public void onControllerState(ControllerState state) {
        events.feed(state);
    }

    @Override
    public void onControllerStatus(GearVrController.Status status, String message) {
    }

    @Override
    public void onButtonDown(int button) {
        if (button == GearVrController.BTN_VOL_UP || button == GearVrController.BTN_VOL_DOWN) {
            ui.post(() -> audio.adjustStreamVolume(AudioManager.STREAM_MUSIC,
                    button == GearVrController.BTN_VOL_UP ? AudioManager.ADJUST_RAISE : AudioManager.ADJUST_LOWER, 0));
        }
    }

    @Override
    public void onButtonUp(int button, boolean longPress) {
        ui.post(() -> {
            switch (button) {
                case GearVrController.BTN_TRIGGER:
                case GearVrController.BTN_TOUCHPAD:
                    togglePlay();
                    break;
                case GearVrController.BTN_BACK:
                    finish();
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
            switch (direction) {
                case ControllerEvents.SWIPE_LEFT: seek(-10000); break;
                case ControllerEvents.SWIPE_RIGHT: seek(10000); break;
                case ControllerEvents.SWIPE_UP: changeLayout(true); break;
                default: changeLayout(false); break;
            }
        });
    }

    @Override
    public void onHeadsetTap() {
        ui.post(this::togglePlay);
    }

    @Override
    public void onHeadsetLongTouch() {
        ui.post(this::recenter);
    }

    @Override
    public void onHeadsetSwipe(int direction) {
        ui.post(() -> {
            switch (direction) {
                case HeadsetPad.SWIPE_FORWARD: seek(10000); break;
                case HeadsetPad.SWIPE_BACKWARD: seek(-10000); break;
                case HeadsetPad.SWIPE_UP: changeLayout(true); break;
                default: changeLayout(false); break;
            }
        });
    }

    @Override
    public void onHeadsetBack(boolean longPress) {
        ui.post(this::finish);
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
            togglePlay();
        }
        return true;
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (headsetPad.onKeyEvent(event)) {
            return true;
        }
        int code = event.getKeyCode();
        if (code == KeyEvent.KEYCODE_VOLUME_UP || code == KeyEvent.KEYCODE_VOLUME_DOWN) {
            return super.dispatchKeyEvent(event);
        }
        if (event.getAction() != KeyEvent.ACTION_UP) {
            return true;
        }
        switch (code) {
            case KeyEvent.KEYCODE_BACK:
            case KeyEvent.KEYCODE_ESCAPE:
            case KeyEvent.KEYCODE_BUTTON_B:
                finish();
                return true;
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_SPACE:
            case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE:
            case KeyEvent.KEYCODE_BUTTON_A:
                togglePlay();
                return true;
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_MEDIA_REWIND:
                seek(-10000);
                return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
            case KeyEvent.KEYCODE_MEDIA_FAST_FORWARD:
                seek(10000);
                return true;
            case KeyEvent.KEYCODE_DPAD_UP:
                changeLayout(true);
                return true;
            case KeyEvent.KEYCODE_DPAD_DOWN:
                changeLayout(false);
                return true;
            default:
                return true;
        }
    }
}
