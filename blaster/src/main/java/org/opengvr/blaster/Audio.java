package org.opengvr.blaster;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.SoundPool;
import android.os.Bundle;
import android.speech.tts.TextToSpeech;

import java.io.File;
import java.io.FileOutputStream;
import java.util.Locale;
import java.util.Random;

/**
 * Sons du jeu, synthétisés au premier lancement (aucun fichier son fourni) et joués avec un
 * placement gauche/droite selon la position de la source ; voix de l'assistant (synthèse vocale
 * d'Android, en français) qui annonce « Derrière ! », « À gauche ! »...
 */
public class Audio implements TextToSpeech.OnInitListener {
    public static final int LASER = 0, BOOM = 1, HIT = 2, ALERT = 3, PING = 4, SHOT = 5, POWER = 6;
    private static final int RATE = 22050;

    private final SoundPool pool;
    private final int[] ids = new int[7];
    private TextToSpeech tts;
    private volatile boolean ttsReady;
    private long lastSpeech;

    public Audio(Context context) {
        pool = new SoundPool.Builder().setMaxStreams(10).setAudioAttributes(new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                .build();
        File dir = new File(context.getCacheDir(), "sons");
        dir.mkdirs();
        ids[LASER] = load(dir, "laser", laser());
        ids[BOOM] = load(dir, "boom", boom());
        ids[HIT] = load(dir, "hit", hit());
        ids[ALERT] = load(dir, "alert", alert());
        ids[PING] = load(dir, "ping", ping());
        ids[SHOT] = load(dir, "shot", shot());
        ids[POWER] = load(dir, "power", power());
        tts = new TextToSpeech(context.getApplicationContext(), this);
    }

    @Override
    public void onInit(int status) {
        if (status == TextToSpeech.SUCCESS) {
            tts.setLanguage(Locale.FRENCH);
            tts.setSpeechRate(1.15f);
            ttsReady = true;
        }
    }

    /**
     * Joue un son. pan : -1 (gauche) .. 1 (droite) ; behind : source derrière (son plus grave
     * et plus doux, pour l'entendre « dans le dos ») ; volume 0..1.
     */
    public void play(int sound, float pan, boolean behind, float volume) {
        float l = volume * Math.min(1f, 1f - pan), r = volume * Math.min(1f, 1f + pan);
        if (behind) {
            l *= 0.75f;
            r *= 0.75f;
        }
        pool.play(ids[sound], l, r, 1, 0, behind ? 0.75f : 1f);
    }

    public void play(int sound) {
        play(sound, 0, false, 1f);
    }

    /** Annonce vocale (n'importe quel thread). minGapMs : délai minimal depuis la dernière. */
    public void say(String text, float pan, long minGapMs, boolean flush) {
        long now = System.currentTimeMillis();
        if (!ttsReady || now - lastSpeech < minGapMs) {
            return;
        }
        lastSpeech = now;
        Bundle b = new Bundle();
        b.putFloat(TextToSpeech.Engine.KEY_PARAM_PAN, Math.max(-1f, Math.min(1f, pan)));
        tts.speak(text, flush ? TextToSpeech.QUEUE_FLUSH : TextToSpeech.QUEUE_ADD, b, "blaster" + now);
    }

    public void release() {
        pool.release();
        if (tts != null) {
            tts.shutdown();
        }
    }

    // --- Synthèse des sons ---

    private int load(File dir, String name, short[] pcm) {
        File f = new File(dir, name + ".wav");
        try (FileOutputStream out = new FileOutputStream(f)) {
            out.write(wav(pcm));
        } catch (Exception e) {
            return 0;
        }
        return pool.load(f.getAbsolutePath(), 1);
    }

    private static byte[] wav(short[] pcm) {
        int dataLen = pcm.length * 2;
        byte[] b = new byte[44 + dataLen];
        put(b, 0, "RIFF");
        le32(b, 4, 36 + dataLen);
        put(b, 8, "WAVEfmt ");
        le32(b, 16, 16);
        le16(b, 20, 1);
        le16(b, 22, 1);
        le32(b, 24, RATE);
        le32(b, 28, RATE * 2);
        le16(b, 32, 2);
        le16(b, 34, 16);
        put(b, 36, "data");
        le32(b, 40, dataLen);
        for (int i = 0; i < pcm.length; i++) {
            le16(b, 44 + i * 2, pcm[i]);
        }
        return b;
    }

    private static void put(byte[] b, int o, String s) {
        for (int i = 0; i < s.length(); i++) {
            b[o + i] = (byte) s.charAt(i);
        }
    }

    private static void le32(byte[] b, int o, int v) {
        b[o] = (byte) v;
        b[o + 1] = (byte) (v >> 8);
        b[o + 2] = (byte) (v >> 16);
        b[o + 3] = (byte) (v >> 24);
    }

    private static void le16(byte[] b, int o, int v) {
        b[o] = (byte) v;
        b[o + 1] = (byte) (v >> 8);
    }

    private static short[] make(float seconds, Wave w) {
        int n = (int) (seconds * RATE);
        short[] s = new short[n];
        double phase = 0;
        for (int i = 0; i < n; i++) {
            float t = (float) i / n;
            double f = w.freq(t);
            phase += 2 * Math.PI * f / RATE;
            float v = w.sample(phase, t);
            s[i] = (short) (Math.max(-1f, Math.min(1f, v)) * 30000);
        }
        return s;
    }

    private interface Wave {
        double freq(float t);

        float sample(double phase, float t);
    }

    /** Laser : balayage descendant, onde carrée adoucie. */
    private static short[] laser() {
        return make(0.16f, new Wave() {
            public double freq(float t) {
                return 1800 - 1400 * t;
            }

            public float sample(double p, float t) {
                return (float) (Math.tanh(Math.sin(p) * 3) * 0.5 * (1 - t));
            }
        });
    }

    /** Explosion : bruit filtré qui s'éteint. */
    private static short[] boom() {
        Random r = new Random(1);
        float[] lp = {0};
        return make(0.7f, new Wave() {
            public double freq(float t) {
                return 60;
            }

            public float sample(double p, float t) {
                lp[0] += (r.nextFloat() * 2 - 1 - lp[0]) * (0.25f - 0.2f * t);
                return (float) ((lp[0] * 2.2 + Math.sin(p) * 0.4) * Math.pow(1 - t, 2));
            }
        });
    }

    /** Dégât reçu : choc grave. */
    private static short[] hit() {
        return make(0.35f, new Wave() {
            public double freq(float t) {
                return 140 - 90 * t;
            }

            public float sample(double p, float t) {
                return (float) (Math.sin(p) * 0.9 * (1 - t));
            }
        });
    }

    /** Alerte (boss) : deux tons. */
    private static short[] alert() {
        return make(0.8f, new Wave() {
            public double freq(float t) {
                return (int) (t * 4) % 2 == 0 ? 660 : 440;
            }

            public float sample(double p, float t) {
                return (float) (Math.tanh(Math.sin(p) * 2) * 0.45);
            }
        });
    }

    /** Bip de repérage d'un drone. */
    private static short[] ping() {
        return make(0.09f, new Wave() {
            public double freq(float t) {
                return 1250;
            }

            public float sample(double p, float t) {
                return (float) (Math.sin(p) * 0.6 * Math.sin(Math.PI * t));
            }
        });
    }

    /** Tir ennemi : petit « blop » montant. */
    private static short[] shot() {
        return make(0.18f, new Wave() {
            public double freq(float t) {
                return 300 + 500 * t;
            }

            public float sample(double p, float t) {
                return (float) (Math.sin(p) * 0.5 * (1 - t));
            }
        });
    }

    /** Bonus : arpège montant. */
    private static short[] power() {
        return make(0.45f, new Wave() {
            public double freq(float t) {
                return 520 * Math.pow(1.5, (int) (t * 4));
            }

            public float sample(double p, float t) {
                return (float) (Math.sin(p) * 0.5 * (1 - t * 0.5));
            }
        });
    }
}
