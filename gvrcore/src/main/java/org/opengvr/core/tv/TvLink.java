package org.opengvr.core.tv;

import android.content.Context;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaFormat;
import android.net.nsd.NsdManager;
import android.net.nsd.NsdServiceInfo;
import android.opengl.EGL14;
import android.opengl.EGLConfig;
import android.opengl.EGLContext;
import android.opengl.EGLDisplay;
import android.opengl.EGLExt;
import android.opengl.EGLSurface;
import android.opengl.GLES20;
import android.os.Bundle;
import android.preference.PreferenceManager;
import android.util.Log;
import android.view.Surface;

import org.opengvr.core.VrSettings;
import org.opengvr.core.gl.GlUtil;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * Diffusion sur la télé : l'image d'un œil, avant la déformation des lentilles, est compressée (H.264)
 * et envoyée à l'application « OpenGVR TV » trouvée sur le réseau local. Rien ne sort de ce réseau.
 */
public final class TvLink {
    private static final String TAG = "TvLink", PREF = VrSettings.KEY_TV;
    public static final String SERVICE = "_opengvr._tcp.";
    public static final int MAGIC = 0x4F475456, WIDTH = 1280, HEIGHT = 720, RATE = 30, BITS = 6_000_000;

    /** Réglage commun à toutes les applications : celui du lanceur s'il est installé. */
    public static boolean isEnabled(Context c) {
        String master = VrSettings.masterPackage(c);
        if (master != null) {
            try (android.database.Cursor q = c.getContentResolver().query(android.net.Uri.parse("content://" + master + ".optics"), null, null, null, null)) {
                int i = q != null && q.moveToFirst() ? q.getColumnIndex(PREF) : -1;
                if (i >= 0) return q.getInt(i) != 0;
            } catch (Exception e) {
                Log.w(TAG, "Réglage du lanceur inaccessible", e);
            }
        }
        return local(c);
    }

    public static boolean local(Context c) {
        return PreferenceManager.getDefaultSharedPreferences(c).getBoolean(PREF, false);
    }

    public static void setLocal(Context c, boolean on) {
        PreferenceManager.getDefaultSharedPreferences(c).edit().putBoolean(PREF, on).apply();
    }

    /** Téléphones d'avant 2021 (S9…) : compresser la vidéo en plus du rendu VR peut provoquer des saccades. */
    public static boolean mayStutter() {
        return android.os.Build.VERSION.SDK_INT < 31;
    }

    public static void setEnabled(Context c, boolean on) {
        setLocal(c, on);
        String master = VrSettings.masterPackage(c);
        if (master == null) return;
        try {
            android.content.ContentValues v = new android.content.ContentValues();
            v.put(PREF, on);
            c.getContentResolver().update(android.net.Uri.parse("content://" + master + ".optics"), v, null, null);
        } catch (Exception e) {
            Log.w(TAG, "Réglage du lanceur non modifié", e);
        }
    }

    private static final class Packet {
        byte[] data;
        int flags;
        long pts;
    }

    private final Context context;
    private final LinkedBlockingQueue<Packet> queue = new LinkedBlockingQueue<>();
    private volatile boolean closed, live, needKey;
    private volatile String host;
    private volatile int port;
    private volatile Socket socket;
    /** Retard mesuré entre le dessin dans le casque et l'affichage sur la télé (ms), -1 si inconnu. */
    public volatile int delayMs = -1;
    private NsdManager nsd;
    private NsdManager.DiscoveryListener discovery;

    public TvLink(Context c) {
        context = c.getApplicationContext();
    }

    /** address : « hôte:port » pour un essai, ou null pour chercher la télé sur le réseau. */
    public void start(String address) {
        if (address != null) {
            int i = address.lastIndexOf(':');
            host = address.substring(0, i);
            port = Integer.parseInt(address.substring(i + 1));
        } else discover();
        new Thread(this::network, "tv-reseau").start();
    }

    public void stop() {
        closed = true;
        live = false;
        stopDiscovery();
        close(socket);
    }

    /** Vrai si l'image est en train de partir vers la télé. */
    public boolean isLive() {
        return live && codec != null;
    }

    // --- Recherche de la télé ---

    private void discover() {
        nsd = (NsdManager) context.getSystemService(Context.NSD_SERVICE);
        discovery = new NsdManager.DiscoveryListener() {
            @Override
            public void onServiceFound(NsdServiceInfo s) {
                if (host != null) return;
                nsd.resolveService(s, new NsdManager.ResolveListener() {
                    @Override
                    public void onResolveFailed(NsdServiceInfo i, int e) {
                        Log.w(TAG, "Télé trouvée, adresse inconnue : " + e);
                    }

                    @Override
                    public void onServiceResolved(NsdServiceInfo i) {
                        if (i.getHost() == null) return;
                        port = i.getPort();
                        host = i.getHost().getHostAddress();
                        Log.i(TAG, "Télé trouvée : " + i.getServiceName());
                    }
                });
            }

            @Override
            public void onServiceLost(NsdServiceInfo s) {
                if (!live) host = null;
            }

            @Override
            public void onDiscoveryStarted(String t) {
            }

            @Override
            public void onDiscoveryStopped(String t) {
            }

            @Override
            public void onStartDiscoveryFailed(String t, int e) {
                Log.w(TAG, "Recherche impossible : " + e);
            }

            @Override
            public void onStopDiscoveryFailed(String t, int e) {
            }
        };
        try {
            nsd.discoverServices(SERVICE, NsdManager.PROTOCOL_DNS_SD, discovery);
        } catch (Exception e) {
            Log.w(TAG, "Recherche impossible", e);
            discovery = null;
        }
    }

    private void stopDiscovery() {
        if (discovery == null) return;
        try {
            nsd.stopServiceDiscovery(discovery);
        } catch (Exception ignored) {
        }
        discovery = null;
    }

    // --- Réseau ---

    private void network() {
        while (!closed) {
            String h = host;
            if (h == null) {
                pause(300);
                continue;
            }
            Socket s = new Socket();
            try {
                s.setTcpNoDelay(true);
                s.setSendBufferSize(64 * 1024);
                s.connect(new InetSocketAddress(h, port), 2000);
                socket = s;
                DataOutputStream o = new DataOutputStream(s.getOutputStream());
                o.writeInt(MAGIC);
                o.writeInt(WIDTH);
                o.writeInt(HEIGHT);
                o.flush();
                queue.clear();
                needKey = false;
                live = true;
                Log.i(TAG, "Connecté à la télé");
                new Thread(() -> echo(s), "tv-retour").start();
                byte[] head = new byte[13];
                ByteBuffer hb = ByteBuffer.wrap(head);
                while (live && !closed) {
                    Packet p = queue.poll(500, TimeUnit.MILLISECONDS);
                    if (p == null) continue;
                    hb.clear();
                    hb.putInt(p.data.length).put((byte) p.flags).putLong(p.pts);
                    o.write(head);
                    o.write(p.data);
                }
            } catch (Exception e) {
                if (!closed) Log.i(TAG, "Télé injoignable ou déconnectée : " + e.getMessage());
            }
            live = false;
            delayMs = -1;
            close(s);
            pause(1500);
        }
    }

    /** La télé renvoie l'heure de chaque image au moment où elle l'affiche. */
    private void echo(Socket s) {
        try {
            DataInputStream in = new DataInputStream(s.getInputStream());
            float mean = -1;
            for (int n = 1; ; n++) {
                long at = in.readLong();
                float d = (System.nanoTime() / 1000 - at) / 1000f;
                mean = mean < 0 ? d : mean + (d - mean) * 0.05f;
                delayMs = Math.round(mean);
                if (n % 150 == 0) Log.i(TAG, "Retard moyen " + delayMs + " ms, file " + queue.size());
            }
        } catch (Exception e) {
            live = false;
        }
    }

    private void offer(Packet p) {
        boolean key = (p.flags & MediaCodec.BUFFER_FLAG_KEY_FRAME) != 0, config = (p.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0;
        // Réseau trop lent : plutôt sauter des images que prendre du retard
        if (queue.size() > 8 && !config) {
            queue.clear();
            needKey = true;
            MediaCodec c = codec;
            if (c != null) {
                Bundle b = new Bundle();
                b.putInt(MediaCodec.PARAMETER_KEY_REQUEST_SYNC_FRAME, 0);
                try {
                    c.setParameters(b);
                } catch (IllegalStateException ignored) {
                }
            }
        }
        if (needKey && !key && !config) return;
        if (key) needKey = false;
        queue.offer(p);
    }

    // --- Compression : tout ce qui suit est appelé sur le fil OpenGL ---

    private volatile MediaCodec codec;
    private Surface input;
    private EGLSurface target;
    private EGLDisplay display;
    private int program, aPos, uTex, uCrop;
    private FloatBuffer quad;
    private long lastNs;
    private boolean broken;

    /** À appeler une fois par image, l'écran du casque étant déjà dessiné ; texture : l'image carrée d'un œil. */
    public void frame(int texture) {
        if (broken) return;
        if (!live || closed) {
            if (codec != null) release();
            return;
        }
        long now = System.nanoTime();
        if (now - lastNs < 1_000_000_000L / RATE - 6_000_000L) return;
        lastNs = now;
        EGLContext ctx = EGL14.eglGetCurrentContext();
        EGLSurface draw = EGL14.eglGetCurrentSurface(EGL14.EGL_DRAW), read = EGL14.eglGetCurrentSurface(EGL14.EGL_READ);
        try {
            if (codec == null) open(ctx);
            if (!EGL14.eglMakeCurrent(display, target, target, ctx)) throw new IllegalStateException("eglMakeCurrent " + EGL14.eglGetError());
            GLES20.glViewport(0, 0, WIDTH, HEIGHT);
            GLES20.glDisable(GLES20.GL_DEPTH_TEST);
            GLES20.glDisable(GLES20.GL_BLEND);
            GLES20.glDisable(GLES20.GL_CULL_FACE);
            GLES20.glUseProgram(program);
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texture);
            GLES20.glUniform1i(uTex, 0);
            GLES20.glUniform1f(uCrop, (float) HEIGHT / WIDTH);
            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0);
            GLES20.glEnableVertexAttribArray(aPos);
            GLES20.glVertexAttribPointer(aPos, 2, GLES20.GL_FLOAT, false, 0, quad);
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
            GLES20.glDisableVertexAttribArray(aPos);
            EGLExt.eglPresentationTimeANDROID(display, target, now);
            EGL14.eglSwapBuffers(display, target);
        } catch (Exception e) {
            Log.e(TAG, "Diffusion impossible sur ce téléphone", e);
            broken = true;
            release();
        } finally {
            EGL14.eglMakeCurrent(EGL14.eglGetCurrentDisplay() == EGL14.EGL_NO_DISPLAY ? display : EGL14.eglGetCurrentDisplay(), draw, read, ctx);
        }
    }

    private void open(EGLContext ctx) throws Exception {
        display = EGL14.eglGetCurrentDisplay();
        MediaFormat f = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, WIDTH, HEIGHT);
        f.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface);
        f.setInteger(MediaFormat.KEY_BIT_RATE, BITS);
        f.setInteger(MediaFormat.KEY_FRAME_RATE, RATE);
        f.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 2);
        if (android.os.Build.VERSION.SDK_INT >= 23) f.setInteger(MediaFormat.KEY_PRIORITY, 0);
        if (android.os.Build.VERSION.SDK_INT >= 26) f.setInteger(MediaFormat.KEY_LATENCY, 1);
        MediaCodec c = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC);
        try {
            c.configure(f, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
            input = c.createInputSurface();
            c.start();
        } catch (Exception e) {
            c.release();
            throw e;
        }
        codec = c;
        // Même configuration que l'écran, pour garder le même contexte OpenGL
        int[] id = new int[1], n = new int[1];
        EGL14.eglQueryContext(display, ctx, EGL14.EGL_CONFIG_ID, id, 0);
        EGLConfig[] cfg = new EGLConfig[1];
        EGL14.eglChooseConfig(display, new int[]{EGL14.EGL_CONFIG_ID, id[0], EGL14.EGL_NONE}, 0, cfg, 0, 1, n, 0);
        target = EGL14.eglCreateWindowSurface(display, cfg[0], input, new int[]{EGL14.EGL_NONE}, 0);
        if (target == null || target == EGL14.EGL_NO_SURFACE) throw new IllegalStateException("eglCreateWindowSurface " + EGL14.eglGetError());
        program = GlUtil.program("attribute vec2 aP;varying vec2 vT;uniform float uCrop;void main(){vT=vec2(aP.x*.5+.5,aP.y*.5*uCrop+.5);gl_Position=vec4(aP,0.,1.);}\n",
                "precision mediump float;varying vec2 vT;uniform sampler2D uTex;void main(){gl_FragColor=vec4(texture2D(uTex,vT).rgb,1.);}\n");
        aPos = GLES20.glGetAttribLocation(program, "aP");
        uTex = GLES20.glGetUniformLocation(program, "uTex");
        uCrop = GLES20.glGetUniformLocation(program, "uCrop");
        quad = ByteBuffer.allocateDirect(32).order(ByteOrder.nativeOrder()).asFloatBuffer();
        quad.put(new float[]{-1, -1, 1, -1, -1, 1, 1, 1}).position(0);
        new Thread(() -> drain(c), "tv-video").start();
    }

    /** À appeler sur le fil OpenGL avant la mise en pause. */
    public void release() {
        MediaCodec c = codec;
        codec = null;
        if (target != null) EGL14.eglDestroySurface(display, target);
        target = null;
        if (program != 0) GLES20.glDeleteProgram(program);
        program = 0;
        if (c != null) {
            try {
                c.stop();
            } catch (IllegalStateException ignored) {
            }
            c.release();
        }
        if (input != null) input.release();
        input = null;
    }

    private void drain(MediaCodec c) {
        MediaCodec.BufferInfo i = new MediaCodec.BufferInfo();
        try {
            while (codec == c) {
                int b = c.dequeueOutputBuffer(i, 100_000);
                if (b < 0) continue;
                ByteBuffer d = c.getOutputBuffer(b);
                if (d != null && i.size > 0) {
                    Packet p = new Packet();
                    p.data = new byte[i.size];
                    d.position(i.offset);
                    d.get(p.data);
                    p.flags = i.flags;
                    p.pts = i.presentationTimeUs;
                    offer(p);
                }
                c.releaseOutputBuffer(b, false);
            }
        } catch (IllegalStateException ignored) {
            // compresseur arrêté pendant l'attente
        }
    }

    private static void pause(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException ignored) {
        }
    }

    private static void close(Socket s) {
        try {
            if (s != null) s.close();
        } catch (Exception ignored) {
        }
    }
}
