package org.opengvr.tv;

import android.app.Activity;
import android.media.MediaCodec;
import android.media.MediaFormat;
import android.net.nsd.NsdManager;
import android.net.nsd.NsdServiceInfo;
import android.os.Build;
import android.os.Bundle;
import android.util.Log;
import android.view.Gravity;
import android.view.Surface;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.TextView;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.ByteBuffer;

/** Télé : annonce l'application sur le réseau local, reçoit l'image du casque et l'affiche aussitôt. */
public class TvActivity extends Activity implements SurfaceHolder.Callback {
    private static final String TAG = "OpenGVR-TV", SERVICE = "_opengvr._tcp.";
    private static final int MAGIC = 0x4F475456, PORT = 45454;

    private TextView message;
    private volatile Surface surface;
    private volatile boolean running;
    private volatile ServerSocket server;
    private volatile Socket client;
    private NsdManager.RegistrationListener registration;

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0xFF000000);
        SurfaceView v = new SurfaceView(this);
        v.getHolder().addCallback(this);
        root.addView(v, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
        message = new TextView(this);
        message.setTextColor(0xFFE2EAF2);
        message.setTextSize(26);
        message.setGravity(Gravity.CENTER);
        message.setLineSpacing(0, 1.25f);
        root.addView(message, new FrameLayout.LayoutParams(-1, -1));
        setContentView(root);
        root.setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        // Garder les proportions 16/9, quel que soit l'écran
        root.addOnLayoutChangeListener((r, a, b, c, d, e, f, g, h) -> {
            int w = Math.min(c - a, (d - b) * 16 / 9);
            FrameLayout.LayoutParams p = (FrameLayout.LayoutParams) v.getLayoutParams();
            if (p.width != w) {
                p.width = w;
                p.height = w * 9 / 16;
                v.post(() -> v.setLayoutParams(p));
            }
        });
        waiting();
    }

    /** Message d'attente ; retardé quand une diffusion vient de finir, le temps de passer d'une appli à l'autre. */
    private final Runnable idle = () -> message.setVisibility(View.VISIBLE);

    private void waiting() {
        runOnUiThread(() -> {
            message.setText("OpenGVR TV\n\nEn attente du casque…\nDans le lanceur OpenGVR : Configuration, puis « Diffuser sur la télé »");
            message.setBackgroundColor(0xFF000000);
            message.removeCallbacks(idle);
            message.postDelayed(idle, message.getVisibility() == View.VISIBLE ? 0 : 6000);
        });
    }

    @Override
    public void surfaceCreated(SurfaceHolder h) {
        surface = h.getSurface();
        running = true;
        new Thread(this::serve, "tv-serveur").start();
    }

    @Override
    public void surfaceChanged(SurfaceHolder h, int f, int w, int hh) {
    }

    @Override
    public void surfaceDestroyed(SurfaceHolder h) {
        running = false;
        surface = null;
        unregister();
        close(client);
        try {
            if (server != null) server.close();
        } catch (Exception ignored) {
        }
    }

    private void serve() {
        try (ServerSocket s = new ServerSocket()) {
            s.setReuseAddress(true);
            s.bind(new java.net.InetSocketAddress(PORT));
            server = s;
            register();
            while (running) {
                Socket c = s.accept();
                client = c;
                try {
                    play(c);
                } catch (Exception e) {
                    Log.i(TAG, "Fin de la diffusion : " + e.getMessage());
                }
                close(c);
                waiting();
            }
        } catch (Exception e) {
            if (running) Log.e(TAG, "Serveur", e);
        }
    }

    private void play(Socket s) throws Exception {
        s.setTcpNoDelay(true);
        s.setSoTimeout(5000);
        DataInputStream in = new DataInputStream(new BufferedInputStream(s.getInputStream(), 1 << 16));
        if (in.readInt() != MAGIC) return;
        int w = in.readInt(), h = in.readInt();
        if (w < 16 || h < 16 || w > 3840 || h > 2160) return;
        DataOutputStream back = new DataOutputStream(s.getOutputStream());
        MediaFormat f = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, w, h);
        f.setInteger(MediaFormat.KEY_PRIORITY, 0);
        if (Build.VERSION.SDK_INT >= 30) f.setInteger(MediaFormat.KEY_LOW_LATENCY, 1);
        Surface out = surface;
        if (out == null) return;
        MediaCodec c = MediaCodec.createDecoderByType(MediaFormat.MIMETYPE_VIDEO_AVC);
        boolean[] on = {true};
        Thread show = null;
        try {
            c.configure(f, out, null, 0);
            c.start();
            show = new Thread(() -> show(c, back, on), "tv-affichage");
            show.start();
            while (running) {
                int n = in.readInt(), flags = in.readByte();
                long pts = in.readLong();
                if (n <= 0 || n > 4_000_000) throw new IllegalStateException("paquet invalide");
                byte[] d = new byte[n];
                in.readFully(d);
                int b;
                while ((b = c.dequeueInputBuffer(20_000)) < 0) if (!running) return;
                ByteBuffer q = c.getInputBuffer(b);
                if (q == null || q.capacity() < n) throw new IllegalStateException("image trop grande");
                q.clear();
                q.put(d);
                c.queueInputBuffer(b, 0, n, pts, flags & (MediaCodec.BUFFER_FLAG_CODEC_CONFIG | MediaCodec.BUFFER_FLAG_KEY_FRAME));
            }
        } finally {
            on[0] = false;
            if (show != null) show.join(500);
            c.release();
        }
    }

    /** Affiche chaque image dès qu'elle est prête, et en renvoie l'heure pour mesurer le retard. */
    private void show(MediaCodec c, DataOutputStream back, boolean[] on) {
        MediaCodec.BufferInfo i = new MediaCodec.BufferInfo();
        boolean first = true;
        try {
            while (on[0]) {
                int b = c.dequeueOutputBuffer(i, 50_000);
                if (b < 0) continue;
                c.releaseOutputBuffer(b, true);
                back.writeLong(i.presentationTimeUs);
                if (first) {
                    first = false;
                    Log.i(TAG, "Première image affichée");
                    runOnUiThread(() -> {
                        message.removeCallbacks(idle);
                        message.setVisibility(View.GONE);
                    });
                }
            }
        } catch (Exception ignored) {
            // diffusion terminée
        }
    }

    // --- Annonce sur le réseau ---

    private void register() {
        NsdServiceInfo i = new NsdServiceInfo();
        i.setServiceName("OpenGVR TV");
        i.setServiceType(SERVICE);
        i.setPort(PORT);
        registration = new NsdManager.RegistrationListener() {
            @Override
            public void onServiceRegistered(NsdServiceInfo s) {
                Log.i(TAG, "Visible sur le réseau : " + s.getServiceName());
            }

            @Override
            public void onRegistrationFailed(NsdServiceInfo s, int e) {
                Log.w(TAG, "Annonce impossible : " + e);
            }

            @Override
            public void onServiceUnregistered(NsdServiceInfo s) {
            }

            @Override
            public void onUnregistrationFailed(NsdServiceInfo s, int e) {
            }
        };
        ((NsdManager) getSystemService(NSD_SERVICE)).registerService(i, NsdManager.PROTOCOL_DNS_SD, registration);
    }

    private void unregister() {
        if (registration == null) return;
        try {
            ((NsdManager) getSystemService(NSD_SERVICE)).unregisterService(registration);
        } catch (Exception ignored) {
        }
        registration = null;
    }

    private static void close(Socket s) {
        try {
            if (s != null) s.close();
        } catch (Exception ignored) {
        }
    }
}
