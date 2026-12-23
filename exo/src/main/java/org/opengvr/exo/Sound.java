package org.opengvr.exo;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.os.Build;
import android.os.Process;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayDeque;
import java.util.Collection;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Random;

/**
 * Sortie sonore : bruitages placés dans l'espace, musique, ambiance et voix de l'opératrice
 * (synthèse vocale du téléphone, passée une fois dans un filtre « radio » puis gardée en cache).
 */
final class Sound implements ExoScene.SoundApi {
    final Mixer mixer = new Mixer();
    private final Context context;
    private volatile boolean running;
    private Thread thread;
    private final Random rnd = new Random();
    /** Aucun son du tout (essais à distance). */
    volatile boolean mute;
    volatile int arena;
    volatile boolean ar;
    private int ambience = -1;
    private long lastHeart;

    Sound(Context c) {
        context = c.getApplicationContext();
        Thread t = new Thread(() -> {
            mixer.load();
            ready = true;
        }, "synthese");
        t.setPriority(Thread.MIN_PRIORITY + 2);
        t.start();
        voiceDir = new File(context.getFilesDir(), "voix_v1");
        voiceDir.mkdirs();
    }

    private volatile boolean ready;

    void start() {
        if (running || mute) return;
        running = true;
        thread = new Thread(this::loop, "son");
        thread.start();
    }

    void stop() {
        running = false;
        if (thread != null) {
            try {
                thread.join(400);
            } catch (InterruptedException ignored) {
            }
            thread = null;
        }
    }

    private void loop() {
        Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO);
        int ch = AudioFormat.CHANNEL_OUT_STEREO, enc = AudioFormat.ENCODING_PCM_FLOAT, n = 480;
        int min = AudioTrack.getMinBufferSize(Synth.RATE, ch, enc);
        AudioAttributes at = new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build();
        AudioFormat fmt = new AudioFormat.Builder().setSampleRate(Synth.RATE).setChannelMask(ch).setEncoding(enc).build();
        AudioTrack tr;
        int size = Math.max(min, n * 8 * 3);
        if (Build.VERSION.SDK_INT >= 26) {
            tr = new AudioTrack.Builder().setAudioAttributes(at).setAudioFormat(fmt).setBufferSizeInBytes(size).setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY).build();
        } else {
            tr = new AudioTrack(at, fmt, size, AudioTrack.MODE_STREAM, android.media.AudioManager.AUDIO_SESSION_ID_GENERATE);
        }
        float[] out = new float[n * 2];
        try {
            tr.play();
            while (running) {
                mixer.render(out, n);
                if (tr.write(out, 0, out.length, AudioTrack.WRITE_BLOCKING) < 0) break;
            }
        } catch (IllegalStateException e) {
            android.util.Log.w("ExoGVR", "Sortie sonore interrompue : " + e);
        } finally {
            tr.release();
        }
    }

    // --- Liaison avec la partie ---

    private void at(int id, float x, float y, float z, float g) {
        mixer.play(id, x, y, z, true, g, 0.94f + rnd.nextFloat() * 0.12f, Mixer.EFFECTS, 0);
    }

    void ui(int id) {
        mixer.play(id, 0, 0, 0, false, 0.8f, 1, Mixer.EFFECTS, 0);
    }

    @Override
    public void fx(int id, float x, float y, float z, float p) {
        switch (id) {
            case Sim.FX_SHOT: at(Synth.SHOT + Math.min(5, (int) p), x, y, z, 0.95f); break;
            case Sim.FX_HIT: at(Synth.HIT, x, y, z, 0.6f + 0.5f * p); break;
            case Sim.FX_CRIT: at(Synth.CRIT, x, y, z, 1.1f); break;
            case Sim.FX_ARMOR: at(Synth.ARMOR, x, y, z, 0.8f); break;
            case Sim.FX_PART: at(Synth.PART, x, y, z, 1.2f); break;
            case Sim.FX_KILL: at(Synth.KILL, x, y, z, 1.3f * Math.min(1.5f, p)); break;
            case Sim.FX_BOOM: at(Synth.BOOM, x, y, z, 1.5f * Math.min(1.3f, 0.5f + p * 0.6f)); break;
            case Sim.FX_ESHOT: at(p >= 2 ? Synth.ESHOT_BIG : Synth.ESHOT, x, y, z, 1.1f); break;
            case Sim.FX_HURT:
                mixer.play(Synth.HURT, x, y, z, true, 1.5f, p > 0.7f ? 0.9f : 1.15f, Mixer.EFFECTS, 0);
                break;
            case Sim.FX_SHIELD_BREAK: ui(Synth.BREAK); break;
            case Sim.FX_SHIELD_FULL: ui(Synth.FULL); break;
            case Sim.FX_RELOAD: ui(Synth.RELOAD); break;
            case Sim.FX_RELOADED: ui(Synth.RELOADED); break;
            case Sim.FX_PERFECT: ui(Synth.PERFECT); break;
            case Sim.FX_CATCH: at(Synth.CATCH, x, y, z, 0.9f); break;
            case Sim.FX_THROW: at(Synth.THROW, x, y, z, 1); break;
            case Sim.FX_OVERDRIVE: ui(Synth.OD_ON); break;
            case Sim.FX_OVERDRIVE_END: ui(Synth.OD_OFF); break;
            case Sim.FX_SALVO: at(Synth.SALVO, x, y, z, 0.7f); break;
            case Sim.FX_RIFT: at(Synth.RIFT, x, y, z, 1.4f); break;
            case Sim.FX_RIFT_CLOSE: at(Synth.RIFT_CLOSE, x, y, z, 1.7f); break;
            case Sim.FX_CHARGE:
                if (p == 0) ui(Synth.NEEDLE_CHARGE);
                else at(Synth.CHARGE, x, y, z, 1.4f);
                break;
            case Sim.FX_BEAM: at(Synth.BEAM, x, y, z, 1.9f); break;
            case Sim.FX_LEAP: at(Synth.LEAP, x, y, z, 1.5f); break;
            case Sim.FX_STEP: at(Synth.STEP, x, y, z, 0.35f + p * 1.6f); break;
            case Sim.FX_PICKUP: ui(Synth.PICKUP); break;
            case Sim.FX_COMBO: ui(Synth.COMBO); break;
            case Sim.FX_INTERCEPT: at(Synth.INTERCEPT, x, y, z, 1.1f); break;
            case Sim.FX_BOSS: at(Synth.BOSS, x, y, z, 2.2f); break;
            case Sim.FX_WAVE: ui(Synth.WAVE); break;
            case Sim.FX_CLEAR: ui(Synth.CLEAR); break;
            case Sim.FX_DEAD: ui(Synth.DEAD); break;
            case Sim.FX_GRAZE: at(Synth.WHOOSH, x, y, z, 1.4f); break;
            case Sim.FX_WALL: at(Synth.WALL, x, y, z, 0.8f); break;
            case Sim.FX_SWAP: ui(Synth.SWAP); break;
            case Sim.FX_ARC: break;
            case Sim.FX_TARGETED: at(Synth.TARGETED, x, y, z, 0.7f + 0.9f * p); break;
            case Sim.FX_BOSS_PHASE: at(Synth.PHASE, x, y, z, 2); break;
            case Sim.FX_STAR: ui(Synth.STAR); break;
            case Sim.FX_LAND: at(Synth.LAND, x, y, z, 0.5f + p); break;
            default: break;
        }
    }

    @Override
    public void frame(float[] head, float dt, float tension, int state, float timeScale, float lowHull) {
        mixer.head(head, timeScale);
        mixer.tension = tension;
        boolean boss = false;
        Sim s = simRef;
        if (s != null) for (Sim.Enemy e : s.enemies) boss |= e.boss;
        int mode = state == ExoScene.MENU || state == ExoScene.PAUSE ? 1 : state == ExoScene.PLAY ? boss ? 3 : 2 : 1;
        if (mode != mixer.musicMode && ready) mixer.musicMode = mode;
        mixer.musicKey = arena;
        int want = ready && !ar && state != ExoScene.PAUSE ? Synth.AMB_CITY + arena : -1;
        if (want != ambience) {
            mixer.stop(Mixer.AMBIENCE);
            if (want >= 0) mixer.play(mixer.bank[want], want, 0, 0, 0, false, 1, 1, Mixer.AMBIENCE, 0, true);
            ambience = want;
        }
        long now = System.currentTimeMillis();
        if (lowHull > 0.1f && state == ExoScene.PLAY && now - lastHeart > 1050 - 380 * lowHull) {
            lastHeart = now;
            mixer.play(Synth.HEART, 0, 0, 0, false, 0.5f + 0.5f * lowHull, 1, Mixer.EFFECTS, 0);
        }
    }

    volatile Sim simRef;

    // --- Voix de l'opératrice ---

    private final File voiceDir;
    private TextToSpeech tts;
    private boolean ttsReady, busy;
    private final ArrayDeque<String> todo = new ArrayDeque<>();
    private final Map<String, float[]> voices = new HashMap<>();
    private long lastSay;

    /** Prépare ces phrases en tâche de fond (sans rien faire entendre). */
    void prepare(Collection<String> phrases) {
        synchronized (todo) {
            todo.addAll(phrases);
        }
        tts = new TextToSpeech(context, st -> {
            if (st != TextToSpeech.SUCCESS) return;
            tts.setLanguage(Locale.FRENCH);
            tts.setPitch(0.96f);
            tts.setSpeechRate(1.12f);
            tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                @Override
                public void onStart(String id) {
                }

                @Override
                public void onDone(String id) {
                    finish(id);
                }

                @Override
                public void onError(String id) {
                    next();
                }
            });
            ttsReady = true;
            new Thread(this::next, "voix").start();
        });
    }

    private File file(String t) {
        return new File(voiceDir, Integer.toHexString(t.hashCode()) + ".wav");
    }

    private void next() {
        while (true) {
            String t;
            synchronized (todo) {
                busy = false;
                t = todo.poll();
                if (t == null || !ttsReady) return;
                busy = true;
            }
            File f = file(t);
            if (f.length() > 1000) {
                put(t, f);
                continue;
            }
            if (tts.synthesizeToFile(t, null, new File(voiceDir, "brut.wav"), t) == TextToSpeech.SUCCESS) return;
        }
    }

    private void finish(String t) {
        try {
            File raw = new File(voiceDir, "brut.wav");
            if (raw.length() > 1000 && raw.renameTo(file(t))) put(t, file(t));
        } catch (Exception e) {
            android.util.Log.w("ExoGVR", "Voix : " + e);
        }
        next();
    }

    private void put(String t, File f) {
        try (FileInputStream in = new FileInputStream(f)) {
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            byte[] k = new byte[16384];
            for (int r; (r = in.read(k)) > 0; ) o.write(k, 0, r);
            float[] v = radio(o.toByteArray());
            if (v != null) synchronized (voices) {
                voices.put(t, v);
            }
        } catch (Exception e) {
            f.delete();
        }
    }

    /** WAV 16 bits -> 48 kHz mono, filtre « radio de casque » : bande étroite, compression, bip de prise de parole. */
    private static float[] radio(byte[] b) {
        ByteBuffer q = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN);
        int pos = 12, rate = 22050, ch = 1;
        while (pos + 8 <= b.length) {
            int id = q.getInt(pos), len = q.getInt(pos + 4);
            if (id == 0x20746D66) {
                ch = q.getShort(pos + 10);
                rate = q.getInt(pos + 12);
            } else if (id == 0x61746164) {
                int n = Math.min(len < 0 ? Integer.MAX_VALUE : len, b.length - pos - 8) / 2 / ch;
                int lead = Synth.RATE / 11;
                float[] o = new float[(int) ((long) n * Synth.RATE / rate) + lead * 2];
                for (int i = 0; i < Synth.RATE / 18; i++) o[i] = 0.16f * (float) Math.sin(i * 2 * Math.PI * 1650 / Synth.RATE) * Math.min(1, Math.min(i, Synth.RATE / 18 - i) / 200f);
                float lo = 0, lo2 = 0, hp = 0, env = 0.05f;
                for (int i = 0; i < o.length - lead * 2; i++) {
                    double p = (double) i * rate / Synth.RATE;
                    int k = Math.min(n - 2, (int) p);
                    if (k < 0) break;
                    float x0 = q.getShort(pos + 8 + k * 2 * ch) / 32768f, x1 = q.getShort(pos + 8 + (k + 1) * 2 * ch) / 32768f, x = x0 + (x1 - x0) * (float) (p - k);
                    hp += (x - hp) * 0.035f;
                    x -= hp;
                    lo += (x - lo) * 0.42f;
                    lo2 += (lo - lo2) * 0.42f;
                    env += (Math.abs(lo2) - env) * (Math.abs(lo2) > env ? 0.02f : 0.0006f);
                    o[i + lead] += (float) Math.tanh(lo2 / Math.max(0.05f, env) * 0.42f) * 0.62f;
                }
                return o;
            }
            pos += 8 + len + (len & 1);
        }
        return null;
    }

    @Override
    public void say(String line, boolean urgent) {
        float[] v;
        synchronized (voices) {
            v = voices.get(line);
        }
        if (v == null) return;
        long now = System.currentTimeMillis();
        if (mixer.busy(Mixer.VOICE)) {
            if (!urgent && now - lastSay < 1500) return;
            mixer.stop(Mixer.VOICE);
        }
        lastSay = now;
        mixer.play(v, 1000, 0, 0, 0, false, 1.1f, 1, Mixer.VOICE, 0, false);
    }

    int voicesReady() {
        synchronized (voices) {
            return voices.size();
        }
    }

    void release() {
        stop();
        ttsReady = false;
        if (tts != null) tts.shutdown();
    }
}
